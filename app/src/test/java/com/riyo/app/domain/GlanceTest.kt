package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.HOUR
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.behaviour.DayRollup
import com.riyo.app.domain.engine.DigestTimes
import com.riyo.app.domain.engine.GlanceSummary
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.service.Digest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Phase 4F: the widget and the calm summary say a few counts, never content (synthetic data). */
class GlanceTest {
    private fun hours(vararg p: Pair<Int, Int>) = List(24) { h -> p.firstOrNull { it.first == h }?.second ?: 0 }
    private fun rollup(d: LocalDate, unlocks: List<Int>) = DayRollup(
        d, 50, 60, 20, 10, 30, 5, 1, 0, 9, 2, 6, emptyMap(), null, null, null, null, 0,
        null, null, null, null, hours(), unlocks, hours(), hours(), hours(), null, null,
    )

    @Test fun summaryCountsWithoutContent() {
        val fraud = note(level = PriorityLevel.CRITICAL, title = "Bank", text = "Rs 9,999 at SHOP", event = Fixtures.event(EventType.SUSPICIOUS))
        val emi = note(title = "EMI", text = "x", event = Fixtures.event(EventType.EMI_DUE, dueAt = now + 3 * HOUR))
        val promos = (1..5).map { note(level = PriorityLevel.NOISE, title = "Sale", text = "50% off", minutesAgo = it * 30L) }
        val s = GlanceSummary.of(listOf(fraud, emi) + promos, now, zone = zone)
        assertEquals("2 things need you", s.title)
        assertTrue(s.line.contains("1 due today")); assertTrue(s.line.contains("5 held quietly"))
        listOf("9,999", "SHOP", "50%", "Bank").forEach { assertFalse(s.title.contains(it) || s.line.contains(it)) }
        assertTrue(s.worthSaying)
    }

    @Test fun nothingToSayMeansNoNotification() {
        val s = GlanceSummary.of(listOf(note(level = PriorityLevel.NOISE, title = "Promo", text = "x")), now, zone = zone,
            health = com.riyo.app.domain.engine.GlanceHealth.of(com.riyo.app.domain.engine.VisibilityState.OBSERVING, null, null))
        assertEquals("All clear", s.title)
        assertFalse(s.worthSaying)
    }

    @Test fun summaryTimesFollowTheUsersOwnPickups() {
        val today = LocalDate.of(2026, 9, 30)
        val days = (1..7).map { rollup(today.minusDays(it.toLong()), hours(12 to 6, 13 to 2, 21 to 9, 19 to 3)) }
        assertEquals(listOf(12, 21), DigestTimes.infer(days))
        assertEquals(DigestTimes.DEFAULT, DigestTimes.infer(days.take(2)))          // not enough days yet
        assertEquals("12 PM and 9 PM", DigestTimes.label(listOf(12, 21)))
    }

    @Test fun nextAlarmIsTheNextChosenHour() {
        val z = ZoneId.of("Asia/Kolkata")
        val at = Digest.nextTime(listOf(13, 20), LocalDateTime.of(2026, 9, 30, 14, 5), z)!!
        assertEquals(LocalDateTime.of(2026, 9, 30, 20, 0).atZone(z).toInstant().toEpochMilli(), at)
        val tomorrow = Digest.nextTime(listOf(13, 20), LocalDateTime.of(2026, 9, 30, 21, 0), z)!!
        assertEquals(LocalDateTime.of(2026, 10, 1, 13, 0).atZone(z).toInstant().toEpochMilli(), tomorrow)
    }
}
