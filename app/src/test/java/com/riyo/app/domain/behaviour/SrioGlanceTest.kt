package com.riyo.app.domain.behaviour

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Srio at a glance: every number is derived from what was measured; nothing is invented, and nothing judges. */
class SrioGlanceTest {
    private val today = LocalDate.of(2026, 10, 1)        // a Thursday
    private fun hours(vararg pairs: Pair<Int, Int>) = MutableList(24) { 0 }.also { l -> pairs.forEach { (h, v) -> l[h] = v } }
    private fun rollup(d: LocalDate, checks: List<Int> = hours(), switches: List<Int> = hours(), screen: List<Int> = hours(), longest: Long = 0, late: Long = 0,
                       runs: Map<String, Int> = emptyMap()) = DayRollup(
        d, checks.sum(), checks.sum(), 0, 0, switches.sum(), 0, 0, longest * 60_000, null, runs.values.sum(), 0, runs, null, null, null, null, late * 60_000,
        null, null, null, null, screen, checks, checks, hours(), switches, null, null,
    )
    private fun day(screen: List<Int>, isToday: Boolean = false) = SrioDayModel(
        day = today, isToday = isToday, screenMs = screen.sum() * 60_000L, sessions = 0, unlocks = 0, measuredFrom = null, checks = null,
        comparison = null, forming = null, availableMs = null, rhythm = screen.mapIndexed { h, m -> HourSlot(h, m * 60_000L, 0, emptyList()) },
        parts = emptyList(), categories = emptyList(), apps = emptyList(), switching = null, afterNotifications = null, riyo = null,
    )

    @Test fun signalsComeFromTheRollupAndUsualNeedsThreeDays() {
        val screen = hours(9 to 20, 10 to 30, 21 to 40)
        val r = rollup(today, checks = hours(10 to 9, 11 to 6, 21 to 2), switches = hours(9 to 12, 10 to 8), screen = screen)
        val past = (1..5).map { rollup(today.minusDays(it.toLong()), checks = hours(10 to 10 + it), switches = hours(9 to 4)) }
        val s = SrioGlance.signals(r, day(screen), past, null).associateBy { it.kind }
        assertEquals("17", s.getValue(SignalKind.CHECKING).value)
        assertEquals("checks", s.getValue(SignalKind.CHECKING).unit)
        assertEquals(10 to 12, s.getValue(SignalKind.CHECKING).window)
        assertEquals(13L, s.getValue(SignalKind.CHECKING).usual)               // median of 11..15
        assertEquals(9 to 11, s.getValue(SignalKind.SWITCHING).window)
        assertNull("two days are not a usual", SrioGlance.signals(r, day(screen), past.take(2), null).first().usual)
        // A single switch reads as one.
        assertEquals("switch", SrioGlance.signals(rollup(today, switches = hours(9 to 1)), day(hours()), emptyList(), null)
            .first { it.kind == SignalKind.SWITCHING }.unit)
    }

    @Test fun quietIsWakingHoursOnlyAndNeverTheFuture() {
        val screen = hours(8 to 30, 9 to 10, 13 to 20, 18 to 5)          // quiet 10–13 (3h) and 14–18 (4h)
        assertEquals(14 to 18, SrioGlance.quiet(screen, null))
        assertEquals("only hours already past count today", 10 to 13, SrioGlance.quiet(screen, 16))
        assertNull("night isn't a quiet stretch", SrioGlance.quiet(hours(7 to 1, 8 to 9, 9 to 9, 10 to 9, 11 to 9, 12 to 9, 13 to 9, 14 to 9, 15 to 9, 16 to 9, 17 to 9, 18 to 9, 19 to 9, 20 to 9, 21 to 9, 22 to 9), null))
        assertEquals("2h", SrioGlance.hours(2))
    }

    @Test fun theHourOpensWithItsOwnNumbersAndANoteOnlyWhenTrue() {
        val screen = hours(10 to 25)
        val r = rollup(today, checks = hours(10 to 8, 11 to 3, 20 to 1), screen = screen)
        val h = SrioGlance.hour(10, r, day(screen))
        assertEquals(25, h.screenMin); assertEquals(8, h.checks)
        assertEquals("Most of your checking happened around here.", h.note)
        assertNull(SrioGlance.hour(20, r, day(screen)).note)
    }

    @Test fun compareIsNeutralAndYouAgainstYou() {
        assertEquals("8m above your usual", SrioGlance.compareLine(TodayVsUsual(32 * 60_000L, 24 * 60_000L, 5, DayType.WEEKDAY)))
        assertEquals("12m below your usual", SrioGlance.compareLine(TodayVsUsual(40 * 60_000L, 52 * 60_000L, 5, DayType.WEEKDAY)))
        assertEquals("Close to your usual", SrioGlance.compareLine(TodayVsUsual(100 * 60_000L, 97 * 60_000L, 5, DayType.WEEKDAY)))
        assertNull(SrioGlance.compareLine(null))
    }

