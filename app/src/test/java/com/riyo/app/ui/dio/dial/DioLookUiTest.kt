package com.riyo.app.ui.dio.dial

import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.width
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.dial.DialArc
import com.riyo.app.domain.engine.dio.dial.DialBand
import com.riyo.app.domain.engine.dio.dial.DialFog
import com.riyo.app.domain.engine.dio.dial.DialMoment
import com.riyo.app.domain.engine.dio.dial.DialSpec
import com.riyo.app.domain.engine.dio.dial.DialTone
import com.riyo.app.domain.engine.dio.world.DioAreaSummary
import com.riyo.app.domain.engine.dio.world.DioChange
import com.riyo.app.domain.engine.dio.world.DioChangeType
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.domain.engine.dio.world.DioSituation
import com.riyo.app.domain.engine.dio.world.DioSituationType
import com.riyo.app.domain.engine.dio.world.DioWorld
import com.riyo.app.ui.Routes
import com.riyo.app.ui.design.LiveHomeScene
import com.riyo.app.ui.design.SceneStyle
import com.riyo.app.ui.dio.dial.home.DialHomeContent
import com.riyo.app.ui.dio.dial.home.LookHero
import com.riyo.app.ui.dio.dial.home.StageGeometry
import com.riyo.app.ui.dio.dial.home.DialHomeUi
import com.riyo.app.ui.dio.dial.home.DialText
import com.riyo.app.ui.dio.dial.home.DioLookCopy
import com.riyo.app.ui.dio.freeze.screens.world.DioWorldRoutes
import com.riyo.app.ui.dio.freeze.screens.world.DioWorldUi
import com.riyo.app.ui.theme.RiyoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId

