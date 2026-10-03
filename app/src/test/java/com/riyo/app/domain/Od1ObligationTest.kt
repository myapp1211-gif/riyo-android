package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.event
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.ComingUp
import com.riyo.app.domain.engine.Instances
import com.riyo.app.domain.engine.Obligations
import com.riyo.app.domain.engine.Obligations.Window
import com.riyo.app.domain.engine.Transition
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.Reminder
import com.riyo.app.domain.model.ReminderKind
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * OD-1, approved 2026-10-04 (Contract v4 Decision 4, rule (e)). A dated payment obligation: T-3…T-1 eligible once per
 * local calendar day, T-0 NOW until resolved, overdue by the existing lifecycle, one obligation = one object whatever its
 * amount or due date, Close ends it, Snooze is timing only. All synthetic.
 */
class Od1ObligationTest {
    private val zone: ZoneId = ZoneId.of("Asia/Kolkata")
    private val dueDate: LocalDate = LocalDate.of(2026, 10, 10)
    private fun at(day: LocalDate, h: Int = 10, m: Int = 0): Long = day.atTime(LocalTime.of(h, m)).atZone(zone).toInstant().toEpochMilli()
    /** Due dates as the parsers store them: end of the day. */
    private fun endOf(day: LocalDate): Long = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1

    private fun bill(due: LocalDate?, amount: Double? = 1200.0, postedAt: Long = at(dueDate.minusDays(12)), state: AttentionState = AttentionState.OPEN,
                     pkg: String = "com.synthetic.power", text: String = "Electricity bill"): RiyoNotification =
        note(title = "Electricity bill", text = text, pkg = pkg, app = "PowerCo", state = state,
            event = event(EventType.BILL_DUE, amount = amount, dueAt = due?.let { endOf(it) })).copy(postedAt = postedAt)

    private fun bucketOn(n: RiyoNotification, day: LocalDate) = AttentionPlanner.bucket(n, at(day), zone)
    private fun upcoming(items: List<RiyoNotification>, day: LocalDate, snoozed: Set<Long> = emptySet()) =
        ComingUp.of(items, at(day), zone, days = 30, snoozed = snoozed)
    private fun planned(items: List<RiyoNotification>, day: LocalDate, reminders: Map<Long, Reminder> = emptyMap()) =
        AttentionPlanner.planWithGuard(items, at(day), zone, reminders = reminders).buckets.values.flatten()

    // A, B, C — the final three days, each its own calendar day
    @Test fun a_b_c_finalThreeDays_eligibleOncePerCalendarDay() {
        val b = bill(dueDate)
        for (k in 3L downTo 1L) {
            val day = dueDate.minusDays(k)
            assertEquals("T-$k", Window.FINAL_DAYS, Obligations.window(b.event!!.dueAt!!, at(day), zone))
            assertEquals("T-$k is today's opportunity", day, Obligations.opportunityDay(b.event.dueAt!!, at(day), zone))
            assertEquals("T-$k", AttentionBucket.TODAY, bucketOn(b, day))
            assertEquals("T-$k: one entry", 1, upcoming(listOf(b), day).size)
            assertEquals(Window.FINAL_DAYS, upcoming(listOf(b), day).single().window)
        }
        // T-4: before the window: no deadline opportunity.
        assertEquals(Window.BEFORE, Obligations.window(b.event!!.dueAt!!, at(dueDate.minusDays(4)), zone))
        assertNull(Obligations.opportunityDay(b.event.dueAt!!, at(dueDate.minusDays(4)), zone))
        assertEquals(AttentionBucket.LATER, bucketOn(b, dueDate.minusDays(4)))
    }

    // D — the due date
    @Test fun d_dueDate_eligibleForNowUntilResolved() {
        val b = bill(dueDate)
        for (h in listOf(0, 9, 18, 23)) {
            assertEquals("T-0 at $h:00", Window.DUE_DAY, Obligations.window(b.event!!.dueAt!!, at(dueDate, h, 1), zone))
            assertEquals("T-0 at $h:00", AttentionBucket.NOW, bucketOn(b, dueDate.let { it }).let { AttentionPlanner.bucket(b, at(dueDate, h, 1), zone) })
        }
        assertTrue(planned(listOf(b), dueDate).any { it.id == b.id })
        assertTrue("resolved: gone", planned(listOf(b.copy(state = AttentionState.HANDLED)), dueDate).isEmpty())
    }

