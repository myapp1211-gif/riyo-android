package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.engine.AskDetector
import com.riyo.app.domain.engine.OpenAsks
import com.riyo.app.domain.engine.SourceDay
import com.riyo.app.domain.engine.WorthIt
import com.riyo.app.domain.engine.WorthVerdict
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 5B: open asks and the worth-it ledger (synthetic data only). */
class AsksWorthTest {
    private fun wa(from: String, text: String, minutesAgo: Long = 30, state: AttentionState = AttentionState.OPEN) =
        note(space = Category.PERSONAL, title = from, sender = from, text = text, app = "WhatsApp", pkg = "com.whatsapp", minutesAgo = minutesAgo, state = state)

    @Test fun asksAreRecognisedInEnglishAndHinglish() {
        listOf("Can you send the deck by 5?", "please review the doc", "Call me when free", "bhai report bhej dena", "kal yaad dila dena",
            "Are you coming tonight?", "let me know").forEach { assertTrue(it, AskDetector.isAsk(it)) }
        listOf("Good morning!", "Happy birthday 🎉", "Reached home", "The meeting was great").forEach { assertFalse(it, AskDetector.isAsk(it)) }
    }

    /** Stage 4 P3 (OWNER-STAGE4-SCOPE): "pick up" is an ask only as the whole request, as in ReachOutLexicon. */
    @Test fun pickUpIsAnAskOnlyAsTheWholeRequest() {
        listOf("Pick up", "pick up the phone", "Pick up your call", "pick up!", "Pick up ur phone").forEach { assertTrue(it, AskDetector.isAsk(it)) }
        listOf("pick up the groceries", "Pick up the groceries on your way", "I'll pick up the kids at 5").forEach { assertFalse(it, AskDetector.isAsk(it)) }
        assertTrue("still an ask through \"can you\"", AskDetector.isAsk("Can you pick up the groceries?"))
    }

    @Test fun openAsksAreDirectOpenAndContentFree() {
        val ravi = wa("Ravi", "Can you send the invoice? Rs 4,500 to 9876543210", minutesAgo = 26 * 60)
        val raviAgain = wa("Ravi", "please check", minutesAgo = 10)
        val handled = wa("Asha", "call me", state = AttentionState.HANDLED)
        val chit = wa("Meena", "Good night")
        val group = note(space = Category.SOCIAL, title = "Team", sender = "Kiran", text = "can you all join?", app = "WhatsApp", pkg = "com.whatsapp")
            .copy(isGroupConversation = true)
        val asks = OpenAsks.of(listOf(ravi, raviAgain, handled, chit, group), now)
        assertEquals(1, asks.size)
        val a = asks.single()
        assertEquals("Ravi", a.name); assertEquals(2, a.count)
        assertEquals("1 person asked you for something · oldest 1 d", OpenAsks.headline(asks, now))
        listOf(a.name, a.appName).forEach { s -> listOf("invoice", "4,500", "98765").forEach { assertFalse(s.contains(it)) } }
    }

    @Test fun asksExpireAfterAWeek() {
        assertTrue(OpenAsks.of(listOf(wa("Ravi", "can you call?", minutesAgo = 8 * 24 * 60)), now).isEmpty())
    }

    private fun day(d: String, src: String, label: String, recv: Int, mat: Int, person: Boolean = true, neg: Int = 0) =
        SourceDay(d, com.riyo.app.data.local.IdHash.of(src), "com.whatsapp", "WhatsApp", label, person, recv, mat, neg)

    /** Contract v4 Decision 8: claims come from explicit feedback only, never from volume. */
    @Test fun worthItSumsTheWeekAndProposesOnlyWithEnoughEvidence() {
        val days = listOf(
            day("2026-09-29", "s:com.whatsapp:college", "College", 80, 0, neg = 2), day("2026-09-30", "s:com.whatsapp:college", "College", 60, 1, neg = 2),
            day("2026-09-29", "s:com.whatsapp:mom", "Mom", 6, 2), day("2026-09-30", "s:com.whatsapp:mom", "Mom", 6, 2),
            day("2026-09-30", "s:com.whatsapp:ravi", "Ravi", 300, 0),
        )
        val rows = WorthIt.of(days, emptyList()).associateBy { it.label }
        assertEquals(140, rows.getValue("College").received); assertEquals("140 received", rows.getValue("College").line)
        assertEquals(WorthVerdict.NOISY, rows.getValue("College").verdict)
        assertEquals("You marked 4 items from College as not important", rows.getValue("College").fact)
        assertEquals(WorthVerdict.ALWAYS, rows.getValue("Mom").verdict)
        assertEquals("volume alone is not evidence", WorthVerdict.NEUTRAL, rows.getValue("Ravi").verdict)
        assertEquals("College", WorthIt.noisiest(rows.values.toList())?.label)
    }

    @Test fun worthItKnowsWhatTheUserAlreadyChose() {
        val days = listOf(day("2026-09-29", "s:com.whatsapp:college", "College", 80, 0, neg = 2), day("2026-09-30", "s:com.whatsapp:college", "College", 80, 0, neg = 2))
        val rule = Rule(scope = RuleScope.CONVERSATION, action = RuleAction.QUIET, packageName = "com.whatsapp", sender = "College", label = "College")
        val row = WorthIt.of(days, listOf(rule)).single()
        assertEquals("a hashed source still finds its rule", RuleAction.QUIET, row.current)
        assertNull(WorthIt.noisiest(listOf(row)))                                              // already handled by the user
    }
}
