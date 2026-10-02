package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.HomeGlimpses
import com.riyo.app.domain.engine.GlimpseKind
import com.riyo.app.domain.engine.Ledger
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.engine.SourceDay
import com.riyo.app.domain.engine.ThreadSummary
import com.riyo.app.domain.engine.WorthIt
import com.riyo.app.domain.engine.WorthVerdict
import com.riyo.app.domain.life.DemoWeeks
import com.riyo.app.domain.life.LifeMood
import com.riyo.app.domain.life.LifeStateEngine
import com.riyo.app.domain.lio.ExperienceType
import com.riyo.app.domain.lio.LioPrompts
import com.riyo.app.domain.lio.MomentCandidate
import com.riyo.app.domain.lio.PlaceCategory
import com.riyo.app.domain.lio.Strength
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Contract v4 Phase 4: Spio, Trio, Worth It and Home tell only what is true. Synthetic values only. */
class Phase4TruthTest {
    @After fun reset() { PrivacyPresentationPolicy.hideNames = false }

    // ------------------------------------------------------------ Decision 8: Worth It

    private fun day(d: Int, pos: Int = 0, neg: Int = 0, recv: Int = 10) =
        SourceDay(LocalDate.of(2026, 9, d).toString(), "a:com.shop", "com.shop", "Shop", "Shop", false, recv, pos, neg)

    @Test fun rarelyWorthIt_needsThreeNegativesOnTwoDaysThatOutnumberPositives() {
        assertEquals("all on one day: no claim", WorthVerdict.NEUTRAL, WorthIt.of(listOf(day(1, neg = 4)), emptyList()).single().verdict)
        assertEquals("only two: no claim", WorthVerdict.NEUTRAL, WorthIt.of(listOf(day(1, neg = 1), day(2, neg = 1)), emptyList()).single().verdict)
        assertEquals("positives not outnumbered", WorthVerdict.NEUTRAL, WorthIt.of(listOf(day(1, neg = 2, pos = 2), day(2, neg = 1, pos = 1)), emptyList()).single().verdict)
        val r = WorthIt.of(listOf(day(1, neg = 3), day(2, neg = 1)), emptyList()).single()
        assertEquals(WorthVerdict.NOISY, r.verdict)
        assertEquals("a fact, not a verdict", "You marked 4 items from Shop as not important", r.fact)
        assertEquals("Inferred from your own choices on 2 days", r.confidence)
    }

    @Test fun usefulIsOnlyTheMirror_andVolumeAloneSaysNothing() {
        assertEquals(WorthVerdict.ALWAYS, WorthIt.of(listOf(day(1, pos = 2), day(3, pos = 1)), emptyList()).single().verdict)
        // 200 untouched notifications: no claim either way.
        val quiet = WorthIt.of(listOf(day(1, recv = 100), day(2, recv = 100)), emptyList()).single()
        assertEquals(WorthVerdict.NEUTRAL, quiet.verdict); assertNull(quiet.fact); assertNull(quiet.confidence)
    }

    @Test fun ledgerMattered_usesExplicitEvidenceOnly() {
        assertFalse("opened is not explicit", Ledger.mattered(note().copy(isRead = true)))
        assertTrue(Ledger.mattered(note().copy(feedback = 1)))
        assertTrue(Ledger.mattered(note().copy(isPinned = true)))
        assertTrue(Ledger.notImportant(note().copy(feedback = -1)))
        assertFalse(Ledger.notImportant(note()))
    }

    // ------------------------------------------------------------ regression 21: no Calm without evidence

    @Test fun regression21_trioDoesNotClaimCalmWithoutEvidence() {
        assertTrue("there is no Calm fallback", LifeMood.entries.none { it.label == "Calm" })
        val end = LocalDate.of(2026, 9, 30)
        DemoWeeks.Kind.entries.forEach { k ->
            val days = DemoWeeks.days(k, end, zone)
            val r = LifeStateEngine.read(days, end, zone, null, true, false)
            assertTrue("$k: ${r.state.mood} needs a pattern behind it",
                r.state.mood == LifeMood.FORMING || r.state.mood == LifeMood.DIGITALLY_HEAVY || r.patterns.isNotEmpty())
        }
        // On Home the state is inferred, so its confidence is always shown.
        val g = HomeGlimpses.of(emptyList(), now, zone, spaceOf = { "" }, lifeMood = "Balanced" to "Low confidence").glimpses.single()
        assertEquals(GlimpseKind.TRIO, g.kind)
        assertTrue(g.line, g.line.contains("Inferred · Low confidence"))
    }

    // ------------------------------------------------------------ regression 22: Home never exposes restricted collapsed content

    @Test fun regression22_homeNeverExposesRestrictedCollapsedContent() {
        val forbidden = listOf("7,450", "7450", "Lantern Coffee House", "Ravi Traders", "secret plan")
        val items = listOf(
            note(title = "AX-BANK", sender = "AX-BANK", text = "Rs 7,450.00 debited to Ravi Traders", app = "Messages",
                event = Fixtures.event(EventType.DEBIT, amount = 7450.0, counterparty = "Ravi Traders")),
            note(title = "Ravi Traders", sender = "Ravi Traders", text = "Pay Rs 7450 now", app = "GPay", event = Fixtures.event(EventType.UPI_REQUEST, amount = 7450.0, counterparty = "Ravi Traders")),
        )
        val plan = AttentionPlanner.planWithGuard(items, now, zone)
        plan.all.forEach { n ->
            val s = ThreadSummary.of(plan.attentionThread(n), now, { "t" })
            listOf(s.title, s.countLine.orEmpty(), s.why, s.levelLabel).forEach { str -> forbidden.forEach { f -> assertFalse("\"$str\" exposes \"$f\"", str.contains(f)) } }
        }
        // Lio on Home: the kind of place, never the merchant.
        val cand = MomentCandidate(key = "k", start = now - 3_600_000L, end = now, placeKey = "p", placeLabel = "Lantern Coffee House",
            category = PlaceCategory.CAFE, guess = ExperienceType.COFFEE, strength = Strength.STRONG, reasons = emptyList(), evidence = emptyList())
        val home = LioPrompts.of(cand, zone, collapsed = true)
        (listOf(home.title, home.question, home.kicker) + home.lines).forEach { assertFalse(it, it.contains("Lantern")) }
        assertEquals("Café", home.title)
        assertEquals("the Lio screen itself still names it", "Lantern Coffee House", LioPrompts.of(cand, zone).title)
    }

    @Test fun hideNamesOnHome_replacesNamesWithTheAppAndCount() {
        val chat = (1..2).map { note(level = PriorityLevel.IMPORTANT, space = Category.PERSONAL, title = "Asha", text = "secret plan", sender = "Asha", app = "WhatsApp", pkg = "com.whatsapp") }
        val plan = AttentionPlanner.planWithGuard(chat, now, zone)
        assertEquals("Asha", ThreadSummary.of(plan.attentionThread(plan.all.first()), now, { "t" }).title)
        PrivacyPresentationPolicy.hideNames = true
        val s = ThreadSummary.of(plan.attentionThread(plan.all.first()), now, { "t" })
        assertEquals("WhatsApp", s.title); assertEquals("2 new messages", s.countLine)
        listOf(s.title, s.why, s.countLine.orEmpty()).forEach { assertFalse(it, it.contains("Asha")) }
        assertEquals("the ledger's own label is not a presentation", "Asha", PrivacyPresentationPolicy.identity(chat[0], hide = false))
    }
}
