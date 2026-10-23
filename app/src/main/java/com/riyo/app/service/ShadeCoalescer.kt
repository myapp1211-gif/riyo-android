package com.riyo.app.service

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 0.57.2 shade, ANR safety (the 0.56.3 lesson): a request only sets a flag. One trailing run follows after a settle, and runs
 * are at least [minGapMs] apart, so any number of requests in a burst cost one recompute and one post, and the last change
 * always lands. Never per notification, never inside a receiver's critical path, never under the relay lock.
 */
class ShadeCoalescer(
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val settleMs: Long = SETTLE_MS,
    private val minGapMs: Long = MIN_GAP_MS,
    private val run: suspend () -> Unit,
) {
    private val pending = AtomicBoolean(false)
    @Volatile private var lastRunAt: Long? = null
    @Volatile private var job: kotlinx.coroutines.Job? = null
    @Volatile private var running = false

    /**
     * [urgent]: the visible state changed (blind or access, connect, hide names). It skips the minimum gap but is still
     * coalesced behind the settle, so a burst of urgent requests is still one run.
     */
    fun request(urgent: Boolean = false) {
        if (urgent) { if (!running) job?.cancel(); pending.set(true) }
        else if (!pending.compareAndSet(false, true)) return
        job = scope.launch {
            val last = lastRunAt
            delay(if (urgent) settleMs else maxOf(settleMs, if (last == null) 0L else last + minGapMs - now()))
            pending.set(false)          // a request during the run schedules the next (trailing) run
            lastRunAt = now()
            running = true
            try { runCatching { run() } } finally { running = false }
        }
    }

    /** Drops a pending run (tests and shutdown): a poster that is gone must not recount later. */
    fun cancel() { job?.cancel(); job = null; pending.set(false) }

    companion object {
        const val SETTLE_MS = 2_000L
        /** 0.57.2 review: 60 s between runs; waiting-time ticks come only from the 5-minute heartbeat. */
        const val MIN_GAP_MS = 60_000L
    }
}
