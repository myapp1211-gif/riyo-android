package com.riyo.app.ui

import com.riyo.app.ui.components.formatTime
import com.riyo.app.ui.screens.dayAndTime
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Riyo Centre "When Riyo couldn't see": the time is said once ("2:55 AM", not "2:55 AM 2:55 AM"). */
class DayAndTimeTest {
    private val zone = ZoneId.systemDefault()
    private fun at(d: LocalDate, h: Int, m: Int) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()

    @Test fun today_isTheTimeOnce_otherDaysCarryTheDay() {
        val today = LocalDate.now(zone)
        val t = at(today, 2, 55)
        assertEquals(formatTime(t), dayAndTime(t))
        val y = at(today.minusDays(1), 23, 10)
        assertEquals("Yesterday ${formatTime(y)}", dayAndTime(y))
        val older = at(today.minusDays(5), 9, 0)
        assertEquals(today.minusDays(5).format(java.time.format.DateTimeFormatter.ofPattern("d MMM")) + " " + formatTime(older), dayAndTime(older))
    }
}
