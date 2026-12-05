package com.riyo.app.data.repository

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import androidx.room.withTransaction
import com.riyo.app.data.local.LioCandidateEntity
import com.riyo.app.data.local.LioMemoryEntity
import com.riyo.app.data.local.MomentLabelEntity
import com.riyo.app.data.local.UserLabelEntity
import com.riyo.app.domain.lio.LabelKind
import com.riyo.app.domain.lio.MomentTime
import com.riyo.app.domain.lio.TimeSource
import com.riyo.app.domain.lio.UserLabel
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.domain.lio.CalendarSignal
import com.riyo.app.domain.lio.CandidateEngine
import com.riyo.app.domain.lio.CandidateState
import com.riyo.app.domain.lio.ConfirmationSource
import com.riyo.app.domain.lio.ExperienceType
import com.riyo.app.domain.lio.LioHistory
import com.riyo.app.domain.lio.LioMemory
import com.riyo.app.domain.lio.LioPrefs
import com.riyo.app.domain.lio.LioSignals
import com.riyo.app.domain.lio.MomentCandidate
import com.riyo.app.domain.lio.MomentEvidence
import com.riyo.app.domain.lio.MomentMeaning
import com.riyo.app.domain.lio.MomentMarks
import com.riyo.app.domain.lio.PaymentSignal
import com.riyo.app.domain.lio.PlaceCategory
import com.riyo.app.domain.lio.Rating
import com.riyo.app.domain.lio.Reason
import com.riyo.app.domain.lio.Reliability
import com.riyo.app.domain.lio.RepeatIntent
import com.riyo.app.domain.lio.SignalType
import com.riyo.app.domain.lio.Strength
import com.riyo.app.domain.lio.ValueTag
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.ZoneId

/** Calendar instances in a window, reduced to time + derived kind on the phone. Read on demand only. */
fun interface CalendarSource { fun between(from: Long, to: Long): List<CalendarSignal> }

class AndroidCalendarSource(private val context: Context) : CalendarSource {
    fun permitted() = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
    override fun between(from: Long, to: Long): List<CalendarSignal> {
        if (!permitted()) return emptyList()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, from); ContentUris.appendId(it, to) }.build()
        return runCatching {
            context.contentResolver.query(uri, arrayOf(CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.TITLE,
                CalendarContract.Instances.ALL_DAY), null, null, null)?.use { c ->
                buildList {
                    while (c.moveToNext()) {
                        if (c.getInt(3) == 1) continue   // all-day entries say nothing about a moment
                        // The title is read only to derive a kind here, and never stored.
                        add(CalendarSignal(c.getLong(0), c.getLong(1), LioSignals.calendarKind(c.getString(2))))
                    }
                }
            }.orEmpty()
        }.getOrDefault(emptyList())
    }
}

/**
 * Lio storage and the scan that turns real signals into candidates (docs/LIO_ARCHITECTURE.md).
 * Reads only what Riyo already has (payment notifications) and, if the user allowed it, the calendar.
 * XF-02: no screen or unlock periods are read, at the scan or at a confirm. Nothing leaves the phone.
 */
