package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg.WHATSAPP
import com.riyo.app.domain.Msg.appRule
import com.riyo.app.domain.Msg.conversationRule
import com.riyo.app.domain.Msg.group
import com.riyo.app.domain.Msg.prioritizePerson
import com.riyo.app.domain.Msg.rule
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.Msg.whatsapp
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.ModePolicy
import com.riyo.app.domain.engine.ModeTreatment
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.BehaviorSnapshot
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Safety → your per-item decision → conversation → sender → app → learning → meaning → context → base.
 * The most specific explicit rule wins over a broader one.
 */
class PriorityPrecedenceTest {
    private val swiped = BehaviorSnapshot(posted = 40, dismissed = 30, notUseful = 5)

    @Test fun notificationDecisionBeatsEverything() {
        // Pinned ("keep in Attention") stays in Attention even when the app is ignored.
        val ignored = run(whatsapp("Priya", "fyi"), listOf(appRule(RuleAction.MUTE, WHATSAPP))).copy(isPinned = true)
        assertTrue(ignored in AttentionPlanner.planWithGuard(listOf(ignored), now, zone).all)
    }

    @Test fun conversationBeatsSenderBeatsApp() {
        val rules = listOf(
            appRule(RuleAction.MUTE, WHATSAPP),
            prioritizePerson("Ravi"),
            conversationRule("Cricket Gang", RuleAction.MUTE),
        )
        assertEquals(PriorityLevel.NOISE, run(group("Cricket Gang", "Can you call me?", from = "Ravi"), rules).level)   // conversation
        assertTrue(run(whatsapp("Ravi", "Can you call me?"), rules).needsAttention)                                   // sender
        assertEquals(PriorityLevel.NOISE, run(whatsapp("Priya", "Can you call me?"), rules).level)                     // app
    }

    @Test fun appRuleBeatsLearning() {
        val n = run(whatsapp("Priya", "Can you call me?"), listOf(appRule(RuleAction.PRIORITIZE, WHATSAPP)), sender = swiped, app = swiped)
        assertTrue(Reason.LEARNED_DOWN in n.reasonCodes)
        assertTrue(n.needsAttention)
    }

    @Test fun learningMovesRiyosOwnReading() {
        val plain = run(group("Book Club", "Next meet is at the cafe"))
        val learned = run(group("Book Club", "Next meet is at the cafe"),
            conversation = BehaviorSnapshot(posted = 20, handled = 10, useful = 5))
        assertTrue(learned.score > plain.score)
        assertTrue(Reason.LEARNED_UP in learned.reasonCodes)
    }

    @Test fun meaningBeatsTheAbsenceOfRules() {
        assertTrue(run(group("College Buddies", "Tomorrow's exam has been moved to 9 AM.")).needsAttention)
    }

    @Test fun contextComesAfterPriority() {
        val chatter = run(group("Cricket Gang", "Anyone up for a match?"))
        val important = run(group("Sales Team", "Please review the proposal."))
        val level = important.level
        // Focus reads the group by what it is: work groups follow Work, other groups follow Social.
        assertEquals(ModeTreatment.QUIET, ModePolicy.decide(chatter, ModeContext(AttentionMode.FOCUS), now).treatment)
        assertEquals(ModeTreatment.DEFER, ModePolicy.decide(important, ModeContext(AttentionMode.FOCUS), now).treatment)
        assertEquals(level, important.level)    // the mode never changes the stored level
    }

    @Test fun safetyFloorBeatsConversationAndAppRules() {
        val rules = listOf(appRule(RuleAction.MUTE, WHATSAPP), conversationRule("Family", RuleAction.MUTE))
        val alert = run(group("Family", "Security alert: new login to your account from an unknown device"), rules)
        assertTrue(alert.needsAttention)
        assertTrue(Reason.SAFETY_FLOOR in alert.reasonCodes)
        // Only muting that exact sender opts out (unchanged since 0.2).
        val sender = run(whatsapp("Scam Alerts Bot", "Security alert: new login to your account"),
            listOf(rule(RuleScope.SENDER, RuleAction.MUTE, who = "Scam Alerts Bot")))
        assertFalse(sender.needsAttention)
    }
}
