package com.riyo.app.domain.behaviour

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** "Your usual": you against you, weekday vs weekend, complete days only, like with like. */
class BaselineTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val wednesday = LocalDate.of(2026, 9, 30)
    private val hour = 3_600_000L
    private fun day(d: LocalDate, hours: Double, complete: Boolean = true) =
        DayUsage(d, (hours * hour).toLong(), 10, 0, emptyList(), DailyAggregator.dayStart(d, zone), complete)

    private val weekdaysBefore = (1..14L).map { wednesday.minusDays(it) }.filter { DayType.of(it) == DayType.WEEKDAY }

    @Test fun notEnoughDataMeansForming() {
        val two = weekdaysBefore.take(2).map { day(it, 3.0) }
        val s = Baseline.status(two, wednesday)
        assertEquals(BaselineStatus.Forming(DayType.WEEKDAY, 2, 5), s)
        assertEquals("Your picture is still forming: 2 of 5 complete weekdays so far. Riyo compares you only with you, once it has enough.",
            SrioText.forming(s as BaselineStatus.Forming))
    }

    @Test fun partialDaysAndTodayNeverCount() {
        val days = weekdaysBefore.take(4).map { day(it, 3.0) } + day(weekdaysBefore[4], 9.0, complete = false) + day(wednesday, 1.0)
        assertTrue(Baseline.status(days, wednesday) is BaselineStatus.Forming)
    }

    @Test fun weekdaysAndWeekendsAreSeparate() {
        val weekdays = weekdaysBefore.take(5).map { day(it, 3.0) }
        assertEquals(BaselineStatus.Ready(DayType.WEEKDAY, 3 * hour, 5), Baseline.status(weekdays, wednesday))
        val saturday = LocalDate.of(2026, 10, 3)
        val s = Baseline.status(weekdays, saturday)
        assertEquals(BaselineStatus.Forming(DayType.WEEKEND, 0, 3), s)       // weekday data doesn't make a weekend usual
    }

    @Test fun usualIsTheMedian() {
        val days = listOf(1.0, 2.0, 3.0, 4.0, 12.0).zip(weekdaysBefore).map { (h, d) -> day(d, h) }   // one very long day
        assertEquals(3 * hour, (Baseline.status(days, wednesday) as BaselineStatus.Ready).usualMs)
        assertEquals(0L, Baseline.median(emptyList()))
        assertEquals(25L, Baseline.median(listOf(20L, 30L)))
    }

    @Test fun todayIsComparedAtTheSameTimeOfDay() {
        // Each baseline weekday: 1 h in the morning, 3 h in the evening. Now is noon.
        val base = weekdaysBefore.take(5)
        val days = base.map { day(it, 4.0) }
        val sessions = base.flatMap { d ->
            val s = DailyAggregator.dayStart(d, zone)
            listOf(UsageSession("wa", s + 8 * hour, s + 9 * hour), UsageSession("yt", s + 19 * hour, s + 22 * hour))
        }
        val noon = DailyAggregator.dayStart(wednesday, zone) + 12 * hour
        val vs = Baseline.todayVsUsual(days, sessions, wednesday, noon, zone, todayMs = 2 * hour, sessionsKeptFrom = wednesday.minusDays(13))!!
        assertEquals(hour, vs.usualByNowMs)                                  // not the full-day 4 h
        assertEquals("1h 0m above your usual weekday by this time", SrioText.comparison(vs))
        // Sessions no longer kept for enough days: no comparison is claimed.
        assertNull(Baseline.todayVsUsual(days, sessions, wednesday, noon, zone, 2 * hour, sessionsKeptFrom = wednesday.minusDays(2)))
    }

    @Test fun smallDifferencesAreAboutTheSame() {
        val vs = TodayVsUsual(todayMs = 62 * 60_000L, usualByNowMs = 60 * 60_000L, days = 5, type = DayType.WEEKDAY)
        assertEquals("About the same as your usual weekday by this time", SrioText.comparison(vs))
        assertEquals("30m below your usual weekday by this time",
            SrioText.comparison(TodayVsUsual(30 * 60_000L, 60 * 60_000L, 5, DayType.WEEKDAY)))
    }

    @Test fun srioNeverJudges() {
        val lines = listOf(
            SrioText.comparison(TodayVsUsual(9 * hour, hour, 5, DayType.WEEKDAY)),
            SrioText.comparison(TodayVsUsual(0, 5 * hour, 5, DayType.WEEKEND)),
            SrioText.comparison(TodayVsUsual(hour, hour, 5, DayType.WEEKDAY)),
            SrioText.forming(BaselineStatus.Forming(DayType.WEEKEND, 1, 3)),
            SrioText.NOT_ENOUGH, SrioText.PATTERN_OFFER, SrioText.riyoNote(12)!!, SrioText.UNAVAILABLE, SrioText.sessions(40),
        )
        lines.forEach { line -> SrioText.JUDGING.forEach { w -> assertFalse("\"$line\" contains \"$w\"", line.lowercase().contains(w)) } }
    }

    @Test fun durations() {
        assertEquals("0m", SrioText.duration(0))
        assertEquals("under 1m", SrioText.duration(30_000))
        assertEquals("52m", SrioText.duration(52 * 60_000L))
        assertEquals("4h 18m", SrioText.duration((4 * 60 + 18) * 60_000L))
    }
}