/** The Dio look on screen: the orb, the real area bubbles, the awareness list, What's Changing, and the header. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class DioLookUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val NOW = 1_760_000_000_000L
    private val hour = 3_600_000L

    private fun arc(id: String, title: String, band: DialBand = DialBand.NEEDS_YOU) = DialArc(
        id, title, band, 0, 9f, false, 14f, null, listOf(DialMoment(9.5f)), emptyList(), "Status of $title", DialTone.AMBER, false,
    )

    private fun sit(id: String, area: String, g: DioGrammar = DioGrammar.NEEDS_ME) = DioSituation(
        id, "T$id", DioSituationType.OTHER, area, "ACTIVE", g, "S", null, listOf("Gmail", "LinkedIn"), 1, NOW - 8 * hour, NOW - hour, null, null, 1f,
        DioCoverage.COVERED, emptyList(), emptyList(), sourcePackages = listOf("com.google.android.gm", "com.linkedin.android"),
    )

    private fun world(situations: List<DioSituation>, changes: List<DioChange> = emptyList()) = DioWorld(
        listOf(DioAreaSummary("WORK", "Work", 1, 0, 0, 0.5f, DioCoverage.COVERED, NOW), DioAreaSummary("FINANCE", "Money", 1, 0, 0, 0.5f, DioCoverage.COVERED, NOW)),
        situations, emptyList(), null, emptyList(), changes,
    )

    private fun ui(arcs: List<DialArc>, w: DioWorld?, head: String = "", fog: List<DialFog> = emptyList(), sub: String = "") =
        DialHomeUi(DioWorldUi(loaded = true, zone = ZoneId.of("UTC"), now = NOW, world = w), DialSpec(0L, 14.67f, null, fog, arcs, head, sub))

    private fun show(u: DialHomeUi, visibility: VisibilityState = VisibilityState.OBSERVING, onNavigate: (String) -> Unit = {}, fontScale: Float? = null) =
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides if (fontScale != null) Density(d.density, fontScale) else d) {
                RiyoTheme(dark = false) { DialHomeContent(u, visibility, onNavigate) }
            }
        }

    private fun scrollToText(t: String) { runCatching { compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(t)) } }

    @Test fun orbShowsTheRealCountAndABubbleOpensItsArea() {
        val routes = ArrayList<String>()
        val arcs = listOf(arc("a", "Offer"), arc("b", "Invoice"))
        show(ui(arcs, world(listOf(sit("a", "WORK"), sit("b", "FINANCE")), emptyList()), head = "Two things need you."), onNavigate = { routes += it })
        compose.onNodeWithContentDescription("2 active situations. 2 need your awareness.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Work. One open situation. The oldest started 8 hours ago. Across 2 apps.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Money. One open situation. The oldest started 8 hours ago. Across 2 apps.").assertIsDisplayed()
        compose.onAllNodes(hasText("8h · 2 apps", substring = true)).assertCountEquals(2)
        compose.onNodeWithContentDescription("Work. One open situation. The oldest started 8 hours ago. Across 2 apps.").performClick()
        assertEquals(listOf(DioWorldRoutes.area("WORK")), routes)
    }

    @Test fun noDataNoBubblesAndACalmOrbOnlyWhenObserved() {
        show(ui(emptyList(), world(emptyList())))
        compose.onNodeWithContentDescription("${DioLookCopy.NOTHING}.").assertIsDisplayed()
        assertTrue(compose.onAllNodes(hasContentDescription("open situation", substring = true)).fetchSemanticsNodes().isEmpty())
    }

    @Test fun fogKeepsTheOrbHonestAndSaysWhatRiyoCouldNotSee() {
        show(ui(emptyList(), world(emptyList()), head = "Nothing needs you that Riyo could see.", fog = listOf(DialFog(5f, 7f)), sub = "Riyo couldn't see 5:00 to 7:00 am. Riyo has been watching since 7:00 am."))
        compose.onNodeWithContentDescription("${DioLookCopy.NOTHING_SEEN}.").assertIsDisplayed()
        compose.onNodeWithText("Riyo couldn't see 5:00 to 7:00 am").assertIsDisplayed()
        // the full text (every window and since when) is the spoken description of the chip
        compose.onNodeWithContentDescription("Riyo couldn't see 5:00 to 7:00 am. Riyo has been watching since 7:00 am.").assertExists()
    }

    @Test fun orbHedgesACountWhenMostlyFogAndOrbOpensTheSituationsList() {
        val routes = ArrayList<String>()
        val fog = listOf(DialFog(0f, 12f))
        show(ui(listOf(arc("a", "Offer"), arc("w", "Parcel", DialBand.ON_ITS_WAY)), world(listOf(sit("a", "WORK"))), fog = fog, sub = "Riyo couldn't see 12:00 am to 12:00 pm."),
            onNavigate = { routes += it })
        compose.onNodeWithContentDescription("2 active situations. 1 needs your awareness that Riyo could see.").assertIsDisplayed()
        compose.onNodeWithContentDescription("2 active situations. 1 needs your awareness that Riyo could see.").performClick()
        assertEquals(listOf(com.riyo.app.ui.dio.DioRoutes.SITUATIONS), routes)
    }

    @Test fun orbNeedsCountEqualsTheRowsInTheAwarenessCard() {
        val arcs = List(3) { arc("n$it", "Thing $it") } + arc("w", "Parcel", DialBand.ON_ITS_WAY)
        show(ui(arcs, world(emptyList()), head = "Three things need you."))
        compose.onNodeWithContentDescription("4 active situations. 3 need your awareness.").assertIsDisplayed()
        listOf("Thing 0", "Thing 1", "Thing 2").forEach { scrollToText(it); compose.onNodeWithText(it).assertExists() }
    }

    @Test fun aRowShowsARealCountsLineAndOpensItsSituation() {
        val routes = ArrayList<String>()
        show(ui(listOf(arc("a", "Offer")), world(listOf(sit("a", "WORK")))), onNavigate = { routes += it })
        scrollToText("Offer")
        compose.onNodeWithText("1 notification \u00B7 2 apps", substring = true).assertIsDisplayed()
        compose.onNodeWithText(DioLookCopy.CHIP_NEEDS).assertIsDisplayed()
        compose.onNodeWithText("Offer").performClick()
        assertEquals(listOf(DioWorldRoutes.situation("a")), routes)
    }

    @Config(sdk = [34], qualifiers = "w393dp-h700dp-xxhdpi")
    @Test fun viewAllExpandsTheAwarenessListOnAShortWindow() {
        val arcs = List(5) { arc("n$it", "Thing $it") }
        show(ui(arcs, world(emptyList()), head = "Five things need you."))
        scrollToText("Thing 2")
        compose.onNodeWithText("Thing 2").assertExists()
        assertTrue(compose.onAllNodes(hasText("Thing 4")).fetchSemanticsNodes().isEmpty())
        scrollToText(DioLookCopy.VIEW_ALL)
        compose.onNodeWithText(DioLookCopy.VIEW_ALL).performClick()
        scrollToText("Thing 4")
        compose.onNodeWithText("Thing 4").assertExists()
        compose.onNodeWithText(DioLookCopy.SHOW_FEWER).assertExists()
    }

    @Test fun whatsChangingShowsOnlyRealChangesAndViewAllGoesToChanges() {
        val routes = ArrayList<String>()
        val ch = DioChange("a", DioChangeType.PROGRESSED, "Parcel", "Out for delivery", NOW - hour, "SHOPPING")
        show(ui(listOf(arc("a", "Parcel")), world(listOf(sit("a", "WORK")), listOf(ch))), onNavigate = { routes += it })
        scrollToText(DioLookCopy.CHANGING)
        compose.onNodeWithText(DioLookCopy.CHANGING).assertIsDisplayed()
        compose.onNodeWithText("Out for delivery").assertExists()
        compose.onNodeWithText(DioLookCopy.VIEW_ALL).performClick()
        assertEquals(listOf(DioWorldRoutes.CHANGES), routes)
    }

    @Test fun noChangesNoWhatsChangingSection() {
        show(ui(listOf(arc("a", "Parcel")), world(listOf(sit("a", "WORK")))))
        assertTrue(compose.onAllNodes(hasText(DioLookCopy.CHANGING)).fetchSemanticsNodes().isEmpty())
    }

    @Test fun headerSearchArchiveMenuAndGuide() {
        val routes = ArrayList<String>()
        show(ui(listOf(arc("a", "Offer")), world(listOf(sit("a", "WORK")))), onNavigate = { routes += it })
        compose.onNodeWithText("Dio").assertIsDisplayed()
        compose.onNodeWithText(DioLookCopy.TAGLINE).assertIsDisplayed()
        compose.onNodeWithContentDescription("Search your digital world").performClick()
        compose.onNodeWithContentDescription("Archive").performClick()
        compose.onNodeWithContentDescription("More Dio options").performClick()
        compose.onNodeWithText("Dio settings").performClick()
        assertEquals(listOf(DioWorldRoutes.SEARCH, DioWorldRoutes.ARCHIVE, DioWorldRoutes.SETTINGS), routes)
        compose.onNodeWithText(DialText.INFO_LABEL).performClick()
        compose.onNodeWithText(DialText.INFO_TITLE).assertIsDisplayed()
    }

    @Test fun theHeroCopyIsOnePhraseAndTheSublineIsTheConstant() {
        show(ui(listOf(arc("a", "Offer")), world(listOf(sit("a", "WORK")))))
        compose.onNodeWithContentDescription("Your digital life, in motion. ${DioLookCopy.SUBLINE}").assertIsDisplayed()
    }

    @Config(sdk = [34], qualifiers = "w360dp-h740dp-xxhdpi")
    @Test fun at360dpAndLargeFontTheStageStacksAndStillShowsEverything() {
        val routes = ArrayList<String>()
        show(ui(listOf(arc("a", "Offer"), arc("b", "Invoice")), world(listOf(sit("a", "WORK"), sit("b", "FINANCE")), emptyList()), head = "Two things need you."), onNavigate = { routes += it }, fontScale = 1.3f)
        compose.onNodeWithContentDescription("2 active situations. 2 need your awareness.").assertExists()
        scrollToText("Work")
        compose.onNodeWithContentDescription("Work. One open situation. The oldest started 8 hours ago. Across 2 apps.").performClick()
        assertEquals(listOf(DioWorldRoutes.area("WORK")), routes)
        scrollToText("Offer")
        compose.onNodeWithText("Offer").assertIsDisplayed()
    }

    @Test fun onANormalPhoneViewAllOpensTheSituationsList() {
        val routes = ArrayList<String>()
        val arcs = List(5) { arc("n$it", "Thing $it") }
        show(ui(arcs, world(emptyList()), head = "Five things need you."), onNavigate = { routes += it })
        assertTrue(compose.onAllNodes(hasText("Thing 4")).fetchSemanticsNodes().isEmpty())      // 3 rows only, as the image
        compose.onNodeWithText(DioLookCopy.VIEW_ALL, substring = false).performClick()
        assertEquals(listOf(com.riyo.app.ui.dio.DioRoutes.SITUATIONS), routes)
    }

    @Test fun theOneScreenPageHasNoDoorsRowNoDialAndNoBannerCards() {
        show(ui(listOf(arc("a", "Offer")), world(listOf(sit("a", "WORK")))), visibility = VisibilityState.NO_ACCESS)
        compose.onNodeWithText(DioLookCopy.NOTICE_BLIND.trimEnd('.')).assertIsDisplayed()
        assertTrue(compose.onAllNodes(hasText("Riyo Centre")).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodes(hasText(DialText.FOG_ACTION)).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodes(hasContentDescription("Day dial", substring = true)).fetchSemanticsNodes().isEmpty())
    }

    /**
     * THE ONE-SCREEN PIN (owner, 19 Oct): at the default font in a 412 x 915 dp window the whole tab, with the worst case of
     * three awareness rows, four bubbles, three change cards and the honesty line, ends above the bottom orb row. The status bar
     * (24 dp) and the orb row (about 68 dp) and gesture bar (24 dp) take the rest: content must end by 915 - 116 = 799 dp, less
     * the 24 dp status bar Robolectric does not draw = 775 dp.
     */
    @Config(sdk = [34], qualifiers = "w411dp-h915dp-420dpi")
    @Test fun theWholeTabFitsOneScreenAtTheDefaultFont() {
        val areas = listOf("FINANCE", "WORK", "TRAVEL_DELIVERY", "PERSONAL")
        val sits = areas.mapIndexed { i, a -> sit("s$i", a) } + sit("a", "WORK") + sit("b", "WORK")
        val w = DioWorld(
            areas.map { DioAreaSummary(it, it.lowercase().replaceFirstChar { c -> c.uppercase() }, 1, 0, 0, 0.5f, DioCoverage.COVERED, NOW) },
            sits, emptyList(), null, emptyList(),
            List(3) { DioChange("s$it", DioChangeType.CHANGED, "Change $it", "Line $it", NOW - hour, "WORK") },
        )
        val arcs = List(3) { arc("s$it", "Thing $it") }
        show(ui(arcs, w, head = "Three things need you.", fog = listOf(DialFog(0f, 12f)), sub = "Riyo couldn't see 12:00 am to 12:00 pm."))
        compose.waitForIdle()
        compose.onNodeWithText("Thing 2").assertIsDisplayed()
        val changes = compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Changed:", substring = true))
        assertEquals(3, changes.fetchSemanticsNodes().size)
        val bottom = changes[0].getUnclippedBoundsInRoot().bottom
        assertTrue("What's Changing ends at $bottom, must be <= 775dp", bottom <= 775.dp)
        // and nothing scrolls: every block is already on screen
        compose.onNodeWithText(DioLookCopy.CHANGING).assertIsDisplayed()
        compose.onNodeWithText(DioLookCopy.AWARENESS.let { "What Riyo knows" }).assertIsDisplayed()
    }

    @Test fun theCentreStaysOneTapFromTheLeafOrb() {
        val routes = ArrayList<String>()
        show(ui(emptyList(), world(emptyList())), onNavigate = { routes += it })
        compose.onNodeWithContentDescription("Riyo Centre").performClick()
        assertEquals(listOf(Routes.CENTRE), routes)
    }

    @Test fun theStillSceneRendersWithoutMotionAndWithoutSemantics() {
        compose.setContent { RiyoTheme(dark = false) { LiveHomeScene(10f, dark = false, animate = false, style = SceneStyle.DIO) } }
        compose.waitForIdle()
        assertTrue(compose.onAllNodes(hasContentDescription("", substring = true)).fetchSemanticsNodes().isEmpty())
    }

    // The honest subline (owner 22 Oct) at the stage's narrow hero column: never a one-word last line, and the block ends above the bubbles.
    @Test fun theHonestSublineWrapsWithoutAnOrphanAndEndsBeforeTheBubbles() {
        var w by androidx.compose.runtime.mutableStateOf(340)
        var blockH = 0
        compose.setContent {
            RiyoTheme(dark = false) {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.onGloballyPositioned { blockH = it.size.height }) {
                    LookHero(androidx.compose.ui.Modifier.width(StageGeometry.heroWidth(w.toFloat()).dp), tight = true)
                }
            }
        }
        listOf(340, 360, 380, 400, 411, 420).forEach { width ->
            w = width
            compose.waitForIdle()
            val layouts = ArrayList<androidx.compose.ui.text.TextLayoutResult>()
            compose.onNode(hasText(DioLookCopy.SUBLINE)).fetchSemanticsNode().config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            val lr = layouts.single()
            val last = DioLookCopy.SUBLINE.substring(lr.getLineStart(lr.lineCount - 1), lr.getLineEnd(lr.lineCount - 1)).trim()
            assertTrue("w=$width last line '$last' (${lr.lineCount} lines)", last.contains(' ') && lr.lineCount <= 4)
            val density = compose.density.density
            assertTrue("w=$width block ${blockH / density} dp vs bubble ${StageGeometry.slots(width.toFloat())[1].box.y}", blockH / density <= StageGeometry.slots(width.toFloat())[1].box.y)
        }
    }
}