    // E, O — one opportunity per day, whatever happens
    @Test fun e_o_sameDay_recompositionRestartReconcile_neverMoreThanOne() {
        val b = bill(dueDate)
        val day = dueDate.minusDays(2)
        val plans = (1..20).map { planned(listOf(b), day).map { it.id } }
        val ups = (1..20).map { upcoming(listOf(b), day).map { it.key } }
        assertEquals("20 recompositions: the same single object", 1, plans.toSet().size); assertEquals(listOf(b.id), plans.first())
        assertEquals(1, ups.toSet().size); assertEquals(1, ups.first().size)
        // A restart later the same day (a new index, a later clock) is the same opportunity.
        assertEquals(Obligations.opportunityDay(b.event!!.dueAt!!, at(day, 8), zone), Obligations.opportunityDay(b.event.dueAt!!, at(day, 22), zone))
        assertEquals(planned(listOf(b), day).map { it.id }, AttentionPlanner.planWithGuard(listOf(b), at(day, 22), zone).buckets.values.flatten().map { it.id })
    }

    // F — Close / Complete
    @Test fun f_completed_neverResurfacesForThatDueDate() {
        val done = bill(dueDate, state = AttentionState.HANDLED)
        for (k in 3L downTo 0L) {
            assertTrue("T-$k", upcoming(listOf(done), dueDate.minusDays(k)).isEmpty())
            assertTrue("T-$k", planned(listOf(done), dueDate.minusDays(k)).isEmpty())
        }
        // The biller reminds again for the same due date after it was paid: still closed.
        val reminder = bill(dueDate, postedAt = at(dueDate.minusDays(1), 8), text = "Reminder: your bill is due")
        assertTrue(upcoming(listOf(done, reminder), dueDate.minusDays(1)).isEmpty())
        assertTrue(planned(listOf(done, reminder), dueDate.minusDays(1)).isEmpty())
        // The next cycle (a new due date) is a new occurrence.
        val next = bill(dueDate.plusMonths(1), postedAt = at(dueDate.plusDays(20)))
        assertEquals(1, upcoming(listOf(done, reminder, next), dueDate.plusMonths(1).minusDays(2)).size)
    }

    // G, H — Snooze
    @Test fun g_h_snooze_suppressesNow_staysOpen_teachesNothing_returnsWhenItEnds() {
        val b = bill(dueDate)
        val day = dueDate.minusDays(1)
        val snooze = Reminder(1, b.id, null, remindAt = at(dueDate, 9), kind = ReminderKind.SNOOZE)
        assertTrue("snoozed: out of Coming up", upcoming(listOf(b), day, snoozed = setOf(b.id)).isEmpty())
        assertTrue("snoozed: out of the plan", planned(listOf(b), day, mapOf(b.id to snooze)).isEmpty())
        // Not handled, not demoted, nothing learned: a snooze is a reminder row, never the notification's state or feedback.
        assertEquals(AttentionState.OPEN, AttentionLifecycle.effectiveState(b, at(day)))
        assertEquals(0, b.feedback)
        assertEquals(com.riyo.app.domain.model.ShadeReaction.NONE, b.reaction)
        // Importance is untouched: the snoozed bill keeps its level and is planned exactly as before once the snooze ends.
        assertEquals(planned(listOf(b), dueDate).map { it.id to it.level }, planned(listOf(b), dueDate, mapOf(b.id to snooze)).map { it.id to it.level })
        // H: the snooze ended (T-0, 09:00): eligible again, and the due date makes it NOW.
        val after = at(dueDate, 10)
        assertTrue(snooze.isDue(after))
        assertEquals(1, ComingUp.of(listOf(b), after, zone, days = 30, snoozed = emptySet()).size)
        assertTrue(AttentionPlanner.planWithGuard(listOf(b), after, zone, reminders = mapOf(b.id to snooze)).buckets[AttentionBucket.NOW].orEmpty().any { it.id == b.id })
    }

