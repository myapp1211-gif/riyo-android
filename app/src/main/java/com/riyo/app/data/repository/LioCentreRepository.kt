package com.riyo.app.data.repository

import androidx.room.withTransaction
import com.riyo.app.data.local.BookExclusionEntity
import com.riyo.app.data.local.CollectionEntity
import com.riyo.app.data.local.CollectionMemberEntity
import com.riyo.app.data.local.MemoryStarEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.domain.lio.Cadence
import com.riyo.app.domain.lio.LioCollection
import com.riyo.app.domain.lio.LioCollections
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.ZoneId

/**
 * Signed Lio Stage 1A R7 (IN-1 to IN-3): your stars, the Moments you left out of a book, your collections and their members,
 * and the five Experience Book settings (R7 and its signed nine-month amendment R2). Every mark points at a stored, confirmed
 * Moment by its uid; a possible moment (a candidate) is never a Moment, so it can't be starred, left out or added (PC-Q1
 * membership). Nothing here reads a Moment's words, labels or place, and nothing creates, fills, suggests, counts or ranks anything (PC-Q1b, PC-Q6).
 *
 * The clean-up when a Moment goes (Forget, its Undo, Forget all, and "also delete the Moments only they were part of") lives in
 * [LioRepository], inside each action's own transaction (PC-Q4c; SH-1 (7)).
 */
class LioCentreRepository(
    private val db: RiyoDatabase,
    private val settings: SettingsRepository,
    /** The phone's own date, injected so tests can fix it; the 9-month anchor year is worked out on it (nine-month amendment R2). */
    private val today: () -> java.time.LocalDate = { java.time.LocalDate.now() },
) {
    private val dao = db.lioCentre()

    fun observeStars(): Flow<Set<String>> = dao.observeStars().map { it.toSet() }
    /** Left-out marks as (book key, Moment uid). */
    fun observeLeftOut(): Flow<List<Pair<String, String>>> = dao.observeExclusions().map { rows -> rows.map { it.bookKey to it.memoryUid } }
    /** Your collections, in your order (PC-Q6a). */
    fun observeCollections(): Flow<List<LioCollection>> = dao.observeCollections().map { rows -> rows.map { LioCollection(it.id, it.uid, it.name, it.position) } }
    /** Collection id to the uids of its Moments. */
    fun observeMembers(): Flow<Map<Long, Set<String>>> =
        dao.observeMembers().map { rows -> rows.groupBy({ it.collectionId }, { it.memoryUid }).mapValues { it.value.toSet() } }

    private suspend fun isMoment(uid: String) = uid.isNotBlank() && dao.momentUid(uid) != null

    // ---------------------------------------------------------------- stars (W-N07)

    /** Star or remove the star. False, changing nothing, when [uid] is not a stored Moment. */
    suspend fun star(uid: String, on: Boolean): Boolean = db.withTransaction {
        if (!isMoment(uid)) return@withTransaction false
        if (on) dao.insertStar(MemoryStarEntity(uid)) else dao.deleteStar(uid)
        true
    }

    // ---------------------------------------------------------------- left out of a book (W-N08, W-N09)

    /** Leave a Moment out of the book [bookKey]: one row added, nothing deleted (T01, T04). False when [uid] is not a stored Moment. */
    suspend fun leaveOut(bookKey: String, uid: String): Boolean = db.withTransaction {
        if (!isMoment(uid) || bookKey.isBlank()) return@withTransaction false
        dao.insertExclusion(BookExclusionEntity(bookKey, uid))
        true
    }

    /** Bring it back, or delete an earlier book's mark: that one row goes; the Moment itself is untouched (T05). */
    suspend fun bringBack(bookKey: String, uid: String) = dao.deleteExclusion(bookKey, uid)

    // ---------------------------------------------------------------- collections (W-N14)

    /** A new collection, last in your order. Null for a blank name (PC-Q3a). Riyo never makes one by itself (PC-Q1b). */
    suspend fun create(name: String, now: Long = System.currentTimeMillis()): Long? {
        val clean = LioCollections.cleanName(name) ?: return null
        return db.withTransaction {
            val next = (dao.collections().maxOfOrNull { it.position } ?: -1) + 1
            dao.insertCollection(CollectionEntity(name = clean, position = next, createdAt = now))
        }
    }

    /** Your new name for it; a blank name changes nothing. No rename history is kept (PC-Q3a). */
    suspend fun rename(id: Long, name: String): Boolean {
        val clean = LioCollections.cleanName(name) ?: return false
        if (dao.collection(id) == null) return false
        dao.renameCollection(id, clean); return true
    }

    /** PC-Q4: the collection and its memberships go, in one transaction; every Moment stays. */
    suspend fun delete(id: Long) = db.withTransaction { dao.deleteMembersOf(id); dao.deleteCollection(id) }

    /** Your order, as given (drag, or Move up / Move down). Ids not in it keep their place after it. */
    suspend fun reorder(order: List<Long>) = db.withTransaction {
        val all = dao.collections().map { it.id }
        (order.filter { it in all } + all.filter { it !in order }).forEachIndexed { i, id -> dao.placeCollection(id, i) }
    }

    /** Adds Moments to a collection (one or several, PC-Q1c). Only stored Moments are added; returns how many rows were written. */
    suspend fun add(collectionId: Long, uids: List<String>): Int = db.withTransaction {
        if (dao.collection(collectionId) == null) return@withTransaction 0
        uids.distinct().filter { isMoment(it) }.onEach { dao.insertMember(CollectionMemberEntity(collectionId, it)) }.size
    }

    /** PC-Q4: only that one membership goes (N13). */
    suspend fun remove(collectionId: Long, uid: String) = dao.deleteMember(collectionId, uid)

    // ---------------------------------------------------------------- the Experience Book settings (IN-2)

    suspend fun setSchedule(on: Boolean) = settings.setExperienceBook(scheduleEnabled = on)
    /** A period choice from the five; "Choose dates" is never stored (C-10 a), so it never overwrites this. */
    suspend fun setCadence(c: Cadence) = settings.chooseBookPeriod(cadence = c.name, today = today())
    suspend fun setStartMonth(month: Int) = settings.chooseBookPeriod(startMonth = month, today = today())
    /** Your explicit choice of fallback zone (EB-Q6e). */
    suspend fun chooseFallback(id: String) { if (runCatching { ZoneId.of(id) }.isSuccess) settings.setExperienceBook(fallbackTz = id) }

    /** EB-Q6e: capture the fallback zone once (the phone's zone when the Experience Book is first read). Never changes a stored one. */
    suspend fun captureFallbackOnce(zone: ZoneId) {
        if (settings.current().ebFallbackTz == null) settings.setExperienceBook(fallbackTz = zone.id)
    }
}
