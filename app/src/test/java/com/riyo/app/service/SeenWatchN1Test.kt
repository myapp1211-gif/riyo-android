package com.riyo.app.service

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N1 (Phase 2 re-review of a7b3df6, owner's procedure). The seen-check's timing with an injected clock, no sleeps:
 *  A. fast window: 5 s steps for 10 minutes after the NEWEST waiting copy; a newer copy restarts the window;
 *  B. fallback: past the window, screen on, a copy pending: 90 s steps that keep probing and clearing (not a stop);
 *  C. app opened: an old copy is cleared within one 90 s step after you leave the app;
 *  D. stop conditions: nothing pending or screen off (or no usage access): no usage read; a later copy brings the fast window back;
 *  E. boundaries: just before, at and just after 10 minutes; no runaway polling; a pending copy is never dropped.
 * What a clear does (APP_VISITED: still OPEN, no learning) is the repository's, tested in LateOwnRemovalAndAppVisitTest.
 */
class SeenWatchN1Test {
    private class World(start: Long = 50_000_000L) {
        var interactive = true; var access = true; var left = false
        var now = start
        /** When the newest waiting relay copy was made; null = nothing pending. */
        var copyAt: Long? = start
        var probes = 0; var clears = 0; var pendingReads = 0
        val windows = mutableListOf<Pair<Long, Long>>()
        val watch = SeenWatch(
            interactive = { interactive }, access = { access },
            newestCopyAt = { pendingReads++; copyAt },
            leftBetween = { f, t -> probes++; windows += f to t; left },
            clearSeen = { clears++ },
            clock = { now },
        )
        /** One step, then the clock moves by the wait it chose (the loop's behaviour, without the nudge). */
        fun step(): Long = runBlocking { watch.step() }.also { now += it }
    }

    // ---------------------------------------------------------------- A

    @Test fun a_fiveSecondStepsForTenMinutesAfterTheNewestCopy() {
        val w = World()
        val start = w.now
        val waits = mutableListOf<Long>()
        while (w.now - start <= SeenWatch.FAST_WINDOW_MS) waits += w.step()
        assertTrue("all fast inside the window", waits.all { it == SeenWatch.FAST_MS })
        assertEquals(SeenWatch.FAST_WINDOW_MS / SeenWatch.FAST_MS + 1, waits.size.toLong())
        assertEquals("then the idle cadence", SeenWatch.IDLE_MS, w.step())
    }

    @Test fun a_aNewerCopyRestartsTheWindowFromIt() {
        val w = World()
        repeat(60) { w.step() }                                            // 5 minutes into the first window
        w.copyAt = w.now                                                   // a newer copy
        val restart = w.now
        while (w.now - restart <= SeenWatch.FAST_WINDOW_MS) assertEquals(SeenWatch.FAST_MS, w.step())
        assertEquals(SeenWatch.IDLE_MS, w.step())
    }

    // ---------------------------------------------------------------- B

    @Test fun b_pastTheWindow_ninetySecondStepsKeepProbing_notAStop() {
        val w = World()
        w.copyAt = w.now - SeenWatch.FAST_WINDOW_MS - 60_000L              // 11 minutes old, still pending
        repeat(20) { assertEquals(SeenWatch.IDLE_MS, w.step()) }
        assertEquals("one short read-only probe per idle step", 20, w.probes)
        assertEquals("no catch-up without an app left", 0, w.clears)
        w.windows.drop(1).forEach { (f, t) -> assertEquals(SeenWatch.IDLE_MS + SeenWatch.OVERLAP_MS, t - f) }
    }

    // ---------------------------------------------------------------- C

    @Test fun c_anOldCopyClearsWithinOneIdleStepAfterYouLeaveTheApp() {
        val w = World()
        w.copyAt = w.now - 15 * 60_000L                                    // the copy came at 10:00, it is now 10:15
        assertEquals(SeenWatch.IDLE_MS, w.step())
        assertEquals(0, w.clears)
        w.left = true                                                      // you opened WhatsApp and left it
        assertEquals(SeenWatch.IDLE_MS, w.step())
        assertEquals("cleared within one 90 s step", 1, w.clears)
    }

    // ---------------------------------------------------------------- D

    @Test fun d_nothingPending_noProbe() {
        val w = World().apply { copyAt = null; left = true }
        repeat(10) { assertEquals(SeenWatch.IDLE_MS, w.step()) }
        assertEquals(0, w.probes); assertEquals(0, w.clears)
    }

    @Test fun d_screenOffOrNoAccess_noUsageRead_andNotEvenTheDatabase() {
        listOf<(World) -> Unit>({ it.interactive = false }, { it.access = false }).forEach { off ->
            val w = World().apply { left = true }
            off(w)
            repeat(10) { assertEquals(SeenWatch.IDLE_MS, w.step()) }
            assertEquals(0, w.probes); assertEquals(0, w.clears); assertEquals(0, w.pendingReads)
        }
    }

    @Test fun d_aLaterCopyBringsTheFastWindowBack() {
        val w = World()
        w.copyAt = null
        repeat(3) { w.step() }
        w.copyAt = w.now
        assertEquals(SeenWatch.FAST_MS, w.step())
        val w2 = World().apply { interactive = false }
        repeat(3) { w2.step() }
        w2.interactive = true                                              // screen on again, copy fresh
        w2.copyAt = w2.now
        assertEquals(SeenWatch.FAST_MS, w2.step())
    }

    // ---------------------------------------------------------------- E

    @Test fun e_boundaries() {
        fun waitAt(age: Long): Long { val w = World(); w.copyAt = w.now - age; return w.step() }
        assertEquals("just before 10 min", SeenWatch.FAST_MS, waitAt(SeenWatch.FAST_WINDOW_MS - 1))
        assertEquals("at 10 min", SeenWatch.FAST_MS, waitAt(SeenWatch.FAST_WINDOW_MS))
        assertEquals("just after 10 min", SeenWatch.IDLE_MS, waitAt(SeenWatch.FAST_WINDOW_MS + 1))
        // Each of the three still probes once: none of them stops.
        listOf(SeenWatch.FAST_WINDOW_MS - 1, SeenWatch.FAST_WINDOW_MS, SeenWatch.FAST_WINDOW_MS + 1).forEach { age ->
            val w = World(); w.copyAt = w.now - age; w.step()
            assertEquals("age $age probes", 1, w.probes)
        }
    }

    @Test fun e_noRunawayPolling_andAPendingCopyIsNeverDropped() {
        val w = World()
        val start = w.now
        while (w.now - start < 3_600_000L) w.step()                        // one hour with a copy pending all along
        val fast = (SeenWatch.FAST_WINDOW_MS / SeenWatch.FAST_MS + 1).toInt()
        val idle = ((3_600_000L - fast * SeenWatch.FAST_MS) + SeenWatch.IDLE_MS - 1) / SeenWatch.IDLE_MS
        assertEquals("121 fast probes, then one every 90 s", fast + idle.toInt(), w.probes)
        assertTrue("bounded", w.probes < 3_600_000L / SeenWatch.FAST_MS)
        // Probe windows cover the whole hour without a gap: nothing that happened is missed.
        w.windows.zipWithNext().forEach { (a, b) -> assertTrue("contiguous", b.first <= a.second) }
    }
}
