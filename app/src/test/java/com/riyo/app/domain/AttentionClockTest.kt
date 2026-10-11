package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.DAY
import com.riyo.app.domain.Fixtures.HOUR
import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionClock
import com.riyo.app.domain.engine.AttentionModel
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.EventFreshness
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.EventStage
import com.riyo.app.domain.engine.EventThread
import com.riyo.app.domain.engine.NeedsYou
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.Reminder
import com.riyo.app.domain.model.ReminderKind
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** When Attention changes by time alone, so the widget can refresh then (synthetic data, fixed clock). */
class AttentionClockTest {
    private fun next(vararg items: RiyoNotification, reminders: List<Reminder> = emptyList(), at: Long = now) =
        AttentionClock.nextChange(items.toList(), reminders, at, zone)

    @Test fun nothingOpenMeansNoBoundary() {
        assertNull(next())
        assertNull("handled and dismissed items never change by time",
            next(note(state = AttentionState.HANDLED), note(state = AttentionState.DISMISSED)))
    }

    @Test fun anOpenItemExpiresAfter48Hours() {
        val n = note(level = PriorityLevel.IMPORTANT, minutesAgo = 10)
        assertEquals("the instant after the last open one", n.postedAt + 48 * HOUR + 1, next(n))
    }

    @Test fun aCriticalItemLeavesNowAfterSixHours() {
        val n = note(level = PriorityLevel.CRITICAL, title = "Alert", text = "x", minutesAgo = 10)
        assertEquals(n.postedAt + 6 * HOUR + 1, next(n))
    }

    @Test fun aSecurityAlertLeavesNowAfterADay() {
        val n = note(level = PriorityLevel.IMPORTANT, minutesAgo = 10, event = Fixtures.event(EventType.SUSPICIOUS))
        assertEquals(n.postedAt + DAY + 1, next(n))
    }

    @Test fun somethingDueEntersNowSixHoursBefore() {
        val n = note(level = PriorityLevel.NORMAL, minutesAgo = 10, event = Fixtures.event(EventType.APPOINTMENT, dueAt = now + 10 * HOUR))
        assertEquals("due within six hours", now + 4 * HOUR, next(n))
    }

    @Test fun aPlanChangeLeavesNowAfter12Hours() {
        val n = note(level = PriorityLevel.NORMAL, minutesAgo = 10, event = Fixtures.event(EventType.TRAVEL_CHANGE))
        assertEquals(n.postedAt + 12 * HOUR + 1, next(n))
    }

    @Test fun anArrivingRideLeavesNowAfter30Minutes() {
        val n = note(level = PriorityLevel.NORMAL, minutesAgo = 5).copy(reasonCodes = setOf(Reason.RIDE_ARRIVING))
        assertEquals(n.postedAt + 30 * MIN + 1, next(n))
    }

    @Test fun anEventGoesQuietAfterItsStageWindow() {
        val n = note(minutesAgo = 5)
        val t = EventThread("food", EventKind.entries.first(), emptySet(), listOf(n), listOf(EventStage.FOOD_ARRIVING))
        assertEquals(n.postedAt + 45 * MIN, EventFreshness.freshUntil(t))
    }

    @Test fun aDueDateMakesMidnightABoundary_otherwiseMidnightIsNot() {
        val bill = note(level = PriorityLevel.IMPORTANT, minutesAgo = 10, event = Fixtures.event(EventType.CARD_DUE, dueAt = now + 3 * DAY))
        assertEquals("OD-1 windows follow the calendar day", AttentionClock.nextMidnight(now, zone), next(bill))
        val plain = note(level = PriorityLevel.IMPORTANT, minutesAgo = 10)
        assertTrue("no due date: no midnight", next(plain)!! > AttentionClock.nextMidnight(now, zone))
    }

    @Test fun aReminderAndASnoozeEndingAreBoundaries() {
        val n = note(level = PriorityLevel.IMPORTANT, minutesAgo = 10)
        assertEquals(now + 2 * HOUR, next(n, reminders = listOf(Reminder(1, n.id, null, now + 2 * HOUR, ReminderKind.REMIND))))
        val snooze = Reminder(2, n.id, null, now + 3 * HOUR, ReminderKind.SNOOZE)
        assertEquals("the snooze ends", now + 3 * HOUR, next(n, reminders = listOf(snooze)))
        val before = AttentionPlanner.planWithGuard(listOf(n), now + 3 * HOUR - 1, zone, reminders = mapOf(n.id to snooze))
        val after = AttentionPlanner.planWithGuard(listOf(n), now + 3 * HOUR, zone, reminders = mapOf(n.id to snooze))
        assertTrue("hidden while snoozed", before.buckets.values.flatten().none { it.id == n.id })
        assertTrue("back when the snooze ends", after.buckets.values.flatten().any { it.id == n.id })
    }