    // I — amount change
    @Test fun i_amountChange_updatesTheSameObligation_noNewInstance() {
        val first = bill(dueDate, amount = 1200.0)
        val second = bill(dueDate, amount = 1201.0, postedAt = at(dueDate.minusDays(5)))
        assertEquals(Transition.IN_PLACE, Instances.decide(first, second, at(dueDate.minusDays(5), 11)))
        val day = dueDate.minusDays(2)
        val up = upcoming(listOf(first, second), day)
        assertEquals("one entry, the newer amount", listOf(second.id), up.map { it.leadId })
        assertEquals(listOf(second.id), planned(listOf(first, second), day).map { it.id })
    }

    // J — deadline change
    @Test fun j_deadlineChange_updatesTheObligation_andRecalculatesItsWindow() {
        val oct10 = bill(dueDate, amount = 1200.0)
        val oct8 = bill(dueDate.minusDays(2), amount = 1450.0, postedAt = at(LocalDate.of(2026, 10, 5)))
        assertEquals(Transition.IN_PLACE, Instances.decide(oct10, oct8, at(LocalDate.of(2026, 10, 5), 11)))
        val today = LocalDate.of(2026, 10, 6)                    // Oct 10 would be T-4 (before); Oct 8 is T-2
        val up = upcoming(listOf(oct10, oct8), today)
        assertEquals("one entry, not two", listOf(oct8.id), up.map { it.leadId })
        assertEquals(Window.FINAL_DAYS, up.single().window)
        assertEquals(AttentionBucket.TODAY, bucketOn(oct8, today))
        assertEquals(listOf(oct8.id), planned(listOf(oct10, oct8), today).map { it.id })
        // On Oct 8 it is due: NOW. The old date never comes back.
        assertEquals(AttentionBucket.NOW, bucketOn(oct8, LocalDate.of(2026, 10, 8)))
        // Oct 9: the new date is overdue (still OPEN by the lifecycle); the old Oct 10 row never speaks for it.
        assertEquals(listOf(oct8.id), planned(listOf(oct10, oct8), LocalDate.of(2026, 10, 9)).map { it.id })
    }

    // K, L — a deadline or an amount appearing for the first time
    @Test fun k_l_firstDeadlineOrAmount_updatesInPlace_noDuplicate() {
        // Still open (a bill without a date stops asking after 48 h; an update after that is a new instance by Rule 1).
        val noDate = bill(null, postedAt = at(dueDate.minusDays(7)))
        val withDate = bill(dueDate, postedAt = at(dueDate.minusDays(6)))
        assertEquals(Transition.IN_PLACE, Instances.decide(noDate, withDate, at(dueDate.minusDays(6), 11)))
        assertEquals(1, upcoming(listOf(noDate, withDate), dueDate.minusDays(2)).size)
        assertEquals(listOf(withDate.id), planned(listOf(noDate, withDate), dueDate.minusDays(2)).map { it.id })

        val noAmount = bill(dueDate, amount = null)
        val withAmount = bill(dueDate, amount = 1200.0, postedAt = at(dueDate.minusDays(6)))
        assertEquals(Transition.IN_PLACE, Instances.decide(noAmount, withAmount, at(dueDate.minusDays(6), 11)))
        assertEquals(listOf(withAmount.id), upcoming(listOf(noAmount, withAmount), dueDate.minusDays(2)).map { it.leadId })
    }

