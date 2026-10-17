package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.event
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.ComingUp
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * OD-1 expiry (owner OWNER-OD1-EXPIRY, OWNER-OD1-FIX-O1, 2026-10-09; gate OWNER-OD1-FIX-GATE). Per alert, by instant:
 * an alert posted at or before its due time expires at due + 1 day; an alert posted after its due time stays 48 h from
 * that alert. One-time codes, pinned items and items without a deadline keep their own rules. All synthetic.
 */
class Od1ExpiryTest {
    private val zone: ZoneId = ZoneId.of("Asia/Kolkata")
    private val dueDate: LocalDate = LocalDate.of(2026, 10, 10)
    private val day = AttentionLifecycle.DAY
    private val hour = AttentionLifecycle.HOUR
    private fun at(d: LocalDate, h: Int = 10, m: Int = 0): Long = d.atTime(LocalTime.of(h, m)).atZone(zone).toInstant().toEpochMilli()
    /** Due dates as the parsers store a date without a time: end of the day. */
    private fun endOf(d: LocalDate): Long = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1

    private fun bill(dueAt: Long, postedAt: Long): RiyoNotification =
        note(title = "Card payment due", text = "Card bill", pkg = "com.synthetic.card", app = "CardCo",
            event = event(EventType.CARD_DUE, amount = 5000.0, dueAt = dueAt)).copy(postedAt = postedAt)

    private fun state(n: RiyoNotification, t: Long) = AttentionLifecycle.effectiveState(n, t)

    // (1) An alert on the due date expires at due + 1 day, not 48 h after it arrived.
    @Test fun alertOnTheDueDate_expiresAtDuePlusOneDay() {
        val due = endOf(dueDate)
        val b = bill(due, postedAt = at(dueDate, 15, 55))
        assertEquals(due + day, AttentionLifecycle.expiresAt(b))
        assertEquals(AttentionState.OPEN, state(b, due + day))
        assertEquals("T+2 morning: gone (was still OPEN under the later-of rule)", AttentionState.EXPIRED, state(b, at(dueDate.plusDays(2), 9)))
    }

    // (2) An alert first received the day after the due date stays at least 48 h from that alert.
    @Test fun alertTheDayAfterDue_staysFortyEightHoursFromIt() {
        val due = endOf(dueDate)
        val posted = at(dueDate.plusDays(1), 10)
        val b = bill(due, postedAt = posted)
        assertEquals(posted + 48 * hour, AttentionLifecycle.expiresAt(b))
        assertEquals(AttentionState.OPEN, state(b, posted + 47 * hour))
        assertEquals(AttentionState.EXPIRED, state(b, posted + 48 * hour + 1))
    }

    // (3) A due date with a time: an alert after that time on the due day takes the 48 h branch; at the time, the due branch.
    @Test fun alertAfterAnExplicitDueTime_onTheDueDay_takesTheFortyEightHourBranch() {
        val due = at(dueDate, 15, 0)
        val late = bill(due, postedAt = at(dueDate, 18, 0))
        assertEquals(at(dueDate, 18, 0) + 48 * hour, AttentionLifecycle.expiresAt(late))
        val onTime = bill(due, postedAt = due)
        assertEquals("posted exactly at the due time: due + 1 day", due + day, AttentionLifecycle.expiresAt(onTime))
    }

    // (4) T-2 alert plus a T+1 reminder: each alert by its own receipt; the reminder lives 48 h (accepted, OWNER-OD1-FIX-O1).
    @Test fun earlyAlertAndPostDueReminder_theReminderLivesFortyEightHours() {
        val due = endOf(dueDate)
        val early = bill(due, postedAt = at(dueDate.minusDays(2)))
        val reminder = bill(due, postedAt = at(dueDate.plusDays(1)))
        assertEquals(due + day, AttentionLifecycle.expiresAt(early))
        assertEquals(at(dueDate.plusDays(1)) + 48 * hour, AttentionLifecycle.expiresAt(reminder))
        val items = listOf(early, reminder)
        fun planned(t: Long) = AttentionPlanner.planWithGuard(items, t, zone).buckets.values.flatten().map { it.id }
        assertEquals(listOf(reminder.id), planned(at(dueDate.plusDays(2), 12)))
        assertTrue("after the reminder's 48 h nothing is left", planned(at(dueDate.plusDays(3), 11)).isEmpty())
    }

    // Coming up's "Overdue" line still ends within 3 days of the due date, even while a late reminder is OPEN.
    @Test fun comingUpOverdue_staysWithinThreeDays_evenWithALateReminder() {
        val due = endOf(dueDate)
        val lateReminder = bill(due, postedAt = at(dueDate.plusDays(2), 22))  // OPEN until T+4 22:00
        val t3 = ComingUp.of(listOf(lateReminder), at(dueDate.plusDays(3)), zone, days = 30)
        assertEquals("T+3: still listed as overdue", "Overdue", t3.single().whenLine)
        assertTrue(t3.single().overdue)
        val t4 = at(dueDate.plusDays(4))
        assertEquals(AttentionState.OPEN, state(lateReminder, t4))
        assertTrue("T+4: the overdue line is gone", ComingUp.of(listOf(lateReminder), t4, zone, days = 30).isEmpty())
    }

    // Unchanged (OWNER-OD1-FIX-BILLS): other dated events keep the later of posted + 48 h and their time + 1 day.
    @Test fun meetingAndTravelChanges_keepTheirExistingExpiry() {
        val meetingAt = at(dueDate, 11, 0)
        val posted = at(dueDate, 10, 0)                                          // one hour before: the case O1 would change
        for (type in listOf(EventType.MEETING_CHANGE, EventType.TRAVEL_CHANGE, EventType.APPOINTMENT)) {
            val n = note(event = event(type, dueAt = meetingAt)).copy(postedAt = posted)
            assertEquals("$type keeps posted + 48 h", posted + 48 * hour, AttentionLifecycle.expiresAt(n))
            assertEquals("$type still OPEN a day after its time", AttentionState.OPEN, state(n, meetingAt + day + hour))
        }
    }

    // Unchanged: one-time codes, pinned items, items without a deadline.
    @Test fun otpPinnedAndNoDeadline_keepTheirOwnRules() {
        val posted = at(dueDate)
        val otp = note(event = event(EventType.OTP, dueAt = endOf(dueDate))).copy(postedAt = posted)
        assertEquals(posted + AttentionLifecycle.OTP_WINDOW, AttentionLifecycle.expiresAt(otp))
        assertNull(AttentionLifecycle.expiresAt(bill(endOf(dueDate), postedAt = posted).copy(isPinned = true)))
        val plain = note().copy(postedAt = posted)
        assertEquals(posted + AttentionLifecycle.NO_DEADLINE_WINDOW, AttentionLifecycle.expiresAt(plain))
    }
}