    @Test fun theRevealedFactIsEvidenceOrNothing() {
        val screen = hours(10 to 20, 11 to 20)
        val r = rollup(today, checks = hours(10 to 9, 11 to 5, 20 to 2), screen = screen)
        assertEquals("Most of the day's checking happened between 10 AM–12 PM.", SrioGlance.reveal(r, day(screen), null))
        // Spread-out checking says nothing about checking; a quiet stretch can still be named.
        val spread = rollup(today, checks = hours(8 to 2, 12 to 2, 15 to 2, 19 to 2, 22 to 2), screen = hours(8 to 5, 19 to 5, 22 to 5))
        assertEquals("Your phone was quiet between 9 AM–7 PM.", SrioGlance.reveal(spread, day(hours(8 to 5, 19 to 5, 22 to 5)), null))
        assertNull(SrioGlance.reveal(rollup(today), day(hours(7 to 9, 8 to 9, 9 to 9, 10 to 9, 11 to 9, 12 to 9, 13 to 9, 14 to 9, 15 to 9, 16 to 9, 17 to 9, 18 to 9, 19 to 9, 20 to 9, 21 to 9, 22 to 9)), null))
    }

    @Test fun seeWhyIsThePatternsOwnMeasureByDay() {
        val days = (1..9).map { rollup(today.minusDays(it.toLong()), checks = hours(8 to it, 9 to 1)) }
        val p = BehaviourPattern(PatternType.TIME_WINDOW_CHECKING, DayType.WEEKDAY, 8, 10,
            PatternEvidence(5, 6, 9, measure = "checks 8–10 AM", rule = "r"), Confidence.MEDIUM, today)
        val (unit, series) = SrioGlance.series(p, days)
        assertEquals("checks", unit)
        assertTrue("weekdays only", series.all { DayType.of(it.first) == DayType.WEEKDAY })
        assertTrue(series.size <= 7)
        assertEquals(series.sortedBy { it.first }, series)
        series.forEach { (d, v) -> assertEquals(today.toEpochDay() - d.toEpochDay() + 1, v) }
    }

    @Test fun patternsBecomeAFewTilesAndAppsStayBehindATap() {
        fun pi(p: BehaviourPattern) = p to Insight(p.key, Basis.OBSERVED, "t", "s", "w", null, "on 5 of 6 weekdays", null, p.confidence, "c")
        val ev = PatternEvidence(5, 6, 9, measure = "m", rule = "r")
        val list = listOf(
            pi(BehaviourPattern(PatternType.TIME_WINDOW_CHECKING, DayType.WEEKDAY, 8, 10, ev, Confidence.HIGH, today)),
            pi(BehaviourPattern(PatternType.REPEATED_SHORT_SESSIONS, DayType.WEEKDAY, null, null, ev.copy(packageName = "com.a"), Confidence.MEDIUM, today)),
            pi(BehaviourPattern(PatternType.REPEATED_SHORT_SESSIONS, DayType.WEEKDAY, null, null, ev.copy(packageName = "com.b"), Confidence.LOW, today)),
            pi(BehaviourPattern(PatternType.LATE_NIGHT_USE, DayType.WEEKDAY, null, null, ev, Confidence.MEDIUM, today)),
        )
        val tiles = SrioGlance.tiles(list)
        assertEquals(3, tiles.size)
        assertEquals("Morning", tiles.first().title); assertEquals("Consistent checking", tiles.first().word)
        val apps = tiles.first { it.word == "Short repeated sessions" }
        assertEquals(listOf("com.a", "com.b"), apps.apps)
        tiles.forEach { t -> assertFalse("no app name on a tile", t.title.contains("com.") || t.word.contains("com.")) }
    }

    @Test fun nothingOnScreenJudges() {
        val words = MomentWords.all + listOf(SrioGlance.wordOf(PatternType.LATE_NIGHT_USE), SrioGlance.compareLine(TodayVsUsual(90 * 60_000L, 30 * 60_000L, 5, DayType.WEEKDAY))!!)
        words.forEach { w -> SrioText.JUDGING.forEach { j -> assertFalse("'$w' contains '$j'", w.lowercase().contains(j)) } }
    }

    private object MomentWords { val all = PatternType.entries.map { SrioGlance.wordOf(it) } + SignalKind.entries.map { it.label } }
}
