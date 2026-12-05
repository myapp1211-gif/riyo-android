package com.riyo.app.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId

/** Contract v2.3 #51 (a): the Sunday Reset comes once a week, at the day and time you picked, by your local clock. */
class SundayResetTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(s: String, z: ZoneId = zone) = LocalDateTime.parse(s).atZone(z).toInstant().toEpochMilli()

    @Test fun laterThisWeek() =
        assertEquals(at("2026-12-06T18:00"), SundayReset.nextAt(at("2026-12-05T17:01"), zone, DayOfWeek.SUNDAY, 18 * 60))

    @Test fun laterToday() =
        assertEquals(at("2026-12-06T18:00"), SundayReset.nextAt(at("2026-12-06T09:00"), zone, DayOfWeek.SUNDAY, 18 * 60))

    @Test fun exactlyNowOrJustAfter_isNextWeek() {
        assertEquals(at("2026-12-13T18:00"), SundayReset.nextAt(at("2026-12-06T18:00"), zone, DayOfWeek.SUNDAY, 18 * 60))
        assertEquals(at("2026-12-13T18:00"), SundayReset.nextAt(at("2026-12-06T18:01"), zone, DayOfWeek.SUNDAY, 18 * 60))
    }

    @Test fun anyDayAndTime() =
        assertEquals(at("2026-12-07T07:30"), SundayReset.nextAt(at("2026-12-05T12:00"), zone, DayOfWeek.MONDAY, 7 * 60 + 30))

    @Test fun aSkippedLocalTime_movesForward_andIsStillInTheFuture() {
        val ny = ZoneId.of("America/New_York")      // 8 Mar 2026: 2:00 AM does not exist
        val now = at("2026-03-07T12:00", ny)
        val next = SundayReset.nextAt(now, ny, DayOfWeek.SUNDAY, 2 * 60 + 30)
        assertTrue(next > now)
        assertEquals(at("2026-03-08T03:30", ny), next)
    }

    @Test fun outOfRangeMinutes_areClamped() {
        val next = SundayReset.nextAt(at("2026-12-05T12:00"), zone, DayOfWeek.SUNDAY, 99_999)
        assertEquals(at("2026-12-06T23:59"), next)
    }

    @Test fun whenLine() {
        assertEquals("Sunday at 6:00 PM", SundayReset.whenLine(DayOfWeek.SUNDAY, 18 * 60))
        assertEquals("Monday at 7:05 AM", SundayReset.whenLine(DayOfWeek.MONDAY, 7 * 60 + 5))
    }

    @Test fun theWordsNeverCountOrScore() {
        listOf(SundayReset.TITLE, SundayReset.TEXT, SundayReset.PUBLIC_TITLE).forEach {
            assertTrue(it, Regex("(?i)\\d|streak|missed|score|week \\d|in a row").find(it) == null)
        }
    }
}
