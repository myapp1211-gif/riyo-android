package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.RuleBasedEventExtractor
import com.riyo.app.domain.engine.ScoringContext
import com.riyo.app.domain.engine.SpaceResolver
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.CategorySource
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Space: item override > sender rule > app rule > classifier. Deterministic, including ties. */
class RulePrecedenceTest {
    private val pkg = "in.amazon.mShop.android.shopping"
    private val clients = "custom:clients"
    private val deals = "custom:deals"
    private val active = setOf(clients, deals)

    private fun move(target: String, scope: RuleScope = RuleScope.APP, sender: String? = null, at: Long = 1) = Rule(
        scope = scope, action = RuleAction.MOVE_TO_SPACE, packageName = pkg, sender = sender, createdAt = at,
        targetSpace = Category.entries.firstOrNull { it.name == target }, customSpaceId = target.takeIf { it.startsWith("custom:") },
    )

    private fun resolve(rules: List<Rule>, sender: String? = null, override: String? = null, activeCustom: Set<String> = active) =
        SpaceResolver.resolveId(Category.SHOPPING, pkg, sender, rules, override, activeCustom)

    @Test fun classifierWhenNothingPersonal() {
        val r = resolve(emptyList())
        assertEquals(Category.SHOPPING.name, r.spaceId)
        assertEquals(CategorySource.SYSTEM, r.source)
    }

    @Test fun appRuleBeatsClassifier() = assertEquals(deals, resolve(listOf(move(deals))).spaceId)

    @Test fun senderRuleBeatsAppRule() {
        val rules = listOf(move(deals), move(clients, RuleScope.SENDER, sender = "Seller Co"))
        assertEquals(clients, resolve(rules, sender = "Seller Co").spaceId)
        assertEquals(deals, resolve(rules, sender = "Someone else").spaceId)
    }

    @Test fun itemOverrideBeatsEverything() {
        val rules = listOf(move(deals), move(clients, RuleScope.SENDER, sender = "Seller Co"))
        val r = resolve(rules, sender = "Seller Co", override = Category.FINANCE.name)
        assertEquals(Category.FINANCE.name, r.spaceId)
        assertEquals(CategorySource.OVERRIDE, r.source)
    }

    @Test fun aLearnedAppRuleSitsBelowSenderRulesAndItemOverrides() {
        val learned = move(deals).copy(origin = com.riyo.app.domain.model.RuleOrigin.LEARNED)
        val sender = move(clients, RuleScope.SENDER, sender = "Seller Co")
        assertEquals(deals, resolve(listOf(learned)).spaceId)                                  // above the classifier
        assertEquals(clients, resolve(listOf(learned, sender), sender = "Seller Co").spaceId) // below a sender rule
        assertEquals(Category.WORK.name, resolve(listOf(learned), override = Category.WORK.name).spaceId)   // below the item
    }

    @Test fun newestWinsAmongEquallySpecificRules() {
        assertEquals(clients, resolve(listOf(move(deals, at = 1), move(clients, at = 9))).spaceId)
        assertEquals(deals, resolve(listOf(move(deals, at = 9), move(clients, at = 1))).spaceId)
    }

    @Test fun inactiveCustomTargetsAreSkippedToTheNextLayer() {
        val rules = listOf(move(Category.FINANCE.name, at = 1), move(deals, at = 9))
        assertEquals(Category.FINANCE.name, resolve(rules, activeCustom = setOf(clients)).spaceId)       // deals inactive → older rule
        assertEquals(Category.FINANCE.name, resolve(rules, override = "custom:gone", activeCustom = setOf(clients)).spaceId)
        assertEquals(Category.SHOPPING.name, resolve(emptyList(), override = "custom:gone").spaceId)
    }

    @Test fun spaceMuteMatchesWhereTheItemLivesNotWhatItIs() {
        val processor = NotificationProcessor(extractor = RuleBasedEventExtractor(zone))
        val raw = RawNotification("p1", pkg, "Amazon", "Arriving today", "Your package is out for delivery.", postedAt = now)
        val muteShopping = Rule(scope = RuleScope.CATEGORY, action = RuleAction.MUTE, category = Category.SHOPPING, label = "Shopping")
        val muteDeals = Rule(scope = RuleScope.CATEGORY, action = RuleAction.MUTE, customSpaceId = deals, label = "Deals")

        // In Shopping: the Shopping mute applies.
        assertEquals(PriorityLevel.NOISE, processor.process(raw, ScoringContext(rules = listOf(muteShopping), hourOfDay = 10)).priority.level)
        // Moved into Deals: the Shopping mute no longer applies…
        val inDeals = ScoringContext(rules = listOf(muteShopping, move(deals)), hourOfDay = 10, activeCustomSpaces = active)
        assertTrue(processor.process(raw, inDeals).priority.level != PriorityLevel.NOISE)
        // …but a mute on Deals does.
        val dealsMuted = ScoringContext(rules = listOf(muteDeals, move(deals)), hourOfDay = 10, activeCustomSpaces = active)
        assertEquals(PriorityLevel.NOISE, processor.process(raw, dealsMuted).priority.level)
    }
}
