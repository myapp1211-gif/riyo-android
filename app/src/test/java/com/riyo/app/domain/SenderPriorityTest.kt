package com.riyo.app.domain

import com.riyo.app.domain.Msg.WHATSAPP
import com.riyo.app.domain.Msg.appRule
import com.riyo.app.domain.Msg.group
import com.riyo.app.domain.Msg.prioritizePerson
import com.riyo.app.domain.Msg.rule
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.Msg.whatsapp
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A person the user has a say about, in one app. */
class SenderPriorityTest {
    @Test fun prioritizedSenderIsImportantEvenForAHello() {
        val hi = run(whatsapp("Mom", "hi"), listOf(prioritizePerson("Mom")))
        assertEquals(PriorityLevel.IMPORTANT, hi.level)
        assertTrue(Reason.PRIORITY_SENDER in hi.reasonCodes)
    }

    @Test fun normalSenderIsReadOnTheirMessage() {
        val n = run(whatsapp("Priya", "Are we still on for lunch?"))
        assertFalse(n.needsAttention)
        assertTrue(Reason.DIRECT_MESSAGE in n.reasonCodes)
    }

    @Test fun mutedSenderIsIgnored() {
        val n = run(whatsapp("Spam Uncle", "Forwarded as received: good news"), listOf(rule(RuleScope.SENDER, RuleAction.MUTE, who = "Spam Uncle")))
        assertEquals(PriorityLevel.NOISE, n.level)
    }

    @Test fun unknownSenderFallsBackToTheApp() {
        // No person metadata: only the app-level setting can apply, and nothing is invented.
        val n = run(Msg.app(WHATSAPP, "WhatsApp", "WhatsApp", "Checking for new messages"), listOf(appRule(RuleAction.MUTE, WHATSAPP)))
        assertEquals(null, n.sender)
        assertEquals(PriorityLevel.NOISE, n.level)
    }

    @Test fun directMessageIsRecognised() {
        val n = run(whatsapp("Priya", "Can you send me the address?"))
        assertTrue(Reason.DIRECT_MESSAGE in n.reasonCodes)
        assertFalse(n.conversation!!.isGroup)
    }

    @Test fun senderRuleFollowsThePersonIntoAGroup() {
        // Without a rule for the group itself, the person's rule applies to what they post there.
        val n = run(group("College Buddies", "Please call me after class", from = "Mom"), listOf(prioritizePerson("Mom")))
        assertTrue(n.needsAttention)
    }

    @Test fun senderRuleIsPerApp() {
        val n = run(Msg.app("org.telegram.messenger", "Telegram", "Mom", "Call me").copy(sender = "Mom"), listOf(prioritizePerson("Mom")))
        assertFalse(Reason.PRIORITY_SENDER in n.reasonCodes)
    }
}
