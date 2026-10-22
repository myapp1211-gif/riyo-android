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

    fun request() {
        if (!pending.compareAndSet(false, true)) return
        job = scope.launch {
            val last = lastRunAt
            delay(maxOf(settleMs, if (last == null) 0L else last + minGapMs - now()))
            pending.set(false)          // a request during the run schedules the next (trailing) run
            lastRunAt = now()
            runCatching { run() }
        }
    }

    /** Drops a pending run (tests and shutdown): a poster that is gone must not recount later. */
    fun cancel() { job?.cancel(); job = null; pending.set(false) }

    companion object {
        const val SETTLE_MS = 2_000L
        const val MIN_GAP_MS = 30_000L
    }
}
