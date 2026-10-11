package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.HOUR
import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg.UBER
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionFilter
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.AttentionProfile
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.engine.NoiseKind
import com.riyo.app.domain.engine.ValidationMetrics
import com.riyo.app.domain.model.AttentionLabel
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reminder
import com.riyo.app.domain.model.ReminderKind
import com.riyo.app.domain.model.RuleAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reminders and snooze as attention treatments; profile, health and the accuracy check. */
class ReminderPlanTest {
    private fun reminder(n: com.riyo.app.domain.model.RiyoNotification, at: Long, kind: ReminderKind = ReminderKind.REMIND, thread: String? = null) =
        n.id to Reminder(1, n.id, thread, at, kind)

    private fun plan(items: List<com.riyo.app.domain.model.RiyoNotification>, reminders: Map<Long, Reminder>) =
        AttentionPlanner.planWithGuard(items, now, zone, reminders = reminders)

    @Test fun dueReminderBringsEvenAUsefulItemToNow() {
        val useful = note(level = PriorityLevel.NORMAL)
        assertTrue(plan(listOf(useful), emptyMap()).all.isEmpty())
        val p = plan(listOf(useful), mapOf(reminder(useful, now - MIN)))
        assertEquals(listOf(useful), p[AttentionBucket.NOW])
        assertEquals(setOf(useful.id), p.reminded)
    }

    @Test fun reminderNotYetDueChangesNothing() {
        val item = note(level = PriorityLevel.IMPORTANT, minutesAgo = 60 * 30)
        assertEquals(plan(listOf(item), emptyMap()).buckets, plan(listOf(item), mapOf(reminder(item, now + HOUR))).buckets)
    }

    @Test fun snoozeHidesUntilItsTimeThenReturnsToNow() {
        val item = note(level = PriorityLevel.IMPORTANT)
        val later = plan(listOf(item), mapOf(reminder(item, now + HOUR, ReminderKind.SNOOZE)))
        assertTrue(later.all.isEmpty())
        assertEquals(1, later.snoozed)
        assertEquals(listOf(item), plan(listOf(item), mapOf(reminder(item, now - MIN, ReminderKind.SNOOZE)))[AttentionBucket.NOW])
    }

    @Test fun resolvedItemsIgnoreTheirReminders() {
        val handled = note(state = AttentionState.HANDLED)
        assertTrue(plan(listOf(handled), mapOf(reminder(handled, now - MIN))).all.isEmpty())
    }

    @Test fun reminderFollowsItsEventToTheNewestUpdate() {
        val assigned = run(Msg.app(UBER, "Uber", "Your driver has been assigned", "", 20))
        val arriving = run(Msg.app(UBER, "Uber", "Your driver is 2 minutes away", "", 2))
        val key = EventThreads.link(listOf(assigned, arriving)).getValue(assigned.id).key
        val p = plan(listOf(assigned, arriving), mapOf(reminder(assigned, now - MIN, thread = key)))
        assertEquals(setOf(arriving.id), p.reminded)
        assertFalse(assigned in p.all)
    }

    @Test fun floodGuardNeverPushesOutYourReminder() {
        val urgent = (1..4).map { note(level = PriorityLevel.CRITICAL, minutesAgo = it.toLong()) }
        val asked = note(level = PriorityLevel.NORMAL, minutesAgo = 300)
        val p = plan(urgent + asked, mapOf(reminder(asked, now - MIN)))
        assertTrue(asked in p[AttentionBucket.NOW])
    }

    @Test fun reminderIsNotALifecycleState() {
        assertEquals(listOf("OPEN", "HANDLED", "DISMISSED", "EXPIRED"), AttentionState.entries.map { it.name })
    }

    // ---------------------------------------------------------------- Profile & health

    @Test fun profileCountsWhatYouSet() {
        val rules = listOf(
            Msg.prioritizePerson("Mom"), Msg.prioritizePerson("Boss"), Msg.conversationRule("Client", RuleAction.PRIORITIZE),
            Msg.appRule(RuleAction.PRIORITIZE, "com.snapwork.hdfc"), Msg.appRule(RuleAction.QUIET, "com.instagram.android"),
            Msg.appRule(RuleAction.MUTE, "com.game"),
        )
        val p = AttentionProfile.of(rules, pendingSuggestions = 2)
        assertEquals(AttentionProfile(2, 1, 1, 1, 1, 6, 2), p)
        assertFalse(p.isEmpty)
        assertTrue(AttentionProfile.of(emptyList(), 0).isEmpty)
    }

    /** Superseded by Contract v4 Visibility (see VisibilityTest): silence never decides health any more. */
    @Test fun silenceIsNotAHealthSignal() {
        val v = com.riyo.app.domain.engine.Visibility
        assertEquals(com.riyo.app.domain.engine.VisibilityState.OBSERVING, v.state(false, true, true, now - HOUR / 60, now))
        assertTrue("12 h of silence is only low activity, internally", v.lowActivity(now - 13 * HOUR, now))
    }

    // ---------------------------------------------------------------- Accuracy check & noise kinds

    @Test fun labelsMeasureRiyoAgainstYou() {
        val agreed = note(level = PriorityLevel.CRITICAL, minutesAgo = 5).copy(expectedLabel = AttentionLabel.NOW)
        val missed = note(level = PriorityLevel.LOW).copy(expectedLabel = AttentionLabel.TODAY)
        val quietOk = note(level = PriorityLevel.NOISE).copy(expectedLabel = AttentionLabel.QUIET)
        val r = ValidationMetrics.compute(listOf(agreed, missed, quietOk, note()), emptyList(), now, zone, inputs = com.riyo.app.domain.engine.AttentionInputs.NONE)
        assertEquals(3, r.labelled)
        assertEquals(2, r.labelAgreed)
        assertEquals(mapOf("Today → Quiet" to 1), r.labelMisses)
    }

    @Test fun noiseIsCountedByKind() {
        val promo = run(Msg.app("com.myntra.android", "Myntra", "Sale", "Flat 50% off today. Shop now!"))
        val social = run(Msg.app("com.instagram.android", "Instagram", "Instagram", "priya and 12 others liked your photo"))
        val r = ValidationMetrics.compute(listOf(promo, social), emptyList(), now, zone, inputs = com.riyo.app.domain.engine.AttentionInputs.NONE)
        assertEquals(1, r.noiseByKind[NoiseKind.MARKETING])
        assertEquals(1, r.noiseByKind[NoiseKind.SOCIAL])
        assertTrue(AttentionFilter.ALL.matches(promo))
        assertEquals(Category.SHOPPING, promo.category)
    }
}
