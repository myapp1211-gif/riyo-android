package com.riyo.app.domain

import com.riyo.app.domain.Msg.WHATSAPP
import com.riyo.app.domain.Msg.appRule
import com.riyo.app.domain.Msg.conversationRule
import com.riyo.app.domain.Msg.group
import com.riyo.app.domain.Msg.prioritizePerson
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.Msg.whatsapp
import com.riyo.app.domain.Msg.why
import com.riyo.app.domain.model.Conversation
import com.riyo.app.domain.model.ConversationKind
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RuleAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Groups are not low priority: a conversation's setting is a default, and the message still counts. */
class ConversationPriorityTest {
    @Test fun conversationIdentityComesFromWhatAndroidExposed() {
        assertEquals(Conversation("Sales Team", ConversationKind.WORK_GROUP), Conversation.of(true, "Sales Team (3 messages)", "Ravi"))
        assertEquals(ConversationKind.GROUP, Conversation.of(true, "College Buddies", "Ravi")!!.kind)
        assertEquals(ConversationKind.DIRECT, Conversation.of(false, "Mom", "Mom")!!.kind)
        assertNull(Conversation.of(false, "Your order has shipped", null))
    }

    @Test fun importantWorkGroup() {
        val n = run(group("Sales Team", "Can you share the invoice for the client today?"))
        assertTrue(n.needsAttention)
        assertTrue(Reason.WORK_CONVERSATION in n.reasonCodes)
    }

    @Test fun normalSocialGroup() {
        val n = run(group("Cricket Gang", "lol that was a great match"))
        assertFalse(n.needsAttention)
    }

    @Test fun mutedGroup() {
        val n = run(group("Society Notices", "Water supply will be restored soon"), listOf(conversationRule("Society Notices", RuleAction.MUTE)))
        assertEquals(PriorityLevel.NOISE, n.level)
    }

    @Test fun prioritizedGroup() {
        val rules = listOf(conversationRule("Family", RuleAction.PRIORITIZE))
        val n = run(group("Family", "Dinner at 8 at grandma's place", from = "Dad"), rules)
        assertEquals(PriorityLevel.IMPORTANT, n.level)
        assertTrue(why(n).contains("You prioritize this conversation"))
        // Another group in the same app is untouched.
        assertFalse(run(group("Cricket Gang", "Dinner at 8?"), rules).needsAttention)
    }

    @Test fun conversationRuleBeatsAppRule() {
        val rules = listOf(appRule(RuleAction.MUTE, WHATSAPP), conversationRule("Sales Team", RuleAction.PRIORITIZE))
        assertTrue(run(group("Sales Team", "Please review the proposal."), rules).needsAttention)
        assertEquals(PriorityLevel.NOISE, run(whatsapp("Priya", "Please review the proposal."), rules).level)
    }

    @Test fun conversationRuleBeatsSenderRule() {
        // Mom is prioritized, but the user set the family group to Normal: her greeting there is not an alarm.
        val rules = listOf(prioritizePerson("Mom"), conversationRule("Family Group", RuleAction.NORMAL))
        assertFalse(run(group("Family Group", "Good night everyone", from = "Mom"), rules).needsAttention)
        assertTrue(run(whatsapp("Mom", "hi"), rules).needsAttention)
    }
}
