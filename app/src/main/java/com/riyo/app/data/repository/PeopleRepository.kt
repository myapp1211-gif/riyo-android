package com.riyo.app.data.repository

import androidx.room.withTransaction
import com.riyo.app.data.local.LifeMomentEntity
import com.riyo.app.data.local.PersonEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.domain.people.ContactEvent
import com.riyo.app.domain.people.LifeMoment
import com.riyo.app.domain.people.MemoryConfidence
import com.riyo.app.domain.people.MemorySource
import com.riyo.app.domain.people.MomentCandidate
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.MomentParser
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.people.PersonDeletion
import com.riyo.app.domain.people.PersonNames
import com.riyo.app.domain.people.PersonPrivacy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Life 4A: People and Life Moments. Everything here was confirmed by the user (a tap on Remember, or
 * their own words). Candidates from Contacts or from Riyo's own observations never reach this store
 * until confirmed; a "Not now" is kept only as a hashed key.
 */
class PeopleRepository(private val db: RiyoDatabase, private val settings: SettingsRepository, private val contacts: ContactDates) {
    private val dao = db.people()

    fun observePeople(): Flow<List<Person>> = dao.observePeople().map { rows -> rows.map { it.toDomain() } }
    fun observeMoments(): Flow<List<LifeMoment>> = dao.observeMoments().map { rows -> rows.map { it.toDomain() } }
    suspend fun people(): List<Person> = dao.people().map { it.toDomain() }
    suspend fun moments(): List<LifeMoment> = dao.moments().map { it.toDomain() }

    /**
     * Rio N-03, Add someone: runs [block] as one database write, all or nothing, so a view model never reaches the database
     * itself (StorageBoundaryTest). The repositories' own transactions inside [block] join this one. It adds no table or value.
     */
    suspend fun <T> inOneWrite(block: suspend () -> T): T = db.withTransaction { block() }

    /** Salt for decline keys: the per-install seed (never leaves the phone). */
    suspend fun salt(): String = settings.lifeSeed().toString()

    // ---------------------------------------------------------------- people

    suspend fun addPerson(p: Person, now: Long = System.currentTimeMillis()): Long =
        // Owner Q5 (OWNER-RIO-Q1-Q6-1029): the legacy Person.label is never written for a new person.
        // N1: the shared name rule (NFC, trim, 40 at a whole character) on every new person (Tell Riyo, Contacts, a card).
        dao.insertPerson(p.copy(id = 0, label = null, name = PersonNames.clean(p.name), createdAt = now, updatedAt = now).toEntity())

    /**
     * Edits only what the user can edit. Identity state (uid, hidden, lifecycle, purge) is kept from the stored row, and a
     * sealed person is never touched, so a stale edit can't bring anyone back.
     *
     * N1 (owner answer B): an edit that leaves the name alone keeps the stored name byte for byte. "Unchanged" means the
     * incoming name equals the stored name exactly once both are trimmed (no NFC and no case folding in that test). Only a
     * name that actually changed goes through the shared name rule; a blank one still falls back to what was passed.
     */
    suspend fun updatePerson(p: Person, now: Long = System.currentTimeMillis()) = db.withTransaction {
        val stored = dao.person(p.id) ?: return@withTransaction
        val name = if (p.name.trim() == stored.name.trim()) stored.name else PersonNames.clean(p.name).ifBlank { p.name }
        val e = p.copy(name = name, note = p.note?.trim()?.take(280)?.ifBlank { null }, updatedAt = now).toEntity()
        // Owner Q5: whatever legacy label is stored stays exactly as stored (still read); an edit never writes a new one.
        dao.updatePerson(e.copy(label = stored.label, uid = stored.uid, hidden = stored.hidden, lifecycle = stored.lifecycle, deletedAt = stored.deletedAt,
            purgeAt = stored.purgeAt, purgeAttempts = stored.purgeAttempts, createdAt = stored.createdAt))
    }

    /** Core: hide or show a person in People (their Moments, dates and relationship context stay). */
    suspend fun setHidden(id: Long, hidden: Boolean, now: Long = System.currentTimeMillis()) = dao.setHidden(id, hidden, now)

