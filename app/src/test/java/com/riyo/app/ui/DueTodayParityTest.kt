package com.riyo.app.ui

import com.riyo.app.domain.Fixtures
import com.riyo.app.domain.Fixtures.HOUR
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.AttentionInputs
import com.riyo.app.domain.engine.Dashboard
import com.riyo.app.domain.engine.GlanceSummary
import com.riyo.app.domain.engine.SpaceLenses
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reminder
import com.riyo.app.domain.model.ReminderKind
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Owner decision OWNER-DUETODAY-PARITY (2026-10-11): the widget's "due today" and Spaces' coming-up items say what Home's
 * Coming up says, snoozes and "Same bill?" answers included (synthetic data, fixed clock).
 */
class DueTodayParityTest {
    /** Home's Coming up, built as Home builds it (snoozes and "Same bill?" answers from the same inputs). */
    private fun home(items: List<RiyoNotification>, inputs: AttentionInputs): HomeUiState {
        val snap = Dashboard.build(items, now, zone, mode = ModeContext.NORMAL, reminders = inputs.reminders, billLinks = inputs.billLinks, known = inputs.known)
        return HomeUiModel.build(snap, items, now, { "t" }, "Good morning", "Riyaz", AttentionMode.NORMAL, Protection.ON, null,
            snoozed = AttentionInputs.activeSnoozes(inputs.reminders, now), billLinks = inputs.billLinks)
    }
    private fun homeDueToday(items: List<RiyoNotification>, inputs: AttentionInputs) =
        home(items, inputs).upcoming.count { it.whenLine == "Today" || it.overdue }
    private fun widgetDueToday(items: List<RiyoNotification>, inputs: AttentionInputs) =
        GlanceSummary.of(items, now, zone = zone, inputs = inputs).dueToday
    private fun financeLens(items: List<RiyoNotification>, inputs: AttentionInputs) =
        SpaceLenses.build(Dashboard.summarizeSpaces(items, now, zone), items, emptyList(), now, zone, inputs = inputs)
            .firstOrNull { it.summary.space == Category.FINANCE }?.lens

    private fun bill(dueInHours: Long, minutesAgo: Long = 30, counterparty: String = "Card") = note(level = PriorityLevel.IMPORTANT,
        title = "Card payment", text = "Payment due", minutesAgo = minutesAgo,
        event = Fixtures.event(EventType.CARD_DUE, dueAt = now + dueInHours * HOUR, counterparty = counterparty))

    @Test fun ordinaryDueTodayIsTheSameEverywhere() {
        val items = listOf(bill(dueInHours = 5), bill(dueInHours = 4 * 24, counterparty = "Loan"))
        val none = AttentionInputs.NONE
        assertEquals("one bill due today on Home", 1, homeDueToday(items, none))
        assertEquals("and in the widget", homeDueToday(items, none), widgetDueToday(items, none))
    }

    @Test fun aSnoozedBillIsNotDueTodayAnywhere_untilItsSnoozeEnds() {
        val due = bill(dueInHours = 5)
        val items = listOf(due)
        val snooze = AttentionInputs(reminders = mapOf(due.id to Reminder(1, due.id, null, now + 2 * HOUR, ReminderKind.SNOOZE)))
        assertEquals("Home hides the snoozed bill from Coming up", 0, homeDueToday(items, snooze))
        assertEquals("the widget agrees", 0, widgetDueToday(items, snooze))
        assertNull("Spaces (Finance) does not headline it either", financeLens(items, snooze))
        assertEquals("knowing nothing, the widget would still count it: the old mismatch", 1, widgetDueToday(items, AttentionInputs.NONE))
        assertEquals("Finance would headline it without the snooze", "Card payment · Today", financeLens(items, AttentionInputs.NONE))
    }

    @Test fun anEndedSnoozeCountsAgainEverywhere() {
        val due = bill(dueInHours = 5)
        val items = listOf(due)
        val ended = AttentionInputs(reminders = mapOf(due.id to Reminder(2, due.id, null, now - 1, ReminderKind.SNOOZE)))
        assertEquals(1, homeDueToday(items, ended))
        assertEquals(homeDueToday(items, ended), widgetDueToday(items, ended))
        assertEquals("Card payment · Today", financeLens(items, ended))
    }

    @Test fun aRemindNeverHidesABill() {
        val due = bill(dueInHours = 5)
        val items = listOf(due)
        val remind = AttentionInputs(reminders = mapOf(due.id to Reminder(3, due.id, null, now + HOUR, ReminderKind.REMIND)))
        assertEquals("a REMIND is not a snooze", 1, widgetDueToday(items, remind))
        assertEquals(homeDueToday(items, remind), widgetDueToday(items, remind))
    }
}
