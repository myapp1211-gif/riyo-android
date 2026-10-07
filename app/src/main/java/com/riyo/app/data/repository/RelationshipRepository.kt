package com.riyo.app.data.repository

import androidx.room.withTransaction
import com.riyo.app.data.local.IntentionPersonEntity
import com.riyo.app.data.local.RelationshipContextEntity
import com.riyo.app.data.local.RelationshipIntentionEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.domain.rio.RelationshipContext
import com.riyo.app.domain.rio.RelationshipIntention
import com.riyo.app.domain.rio.RelationshipLabels
import com.riyo.app.domain.rio.Season
import com.riyo.app.domain.rio.SuggestionSetting
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/**
 * RIO (RIO Domain Contract v2.0, Gate 3): the only writer of relationship context. Every write is an explicit user
 * action on a Person, keyed by the Core Person's uid; nothing here infers, counts or changes anything on its own.
 * RIO owns no person identity: Core's [PersonPurge] calls [purgeFor] when a person is deleted.
 */
class RelationshipRepository(private val db: RiyoDatabase) {
    private val dao = db.relationships()

    fun observe(): Flow<Map<String, RelationshipContext>> = dao.observeAll().map { rows -> rows.associate { it.personUid to it.toDomain() } }

    suspend fun get(uid: String): RelationshipContext? = dao.get(uid)?.toDomain()

    suspend fun setRelationshipLabel(uid: String, label: String?, now: Long = System.currentTimeMillis()) =
        edit(uid, now) { it.copy(label = RelationshipLabels.clean(label)) }

    suspend fun setNote(uid: String, note: String?, now: Long = System.currentTimeMillis()) =
        edit(uid, now) { it.copy(contextNote = RelationshipLabels.cleanNote(note)) }

    /** The current Season and when you set it; null clears it. No history is kept. */
    suspend fun setSeason(uid: String, season: Season?, now: Long = System.currentTimeMillis()) =
        edit(uid, now) { it.copy(season = season, seasonSetAt = season?.let { now }) }

    suspend fun setSuggestions(uid: String, setting: SuggestionSetting, pausedUntil: LocalDate? = null, now: Long = System.currentTimeMillis()) =
        edit(uid, now) { it.copy(suggestions = setting, pausedUntil = pausedUntil.takeIf { setting == SuggestionSetting.PAUSED }) }

    /**
     * "Remove relationship context" (A9): label, Season, note, suggestions and the Intentions about only this person go at
     * once; shared Intentions just lose them. The person, their dates and Moments stay.
     */
    suspend fun removeContext(uid: String) = db.withTransaction { dao.delete(uid); dropIntentionsOf(uid) }

    /** Core's purge only (inside its transaction): everything RIO holds about this person. */
    internal suspend fun purgeFor(uid: String) { dropIntentionsOf(uid); dao.delete(uid) }

    /** Forget all People: every relationship context and Intention. */
    internal suspend fun clearAll() { dao.clearIntentionLinks(); dao.clearIntentions(); dao.clear() }

    private suspend fun dropIntentionsOf(uid: String) {
        dao.intentionsOf(uid).forEach { id ->
            if (dao.intentionPeopleCount(id) <= 1) { dao.deleteIntentionLinks(id); dao.deleteIntention(id) } else dao.unlinkIntention(id, uid)
        }
    }

    // ---------------------------------------------------------------- Relationship Intentions (A8): your words, literally

    fun observeIntentions(): Flow<List<RelationshipIntention>> =
        kotlinx.coroutines.flow.combine(dao.observeIntentions(), dao.observeIntentionPeople()) { rows, links ->
            val byIntention = links.groupBy({ it.intentionId }, { it.personUid })
            rows.map { RelationshipIntention(it.id, it.text, it.status == ARCHIVED, byIntention[it.id].orEmpty().toSet(), it.createdAt, it.editedAt) }
        }

    /** A new Intention about one or more people. Blank text, or nobody, adds nothing. */
    suspend fun addIntention(text: String, personUids: Set<String>, now: Long = System.currentTimeMillis()): Long? {
        val t = RelationshipIntention.clean(text) ?: return null
        val who = personUids.filter { it.isNotBlank() }
        if (who.isEmpty()) return null
        return db.withTransaction {
            val id = dao.insertIntention(RelationshipIntentionEntity(text = t, status = ACTIVE, createdAt = now, editedAt = now))
            who.forEach { dao.linkIntention(IntentionPersonEntity(id, it)) }
            id
        }
    }

    suspend fun editIntention(id: Long, text: String, now: Long = System.currentTimeMillis()) {
        RelationshipIntention.clean(text)?.let { dao.setIntentionText(id, it, now) }
    }

    suspend fun setArchived(id: Long, archived: Boolean, now: Long = System.currentTimeMillis()) =
        dao.setIntentionStatus(id, if (archived) ARCHIVED else ACTIVE, now)

    suspend fun deleteIntention(id: Long) = db.withTransaction { dao.deleteIntentionLinks(id); dao.deleteIntention(id) }

    suspend fun linkIntention(id: Long, uid: String) { if (uid.isNotBlank() && dao.intention(id) != null) dao.linkIntention(IntentionPersonEntity(id, uid)) }

    /** An Intention is always about someone: the last person can't be unlinked (delete the Intention instead). */
    suspend fun unlinkIntention(id: Long, uid: String) = db.withTransaction {
        if (dao.intentionPeopleCount(id) > 1) dao.unlinkIntention(id, uid)
    }

    private companion object {
        const val ACTIVE = "ACTIVE"
        const val ARCHIVED = "ARCHIVED"
    }

    private suspend fun edit(uid: String, now: Long, change: (RelationshipContext) -> RelationshipContext) = db.withTransaction {
        require(uid.isNotBlank())
        val next = change(dao.get(uid)?.toDomain() ?: RelationshipContext(uid)).copy(updatedAt = now)
        // An empty context is the same as none: no row is kept for it.
        if (next.isEmpty) dao.delete(uid) else dao.upsert(next.toEntity())
    }

    private fun RelationshipContextEntity.toDomain() = RelationshipContext(personUid, label, contextNote,
        season?.let { s -> Season.entries.firstOrNull { it.name == s } }, seasonSetAt,
        suggestions?.let { s -> SuggestionSetting.entries.firstOrNull { it.name == s } } ?: SuggestionSetting.UNSET,
        pausedUntilDay?.let { runCatching { LocalDate.parse(it) }.getOrNull() }, updatedAt)

    private fun RelationshipContext.toEntity() = RelationshipContextEntity(personUid, label, contextNote, season?.name, seasonSetAt,
        suggestions.takeIf { it != SuggestionSetting.UNSET }?.name, pausedUntil?.toString(), updatedAt)
}
