package com.riyo.app.service

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * 0.57.2 shade, matrix 35: no churn. Many requests in a burst are one compute, runs keep their minimum gap, and the trailing
 * request always lands. (Real time with small constants: the production values are 2 s settle and 30 s minimum gap.)
 */
class ShadeCoalescerTest {
    private val scope = CoroutineScope(Dispatchers.Default)
    @After fun stop() { scope.cancel() }

    @Test fun hundredRequestsInABurst_oneRun() = runBlocking {
        val runs = AtomicInteger()
        val c = ShadeCoalescer(scope, System::currentTimeMillis, settleMs = 400, minGapMs = 1000) { runs.incrementAndGet() }
        repeat(100) { c.request(); kotlinx.coroutines.yield() }
        delay(700)
        assertEquals(1, runs.get())
    }

    @Test fun runsKeepTheirGap_andTheTrailingRequestStillLands() = runBlocking {
        val times = java.util.Collections.synchronizedList(ArrayList<Long>())
        val c = ShadeCoalescer(scope, System::currentTimeMillis, settleMs = 50, minGapMs = 400) { times += System.currentTimeMillis() }
        c.request(); delay(200)
        assertEquals(1, times.size)
        c.request(); delay(150)
        assertEquals("too soon: waits", 1, times.size)
        delay(500)
        assertEquals("the trailing request landed", 2, times.size)
        assertEquals("gap kept", true, times[1] - times[0] >= 380)
    }

    @Test fun nothingRunsWithoutARequest() = runBlocking {
        val runs = AtomicInteger()
        ShadeCoalescer(scope, System::currentTimeMillis, settleMs = 10, minGapMs = 10) { runs.incrementAndGet() }
        delay(200)
        assertEquals(0, runs.get())
    }

    /** Review: urgent changes (blind, access, connect, hide names) skip the gap but are still coalesced behind the settle. */
    @Test fun urgentRequestsBypassTheGap_butStayCoalesced() = runBlocking {
        val runs = AtomicInteger()
        val c = ShadeCoalescer(scope, System::currentTimeMillis, settleMs = 50, minGapMs = 5_000) { runs.incrementAndGet() }
        c.request(); delay(250)
        assertEquals(1, runs.get())
        c.request(); delay(250)
        assertEquals("a normal request waits for the floor", 1, runs.get())
        val t0 = System.currentTimeMillis()
        repeat(20) { c.request(urgent = true) }
        delay(600)
        // One run (a request landing while it runs may add one trailing run), never twenty, and well before the 5 s floor.
        assertTrue("urgent: ${runs.get()} runs", runs.get() in 2..3)
        assertTrue(System.currentTimeMillis() - t0 < 3_000)
    }

    /** 0.57.4: two urgent triggers (and connect + start-up) in a short window are ONE run; and two computes never overlap. */
    @Test fun twoUrgentTriggersAreOneRun_andRunsNeverOverlap() = runBlocking {
        val runs = AtomicInteger(); val active = AtomicInteger(); val maxActive = AtomicInteger()
        val c = ShadeCoalescer(scope, System::currentTimeMillis, settleMs = 100, minGapMs = 5_000) {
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
    @Test fun burstOverFourMinutes_oneRun_nextOnlyAfterTheFloor_visibleChangeStillLands() = runBlocking {
        val times = java.util.Collections.synchronizedList(ArrayList<Long>())
        val t0 = System.currentTimeMillis()
        val c = ShadeCoalescer(scope, System::currentTimeMillis, settleMs = 20, minGapMs = 3_000) { times += System.currentTimeMillis() - t0 }
        repeat(20) { c.request(); delay(120) }                       // 2.4 s ~ 4 minutes
        assertEquals("one run in the burst: ${times.toList()}", 1, times.size)
        delay(1_200)                                                  // past the floor (3.0 s after run 1)
        assertEquals("the next lands after the floor: ${times.toList()}", 2, times.size)
        assertTrue("and not before it: ${times.toList()}", times[1] - times[0] >= 2_900)
        val before = times.size
        val t1 = System.currentTimeMillis()
        c.request(urgent = true)
        delay(700)
        assertEquals("a visible-state change lands within the settle, not after the floor", before + 1, times.size)
        assertTrue(System.currentTimeMillis() - t1 < 1_500)
        assertEquals(300_000L, ShadeCoalescer.MIN_GAP_MS)
    }
}
