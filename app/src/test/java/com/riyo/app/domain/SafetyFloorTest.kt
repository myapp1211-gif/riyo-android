package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.RuleBasedEventExtractor
import com.riyo.app.domain.engine.ScoringContext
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
import org.junit.Assert.assertTrue
import org.junit.Test

/** Personalization must never hide fraud, a failed payment or a security alert through a broad rule. */
class SafetyFloorTest {
    private val processor = NotificationProcessor(extractor = RuleBasedEventExtractor(zone))
    private val sms = "com.google.android.apps.messaging"
    private val vault = "custom:vault"

    private val moveAllSmsToVault = Rule(scope = RuleScope.APP, action = RuleAction.MOVE_TO_SPACE, packageName = sms, customSpaceId = vault, label = "Messages")
    private val muteVault = Rule(scope = RuleScope.CATEGORY, action = RuleAction.MUTE, customSpaceId = vault, label = "Vault")
    private val muteSmsApp = Rule(scope = RuleScope.APP, action = RuleAction.MUTE, packageName = sms, label = "Messages")
    private val ignoreTypeInVault = Rule(scope = RuleScope.APP_CATEGORY, action = RuleAction.MUTE, packageName = sms, customSpaceId = vault, label = "Vault from Messages")

    private fun score(title: String, text: String, rules: List<Rule>, behavior: BehaviorSnapshot? = null, sender: String? = null) =
        processor.process(RawNotification("s$title", sms, "Messages", title, text, sender = sender, postedAt = now),
            ScoringContext(rules = rules, appBehavior = behavior, hourOfDay = 2, activeCustomSpaces = setOf(vault)))

    private val fraud = "Suspicious transaction of Rs 9,999 on your card XX1234. If not done by you, call the bank."
    private val failed = "Your payment of Rs 1,200 has failed."
    private val login = "New login to your account from an unknown device. If this wasn't you, reset your password."

    @Test fun suspiciousTransactionSurvivesACustomSpaceMute() {
        val r = score("AX-SBIINB", fraud, listOf(moveAllSmsToVault, muteVault))
        assertEquals(vault, r.space.spaceId)
        assertEquals(EventType.SUSPICIOUS, r.event?.type)
        assertTrue(r.priority.level.needsAttention)
        assertTrue(Reason.SAFETY_FLOOR in r.priority.codes)
    }

    @Test fun failedPaymentSurvivesAppMuteInACustomSpace() {
        val r = score("AX-ICICIB", failed, listOf(moveAllSmsToVault, muteSmsApp, ignoreTypeInVault))
        assertEquals(EventType.PAYMENT_FAILED, r.event?.type)
        assertTrue(r.priority.level.needsAttention)
    }

    @Test fun securityAlertSurvivesMutesAndNegativeLearning() {
        val r = score("SECURITY", login, listOf(moveAllSmsToVault, muteVault), BehaviorSnapshot(dismissed = 80, notUseful = 30))
        assertTrue(r.priority.level.needsAttention)
    }

    @Test fun movingIntoACustomSpaceNeverChangesWhatItIs() {
        val r = score("AX-SBIINB", fraud, listOf(moveAllSmsToVault))
        assertEquals(Category.FINANCE, r.space.space)                  // still money for scoring
    }

    @Test fun ordinaryItemsInAMutedCustomSpaceStayMuted() {
        val r = score("AX-SBIINB", "Rs 250 debited from A/c XX4521 at FAKE CAFE", listOf(moveAllSmsToVault, muteVault))
        assertEquals(PriorityLevel.NOISE, r.priority.level)
    }

    @Test fun onlyAnExactSenderMuteSilencesIt() {
        val senderMute = Rule(scope = RuleScope.SENDER, action = RuleAction.MUTE, packageName = sms, sender = "AX-SBIINB", label = "SBI")
        val r = score("AX-SBIINB", fraud, listOf(moveAllSmsToVault, senderMute), sender = "AX-SBIINB")
        assertEquals(PriorityLevel.NOISE, r.priority.level)
    }
}
