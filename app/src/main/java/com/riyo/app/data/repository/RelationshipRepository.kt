package com.riyo.app.data.repository

import androidx.room.withTransaction
import com.riyo.app.data.local.RelationshipContextEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.domain.rio.RelationshipContext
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

    /** "Remove relationship context": label, Season, note and suggestions go at once. The person, their dates and Moments stay. */
    suspend fun removeContext(uid: String) = dao.delete(uid)

    /** Core's purge only (inside its transaction). */
    internal suspend fun purgeFor(uid: String) = dao.delete(uid)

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
