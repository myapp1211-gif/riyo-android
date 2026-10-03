package com.riyo.app.data.repository

import com.riyo.app.data.local.BlindPeriodEntity
import com.riyo.app.data.local.LivenessEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.engine.Visibility
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Contract v4, Decision 9: liveness transitions and the last confirmed sign of life, persisted as content-free rows,
 * and every unobserved interval recorded. Riyo never learns from these intervals: they are facts about Riyo, not you.
 *
 * @param notify posts the one trust notification for a loss (the caller decides how; tests capture it)
 * @param inRiyo whether the user is in Riyo right now (then no notification: they can see the state)
 */
class VisibilityRepository(
    db: RiyoDatabase,
    private val notify: (BlindPeriod) -> Unit = {},
    private val inRiyo: () -> Boolean = { false },
) {
    private val dao = db.visibility()
    private val lock = Mutex()

    suspend fun lastAliveAt(): Long? = dao.liveness()?.lastAliveAt

    /**
     * A sign of life from the listener while bound (its heartbeat, or a notification callback). If the previous sign of
     * life is older than [Visibility.ALIVE_STALE_MS], Riyo had no evidence in between: that interval is recorded as an
     * UNEXPLAINED unobserved period (an OEM freeze, the process starved, anything Android did not report) and goes
     * through the normal 10/30-minute ladder. It is never treated as healthy, and it never claims notifications were
     * lost: it says Riyo could not see. Returns the recorded period, or null.
     */
    suspend fun alive(now: Long = System.currentTimeMillis()): BlindPeriod? = lock.withLock {
        val previous = dao.liveness()
        val recorded = previous?.takeIf { dao.openPeriod() == null && now - it.lastAliveAt > Visibility.ALIVE_STALE_MS }?.let { p ->
            val gap = BlindPeriodEntity(start = p.lastAliveAt, end = now, reason = REASON_UNEXPLAINED)
            gap.copy(id = dao.insertPeriod(gap))
        }
        dao.setLiveness(LivenessEntity(lastAliveAt = now, connected = true, updatedAt = now))
        recorded?.let { trustLocked(it, now) }?.toDomain()
    }

    /**
     * The listener is bound again. Ends the open unobserved interval; or, if Riyo stopped without being told (process
     * killed, phone off), records the interval since the last sign of life. Then the trust rule runs (retrospectively).
     */
    suspend fun onConnected(now: Long = System.currentTimeMillis()): BlindPeriod? = lock.withLock {
        val open = dao.openPeriod()
        val closed = when {
            open != null -> open.copy(end = now).also { dao.updatePeriod(it) }
            else -> dao.liveness()?.lastAliveAt?.takeIf { now - it > Visibility.HEARTBEAT_MS }?.let { since ->
                val p = BlindPeriodEntity(start = since, end = now, reason = REASON_UNOBSERVED)
                p.copy(id = dao.insertPeriod(p))
            }
        }
        dao.setLiveness(LivenessEntity(lastAliveAt = now, connected = true, updatedAt = now))
        closed?.let { trustLocked(it, now) }?.toDomain()
    }

    /** Android unbound the listener (or access was turned off). Opens an unobserved interval. */
    suspend fun onDisconnected(now: Long = System.currentTimeMillis(), reason: String = REASON_DISCONNECTED): BlindPeriod = lock.withLock {
        val open = dao.openPeriod()
        val p = open ?: BlindPeriodEntity(start = now, end = null, reason = reason, suppressed = inRiyo()).let { it.copy(id = dao.insertPeriod(it)) }
        dao.liveness()?.let { dao.setLiveness(it.copy(connected = false, updatedAt = now)) }
        p.toDomain()
    }

    /** The 30-minute check for a loss still in progress (alarm), or any recovered one not yet decided. */
    suspend fun checkTrust(now: Long = System.currentTimeMillis()) = lock.withLock {
        val p = dao.openPeriod() ?: dao.periodsSince(now - Visibility.NOTICE_LIFETIME_MS).firstOrNull() ?: return@withLock
        trustLocked(p, now)
    }

    private suspend fun trustLocked(p: BlindPeriodEntity, now: Long): BlindPeriodEntity {
        if (!Visibility.trustDue(p.toDomain(), now, inRiyo())) return p
        val marked = p.copy(notified = true)
        dao.updatePeriod(marked)                                  // once per loss, even if posting fails
        runCatching { notify(marked.toDomain()) }
        return marked
    }

    suspend fun markNoticeSeen(id: Long) = lock.withLock { dao.period(id)?.let { dao.updatePeriod(it.copy(noticeSeen = true)) } }
    suspend fun dismissNotice(id: Long) = lock.withLock { dao.period(id)?.let { dao.updatePeriod(it.copy(noticeSeen = true, noticeDismissed = true)) } }

    fun observePeriods(since: Long): Flow<List<BlindPeriod>> = dao.observePeriodsSince(since).map { rows -> rows.map { it.toDomain() } }
    suspend fun periods(since: Long): List<BlindPeriod> = dao.periodsSince(since).map { it.toDomain() }

    /** Diagnostics retention: 30 days rolling (Decision 5). */
    suspend fun prune(now: Long = System.currentTimeMillis()) = dao.deletePeriodsBefore(now - 30 * 86_400_000L)

    private fun BlindPeriodEntity.toDomain() = BlindPeriod(id, start, end, reason, notified, noticeSeen, noticeDismissed, suppressed)

    companion object {
        const val REASON_DISCONNECTED = "DISCONNECTED"
        const val REASON_UNOBSERVED = "UNOBSERVED"
        /** No evidence of life for longer than [Visibility.ALIVE_STALE_MS] while Android reported the listener bound. */
        const val REASON_UNEXPLAINED = com.riyo.app.domain.engine.Visibility.REASON_PAUSED_BY_PHONE
    }
}
