package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.engine.Focus
import com.riyo.app.domain.engine.GlanceHealth
import com.riyo.app.domain.engine.GlanceSummary
import com.riyo.app.domain.engine.Horizon
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.dial.DialSpec
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.domain.engine.dio.world.DioWorldModel
import com.riyo.app.ui.dio.dial.home.DioLookModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 0.57.2 Phase 2 (A18, OWNER-0572-COVERAGE-Q1..Q9): thresholds, the 24 h hold-back, the first-day rule and the
 * no-false-all-clear parity across every surface that can say "Nothing needs you". Matrix items 11 to 17 and 26 to 30.
 */
class CoveragePresentationTest {
    private val now = 1_800_000_000_000L
    private val min = 60_000L
    private val hour = 60 * min
    private val day = 24 * hour

    // ------------------------------------------------------------ thresholds (59 s, 9:59, 10:00)

    @Test fun gapsUnderTenMinutes_influenceNoSurface_butTenMinutesAndOpenGapsDo() {
        val periods = listOf(
            BlindPeriod(1, now - 3 * hour, now - 3 * hour + 59_000L, "X"),
            BlindPeriod(2, now - 2 * hour, now - 2 * hour + (10 * min - 1), "X"),
        )
        assertEquals("59 s and 9:59.999 are recorded elsewhere but never counted", emptyList<LongRange>(), DioWorldModel.coverageGaps(periods, now, 7))
        val ten = BlindPeriod(3, now - hour, now - hour + 10 * min, "X")
        assertEquals(1, DioWorldModel.coverageGaps(periods + ten, now, 7)!!.size)
        val open = BlindPeriod(4, now - 2 * min, null, "X")
        assertEquals("an open gap always counts", 1, DioWorldModel.coverageGaps(listOf(open), now, 7)!!.size)
        assertEquals(Visibility.NOTICE_AFTER_MS, DioWorldModel.MIN_FOG_MS)
    }

    @Test fun fullyObservedNow_overCountedGaps_holdsBack24hInclusive_thenReturns() {
        val end = now - day
        val gap = (end - 10 * min)..end
        assertFalse("exactly 24 h: still held", DioWorldModel.fullyObservedNow(VisibilityState.OBSERVING, listOf(gap), now))
        assertTrue("24 h + 1 ms: calm returns", DioWorldModel.fullyObservedNow(VisibilityState.OBSERVING, listOf(gap), now + 1))
        assertFalse("not observing", DioWorldModel.fullyObservedNow(VisibilityState.UNKNOWN, emptyList(), now))
        assertFalse("gaps not provided: Riyo cannot vouch", DioWorldModel.fullyObservedNow(VisibilityState.OBSERVING, null, now))
        assertTrue(DioWorldModel.fullyObservedNow(VisibilityState.OBSERVING, emptyList(), now))
    }

    // ------------------------------------------------------------ D-8 first day

    @Test fun windowCoverage_firstDay_andUnknownStart_areNeverCovered() {
        val from = now - day
        val ok = DioWorldModel.windowCoverage(VisibilityState.OBSERVING, emptyList(), from, now, true, observingSince = from - 1)
        assertEquals(DioCoverage.COVERED, ok)
        assertEquals("exactly at the window start", DioCoverage.COVERED, DioWorldModel.windowCoverage(VisibilityState.OBSERVING, emptyList(), from, now, true, observingSince = from))
        assertEquals("began after the window start", DioCoverage.PARTIAL, DioWorldModel.windowCoverage(VisibilityState.OBSERVING, emptyList(), from, now, true, observingSince = from + 1))
        assertEquals("unknown start", DioCoverage.PARTIAL, DioWorldModel.windowCoverage(VisibilityState.OBSERVING, emptyList(), from, now, true, observingSince = null))
        assertEquals("never inferred from zero", DioCoverage.PARTIAL, DioWorldModel.windowCoverage(VisibilityState.OBSERVING, emptyList(), from, now, true, observingSince = 0L))
        assertTrue(DioWorldModel.coveredWindow(DioCoverage.COVERED, from, from))
        assertFalse(DioWorldModel.coveredWindow(DioCoverage.COVERED, from + 1, from))
        assertFalse(DioWorldModel.coveredWindow(DioCoverage.COVERED, null, from))
    }

    // ------------------------------------------------------------ the parity table (no false all-clear)

    private data class Fx(val name: String, val state: VisibilityState, val periods: List<BlindPeriod>, val storageOk: Boolean = true, val calm: Boolean)

