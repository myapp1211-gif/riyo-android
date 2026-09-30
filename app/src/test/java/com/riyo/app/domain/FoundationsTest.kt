package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.HOUR
import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg.UBER
import com.riyo.app.domain.Msg.group
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.engine.ForbiddenAction
import com.riyo.app.domain.engine.InterruptionPolicy
import com.riyo.app.domain.engine.Reminders
import com.riyo.app.domain.engine.SafeAction
import com.riyo.app.domain.engine.SafeActions
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.ExtractedEvent
import com.riyo.app.domain.model.PriorityLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZonedDateTime

/** Phase 3 foundations: actions offered (and never taken), reminder times, and when Riyo may interrupt. */
class FoundationsTest {
    private fun at(h: Int, m: Int = 0) = ZonedDateTime.of(2026, 9, 30, h, m, 0, 0, zone).toInstant().toEpochMilli()
    private fun due(ts: Long, type: EventType = EventType.WORK_REQUEST) = ExtractedEvent(type, "Expense report", dueAt = ts)

    // ---------------------------------------------------------------- Reminders

    @Test fun reminderIsSuggestedAnHourBeforeATimedDeadline() {
        val report = note(event = due(at(17)))                     // "due at 5 PM", now is 10 AM
        assertEquals(at(16), Reminders.suggestTime(report, now, zone))
    }

    @Test fun dateOnlyDeadlineSuggestsNineInTheMorning() {
        val tomorrow = ZonedDateTime.of(2026, 10, 1, 23, 59, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(ZonedDateTime.of(2026, 10, 1, 9, 0, 0, 0, zone).toInstant().toEpochMilli(),
            Reminders.suggestTime(note(event = due(tomorrow)), now, zone))
    }

    @Test fun noReminderWithoutADeadlineOrWhenTooLate() {
        assertNull(Reminders.suggestTime(note(), now, zone))
        assertNull(Reminders.suggestTime(note(event = due(now + 30 * MIN)), now, zone))
        assertNull(Reminders.suggestTime(note(event = due(now - HOUR)), now, zone))
    }

    @Test fun reminderRequestsAreValidatedAndAreNotALifecycleState() {
        val item = note(event = due(at(17)))
        val r = Reminders.request(item, at(16), now)!!
        assertEquals(item.id, r.notificationId)
        assertNull(Reminders.request(item, now - MIN, now))                                  // in the past
        assertNull(Reminders.request(item.copy(state = AttentionState.HANDLED), at(16), now)) // already handled
        assertEquals(listOf("OPEN", "HANDLED", "DISMISSED", "EXPIRED"), AttentionState.entries.map { it.name })
    }

    // ---------------------------------------------------------------- Actions

    @Test fun actionsOfferedAreSafe() {
        val item = note(event = due(at(17)))
        val actions = SafeActions.actionsFor(item, now, zone)
        assertEquals(listOf(SafeAction.OPEN_ORIGINAL, SafeAction.MARK_HANDLED, SafeAction.NOT_IMPORTANT, SafeAction.SET_REMINDER), actions)
        assertTrue(SafeAction.entries.filter { !it.availableNow }.all { it.requiresConfirmation })
    }

    @Test fun moneyRequestsAreNeverActedOn() {
        val upi = note(event = ExtractedEvent(EventType.UPI_REQUEST, "Money requested"))
        assertTrue(SafeActions.forbiddenFor(upi).containsAll(listOf(ForbiddenAction.APPROVE_UPI, ForbiddenAction.PAY)))
        assertTrue(ForbiddenAction.AUTO_REPLY in SafeActions.forbiddenFor(run(group("Sales Team", "Please review the proposal."))))
    }

    // ---------------------------------------------------------------- Interruptions

    private val arriving = run(Msg.app(UBER, "Uber", "Your driver is 2 minutes away", "", 2))

    @Test fun driverArrivingMayInterruptOnce() {
        val threads = EventThreads.link(listOf(arriving))
        assertTrue(InterruptionPolicy.decide(arriving, now, threads = threads).allowed)
        val key = InterruptionPolicy.keyFor(arriving, threads)
        assertFalse(InterruptionPolicy.decide(arriving, now, threads = threads, alreadyInterrupted = setOf(key)).allowed)
    }

    @Test fun importantButNotUrgentDoesNotInterrupt() {
        val request = run(group("Sales Team", "Please review the proposal."))
        assertTrue(request.needsAttention)
        assertFalse(InterruptionPolicy.decide(request, now).allowed)
    }

    @Test fun noiseSmallTalkAndReadItemsNeverInterrupt() {
        assertFalse(InterruptionPolicy.decide(run(group("Sales Team", "Good morning team")), now).allowed)
        assertFalse(InterruptionPolicy.decide(note(level = PriorityLevel.NOISE), now).allowed)
        assertFalse(InterruptionPolicy.decide(arriving.copy(isRead = true), now).allowed)
        assertFalse(InterruptionPolicy.decide(arriving.copy(state = AttentionState.HANDLED), now).allowed)
    }

    @Test fun supersededUpdatesNeverInterrupt() {
        val assigned = run(Msg.app(UBER, "Uber", "Your driver has been assigned", "", 20))
        val threads = EventThreads.link(listOf(assigned, arriving))
        assertFalse(InterruptionPolicy.decide(assigned, now, threads = threads).allowed)
    }

    @Test fun sleepAndFocusOnlyLetSafetyThrough() {
        val fraud = run(Msg.app("com.google.android.apps.messaging", "Messages", "AX-SBIINB",
            "Suspicious transaction of Rs 9,999 on your card XX1234. If not done by you, call the bank.", 1))
        listOf(AttentionMode.SLEEP, AttentionMode.FOCUS).forEach { m ->
            assertFalse(InterruptionPolicy.decide(arriving, now, mode = m).allowed)
            assertTrue(InterruptionPolicy.decide(fraud, now, mode = m).allowed)
        }
    }

    @Test fun hourlyCapHoldsExceptForSafety() {
        val recent = listOf(now - 10 * MIN, now - 20 * MIN, now - 30 * MIN)
        assertFalse(InterruptionPolicy.decide(arriving, now, recent = recent).allowed)
    }

    @Test fun aDueReminderInterruptsExceptInSleep() {
        val item = note(level = PriorityLevel.NORMAL, event = due(at(17)))
        assertTrue(InterruptionPolicy.decide(item, now, reminderDue = true).allowed)
        assertFalse(InterruptionPolicy.decide(item, now, mode = AttentionMode.SLEEP, reminderDue = true).allowed)
    }
}
