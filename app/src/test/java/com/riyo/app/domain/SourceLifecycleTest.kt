package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.DAY
import com.riyo.app.domain.Fixtures.HOUR
import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.event
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.ShadeReaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A notification being dealt with ≠ the thing it is about being done. Synthetic items only. */
class SourceLifecycleTest {
    private fun RiyoNotification.cleared(by: ShadeReaction = ShadeReaction.CLEARED_BY_APP, minutesAgo: Long = 1) =
        copy(reaction = by, reactedAt = now - minutesAgo * MIN)
    private fun state(n: RiyoNotification) = AttentionLifecycle.effectiveState(n, now)

    @Test fun ordinaryItemsClearWithTheirNotification() {
        listOf(ShadeReaction.OPENED, ShadeReaction.DISMISSED, ShadeReaction.CLEARED_BY_APP, ShadeReaction.CLEARED_IN_BULK).forEach { r ->
            val n = note(space = Category.PERSONAL, event = event(EventType.MESSAGE)).cleared(r)
            assertEquals(r.name, AttentionState.HANDLED, state(n))
            assertTrue(AttentionPlanner.plan(listOf(n), now, Fixtures.zone).isEmpty())
        }
        assertEquals(AttentionState.HANDLED, state(note(space = Category.PERSONAL).cleared()))
    }

    @Test fun t09_actionableEventsOutliveTheirNotification() {
        val meeting = note(event = event(EventType.MEETING_CHANGE), space = Category.WORK, title = "Meeting moved to 3 PM").cleared()
        val bill = note(event = event(EventType.BILL_DUE, dueAt = now + 2 * DAY)).cleared()
        val request = note(event = event(EventType.UPI_REQUEST)).cleared()
        val flight = note(event = event(EventType.TRAVEL_CHANGE), title = "Flight cancelled").cleared()
        listOf(meeting, bill, request, flight).forEach { n ->
            assertEquals(n.event!!.type.name, AttentionState.OPEN, state(n))
            assertTrue(n.event!!.type.name, AttentionPlanner.isOpen(n, now))
        }
    }

    @Test fun t10_codesKeepTheirOwnExpiry() {
        val code = note(event = event(EventType.OTP), minutesAgo = 3).cleared(ShadeReaction.OPENED)
        assertEquals("unchanged: a code is open until its 10 minutes pass", AttentionState.OPEN, state(code))
        val old = note(event = event(EventType.OTP), minutesAgo = 30).cleared(ShadeReaction.OPENED, minutesAgo = 25)
        assertEquals(AttentionState.EXPIRED, state(old))
    }

    @Test fun t11_safetyFloorIsUntouched() {
        val fraud = note(level = PriorityLevel.CRITICAL, event = event(EventType.SUSPICIOUS)).cleared(ShadeReaction.DISMISSED)
        val failed = note(level = PriorityLevel.CRITICAL, event = event(EventType.PAYMENT_FAILED)).cleared()
        val login = note(level = PriorityLevel.CRITICAL, title = "New login to your account", text = "Was this you? Secure your account").cleared()
        listOf(fraud, failed, login).forEach { assertEquals(AttentionState.OPEN, state(it)) }
        val plan = AttentionPlanner.plan(listOf(fraud, failed, login), now, Fixtures.zone)
        assertEquals(3, plan[AttentionBucket.NOW]?.size)
    }

    @Test fun yourDecisionsWin() {
        assertEquals("kept in Attention", AttentionState.OPEN, state(note(pinned = true).cleared()))
        assertEquals("your ✓ stays a ✓", AttentionState.HANDLED, state(note(state = AttentionState.HANDLED).cleared()))
        assertEquals(AttentionLifecycle.Basis.CONFIRMED, AttentionLifecycle.basis(note(state = AttentionState.HANDLED).cleared(), now))
        assertEquals(AttentionLifecycle.Basis.INFERRED, AttentionLifecycle.basis(note(space = Category.PERSONAL).cleared(), now))
        assertEquals(AttentionState.DISMISSED, state(note(state = AttentionState.DISMISSED).cleared()))
    }

    @Test fun expiredBeforeItWasClearedStaysExpired() {
        val n = note(space = Category.PERSONAL, minutesAgo = 3 * 24 * 60).cleared(minutesAgo = 10)
        assertEquals(AttentionState.EXPIRED, state(n))
        val early = note(space = Category.PERSONAL, minutesAgo = 3 * 24 * 60).copy(reaction = ShadeReaction.OPENED, reactedAt = now - 3 * DAY + HOUR)
        assertEquals(AttentionState.HANDLED, state(early))
    }
}
