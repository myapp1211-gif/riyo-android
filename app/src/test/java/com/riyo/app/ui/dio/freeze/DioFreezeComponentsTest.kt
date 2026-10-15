package com.riyo.app.ui.dio.freeze

import androidx.compose.ui.geometry.Offset
import com.riyo.app.domain.engine.dio.world.DioAreaSummary
import com.riyo.app.domain.engine.dio.world.DioChangeType
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.domain.engine.dio.world.DioSituation
import com.riyo.app.domain.engine.dio.world.DioSituationType
import com.riyo.app.domain.engine.dio.world.DioStage
import com.riyo.app.domain.engine.dio.world.DioWorld
import com.riyo.app.domain.model.Category
import com.riyo.app.ui.dio.freeze.demo.DioDemo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** Pure rules of the DIO freeze visual system (dio-freeze-ui). */
class DioFreezeComponentsTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = 1_760_000_000_000L
    private val hour = 3_600_000L

    private fun area(id: String, needs: Int = 0, hap: Int = 0, settled: Int = 0, act: Float = 0f, cov: DioCoverage = DioCoverage.COVERED) =
        DioAreaSummary(areaId = id, label = id, needsMeCount = needs, happening = hap, settledRecentCount = settled, activityLevel = act, coverage = cov, lastChanged = null)

    private fun sit(id: String, g: DioGrammar, type: DioSituationType = DioSituationType.DELIVERY, src: List<String> = listOf("a.pkg"),
                    title: String = "Order $id", updated: Long = now, area: String = "SHOPPING") =
        DioSituation(id, title, type, area, "ACTIVE", g, "Status", null, src, 1, now - hour, updated, null, null, 0.8f,
            DioCoverage.COVERED, emptyList(), emptyList(), null)

    // ---------------------------------------------------------------- tree layout

    @Test fun treeLeavesStayInBoundsAndNeverOverlap_allDefaultAreas() {
        val ids = Category.entries.map { it.name }
        for (w in listOf(320f, 360f, 411f, 600f)) {
            val l = DioTreeLayout.layout(ids)
            val h = w * l.heightRatio
            val boxes = l.leaves.map { DioTreeLayout.hitBox(it, w) }
            boxes.forEachIndexed { i, b ->
                assertTrue("leaf $i out of bounds at $w: ${b.toList()}", b[0] >= 0f && b[1] >= 0f && b[2] <= w && b[3] <= h)
                assertTrue("tap target ≥ 48dp", b[2] - b[0] >= 48f && b[3] - b[1] >= 48f)
                for (j in i + 1 until boxes.size) {
                    val o = boxes[j]
                    val overlap = b[0] < o[2] && o[0] < b[2] && b[1] < o[3] && o[1] < b[3]
                    assertFalse("leaves ${l.leaves[i].areaId} / ${l.leaves[j].areaId} overlap at $w", overlap)
                }
            }
        }
    }

    @Test fun treeWithCustomAreasGrowsTallerAndStaysClear() {
        val ids = Category.entries.map { it.name } + (1..7).map { "custom:$it" }
        val l = DioTreeLayout.layout(ids)
        assertTrue(l.heightRatio > DioTreeLayout.BASE_RATIO)
        val w = 360f; val h = w * l.heightRatio
        val boxes = l.leaves.map { DioTreeLayout.hitBox(it, w) }
        boxes.forEachIndexed { i, b ->
            assertTrue(b[0] >= 0f && b[1] >= 0f && b[2] <= w && b[3] <= h)
            for (j in i + 1 until boxes.size) {
                val o = boxes[j]
                assertFalse("${l.leaves[i].areaId}/${l.leaves[j].areaId}", b[0] < o[2] && o[0] < b[2] && b[1] < o[3] && o[1] < b[3])
            }
        }
    }

    @Test fun treeGeographyIsStable() {
        val a = DioTreeLayout.layout(listOf("WORK", "SHOPPING", "FINANCE"))
        val b = DioTreeLayout.layout(listOf("FINANCE", "WORK", "SHOPPING", "NEWS"))
        val pa = a.leaves.associateBy { it.areaId }; val pb = b.leaves.associateBy { it.areaId }
        listOf("WORK", "SHOPPING", "FINANCE").forEach { assertEquals(pa[it], pb[it]) }
    }

    @Test fun emptyTreeIsValid() {
        val l = DioTreeLayout.layout(emptyList())
        assertTrue(l.leaves.isEmpty()); assertEquals(DioTreeLayout.BASE_RATIO, l.heightRatio, 0f)
    }

    // ---------------------------------------------------------------- badge + glow

    @Test fun badgeOnlyWhenNeedsMeAboveZero() {
        assertNull(AreaBadgeRule.text(0))
        assertNull(AreaBadgeRule.text(-1))
        assertEquals("1", AreaBadgeRule.text(1))
        assertEquals("12", AreaBadgeRule.text(12))
        assertEquals("99+", AreaBadgeRule.text(140))
    }

    @Test fun badgeIgnoresHappeningAndSettled() {
        val a = area("WORK", needs = 0, hap = 5, settled = 9, act = 1f)
        assertNull(AreaBadgeRule.text(a.needsMeCount))
        assertEquals(a.needsMeCount, a.needsMe)
    }

    @Test fun glowFollowsActivityAndNeverForUnobserved() {
        assertEquals(0f, AreaGlowRule.alpha(0f, DioCoverage.COVERED), 0f)
        assertTrue(AreaGlowRule.alpha(1f, DioCoverage.COVERED) > AreaGlowRule.alpha(0.2f, DioCoverage.COVERED))
        assertEquals(0f, AreaGlowRule.alpha(1f, DioCoverage.NOT_OBSERVED), 0f)
        assertTrue(AreaGlowRule.alpha(5f, DioCoverage.COVERED) <= 0.70001f)
        assertTrue(AreaGlowRule.dim(area("NEWS")))
        assertFalse(AreaGlowRule.dim(area("NEWS", needs = 1)))
        assertTrue(AreaGlowRule.uncertain(area("NEWS", cov = DioCoverage.PARTIAL)))
    }

    @Test fun onlyHappeningAreasBreathe() {
        assertFalse(AreaGlowRule.breathes(area("WORK", needs = 3, act = 1f)))
        assertTrue(AreaGlowRule.breathes(area("WORK", hap = 1, act = 0.2f)))
        assertFalse(AreaGlowRule.breathes(area("WORK", hap = 1, cov = DioCoverage.NOT_OBSERVED)))
    }

    @Test fun leafDescriptionCarriesRealCountsAndNoBannedWords() {
        val d = dioLeafDescription(area("Shopping", needs = 2, hap = 1, settled = 3, cov = DioCoverage.PARTIAL))
        assertTrue(d, d.contains("2 in Needs me") && d.contains("1 happening") && d.contains("3 settled recently"))
        assertTrue(d.contains("only part"))
        val empty = dioLeafDescription(area("News"))
        assertFalse(empty, Regex("(?i)quiet|peace|calm|nothing happened").containsMatchIn(empty))
    }

    // ---------------------------------------------------------------- grammar + unknown

    @Test fun unknownCardNeverUsesNeedsMeStyle() {
        assertEquals(DioTone.NEUTRAL, UNKNOWN_CARD_TONE)
        assertNotEquals(DioGrammarStyle.tone(DioGrammar.NEEDS_ME), UNKNOWN_CARD_TONE)
        for (theme in listOf(DioFreezePalette.Night, DioFreezePalette.Dawn)) {
            val u = theme.tone(UNKNOWN_CARD_TONE); val n = theme.tone(DioTone.NEEDS)
            assertNotEquals(n.accent, u.accent); assertNotEquals(n.ink, u.ink); assertNotEquals(n.container, u.container)
        }
    }

    @Test fun needsMeSectionNeverContainsUnknown() {
        val all = listOf(sit("1", DioGrammar.UNKNOWN), sit("2", DioGrammar.NEEDS_ME), sit("3", DioGrammar.HAPPENING), sit("4", DioGrammar.UNKNOWN))
        assertEquals(listOf("2"), DioGrammarStyle.sectionItems(DioGrammar.NEEDS_ME, all).map { it.id })
        assertEquals(listOf("3"), DioGrammarStyle.sectionItems(DioGrammar.HAPPENING, all).map { it.id })
        assertTrue(DioGrammarStyle.prototypeMarked(DioGrammar.NEEDS_ME))
        assertFalse(DioGrammarStyle.prototypeMarked(DioGrammar.HAPPENING))
    }

    @Test fun sectionOrderIsDeterministic() {
        val all = listOf(sit("b", DioGrammar.HAPPENING, updated = now), sit("a", DioGrammar.HAPPENING, updated = now), sit("c", DioGrammar.HAPPENING, updated = now + 1))
        assertEquals(listOf("c", "a", "b"), DioGrammarStyle.sectionItems(DioGrammar.HAPPENING, all).map { it.id })
    }

    // ---------------------------------------------------------------- lifecycle

    @Test fun lifecycleMarksForAnyType() {
        val st = listOf(DioStage("Ordered", true, false, now), DioStage("Shipped", true, true, now), DioStage("Delivered", false, false, null))
        assertEquals(listOf(StageMark.DONE, StageMark.CURRENT, StageMark.AHEAD), SituationLifecycleRules.marks(st))
        val d = SituationLifecycleRules.description(st)
        assertTrue(d, d.startsWith("Stage 2 of 3: Shipped.") && d.contains("Done: Ordered.") && d.contains("Ahead: Delivered."))
        assertTrue(SituationLifecycleRules.marks(emptyList()).isEmpty())
    }

    // ---------------------------------------------------------------- scenes

    @Test fun everyTypeHasAScene() {
        DioSituationType.entries.forEach { it.scene() }
        assertEquals(DioSceneKind.STREET_VAN, DioSituationType.DELIVERY.scene())
        assertEquals(DioSceneKind.RUNWAY_PLANE, DioSituationType.FLIGHT.scene())
        assertEquals(DioSceneKind.GENERIC, DioSituationType.OTHER.scene())
    }

    // ---------------------------------------------------------------- wording

    @Test fun coverageBannerWording() {
        val t = DioCoverageText.banner((now - 3 * hour)..(now - 2 * hour), now, zone)
        assertTrue(t, t.startsWith("Your digital world may be incomplete. Riyo couldn't observe activity from "))
        assertTrue(t, Regex("""from \d{1,2}:\d{2} [AP]M to \d{1,2}:\d{2} [AP]M\.$""").containsMatchIn(t))
    }

    @Test fun relativeTimeIsDeterministic() {
        assertEquals("Now", DioTime.ago(now, now, zone))
        assertEquals("5m", DioTime.ago(now - 5 * 60_000L, now, zone))
        assertEquals("Yesterday", DioTime.ago(now - 24 * hour, now, zone))
    }

    @Test fun changeSummaryInFixedOrder() {
        assertNull(DioChangeStyle.summary(emptyList()))
        assertEquals("1 now in Needs me · 2 moved forward · 1 settled",
            DioChangeStyle.summary(listOf(DioChangeType.SETTLED, DioChangeType.PROGRESSED, DioChangeType.NEEDS_YOU, DioChangeType.PROGRESSED)))
    }

    private val banned = Regex("""(?i)(awaiting your reply|waiting on you|typing|\bscore|streak|\bAI\b|escalat|busier|quieter)""")

    @Test fun copyNeverUsesBannedWords() {
        val copy = DioGrammar.entries.map(DioGrammarStyle::title) + DioChangeType.entries.map(DioChangeStyle::label) +
            listOf(UNKNOWN_TITLE, DioCoverageText.TITLE, DioCoverageText.ACTION, DioCoverageText.TREE, DioSearchIntents.PLACEHOLDER) +
            DioCoverage.entries.mapNotNull(DioCoverageText::areaLine)
        copy.forEach { assertFalse(it, banned.containsMatchIn(it)) }
    }

    // ---------------------------------------------------------------- provenance + search

    @Test fun appProvenanceCountsSituationsPerSource() {
        val list = listOf(sit("1", DioGrammar.NEEDS_ME, src = listOf("b", "a")), sit("2", DioGrammar.HAPPENING, src = listOf("a", "a")), sit("3", DioGrammar.SETTLED, src = listOf("c")))
        val p = DioAppProvenance.of(list)
        assertEquals(listOf("a", "b", "c"), p.map { it.source })
        assertEquals(2, p[0].situations); assertEquals(1, p[0].needsMe)
        assertEquals("2 situations · 1 in Needs me", DioAppProvenance.line(p[0]))
        assertEquals("1 situation", DioAppProvenance.line(p[2]))
    }

    @Test fun searchIsDeterministicAndOnlyFromWhatExists() {
        val w = DioWorld(listOf(area("SHOPPING").copy(label = "Shopping"), area("WORK").copy(label = "Work")),
            listOf(sit("1", DioGrammar.HAPPENING, title = "Shoe order"), sit("2", DioGrammar.NEEDS_ME, DioSituationType.BILL, src = listOf("bank.pkg"), title = "Card bill", area = "FINANCE")),
            emptyList(), null, emptyList())
        val label = { p: String -> if (p == "bank.pkg") "Sample Bank" else "Shop app" }
        val empty = DioSearchIntents.suggest("", w, label)
        assertEquals(listOf("grammar:HAPPENING", "grammar:NEEDS_ME", "type:BILL", "type:DELIVERY"), empty.map { it.target })
        val sh = DioSearchIntents.suggest("sho", w, label)
        assertEquals(sh, DioSearchIntents.suggest("  SHO ", w, label))
        assertTrue(sh.map { it.target }.containsAll(listOf("area:SHOPPING", "app:a.pkg", "situation:1")))
        assertFalse(sh.any { it.target == "type:FLIGHT" })
        assertTrue(DioSearchIntents.suggest("flight", w, label).none { it.kind == DioIntentKind.TYPE })
        assertEquals(listOf("app:bank.pkg"), DioSearchIntents.suggest("sample bank", w, label).map { it.target })
        assertTrue(DioSearchIntents.suggest("zzz", w, label).isEmpty())
    }

    // ---------------------------------------------------------------- area colour, transition, demo

    @Test fun everyAreaHasAStableHue() {
        Category.entries.forEach { dioAreaHue(it.name) }
        assertEquals(DioAreaHue.MONEY, dioAreaHue("FINANCE"))
        assertEquals(dioAreaHue("custom:abc"), dioAreaHue("custom:abc"))
        assertNotEquals(DioAreaHue.OTHER, dioAreaHue("custom:abc"))
        assertEquals(DioAreaHue.entries.size, DioFreezePalette.Night.areaHues.size)
        assertEquals(DioAreaHue.entries.size, DioFreezePalette.Dawn.areaHues.size)
    }

    @Test fun worldTransitionRevealCoversThePage() {
        val o = Offset(100f, 200f)
        assertEquals(0f, WorldTransition.revealRadius(0f, o, 400f, 800f), 0f)
        val full = WorldTransition.revealRadius(1f, o, 400f, 800f)
        assertTrue(full >= Offset(300f, 600f).getDistance() - 0.01f)
    }

    @Test fun demoItemsAreRecognisedAndFiltered() {
        assertTrue(DioDemo.isDemo("demo:x")); assertFalse(DioDemo.isDemo("gallery:x"))
        assertEquals(listOf("real"), DioDemo.withoutDemo(listOf("demo:1", "real")) { it })
    }
}
