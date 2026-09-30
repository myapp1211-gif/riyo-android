package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.RuleBasedClassifier
import com.riyo.app.domain.engine.RuleBasedEventExtractor
import com.riyo.app.domain.engine.ScoringContext
import com.riyo.app.domain.engine.SpaceResolver
import com.riyo.app.domain.engine.TextSignals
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

/** Global classification + personal interpretation. The user's choice wins for that user only. */
class MoveToSpaceTest {
    private val naukri = "naukriApp.appModules.login"
    private fun moveRule(target: Category, scope: RuleScope = RuleScope.APP, sender: String? = null, createdAt: Long = 1, pkg: String = naukri) =
        Rule(scope = scope, action = RuleAction.MOVE_TO_SPACE, packageName = pkg, sender = sender, targetSpace = target,
            label = "Naukri", createdAt = createdAt)

    @Test fun systemClassificationIsTheDefault() {
        val r = SpaceResolver.resolve(Category.WORK, naukri, null, emptyList())
        assertEquals(Category.WORK, r.space)
        assertEquals(CategorySource.SYSTEM, r.source)
    }

    @Test fun manualOverrideWinsOverEverything() {
        val r = SpaceResolver.resolve(Category.WORK, naukri, null, listOf(moveRule(Category.SOCIAL)), override = Category.PERSONAL)
        assertEquals(Category.PERSONAL, r.space)
        assertEquals(CategorySource.OVERRIDE, r.source)
    }

    @Test fun movingBackToRiyosChoiceClearsTheOverride() {
        val r = SpaceResolver.resolve(Category.WORK, naukri, null, emptyList(), override = Category.WORK)
        assertEquals(CategorySource.SYSTEM, r.source)
        // …and with a rule in place, "back to where the rule puts it" is the rule, not an override.
        val withRule = SpaceResolver.resolve(Category.WORK, naukri, null, listOf(moveRule(Category.PERSONAL)), override = Category.PERSONAL)
        assertEquals(CategorySource.RULE, withRule.source)
    }

    @Test fun senderRuleBeatsAppRuleAndNewestWinsATie() {
        val rules = listOf(
            moveRule(Category.PERSONAL, createdAt = 1),
            moveRule(Category.SOCIAL, createdAt = 5),
            moveRule(Category.WORK, scope = RuleScope.SENDER, sender = "Recruiter Ana", createdAt = 2),
        )
        assertEquals(Category.SOCIAL, SpaceResolver.resolve(Category.WORK, naukri, null, rules).space)
        assertEquals(Category.WORK, SpaceResolver.resolve(Category.SHOPPING, naukri, "recruiter ana", rules).space)
    }

    @Test fun ruleForOneAppDoesNotTouchAnother() {
        val r = SpaceResolver.resolve(Category.WORK, "com.linkedin.android", null, listOf(moveRule(Category.PERSONAL)))
        assertEquals(CategorySource.SYSTEM, r.source)
    }

    @Test fun pipelineAppliesThePersonalLayerAndKeepsTheClassifierUnchanged() {
        val processor = NotificationProcessor(extractor = RuleBasedEventExtractor(zone))
        val raw = RawNotification("n1", naukri, "Naukri", "New jobs for you", "5 new jobs match your profile", postedAt = now)
        val before = processor.process(raw, ScoringContext(hourOfDay = 10))
        val after = processor.process(raw, ScoringContext(rules = listOf(moveRule(Category.PERSONAL)), hourOfDay = 10))
        assertEquals(Category.WORK, after.classification.category)          // global understanding unchanged
        assertEquals(Category.PERSONAL, after.space.space)                   // personal interpretation applied
        assertEquals(CategorySource.RULE, after.space.source)
        assertTrue(after.priority.reasons.first().contains("Personal"))      // scored as the user's Space
        assertEquals(Category.WORK, before.space.space)
        // The classifier object itself holds no user state.
        val s = TextSignals.extract(raw.title, raw.text)
        assertEquals(Category.WORK, RuleBasedClassifier().classify(raw, s).category)
    }

    @Test fun spaceRuleDoesNotDisableAMuteRule() {
        // A Space rule is more specific (app) than a Space-level mute; it must not shadow it.
        val processor = NotificationProcessor(extractor = RuleBasedEventExtractor(zone))
        val muteSocial = Rule(scope = RuleScope.CATEGORY, action = RuleAction.MUTE, category = Category.SOCIAL, label = "Social")
        val raw = RawNotification("n2", naukri, "Naukri", "Profile viewed", "A recruiter viewed your profile", postedAt = now)
        val r = processor.process(raw, ScoringContext(rules = listOf(moveRule(Category.SOCIAL), muteSocial), hourOfDay = 10))
        assertEquals(Category.SOCIAL, r.space.space)
        assertEquals(PriorityLevel.NOISE, r.priority.level)
    }
}
