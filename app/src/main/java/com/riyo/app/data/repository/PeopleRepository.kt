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
import com.riyo.app.domain.people.PersonCandidate
import com.riyo.app.domain.people.PersonPrivacy
import com.riyo.app.domain.people.Relationship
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

    /** Salt for decline keys: the per-install seed (never leaves the phone). */
    suspend fun salt(): String = settings.lifeSeed().toString()

    // ---------------------------------------------------------------- people

    suspend fun addPerson(p: Person, now: Long = System.currentTimeMillis()): Long =
        dao.insertPerson(p.copy(id = 0, name = p.name.trim().take(40), createdAt = now, updatedAt = now).toEntity())

    suspend fun updatePerson(p: Person, now: Long = System.currentTimeMillis()) =
        dao.updatePerson(p.copy(name = p.name.trim().take(40).ifBlank { p.name }, note = p.note?.trim()?.take(280)?.ifBlank { null }, updatedAt = now).toEntity())

    /** Removes the person and every moment of theirs, together. */
    suspend fun deletePerson(id: Long) = db.withTransaction { dao.deleteMomentsOf(id); dao.deletePersonRow(id) }

    /** For undo: put a removed person (and their moments) back exactly as they were. */
    suspend fun restore(p: Person, moments: List<LifeMoment>) = db.withTransaction {
        val id = dao.insertPerson(p.toEntity())
        moments.forEach { dao.insertMoment(it.copy(personId = id).toEntity()) }
    }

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
     * "Mom's birthday is November 14": the person (found by name, or created with the relationship the
     * user confirmed in the preview) and the moment. Returns (personId, momentId, createdPerson).
     */
    suspend fun remember(parsed: MomentParser.Parsed, relationship: Relationship, now: Long = System.currentTimeMillis()): Triple<Long?, Long, Boolean> =
        db.withTransaction {
            var created = false
            val personId = parsed.person?.let { name ->
                dao.people().firstOrNull { it.name.equals(name, true) }?.id
                    ?: addPerson(Person(name = name, relationship = relationship), now).also { created = true }
            }
            val id = addMoment(LifeMoment(personId = personId, kind = parsed.kind, title = parsed.title, month = parsed.month, day = parsed.day,
                year = parsed.year, recurring = parsed.recurring), now)
            Triple(personId, id, created)
        }

    /** "Riyo found a birthday for Mom": Remember. Creates the person (linked to the contact) when new. */
    suspend fun remember(c: MomentCandidate, relationship: Relationship, now: Long = System.currentTimeMillis()): Triple<Long, Long, Boolean> =
        db.withTransaction {
            var created = false
            val personId = c.personId?.also { pid ->
                // Link an existing person to the contact if they weren't yet (so Call can open it).
                dao.person(pid)?.takeIf { it.contactKey == null }?.let { dao.updatePerson(it.copy(contactKey = c.contactKey, updatedAt = now)) }
            } ?: addPerson(Person(name = c.name, relationship = relationship, contactKey = c.contactKey, source = MemorySource.CONTACTS,
                confidence = MemoryConfidence.MEDIUM), now).also { created = true }
            val id = addMoment(LifeMoment(personId = personId, kind = c.kind, month = c.month, day = c.day, year = c.year, recurring = true,
                source = MemorySource.CONTACTS, confidence = MemoryConfidence.MEDIUM), now)
            Triple(personId, id, created)
        }

    /** "You hear from Rahul often. Who is Rahul to you?": the user's answer creates the person. */
    suspend fun remember(c: PersonCandidate, relationship: Relationship, now: Long = System.currentTimeMillis()): Long =
        addPerson(Person(name = c.name, relationship = relationship, senderLabel = c.name, source = MemorySource.SEEN, confidence = MemoryConfidence.MEDIUM), now)

    /** Gate C: a Riyo birthday card, after the user tapped Remember. */
    enum class CardResult { REMEMBERED, ALREADY_KNOWN }

    /**
     * The person (found by name, or created with the name only) and their birthday, day and month (no year). Nothing
     * else from the card exists. A birthday already remembered for that name on that day is not added twice.
     */
    suspend fun rememberCard(s: com.riyo.app.domain.profile.BirthdayCode.Shared, now: Long = System.currentTimeMillis()): CardResult =
        db.withTransaction {
            val name = s.name.trim().take(40)
            val existing = dao.people().firstOrNull { it.name.equals(name, true) }
            if (existing != null && dao.moments().any { it.personId == existing.id && it.kind == MomentKind.BIRTHDAY.name && it.day == s.day && it.month == s.month })
                return@withTransaction CardResult.ALREADY_KNOWN
            val personId = existing?.id ?: addPerson(Person(name = name, relationship = Relationship.OTHER), now)
            addMoment(LifeMoment(personId = personId, kind = MomentKind.BIRTHDAY, month = s.month, day = s.day, year = null, recurring = true), now)
            CardResult.REMEMBERED
        }

    suspend fun decline(key: String) = settings.declineNoticed(key)

    // ---------------------------------------------------------------- contacts (on request only)

    fun contactsPermitted(): Boolean = contacts.permitted()
    suspend fun contactEvents(): List<ContactEvent> = withContext(Dispatchers.IO) { contacts.events() }
    suspend fun phone(contactKey: String): String? = withContext(Dispatchers.IO) { contacts.phone(contactKey) }
    suspend fun resolvePicked(uri: android.net.Uri): Pair<String, String>? = withContext(Dispatchers.IO) { contacts.resolvePicked(uri) }

    // ---------------------------------------------------------------- privacy

    suspend fun clearAll() = db.withTransaction { dao.clearMoments(); dao.clearPeople() }

    /** Diagnostics: counts only (no names, dates or notes). */
    suspend fun counts(): Pair<Int, Int> = dao.people().size to dao.moments().size

    // ---------------------------------------------------------------- mapping

    private fun PersonEntity.toDomain() = Person(id, name, enumOr(relationship, Relationship.OTHER), label, important, note, contactKey, senderLabel,
        enumOr(source, MemorySource.USER), enumOr(confidence, MemoryConfidence.HIGH), enumOr(privacy, PersonPrivacy.NORMAL), createdAt, updatedAt)

    private fun Person.toEntity() = PersonEntity(id, name, relationship.name, label, important, note, contactKey, senderLabel, source.name, confidence.name,
        privacy.name, createdAt, updatedAt)

    private fun LifeMomentEntity.toDomain() = LifeMoment(id, personId, enumOr(kind, MomentKind.CUSTOM), title, month, day, year, recurring,
        enumOr(source, MemorySource.USER), enumOr(confidence, MemoryConfidence.HIGH), confirmedAt, remind, handledFor, snoozedUntil, expiresAt, createdAt, updatedAt)

    private fun LifeMoment.toEntity() = LifeMomentEntity(id, personId, kind.name, title, month, day, year, recurring, source.name, confidence.name,
        confirmedAt, remind, handledFor, snoozedUntil, expiresAt, createdAt, updatedAt)

    private inline fun <reified E : Enum<E>> enumOr(v: String, fallback: E): E = runCatching { enumValueOf<E>(v) }.getOrDefault(fallback)
}