class LioRepository(
    private val db: RiyoDatabase,
    private val settings: SettingsRepository,
    private val notifications: suspend () -> List<RiyoNotification>,
    private val calendar: CalendarSource,
) {
    private val dao = db.lio()
    private val lock = Mutex()

    fun observeOpen(): Flow<List<MomentCandidate>> = dao.observeOpen().map { rows -> rows.map { it.toDomain() } }
    /** Moments with your labels attached (2B-lite). Labels are user content: shown in Lio only, never read by an engine. */
    fun observeMemories(): Flow<List<LioMemory>> =
        kotlinx.coroutines.flow.combine(dao.observeMemories(), dao.observeMomentLabels(), dao.observeLabels()) { rows, links, labels ->
            val byId = labels.associateBy { it.id }
            val linksOf = links.groupBy { it.memoryId }
            rows.map { r -> r.toDomain().copy(labels = linksOf[r.id].orEmpty().mapNotNull { l -> byId[l.labelId]?.toDomain() }) }
        }
    suspend fun memories(): List<LioMemory> = dao.memories().map { it.toDomain() }
    /** Contract v2.3 #52: when each kept Moment happened, and nothing else (Riyo Year counts them; it never sees their words). */
    fun observeMomentTimes(): Flow<List<Long>> = dao.observeMemories().map { rows -> rows.map { it.start } }
    /** Your labels as reusable chips, most recently used first (B5). */
    fun observeLabels(): Flow<List<com.riyo.app.domain.lio.UserLabel>> = dao.observeLabels().map { rows -> rows.map { it.toDomain() } }

    suspend fun prefs(): LioPrefs {
        val s = settings.current()
        return LioPrefs(s.lioEnabled, s.lioPayments, s.lioIdle, s.lioCalendar, mutedPlaces = s.noticedDeclined.filter { it.startsWith("lio:place:") }.toSet())
    }

    /** One pass: expire, detect, prune. Cheap; run when Riyo opens, when the Lio page opens, and every half hour while Riyo is on screen. */
    suspend fun scan(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Int = lock.withLock {
        withContext(Dispatchers.IO) {
            val prefs = prefs()
            val history = dao.candidatesSince(now - 120 * DAY).map { it.toDomain() }
            history.filter { it.open }.forEach { c -> CandidateEngine.expire(c, now).takeIf { it.state != c.state }?.let { dao.updateCandidate(it.toEntity()) } }
            dao.pruneClosed(now - 90 * DAY)
            if (!prefs.enabled) return@withContext 0
            val from = now - CandidateEngine.LOOKBACK_MS - 4 * HOUR
            val payments = notifications().filter { !it.isDemo && it.postedAt >= from && it.event?.type == EventType.DEBIT && !it.event.counterparty.isNullOrBlank() }
                .map { PaymentSignal(it.postedAt, it.event!!.counterparty!!, it.appName) }
            if (payments.isEmpty()) return@withContext 0
            val cal = if (prefs.calendar) calendar.between(from, now) else emptyList()
            val fresh = CandidateEngine.detect(payments, cal, LioHistory(memories(), history), prefs, now, zone, salt())
            if (fresh.isNotEmpty()) dao.insertCandidates(fresh.map { it.toEntity() })
            fresh.count { it.open }
        }
    }

    // ---------------------------------------------------------------- answers

    /**
     * SA16: while Lio is off, no candidate is confirmed, rejected, ignored or reopened. Each of those answers is refused here,
     * before anything is read or written, so no caller can go around the rule; the refusal is the same "nothing happened"
     * result the answer already had (null, or false for [ignore] and [reopen]).
     */
    private suspend fun lioOn(): Boolean = settings.current().lioEnabled

    /** Yes / a chosen kind: the memory is created and the candidate closed (its evidence summarised, then dropped). Null while Lio is off (SA16). */
    suspend fun confirm(candidateId: Long, type: ExperienceType, source: ConfirmationSource, now: Long = System.currentTimeMillis()): Long? {
        if (!lioOn()) return null
        return confirmOpen(candidateId, type, source, now)
    }

    private suspend fun confirmOpen(candidateId: Long, type: ExperienceType, source: ConfirmationSource, now: Long): Long? = db.withTransaction {
        val c = dao.candidate(candidateId)?.toDomain()?.takeIf { it.open } ?: return@withTransaction null
        val id = dao.insertMemory(CandidateEngine.confirm(c, type, source, now).toEntity())
        dao.updateCandidate(c.copy(state = CandidateState.CONFIRMED, evidence = emptyList(), updatedAt = now).toEntity())
        id
    }

    /** "No" or "Just passing by": not that; the place counts down next time. Null, changing nothing, while Lio is off (SA16). */
    suspend fun reject(candidateId: Long, now: Long = System.currentTimeMillis()): MomentCandidate? {
        if (!lioOn()) return null
        return close(candidateId, CandidateState.REJECTED, now)
    }

    /**
     * "Ignore": never asked again; two ignores at one place mute it (kept as a hash). True when this ignore muted the place.
     * False, writing no IGNORED state and no mute, while Lio is off (SA16).
     */
    suspend fun ignore(candidateId: Long, now: Long = System.currentTimeMillis()): Boolean = ignoreOrNull(candidateId, now) == true

    /**
     * [ignore], telling a refusal apart for the screens: null when nothing was ignored (Lio is off, SA16, checked before
     * anything is read or written; or the candidate is no longer open), otherwise whether this ignore muted the place.
     */
    suspend fun ignoreOrNull(candidateId: Long, now: Long = System.currentTimeMillis()): Boolean? {
        if (!lioOn()) return null
        val c = close(candidateId, CandidateState.IGNORED, now) ?: return null
        val history = dao.candidatesSince(now - 120 * DAY).map { it.toDomain() }
        if (CandidateEngine.shouldMute(c.placeKey, history)) { settings.declineNoticed(CandidateEngine.placeHash(salt(), c.placeKey)); return true }
        return false
    }

    /**
     * Undo for reject/ignore: the candidate is asked again (evidence is gone, so it shows its place and time). Returns false,
     * changing nothing, while Lio is off (SA16) or when there is no such candidate.
     */
    suspend fun reopen(candidateId: Long): Boolean {
        if (!lioOn()) return false
        val row = dao.candidate(candidateId) ?: return false
        dao.updateCandidate(row.copy(state = CandidateState.CANDIDATE.name, updatedAt = System.currentTimeMillis()))
        return true
    }

    private suspend fun close(id: Long, state: CandidateState, now: Long): MomentCandidate? {
        val c = dao.candidate(id)?.toDomain()?.takeIf { it.open } ?: return null
        dao.updateCandidate(c.copy(state = state, evidence = emptyList(), updatedAt = now).toEntity())
        return c
    }

    /**
     * "Log a moment": something you chose to remember, in a few seconds. Only its meaning is needed;
     * your words and "would you do it again" are optional. No place, no photo, nothing inferred: it is
     * USER_CONFIRMED and timed now. Works whether or not Lio's questions are on.
     */
    suspend fun log(meaning: MomentMeaning, words: String? = null, again: RepeatIntent? = null, now: Long = System.currentTimeMillis(),
                    zone: ZoneId = ZoneId.systemDefault()): Long =
        dao.insertMemory(LioMemory(start = now, end = now, placeKey = null, placeLabel = null, experienceType = ExperienceType.OTHER, category = null,
            repeatIntent = again, notes = words?.trim()?.take(MAX_WORDS)?.ifBlank { null }, evidenceSummary = "",
            confirmationSource = ConfirmationSource.MANUAL, createdAt = now, updatedAt = now, meaning = meaning,
            occurredOffsetMinutes = offsetMinutes(now, zone), timeSource = TimeSource.RECORDED_NOW).toEntity())

    suspend fun setMeaning(memoryId: Long, m: MomentMeaning) = editMemory(memoryId) { it.copy(meaning = m) }
    /** The description (B2: your former "words"). */
    suspend fun setWords(memoryId: Long, words: String?) = editMemory(memoryId) { it.copy(notes = words?.trim()?.take(MAX_WORDS)?.ifBlank { null }) }

    // ---------------------------------------------------------------- 2B-lite: title, occurred time, labels (all optional, B6)

    /** Your optional title (B2). Blank clears it. Never generated, never read by anything but Lio's display. */
    suspend fun setTitle(memoryId: Long, title: String?) = editMemory(memoryId) { it.copy(title = title?.trim()?.take(MomentTime.MAX_TITLE)?.ifBlank { null }) }

    /**
     * When it happened (B3, owner A/B): never in the future, never more than 7 days before the moment was recorded; the
     * window is fixed by [LioMemory.createdAt], so edits never extend it. Provenance is untouched (a confirmed moment stays
     * "you confirmed"). Returns false, changing nothing, when [at] is outside the window.
     */
    suspend fun setOccurredAt(memoryId: Long, at: Long, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val row = dao.memory(memoryId) ?: return false
        val m = row.toDomain()
        if (!MomentTime.allowed(at, m.createdAt, now)) return false
        dao.updateMemory(m.copy(start = at, end = at + (m.end - m.start), occurredOffsetMinutes = offsetMinutes(at, zone),
            timeSource = TimeSource.USER_ENTERED, updatedAt = now).toEntity().copy(uid = row.uid))
        return true
    }

    /**
     * Gives a moment your Place or Activity label (one of each, owner E). Typing a label's exact text again reuses it; a
     * new text makes a new label. Nothing else ever creates or matches a label (B5). Returns the label's id, or null.
     */
    suspend fun setLabel(memoryId: Long, kind: LabelKind, text: String, now: Long = System.currentTimeMillis()): Long? = db.withTransaction {
        val clean = text.trim().replace(Regex("\\s+"), " ").take(MomentTime.MAX_LABEL)
        if (clean.isEmpty() || dao.memory(memoryId) == null) return@withTransaction null
        val key = clean.lowercase()
        val id = dao.labelByKey(kind.name, key)?.id ?: dao.insertLabel(UserLabelEntity(kind = kind.name, text = clean, textKey = key, createdAt = now, lastUsedAt = now))
        dao.touchLabel(id, now)
        dao.setMomentLabel(MomentLabelEntity(memoryId, kind.name, id))
        id
    }

    /** Reuses one of your labels (a chip) on a moment. */
    suspend fun useLabel(memoryId: Long, labelId: Long, now: Long = System.currentTimeMillis()): Boolean = db.withTransaction {
        val l = dao.label(labelId) ?: return@withTransaction false
        if (dao.memory(memoryId) == null) return@withTransaction false
        dao.touchLabel(labelId, now)
        dao.setMomentLabel(MomentLabelEntity(memoryId, l.kind, labelId))
        true
    }

    /** Takes the label of [kind] off a moment; the label itself stays as a chip (B5). */
    suspend fun clearLabel(memoryId: Long, kind: LabelKind) = dao.clearMomentLabel(memoryId, kind.name)

    /** Deletes one of your labels everywhere (it is yours to delete; B5). */
    suspend fun deleteLabel(labelId: Long) = db.withTransaction { dao.deleteLinksOfLabel(labelId); dao.deleteLabel(labelId) }

    private fun offsetMinutes(at: Long, zone: ZoneId) = zone.rules.getOffset(java.time.Instant.ofEpochMilli(at)).totalSeconds / 60

    // ---------------------------------------------------------------- value loop + forgetting

    suspend fun rate(memoryId: Long, rating: Rating?) = editMemory(memoryId) { it.copy(rating = rating) }
    suspend fun setRepeat(memoryId: Long, r: RepeatIntent?) = editMemory(memoryId) { it.copy(repeatIntent = r) }
    suspend fun setTags(memoryId: Long, tags: Set<ValueTag>) = editMemory(memoryId) { it.copy(valueTags = tags) }
    suspend fun setType(memoryId: Long, t: ExperienceType) = editMemory(memoryId) { it.copy(experienceType = t) }

    private suspend fun editMemory(id: Long, f: (LioMemory) -> LioMemory) {
        val row = dao.memory(id) ?: return
        // Carry the stored uid so a full-row update never tries to change it (IdentityTriggers).
        dao.updateMemory(f(row.toDomain()).copy(updatedAt = System.currentTimeMillis()).toEntity().copy(uid = row.uid))
    }

    /**
     * "Forget this moment": gone with its label links (the labels stay as your chips), with undo by [restore]. The 2A
     * delete trigger takes its evidence with it. Signed Lio Stage 1A R7 (PC-Q4, N07): its star, its left-out marks and its
     * collection memberships go in the same transaction, and come back with it for Undo (DEL-Q1a).
     */
    suspend fun forget(memoryId: Long): LioMemory? = db.withTransaction {
        val m = dao.memory(memoryId)?.toDomain() ?: return@withTransaction null
        val links = dao.momentLabels(memoryId).mapNotNull { l -> dao.label(l.labelId)?.toDomain() }
        val marks = dropMarks(m.uid)
        dao.deleteLinksOfMemory(memoryId)
        db.momentPeople().deleteOfMoment(memoryId)
        dao.deleteMemory(memoryId)
        m.copy(labels = links, marks = marks)
    }

    /** Stage 1A clean-up for one Moment, inside the caller's transaction: its star, left-out marks and memberships, read then deleted. */
    private suspend fun dropMarks(uid: String): MomentMarks {
        if (uid.isBlank()) return MomentMarks.NONE
        val centre = db.lioCentre()
        val marks = MomentMarks(centre.starOf(uid) != null, centre.exclusionsOf(uid).toSet(), centre.collectionsOf(uid).toSet())
        centre.deleteStar(uid); centre.deleteExclusionsOf(uid); centre.deleteMembershipsOf(uid)
        return marks
    }

    // ---------------------------------------------------------------- Gate 4: who a Moment involved (your choice only)

    /** memoryId → the Core Person uids you linked. Never read by Tio, the Mirror or evidence. */
    fun observePeopleLinks(): Flow<Map<Long, Set<String>>> =
        db.momentPeople().observeAll().map { rows -> rows.groupBy({ it.memoryId }, { it.personUid }).mapValues { it.value.toSet() } }

    suspend fun peopleOf(memoryId: Long): List<String> = db.momentPeople().peopleOf(memoryId)

    /** You chose this person for this Moment. Riyo never links anyone by reading the Moment's words. */
    suspend fun linkPerson(memoryId: Long, personUid: String) {
        // Only an ACTIVE person can be linked: a sealed, purged or unknown uid is refused (nothing is written).
        if (personUid.isBlank() || dao.memory(memoryId) == null) return
        db.withTransaction {
            if (db.people().people().any { it.uid == personUid }) db.momentPeople().link(com.riyo.app.data.local.MomentPersonEntity(memoryId, personUid))
        }
    }

    suspend fun unlinkPerson(memoryId: Long, personUid: String) = db.momentPeople().unlink(memoryId, personUid)

    /** Undo of [forget]: the people you had linked, if they still exist (the person's purge may have run since). */
    suspend fun relinkPeople(memoryId: Long, personUids: List<String>) = db.withTransaction {
        val alive = db.people().people().map { it.uid }.toSet()
        personUids.filter { it in alive }.forEach { db.momentPeople().link(com.riyo.app.data.local.MomentPersonEntity(memoryId, it)) }
    }

    /**
     * Deleting a person with "Also delete the Moments only they were part of" (locked §5): Moments whose ONLY linked person
     * is them are forgotten now; Moments shared with others are kept (they just lose this person at the purge). Moment
     * text is never edited. Returns how many were forgotten.
     */
    suspend fun forgetMomentsOnlyWith(personUid: String, forgotUids: MutableList<String>? = null): Int = db.withTransaction {
        val only = db.momentPeople().momentsOf(personUid).filter { db.momentPeople().count(it) == 1 }
        // Signed Lio Stage 1A R7 (DEL-Q1c, N10): the same clean-up as Forget, in this transaction; there is no Undo here.
        // v1.1: [forgotUids] tells the caller which Moments went, so their photos go too.
        only.forEach { id -> db.lioCentre().uidOfMoment(id)?.let { forgotUids?.add(it); dropMarks(it) }; dao.deleteLinksOfMemory(id); db.momentPeople().deleteOfMoment(id); dao.deleteMemory(id) }
        only.size
    }

    /**
     * Undo of [forget]: the same Moment comes back, one record, with its old id and its old uid (OQ-8 answer, N09), so its
     * star, left-out marks and memberships find it again; no id is given to any other record. A collection deleted in the
     * meantime is not recreated (DEL-Q1a), and a label deleted in the meantime is not brought back.
     */
    suspend fun restore(m: LioMemory) = db.withTransaction {
        val id = dao.insertMemory(m.toEntity())
        m.labels.forEach { l -> if (dao.label(l.id) != null) dao.setMomentLabel(MomentLabelEntity(id, l.kind.name, l.id)) }
        val uid = m.uid
        if (uid.isNotBlank()) {
            val centre = db.lioCentre()
            if (m.marks.starred) centre.insertStar(com.riyo.app.data.local.MemoryStarEntity(uid))
            m.marks.leftOut.forEach { k -> centre.insertExclusion(com.riyo.app.data.local.BookExclusionEntity(k, uid)) }
            m.marks.collections.forEach { c -> if (centre.collection(c) != null) centre.insertMember(com.riyo.app.data.local.CollectionMemberEntity(c, uid)) }
        }
        id
    }

    /**
     * Forget everything Lio has (owner C): memories, your labels and their links, candidates and muted places. Each
     * deleted memory's 2A evidence follows through the delete trigger (deletion contract). Signed Lio Stage 1A R7 (DEL-Q1b,
     * N06): also every collection, membership, star and left-out mark, in the same transaction; the Experience Book settings
     * are kept (DEL-Q2).
     */
    suspend fun forgetAll() {
        db.withTransaction {
            dao.clearMomentLabels(); db.momentPeople().clear(); dao.clearLabels(); dao.clearMemories(); dao.clearCandidates()
            db.lioCentre().let { c -> c.clearStars(); c.clearExclusions(); c.clearMembers(); c.clearCollections() }
        }
        settings.clearNoticed("lio:place:")
    }

    /** Diagnostics: counts only. */
    suspend fun counts(now: Long = System.currentTimeMillis()): Map<String, Int> {
        val c = dao.candidatesSince(now - 120 * DAY)
        return c.groupingBy { it.state.lowercase() }.eachCount().mapKeys { "candidates_${it.key}" } + ("memories" to dao.memories().size)
    }

    private suspend fun salt(): String = settings.lifeSeed().toString()

    // ---------------------------------------------------------------- mapping (simple delimited text, no content beyond labels)

    private fun LioCandidateEntity.toDomain() = MomentCandidate(id, key, start, end, placeKey, placeLabel, enumOr(category, PlaceCategory.OTHER),
        guess?.let { enumOr(it, ExperienceType.OTHER) }, enumOr(strength, Strength.MODERATE), decodeReasons(reasons), decodeEvidence(evidence),
        enumOr(state, CandidateState.EXPIRED), returnAfterDays, returnNote, createdAt, updatedAt, expiresAt)

    private fun MomentCandidate.toEntity() = LioCandidateEntity(id, key, start, end, placeKey, placeLabel, category.name, guess?.name, strength.name,
        encodeReasons(reasons), encodeEvidence(evidence), state.name, returnAfterDays, returnNote, createdAt, updatedAt, expiresAt)

    private fun LioMemoryEntity.toDomain() = LioMemory(id, start, end, placeKey, placeLabel, enumOr(experienceType, ExperienceType.OTHER),
        category?.let { enumOr(it, PlaceCategory.OTHER) }, valueTags.split(',').filter { it.isNotBlank() }.mapNotNull { runCatching { ValueTag.valueOf(it) }.getOrNull() }.toSet(),
        rating?.let { enumOr(it, Rating.OKAY) }, repeatIntent?.let { enumOr(it, RepeatIntent.MAYBE) }, notes, evidenceSummary,
        enumOr(confirmationSource, ConfirmationSource.MANUAL), phoneActiveMin, unlocks, createdAt, updatedAt,
        meaning?.let { runCatching { MomentMeaning.valueOf(it) }.getOrNull() },
        title = title, occurredOffsetMinutes = occurredOffsetMinutes, timeSource = timeSource?.let { runCatching { TimeSource.valueOf(it) }.getOrNull() }, uid = uid)

    /** Labels are not part of the row: they live in `moment_labels`. A Moment not stored yet (blank uid) is given a new random uid. */
    private fun LioMemory.toEntity() = LioMemoryEntity(id, start, end, placeKey, placeLabel, experienceType.name, category?.name,
        valueTags.joinToString(",") { it.name }, rating?.name, repeatIntent?.name, notes, evidenceSummary, confirmationSource.name, phoneActiveMin, unlocks, createdAt, updatedAt, meaning?.name,
        title = title, occurredOffsetMinutes = occurredOffsetMinutes, timeSource = timeSource?.name, uid = uid.ifBlank { java.util.UUID.randomUUID().toString() })

    private fun UserLabelEntity.toDomain() = UserLabel(id, enumOr(kind, LabelKind.ACTIVITY), text)

    companion object {
        /** A moment, not a journal entry. */
        const val MAX_WORDS = 280
        private const val HOUR = 3_600_000L
        private const val DAY = 24 * HOUR
        private const val F = "\u001F"
        private const val R = "\u001E"

        internal fun encodeEvidence(list: List<MomentEvidence>): String = list.joinToString(R) { e ->
            listOf(e.type.name, e.source, e.start, e.end, e.reliability.name, e.observed, e.placeKey ?: "", e.placeLabel ?: "", e.category?.name ?: "",
                e.calendarKind?.name ?: "", e.activeMinutes?.toString() ?: "").joinToString(F) { it.toString().replace(F, " ").replace(R, " ") }
        }

        internal fun decodeEvidence(s: String): List<MomentEvidence> = if (s.isBlank()) emptyList() else s.split(R).mapNotNull { line ->
            val p = line.split(F)
            if (p.size < 11) return@mapNotNull null
            runCatching {
                MomentEvidence(SignalType.valueOf(p[0]), p[1], p[2].toLong(), p[3].toLong(), Reliability.valueOf(p[4]), p[5], p[6].ifBlank { null }, p[7].ifBlank { null },
                    p[8].takeIf { it.isNotBlank() }?.let { PlaceCategory.valueOf(it) }, p[9].takeIf { it.isNotBlank() }?.let { ExperienceType.valueOf(it) }, p[10].toIntOrNull())
            }.getOrNull()
        }

        internal fun encodeReasons(list: List<Reason>): String = list.joinToString(R) { listOf(it.code, it.points, it.text.replace(F, " ").replace(R, " ")).joinToString(F) }
        internal fun decodeReasons(s: String): List<Reason> = if (s.isBlank()) emptyList() else s.split(R).mapNotNull { l ->
            l.split(F).takeIf { it.size == 3 }?.let { Reason(it[0], it[1].toIntOrNull() ?: 0, it[2]) }
        }

        private inline fun <reified E : Enum<E>> enumOr(v: String, fallback: E): E = runCatching { enumValueOf<E>(v) }.getOrDefault(fallback)
    }
}
