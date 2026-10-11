package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.DAY
import com.riyo.app.domain.Fixtures.HOUR
import com.riyo.app.domain.Fixtures.event
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.AttentionAccuracy
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionInputs
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.Dashboard
import com.riyo.app.domain.engine.ValidationMetrics
import com.riyo.app.domain.engine.ValidationReport
import com.riyo.app.domain.model.AttentionLabel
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The accuracy check scores your label against where Home's plan put the item at report time (the same plan as the
 * report's NOW / TODAY / LATER counts), not a single-item rule. Synthetic data, fixed clock.
 */
class AttentionAccuracyTest {
    private fun report(items: List<RiyoNotification>, inputs: AttentionInputs = AttentionInputs.NONE, mode: ModeContext = ModeContext.NORMAL): ValidationReport =
        ValidationMetrics.compute(items, emptyList(), now, zone, mode = mode, inputs = inputs)

    /** Independently: where Home (Dashboard, as its view model builds it) shows [n]: as a lead, or inside a lead's thread card. */
    private fun homeLabel(n: RiyoNotification, items: List<RiyoNotification>, inputs: AttentionInputs, mode: ModeContext = ModeContext.NORMAL): AttentionLabel {
        val plan = Dashboard.build(items, now, zone, mode = mode, reminders = inputs.reminders, billLinks = inputs.billLinks, known = inputs.known).plan
        val bucket = AttentionBucket.entries.firstOrNull { b -> plan[b].any { it.id == n.id } }
            ?: AttentionBucket.entries.firstOrNull { b -> plan[b].any { lead -> plan.attentionThread(lead).members.any { it.id == n.id } } }
        return when (bucket) {
            AttentionBucket.NOW -> AttentionLabel.NOW
            AttentionBucket.TODAY -> AttentionLabel.TODAY
            AttentionBucket.LATER -> AttentionLabel.LATER
            null -> AttentionLabel.QUIET
        }
    }

    /** Every labelled item is scored against Home's placement, and the report's agreement counts follow from that. */
    private fun assertParity(items: List<RiyoNotification>, inputs: AttentionInputs = AttentionInputs.NONE, mode: ModeContext = ModeContext.NORMAL) {
        val plan = inputs.plan(items, now, zone, mode)
        val labelled = items.filter { it.expectedLabel != null }
        labelled.forEach { n ->
            assertEquals("item ${n.id} (${n.title})", homeLabel(n, items, inputs, mode), AttentionAccuracy.actualIn(plan, n))
        }
        val r = report(items, inputs, mode)
        val expected = labelled.map { it.expectedLabel!! to homeLabel(it, items, inputs, mode) }
        assertEquals(labelled.size, r.labelled)
        assertEquals(expected.count { (e, a) -> e == a }, r.labelAgreed)
        assertEquals(expected.filter { (e, a) -> e != a }.groupingBy { (e, a) -> "${e.label} → ${a.label}" }.eachCount(), r.labelMisses)
    }

    private fun alert(minutesAgo: Long = 10) = note(level = PriorityLevel.IMPORTANT, minutesAgo = minutesAgo, event = event(EventType.SUSPICIOUS))

    @Test fun agreement_aCriticalItemHomeShowsInNow() {
        val n = note(level = PriorityLevel.CRITICAL, minutesAgo = 5).copy(expectedLabel = AttentionLabel.NOW)
        val r = report(listOf(n))
        assertEquals(1, r.labelled)
        assertEquals(1, r.labelAgreed)
        assertEquals(emptyMap<String, Int>(), r.labelMisses)
        assertParity(listOf(n))
    }

    @Test fun anExpiredItemLabelledNowIsAMiss_homeDoesNotShowIt() {
        // With no deadline an item is current for 2 days; this one is 3 days old, so its attention instance has expired.
        val n = note(level = PriorityLevel.CRITICAL, minutesAgo = 3 * DAY / Fixtures.MIN).copy(expectedLabel = AttentionLabel.NOW)
        val r = report(listOf(n))
        assertEquals(AttentionLabel.QUIET, AttentionAccuracy.actualIn(AttentionInputs.NONE.plan(listOf(n), now, zone), n))
        assertEquals(0, r.labelAgreed)
        assertEquals(mapOf("Now → Quiet" to 1), r.labelMisses)
        assertParity(listOf(n))
    }

