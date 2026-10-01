package com.riyo.app.domain.life

import com.riyo.app.domain.behaviour.Confidence
import com.riyo.app.ui.life.TreeHit
import com.riyo.app.ui.life.hitTest
import com.riyo.app.ui.life.treeLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Evidence, language, render determinism and interaction (plan §14). Synthetic only. */
class LifeTreeWordsAndRenderTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val end = LocalDate.of(2026, 9, 30)
    private val sun = SunVisual(40.0, 120.0, null, null, true, 10f)

    // ---------------------------------------------------------------- evidence + language

    @Test fun everyEvidenceEntryIsSourcedAndCautious() {
        assertTrue(EvidenceRegistry.all.isNotEmpty())
        EvidenceRegistry.all.forEach { e ->
            assertTrue(e.id, e.source.isNotBlank()); assertTrue(e.id, e.allowedLanguage.isNotEmpty()); assertTrue(e.id, e.disallowedLanguage.isNotEmpty())
            e.allowedLanguage.forEach { assertTrue("${e.id}: $it", HealthLanguagePolicy.allowed(it)) }
        }
        // Population guidance never becomes an individual causal claim.
        assertFalse(EvidenceRegistry.all.any { it.strength.name.contains("CAUS") })
    }

    @Test fun deniedPhrasesAreCaught() {
        listOf("You are addicted to your phone", "Your phone damaged your sleep", "You lost 3 years of life", "You have insomnia",
            "Unhealthy screen time", "Your health score is 42", "You wasted your day").forEach { assertFalse(it, HealthLanguagePolicy.allowed(it)) }
        listOf("Your evenings have been quieter this week.", "Your phone was active later than usual on 6 of the last 7 nights.",
            "This coincided with a shorter rest window.").forEach { assertTrue(it, HealthLanguagePolicy.allowed(it)) }
    }

    @Test fun associationsAndGuidanceNeedConfidence() {
        assertNull(HealthLanguagePolicy.gate(LifeSentence("Later nights coincided with shorter rest windows.", ClaimType.ASSOCIATION, Confidence.LOW)))
        assertTrue(HealthLanguagePolicy.gate(LifeSentence("Later nights coincided with shorter rest windows.", ClaimType.ASSOCIATION, Confidence.MEDIUM)) != null)
        assertNull(HealthLanguagePolicy.gate(LifeSentence("x", ClaimType.GUIDANCE, Confidence.HIGH)))      // guidance must name its evidence
    }

    @Test fun everythingLifeTreeSaysAboutTheDemoWeeksPassesThePolicy() {
        DemoWeeks.Kind.entries.forEach { k ->
            val days = DemoWeeks.days(k, end, zone)
            val r = DemoWeeks.states(k, end, zone).last()
            val texts = buildList {
                add(r.sentence.text)
                addAll(LifeExplain.roots(r, days, zone).lines); addAll(LifeExplain.trunk(r).lines)
                Domain.entries.forEach { addAll(LifeExplain.branch(it, r).lines) }
                addAll(LifeExplain.sky(r, sun, zone).lines); addAll(LifeExplain.season(r.state).lines)
                addAll(LifeExplain.leaf(end, r.state, days.last()).lines)
                addAll(Recognitions.evaluate(days, end, zone, r.patterns, 1, emptyMap()).map { it.evidence })
            }
            texts.forEach { assertTrue("$k: $it ${HealthLanguagePolicy.violations(it)}", HealthLanguagePolicy.allowed(it)) }
        }
    }

    @Test fun aSingleHeavyDayGivesNoWarning() {
        val days = DemoWeeks.days(DemoWeeks.Kind.RESTORATIVE, end, zone).take(28).let { base ->
            base.dropLast(1) + base.last().copy(screenMs = 900 * 60_000L, lateNightMs = 200 * 60_000L)
        }
        val r = LifeStateEngine.read(days, days.last().day, zone, null, true, false)
        assertTrue(r.patterns.none { it.type in LifePatternEngine.SETTLING })
        assertTrue(HealthLanguagePolicy.allowed(r.sentence.text))
    }

    @Test fun messagingTimeIsNeverReadAsDistraction() {
        val social = DemoWeeks.days(DemoWeeks.Kind.RESTORATIVE, end, zone).take(28).mapIndexed { i, d ->
            if (i >= 21) d.copy(domainMinutes = d.domainMinutes + (Domain.RELATIONSHIPS to 240)) else d
        }
        val r = LifeStateEngine.read(social, social.last().day, zone, null, true, false)
        assertFalse(r.state.mood == LifeMood.FRAGMENTED || r.state.mood == LifeMood.DIGITALLY_HEAVY)
    }

    // ---------------------------------------------------------------- render model

    private fun model(k: DemoWeeks.Kind, seed: Long = 42L): LifeTreeRenderModel {
        val days = DemoWeeks.days(k, end, zone)
        val rs = DemoWeeks.states(k, end, zone)
        return LifeTreeRenderer.model(rs.last().state, rs.map { it.state }, days, rs.last().sentence.text, seed, sun)
    }

    @Test fun theSameStateAlwaysDrawsTheSameTree() {
        assertEquals(model(DemoWeeks.Kind.FRAGMENTED), model(DemoWeeks.Kind.FRAGMENTED))
        assertFalse(model(DemoWeeks.Kind.FRAGMENTED, 1L) == model(DemoWeeks.Kind.FRAGMENTED, 2L))          // each person's own tree
    }

    @Test fun visualsFollowTheirDataBasis() {
        val calm = model(DemoWeeks.Kind.RESTORATIVE); val busy = model(DemoWeeks.Kind.FRAGMENTED)
        assertEquals(Atmosphere.RESTLESS_NIGHT, busy.atmosphere)
        assertTrue(calm.roots.steadiness > busy.roots.steadiness)
        assertTrue(calm.fireflies > 0); assertEquals(0, busy.fireflies)                                 // fireflies = time returned
        assertTrue(busy.leaves.any { it.fallen })                                                        // fragmented days fall and compost
        assertTrue(busy.description.isNotBlank())
    }

    @Test fun aNewUserGetsASeedNotAFakeTree() {
        val r = LifeStateEngine.read(DemoWeeks.days(DemoWeeks.Kind.RESTORATIVE, end, zone).takeLast(1), end, zone, null, true, false)
        val m = LifeTreeRenderer.model(r.state, listOf(r.state), emptyList(), r.sentence.text, 7L, sun)
        assertEquals(TreeStage.SEED, m.stage)
        assertTrue(m.branches.isEmpty()); assertTrue(m.leaves.isEmpty())
    }

    @Test fun unknownBranchesAreMarkedNotInvented() {
        val noSteps = DemoWeeks.days(DemoWeeks.Kind.RESTORATIVE, end, zone).map { it.copy(steps = null, activeMin = null) }
        var prev: LifeState? = null
        val states = noSteps.map { d -> LifeStateEngine.read(noSteps, d.day, zone, prev, true, false).also { prev = it.state }.state }
        val m = LifeTreeRenderer.model(states.last(), states, noSteps, "", 1L, sun)
        assertEquals(BranchState.UNKNOWN, m.branches.first { it.domain == Domain.BODY }.state)
    }

    // ---------------------------------------------------------------- interaction

    @Test fun tapsFindWhatIsDrawn() {
        val m = model(DemoWeeks.Kind.RESTORATIVE)
        val l = treeLayout(m, 1000f, 1600f)
        assertEquals(TreeHit.Part(TreePart.ROOTS), hitTest(l, 500f, l.ground + 60f, 1600f))
        assertEquals(TreeHit.Part(TreePart.SKY), hitTest(l, 40f, 40f, 1600f))
        val leaf = l.leaves.first()
        assertEquals(TreeHit.Leaf(leaf.day), hitTest(l, leaf.center.x, leaf.center.y, 1600f))
        val mid = (l.base.y + l.top.y) / 2
        assertTrue(hitTest(l, (l.base.x + l.top.x) / 2, mid, 1600f).let { it == TreeHit.Part(TreePart.TRUNK) || it is TreeHit.Leaf || it is TreeHit.Branch })
    }

    @Test fun animationDoesNotChangeTheData() {
        val m = model(DemoWeeks.Kind.RECOVERY)
        val a = treeLayout(m, 1000f, 1600f, sway = 0f); val b = treeLayout(m, 1000f, 1600f, sway = 1.5f)
        assertEquals(a.leaves.map { it.day to it.type }, b.leaves.map { it.day to it.type })
        assertEquals(m, model(DemoWeeks.Kind.RECOVERY))
    }
}