    /**
     * Core (RIO contract v2.0 #40): delete a person. Sealed at once, so they vanish from every surface; Core's [PersonPurge]
     * removes their remembered dates (Lio), relationship context (RIO) and the person [PersonDeletion.PURGE_DAYS] later.
     * No undo.
     */
    suspend fun deletePerson(id: Long, now: Long = System.currentTimeMillis()) = dao.seal(id, now, now + PersonDeletion.PURGE_MS)

    /** People being removed, and how many of them couldn't be finished yet (counts only: sealed people are unreadable). */
    fun observeRemoval(): Flow<Pair<Int, Int>> = kotlinx.coroutines.flow.combine(dao.observeSealedCount(), dao.observeStuckCount()) { a, b -> a to b }

    // ---------------------------------------------------------------- moments

    suspend fun addMoment(m: LifeMoment, now: Long = System.currentTimeMillis()): Long =
        dao.insertMoment(m.copy(id = 0, confirmedAt = now, createdAt = now, updatedAt = now).toEntity())

    suspend fun updateMoment(m: LifeMoment, now: Long = System.currentTimeMillis()) = dao.updateMoment(m.copy(updatedAt = now).toEntity())
    suspend fun deleteMoment(id: Long) = dao.deleteMoment(id)
    suspend fun restoreMoment(m: LifeMoment) = dao.insertMoment(m.toEntity())

    /** Call / Message / Plan was tapped for this occurrence: it leaves Home until next time. */
    suspend fun markHandled(id: Long, occurrence: String) = dao.moment(id)?.let { dao.updateMoment(it.copy(handledFor = occurrence, updatedAt = System.currentTimeMillis())) }
    suspend fun snooze(id: Long, until: Long) = dao.moment(id)?.let { dao.updateMoment(it.copy(snoozedUntil = until, updatedAt = System.currentTimeMillis())) }
    suspend fun unhandle(id: Long) = dao.moment(id)?.let { dao.updateMoment(it.copy(handledFor = null, snoozedUntil = null, updatedAt = System.currentTimeMillis())) }

    /**
     * "Mom's birthday is November 14": the person (found by name, or created with the name only: Gate 7A, no
     * relationship type) and the moment. Returns (personId, momentId, createdPerson).
     */
    suspend fun remember(parsed: MomentParser.Parsed, now: Long = System.currentTimeMillis()): Triple<Long?, Long, Boolean> =
        db.withTransaction {
            var created = false
            val personId = parsed.person?.let { name ->
                dao.people().firstOrNull { PersonNames.same(it.name, name) }?.id
                    ?: addPerson(Person(name = name), now).also { created = true }
            }
            val id = addMoment(LifeMoment(personId = personId, kind = parsed.kind, title = parsed.title, month = parsed.month, day = parsed.day,
                year = parsed.year, recurring = parsed.recurring), now)
            Triple(personId, id, created)
        }

    /** "Riyo found a birthday for Mom": Remember. Creates the person (the name only, no contact link) when new. */
    suspend fun remember(c: MomentCandidate, now: Long = System.currentTimeMillis()): Triple<Long, Long, Boolean> =
        db.withTransaction {
            var created = false
            val personId = c.personId ?: addPerson(Person(name = c.name, source = MemorySource.CONTACTS), now).also { created = true }
            val id = addMoment(LifeMoment(personId = personId, kind = c.kind, month = c.month, day = c.day, year = c.year, recurring = true,
                source = MemorySource.CONTACTS, confidence = MemoryConfidence.MEDIUM), now)
            Triple(personId, id, created)
        }

    /** Gate C: a Riyo birthday card, after the user tapped Remember. */
    enum class CardResult { REMEMBERED, ALREADY_KNOWN }