    @Test fun aHandledItemIsQuiet() {
        val n = note(level = PriorityLevel.CRITICAL, minutesAgo = 5, state = AttentionState.HANDLED).copy(expectedLabel = AttentionLabel.NOW)
        assertEquals(mapOf("Now → Quiet" to 1), report(listOf(n)).labelMisses)
        assertParity(listOf(n))
    }

    @Test fun anItemTheNowFloodGuardMovedIsScoredAsToday() {
        val changes = (1..5).map { note(event = event(EventType.MEETING_CHANGE), minutesAgo = it * 10L, space = Category.WORK) }
        val plan = AttentionPlanner.planWithGuard(changes, now, zone)
        assertEquals(2, plan.movedToToday)
        val moved = plan[AttentionBucket.TODAY].first()
        val kept = plan[AttentionBucket.NOW].first()
        val items = changes.map { n ->
            when (n.id) { moved.id, kept.id -> n.copy(expectedLabel = AttentionLabel.NOW); else -> n }
        }
        val r = report(items)
        assertEquals(2, r.labelled)
        assertEquals("the one kept in NOW agrees", 1, r.labelAgreed)
        assertEquals("the moved one is in TODAY on Home", mapOf("Now → Today" to 1), r.labelMisses)
        assertParity(items)
    }

    @Test fun anItemTheModeHoldsBackIsQuiet() {
        val social = note(space = Category.SOCIAL, level = PriorityLevel.IMPORTANT, minutesAgo = 30).copy(expectedLabel = AttentionLabel.QUIET)
        val work = ModeContext(AttentionMode.WORK)
        assertTrue("work mode holds it back", AttentionInputs.NONE.plan(listOf(social), now, zone, work).heldBack.any { it.id == social.id })
        val r = report(listOf(social), mode = work)
        assertEquals("you said Quiet; Home kept it quiet", 1, r.labelAgreed)
        assertParity(listOf(social), mode = work)
        // In normal mode the same item is in Attention, so the same label is a miss.
        assertNotEquals(AttentionLabel.QUIET, homeLabel(social, listOf(social), AttentionInputs.NONE))
        assertEquals(0, report(listOf(social)).labelAgreed)
    }

    @Test fun aKnownPersonReachingOutIsNow() {
        val dm = note(level = PriorityLevel.NORMAL, space = Category.PERSONAL, title = "Asha", text = "can you call me", pkg = Msg.WHATSAPP,
            sender = "Asha", minutesAgo = 5).copy(reasonCodes = setOf(Reason.REACH_OUT_ASK), expectedLabel = AttentionLabel.NOW)
        val known = AttentionInputs(known = { true })
        val r = report(listOf(dm), known)
        assertEquals(1, r.labelAgreed)
        assertEquals(emptyMap<String, Int>(), r.labelMisses)
        assertParity(listOf(dm), known)
        assertEquals("nobody known: Home does not show it", mapOf("Now → Quiet" to 1), report(listOf(dm)).labelMisses)
    }

    @Test fun aSnoozedItemIsQuietUntilItsTime() {
        val n = alert().copy(expectedLabel = AttentionLabel.NOW)
        val snooze = AttentionInputs(reminders = mapOf(n.id to Reminder(1, n.id, null, now + HOUR, ReminderKind.SNOOZE)))
        assertEquals(mapOf("Now → Quiet" to 1), report(listOf(n), snooze).labelMisses)
        assertParity(listOf(n), snooze)
        assertEquals("not snoozed: NOW", 1, report(listOf(n)).labelAgreed)
    }

