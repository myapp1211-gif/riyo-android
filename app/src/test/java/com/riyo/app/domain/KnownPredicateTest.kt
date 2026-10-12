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
import com.riyo.app.service.PseudoSenders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DIO V1, DD-3, corrected by Stage 4 P1 (owner OWNER-STAGE4-SCOPE, 2026-10-09): KNOWN = saved contact (recognition on) or
 * an explicit PRIORITIZE rule on the sender or the conversation; never another rule action, never an app-wide rule, never
 * history. Computed, never stored.
 */
class KnownPredicateTest {
    private fun dm(sender: String = "Asha", codes: Set<Reason> = emptySet()) =
        note(level = PriorityLevel.NORMAL, space = Category.PERSONAL, title = sender, text = "hi", pkg = Msg.WHATSAPP, sender = sender).copy(reasonCodes = codes)
    private fun group(name: String = "Family", from: String = "Ravi", codes: Set<Reason> = emptySet()) =
        note(level = PriorityLevel.LOW, space = Category.PERSONAL, title = name, text = "hi", pkg = Msg.WHATSAPP, sender = from).copy(isGroupConversation = true, reasonCodes = codes)

    @Test fun savedContactIsKnown() = assertTrue(Known.of(dm(codes = setOf(Reason.KNOWN_CONTACT)), emptyList()))

    /** Stage 4 P1: was `explicitSenderOrConversationRuleIsKnown`. The four NORMAL / QUIET assertions are kept and reversed. */
    @Test fun explicitSenderOrConversationRule_onlyPrioritizeIsKnown() {
        // Reversed (were assertTrue before P1): NORMAL and QUIET never grant KNOWN.
        assertFalse(Known.of(dm(), listOf(rule(RuleScope.SENDER, RuleAction.NORMAL, who = "Asha"))))
        assertTrue(Known.of(dm(), listOf(prioritizePerson("Asha"))))
        assertFalse(Known.of(dm(), listOf(rule(RuleScope.SENDER, RuleAction.QUIET, who = "asha"))))     // case-insensitive, like rules
        assertFalse(Known.of(group(), listOf(conversationRule("Family", RuleAction.NORMAL))))
        assertFalse("the member who wrote has a NORMAL rule", Known.of(group(from = "Ravi"), listOf(rule(RuleScope.SENDER, RuleAction.NORMAL, who = "Ravi"))))
        // The same shapes with PRIORITIZE do grant KNOWN.
        assertTrue(Known.of(dm(), listOf(rule(RuleScope.SENDER, RuleAction.PRIORITIZE, who = "asha"))))  // case-insensitive, like rules
        assertTrue(Known.of(group(), listOf(conversationRule("Family", RuleAction.PRIORITIZE))))
        assertTrue("the member who wrote has a PRIORITIZE rule", Known.of(group(from = "Ravi"), listOf(prioritizePerson("Ravi"))))
    }

    @Test fun nonGrantingActions_atSenderAndConversationScope_areNotKnown() {
        val nonGranting = listOf(RuleAction.MUTE, RuleAction.QUIET, RuleAction.NORMAL, RuleAction.EXCLUDE, RuleAction.NOT_A_PERSON, RuleAction.MOVE_TO_SPACE)
        assertEquals("every action but PRIORITIZE is listed", RuleAction.entries.toSet() - RuleAction.PRIORITIZE, nonGranting.toSet())
        nonGranting.forEach { a ->
            assertFalse("sender $a", Known.of(dm(), listOf(rule(RuleScope.SENDER, a, who = "Asha"))))
            assertFalse("conversation $a", Known.of(group(), listOf(conversationRule("Family", a))))
            assertFalse("group member $a", Known.of(group(from = "Ravi"), listOf(rule(RuleScope.SENDER, a, who = "Ravi"))))
        }
    }

    @Test fun savedContactStaysKnownWhenMuted_andMuteStillSilencesIt() {
        val mute = rule(RuleScope.SENDER, RuleAction.MUTE, who = "Asha")
        assertTrue(Known.of(dm(codes = setOf(Reason.KNOWN_CONTACT)), listOf(mute)))
        val muted = Msg.run(Msg.whatsapp("Asha", "Are you coming home for dinner?"), rules = listOf(mute), contact = true)
        assertTrue(Reason.KNOWN_CONTACT in muted.reasonCodes)
        assertTrue(Known.of(muted, listOf(mute)))
        assertEquals("muting still silences a known contact", PriorityLevel.NOISE, muted.level)
    }

    @Test fun p6ResolvedMember_isKnownOnlyByContactOrPrioritize() {
        val r = PseudoSenders.resolve("com.whatsapp.w4b", "\uD83D\uDCE3 Mentioned you", "R Shaik: @\u2068Riyaz Shaik\u2069 hey bro")
        assertEquals("R Shaik", r.sender)
        val row = { codes: Set<Reason> -> group(name = "Family group", from = r.sender!!, codes = codes).copy(packageName = "com.whatsapp.w4b") }
        assertTrue("saved contact", Known.of(row(setOf(Reason.KNOWN_CONTACT)), emptyList()))
        assertTrue("PRIORITIZE rule", Known.of(row(emptySet()), listOf(prioritizePerson("R Shaik", pkg = "com.whatsapp.w4b"))))
        assertFalse("NORMAL rule", Known.of(row(emptySet()), listOf(rule(RuleScope.SENDER, RuleAction.NORMAL, pkg = "com.whatsapp.w4b", who = "R Shaik"))))
        assertFalse("nothing", Known.of(row(emptySet()), emptyList()))
    }

    @Test fun nothingElseMakesASenderKnown() {
        assertFalse("no rule, no contact: undefined reads false", Known.of(dm(), emptyList()))
        assertFalse("an app-wide rule is not about this sender", Known.of(dm(), listOf(Msg.appRule(RuleAction.PRIORITIZE, Msg.WHATSAPP))))
        assertFalse("another person's rule", Known.of(dm(), listOf(prioritizePerson("Ravi"))))
        assertFalse("a rule in another app", Known.of(dm(), listOf(prioritizePerson("Asha", pkg = "org.telegram.messenger"))))
        assertFalse("no conversation at all", Known.of(note(level = PriorityLevel.NORMAL, space = Category.SHOPPING, sender = null), listOf(prioritizePerson("Asha"))))
    }
}
