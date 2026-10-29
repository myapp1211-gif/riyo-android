package com.riyo.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.riyo.app.data.RepoFixture
import com.riyo.app.data.repository.toDomainRules
import com.riyo.app.domain.engine.AppAttention
import com.riyo.app.domain.engine.AppRules
import com.riyo.app.domain.engine.AttentionInputs
import com.riyo.app.domain.engine.DecisionTracer
import com.riyo.app.domain.engine.Explainer
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.engine.RuleText
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.ui.screens.AppRuleSheet
import com.riyo.app.ui.screens.LearnedRow
import com.riyo.app.ui.screens.learnedForgetLabel
import com.riyo.app.ui.screens.learnedPersonTitle
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule as JRule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Owner ruling OWNER-MUTEIGNORE-Q1-Q5-1029 (privacy, not wording): with "Hide names on Home" ON, a person's name must not
 * appear in any rule label, rule list line, "Recent changes"/Undo line, app-sheet line, rule summary, decision-trace
 * line, or the spoken text (contentDescription) of any of them. The name here is deliberately fake and unique.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HideNamesRuleLabelTest {
    @get:JRule val compose = createAndroidComposeRule<ComponentActivity>()
    private val f = RepoFixture()
    @After fun tearDown() { PrivacyPresentationPolicy.hideNames = false; f.close() }

    private val NAME = "Zorblat Test"
    private val GROUP = "Zorblat Test Crew"
    private val wa = "com.whatsapp"

    private fun rule(scope: RuleScope, action: RuleAction, who: String) = Rule(
        id = (who + action).hashCode().toLong(), scope = scope, action = action, packageName = wa, sender = who,
        label = if (scope == RuleScope.CONVERSATION) who else "$who (WhatsApp)", createdAt = 1L,
    )

    private val personal = listOf(
        rule(RuleScope.SENDER, RuleAction.PRIORITIZE, NAME), rule(RuleScope.SENDER, RuleAction.QUIET, NAME),
        rule(RuleScope.SENDER, RuleAction.MUTE, NAME), rule(RuleScope.SENDER, RuleAction.NOT_A_PERSON, NAME),
        rule(RuleScope.CONVERSATION, RuleAction.MUTE, GROUP), rule(RuleScope.CONVERSATION, RuleAction.PRIORITIZE, GROUP),
    )

    private fun everyString(): List<String> {
        val out = ArrayList<String>()
        fun walk(n: SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            n.config.getOrNull(SemanticsProperties.ContentDescription)?.let { out += it }
            n.config.getOrNull(SemanticsProperties.StateDescription)?.let { out += it }
            n.config.getOrNull(SemanticsProperties.EditableText)?.let { out += it.text }
            n.children.forEach(::walk)
        }
        compose.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().forEach(::walk)
        return out
    }

    private fun assertNoName(where: String, strings: List<String>) {
        val hit = strings.filter { it.contains("Zorblat", ignoreCase = true) }
        assertTrue("$where: Hide names ON but a name appears in: $hit", hit.isEmpty())
    }

    private fun sheet(hide: Boolean) {
        val state = AppRules.stateFor(wa, personal)
        val row = AppRow(wa, "WhatsApp", count = 3, filtered = 0, state = state, summary = AppRules.summary(state) { it })
        compose.setContent {
            RiyoTheme(dark = false) { AppRuleSheet(row, SpaceCatalog.EMPTY, hide, onDismiss = {}, onSave = { _, _, _ -> }, onRemove = {}, onRemovePersonal = {}) }
        }
    }

    @Test fun control_hideNamesOff_theSheetNamesThePerson() {
        sheet(hide = false)
        assertTrue(everyString().any { it.contains("Zorblat") })    // proves the probe can see a name at all
    }

    @Test fun appSheet_personalRuleList_everyTextAndContentDescription() {
        PrivacyPresentationPolicy.hideNames = true
        sheet(hide = true)
        assertNoName("app sheet", everyString())
    }

    @Test fun rulesList_andRecentChangesAndUndo_useRuleText_noNameWhenHidden() {
        PrivacyPresentationPolicy.hideNames = true
        val lines = personal.map { RuleText.describe(it, SpaceCatalog.EMPTY) }
        val strings = lines.flatMap { listOfNotNull(it.text, it.note) } + lines.map { "Added: " + it.text } + lines.map { "Removed: " + it.text }
        assertNoName("Rules list / Recent changes / Undo (RuleText.describe)", strings)
        // move-to-space and exclude rules also print rule.label
        val move = Rule(1, RuleScope.SENDER, RuleAction.MOVE_TO_SPACE, wa, NAME, label = "$NAME (WhatsApp)", createdAt = 1, customSpaceId = "x")
        assertNoName("Rules list move rule", listOf(RuleText.describe(move, SpaceCatalog.EMPTY).text))
    }

    @Test fun engineReasons_explainerAndDecisionTrace_noNameWhenHidden() = runBlocking {
        PrivacyPresentationPolicy.hideNames = true
        f.repo.addRule(RuleScope.SENDER, RuleAction.MUTE, label = "$NAME (WhatsApp)", packageName = wa, sender = NAME)
        val id = f.ingest(wa, "WhatsApp", NAME, "hello there", sender = NAME)
        val note = f.get(id)
        val why = Explainer.explain(note, System.currentTimeMillis())
        assertNoName("Explainer (detail 'why')", listOf(why.title, why.heading, why.oneLine) + why.because)
        val trace = DecisionTracer.trace(note, listOf(note), f.rules().toDomainRules(), System.currentTimeMillis(), inputs = AttentionInputs.NONE)
        assertNoName("Detail > Details > How Riyo decided", trace.steps.map { it.text } + trace.candidates.map { "${RuleText.whoOf(it.rule)}: ${it.note}" } + trace.result)
    }

    @Test fun summaries_ofAppRows_noNameWhenHidden() {
        val s = AppRules.stateFor(wa, personal)
        assertNoName("app row summary", listOf(AppRules.summary(s) { it }))
    }

    private fun learnedRow(hide: Boolean) = compose.setContent {
        RiyoTheme(dark = false) { LearnedRow(learnedPersonTitle(NAME, false, "WhatsApp", hide), "Inferred line", learnedForgetLabel(NAME, hide)) {} }
    }

    @Test fun control_learnedRowHideOff_namesThePerson() { learnedRow(false); assertTrue(everyString().any { it.contains("Zorblat") }) }

    @Test fun learned_peopleRow_titleAndSpokenForgetLabel_noNameWhenHidden() {
        PrivacyPresentationPolicy.hideNames = true
        learnedRow(true)
        assertNoName("What Riyo has learned > People and chats (text + Forget contentDescription)", everyString())
    }

    @Test fun ruleTextMasksOnlyPeopleAndGroups_appRulesKeepTheirAppName() {
        PrivacyPresentationPolicy.hideNames = true
        val app = Rule(2, RuleScope.APP, RuleAction.MUTE, wa, null, label = "WhatsApp", createdAt = 1)
        assertTrue(RuleText.describe(app, SpaceCatalog.EMPTY).text.contains("WhatsApp"))
        assertTrue(RuleText.describe(personal[0], SpaceCatalog.EMPTY).text.contains("A person or group"))
    }
}
