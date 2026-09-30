package com.riyo.app.data

import com.riyo.app.domain.engine.Correction
import com.riyo.app.domain.engine.SpaceLearning
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.CategorySource
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleOrigin
import com.riyo.app.domain.model.RuleScope
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.domain.model.CustomSpace
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Learning = what Riyo thinks you may prefer. Rules = what you told Riyo. Rules win, always. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LearningVsRuleTest {
    private val f = RepoFixture()
    @After fun tearDown() = f.close()
    private val amazon = "in.amazon.mShop.android.shopping"

    private fun appRule(target: Category, origin: RuleOrigin) = Rule(scope = RuleScope.APP, action = RuleAction.MOVE_TO_SPACE,
        packageName = amazon, targetSpace = target, origin = origin, label = "Amazon")

    @Test fun explicitRuleBeatsLearnedPreference() {
        val corrections = listOf(Correction(amazon, "Amazon", Category.SHOPPING, 5))
        // The user said Amazon → Money. Riyo noticed moves to Shopping, but must not suggest against the user.
        assertNull(SpaceLearning.suggestFor(corrections, appRule(Category.FINANCE, RuleOrigin.USER)))
        // A rule Riyo only learned can still be revisited with the user's permission.
        assertEquals("SHOPPING", SpaceLearning.suggestFor(corrections, appRule(Category.FINANCE, RuleOrigin.LEARNED))?.toSpaceId)
    }

    @Test fun suggestionsForCustomSpacesUseTheirNameAndSkipInactiveOnes() {
        val deals = CustomSpace("custom:deals", "Deals")
        val corrections = listOf(Correction(amazon, "Amazon", deals.id, 3))
        val s = SpaceLearning.suggestFor(corrections, null, SpaceCatalog(listOf(deals)))!!
        assertEquals("You've moved Amazon to Deals 3 times. Always put it there?", s.question)
        assertNull(SpaceLearning.suggestFor(corrections, null, SpaceCatalog(listOf(deals.copy(enabled = false)))))
        assertNull(SpaceLearning.suggestFor(corrections, null, SpaceCatalog.EMPTY))       // deleted Space
    }

    @Test fun repeatedMovesAskButNeverCreateARuleOnTheirOwn() = runBlocking {
        val deals = f.repo.createSpace("Deals").second!!
        repeat(3) {
            val id = f.ingest(amazon, "Amazon", "Sale $it", "Up to ${it + 5}0% off")
            f.repo.moveToSpace(id, deals.id)
        }
        val corrections = f.repo.observeCorrections(amazon).first()
        assertEquals(3, corrections.single().count)
        assertTrue(f.rules().none { it.action == RuleAction.MOVE_TO_SPACE.name })         // no silent rule
        val catalog = f.repo.spaceCatalog()
        assertEquals(deals.id, SpaceLearning.suggestFor(corrections, null, catalog)?.toSpaceId)
    }

    @Test fun declinedSuggestionCreatesNothingAndIsNotAskedAgain() = runBlocking {
        val deals = f.repo.createSpace("Deals").second!!
        repeat(3) { f.repo.moveToSpace(f.ingest(amazon, "Amazon", "Sale $it", "Offer $it"), deals.id) }
        f.repo.declineSpaceSuggestion(amazon, deals.id)
        assertTrue(f.rules().isEmpty())
        assertNull(SpaceLearning.suggestFor(f.repo.observeCorrections(amazon).first(), null, f.repo.spaceCatalog()))
    }

    @Test fun acceptedSuggestionCreatesTheRightLearnedRule() = runBlocking {
        val deals = f.repo.createSpace("Deals").second!!
        repeat(3) { f.repo.moveToSpace(f.ingest(amazon, "Amazon", "Sale $it", "Offer $it"), deals.id) }
        f.repo.acceptSpaceSuggestion(amazon, "Amazon", deals.id)
        val rule = f.rules().single()
        assertEquals(RuleAction.MOVE_TO_SPACE.name, rule.action)
        assertEquals(RuleScope.APP.name, rule.scope)
        assertEquals(deals.id, rule.targetSpace)
        assertEquals(RuleOrigin.LEARNED.name, rule.origin)
        val next = f.ingest(amazon, "Amazon", "Arriving today", "Your package is out for delivery.")
        assertEquals(deals.id, f.get(next).spaceId)
        assertEquals(CategorySource.RULE, f.get(next).categorySource)
    }

    @Test fun learningScreenSuggestionsCoverEveryAppButRespectExplicitRules() {
        val zepto = "com.zeptoconsumerapp"
        val corrections = listOf(
            Correction(zepto, "Zepto", Category.SHOPPING, 4),
            Correction(amazon, "Amazon", Category.SHOPPING, 5),
            Correction("com.whatsapp", "WhatsApp", Category.WORK, 2),                 // not enough yet
        )
        val userRuleForAmazon = listOf(appRule(Category.FINANCE, RuleOrigin.USER))
        val s = SpaceLearning.suggestionsForAll(corrections, userRuleForAmazon, SpaceCatalog.EMPTY)
        assertEquals(listOf("Zepto"), s.map { it.appName })                          // Amazon: the user already decided
        assertEquals("You've moved Zepto to Shopping 4 times. Always put it there?", s.single().question)
    }

    @Test fun learnedPatternsAreDescribedWithoutCreatingAnything() {
        val corrections = listOf(
            Correction("com.zeptoconsumerapp", "Zepto", Category.SHOPPING, 4),
            Correction("com.whatsapp", "WhatsApp", Category.WORK, 2),
            Correction("x", "Once", Category.NEWS, 1),
        )
        assertEquals(
            listOf("You often move Zepto to Shopping (4 times)", "You have moved WhatsApp to Work (2 times)"),
            SpaceLearning.patterns(corrections, SpaceCatalog.EMPTY),
        )
    }

    @Test fun anExplicitRuleReplacesALearnedOneForTheSameApp() = runBlocking {
        val deals = f.repo.createSpace("Deals").second!!
        f.repo.acceptSpaceSuggestion(amazon, "Amazon", deals.id)
        f.repo.setSpaceRule(amazon, "Amazon", null, Category.FINANCE)
        val rule = f.rules().single()
        assertEquals(Category.FINANCE.name, rule.targetSpace)
        assertEquals(RuleOrigin.USER.name, rule.origin)
    }
}
