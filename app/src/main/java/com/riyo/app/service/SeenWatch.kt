package com.riyo.app.service

/**
 * OWNER-P0-ANSWERS-2-1012 (2): Riyo's relay copy clears soon after you leave its app (relay §5 S2, Decision 2's APP_VISITED
 * rules unchanged: only the timing). One [step] decides what to do now and how long to wait before the next:
 *
 *  - screen on, usage access granted AND a relay copy waiting that Riyo made in the last [FAST_WINDOW_MS] (N1: an ALERT copy
 *    can wait for days; fast checks stay a short burst after a copy appears): probe the last few seconds of Android's usage events for an
 *    app going to the background ([leftBetween], read only); only then catch up on usage and clear what was seen
 *    ([clearSeen]); next step in [FAST_MS];
 *  - otherwise: no usage read at all; next step in [IDLE_MS] (the old cadence), unless the listener wakes it early (a relay
 *    copy was posted, or the screen came on).
 *
 * No wakelock or alarm: the caller waits with a coroutine delay, which never wakes a sleeping phone.
 */
internal class SeenWatch(
    private val interactive: () -> Boolean,
    private val access: () -> Boolean,
    /** When the newest relay copy still waiting was made; null when none waits. */
    private val newestCopyAt: suspend () -> Long?,
    private val leftBetween: (Long, Long) -> Boolean,
    private val clearSeen: suspend () -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private var probedUntil: Long? = null

    /** One pass. Returns how long to wait before the next. Cheapest checks first. */
    suspend fun step(): Long {
        if (!interactive() || !access()) { probedUntil = null; return IDLE_MS }
        val now = clock()
        val newest = newestCopyAt()
        if (newest == null || now - newest > FAST_WINDOW_MS) { probedUntil = null; return IDLE_MS }
        // From where the last probe stopped (a little overlap); on entering the fast mode, the last idle period too.
        val from = (probedUntil ?: (now - IDLE_MS)) - OVERLAP_MS
        probedUntil = now
        if (leftBetween(from, now)) clearSeen()
        return FAST_MS
    }

    companion object {
        /** A relay copy waits and you are on the phone: how soon leaving the app clears it (owner: about 5 s). */
        const val FAST_MS = 5_000L
        /** N1: fast checks only this long after the newest waiting relay copy was made; after that, the idle cadence. */
        const val FAST_WINDOW_MS = 10 * 60_000L
        /** Nothing to clear (screen off, no usage access, or nothing relayed waiting): no usage read; the old cadence. */
        const val IDLE_MS = 90_000L
        /** Each probe re-reads this much of the previous window, so an event at the boundary is never missed. */
        const val OVERLAP_MS = 1_000L
    }
}
