package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Msg.conversationRule
import com.riyo.app.domain.Msg.prioritizePerson
import com.riyo.app.domain.Msg.rule
import com.riyo.app.domain.engine.Known
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** DIO V1, DD-3: KNOWN = saved contact (recognition on) or an explicit user rule; never history. Computed, never stored. */
class KnownPredicateTest {
    private fun dm(sender: String = "Asha", codes: Set<Reason> = emptySet()) =
        note(level = PriorityLevel.NORMAL, space = Category.PERSONAL, title = sender, text = "hi", pkg = Msg.WHATSAPP, sender = sender).copy(reasonCodes = codes)
    private fun group(name: String = "Family", from: String = "Ravi") =
        note(level = PriorityLevel.LOW, space = Category.PERSONAL, title = name, text = "hi", pkg = Msg.WHATSAPP, sender = from).copy(isGroupConversation = true)

    @Test fun savedContactIsKnown() = assertTrue(Known.of(dm(codes = setOf(Reason.KNOWN_CONTACT)), emptyList()))

    @Test fun explicitSenderOrConversationRuleIsKnown() {
        assertTrue(Known.of(dm(), listOf(rule(RuleScope.SENDER, RuleAction.NORMAL, who = "Asha"))))
        assertTrue(Known.of(dm(), listOf(prioritizePerson("Asha"))))
        assertTrue(Known.of(dm(), listOf(rule(RuleScope.SENDER, RuleAction.QUIET, who = "asha"))))     // case-insensitive, like rules
        assertTrue(Known.of(group(), listOf(conversationRule("Family", RuleAction.NORMAL))))
        assertTrue("the member who wrote has a rule", Known.of(group(from = "Ravi"), listOf(rule(RuleScope.SENDER, RuleAction.NORMAL, who = "Ravi"))))
    }

    @Test fun nothingElseMakesASenderKnown() {
        assertFalse("no rule, no contact: undefined reads false", Known.of(dm(), emptyList()))
        assertFalse("an app-wide rule is not about this sender", Known.of(dm(), listOf(Msg.appRule(RuleAction.PRIORITIZE, Msg.WHATSAPP))))
        assertFalse("another person's rule", Known.of(dm(), listOf(prioritizePerson("Ravi"))))
        assertFalse("a rule in another app", Known.of(dm(), listOf(prioritizePerson("Asha", pkg = "org.telegram.messenger"))))
        assertFalse("no conversation at all", Known.of(note(level = PriorityLevel.NORMAL, space = Category.SHOPPING, sender = null), listOf(prioritizePerson("Asha"))))
    }
}