    /**
     * Fixed-clock property: between now and the boundary nothing the widget shows can change; walking from boundary to
     * boundary over four days never misses a change. What is compared is what the widget reads: NOW, everything waiting
     * (TODAY with LATER), what a mode holds back, and the "needs you" count. Each item is also walked alone, so NOW's
     * flood guard (which moves extra items to TODAY) cannot hide a missed window.
     */
    @Test fun walkingBoundaryToBoundaryNeverMissesAChange() {
        val items = listOf(
            note(level = PriorityLevel.CRITICAL, title = "Server down", text = "x", minutesAgo = 30),
            note(level = PriorityLevel.IMPORTANT, minutesAgo = 20, event = Fixtures.event(EventType.SUSPICIOUS)),
            note(level = PriorityLevel.NORMAL, minutesAgo = 15, event = Fixtures.event(EventType.UPI_REQUEST)),
            note(level = PriorityLevel.NORMAL, minutesAgo = 40, event = Fixtures.event(EventType.TRAVEL_CHANGE)),
            note(level = PriorityLevel.IMPORTANT, minutesAgo = 60, event = Fixtures.event(EventType.APPOINTMENT, dueAt = now + 9 * HOUR)),
            note(level = PriorityLevel.IMPORTANT, minutesAgo = 90, event = Fixtures.event(EventType.CARD_DUE, dueAt = now + 2 * DAY)),
            note(level = PriorityLevel.IMPORTANT, minutesAgo = 120, event = Fixtures.event(EventType.EMI_DUE, dueAt = now - 2 * HOUR)),
            note(level = PriorityLevel.IMPORTANT, minutesAgo = 5).copy(reasonCodes = setOf(Reason.RIDE_ARRIVING)),
            note(level = PriorityLevel.IMPORTANT, space = Category.SHOPPING, title = "Amazon",
                text = "Delivery attempt failed for your order #402-1112223. We could not deliver your package.", minutesAgo = 25),
            note(level = PriorityLevel.IMPORTANT, space = Category.TRAVEL_DELIVERY, title = "IndiGo",
                text = "Flight 6E 123: now boarding at gate 12. Please proceed to the gate.", minutesAgo = 10),
            note(level = PriorityLevel.IMPORTANT, title = "Swiggy",
                text = "Your food order #SW55120 is arriving. Your delivery partner is 2 mins away.", minutesAgo = 12),
            note(level = PriorityLevel.IMPORTANT, title = "Bank", text = "Your payment of Rs 500 has failed", minutesAgo = 50,
                event = Fixtures.event(EventType.PAYMENT_FAILED)),
            note(level = PriorityLevel.IMPORTANT, title = "Work", text = "Please review", minutesAgo = 600),
            note(level = PriorityLevel.IMPORTANT, title = "Pinned", text = "x", minutesAgo = 700, pinned = true),
        )
        val snoozed = items.first { it.title == "Work" }
        val snooze = Reminder(9, snoozed.id, null, now + 5 * HOUR, ReminderKind.SNOOZE)
        val cases = items.map { listOf(it) to (if (it.id == snoozed.id) listOf(snooze) else emptyList()) } + (items to listOf(snooze))
        for ((group, reminders) in cases) walk(group, reminders)
    }

    private fun walk(items: List<RiyoNotification>, reminders: List<Reminder>) {
        for (mode in listOf(AttentionMode.NORMAL, AttentionMode.WORK, AttentionMode.SLEEP)) {
            val ctx = ModeContext(mode, now - HOUR)
            fun shown(t: Long): List<Any> {
                val plan = AttentionPlanner.planWithGuard(items, t, zone, ctx, reminders.associateBy { it.notificationId })
                return listOf(plan[AttentionBucket.NOW].map { it.id }.toSet(),
                    (plan[AttentionBucket.TODAY] + plan[AttentionBucket.LATER]).map { it.id }.toSet(),
                    plan.heldBack.map { it.id }.toSet(), NeedsYou.count(plan, t, AttentionModel.EMPTY))
            }
            val horizon = now + 4 * DAY
            var cur = now
            var steps = 0
            while (cur < horizon) {
                val nxt = AttentionClock.nextChange(items, reminders, cur, zone) ?: horizon
                assertTrue("the boundary is in the future", nxt > cur)
                val expected = shown(cur)
                val last = minOf(nxt, horizon) - 1
                val samples = (0..12).map { cur + (last - cur) * it / 12 } + last
                samples.forEach { t -> assertEquals("${items.size} item(s), $mode: changed at +${t - now} ms, before the boundary +${nxt - now}", expected, shown(t)) }
                cur = nxt
                check(++steps < 500)
            }
        }
    }
}
