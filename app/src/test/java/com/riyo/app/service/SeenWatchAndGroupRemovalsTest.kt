package com.riyo.app.service

import com.riyo.app.domain.engine.SourceRemoval
import com.riyo.app.domain.model.ShadeReaction
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * OWNER-P0-ANSWERS-2-1012. (1) the bounded, expiring memory of summary removals and the reason an item takes from it;
 * (2) the seen-check timing seam: it probes every 5 s only while the screen is on, usage access is granted and a relay copy
 * waits, reads usage only then, and falls back to the idle cadence (no usage read) otherwise. Pure, no Android.
 */
class SeenWatchAndGroupRemovalsTest {
    @Before fun clear() = GroupRemovals.clearForTests()
    @After fun tearDown() = GroupRemovals.clearForTests()

    // ---------------------------------------------------------------- (1)

    @Test fun anItemTakesItsSummarysReason_orStaysBulk() {
        assertEquals(ShadeReaction.DISMISSED, SourceRemoval.observeGroupChild(2))
        assertEquals(ShadeReaction.OPENED, SourceRemoval.observeGroupChild(1))
        assertEquals(ShadeReaction.CLEARED_BY_APP, SourceRemoval.observeGroupChild(8))
        assertEquals(ShadeReaction.CLEARED_BY_APP, SourceRemoval.observeGroupChild(9))
        assertEquals(ShadeReaction.CLEARED_IN_BULK, SourceRemoval.observeGroupChild(3))
        assertEquals("no summary removal: bulk, as before", ShadeReaction.CLEARED_IN_BULK, SourceRemoval.observeGroupChild(null))
        assertEquals("a summary that itself went with its group: bulk", ShadeReaction.CLEARED_IN_BULK, SourceRemoval.observeGroupChild(12))
        assertEquals("a reason that says nothing about you: bulk, as before", ShadeReaction.CLEARED_IN_BULK, SourceRemoval.observeGroupChild(19))
    }

    @Test fun summaryRemovalsExpireAfterTheWindow() {
        GroupRemovals.summaryRemoved("0|p|g:a", "p", 2, now = 1_000_000L)
        assertEquals(2, GroupRemovals.reasonFor("0|p|g:a", "p", now = 1_000_000L))
        assertEquals(2, GroupRemovals.reasonFor("0|p|g:a", "p", now = 1_000_000L + GroupRemovals.WINDOW_MS))
        assertNull("expired", GroupRemovals.reasonFor("0|p|g:a", "p", now = 1_000_000L + GroupRemovals.WINDOW_MS + 1))
        assertEquals(0, GroupRemovals.sizeForTests(now = 1_000_000L + GroupRemovals.WINDOW_MS + 1))
    }

    @Test fun summaryRemovalsAreBounded() {
        val now = 5_000_000L
        repeat(GroupRemovals.MAX * 3) { GroupRemovals.summaryRemoved("0|p|g:$it", "p", 2, now) }
        assertEquals(GroupRemovals.MAX, GroupRemovals.sizeForTests(now))
        assertNull("the oldest went first", GroupRemovals.reasonFor("0|q|g:0", "q", now))
    }

    @Test fun anAutoGroupedItemFallsBackToItsAppsSummary_neverAnotherApps() {
        val now = 9_000_000L
        GroupRemovals.summaryRemoved("0|p|g:ranker_group", "p", 2, now)
        assertEquals("same app, other group identity", 2, GroupRemovals.reasonFor("0|p|1|null|10", "p", now))
        assertNull("another app", GroupRemovals.reasonFor("0|q|g:ranker_group", "q", now))
    }

    // ---------------------------------------------------------------- (2)

    private class World {
        var interactive = true; var access = true; var waiting = true; var left = false
        var now = 10_000_000L
        /** When the newest waiting relay copy was made (N1). */
        var copyAt = now
        var probes = 0; var clears = 0; var waitingReads = 0
        val windows = mutableListOf<Pair<Long, Long>>()
        val watch = SeenWatch(
            interactive = { interactive }, access = { access },
            newestCopyAt = { waitingReads++; if (waiting) copyAt else null },
            leftBetween = { f, t -> probes++; windows += f to t; left },
            clearSeen = { clears++ },
            clock = { now },
        )
        fun step(): Long = runBlocking { watch.step() }.also { now += it }
    }

    @Test fun fastOnlyWhileScreenOnAccessAndARelayCopyWaits() {
        val w = World()
        assertEquals(SeenWatch.FAST_MS, w.step())
        assertEquals(SeenWatch.FAST_MS, w.step())
        assertEquals(2, w.probes)
        assertEquals("nobody left an app: no usage catch-up", 0, w.clears)
        w.left = true
        assertEquals(SeenWatch.FAST_MS, w.step())
        assertEquals("an app went to the background: catch up and clear", 1, w.clears)
    }

    @Test fun noUsageReadAndIdleCadence_otherwise() {
        listOf<(World) -> Unit>({ it.interactive = false }, { it.access = false }, { it.waiting = false }).forEach { off ->
            val w = World().apply { left = true }
            off(w)
            repeat(5) { assertEquals(SeenWatch.IDLE_MS, w.step()) }
            assertEquals("no usage probe", 0, w.probes)
            assertEquals("no usage catch-up", 0, w.clears)
        }
        val screenOff = World().apply { interactive = false }
        screenOff.step()
        assertEquals("screen off: not even the database is asked", 0, screenOff.waitingReads)
    }

    @Test fun stopsBeingFastWhenTheCopyIsGone_andProbesOnlyShortWindows() {
        val w = World()
        w.step(); w.step()
        w.waiting = false
        assertEquals(SeenWatch.IDLE_MS, w.step())
        assertEquals(2, w.probes)
        // Each fast probe covers only the seconds since the last one (plus a small overlap); the first covers the idle period.
        val (f1, t1) = w.windows[0]; val (f2, t2) = w.windows[1]
        assertEquals(SeenWatch.IDLE_MS + SeenWatch.OVERLAP_MS, t1 - f1)
        assertEquals(SeenWatch.FAST_MS + SeenWatch.OVERLAP_MS, t2 - f2)
        assertTrue(f2 < t1)
    }

    // N1 (Phase 2 review of 7ff367d): an ALERT copy can wait for days; the fast check is a short burst after a copy is made.
    @Test fun fastOnlyForTenMinutesAfterTheNewestCopy_thenIdle_andAgainForANewCopy() {
        val w = World()
        val start = w.now
        var fast = 0
        while (w.now - start <= SeenWatch.FAST_WINDOW_MS) { assertEquals(SeenWatch.FAST_MS, w.step()); fast++ }
        assertEquals("then the idle cadence, though the copy still waits", SeenWatch.IDLE_MS, w.step())
        val probes = w.probes
        repeat(10) { assertEquals(SeenWatch.IDLE_MS, w.step()) }
        // N1 re-review: after the window, one short read-only probe per idle step (as the old 90 s loop), no catch-up unless
        // an app was left.
        assertEquals("one probe per idle step", probes + 10, w.probes)
        assertEquals(0, w.clears)
        assertEquals(SeenWatch.FAST_WINDOW_MS / SeenWatch.FAST_MS + 1, fast.toLong())
        w.copyAt = w.now                                                   // a new copy was posted
        assertEquals(SeenWatch.FAST_MS, w.step())
    }
}
