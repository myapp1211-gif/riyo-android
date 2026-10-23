package com.riyo.app.service

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
        repeat(20) { c.request(urgent = true) }
        delay(300)
        assertEquals("urgent: one run, not twenty, and not after the floor", 2, runs.get())
    }
}
