package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.Correction
import com.riyo.app.domain.engine.Explainer
import com.riyo.app.domain.engine.LearningExplainer
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.RuleBasedEventExtractor
import com.riyo.app.domain.engine.RuleBasedPriorityEngine
import com.riyo.app.domain.engine.ScoringContext
import com.riyo.app.domain.engine.SpaceLearning
import com.riyo.app.domain.model.BehaviorSnapshot
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalLearningTest {
    private val processor = NotificationProcessor(extractor = RuleBasedEventExtractor(zone))
    private val sms = "com.google.android.apps.messaging"

    private fun process(title: String, text: String, ctx: ScoringContext, pkg: String = sms, sender: String? = null) =
        processor.process(RawNotification("k$title", pkg, "Messages", title, text, sender = sender, postedAt = now), ctx)

    // ---------------------------------------------------------------- corrections → suggestion

    private fun c(to: Category, count: Int, declined: Boolean = false) = Correction("naukri", "Naukri", to, count, declined)

    @Test fun twoMovesAreNotEnoughThreeAsk() {
        assertNull(SpaceLearning.suggestion(listOf(c(Category.PERSONAL, 2)), null))
        val s = SpaceLearning.suggestion(listOf(c(Category.PERSONAL, 3)), null)!!
        assertEquals(Category.PERSONAL, s.toSpace)
        assertEquals("You've moved Naukri to Personal 3 times. Always put it there?", s.question)
    }

    @Test fun noSuggestionOnceDeclinedOrAlreadyARule() {
        assertNull(SpaceLearning.suggestion(listOf(c(Category.PERSONAL, 5, declined = true)), null))
        assertNull(SpaceLearning.suggestion(listOf(c(Category.PERSONAL, 5)), currentRuleTarget = Category.PERSONAL))
    }

    @Test fun inconsistentCorrectionsSuggestTheDominantSpaceOnly() {
        val s = SpaceLearning.suggestion(listOf(c(Category.PERSONAL, 3), c(Category.SOCIAL, 4), c(Category.NEWS, 1)), null)
        assertEquals(Category.SOCIAL, s?.toSpace)
    }

    @Test fun learnedRulesExplainThemselves() {
        assertEquals("Moved to Personal based on your previous choices.", SpaceLearning.learnedRuleExplanation(Category.PERSONAL))
    }

    // ---------------------------------------------------------------- handled as a signal

    @Test fun handlingCountsAsALightPositiveSignal() {
        assertEquals(0, RuleBasedPriorityEngine.behaviorAdjustment(BehaviorSnapshot(handled = 4)))    // below 5 signals: nothing
        assertTrue(RuleBasedPriorityEngine.behaviorAdjustment(BehaviorSnapshot(handled = 10)) > 0)
        // 👍 weighs more than ✓
        assertTrue(RuleBasedPriorityEngine.behaviorAdjustment(BehaviorSnapshot(useful = 4, dismissed = 4)) >
            RuleBasedPriorityEngine.behaviorAdjustment(BehaviorSnapshot(handled = 4, dismissed = 4)))
        assertTrue(LearningExplainer.describe(BehaviorSnapshot(handled = 10)).contains("handled 10"))
    }

    @Test fun repeatedDismissalLowersAnApp() {
        assertTrue(RuleBasedPriorityEngine.behaviorAdjustment(BehaviorSnapshot(dismissed = 12, notUseful = 3)) < 0)
    }

    // ---------------------------------------------------------------- safety floor

    private val fraudText = "Suspicious transaction of Rs 9,999 on your card XX1234. If not done by you, call the bank."
    private val failedText = "Your payment of Rs 1,200 has failed."

    @Test fun appMuteCannotBuryFraud() {
        val mute = Rule(scope = RuleScope.APP, action = RuleAction.MUTE, packageName = sms, label = "Messages")
        val r = process("AX-SBIINB", fraudText, ScoringContext(rules = listOf(mute), hourOfDay = 10))
        assertEquals(EventType.SUSPICIOUS, r.event?.type)
        assertTrue(r.priority.level.needsAttention)
        assertTrue(Reason.SAFETY_FLOOR in r.priority.codes)
    }

    @Test fun spaceMuteCannotBuryAFailedPayment() {
        val muteMoney = Rule(scope = RuleScope.CATEGORY, action = RuleAction.MUTE, category = Category.FINANCE, label = "Money")
        val r = process("AX-ICICIB", failedText, ScoringContext(rules = listOf(muteMoney), hourOfDay = 10))
        assertEquals(EventType.PAYMENT_FAILED, r.event?.type)
        assertTrue(r.priority.level.needsAttention)
    }

    @Test fun negativeLearningCannotBuryFraud() {
        val r = process("AX-SBIINB", fraudText, ScoringContext(appBehavior = BehaviorSnapshot(dismissed = 60, notUseful = 20), hourOfDay = 2))
        assertTrue(r.priority.level.needsAttention)
    }

    @Test fun onlyAnExplicitSenderMuteSilencesIt() {
        val senderMute = Rule(scope = RuleScope.SENDER, action = RuleAction.MUTE, packageName = sms, sender = "AX-SBIINB", label = "SBI")
        val r = process("AX-SBIINB", fraudText, ScoringContext(rules = listOf(senderMute), hourOfDay = 10), sender = "AX-SBIINB")
        assertEquals(PriorityLevel.NOISE, r.priority.level)
        assertFalse(Reason.SAFETY_FLOOR in r.priority.codes)
    }

    @Test fun ordinaryDebitsStayMutable() {
        val mute = Rule(scope = RuleScope.APP, action = RuleAction.MUTE, packageName = sms, label = "Messages")
        val r = process("AX-SBIINB", "Rs 250 debited from A/c XX4521 at FAKE CAFE", ScoringContext(rules = listOf(mute), hourOfDay = 10))
        assertEquals(PriorityLevel.NOISE, r.priority.level)
    }

    @Test fun safetyFloorIsExplained() {
        val mute = Rule(scope = RuleScope.APP, action = RuleAction.MUTE, packageName = sms, label = "Messages")
        val r = process("AX-SBIINB", fraudText, ScoringContext(rules = listOf(mute), hourOfDay = 10))
        val n = note(level = r.priority.level, event = r.event).copy(reasonCodes = r.priority.codes)
        val because = Explainer.explain(n, now, zone).because
        assertEquals("Possible security problem with your money", because[0])
        assertEquals("Kept visible because it may affect your money or account", because[1])
    }
}
