package com.riyo.app.ui.dio.dial

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.assertCountEquals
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

    private fun ui(arcs: List<DialArc>, w: DioWorld?, head: String = "", fog: List<DialFog> = emptyList()) =
        DialHomeUi(DioWorldUi(loaded = true, zone = ZoneId.of("UTC"), now = NOW, world = w), DialSpec(0L, 14.67f, null, fog, arcs, head, ""))

    private fun show(u: DialHomeUi, visibility: VisibilityState = VisibilityState.OBSERVING, onNavigate: (String) -> Unit = {}, fontScale: Float? = null) =
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides if (fontScale != null) Density(d.density, fontScale) else d) {
                RiyoTheme(dark = false) { DialHomeContent(u, visibility, null, {}, onNavigate) }
            }
        }

    private fun scrollToText(t: String) { compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(t)) }

    @Test fun orbShowsTheRealCountAndABubbleOpensItsArea() {
        val routes = ArrayList<String>()
        val arcs = listOf(arc("a", "Offer"), arc("b", "Invoice"))
        show(ui(arcs, world(listOf(sit("a", "WORK"), sit("b", "FINANCE")), emptyList()), head = "Two things need you."), onNavigate = { routes += it })
        compose.onNodeWithContentDescription("2 need you.").assertIsDisplayed()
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

    @Test fun fogKeepsTheOrbHonestAndTheDialHonestyLinesVisible() {
        show(ui(emptyList(), world(emptyList()), head = "Nothing needs you that Riyo could see.", fog = listOf(DialFog(5f, 7f))))
        compose.onNodeWithContentDescription("${DioLookCopy.NOTHING_SEEN}.").assertIsDisplayed()
        scrollToText("Nothing needs you that Riyo could see.")
        compose.onNodeWithText("Nothing needs you that Riyo could see.").assertIsDisplayed()
        scrollToText(DialText.FOG_LEGEND)
        compose.onNodeWithText(DialText.FOG_LEGEND).assertIsDisplayed()
    }

    @Test fun viewAllExpandsTheAwarenessList() {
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
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Archive"))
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
        compose.onNodeWithContentDescription("2 need you.").assertExists()
        scrollToText("Work")
        compose.onNodeWithContentDescription("Work. One open situation. The oldest started 8 hours ago. Across 2 apps.").performClick()
        assertEquals(listOf(DioWorldRoutes.area("WORK")), routes)
        scrollToText("Offer")
        compose.onNodeWithText("Offer").assertIsDisplayed()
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
}
