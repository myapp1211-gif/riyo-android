package com.riyo.app.ui.dio.dial

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.dial.DialArc
import com.riyo.app.domain.engine.dio.dial.DialBand
import com.riyo.app.domain.engine.dio.dial.DialFog
import com.riyo.app.domain.engine.dio.dial.DialMoment
import com.riyo.app.domain.engine.dio.dial.DialSpec
import com.riyo.app.domain.engine.dio.dial.DialTone
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.domain.engine.dio.world.DioSituation
import com.riyo.app.domain.engine.dio.world.DioSituationType
import com.riyo.app.domain.engine.dio.world.DioStage
import com.riyo.app.ui.Routes
import com.riyo.app.ui.dio.dial.detail.DialSituationContent
import com.riyo.app.ui.dio.dial.home.DialHomeContent
import com.riyo.app.ui.dio.dial.home.DialHomeUi
import com.riyo.app.ui.dio.dial.home.DialText
import com.riyo.app.ui.dio.freeze.DioTone
import com.riyo.app.ui.dio.freeze.screens.detail.DetailAction
import com.riyo.app.ui.dio.freeze.screens.detail.DetailFact
import com.riyo.app.ui.dio.freeze.screens.detail.SituationDetailScreenModel
import com.riyo.app.ui.dio.freeze.screens.detail.SituationDetailState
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class DialScreensUiTest {
    @org.junit.Before fun showPrototypeChips() { com.riyo.app.ui.dio.PrototypeMarkers.shownByDefault = true }   // these tests check the chips
    @org.junit.After fun hidePrototypeChips() { com.riyo.app.ui.dio.PrototypeMarkers.shownByDefault = false }
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun arc(id: String, band: DialBand, title: String, status: String, tone: DialTone = DialTone.AMBER) = DialArc(
        id = id, title = title, band = band, lane = 0, fromHour = 9.03f, continuesFromYesterday = false, toHour = 14.67f, dueHour = null,
        moments = listOf(DialMoment(9.03f, "Statement ready")), aheadMoments = emptyList(), statusLine = status, tone = tone, partiallyObserved = false,
    )

    private val hdfc = arc("d:1", DialBand.NEEDS_YOU, "HDFC card payment", "Due today, 11:59 pm")
    private val amma = arc("c:2", DialBand.NEEDS_YOU, "Amma", "Appears to be trying to reach you", DialTone.CORAL)
    private val review = arc("e:3", DialBand.NEEDS_YOU, "Design review", "Moved twice, now 4:30 pm", DialTone.TEAL)
    private val parcel = arc("e:4", DialBand.ON_ITS_WAY, "Parcel from the shop", "Out for delivery", DialTone.SAND)
    private val old = arc("e:5", DialBand.SETTLED, "Cab to the airport", "Ride ended")

    private fun spec(arcs: List<DialArc>, fog: List<DialFog> = emptyList(), head: String = "", sub: String = "") =
        DialSpec(0L, 14.67f, null, fog, arcs, head, sub)

    private fun ui(s: DialSpec, gaps: List<LongRange> = emptyList()) = DialHomeUi(
        DioWorldUi(loaded = true, zone = ZoneId.of("UTC"), now = NOW,
            world = com.riyo.app.domain.engine.dio.world.DioWorld(emptyList(), emptyList(), emptyList(), null, gaps)), s)

    private val NOW = 1_760_000_000_000L

    private fun show(
        s: DialSpec, gaps: List<LongRange> = emptyList(), visibility: VisibilityState = VisibilityState.OBSERVING, selected: String? = null,
        onSelect: (String?) -> Unit = {}, onNavigate: (String) -> Unit = {},
    ) = compose.setContent {
        RiyoTheme(dark = false) { DialHomeContent(ui(s, gaps), visibility, selected, onSelect, onNavigate) }
    }

    private val full get() = spec(listOf(hdfc, amma, review, parcel, old), head = "Three things need you.", sub = "Three more are on their way.")

    @Test fun homeRendersTheSpecAsRows() {
        show(full)
        compose.onNodeWithText("Three things need you.").assertIsDisplayed()
        compose.onNodeWithText("Three more are on their way.").assertIsDisplayed()
        compose.onNodeWithText("HDFC card payment").assertIsDisplayed()
        compose.onNodeWithText("Due today, 11:59 pm").assertIsDisplayed()
        compose.onNodeWithText("Amma").assertIsDisplayed()
        compose.onNodeWithText(DialText.SCALE_LEGEND).assertIsDisplayed()
        compose.onNodeWithText(DialText.PROTOTYPE_LABEL).assertIsDisplayed()
    }

    @Test fun rowTapSelectsAndStateSelectsTheRow() {
        var selected by mutableStateOf<String?>(null)
        val picked = ArrayList<String?>()
        compose.setContent {
            RiyoTheme(dark = false) { DialHomeContent(ui(full), VisibilityState.OBSERVING, selected, { picked += it; selected = it }, {}) }
        }
        compose.onNodeWithText("Amma").performClick()
        assertEquals(listOf<String?>("c:2"), picked)
        compose.onNodeWithText(DialText.detailLine(amma), substring = true).assertIsDisplayed()
        // an arc tapped on the dial arrives as plain state: the other row opens, the first closes
        compose.runOnIdle { selected = "d:1" }
        compose.onNodeWithText(DialText.detailLine(hdfc), substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription(DialText.rowDescription(hdfc, true)).assertIsSelected()
        compose.onNodeWithContentDescription(DialText.rowDescription(amma, false)).assertIsNotSelected()
        // tapping the selected row again clears it
        compose.onNodeWithContentDescription(DialText.rowDescription(hdfc, true)).performClick()
        assertEquals(null, picked.last())
    }

    @Test fun openDetailsGoesToTheSituationRoute() {
        val routes = ArrayList<String>()
        show(full, selected = "d:1", onNavigate = { routes += it })
        compose.onNodeWithContentDescription("Open details of HDFC card payment").performClick()
        assertEquals(listOf(DialRoutes.situation("d:1")), routes)
    }

    @Test fun nothingOpenAndFullyObservedMaySaySo() {
        show(spec(emptyList()))
        compose.onNodeWithText(DialText.EMPTY_HEADLINE).assertIsDisplayed()
        compose.onNodeWithText(DialText.EMPTY_SUBLINE).assertIsDisplayed()
    }

    @Test fun emptyWhileNotObservingIsNeverCalm() {
        show(spec(emptyList()), visibility = VisibilityState.NO_ACCESS)
        assertTrue(compose.onAllNodes(hasText(DialText.EMPTY_HEADLINE)).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText(DialText.FOG_HEADLINE).assertIsDisplayed()
    }

    @Test fun shortGapIsFogWithALegendAndNoBannerOrAction() {
        show(spec(listOf(hdfc), fog = listOf(DialFog(5.2f, 5.3f)), head = "One thing needs you."), gaps = listOf((NOW - 3_600_000L)..(NOW - 3_600_000L + 5 * 60_000L)))
        compose.onNodeWithText(DialText.FOG_LEGEND).assertIsDisplayed()
        assertTrue(compose.onAllNodes(hasText(DialText.FOG_ACTION)).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodes(hasText(DialText.FOG_EXPLAIN)).fetchSemanticsNodes().isEmpty())
    }

    @Test fun fogStateShowsHatchLegendAndAccessActionNeverCalm() {
        val routes = ArrayList<String>()
        val fogged = spec(emptyList(), fog = listOf(DialFog(8.48f, 21f)))
        show(fogged, gaps = listOf((NOW - 3_600_000L)..NOW), onNavigate = { routes += it })
        assertTrue(compose.onAllNodes(hasText(DialText.EMPTY_HEADLINE)).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText(DialText.FOG_HEADLINE).assertIsDisplayed()
        compose.onNodeWithText(DialText.FOG_LEGEND).assertIsDisplayed()
        compose.onNodeWithText(DialText.FOG_ACTION).performClick()
        assertEquals(listOf(Routes.ACCESS), routes)
    }

    @Test fun infoSheetOpensWithTheSixPoints() {
        show(full)
        compose.onNodeWithText(DialText.INFO_LABEL).performClick()
        compose.onNodeWithText(DialText.INFO_TITLE).assertIsDisplayed()
        compose.onNodeWithText("The dial is a day.").assertIsDisplayed()
        DialText.READ_POINTS.forEach { (head, _) -> compose.onNodeWithText(head).assertExists() }
    }

    @Test fun entriesNavigateToTheExistingRoutes() {
        val routes = ArrayList<String>()
        show(full, onNavigate = { routes += it })
        val list = compose.onNode(hasScrollAction())
        listOf("Areas" to com.riyo.app.ui.dio.freeze.screens.world.DioAreasRoutes.AREAS, "Apps" to DioWorldRoutes.APPS, "Archive" to DioWorldRoutes.ARCHIVE, "Search" to DioWorldRoutes.SEARCH,
            "Changes since you last looked" to DioWorldRoutes.away(null)).forEach { (label, route) ->
            list.performScrollToNode(hasText(label))
            compose.onNodeWithText(label).performClick()
            assertEquals(route, routes.last())
        }
    }

    @Test fun settledOpensOnRequest() {
        show(full)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Settled today · 1"))
        assertTrue(compose.onAllNodes(hasText("Cab to the airport")).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("Settled today · 1").performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Cab to the airport"))
        compose.onNodeWithText("Cab to the airport").assertExists()
    }

    // ------------------------------------------------------------------ detail

    private fun model(unknown: Boolean = false): SituationDetailScreenModel {
        val sit = DioSituation(
            "d:1", "HDFC card payment", DioSituationType.BILL, "FINANCE", "ACTIVE", DioGrammar.NEEDS_ME, "Due today, 11:59 pm", null,
            listOf("HDFC Bank"), 2, 0L, 0L, null, null, 1f, DioCoverage.COVERED, emptyList(), emptyList(),
        )
        return SituationDetailScreenModel(
            id = "d:1", type = DioSituationType.BILL, areaId = "FINANCE", grammar = DioGrammar.NEEDS_ME, unknown = unknown, prototypeMarked = true,
            pill = "Needs me", pillTone = DioTone.NEEDS, title = "HDFC card payment", statusLine = "Due today, 11:59 pm", next = null,
            stages = listOf(DioStage("Statement ready", true, false, 1L), DioStage("Due", false, true, null)), interpretation = null, callout = null,
            sources = listOf("HDFC Bank"), sourcePackages = emptyMap(), facts = listOf(DetailFact("Evidence", "2 notifications")),
            coverage = DioCoverage.COVERED,
            actions = listOf(DetailAction.OpenSource("Open HDFC Bank", "k", "com.bank"), DetailAction.Handled("Handled", 7L)),
            unknownOpenSource = null, omitted = emptyList(), evidenceCount = 2, updatedAt = 0L, situation = sit,
        )
    }

    @Test fun detailComposesWithDialHeroStoryAndActions() {
        val actions = ArrayList<DetailAction>()
        compose.setContent {
            RiyoTheme(dark = false) {
                DialSituationContent(
                    SituationDetailState.Ready(model(), 0L, ZoneId.of("UTC"), false), spec(listOf(hdfc)), opened = null, onBack = {}, onAction = { actions += it },
                )
            }
        }
        compose.onNodeWithText("HDFC card payment").assertIsDisplayed()
        compose.onNodeWithText("Due today, 11:59 pm").assertIsDisplayed()
        compose.onNodeWithText(DialText.PROTOTYPE_LABEL).assertIsDisplayed()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Open HDFC Bank"))
        compose.onNodeWithText("Open HDFC Bank").performClick()
        compose.onNodeWithText("Handled").performClick()
        assertEquals(2, actions.size)
        assertTrue(actions[0] is DetailAction.OpenSource && actions[1] is DetailAction.Handled)
    }

    @Test fun detailNotFoundAndLoadingCompose() {
        var state by mutableStateOf<SituationDetailState>(SituationDetailState.NotFound("x"))
        compose.setContent { RiyoTheme(dark = false) { DialSituationContent(state, DialSpec.EMPTY, null, {}, {}) } }
        compose.onNodeWithText("Riyo no longer has this").assertIsDisplayed()
        compose.runOnIdle { state = SituationDetailState.Loading }
        compose.onNodeWithContentDescription("Back").assertIsDisplayed()
    }

    // ------------------------------------------------------------------ fix wave 1

    @Test fun c2_settledGroupIsAChevronButtonWithAState() {
        show(full)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Settled today · 1"))
        val node = compose.onNodeWithText("Settled today · 1", useUnmergedTree = false)
        node.assertIsDisplayed()
        fun state() = compose.onNode(hasText("Settled today · 1")).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
        assertEquals("Collapsed", state())
        val bounds = compose.onNode(hasText("Settled today · 1")).getUnclippedBoundsInRoot()
        assertTrue("48dp target", (bounds.bottom - bounds.top) >= 48.dp)
        compose.onNodeWithText("Settled today · 1").performClick()
        assertEquals("Expanded", state())
    }

    @Test fun c5_arcSelectedFromTheDialScrollsItsRowIntoView() {
        val many = List(14) { arc("n$it", DialBand.NEEDS_YOU, "Thing number $it", "Status $it") }
        var selected by mutableStateOf<String?>(null)
        compose.setContent {
            RiyoTheme(dark = false) {
                DialHomeContent(ui(spec(many, head = "Fourteen things need you.")), VisibilityState.OBSERVING, selected, { selected = it }, {},
                    modifier = androidx.compose.ui.Modifier.height(640.dp))
            }
        }
        assertTrue(compose.onAllNodes(hasText("Thing number 13")).fetchSemanticsNodes().isEmpty())     // below the fold: not even composed
        compose.runOnIdle { selected = "n13" }
        compose.waitForIdle()
        compose.onNodeWithContentDescription(DialText.rowDescription(many[13], true)).assertIsDisplayed()
    }

    @Test fun c5_tapOnTheDialsEmptySpaceClearsTheSelection() {
        val picked = ArrayList<String?>()
        show(full, selected = "d:1", onSelect = { picked += it })
        compose.onNode(androidx.compose.ui.test.hasContentDescription(DialText.describe(full))).performTouchInput { click(Offset(3f, 3f)) }
        assertEquals(listOf<String?>(null), picked)
    }

    @Test fun c4_detailLabelsWrapOnWordsAtLargeFontScale() {
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale = 1.6f)) {
                RiyoTheme(dark = false) {
                    DialSituationContent(
                        SituationDetailState.Ready(model().copy(facts = listOf(DetailFact("Confidence", "Riyo recognised this"))), 0L, ZoneId.of("UTC"), false),
                        spec(listOf(hdfc)), null, {}, {},
                    )
                }
            }
        }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Confidence"))
        val layouts = ArrayList<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNodeWithText("Confidence").fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        assertEquals("the label stays on one line, never 'Confidenc / e'", 1, layouts.single().lineCount)
    }

    @Test fun c6_markerAlignsToTheGutter() {
        compose.setContent {
            RiyoTheme(dark = false) {
                DialSituationContent(SituationDetailState.Ready(model(), 0L, ZoneId.of("UTC"), false), spec(listOf(hdfc)), null, {}, {})
            }
        }
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val back = compose.onNodeWithContentDescription("Back").getUnclippedBoundsInRoot()
        val marker = compose.onNode(hasText(DialText.PROTOTYPE_LABEL)).getUnclippedBoundsInRoot()
        assertEquals("left gutter", 20f, back.left.value, 0.5f)
        // the semantics node of the marker is its text, inside 8dp of its own horizontal padding
        assertEquals("right gutter", 20f, (root.right - marker.right).value - 8f, 0.5f)
    }

    @Test fun c3_stagesShowClockTimesAndNeverImplyANotificationTheyDidNotSee() {
        val zone = ZoneId.of("UTC")
        val now = java.time.ZonedDateTime.of(2026, 10, 17, 15, 0, 0, 0, zone).toInstant().toEpochMilli()
        val today = java.time.ZonedDateTime.of(2026, 10, 17, 9, 2, 0, 0, zone).toInstant().toEpochMilli()
        val earlier = java.time.ZonedDateTime.of(2026, 10, 16, 18, 30, 0, 0, zone).toInstant().toEpochMilli()
        val stages = listOf(
            DioStage("Ordered", true, false, earlier), DioStage("Shipped", true, false, today),
            DioStage("In transit", true, true, null), DioStage("Delivered", false, false, null),
        )
        compose.setContent {
            RiyoTheme(dark = false) {
                DialSituationContent(SituationDetailState.Ready(model().copy(stages = stages), now, zone, false), spec(listOf(hdfc)), null, {}, {})
            }
        }
        val said = compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Ordered, reached", substring = true)).fetchSemanticsNodes()
            .single().config.getOrNull(SemanticsProperties.ContentDescription)!!.joinToString(" ")
        assertEquals("Ordered, reached, 16 Oct, 6:30 pm. Shipped, reached, 9:02 am. In transit, now, Not seen directly. Delivered, ahead.", said)
        assertTrue(!said.contains("17 Oct"))
    }

    // ------------------------------------------------------------------ fix wave 3

    @Config(sdk = [34], qualifiers = "w411dp-h914dp-420dpi")
    @Test fun c2_headlineDialAndFirstRowAreInViewAtFontScale16OnAFoggyDay() {
        val foggy = spec(
            listOf(hdfc, amma, review, parcel),
            fog = listOf(DialFog(5.22f, 6.92f), DialFog(11f, 12.4f)),
            head = "Three things need you.",
            sub = "Three more are on their way. Riyo saw your whole day except 5:13 to 6:55 am and 11:00 am to 12:24 pm.",
        )
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale = 1.6f)) {
                RiyoTheme(dark = false) {
                    // 914dp screen minus the tab bar (about 80dp at this scale)
                    DialHomeContent(ui(foggy, listOf((NOW - 3_600_000L)..NOW)), VisibilityState.NO_ACCESS, null, {}, {}, modifier = androidx.compose.ui.Modifier.height(830.dp))
                }
            }
        }
        compose.onNodeWithText("Three things need you.").assertIsDisplayed()
        compose.onNodeWithContentDescription(DialText.describe(foggy)).assertIsDisplayed()
        compose.onNodeWithText("HDFC card payment").assertIsDisplayed()
    }

    @Config(sdk = [34], qualifiers = "w411dp-h914dp-420dpi")
    @Test fun c2_bannersAreBelowTheDialAndTheFirstGroup() {
        val foggy = spec(listOf(hdfc, amma), fog = listOf(DialFog(5.22f, 6.92f)), head = "Two things need you.")
        show(foggy, gaps = listOf((NOW - 3_600_000L)..NOW), visibility = VisibilityState.NO_ACCESS)
        val dialTop = compose.onNodeWithContentDescription(DialText.describe(foggy)).getUnclippedBoundsInRoot().top
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(DialText.FOG_ACTION))
        val bannerTop = compose.onNodeWithText(DialText.FOG_ACTION).getUnclippedBoundsInRoot().top
        assertTrue(bannerTop > dialTop)
    }

    @Test fun c4_tappingAnArcsDueDotSelectsItAndBringsItsRowIntoView() {
        val many = List(12) { i -> arc("n$i", DialBand.NEEDS_YOU, "Thing number $i", "Status $i").copy(lane = i, dueHour = if (i == 11) 20f else null) }
        val s = spec(many, head = "Twelve things need you.")
        var selected by mutableStateOf<String?>(null)
        compose.setContent {
            RiyoTheme(dark = false) {
                DialHomeContent(ui(s), VisibilityState.OBSERVING, selected, { selected = it }, {}, modifier = androidx.compose.ui.Modifier.height(640.dp))
            }
        }
        val dial = compose.onNode(androidx.compose.ui.test.hasContentDescription(DialText.describe(s)))
        val size = dial.fetchSemanticsNode().size
        val laneCount = com.riyo.app.ui.dio.dial.DialGeometry.laneCounts(s)
        val r = com.riyo.app.ui.dio.dial.DialGeometry.laneRadius(DialBand.NEEDS_YOU, 11, laneCount[0])
        val pt = com.riyo.app.ui.dio.dial.DialGeometry.pointAt(20f, r)
        val unit = size.width / 2f / com.riyo.app.ui.dio.dial.DialGeometry.EXTENT
        dial.performTouchInput { click(Offset(size.width / 2f + pt.x * unit, size.height / 2f + pt.y * unit)) }
        compose.waitForIdle()
        assertEquals("n11", selected)
        compose.onNodeWithContentDescription(DialText.rowDescription(many[11], true)).assertIsDisplayed()
    }

    @Test fun c3_samplesRowInSettingsOpensTheGallery() {
        val routes = ArrayList<String>()
        compose.setContent { RiyoTheme(dark = false) { com.riyo.app.ui.dio.freeze.screens.apps.DioSettingsContent(go = { routes += it }, back = {}) } }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Dial samples (prototype)"))
        compose.onNodeWithText("Dial samples (prototype)").performClick()
        assertEquals(listOf(com.riyo.app.ui.dio.freeze.DioFreezeRoutes.GALLERY), routes)
    }

    @Test fun c42_headerCarriesTheRiyoGlyphToTheCentre() {
        val routes = ArrayList<String>()
        show(full, onNavigate = { routes += it })
        compose.onNodeWithContentDescription("Riyo Centre").performClick()
        assertEquals(listOf(Routes.CENTRE), routes)
    }

    // ---- 0.56.1 P2-b: a vertical swipe that starts on the dial scrolls the page and selects nothing
    @Test fun p2b_verticalSwipeStartingOnTheDialScrollsThePageAndDoesNotSelect() {
        val picked = ArrayList<String?>()
        show(full, onSelect = { picked += it })
        val before = compose.onNodeWithText(DialText.SCALE_LEGEND).getUnclippedBoundsInRoot().top
        compose.onNode(androidx.compose.ui.test.hasContentDescription(DialText.describe(full))).performTouchInput {
            swipe(Offset(width / 2f, height * 0.8f), Offset(width / 2f, height * 0.1f), durationMillis = 300)
        }
        compose.waitForIdle()
        assertEquals("a swipe is not a tap", emptyList<String?>(), picked)
        val moved = compose.onAllNodesWithText(DialText.SCALE_LEGEND).fetchSemanticsNodes().isEmpty() ||
            compose.onNodeWithText(DialText.SCALE_LEGEND).getUnclippedBoundsInRoot().top < before
        assertTrue("the page scrolled", moved)
    }

    // ---- 0.56.1 P2-c: the dial subline with two gaps is never cut, even at 1.3x font
    @Test fun p2c_sublineWithTwoGapsIsNotTruncatedAtLargeFont() {
        val sub = "Riyo couldn't see 5:13 to 6:55 am and 9:02 to 10:40 am. Riyo has been watching since 5:13 am. Three more are on their way."
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale = 1.3f)) {
                RiyoTheme(dark = false) { DialHomeContent(ui(spec(listOf(hdfc), head = "One thing needs you.", sub = sub)), VisibilityState.OBSERVING, null, {}, {}) }
            }
        }
        val layouts = ArrayList<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNodeWithText(sub).fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        val lr = layouts.single()
        assertTrue("whole sentence shown, no ellipsis: overflow=${lr.hasVisualOverflow} maxLines=${lr.layoutInput.maxLines} lines=${lr.lineCount}", lr.layoutInput.overflow != androidx.compose.ui.text.style.TextOverflow.Ellipsis && lr.layoutInput.maxLines == Int.MAX_VALUE)
        compose.onNodeWithText(sub).assertIsDisplayed()
    }

    @Test fun p2a_prototypeChipsAreHiddenUnlessAskedFor() {
        com.riyo.app.ui.dio.PrototypeMarkers.shownByDefault = false
        show(full)
        compose.onAllNodesWithText(DialText.PROTOTYPE_LABEL).assertCountEquals(0)
    }
}
