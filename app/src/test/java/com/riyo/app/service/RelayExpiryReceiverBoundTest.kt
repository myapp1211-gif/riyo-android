package com.riyo.app.service

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/** Keystore ANR fix: the expiry broadcast is always finished, once, within its bound; a timeout re-arms the alarm and frees the lock. */
class RelayExpiryReceiverBoundTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, _ -> })

    @Test fun fastWork_finishesOnce_noTimeoutPath() {
        val finished = AtomicInteger(); val timedOut = AtomicInteger(); val ran = AtomicInteger()
        val job = RelayExpiryReceiver.runBounded(scope, 2_000, { ran.incrementAndGet() }, { timedOut.incrementAndGet() }, { finished.incrementAndGet() })
        runBlocking { job.join() }; Thread.sleep(100)
        assertEquals(1, ran.get()); assertEquals(1, finished.get()); assertEquals(0, timedOut.get())
    }

    @Test fun hungWork_isFinishedAtTheBound_retryArmed_andCancelled_lockReleased() {
        val finished = AtomicInteger(); val timedOut = AtomicInteger(); val order = java.util.Collections.synchronizedList(ArrayList<String>())
        val lock = Mutex(); val inside = CompletableDeferred<Unit>()
        val t0 = System.nanoTime()
        val job = RelayExpiryReceiver.runBounded(scope, 150,
            { lock.withLock { inside.complete(Unit); awaitCancellation() } },
            { timedOut.incrementAndGet(); order += "retry" },
            { finished.incrementAndGet(); order += "finish" })
        runBlocking { job.join() }
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertTrue("finished at the bound, not later ($ms ms)", ms in 100..3_000)
        assertEquals(1, finished.get()); assertEquals(1, timedOut.get())
        assertEquals(listOf("retry", "finish"), order.toList())
        assertTrue(job.isCancelled)
        assertFalse("the poster's lock is free for the retry", lock.isLocked)
    }

    @Test fun workThatFails_stillFinishesOnce() {
        val finished = AtomicInteger()
        val job = RelayExpiryReceiver.runBounded(scope, 2_000, { throw IllegalStateException("boom") }, { }, { finished.incrementAndGet() })
        runBlocking { job.join() }; Thread.sleep(100)
        assertEquals(1, finished.get())
    }

    @Test fun timeoutConstant_isUnderTheSystemBroadcastBudget() {
        assertEquals(8_000L, RelayExpiryReceiver.TIMEOUT_MS)
    }

    @Test fun backoff_isThirtySeconds_twoMinutes_fiveMinutes_thenStays() {
        assertEquals(listOf(30_000L, 120_000L, 300_000L, 300_000L, 300_000L), (1..5).map { RelayExpiryReceiver.backoffMs(it) })
    }

    @Test fun consecutiveTimeouts_backOff_logOneBareTag_andSuccessResets() {
        RelayExpiryReceiver.resetBackoff()
        val armed = ArrayList<Long>(); val logged = ArrayList<String>(); val finished = AtomicInteger(); val order = java.util.Collections.synchronizedList(ArrayList<String>())
        fun hung() {
            val job = RelayExpiryReceiver.runBounded(scope, 50, { awaitCancellation() },
                { order += "arm"; RelayExpiryReceiver.timedOut({ armed += it - 1_000_000L }, { logged += it }, now = 1_000_000L) },
                { order += "finish"; finished.incrementAndGet() })
            runBlocking { job.join() }
        }
        repeat(4) { hung() }
        assertEquals(listOf(30_000L, 120_000L, 300_000L, 300_000L), armed)
        assertEquals(List(4) { "relay_expiry_timeout" }, logged)
        assertEquals("finish exactly once per run", 4, finished.get())
        assertEquals("arm always before finish", List(4) { listOf("arm", "finish") }.flatten(), order.toList())
        assertEquals(4, RelayExpiryReceiver.consecutiveTimeouts())
        val ok = RelayExpiryReceiver.runBounded(scope, 2_000, { RelayExpiryReceiver.succeeded() }, { }, { finished.incrementAndGet() })
        runBlocking { ok.join() }
        assertEquals(0, RelayExpiryReceiver.consecutiveTimeouts())
        armed.clear(); hung()
        assertEquals("after a success the next timeout is back at the floor", listOf(30_000L), armed)
        RelayExpiryReceiver.resetBackoff()
    }

    @Test fun theLogTag_carriesNoPayload() {
        assertEquals("relay_expiry_timeout", RelayExpiryReceiver.TIMEOUT_TAG)
    }
}
