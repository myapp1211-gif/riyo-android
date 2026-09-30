package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.DAY
import com.riyo.app.domain.Fixtures.event
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.Dashboard
import com.riyo.app.domain.engine.DigestGenerator
import com.riyo.app.domain.engine.RuleGroup
import com.riyo.app.domain.engine.RuleText
import com.riyo.app.domain.engine.SpaceState
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.CustomSpace
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleOrigin
import com.riyo.app.domain.model.RuleScope
import com.riyo.app.domain.model.SpaceCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Custom Spaces on Home and in the Digest use the same meaningful summaries as default Spaces. */
class HomeCustomSpaceTest {
    private val finance = CustomSpace("custom:finance", "Investments", icon = "trending", sortOrder = 0, createdAt = 1)
    private val family = CustomSpace("custom:family", "Family", icon = "family", sortOrder = 1, createdAt = 2)
    private val off = CustomSpace("custom:off", "Old", enabled = false, sortOrder = 2, createdAt = 3)
    private val catalog = SpaceCatalog(listOf(family, finance, off))

    private val debit = note(event = event(EventType.DEBIT, amount = 45_000.0), level = PriorityLevel.IMPORTANT, minutesAgo = 20)
        .copy(customSpaceId = finance.id)
    private val cardDue = note(event = event(EventType.CARD_DUE, amount = 12_480.0, dueAt = now + DAY), minutesAgo = 30)
        .copy(customSpaceId = finance.id)
    private val shopping = note(space = Category.SHOPPING, level = PriorityLevel.NORMAL, event = event(EventType.DELIVERY, title = "Delivered", counterparty = "Amazon"))

    @Test fun customSpacesFollowTheDefaultsInTheUsersOrder() {
        val spaces = Dashboard.build(listOf(debit), now, zone, catalog).spaces
        assertEquals(Category.DEFAULT_SPACES, spaces.take(9).map { it.space })
        assertEquals(listOf("Investments", "Family"), spaces.drop(9).map { it.label })   // enabled only, by sortOrder
        assertTrue(spaces.none { it.label == "Old" })
    }

    @Test fun customSpaceSummaryIsMeaningfulNotACount() {
        val s = Dashboard.build(listOf(debit, cardDue, shopping), now, zone, catalog).spaces.first { it.id == finance.id }
        assertEquals(SpaceState.NEEDS_ATTENTION, s.state)
        assertEquals("2 things need attention", s.stateLine)
        assertEquals(setOf("₹45,000 debited", "Card payment due tomorrow"), s.highlights.toSet())
        (s.highlights + s.summaryLine + s.state.label).forEach { assertFalse(it, it.contains("notification")) }
    }

    @Test fun itemsInACustomSpaceNoLongerCountInTheirSystemSpace() {
        val spaces = Dashboard.build(listOf(debit, cardDue), now, zone, catalog).spaces
        assertEquals(0, spaces.first { it.space == Category.FINANCE }.total)          // they live in Investments now
        assertEquals(2, spaces.first { it.id == finance.id }.total)
    }

    @Test fun anEmptyCustomSpaceIsQuiet() {
        val s = Dashboard.build(emptyList(), now, zone, catalog).spaces.first { it.id == family.id }
        assertEquals(SpaceState.QUIET, s.state)
        assertTrue(s.highlights.isEmpty())
    }

    @Test fun digestHasSectionsForCustomSpaces() {
        val handledDebit = debit.copy(state = AttentionState.HANDLED)
        val d = DigestGenerator().build(listOf(handledDebit, shopping), now - DAY, now, zone, catalog)
        assertEquals(listOf("Shopping", "Investments"), d.sections.map { it.label })
        assertEquals("₹45,000 debited", d.sections.last().lines.single().sentence)
    }

    @Test fun rulesReadAsPlainSentences() {
        val move = Rule(scope = RuleScope.APP, action = RuleAction.MOVE_TO_SPACE, packageName = "a", label = "Amazon", customSpaceId = finance.id)
        val learned = move.copy(origin = RuleOrigin.LEARNED, targetSpace = Category.SHOPPING, customSpaceId = null)
        val mute = Rule(scope = RuleScope.APP, action = RuleAction.MUTE, packageName = "i", label = "Instagram")
        val muteSpace = Rule(scope = RuleScope.CATEGORY, action = RuleAction.MUTE, customSpaceId = family.id, label = "Family")
        assertEquals("Amazon → Investments", RuleText.describe(move, catalog).text)
        assertEquals(RuleGroup.WHERE, RuleText.describe(move, catalog).group)
        assertEquals("Amazon → Shopping", RuleText.describe(learned, catalog).text)
        assertTrue(RuleText.describe(learned, catalog).note!!.startsWith("Learned"))
        assertEquals("Keep Instagram quiet", RuleText.describe(mute, catalog).text)
        assertEquals("Keep the Family Space quiet", RuleText.describe(muteSpace, catalog).text)
        assertTrue(RuleText.describe(mute, catalog).note!!.contains("fraud"))              // safety floor stated
    }
}