    /**
     * The person (found by name, or created with the name only) and their birthday, day and month (no year). Nothing
     * else from the card exists. A birthday already remembered for that name on that day is not added twice.
     */
    suspend fun rememberCard(s: com.riyo.app.domain.profile.BirthdayCode.Shared, now: Long = System.currentTimeMillis()): CardResult =
        db.withTransaction {
            val name = PersonNames.clean(s.name)
            val existing = dao.people().firstOrNull { PersonNames.same(it.name, name) }
            if (existing != null && dao.moments().any { it.personId == existing.id && it.kind == MomentKind.BIRTHDAY.name && it.day == s.day && it.month == s.month })
                return@withTransaction CardResult.ALREADY_KNOWN
            val personId = existing?.id ?: addPerson(Person(name = name), now)
            addMoment(LifeMoment(personId = personId, kind = MomentKind.BIRTHDAY, month = s.month, day = s.day, year = null, recurring = true), now)
            CardResult.REMEMBERED
        }

    suspend fun decline(key: String) = settings.declineNoticed(key)

    // ---------------------------------------------------------------- contacts (on request only)

    fun contactsPermitted(): Boolean = contacts.permitted()
    suspend fun contactEvents(): List<ContactEvent> = withContext(Dispatchers.IO) { contacts.events() }

    // ---------------------------------------------------------------- privacy

    /** Forget all People: immediate, with their dates and Moment links (Lio) and relationship context and Intentions (RIO). */
    suspend fun clearAll() = db.withTransaction { dao.clearMoments(); db.momentPeople().clear(); RelationshipRepository(db).clearAll(); dao.clearPeople() }

    enum class UseNoteResult { USED, NO_NOTE, CONTEXT_EXISTS }

    /**
     * Gate 7A (Gate 6 decision "note → RIO, only when the user chooses"): the user tapped "Use as context". In one
     * transaction the legacy note becomes RIO's context note, word for word (no rewriting, summarising or inference), and the
     * legacy note is cleared so it lives in one place. Never runs on its own. If the person already has a RIO context note,
     * nothing changes: the user's existing words are never overwritten.
     */
    suspend fun useNoteAsContext(personId: Long, now: Long = System.currentTimeMillis()): UseNoteResult = db.withTransaction {
        val p = dao.person(personId) ?: return@withTransaction UseNoteResult.NO_NOTE
        val note = p.note?.takeIf { it.isNotBlank() } ?: return@withTransaction UseNoteResult.NO_NOTE
        val rio = RelationshipRepository(db)
        if (rio.get(p.uid)?.contextNote != null) return@withTransaction UseNoteResult.CONTEXT_EXISTS
        rio.setNote(p.uid, note, now)
        dao.updatePerson(p.copy(note = null, updatedAt = now))
        UseNoteResult.USED
    }

    /** Diagnostics: counts only (no names, dates or notes). */
    suspend fun counts(): Pair<Int, Int> = dao.people().size to dao.moments().size

    // ---------------------------------------------------------------- mapping

    private fun PersonEntity.toDomain() = Person(id, name, label, note,
        enumOr(source, MemorySource.USER), enumOr(privacy, PersonPrivacy.NORMAL), createdAt, updatedAt, uid, hidden)

    private fun Person.toEntity() = PersonEntity(id, name, label, note, source.name,
        privacy.name, createdAt, updatedAt).let { e -> if (uid.isNotBlank()) e.copy(uid = uid, hidden = hidden) else e.copy(hidden = hidden) }

    private fun LifeMomentEntity.toDomain() = LifeMoment(id, personId, enumOr(kind, MomentKind.CUSTOM), title, month, day, year, recurring,
        enumOr(source, MemorySource.USER), enumOr(confidence, MemoryConfidence.HIGH), confirmedAt, remind, handledFor, snoozedUntil, expiresAt, createdAt, updatedAt, uid)

    private fun LifeMoment.toEntity() = LifeMomentEntity(id, personId, kind.name, title, month, day, year, recurring, source.name, confidence.name,
        confirmedAt, remind, handledFor, snoozedUntil, expiresAt, createdAt, updatedAt).let { e -> if (uid.isNotBlank()) e.copy(uid = uid) else e }

    private inline fun <reified E : Enum<E>> enumOr(v: String, fallback: E): E = runCatching { enumValueOf<E>(v) }.getOrDefault(fallback)
}
