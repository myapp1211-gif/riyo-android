package com.riyo.app.domain

import com.riyo.app.domain.engine.DemoData
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.RuleBasedPriorityEngine
import com.riyo.app.domain.engine.ScoringContext
import com.riyo.app.domain.model.BehaviorSnapshot
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PriorityEngineTest {
    private val processor = NotificationProcessor()
    private val ctx = ScoringContext()

    private fun raw(pkg: String, app: String, title: String, text: String, sender: String? = null, group: Boolean = false) =
        RawNotification(key = "k", packageName = pkg, appName = app, title = title, text = text,
            sender = sender, isGroupConversation = group, postedAt = 0L)

    @Test fun bankDebitViaSmsIsCriticalFinance() {
        val r = processor.process(raw("com.google.android.apps.messaging", "Messages", "SBI",
            "Your A/c XX4521 is debited by Rs.45,000.00"), ctx)
        assertEquals(Category.FINANCE, r.classification.category)
        assertEquals(PriorityLevel.CRITICAL, r.priority.level)
    }

    @Test fun cardDueTomorrowIsImportant() {
        val r = processor.process(raw("com.snapwork.hdfc", "HDFC Bank", "HDFC Bank", "Your credit card payment is due tomorrow"), ctx)
        assertEquals(Category.FINANCE, r.classification.category)
        assertTrue(r.priority.level.needsAttention)
    }

    @Test fun statementIsUsefulNotUrgent() {
        val r = processor.process(raw("com.csam.icici.bank.imobile", "iMobile", "ICICI", "Monthly statement available"), ctx)
        assertEquals(PriorityLevel.NORMAL, r.priority.level)
    }

    @Test fun promoIsFiltered() {
        val r = processor.process(raw("in.amazon.mShop.android.shopping", "Amazon", "Sale", "Up to 70% off. Shop now!"), ctx)
        assertTrue(r.priority.level.isFiltered)
    }

    @Test fun socialLikesAreNoise() {
        val r = processor.process(raw("com.instagram.android", "Instagram", "Instagram", "neha and 14 others liked your photo."), ctx)
        assertEquals(Category.SOCIAL, r.classification.category)
        assertEquals(PriorityLevel.NOISE, r.priority.level)
    }

    @Test fun flightRescheduledNeedsAttention() {
        val r = processor.process(raw("in.goindigo.android", "IndiGo", "Flight 6E 2134", "Your flight has been rescheduled"), ctx)
        assertTrue(r.priority.level.needsAttention)
    }

    @Test fun otpIsCappedBelowAttention() {
        val r = processor.process(raw("com.google.android.apps.messaging", "Messages", "VM-HDFCBK",
            "123456 is your OTP for transaction of Rs 2,300. Valid for 5 mins"), ctx)
        assertEquals(PriorityLevel.NORMAL, r.priority.level)
    }

    @Test fun directMessageBeatsGroupChat() {
        val dm = processor.process(raw("com.whatsapp", "WhatsApp", "Amma", "Call me", sender = "Amma"), ctx)
        val grp = processor.process(raw("com.whatsapp", "WhatsApp", "Gang", "lol", sender = "Rahul", group = true), ctx)
        assertTrue(dm.priority.score > grp.priority.score)
    }

    @Test fun muteRuleForcesNoise() {
        val rule = Rule(scope = RuleScope.APP, action = RuleAction.MUTE, packageName = "com.snapwork.hdfc", label = "HDFC")
        val r = processor.process(raw("com.snapwork.hdfc", "HDFC", "HDFC Bank", "Payment due tomorrow"), ScoringContext(rules = listOf(rule)))
        assertEquals(PriorityLevel.NOISE, r.priority.level)
    }

    @Test fun senderRuleBeatsAppRule() {
        val app = Rule(scope = RuleScope.APP, action = RuleAction.MUTE, packageName = "com.whatsapp", label = "WhatsApp")
        val sender = Rule(scope = RuleScope.SENDER, action = RuleAction.PRIORITIZE, packageName = "com.whatsapp", sender = "Amma", label = "Amma")
        val r = processor.process(raw("com.whatsapp", "WhatsApp", "Amma", "hi", sender = "Amma"), ScoringContext(rules = listOf(app, sender)))
        assertTrue(r.priority.level.needsAttention)
    }

    @Test fun repeatedDismissalsLowerPriority() {
        val base = processor.process(raw("com.whatsapp", "WhatsApp", "Promo Bot", "hello", sender = "Promo Bot"), ctx)
        val learned = processor.process(raw("com.whatsapp", "WhatsApp", "Promo Bot", "hello", sender = "Promo Bot"),
            ScoringContext(senderBehavior = BehaviorSnapshot(dismissed = 20)))
        assertTrue(learned.priority.score < base.priority.score)
        assertEquals(-15, RuleBasedPriorityEngine.behaviorAdjustment(BehaviorSnapshot(dismissed = 20)))
    }

    @Test fun littleEvidenceChangesNothing() {
        assertEquals(0, RuleBasedPriorityEngine.behaviorAdjustment(BehaviorSnapshot(dismissed = 2)))
    }

    @Test fun demoDataProducesAHealthyMix() {
        val out = DemoData.generate(1_000_000_000L).map { processor.process(it, ctx) }
        val attention = out.count { it.priority.level.needsAttention }
        val filtered = out.count { it.priority.level.isFiltered }
        assertTrue("attention=$attention", attention in 4..10)
        assertTrue("filtered=$filtered", filtered >= 6)
        assertTrue(out.all { it.priority.reasons.isNotEmpty() })
    }
}