    // M — overdue
    @Test fun m_overdue_existingLifecycle_noEndlessDailyLoop() {
        val b = bill(dueDate)
        val dayAfter = dueDate.plusDays(1)
        assertEquals(Window.OVERDUE, Obligations.window(b.event!!.dueAt!!, at(dayAfter), zone))
        assertNull("overdue is not a final-days opportunity", Obligations.opportunityDay(b.event.dueAt!!, at(dayAfter), zone))
        // The existing lifecycle: still OPEN until due + 1 day, then EXPIRED; nothing resurfaces after that, ever.
        for (k in 2L..30L) {
            val day = dueDate.plusDays(k)
            assertEquals("T+$k", AttentionState.EXPIRED, AttentionLifecycle.effectiveState(b, at(day)))
            assertTrue("T+$k", planned(listOf(b), day).isEmpty())
            assertNull("T+$k", Obligations.opportunityDay(b.event.dueAt!!, at(day), zone))
        }
        assertTrue("Coming up keeps its 3-day overdue line, then drops it", upcoming(listOf(b), dueDate.plusDays(4)).isEmpty())
    }

    // N — duplicate source updates
    @Test fun n_repeatedIdenticalUpdates_oneDailyObject() {
        val day = dueDate.minusDays(1)
        val updates = (0 until 6).map { i -> bill(dueDate, postedAt = at(day, 8 + i)) }
        assertEquals(1, upcoming(updates, day).size)
        assertEquals(listOf(updates.last().id), planned(updates, day).map { it.id })
    }

    // P — the user's local calendar day, not 24-hour steps
    @Test fun p_eligibilityFollowsTheLocalCalendarDay() {
        val due = endOf(dueDate)
        // 23:59 the evening before vs 00:01 on the due date: two minutes apart, different days.
        assertEquals(Window.FINAL_DAYS, Obligations.window(due, at(dueDate.minusDays(1), 23, 59), zone))
        assertEquals(Window.DUE_DAY, Obligations.window(due, at(dueDate, 0, 1), zone))
        // 00:01 on T-1 is almost 48 h before the end of the due date, yet it is T-1, not T-2.
        assertEquals(1L, Obligations.daysLeft(due, at(dueDate.minusDays(1), 0, 1), zone))
        // The same instant is a different local day elsewhere: New York is still on the previous date.
        val instant = at(dueDate, 6)                                 // 06:00 in India = 20:30 the day before in New York
        assertEquals(Window.DUE_DAY, Obligations.window(due, instant, zone))
        assertEquals(Window.FINAL_DAYS, Obligations.window(due, instant, ZoneId.of("America/New_York")))
    }

    // Home: T-0 is NOW and needs you; T-3…T-1 is "Coming up"; earlier is further ahead
    @Test fun home_placesTheObligationByItsWindow() {
        fun zoneOn(day: LocalDate): Pair<com.riyo.app.ui.FlowZone, Boolean>? {
            val up = upcoming(listOf(bill(dueDate)), day)
            val bands = com.riyo.app.ui.HomeFlow.of(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), up, emptyList(), now = at(day), zone = zone)
            return bands.flatMap { b -> b.objects.filter { it.kind == com.riyo.app.ui.FlowKind.DUE } }.singleOrNull()?.let { it.zone to it.needsYou }
        }
        assertEquals(com.riyo.app.ui.FlowZone.NOW to true, zoneOn(dueDate))
        for (k in 1L..3L) assertEquals("T-$k", com.riyo.app.ui.FlowZone.NEXT to false, zoneOn(dueDate.minusDays(k)))
        assertEquals(com.riyo.app.ui.FlowZone.LATER to false, zoneOn(dueDate.minusDays(5)))
        assertEquals("overdue: NOW, needs you", com.riyo.app.ui.FlowZone.NOW to true, zoneOn(dueDate.plusDays(1)))
    }

    // Separation: deadline planning never creates or changes events or rows
    @Test fun attentionPlanning_neverChangesTheUnderlyingRows() {
        val items = listOf(bill(dueDate), bill(dueDate, amount = 1300.0, postedAt = at(dueDate.minusDays(3))))
        val before = items.toList()
        repeat(5) { k -> planned(items, dueDate.minusDays(k.toLong())); upcoming(items, dueDate.minusDays(k.toLong())) }
        assertEquals(before, items)
        assertFalse(items.any { it.state != AttentionState.OPEN || it.feedback != 0 })
    }
}