    private val fixtures = listOf(
        Fx("control: observing, no gaps", VisibilityState.OBSERVING, emptyList(), calm = true),
        Fx("control: a 59 s gap an hour ago", VisibilityState.OBSERVING, listOf(BlindPeriod(1, now - hour, now - hour + 59_000L, "X")), calm = true),
        Fx("control: a gap that ended 24 h + 1 ms ago", VisibilityState.OBSERVING, listOf(BlindPeriod(1, now - day - 10 * min - 1, now - day - 1, "X")), calm = true),
        Fx("open gap", VisibilityState.OBSERVING, listOf(BlindPeriod(1, now - 3 * min, null, "X")), calm = false),
        Fx("closed 10-minute gap", VisibilityState.OBSERVING, listOf(BlindPeriod(1, now - 11 * min, now - min, "X")), calm = false),
        Fx("closed 30-minute gap 23 h ago", VisibilityState.OBSERVING, listOf(BlindPeriod(1, now - 23 * hour - 30 * min, now - 23 * hour, "X")), calm = false),
        Fx("exactly 24 h after a 10-minute gap", VisibilityState.OBSERVING, listOf(BlindPeriod(1, now - day - 10 * min, now - day, "X")), calm = false),
        Fx("state UNKNOWN", VisibilityState.UNKNOWN, emptyList(), calm = false),
        Fx("state DISCONNECTED", VisibilityState.DISCONNECTED, emptyList(), calm = false),
        Fx("state NO_ACCESS", VisibilityState.NO_ACCESS, emptyList(), calm = false),
        Fx("state PAUSED", VisibilityState.PAUSED, emptyList(), calm = false),
        Fx("storage problem", VisibilityState.OBSERVING, emptyList(), storageOk = false, calm = false),
    )

    private val calmWords = listOf("Nothing needs", "All clear", "Nothing new", "quiet", "calm", "Nothing open", "Nothing settled", "You're clear", "No need to check", "Everything is fine", "No issues")

    private fun spec(): DialSpec = DialSpec(0L, 14f, null, emptyList(), emptyList(), "", "")

    private fun surfaces(f: Fx): Map<String, String> {
        val fo = Visibility.fullyObservedNow(f.state, f.periods, now, f.storageOk)
        val health = GlanceHealth.of(f.state, Visibility.holdBack(f.periods, now), if (f.storageOk) null else ("Storage" to "Riyo isn't reading notifications right now."))
        val glance = GlanceSummary(0, 0, 0, 0, 0, health)
        val horizon = Horizon.of(0, 0, emptyList(), 0, 0, 0, needsYou = 0, allClearAllowed = fo, updated = "3:41 pm")
        val orb = DioLookModel.orb(spec(), f.state, fo)
        val focus = Focus.of(AttentionPlanner.planWithGuard(emptyList(), now, zone), fullyObserved = fo)
        return mapOf(
            "orb" to (orb.label + " " + orb.spoken),
            "widget title" to glance.title, "widget line" to glance.line,
            "home headline" to (horizon.centre + " " + horizon.sub.orEmpty()),
            "focus" to (focus.title + " " + focus.detail.orEmpty()),
        )
    }

    @Test fun noSurfaceSaysCalmUnlessFullyObserved_andEveryControlStillDoes() {
        fixtures.forEach { f ->
            val s = surfaces(f)
            if (f.calm) {
                assertTrue("${f.name}: orb", s.getValue("orb").contains("Nothing needs you"))
                assertEquals("${f.name}: widget", "All clear", s.getValue("widget title"))
                assertEquals("${f.name}: widget line", "Nothing new. No need to check.", s.getValue("widget line"))
                assertTrue("${f.name}: home", s.getValue("home headline").startsWith("Nothing needs you."))
                assertTrue("${f.name}: focus", s.getValue("focus").startsWith("You're clear."))
            } else {
                s.forEach { (surface, text) ->
                    calmWords.forEach { w -> assertFalse("${f.name}: $surface says '$w' in '$text'", text.contains(w, ignoreCase = true)) }
                }
                assertTrue("${f.name}: the orb shows the conservative count", s.getValue("orb").contains("0 active situations") || s.getValue("orb").contains("0 Active"))
            }
        }
    }

    @Test fun theNoClaimStates_areTheSpecWords() {
        val held = surfaces(fixtures.first { it.name == "closed 10-minute gap" })
        assertEquals("Riyo", held.getValue("widget title"))
        assertEquals("Open Riyo", held.getValue("widget line"))
        assertEquals("Updated 3:41 pm ", held.getValue("home headline"))
        assertEquals("Active Situations 0 active situations.", held.getValue("orb"))
        // blind now: the widget carries the action instead
        val blind = surfaces(fixtures.first { it.name == "state NO_ACCESS" })
        assertEquals("Riyo needs notification access", blind.getValue("widget title"))
        assertEquals("Turn it on to see what needs you.", blind.getValue("widget line"))
    }

    @Test fun counts_areNeverHedged_andAlwaysKept() {
        val s = GlanceSummary(2, 1, 1, 3, 0, GlanceHealth.of(VisibilityState.OBSERVING, BlindPeriod(1, now - hour, now, "X"), null))
        assertEquals("2 things need you", s.title)
        assertEquals("1 due today · 1 can wait · 3 held quietly", s.line)
        val h = Horizon.of(2, 0, emptyList(), 0, 0, 0, needsYou = 2, allClearAllowed = false)
        assertEquals("2 things need you", h.centre)
        assertFalse("no 'Nothing needs you yet.' either", h.sub.orEmpty().contains("Nothing needs"))
    }

    @Test fun holdBackOnlyHidesTheCalmWords_neverTheWidgetsActionOrCounts() {
        val gap = BlindPeriod(1, now - 11 * min, now - min, "X")
        val health = GlanceHealth.of(VisibilityState.OBSERVING, Visibility.holdBack(listOf(gap), now), null)
        assertFalse(health.allClear)
        assertNotNull(health.title)
    }
}
