package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.HOUR
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionInputs
import com.riyo.app.domain.engine.Dashboard
import com.riyo.app.domain.engine.DecisionTracer
import com.riyo.app.domain.engine.ValidationMetrics
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.Reminder
import com.riyo.app.domain.model.ReminderKind
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "Why was / wasn't this shown?" and the validation / pilot-report counts plan with Home's inputs (reminders and snoozes,
 * "Same bill?" answers, KNOWN), so they explain and count what Home shows (synthetic data, fixed clock).
 */
class TraceMetricsParityTest {
    /** Home's plan, built exactly as Home's view model builds it. */
    private fun home(items: List<RiyoNotification>, inputs: AttentionInputs) =
        Dashboard.build(items, now, zone, mode = ModeContext.NORMAL, reminders = inputs.reminders, billLinks = inputs.billLinks, known = inputs.known).plan

    private fun bucketOf(n: RiyoNotification, items: List<RiyoNotification>, inputs: AttentionInputs) =
        home(items, inputs).buckets.entries.firstOrNull { e -> e.value.any { it.id == n.id } }?.key

    /** The trace's result line names Home's bucket (or says it is not in Attention when Home has it nowhere). */
    private fun assertTraceAgrees(n: RiyoNotification, items: List<RiyoNotification>, inputs: AttentionInputs) {
        val result = DecisionTracer.trace(n, items, emptyList(), now, zone, inputs = inputs).result
        val bucket = bucketOf(n, items, inputs)
        if (bucket == null) assertTrue("not on Home, so the trace must not name a bucket: $result",
            AttentionBucket.entries.none { result.startsWith(it.label.uppercase()) })
        else assertTrue("Home has it in $bucket: $result", result.startsWith(bucket.label.uppercase()))
    }

    /** NOW / TODAY / LATER in the validation report are Home's plan sizes. */
    private fun assertMetricsAgree(items: List<RiyoNotification>, inputs: AttentionInputs) {
        val plan = home(items, inputs)
        val r = ValidationMetrics.compute(items, emptyList(), now, zone, inputs = inputs)
        assertEquals("NOW", plan[AttentionBucket.NOW].size, r.now)
        assertEquals("TODAY", plan[AttentionBucket.TODAY].size, r.today)
        assertEquals("LATER", plan[AttentionBucket.LATER].size, r.later)
        assertEquals("moved to keep NOW short", plan.movedToToday, r.movedToToday)
    }

    private fun alert() = note(level = PriorityLevel.IMPORTANT, minutesAgo = 10, event = Fixtures.event(EventType.SUSPICIOUS))

    @Test fun aSnoozedItemIsNotInNowAnywhere_untilItsTime() {
        val n = alert()
        val items = listOf(n, note(level = PriorityLevel.IMPORTANT, title = "Other", text = "x", minutesAgo = 20))
        val snooze = AttentionInputs(reminders = mapOf(n.id to Reminder(1, n.id, null, now + HOUR, ReminderKind.SNOOZE)))
        assertEquals("Home hides it while snoozed", null, bucketOf(n, items, snooze))
        assertTraceAgrees(n, items, snooze)
        assertMetricsAgree(items, snooze)
        assertNotEquals("knowing nothing, it would be in NOW: the old mismatch", null, bucketOf(n, items, AttentionInputs.NONE))
    }

    @Test fun aDueReminderPutsTheItemInNowEverywhere() {
        val n = note(level = PriorityLevel.NORMAL, title = "Call back", text = "x", minutesAgo = 300)
        val items = listOf(n)
        val remind = AttentionInputs(reminders = mapOf(n.id to Reminder(2, n.id, null, now - 1, ReminderKind.REMIND)))
        assertEquals(AttentionBucket.NOW, bucketOf(n, items, remind))
        assertTraceAgrees(n, items, remind)
        assertMetricsAgree(items, remind)
    }

    @Test fun aKnownPersonReachingOutIsInNowEverywhere() {
        val dm = note(level = PriorityLevel.NORMAL, space = Category.PERSONAL, title = "Asha", text = "can you call me", pkg = Msg.WHATSAPP,
            sender = "Asha", minutesAgo = 5).copy(reasonCodes = setOf(Reason.REACH_OUT_ASK))
        val items = listOf(dm)
        val known = AttentionInputs(known = { true })
        assertEquals("KNOWN (DIO V1 DD-2): Home has it in NOW", AttentionBucket.NOW, bucketOf(dm, items, known))
        assertTraceAgrees(dm, items, known)
        assertMetricsAgree(items, known)
        assertEquals("nobody known: not in Attention", null, bucketOf(dm, items, AttentionInputs.NONE))
        assertTraceAgrees(dm, items, AttentionInputs.NONE)
    }

    @Test fun manyItemsAndNowsFloodGuard_countsStillMatchHome() {
        val items = (1..9).map { note(level = PriorityLevel.CRITICAL, title = "Alert $it", text = "x", sender = "S$it", minutesAgo = it * 3L) } +
            listOf(note(level = PriorityLevel.IMPORTANT, minutesAgo = 30, event = Fixtures.event(EventType.CARD_DUE, dueAt = now + 2 * 86_400_000L)))
        val snooze = AttentionInputs(reminders = mapOf(items[0].id to Reminder(3, items[0].id, null, now + HOUR, ReminderKind.SNOOZE)))
        assertMetricsAgree(items, snooze)
        items.forEach { assertTraceAgrees(it, items, snooze) }
    }
}
