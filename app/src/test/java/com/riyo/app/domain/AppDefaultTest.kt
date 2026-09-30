package com.riyo.app.domain

import com.riyo.app.domain.Msg.UBER
import com.riyo.app.domain.Msg.WHATSAPP
import com.riyo.app.domain.Msg.appRule
import com.riyo.app.domain.Msg.bucket
import com.riyo.app.domain.Msg.conversationRule
import com.riyo.app.domain.Msg.group
import com.riyo.app.domain.Msg.prioritizePerson
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.Msg.uber
import com.riyo.app.domain.Msg.whatsapp
import com.riyo.app.domain.engine.AppAttention
import com.riyo.app.domain.engine.AppRules
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Brief §30: an app's default attention (Priority / Normal / Quiet / Ignore) is a default, not a verdict. */
class AppDefaultTest {
    private val bankPkg = "com.snapwork.hdfc"
    private fun bank(title: String, text: String) = Msg.app(bankPkg, "HDFC Bank", title, text)

    @Test fun treatmentsMapOntoTheExistingRuleActions() {
        assertEquals(RuleAction.PRIORITIZE, AppAttention.PRIORITY.action)
        assertEquals(null, AppAttention.NORMAL.action)
        assertEquals(RuleAction.QUIET, AppAttention.QUIET.action)
        assertEquals(RuleAction.MUTE, AppAttention.IGNORE.action)
        assertEquals(AppAttention.QUIET, AppRules.stateFor(UBER, listOf(appRule(RuleAction.QUIET, UBER))).attention)
    }

    @Test fun priorityApp() {
        val rules = listOf(appRule(RuleAction.PRIORITIZE, bankPkg))
        assertTrue(run(bank("HDFC Bank", "Your credit card bill of Rs 4,200 is generated"), rules).needsAttention)
        // A routine notice stays useful; a promotion is not lifted.
        assertEquals(PriorityLevel.NORMAL, run(bank("HDFC Bank", "Your account statement is ready"), rules).level)
        assertFalse(run(bank("HDFC Bank", "Pre-approved offer! Flat 10% cashback on loans"), rules).needsAttention)
    }

    @Test fun normalAppIsRiyosOwnReading() {
        val plain = run(whatsapp("Priya", "See you at 6"))
        val normal = run(whatsapp("Priya", "See you at 6"), listOf(appRule(RuleAction.NORMAL, WHATSAPP)))
        assertEquals(plain.level, normal.level)
        assertEquals(plain.score, normal.score)
    }

    @Test fun quietApp() {
        val rules = listOf(appRule(RuleAction.QUIET, WHATSAPP))
        val chatter = run(group("Cricket Gang", "Who is coming for the match?"), rules)
        assertTrue(chatter.level.isFiltered)
        assertTrue(Reason.RULE_QUIET in chatter.reasonCodes)
    }

    @Test fun ignoreApp() {
        val rules = listOf(appRule(RuleAction.MUTE, WHATSAPP))
        assertEquals(PriorityLevel.NOISE, run(group("Sales Team", "Please review the proposal."), rules).level)
    }

    @Test fun senderRuleOverridesAppDefault() {
        val rules = listOf(appRule(RuleAction.MUTE, WHATSAPP), prioritizePerson("Mom"))
        assertTrue(run(whatsapp("Mom", "Call me when you're free."), rules).needsAttention)
    }

    @Test fun conversationRuleOverridesAppDefault() {
        val rules = listOf(appRule(RuleAction.PRIORITIZE, WHATSAPP), conversationRule("College Buddies", RuleAction.NORMAL))
        assertFalse(run(group("College Buddies", "Anyone coming for cricket?"), rules).needsAttention)
        assertTrue(run(whatsapp("Priya", "Can you send me the address?"), rules).needsAttention)
    }

    @Test fun meaningOverridesAQuietDefault() {
        val rules = listOf(appRule(RuleAction.QUIET, WHATSAPP))
        val moved = run(group("Sales Team", "Client meeting moved to 3 PM."), rules)
        assertTrue(moved.needsAttention)
        assertTrue(Reason.THROUGH_QUIET in moved.reasonCodes)
    }

    @Test fun safetyFloorBeatsIgnore() {
        val rules = listOf(appRule(RuleAction.MUTE, bankPkg))
        val fraud = run(bank("HDFC Bank", "Suspicious transaction of Rs 9,999 on your card XX1234. If not done by you, call the bank."), rules)
        assertTrue(fraud.needsAttention)
        assertTrue(Reason.SAFETY_FLOOR in fraud.reasonCodes)
        val failed = run(bank("HDFC Bank", "Your payment of Rs 1,200 has failed."), rules)
        assertTrue(failed.needsAttention)
    }

    @Test fun whatsappDefaultWithMomWorkAndCollege() {
        val rules = listOf(
            appRule(RuleAction.NORMAL, WHATSAPP), prioritizePerson("Mom"),
            conversationRule("Work Group A", RuleAction.PRIORITIZE), conversationRule("College Group", RuleAction.NORMAL),
        )
        assertTrue(run(whatsapp("Mom", "Call me"), rules).needsAttention)
        assertTrue(run(group("Work Group A", "Can you join the call at 4?"), rules).needsAttention)
        assertFalse(run(group("College Group", "Anyone free this weekend?"), rules).needsAttention)
        assertFalse(run(whatsapp("Random", "Hey, long time"), rules).needsAttention)
    }

    @Test fun uberQuietDefaultWithRideStages() {
        val rules = listOf(appRule(RuleAction.QUIET, UBER))
        assertTrue(run(uber("20% off your next ride"), rules).level.isFiltered)
        assertEquals(PriorityLevel.NORMAL, run(uber("Your Uber is booked"), rules).level)
        assertEquals(PriorityLevel.IMPORTANT, run(uber("Your driver has been assigned"), rules).level)
        assertEquals(AttentionBucket.NOW, bucket(run(uber("Your driver is 2 minutes away"), rules)))
    }

    @Test fun appStateListsPeopleAndConversationsWithTheirOwnSettings() {
        val rules = listOf(appRule(RuleAction.NORMAL, WHATSAPP), prioritizePerson("Mom"), conversationRule("Sales Team", RuleAction.PRIORITIZE))
        val state = AppRules.stateFor(WHATSAPP, rules)
        assertEquals(setOf(RuleScope.SENDER, RuleScope.CONVERSATION), state.personalRules.map { it.scope }.toSet())
    }
}
