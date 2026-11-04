package com.riyo.app.data.repository

import androidx.room.withTransaction
import com.riyo.app.data.local.AnchorEntity
import com.riyo.app.data.local.AnchorPersonEntity
import com.riyo.app.data.local.IntentionPersonEntity
import com.riyo.app.data.local.RelationshipContextEntity
import com.riyo.app.data.local.RelationshipIntentionEntity
import com.riyo.app.data.local.RelationshipSuggestionSuppressionEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.domain.rio.RelationshipContext
import com.riyo.app.domain.rio.RelationshipIntention
import com.riyo.app.domain.rio.RelationshipLabels
import com.riyo.app.domain.rio.RelationshipSuggestions
import com.riyo.app.domain.rio.SuggestionSuppression
import com.riyo.app.domain.rio.SuggestionSuppressionKind
import com.riyo.app.domain.rio.Rhythm
import com.riyo.app.domain.rio.Ritual
import com.riyo.app.domain.rio.RitualRhythmChoice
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
     * once; shared Intentions just lose them. The person, their dates and Moments stay. Returns false, with nothing changed, when
     * there was nothing to remove, the person is not ACTIVE, or the removal failed (rolled back): never a silent no-op.
     */
    suspend fun removeContext(uid: String): Boolean {
        if (uid.isBlank()) return false
        return try {
            db.withTransaction {
                // A sealed or purged person is Core's purge to clear, not a user action: nothing is changed.
                if (db.people().people().none { it.uid == uid }) return@withTransaction false
                val had = dao.get(uid) != null || dao.intentionsOf(uid).isNotEmpty() || dao.anchorsOf(uid).isNotEmpty() || dao.suppressionCountOfPerson(uid) > 0
                if (!had) return@withTransaction false
                dao.deleteSuggestionSuppressionsOfPerson(uid); dao.delete(uid); dropIntentionsOf(uid); dropRitualsOf(uid)
                true
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { false }   // rolled back: nothing was changed
    }

    /** Core's purge only (inside its transaction): everything RIO holds about this person, in the contract's order. */
    internal suspend fun purgeFor(uid: String) { dao.deleteSuggestionSuppressionsOfPerson(uid); dropIntentionsOf(uid); dropRitualsOf(uid); dao.delete(uid) }

    /** Forget all People: every relationship context, Intention and Ritual. */
    internal suspend fun clearAll() {
        dao.clearSuggestionSuppressions(); dao.clearIntentionLinks(); dao.clearIntentions(); dao.clearAnchorLinks(); dao.clearAnchors(); dao.clear()
    }

    private suspend fun dropIntentionsOf(uid: String) {
        dao.intentionsOf(uid).forEach { id ->
            dao.intention(id)?.let { dao.deleteSuggestionSuppressionsOfPair(it.uid, uid) }
            if (dao.intentionPeopleCount(id) <= 1) { dao.deleteIntentionLinks(id); dao.deleteIntention(id) } else dao.unlinkIntention(id, uid)
        }
    }

    /** Rituals about only this person are deleted; shared Rituals lose them (a Ritual never has nobody). */
    private suspend fun dropRitualsOf(uid: String) {
        dao.anchorsOf(uid).forEach { id ->
            if (dao.anchorPeopleCount(id) <= 1) { dao.deleteAnchorLinks(id); dao.deleteAnchor(id) } else dao.unlinkAnchor(id, uid)
        }
    }

    // ---------------------------------------------------------------- Rituals (docs/RIO_RITUALS_CONTRACT.md)
    // Passive relationship context, never tasks. Every write is your own action; nothing records whether one happened.

    fun observeRituals(): Flow<List<Ritual>> =
        kotlinx.coroutines.flow.combine(dao.observeAnchors(), dao.observeAnchorPeople()) { rows, links ->
            val who = links.groupBy({ it.anchorId }, { it.personUid })
            rows.map { it.toRitual(who[it.id].orEmpty().toSet()) }
        }

    /** A new Ritual: your words, about one or more people, with a rhythm. Blank text, or nobody, adds nothing. */
    suspend fun addRitual(text: String, personUids: Set<String>, rhythm: RitualRhythmChoice, now: Long = System.currentTimeMillis()): Long? {
        val t = Ritual.clean(text) ?: return null
        val who = personUids.filter { it.isNotBlank() }
        if (who.isEmpty()) return null
        return db.withTransaction {
            val id = dao.insertAnchor(rhythm.applyTo(AnchorEntity(text = t, rhythm = "NONE", weekday = null, dayOfMonth = null, month = null, day = null,
                lifeMomentUid = null, createdAt = now, editedAt = now)))
            who.forEach { dao.linkAnchor(AnchorPersonEntity(id, it)) }
            id
        }
    }

    suspend fun editRitualText(id: Long, text: String, now: Long = System.currentTimeMillis()) = db.withTransaction {
        val t = Ritual.clean(text) ?: return@withTransaction
        dao.anchor(id)?.let { dao.updateAnchor(it.copy(text = t, editedAt = now)) }
    }

    suspend fun setRitualRhythm(id: Long, rhythm: RitualRhythmChoice, now: Long = System.currentTimeMillis()) = db.withTransaction {
        dao.anchor(id)?.let { dao.updateAnchor(rhythm.applyTo(it).copy(editedAt = now)) }
    }

    /** Archived is simply archived: not "done", "failed" or "stopped". */
    suspend fun setRitualArchived(id: Long, archived: Boolean, now: Long = System.currentTimeMillis()) = dao.setAnchorArchived(id, archived, now)

    suspend fun deleteRitual(id: Long) = db.withTransaction { dao.deleteAnchorLinks(id); dao.deleteAnchor(id) }

    suspend fun shareRitual(id: Long, uid: String) { if (uid.isNotBlank() && dao.anchor(id) != null) dao.linkAnchor(AnchorPersonEntity(id, uid)) }

    /** A Ritual is always about someone: the last person can't be removed (delete the Ritual instead). */
    suspend fun unshareRitual(id: Long, uid: String) = db.withTransaction { if (dao.anchorPeopleCount(id) > 1) dao.unlinkAnchor(id, uid) }

    /** Writes a rhythm choice onto a stored Ritual, clearing every field another rhythm used. */
    private fun RitualRhythmChoice.applyTo(e: AnchorEntity): AnchorEntity {
        val clear = e.copy(weekday = null, dayOfMonth = null, month = null, day = null, lifeMomentUid = null)
        return when (this) {
            RitualRhythmChoice.NowAndThen -> clear.copy(rhythm = Rhythm.NONE.name)
            is RitualRhythmChoice.Weekly -> clear.copy(rhythm = Rhythm.WEEKLY.name, weekday = weekday.coerceIn(1, 7))
            is RitualRhythmChoice.Monthly -> clear.copy(rhythm = Rhythm.MONTHLY.name, dayOfMonth = dayOfMonth?.coerceIn(1, 31))
            is RitualRhythmChoice.Yearly -> clear.copy(rhythm = Rhythm.YEARLY.name, month = month.coerceIn(1, 12), day = day.coerceIn(1, 31))
            is RitualRhythmChoice.YearlyOn -> clear.copy(rhythm = Rhythm.YEARLY.name, lifeMomentUid = lifeMomentUid)
        }
    }

    private fun AnchorEntity.toRitual(people: Set<String>) = Ritual(id, text,
        Rhythm.entries.firstOrNull { it.name == rhythm } ?: Rhythm.NONE, weekday, dayOfMonth, month, day, lifeMomentUid, archived, people, createdAt, editedAt)

    // ---------------------------------------------------------------- Relationship Intentions (A8): your words, literally

    fun observeIntentions(): Flow<List<RelationshipIntention>> =
        kotlinx.coroutines.flow.combine(dao.observeIntentions(), dao.observeIntentionPeople()) { rows, links ->
            val byIntention = links.groupBy({ it.intentionId }, { it.personUid })
            rows.map { RelationshipIntention(it.id, it.text, it.status == ARCHIVED, byIntention[it.id].orEmpty().toSet(), it.createdAt, it.editedAt, it.uid) }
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

    suspend fun deleteIntention(id: Long) = db.withTransaction {
        dao.intention(id)?.let { dao.deleteSuggestionSuppressionsOfIntention(it.uid) }
        dao.deleteIntentionLinks(id); dao.deleteIntention(id)
    }

    suspend fun linkIntention(id: Long, uid: String) { if (uid.isNotBlank() && dao.intention(id) != null) dao.linkIntention(IntentionPersonEntity(id, uid)) }

    /** An Intention is always about someone: the last person can't be unlinked (delete the Intention instead). */
    suspend fun unlinkIntention(id: Long, uid: String) = db.withTransaction {
        if (dao.intentionPeopleCount(id) > 1) { dao.intention(id)?.let { dao.deleteSuggestionSuppressionsOfPair(it.uid, uid) }; dao.unlinkIntention(id, uid) }
    }

    // ---------------------------------------------------------------- P3-G1: Relationship Suggestions (your choices only)
    // Nothing here makes, stores or counts a suggestion: a suggestion is computed when Person Detail is open
    // (RelationshipSuggestions.pick). Only your "Not now" / "Not from this" choices are kept, keyed by person and Intention.

    fun observeSuggestionSuppressions(): Flow<List<SuggestionSuppression>> =
        dao.observeSuggestionSuppressions().map { rows -> rows.mapNotNull { it.toDomain() } }

    /** "Not now" on local date [today]: that suggestion stays back until today + 7 and may return on that date (P3-D66/67). */
    suspend fun notNow(personUid: String, intentionUid: String, today: LocalDate, now: Long = System.currentTimeMillis()) {
        if (personUid.isBlank() || intentionUid.isBlank()) return
        dao.upsertSuggestionSuppression(RelationshipSuggestionSuppressionEntity(personUid, intentionUid, SuggestionSuppressionKind.NOT_NOW.name,
            RelationshipSuggestions.notNowUntil(today).toString(), now))
    }

    /** "Not from this": this Intention no longer surfaces for this person until you undo it. */
    suspend fun notFromThis(personUid: String, intentionUid: String, now: Long = System.currentTimeMillis()) {
        if (personUid.isBlank() || intentionUid.isBlank()) return
        dao.upsertSuggestionSuppression(RelationshipSuggestionSuppressionEntity(personUid, intentionUid, SuggestionSuppressionKind.NOT_FROM_THIS.name, null, now))
    }

    /** Undo one "Not from this". There is no early undo for "Not now" (P3-D68): it simply ends on its date. */
    suspend fun undoNotFromThis(personUid: String, intentionUid: String) =
        dao.deleteSuggestionSuppression(personUid, intentionUid, SuggestionSuppressionKind.NOT_FROM_THIS.name)

    /** Retention (contract §11.3): a "Not now" whose date is reached has no purpose left and is physically removed. */
    suspend fun deleteEndedNotNow(today: LocalDate) = dao.deleteEndedNotNow(today.toString())

    private fun RelationshipSuggestionSuppressionEntity.toDomain(): SuggestionSuppression? {
        val k = SuggestionSuppressionKind.entries.firstOrNull { it.name == kind } ?: return null
        return SuggestionSuppression(personUid, intentionUid, k, untilLocalDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() })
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
