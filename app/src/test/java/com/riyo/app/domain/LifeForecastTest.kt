package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.behaviour.AttentionForecast
import com.riyo.app.domain.behaviour.LifeMinutesCalc
import com.riyo.app.domain.behaviour.ScreenPeriod
import com.riyo.app.domain.behaviour.Weather
import com.riyo.app.domain.model.PriorityLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZonedDateTime

/** Phase 5C: away time is measured, reclaimed time is only claimed above the user's own usual. */
class LifeForecastTest {
    private val MIN = 60_000L
    private fun at(d: LocalDate, h: Int, m: Int = 0) = ZonedDateTime.of(d.atTime(h, m), zone).toInstant().toEpochMilli()
    private val wed = LocalDate.of(2026, 9, 30)   // a weekday

    @Test fun awayIsTheGapsBetweenScreenOnTimesAndGlancesDoNotCount() {
        val screens = listOf(ScreenPeriod(at(wed, 9, 0), at(wed, 9, 10)), ScreenPeriod(at(wed, 9, 13), at(wed, 9, 20)), ScreenPeriod(at(wed, 11, 0), at(wed, 11, 5)))
        val (total, longest, span) = LifeMinutesCalc.away(screens, at(wed, 9, 0), at(wed, 12, 0))
        // 9:10–9:13 is a 3-minute glance gap (not away); 9:20–11:00 (100 min) and 11:05–12:00 (55 min) are.
        assertEquals(155 * MIN, total); assertEquals(100 * MIN, longest); assertEquals(at(wed, 9, 20), span!!.first)
    }

    @Test fun reclaimedOnlyAboveTheUsersOwnUsualWithEnoughDays() {
        val now = at(wed, 12, 0)
        val today = listOf(ScreenPeriod(at(wed, 7, 0), at(wed, 7, 30)))                 // away 7:30–12:00 = 270 min
        fun busyDay(d: LocalDate) = d to listOf(ScreenPeriod(at(d, 7, 0), at(d, 10, 0)), ScreenPeriod(at(d, 10, 30), at(d, 12, 0)))   // away 30 min
        val past = listOf(busyDay(wed.minusDays(1)), busyDay(wed.minusDays(2)), busyDay(wed.minusDays(6)))     // Tue, Mon, Thu: weekdays
        val l = LifeMinutesCalc.of(today, past, now, zone, measuredFrom = at(wed.minusDays(10), 0), measuredTo = now)!!
        assertEquals(270 * MIN, l.awayMs); assertEquals(30 * MIN, l.usualByNowMs); assertEquals(240 * MIN, l.reclaimedMs)
        val few = LifeMinutesCalc.of(today, past.take(2), now, zone, at(wed.minusDays(10), 0), now)!!
        assertNull(few.usualByNowMs); assertNull(few.reclaimedMs)                         // no baseline, no claim
    }

    @Test fun nothingBeforeMeasurementBegan() {
        assertNull(LifeMinutesCalc.of(emptyList(), emptyList(), at(wed, 12, 0), zone, measuredFrom = null, measuredTo = null))
        val l = LifeMinutesCalc.of(emptyList(), emptyList(), at(wed, 12, 0), zone, measuredFrom = at(wed, 11, 0), measuredTo = at(wed, 12, 0))!!
        assertEquals(60 * MIN, l.awayMs)                                                  // only since 11:00
    }

    @Test fun forecastUsesTheUsersOwnHoursAndKnownMoments() {
        val now = at(wed, 21, 0)                                                          // tomorrow is Thursday
        val days = listOf(1L, 2L, 6L, 7L, 8L).map { wed.minusDays(it) }.filter { it.dayOfWeek.value <= 5 }
        val items = days.flatMap { d ->
            (1..8).map { i -> note(level = PriorityLevel.IMPORTANT, title = "Work $i", text = "x").copy(postedAt = at(d, 10, i * 5)) } +
                note(level = PriorityLevel.IMPORTANT, title = "Late", text = "x").copy(postedAt = at(d, 20, 0)) +
                (1..3).map { note(level = PriorityLevel.NOISE, title = "Promo", text = "x").copy(postedAt = at(d, 19, 0)) }    // noise doesn't count
        }
        val f = AttentionForecast.tomorrow(items, listOf(15f to "3 pm meeting"), now, zone)
        assertNotNull(f)
        val parts = f!!.parts.associateBy { it.name }
        assertEquals(Weather.STORMY, parts.getValue("Morning").weather)
        assertEquals(Weather.BUSY, parts.getValue("Afternoon").weather)                    // calm, but a known meeting
        assertEquals(listOf("3 pm meeting"), parts.getValue("Afternoon").known)
        assertTrue(f.headline.contains("stormy morning"))
        assertTrue(f.calmest!!.first !in 14..15)
    }

    @Test fun noForecastWithoutEnoughHistory() {
        val items = listOf(note(level = PriorityLevel.IMPORTANT, title = "x", text = "x").copy(postedAt = at(wed.minusDays(1), 10)))
        assertNull(AttentionForecast.tomorrow(items, emptyList(), at(wed, 21, 0), zone))
    }
}
