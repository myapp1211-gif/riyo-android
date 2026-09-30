package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.DAY
import com.riyo.app.domain.Fixtures.event
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.Dashboard
import com.riyo.app.domain.engine.SpaceState
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Spaces say what happened in words, not "17 notifications". */
class SpaceSummaryTest {
    private fun money(vararg items: com.riyo.app.domain.model.RiyoNotification) =
        Dashboard.summarizeSpaces(items.toList(), now, zone).first { it.space == Category.FINANCE }

    @Test fun moneyShowsWhatHappenedInWords() {
        val s = money(
            note(event = event(EventType.DEBIT, amount = 12_500.0), level = PriorityLevel.IMPORTANT, minutesAgo = 30),
            note(event = event(EventType.CARD_DUE, amount = 12_480.0, dueAt = now + DAY), minutesAgo = 60),
            note(event = event(EventType.REFUND, amount = 1_299.0), level = PriorityLevel.NORMAL, minutesAgo = 90),
        )
        assertEquals(listOf("₹12,500 debited", "Card payment due tomorrow", "₹1,299 refund").toSet(), s.highlights.toSet())
        assertEquals(SpaceState.NEEDS_ATTENTION, s.state)
        assertTrue(s.highlights.none { it.contains("notification") })
    }

    @Test fun openItemsLeadAndAtMostThreeLines() {
        val s = money(
            note(event = event(EventType.CREDIT, amount = 500.0), level = PriorityLevel.NORMAL, minutesAgo = 1),
            note(event = event(EventType.CREDIT, amount = 600.0), level = PriorityLevel.NORMAL, minutesAgo = 2),
            note(event = event(EventType.CREDIT, amount = 700.0), level = PriorityLevel.NORMAL, minutesAgo = 3),
            note(event = event(EventType.UPI_REQUEST, amount = 2_500.0, counterparty = "RAHUL K"), minutesAgo = 50),
        )
        assertEquals(3, s.highlights.size)
        assertEquals("₹2,500 requested by RAHUL K", s.highlights.first())
    }

    @Test fun indianGroupingInHighlights() {
        val s = money(note(event = event(EventType.DEBIT, amount = 125_000.0), minutesAgo = 5))
        assertEquals("₹1,25,000 debited", s.highlights.single())
    }

    @Test fun otpAndNoiseAreNeverHighlights() {
        val s = money(
            note(event = event(EventType.OTP), level = PriorityLevel.NORMAL, minutesAgo = 2),
            note(event = event(EventType.CREDIT, amount = 10.0), level = PriorityLevel.NOISE, minutesAgo = 3),
        )
        assertTrue(s.highlights.isEmpty())
        assertEquals(0, s.recentEvents)
    }

    @Test fun statesDescribeTheSpace() {
        assertEquals(SpaceState.QUIET, money().state)
        assertEquals(SpaceState.NOTHING_IMPORTANT, money(note(level = PriorityLevel.NOISE)).state)
        assertEquals(SpaceState.ACTIVE, money(note(level = PriorityLevel.NORMAL)).state)
        assertEquals(SpaceState.HANDLED, money(note(state = AttentionState.HANDLED), note(state = AttentionState.DISMISSED)).state)
        assertEquals(SpaceState.NEEDS_ATTENTION, money(note(), note(state = AttentionState.HANDLED)).state)
        // Expired is not "handled": the user never dealt with it.
        assertFalse(money(note(minutesAgo = 3 * 24 * 60)).state == SpaceState.HANDLED)
    }

    @Test fun fallbackLineWhenNothingCanBeNamed() {
        val s = money(note(), note(level = PriorityLevel.NORMAL, event = event(EventType.STATEMENT)))
        assertEquals("1 needs attention · 1 recent event", s.summaryLine)
    }
}
