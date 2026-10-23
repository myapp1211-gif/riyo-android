package com.riyo.app.service

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 0.57.2 shade, ANR safety (the 0.56.3 lesson), 0.57.4 single-flight: a request only sets a flag and wakes ONE worker. After a
 * settle the worker runs once, at least [minGapMs] after the previous run, so any number of requests in a burst cost one
 * recompute and one post, the last change always lands, and two computes never overlap. Never per notification, never in a
 * receiver's critical path, never under the relay lock.
 *
 * [urgent] is only for a real visible-state change (blind or access, hide names): it skips the minimum gap but is still behind
 * the settle and coalesced with every other request. Connect and start-up are ordinary requests.
 */
class ShadeCoalescer(
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val settleMs: Long = SETTLE_MS,
    private val minGapMs: Long = MIN_GAP_MS,
    private val run: suspend () -> Unit,
) {
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val started = AtomicBoolean(false)
    private val urgentFlag = AtomicBoolean(false)
    @Volatile private var lastRunAt: Long? = null
    @Volatile private var worker: kotlinx.coroutines.Job? = null

    fun request(urgent: Boolean = false) {
        if (urgent) urgentFlag.set(true)
        wake.trySend(Unit)
        if (started.compareAndSet(false, true)) worker = scope.launch { loop() }
    }

    private suspend fun loop() {
        while (true) {
            wake.receive()
            delay(settleMs)                                    // a burst lands in one run
            val last = lastRunAt
            if (last != null) {
                // The floor: wait for it, unless a real visible change arrives meanwhile.
                while (!urgentFlag.get()) {
                    val left = last + minGapMs - now()
                    if (left <= 0) break
                    delay(minOf(left, POLL_MS))
                }
            }
            urgentFlag.set(false)
            wake.tryReceive()                                  // requests that arrived while waiting are in this run
            lastRunAt = now()
            runCatching { run() }                              // single-flight: the next wait starts after this returns
        }
    }

    /** Drops a pending run (tests and shutdown): a poster that is gone must not recount later. */
    fun cancel() { worker?.cancel(); worker = null; started.set(false); urgentFlag.set(false); wake.tryReceive() }

    companion object {
        const val SETTLE_MS = 2_000L
        /**
         * Owner decision 23 Oct: the shade and widget recount at most every 5 MINUTES. Every ordinary trigger (a notification, the
         * heartbeat, an expiry, a connect) goes through this floor. Only a real visible-state change is urgent.
         */
        const val MIN_GAP_MS = 300_000L
        private const val POLL_MS = 200L
    }
}
