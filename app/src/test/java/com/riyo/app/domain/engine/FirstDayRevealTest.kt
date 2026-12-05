package com.riyo.app.domain.engine

import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class FirstDayRevealTest {
    private val zone = ZoneId.of("Europe/London")
    private fun at(day: Int, hour: Int, minute: Int = 0) =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun n(postedAt: Long, level: PriorityLevel = PriorityLevel.NORMAL, demo: Boolean = false, pinned: Boolean = false) =
        RiyoNotification(id = postedAt, key = "k$postedAt", packageName = "p", appName = "A", title = "t", text = "x",
            sender = null, postedAt = postedAt, category = Category.PERSONAL, score = 50, level = level,
            reasons = emptyList(), isRead = false, isPinned = pinned, feedback = 0, isDemo = demo)

    private val installed = at(5, 9)
    private val day = listOf(n(at(5, 10)), n(at(5, 11), PriorityLevel.IMPORTANT), n(at(5, 12)), n(at(5, 13), pinned = true))

    private fun card(all: List<RiyoNotification> = day, now: Long = at(5, 19), observing: Boolean = true, dismissed: Set<String> = emptySet()) =
        FirstDayReveal.of(all, installed, now, zone, observing, dismissed)

    @Test fun showsOnTheFirstEvening() {
        val c = card()!!
        assertEquals(4, c.seen)
        assertEquals(2, c.neededYou)
        assertEquals("Riyo saw 4 notifications today. 2 of them needed you.", c.line)
        assertFalse(c.partial)
    }

    @Test fun notBeforeTheEvening() = assertNull(card(now = at(5, 17, 59)))

    @Test fun notBeforeSixHoursOfUse() {
        assertNull(FirstDayReveal.of(day, at(5, 15), at(5, 19), zone, true, emptySet()))
    }

    @Test fun lateInstallGetsItTheNextEveningCountingOnlyThatDay() {
        val late = at(5, 20)
        val all = listOf(n(at(5, 21)), n(at(6, 9)), n(at(6, 10), PriorityLevel.CRITICAL))
        assertNull(FirstDayReveal.of(all, late, at(5, 23), zone, true, emptySet()))
        val c = FirstDayReveal.of(all, late, at(6, 18), zone, true, emptySet())!!
        assertEquals(2, c.seen)
        assertEquals(1, c.neededYou)
    }

    @Test fun neverAfterTheSecondDay() = assertNull(card(now = at(7, 19)))

    @Test fun dismissedStaysGone() = assertNull(card(dismissed = setOf(FirstDayReveal.KEY)))

    @Test fun nothingSeenShowsNothing_silenceIsNotEvidence() {
        assertNull(card(all = emptyList()))
        assertNull(card(all = listOf(n(at(5, 10), demo = true))))
    }

    @Test fun demoItemsAreNotCounted() {
        assertEquals(4, card(all = day + n(at(5, 14), demo = true))!!.seen)
    }

    @Test fun partialCoverageIsSaid() {
        val c = card(observing = false)!!
        assertTrue(c.partial)
        assertEquals("Riyo saw 4 notifications today, but it may not have seen the whole day. 2 of them needed you.", c.line)
    }

    @Test fun wording_singularAndNone() {
        assertEquals("Riyo saw 1 notification today. None of them needed you right away.", FirstDayReveal.line(1, 0, false))
        assertEquals("Riyo saw 3 notifications today. 1 of them needed you.", FirstDayReveal.line(3, 1, false))
    }

    @Test fun badClockShowsNothing() {
        assertNull(FirstDayReveal.of(day, installed, installed - 1, zone, true, emptySet()))
        assertNull(FirstDayReveal.of(day, 0L, at(5, 19), zone, true, emptySet()))
    }

    @Test fun liveCoverageRewritesTheLine() {
        val c = card()!!
        assertEquals(c, FirstDayReveal.withCoverage(c, observing = true))
        val off = FirstDayReveal.withCoverage(c, observing = false)
        assertTrue(off.partial)
        assertTrue(off.line, off.line.contains("may not have seen the whole day"))
    }
}
