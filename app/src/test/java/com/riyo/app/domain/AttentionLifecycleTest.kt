package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.DAY
import com.riyo.app.domain.Fixtures.HOUR
import com.riyo.app.domain.Fixtures.event
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.engine.AttentionAction.DISMISS
import com.riyo.app.domain.engine.AttentionAction.HANDLE
import com.riyo.app.domain.engine.AttentionAction.REOPEN
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.DigestGenerator
import com.riyo.app.domain.model.AttentionState.DISMISSED
import com.riyo.app.domain.model.AttentionState.EXPIRED
import com.riyo.app.domain.model.AttentionState.HANDLED
import com.riyo.app.domain.model.AttentionState.OPEN
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AttentionLifecycleTest {

    // ---------------------------------------------------------------- every transition

    @Test fun openCanBeHandledOrDismissed() {
        assertEquals(HANDLED, AttentionLifecycle.transition(OPEN, HANDLE))
        assertEquals(DISMISSED, AttentionLifecycle.transition(OPEN, DISMISS))
    }

    @Test fun handledAndDismissedCanBeReopened() {
        assertEquals(OPEN, AttentionLifecycle.transition(HANDLED, REOPEN))
        assertEquals(OPEN, AttentionLifecycle.transition(DISMISSED, REOPEN))
    }

    @Test fun invalidTransitionsChangeNothing() {
        assertNull(AttentionLifecycle.transition(OPEN, REOPEN))
        assertNull(AttentionLifecycle.transition(HANDLED, HANDLE))
        assertNull(AttentionLifecycle.transition(HANDLED, DISMISS))      // no silent re-labelling of a decision
        assertNull(AttentionLifecycle.transition(DISMISSED, DISMISS))
        assertNull(AttentionLifecycle.transition(DISMISSED, HANDLE))
    }

    @Test fun expiredIsNeverAStoredResult() {
        AttentionState.entries.forEach { from ->
            com.riyo.app.domain.engine.AttentionAction.entries.forEach { action ->
                assertTrue(AttentionLifecycle.transition(from, action) != EXPIRED)
            }
        }
        assertEquals(OPEN, AttentionState.fromStored("EXPIRED"))       // even a bad row can't store it
        assertEquals(OPEN, AttentionState.fromStored(null))
    }

    // ---------------------------------------------------------------- effective state and expiry

    @Test fun freshItemIsOpenAndInAttention() {
        val n = note()
        assertEquals(OPEN, AttentionLifecycle.effectiveState(n, now))
        assertTrue(AttentionPlanner.isOpen(n, now))
    }

    @Test fun handledAndDismissedLeaveAttention() {
        assertFalse(AttentionPlanner.isOpen(note(state = HANDLED), now))
        assertFalse(AttentionPlanner.isOpen(note(state = DISMISSED), now))
        assertEquals(HANDLED, AttentionLifecycle.effectiveState(note(state = HANDLED), now))
    }

    @Test fun noDeadlineItemExpiresAfter48Hours() {
        val young = note(minutesAgo = 47 * 60)
        val old = note(minutesAgo = 49 * 60)
        assertEquals(OPEN, AttentionLifecycle.effectiveState(young, now))
        assertEquals(EXPIRED, AttentionLifecycle.effectiveState(old, now))
        assertFalse(AttentionPlanner.isOpen(old, now))
    }

    @Test fun deadlineKeepsAnItemOpenUntilADayAfterIt() {
        val dueIn5Days = note(minutesAgo = 3 * 24 * 60, event = event(EventType.BILL_DUE, dueAt = now + 5 * DAY))
        assertEquals(OPEN, AttentionLifecycle.effectiveState(dueIn5Days, now))
        val dueYesterday = note(minutesAgo = 4 * 24 * 60, event = event(EventType.BILL_DUE, dueAt = now - 12 * HOUR))
        assertEquals(OPEN, AttentionLifecycle.effectiveState(dueYesterday, now))            // overdue is worth knowing
        val longGone = note(minutesAgo = 6 * 24 * 60, event = event(EventType.BILL_DUE, dueAt = now - 3 * DAY))
        assertEquals(EXPIRED, AttentionLifecycle.effectiveState(longGone, now))
    }

    @Test fun freshOverdueNoticeIsOpenEvenIfTheDueDateIsOld() {
        val n = note(minutesAgo = 30, event = event(EventType.CARD_DUE, dueAt = now - 5 * DAY))
        assertEquals(OPEN, AttentionLifecycle.effectiveState(n, now))
    }

    @Test fun pinnedNeverExpiresByTime() {
        val n = note(minutesAgo = 10 * 24 * 60, pinned = true, level = PriorityLevel.LOW)
        assertEquals(OPEN, AttentionLifecycle.effectiveState(n, now))
        assertTrue(AttentionPlanner.isOpen(n, now))
    }

    @Test fun userDecisionWinsOverExpiry() {
        val n = note(minutesAgo = 5 * 24 * 60, state = HANDLED)
        assertEquals(HANDLED, AttentionLifecycle.effectiveState(n, now))
    }

    @Test fun lowValueOpenItemIsNotInAttention() {
        val n = note(level = PriorityLevel.LOW)
        assertEquals(OPEN, AttentionLifecycle.effectiveState(n, now))
        assertFalse(AttentionPlanner.isOpen(n, now))
    }

    // ---------------------------------------------------------------- history is preserved

    @Test fun handledItemsStillCountInTheDigest() {
        val digest = DigestGenerator().build(listOf(note(state = HANDLED), note(state = DISMISSED), note()), windowStart = 0)
        assertEquals(3, digest.total)
    }
}