    @Test fun aSupersededObligationIsQuiet_itsLatestUpdateCarriesIt() {
        val dueToday = now + 2 * HOUR
        fun bill(minutesAgo: Long) = note(title = "Electricity bill", text = "Electricity bill", pkg = "com.synthetic.power", app = "PowerCo",
            minutesAgo = minutesAgo, event = event(EventType.BILL_DUE, amount = 1200.0, dueAt = dueToday))
        val older = bill(minutesAgo = 2 * DAY / Fixtures.MIN).copy(expectedLabel = AttentionLabel.NOW)
        val newer = bill(minutesAgo = 30).copy(expectedLabel = AttentionLabel.NOW)
        val items = listOf(older, newer)
        val plan = AttentionInputs.NONE.plan(items, now, zone)
        assertEquals("the latest update is in NOW", AttentionLabel.NOW, AttentionAccuracy.actualIn(plan, newer))
        assertEquals("the older update is hidden", AttentionLabel.QUIET, AttentionAccuracy.actualIn(plan, older))
        assertEquals(mapOf("Now → Quiet" to 1), report(items).labelMisses)
        assertParity(items)
    }

    @Test fun aThreadMemberThatIsNotTheLeadIsScoredAsItsThreadsBucket() {
        val wab = "com.whatsapp.w4b"
        val person = "+91 90000 00001"
        fun dm(text: String, level: PriorityLevel, minutesAgo: Long) = note(level = level, space = Category.PERSONAL, minutesAgo = minutesAgo,
            title = person, text = text, app = "WhatsApp Business", pkg = wab, sender = person)
        val lead = dm("Synthetic important", PriorityLevel.CRITICAL, 5)
        val member = dm("Synthetic follow-up", PriorityLevel.LOW, 3)
        val items = listOf(lead, member.copy(expectedLabel = AttentionLabel.NOW))
        val plan = AttentionInputs.NONE.plan(items, now, zone)
        val leadBucket = AttentionBucket.entries.first { b -> plan[b].any { it.id == lead.id } }
        assertTrue("the LOW message is not a lead", plan.all.none { it.id == member.id })
        assertTrue("but it is in the lead's thread card", plan.attentionThread(plan.all.first { it.id == lead.id }).members.any { it.id == member.id })
        assertEquals(AttentionBucket.NOW, leadBucket)
        assertEquals(AttentionLabel.NOW, AttentionAccuracy.actualIn(plan, items[1]))
        assertEquals(1, report(items).labelAgreed)
        assertParity(items)
    }

    @Test fun parity_aMixedDayEveryLabelIsScoredWhereHomePutIt() {
        val changes = (1..5).map { note(event = event(EventType.MEETING_CHANGE), minutesAgo = it * 10L, space = Category.WORK) }
        val snoozed = alert(minutesAgo = 15)
        val expired = note(level = PriorityLevel.CRITICAL, minutesAgo = 3 * DAY / Fixtures.MIN)
        val handled = note(level = PriorityLevel.IMPORTANT, state = AttentionState.HANDLED)
        val dm = note(level = PriorityLevel.NORMAL, space = Category.PERSONAL, title = "Asha", text = "can you call me", pkg = Msg.WHATSAPP,
            sender = "Asha", minutesAgo = 5).copy(reasonCodes = setOf(Reason.REACH_OUT_ASK))
        val later = note(level = PriorityLevel.IMPORTANT, minutesAgo = 60, event = event(EventType.CARD_DUE, dueAt = now + 6 * DAY))
        val noise = note(level = PriorityLevel.NOISE)
        val all = changes + listOf(snoozed, expired, handled, dm, later, noise)
        val labels = AttentionLabel.entries
        val items = all.mapIndexed { i, n -> n.copy(expectedLabel = labels[i % labels.size]) }
        val inputs = AttentionInputs(reminders = mapOf(snoozed.id to Reminder(9, snoozed.id, null, now + HOUR, ReminderKind.SNOOZE)), known = { true })
        assertParity(items, inputs)
        assertParity(items, inputs, ModeContext(AttentionMode.FOCUS))
        assertParity(items, AttentionInputs.NONE)
    }
}
