package com.riyo.app.data.repository

import com.riyo.app.data.local.BlindPeriodEntity
import com.riyo.app.data.local.LivenessEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.engine.LivenessModel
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
    /** 0.57.2: the phone's cumulative suspended time (elapsed minus uptime); read only to subtract sleep within ONE live process. */
    private val suspendedMs: () -> Long = { android.os.SystemClock.elapsedRealtime() - android.os.SystemClock.uptimeMillis() },
    /** 0.57.2: the app's recent process exits (ApplicationExitInfo), read only on a connect in a new process. */
    private val exits: suspend () -> List<LivenessModel.ExitRecord> = { emptyList() },
    /** 0.57.2: content-free ring log hook: (kind, minutes-or-seconds, detail). Never content. */
    private val ring: Ring = Ring.NONE,
    /** M-1 R2: false while a storage read has failed in this process. Then a connect is not a good start: a pause's period stays open. */
    private val readsOk: () -> Boolean = { true },
    /** M-1 R2: when storage reads failed in earlier processes (liveness ring times), for a pause whose open period could not be saved. */
    private val storagePauses: suspend () -> List<Long> = { emptyList() },
) {
    /** Content-free instrumentation sink (see service/LivenessLog). */
    interface Ring {
        fun blind(reason: String, minutes: Long)
        fun suspendNotCounted(minutes: Long)
        fun shortExit(seconds: Long)
        /** M-1 R2: a storage read failed at [at] (a time only). */
        fun storagePause(at: Long) {}
        companion object { val NONE = object : Ring { override fun blind(reason: String, minutes: Long) {}; override fun suspendNotCounted(minutes: Long) {}; override fun shortExit(seconds: Long) {} } }
    }

    /** In memory only: set while this process has written a sign of life. A dead process has none (then nothing is subtracted). */
    @Volatile private var marker: LivenessModel.ProcessMarker? = null
    /** Suspended time (ms) the last [alive] did not count as blind, in this live process; taken once by the listener's safety-net reconcile. */
    @Volatile private var sleepWakeMs = 0L
    fun takeSleepWake(): Long { val v = sleepWakeMs; sleepWakeMs = 0L; return v }
    private fun stamp(now: Long) { marker = LivenessModel.ProcessMarker(now, suspendedMs()) }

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
        val a = if (dao.openPeriod() == null) LivenessModel.onAlive(previous?.lastAliveAt, now, marker, suspendedMs()) else LivenessModel.Assessment(LivenessModel.Kind.NONE)
        val recorded = a.start?.let { start ->
            val gap = BlindPeriodEntity(start = start, end = now, reason = REASON_UNEXPLAINED)
            gap.copy(id = dao.insertPeriod(gap)).also { ring.blind("unexplained", (now - start) / 60_000L) }
        }
        if (a.kind == LivenessModel.Kind.SUSPEND_NOT_COUNTED) { ring.suspendNotCounted(a.suspendedIgnoredMs / 60_000L); sleepWakeMs = a.suspendedIgnoredMs } else sleepWakeMs = 0L
        dao.setLiveness(LivenessEntity(lastAliveAt = now, connected = true, updatedAt = now))
        stamp(now)
        recorded?.let { trustLocked(it, now) }?.toDomain()
    }

    /**
     * The listener is bound again. Ends the open unobserved interval; or, if Riyo stopped without being told (process
     * killed, phone off), records the interval since the last sign of life. Then the trust rule runs (retrospectively).
     */
    suspend fun onConnected(now: Long = System.currentTimeMillis()): BlindPeriod? = lock.withLock {
        // M-1 R2: a (re)connect while a storage read has failed is not a good start: the pause's period stays open, no sign of life saved.
        if (!readsOk()) return@withLock null
        val open = dao.openPeriod()
        val last = dao.liveness()?.lastAliveAt
        var assessment = LivenessModel.Assessment(LivenessModel.Kind.NONE)
        val closed = when {
            open != null -> open.copy(end = now).also { dao.updatePeriod(it); ring.blind("unbind", (now - it.start) / 60_000L) }
            else -> {
                // Exit records are only needed for a connect in a NEW process after a stale sign of life.
                val needExits = last != null && now - last > Visibility.HEARTBEAT_MS && marker?.aliveAt != last
                val list = if (needExits) runCatching { exits() }.getOrDefault(emptyList()) else emptyList()
                assessment = LivenessModel.onConnected(last, now, marker, suspendedMs(), list)
                // M-1 R2 fallback: a storage pause whose open period could not be saved counts from its first failure after the last
                // sign of life. One period only: the earlier of that and the model's start (never shorter than either).
                val paused = last?.let { l -> runCatching { storagePauses() }.getOrDefault(emptyList()).filter { it >= l && it < now }.minOrNull() }
                listOfNotNull(assessment.start, paused).minOrNull()?.let { since ->
                    val p = BlindPeriodEntity(start = since, end = now, reason = REASON_UNOBSERVED)
                    p.copy(id = dao.insertPeriod(p)).also {
                        ring.blind(if (assessment.kind == LivenessModel.Kind.DEATH) "death" else "unobserved", (now - since) / 60_000L)
                    }
                }
            }
        }
        if (assessment.kind == LivenessModel.Kind.SUSPEND_NOT_COUNTED) ring.suspendNotCounted(assessment.suspendedIgnoredMs / 60_000L)
        assessment.deathAt?.takeIf { assessment.start == null }?.let { ring.shortExit((now - it) / 1_000L) }
        dao.setLiveness(LivenessEntity(lastAliveAt = now, connected = true, updatedAt = now))
        stamp(now)
        closed?.let { trustLocked(it, now) }?.toDomain()
    }

    /**
     * M-1 R2 (owner, 26 Nov 2026): a storage read failed at [at], so capture is paused (S3) and Riyo can't see from that moment.
     * An unobserved period opens at [at] and stays open; the next good start closes it ([onConnected], the open-period branch).
     * The time goes to the liveness ring first (a file outside the database), so if the database can't keep the period the next
     * good start still counts from [at]. If the open-period check itself can't be read, nothing is inserted (never a second open period).
     */
    suspend fun onStorageReadFailed(at: Long) {
        ring.storagePause(at)
        lock.withLock {
            val open = runCatching { dao.openPeriod() }.getOrElse { return@withLock }
            if (open == null) dao.insertPeriod(BlindPeriodEntity(start = at, end = null, reason = REASON_UNOBSERVED, suppressed = inRiyo()))
        }
    }

    /** Android unbound the listener (or access was turned off). Opens an unobserved interval. */
    suspend fun onDisconnected(now: Long = System.currentTimeMillis(), reason: String = REASON_DISCONNECTED): BlindPeriod = lock.withLock {
        val open = dao.openPeriod()
        val p = open ?: BlindPeriodEntity(start = now, end = null, reason = reason, suppressed = inRiyo()).let { it.copy(id = dao.insertPeriod(it)) }
        marker = null      // an unbind ends "the same live, bound process": nothing may be subtracted across it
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

    /**
     * MD-1 (owner, 26 Nov 2026): what Home, the widget and the shade give [Visibility.holdBack]: the periods started since [since]
     * plus those still open or ended since [since], so a gap that began earlier (a long storage pause) still holds back the calm
     * claim. Every other reader keeps [periods] / [observePeriods] (by start).
     */
    fun observeHoldBackPeriods(since: Long): Flow<List<BlindPeriod>> = dao.observeHoldBackPeriodsSince(since).map { rows -> rows.map { it.toDomain() } }
    suspend fun holdBackPeriods(since: Long): List<BlindPeriod> = dao.holdBackPeriodsSince(since).map { it.toDomain() }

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
