package com.riyo.app.service

import kotlinx.coroutines.delay

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * 0.57.2 shade, matrix 35: no churn. Many requests in a burst are one compute, runs keep their minimum gap, and the trailing
 * request always lands. Virtual time (the coalescer's settle, polls and the test's own waits all run on the test scheduler,
 * which is also its clock): the constants are the same small ones as before (production: 2 s settle, 300 s floor), but no
 * assertion depends on how fast the machine is. Under real time, a loaded or cold JVM stretched a "burst of 2.4 s" past the
 * 3 s floor and a second run landed inside it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ShadeCoalescerTest {
    private fun TestScope.coalescer(settleMs: Long, minGapMs: Long, run: suspend () -> Unit) =
        ShadeCoalescer(backgroundScope, { currentTime }, settleMs = settleMs, minGapMs = minGapMs, run = run)

    @Test fun hundredRequestsInABurst_oneRun() = runTest {
        val runs = AtomicInteger()
        val c = coalescer(400, 1000) { runs.incrementAndGet() }
        repeat(100) { c.request(); yield() }
        delay(700)
        assertEquals(1, runs.get())
    }

    @Test fun runsKeepTheirGap_andTheTrailingRequestStillLands() = runTest {
        val times = java.util.Collections.synchronizedList(ArrayList<Long>())
        val c = coalescer(50, 400) { times += currentTime }
        c.request(); delay(200)
        assertEquals(1, times.size)
        c.request(); delay(150)
        assertEquals("too soon: waits", 1, times.size)
        delay(500)
        assertEquals("the trailing request landed", 2, times.size)
        assertEquals("gap kept", true, times[1] - times[0] >= 380)
    }

    @Test fun nothingRunsWithoutARequest() = runTest {
        val runs = AtomicInteger()
        coalescer(10, 10) { runs.incrementAndGet() }
        delay(200)
        assertEquals(0, runs.get())
    }

    /** Review: urgent changes (blind, access, connect, hide names) skip the gap but are still coalesced behind the settle. */
    @Test fun urgentRequestsBypassTheGap_butStayCoalesced() = runTest {
        val runs = AtomicInteger()
        val c = coalescer(50, 5_000) { runs.incrementAndGet() }
        c.request(); delay(250)
        assertEquals(1, runs.get())
        c.request(); delay(250)
        assertEquals("a normal request waits for the floor", 1, runs.get())
        val t0 = currentTime
        repeat(20) { c.request(urgent = true) }
        delay(600)
        // One run (a request landing while it runs may add one trailing run), never twenty, and well before the 5 s floor.
        assertTrue("urgent: ${runs.get()} runs", runs.get() in 2..3)
        assertTrue(currentTime - t0 < 3_000)
    }

    /** 0.57.4: two urgent triggers (and connect + start-up) in a short window are ONE run; and two computes never overlap. */
    @Test fun twoUrgentTriggersAreOneRun_andRunsNeverOverlap() = runTest {
        val runs = AtomicInteger(); val active = AtomicInteger(); val maxActive = AtomicInteger()
        val c = coalescer(100, 5_000) {
            runs.incrementAndGet(); maxActive.set(maxOf(maxActive.get(), active.incrementAndGet())); delay(300); active.decrementAndGet()
        }
        c.request(urgent = true); c.request(urgent = true); c.request()
        delay(250)
        assertEquals("connect + start-up + urgent: one run", 1, runs.get())
        c.request(urgent = true); delay(150); c.request(urgent = true)      // arrives while the run is in flight
        delay(1_200)
        assertEquals("a trailing run after the first, never two at once", 1, maxActive.get())
        assertTrue("runs=${runs.get()}", runs.get() in 2..3)
    }

    /**
     * Owner decision 23 Oct (floor 300 s), run at 1/100 scale: 20 ordinary requests across "4 minutes" (2.4 s) give ONE run, the next
     * lands only after the floor (3 s), and a visible-state change still lands within the settle.
     */
    @Test fun burstOverFourMinutes_oneRun_nextOnlyAfterTheFloor_visibleChangeStillLands() = runTest {
        val times = java.util.Collections.synchronizedList(ArrayList<Long>())
        val t0 = currentTime
        val c = coalescer(20, 3_000) { times += currentTime - t0 }
        repeat(20) { c.request(); delay(120) }                       // 2.4 s ~ 4 minutes
        assertEquals("one run in the burst: ${times.toList()}", 1, times.size)
        delay(1_200)                                                  // past the floor (3.0 s after run 1)
        assertEquals("the next lands after the floor: ${times.toList()}", 2, times.size)
        assertTrue("and not before it: ${times.toList()}", times[1] - times[0] >= 2_900)
        val before = times.size
        val t1 = currentTime
        c.request(urgent = true)
        delay(700)
        assertEquals("a visible-state change lands within the settle, not after the floor", before + 1, times.size)
        assertTrue(currentTime - t1 < 1_500)
        assertEquals(300_000L, ShadeCoalescer.MIN_GAP_MS)
    }
}
