package com.riyo.app.ui.dio.dial

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.hasContentDescription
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
import com.riyo.app.ui.dio.dial.home.DioLookCopy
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
        s: DialSpec, gaps: List<LongRange> = emptyList(), visibility: VisibilityState = VisibilityState.OBSERVING, onNavigate: (String) -> Unit = {},
    ) = compose.setContent {
        RiyoTheme(dark = false) { DialHomeContent(ui(s, gaps), visibility, onNavigate) }
    }

    /** The Dio look puts the scene stage above the dial and the lists: scroll the page to a node before asserting on it. */
    private fun scrollToText(text: String) { runCatching { compose.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToNode(hasText(text)) } }
    private fun scrollToDesc(desc: String) { runCatching { compose.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToNode(androidx.compose.ui.test.hasContentDescription(desc)) } }

    private val full get() = spec(listOf(hdfc, amma, review, parcel, old), head = "Three things need you.", sub = "Three more are on their way.")

    @Test fun homeRendersTheSpecAsRowsInTheAwarenessCardAndHasNoDial() {
        show(full)
        scrollToText(DioLookCopy.AWARENESS)
        compose.onNodeWithText(DioLookCopy.AWARENESS).assertIsDisplayed()
        scrollToText("HDFC card payment")
        compose.onNodeWithText("HDFC card payment").assertIsDisplayed()
        compose.onNodeWithText("Due today, 11:59 pm").assertIsDisplayed()
        scrollToText("Amma"); compose.onNodeWithText("Amma").assertIsDisplayed()
        compose.onAllNodes(hasText(DioLookCopy.CHIP_NEEDS)).fetchSemanticsNodes().let { assertTrue(it.isNotEmpty()) }
        // the Day Dial is not on the Dio tab: no dial node, no legend, no dial headline card
        assertTrue(compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Day dial", substring = true)).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodes(hasText(DialText.SCALE_LEGEND)).fetchSemanticsNodes().isEmpty())
        // shipped builds hide the prototype chip
        assertTrue(compose.onAllNodes(hasText(DialText.PROTOTYPE_LABEL)).fetchSemanticsNodes().isEmpty())
    }

    @Test fun aRowOpensItsSituation() {
        val routes = ArrayList<String>()
        show(full, onNavigate = { routes += it })
        scrollToText("Amma")
        compose.onNodeWithText("Amma").performClick()
        assertEquals(listOf(DioWorldRoutes.situation("c:2")), routes)
    }

    private fun assertNoGapWords() {
        listOf("couldn't see", "could not see", "Fog", "fog", "Hatch", "watching since", "may be missing", "that Riyo could see", "Check notification access").forEach {
            assertTrue("no '$it' on the Dio tab", compose.onAllNodes(hasText(it, substring = true)).fetchSemanticsNodes().isEmpty())
            assertTrue("no '$it' in spoken text", compose.onAllNodes(hasContentDescription(it, substring = true)).fetchSemanticsNodes().isEmpty())
        }
    }

    @Test fun shortGapChangesNothing_noChipNoSentenceNoBannerNoAction() {
        // A 5 minute gap is below 10 minutes: not in the counted gaps the model hands over, and nothing here words it either.
        show(spec(listOf(hdfc), fog = listOf(DialFog(5.2f, 5.3f)), head = "One thing needs you.", sub = "Riyo couldn't see 5:12 to 5:18 am."))
        assertNoGapWords()
    }

    @Test fun openGapTodayHoldsBackTheCalmClaim_andShowsTheConservativeCount_withNoSentence() {
        val routes = ArrayList<String>()
        val fogged = spec(emptyList(), fog = listOf(DialFog(8.48f, 21f)), sub = "Riyo couldn't see 8:28 am to 9:00 pm.")
        show(fogged, gaps = listOf((NOW - 3_600_000L)..NOW), onNavigate = { routes += it })
        assertTrue(compose.onAllNodes(hasText(DialText.EMPTY_HEADLINE)).fetchSemanticsNodes().isEmpty())
        assertTrue("never the calm words", compose.onAllNodes(hasContentDescription("${DioLookCopy.NOTHING}.")).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithContentDescription("0 active situations.").assertIsDisplayed()
        compose.onNodeWithText("0").assertIsDisplayed()
        assertNoGapWords()
        assertTrue(routes.isEmpty())
    }

    @Config(sdk = [34], qualifiers = "w393dp-h700dp-xxhdpi")
    @Test fun onAShortWindowThereIsNoFogCardAndNoAccessActionForAPastGap() {
        show(spec(emptyList(), fog = listOf(DialFog(8.48f, 21f))), gaps = listOf((NOW - 3_600_000L)..NOW))
        assertNoGapWords()
    }

    @Test fun closedTenMinuteGap_withinTheDay_holdsBackNothingNeedsYou() {
        show(spec(emptyList()), gaps = listOf((NOW - 2 * 3_600_000L)..(NOW - 2 * 3_600_000L + 10 * 60_000L)))
        assertTrue(compose.onAllNodes(hasContentDescription("${DioLookCopy.NOTHING}.")).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithContentDescription("0 active situations.").assertIsDisplayed()
    }

    @Test fun holdBackExpires_after24hPlus1ms_andTheCalmClaimReturns() {
        val end = NOW - 24 * 3_600_000L - 1
        show(spec(emptyList()), gaps = listOf((end - 10 * 60_000L)..end))
        compose.onNodeWithContentDescription("${DioLookCopy.NOTHING}.").assertIsDisplayed()
    }

    @Test fun holdBackStillHolds_atExactly24h() {
        val end = NOW - 24 * 3_600_000L
        show(spec(emptyList()), gaps = listOf((end - 10 * 60_000L)..end))
        compose.onNodeWithContentDescription("0 active situations.").assertIsDisplayed()
    }

    @Test fun infoSheetOpensWithTheFourPoints() {
        show(full)
        compose.onNodeWithText(DialText.INFO_LABEL).performClick()
        compose.onNodeWithText(DialText.INFO_TITLE).assertIsDisplayed()
        DioLookCopy.HOW_POINTS.forEach { (head, _) -> compose.onNodeWithText(head).assertExists() }
    }

    @Test fun nothingOpenAndFullyObservedMaySaySo() {
        show(spec(emptyList()))
        compose.onNodeWithContentDescription("${DioLookCopy.NOTHING}.").assertIsDisplayed()
    }

    @Test fun emptyWhileNotObservingIsNeverCalm_andAsksForAccess() {
        show(spec(emptyList()), visibility = VisibilityState.NO_ACCESS)
        assertTrue(compose.onAllNodes(hasContentDescription("${DioLookCopy.NOTHING}.")).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithContentDescription("0 active situations.").assertIsDisplayed()
        compose.onNodeWithText("Riyo needs notification access").assertIsDisplayed()
        assertNoGapWords()
    }

    @Test fun unknownVisibility_isNeverCalm_andAsksForNothing() {
        show(spec(emptyList()), visibility = VisibilityState.UNKNOWN)
        compose.onNodeWithContentDescription("0 active situations.").assertIsDisplayed()
        assertTrue(compose.onAllNodes(hasText("Riyo needs", substring = true)).fetchSemanticsNodes().isEmpty())
    }

    @Test fun theDoorsLiveInTheOverflowMenuAndStayReachable() {
        val routes = ArrayList<String>()
        show(full, onNavigate = { routes += it })
        listOf("Areas" to com.riyo.app.ui.dio.freeze.screens.world.DioAreasRoutes.AREAS, "Apps" to DioWorldRoutes.APPS, "Archive" to DioWorldRoutes.ARCHIVE,
            "Search" to DioWorldRoutes.SEARCH, "Changes since you last looked" to DioWorldRoutes.away(null), "Dio Centre" to com.riyo.app.ui.dio.centre.CentreRoutes.HOME).forEach { (label, route) ->
            compose.onNodeWithContentDescription("More Dio options").performClick()
            compose.onAllNodes(hasText(label)).onLast().performClick()          // the last match is the menu item (the Dio Centre pill has the same text)
            assertEquals(route, routes.last())
        }
        // and the old row of doors is gone from the page
        assertTrue(compose.onAllNodes(hasText("Changes since you last looked")).fetchSemanticsNodes().isEmpty())
    }

    @Config(sdk = [34], qualifiers = "w393dp-h700dp-xxhdpi")
    @Test fun settledOpensOnRequest() {
        show(full)
        compose.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToNode(hasText(DioLookCopy.QUIETLY_HANDLED))
        assertTrue(compose.onAllNodes(hasText("Cab to the airport")).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText(DioLookCopy.QUIETLY_HANDLED).performClick()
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

    @Config(sdk = [34], qualifiers = "w393dp-h700dp-xxhdpi")
    @Test fun c2_settledGroupIsAChevronButtonWithAState() {
        show(full)
        compose.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToNode(hasText(DioLookCopy.QUIETLY_HANDLED))
        val node = compose.onNodeWithText(DioLookCopy.QUIETLY_HANDLED, useUnmergedTree = false)
        node.assertIsDisplayed()
        fun state() = compose.onNode(hasText(DioLookCopy.QUIETLY_HANDLED)).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
        assertEquals("Collapsed", state())
        val bounds = compose.onNode(hasText(DioLookCopy.QUIETLY_HANDLED)).getUnclippedBoundsInRoot()
        assertTrue("48dp target", (bounds.bottom - bounds.top) >= 48.dp)
        compose.onNodeWithText(DioLookCopy.QUIETLY_HANDLED).performClick()
        assertEquals("Expanded", state())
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

    @Test fun c3_samplesRowInSettingsOpensTheGallery() {
        val routes = ArrayList<String>()
        compose.setContent { RiyoTheme(dark = false) { com.riyo.app.ui.dio.freeze.screens.apps.DioSettingsContent(go = { routes += it }, back = {}) } }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Dial samples (prototype)"))
        compose.onNodeWithText("Dial samples (prototype)").performClick()
        assertEquals(listOf(com.riyo.app.ui.dio.freeze.DioFreezeRoutes.GALLERY), routes)
    }

    // c42 (0.56.1: the Dio header carries the Riyo glyph to the Centre) moved with the approved look: the leaf orb is the one tap to
    // the Centre (DioLookUiTest.theCentreStaysOneTapFromTheLeafOrb).

    // ---- 0.56.1 P2-b: a vertical swipe that starts on the dial scrolls the page and selects nothing.
    // The dial left the Dio tab with the approved look but stays in the detail screens and the gallery, so the gesture is proved on DayDial itself.
    @Test fun p2b_verticalSwipeStartingOnTheDialScrollsThePageAndDoesNotSelect() {
        val picked = ArrayList<String?>()
        val state = androidx.compose.foundation.ScrollState(0)
        compose.setContent {
            RiyoTheme(dark = false) {
                androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.height(400.dp).then(androidx.compose.ui.Modifier.verticalScroll(state))) {
                    DayDial(full, null, { picked += it }, "the day dial", androidx.compose.ui.Modifier.height(300.dp))
                    androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.height(900.dp))
                }
            }
        }
        compose.onNode(androidx.compose.ui.test.hasContentDescription("the day dial")).performTouchInput {
            swipe(Offset(width / 2f, height * 0.8f), Offset(width / 2f, height * 0.1f), durationMillis = 300)
        }
        compose.waitForIdle()
        assertEquals("a swipe is not a tap", emptyList<String?>(), picked)
        assertTrue("the page scrolled (${state.value})", state.value > 0)
    }

    // ---- 0.57.2 A18 (replaces 0.56.1 P2-c): two gaps and since-when are never worded, not even in the spoken description.
    @Test fun p2c_twoGaps_andSinceWhen_areNeverWordedOrSpoken_atLargeFont() {
        val sub = "Riyo couldn't see 5:13 to 6:55 am and 9:02 to 10:40 am. Riyo has been watching since 5:13 am."
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale = 1.3f)) {
                RiyoTheme(dark = false) { DialHomeContent(ui(spec(listOf(hdfc), fog = listOf(DialFog(5.2f, 6.9f), DialFog(9f, 10.6f)), head = "One thing needs you.", sub = sub)), VisibilityState.OBSERVING, {}) }
            }
        }
        compose.onNodeWithContentDescription(sub).assertDoesNotExist()
        assertNoGapWords()
        compose.onNodeWithContentDescription("1 active situation. 1 needs your awareness.").assertExists()
    }

    @Test fun p2a_prototypeChipsAreHiddenUnlessAskedFor() {
        com.riyo.app.ui.dio.PrototypeMarkers.shownByDefault = false
        show(full)
        compose.onAllNodesWithText(DialText.PROTOTYPE_LABEL).assertCountEquals(0)
    }
}
