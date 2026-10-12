package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg.UBER
import com.riyo.app.domain.Msg.WHATSAPP
import com.riyo.app.domain.Msg.appRule
import com.riyo.app.domain.Msg.conversationRule
import com.riyo.app.domain.Msg.group
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.engine.DecisionTracer
import com.riyo.app.domain.engine.TraceLayer
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Why was / wasn't this shown?": the chain, and which rule won. Replays the real pipeline pieces. */
class DecisionTraceTest {
    private val instagram = "com.instagram.android"

    @Test fun workGroupMeetingChangeChainAndWinner() {
        val rules = listOf(appRule(RuleAction.NORMAL, WHATSAPP), conversationRule("Sales Team", RuleAction.PRIORITIZE))
        val n = run(group("Sales Team", "Client meeting moved to 3 PM."), rules)
        val t = DecisionTracer.trace(n, listOf(n), rules, now, zone, inputs = com.riyo.app.domain.engine.AttentionInputs.NONE)
        val text = t.steps.associate { it.layer to it.text }
        assertEquals("WhatsApp: default Normal", text[TraceLayer.APP])
        assertEquals("Sales Team (work group): Priority", text[TraceLayer.CONVERSATION])
        assertTrue(text.getValue(TraceLayer.RULE).startsWith("Conversation Sales Team = Priority won"))
        assertTrue(text.getValue(TraceLayer.MEANING).contains("plan changed"))
        assertEquals("NOW", t.result)
        // Both rules matched; the more specific one won.
        assertEquals(listOf(RuleScope.CONVERSATION to true, RuleScope.APP to false), t.candidates.map { it.rule.scope to it.won })
        assertTrue(t.candidates.last().note.startsWith("Overridden"))
        assertEquals(TraceLayer.RESULT, t.steps.last().layer)
    }

    @Test fun quietAppExplainsWhyNotShown() {
        val rules = listOf(appRule(RuleAction.QUIET, instagram))
        val n = run(Msg.app(instagram, "Instagram", "Instagram", "priya and 12 others liked your photo"), rules)
        val t = DecisionTracer.trace(n, listOf(n), rules, now, zone, inputs = com.riyo.app.domain.engine.AttentionInputs.NONE)
        assertTrue(t.result.startsWith("Quiet"))
        assertTrue(t.steps.first { it.layer == TraceLayer.RULE }.text.contains("kept low"))
        assertTrue(t.steps.first { it.layer == TraceLayer.MEANING }.text.contains("social activity", ignoreCase = true))
    }

    @Test fun supersededUpdateSaysANewerOneSpeaksForIt() {
        val assigned = run(Msg.app(UBER, "Uber", "Your driver has been assigned", "", 20))
        val arriving = run(Msg.app(UBER, "Uber", "Your driver is 2 minutes away", "", 2))
        val t = DecisionTracer.trace(assigned, listOf(assigned, arriving), emptyList(), now, zone, inputs = com.riyo.app.domain.engine.AttentionInputs.NONE)
        assertTrue(t.steps.first { it.layer == TraceLayer.EVENT }.text.contains("replaced by a newer update"))
        assertEquals("Not in Attention: a newer update speaks for this event", t.result)
    }

    @Test fun modeAndSafetyAppearInTheChain() {
        val rules = listOf(conversationRule("Sales Team", RuleAction.PRIORITIZE))
        val n = run(group("Sales Team", "Please review the proposal."), rules)
        val sleep = DecisionTracer.trace(n, listOf(n), rules, now, zone, ModeContext(AttentionMode.SLEEP), inputs = com.riyo.app.domain.engine.AttentionInputs.NONE)
        assertTrue(sleep.steps.any { it.layer == TraceLayer.MODE && it.text.startsWith("Sleep: defer") })
        assertEquals("LATER", sleep.result)

        val ignoreBank = listOf(appRule(RuleAction.MUTE, "com.snapwork.hdfc"))
        val fraud = run(Msg.app("com.snapwork.hdfc", "HDFC Bank", "HDFC Bank",
            "Suspicious transaction of Rs 9,999 on your card XX1234. If not done by you, call the bank."), ignoreBank)
        val t = DecisionTracer.trace(fraud, listOf(fraud), ignoreBank, now, zone, inputs = com.riyo.app.domain.engine.AttentionInputs.NONE)
        assertTrue(t.steps.any { it.layer == TraceLayer.SAFETY && it.text.startsWith("Protected") })
        assertEquals("NOW", t.result)
    }

    @Test fun traceNeverContainsMessageText() {
        val secret = "Quokka-7731"
        val n = run(group("Sales Team", "Please review the $secret proposal."))
        val t = DecisionTracer.trace(n, listOf(n), emptyList(), now, zone, inputs = com.riyo.app.domain.engine.AttentionInputs.NONE)
        assertFalse(t.toString().contains(secret))
    }
}
