package com.riyo.app.domain.engine

/**
 * 0.57.2 liveness model: when does Riyo record "I could not see" (an unobserved interval)?
 *
 * The sign of life is a 5-minute timer that counts awake time only. While the phone's processor is suspended nothing runs,
 * yet the listener stays bound in a live process and Android wakes Riyo for any new notification. So a stale sign of life
 * is NOT, by itself, evidence of blindness. This model subtracts the time the phone was suspended, but ONLY when the same
 * process has provably been alive throughout ([ProcessMarker] lives in memory: a dead process has none).
 *
 * Honesty guard (never under-report real blindness):
 *  - a process death is a gap from the death (ApplicationExitInfo timestamp) to the reconnect;
 *  - no exit record newer than the last sign of life (API < 30, a reboot, a power-off, anything unexplained) = DOUBT, so the
 *    conservative gap from the last sign of life is recorded exactly as before;
 *  - an unbind (onListenerDisconnected), revoked access and pause are handled by the caller and are unchanged;
 *  - thresholds are unchanged (10 min for [onAlive], 5 min for [onConnected], see [Visibility]).
 * Pure: no clock, no Android. The caller supplies uptime-based sleep totals and the exit records.
 */
object LivenessModel {
    /** In-process memory of the last sign of life: its wall time and the phone's cumulative suspended time at that moment. */
    data class ProcessMarker(val aliveAt: Long, val suspendedMs: Long)

    /** One previous process's end, from ApplicationExitInfo (timestamp and reason code only). */
    data class ExitRecord(val timestamp: Long, val reason: Int)

    enum class Kind { NONE, SUSPEND_NOT_COUNTED, UNEXPLAINED, UNOBSERVED, DEATH }

    /** [start] non-null = record an interval from [start] to now. [suspendedIgnoredMs] = suspended time not counted as blind. */
    data class Assessment(val kind: Kind, val start: Long? = null, val suspendedIgnoredMs: Long = 0L, val deathAt: Long? = null)

    private fun sameProcess(m: ProcessMarker?, lastAliveAt: Long) = m != null && m.aliveAt == lastAliveAt

    /** Awake time since the last sign of life, if the same process lived throughout; else the raw elapsed time. */
    private fun counted(lastAliveAt: Long, now: Long, m: ProcessMarker?, suspendedNow: Long): Pair<Long, Long> {
        val raw = (now - lastAliveAt).coerceAtLeast(0L)
        if (!sameProcess(m, lastAliveAt)) return raw to 0L
        val slept = (suspendedNow - m!!.suspendedMs).coerceIn(0L, raw)
        return (raw - slept) to slept
    }

    /** A sign of life from a bound listener (heartbeat or callback), against the persisted [lastAliveAt]. */
    fun onAlive(lastAliveAt: Long?, now: Long, marker: ProcessMarker?, suspendedNow: Long): Assessment {
        if (lastAliveAt == null) return Assessment(Kind.NONE)
        val (awake, slept) = counted(lastAliveAt, now, marker, suspendedNow)
        return when {
            awake > Visibility.ALIVE_STALE_MS -> Assessment(Kind.UNEXPLAINED, lastAliveAt)
            slept > 0 && (now - lastAliveAt) > Visibility.ALIVE_STALE_MS -> Assessment(Kind.SUSPEND_NOT_COUNTED, null, slept)
            else -> Assessment(Kind.NONE)
        }
    }

    /**
     * The listener just connected, no unbind interval open. [exits] = the app's recent process exits (newest first or any order).
     * Same process (a repeated connect report): the awake rule. A new process: the death rule, else the conservative one.
     */
    fun onConnected(lastAliveAt: Long?, now: Long, marker: ProcessMarker?, suspendedNow: Long, exits: List<ExitRecord>): Assessment {
        if (lastAliveAt == null) return Assessment(Kind.NONE)
        if (sameProcess(marker, lastAliveAt)) {
            val (awake, slept) = counted(lastAliveAt, now, marker, suspendedNow)
            return when {
                awake > Visibility.HEARTBEAT_MS -> Assessment(Kind.UNOBSERVED, lastAliveAt)
                slept > 0 && (now - lastAliveAt) > Visibility.HEARTBEAT_MS -> Assessment(Kind.SUSPEND_NOT_COUNTED, null, slept)
                else -> Assessment(Kind.NONE)
            }
        }
        if (now - lastAliveAt <= Visibility.HEARTBEAT_MS) return Assessment(Kind.NONE)          // unchanged: a recent sign of life
        val death = exits.filter { it.timestamp in lastAliveAt..now }.minByOrNull { it.timestamp }
        if (death != null) {
            // Blind from the first death after the last sign of life; the time before it the process was alive and bound.
            return if (now - death.timestamp > Visibility.HEARTBEAT_MS) Assessment(Kind.DEATH, death.timestamp, deathAt = death.timestamp)
            else Assessment(Kind.NONE, deathAt = death.timestamp)   // too short to be a recorded gap (as before); the ring log still notes it
        }
        return Assessment(Kind.UNOBSERVED, lastAliveAt)                                          // doubt: the conservative gap
    }
}

/**
 * Safety net for 0.57.2: sleep is no longer a gap, so the old side effect (a recorded gap re-read the shade) would be lost.
 * After a long suspend in the same live process Riyo re-reads the shade once (idempotent), recording NO gap.
 */
object SleepReconcile {
    const val MIN_SUSPEND_MS = 10 * 60_000L
    const val MIN_INTERVAL_MS = 10 * 60_000L

    fun due(suspendedMs: Long, nowElapsed: Long, lastRunElapsed: Long?, paused: Boolean, accessGranted: Boolean): Boolean =
        suspendedMs >= MIN_SUSPEND_MS && !paused && accessGranted && (lastRunElapsed == null || nowElapsed - lastRunElapsed >= MIN_INTERVAL_MS)
}
