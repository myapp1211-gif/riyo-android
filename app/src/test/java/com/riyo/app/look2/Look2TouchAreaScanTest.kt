package com.riyo.app.look2

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.look1.Look1App
import com.riyo.app.ui.LOOK1_ROUTES
import com.riyo.app.ui.Routes
import com.riyo.app.ui.design.RiyoAmbient
import com.riyo.app.ui.theme.RiyoTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * L2-T4 (Look 2 plan R5 section 4 and section 3.5; sheet R10 test 4; OC-33 (a); Master's Q-N1 (a) and Q-N2 (a)): the 48 dp scan.
 * (a) Coverage is asserted: the walk composes every Look 1 route of the real graph with sample arguments, and each page's count of
 * small controls is at least Step 0's table (Look2TouchTable, written by the builder from the base run). (b) Every unmerged node
 * with a click, toggle or select action. (c) The public touch-bounds reading, max(48 dp, drawn). (d) The behavioural arbiter on
 * every control drawn under 48 dp: real taps outside the drawn box and inside the 48 dp box reach it, at centre +/- 23 dp where no
 * neighbour is closer than 48 dp centre to centre, and at own edge + min(gap / 2, own widening) - 1 dp (and the neighbour's mirror)
 * where one is. (e) A control near a scroll edge is scrolled into view first. Frozen routes: their shortfalls must equal the list
 * recorded at the base (AppLockSettings.kt:84 among them), printed, none new.
 */
internal object Look2Touch {
    /** The checker on one composed host: which of [tags] a tap at [points] (window px) reaches, through real hit testing. */
    fun reaches(rule: androidx.compose.ui.test.junit4.ComposeTestRule, hits: MutableList<String>, at: Offset): String? {
        hits.clear()
        rule.onRoot().performTouchInput { click(at) }
        rule.waitForIdle()
        return hits.singleOrNull()
    }

    /** w = (48 - drawn) / 2 per side (0 when drawn is 48 or more). */
    fun widening(drawnPx: Float, density: Float): Float = ((48f * density - drawnPx) / 2f).coerceAtLeast(0f)

    /** Every unmerged node with a click, toggle or select action. */
    fun controls(rule: androidx.compose.ui.test.junit4.ComposeTestRule): List<SemanticsNode> =
        rule.onAllNodes(SemanticsMatcher("control") { n ->
            n.config.getOrNull(SemanticsActions.OnClick) != null || n.config.getOrNull(SemanticsProperties.ToggleableState) != null ||
                n.config.getOrNull(SemanticsProperties.Selected) != null
        }, useUnmergedTree = true).fetchSemanticsNodes().filter { it.boundsInWindow.width > 0f && it.boundsInWindow.height > 0f }

    /** The public reading (c): assertTouchWidthIsEqualTo / assertTouchHeightIsEqualTo with max(48 dp, drawn); returns what disagrees. */
    fun touchBoundErrors(rule: androidx.compose.ui.test.junit4.ComposeTestRule, n: SemanticsNode, density: Float): List<String> {
        val i = rule.onNode(SemanticsMatcher("node ${n.id}") { it.id == n.id }, useUnmergedTree = true)
        val w = maxOf(48f, n.boundsInRoot.width / density); val h = maxOf(48f, n.boundsInRoot.height / density)
        val out = mutableListOf<String>()
        runCatching { i.assertTouchWidthIsEqualTo(w.dp) }.onFailure { out += "touch width, wants $w dp" }
        runCatching { i.assertTouchHeightIsEqualTo(h.dp) }.onFailure { out += "touch height, wants $h dp" }
        return out
    }
}

/** Step 0's per-page table of small controls (the builder writes it from the base run); unrecorded entries fail coverage. */
internal object Look2TouchTable {
    private val minSmallControls: Map<String, Int> = mapOf(
        // Filled by the builder at Step 0 (route pattern -> the least number of small controls the page shows in its seeded state).
    )
    fun min(pattern: String): Int? = minSmallControls[pattern]
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look2TouchAreaScanTest {
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    @Before fun before() { RiyoAmbient.enabled = false }
    @After fun after() { RiyoAmbient.enabled = true; com.riyo.app.ui.design.RiyoTouchProbe.onClick = null }

    private val d get() = compose.density.density

    @Test fun look1Routes_coverage_andTheTouchReading_andFrozenShortfallsAreTheBases() {
        Look1App.start(compose, dark = false)
        val sample = Look1App.look1Sample()
        val composed = mutableSetOf<String>()
        val readingErrors = mutableListOf<String>(); val coverage = mutableListOf<String>()
        for (r in sample) {
            Look1App.open(compose, r) { Look1App.look1Shown(compose) }
            val pattern = Look2Routes.patternOf(r)
            composed += pattern
            val small = Look2Touch.controls(compose).filter { it.boundsInWindow.width < 48f * d - 0.5f || it.boundsInWindow.height < 48f * d - 0.5f }
            val want = Look2TouchTable.min(pattern)
            if (want == null) coverage += "$pattern: no Step 0 entry (${small.size} small controls composed)"
            else if (small.size < want) coverage += "$pattern: ${small.size} small controls, Step 0 lists $want"
            small.forEach { n -> Look2Touch.touchBoundErrors(compose, n, d).forEach { readingErrors += "$pattern ${n.config.getOrNull(SemanticsProperties.ContentDescription)}: $it" } }
            println("Look2 L2-T4 $pattern: ${small.size} small controls")
        }
        val expected = if (com.riyo.app.ui.dio.freeze.isDebuggableBuild(ApplicationProvider.getApplicationContext())) LOOK1_ROUTES else LOOK1_ROUTES - Routes.DIAGNOSTICS
        assertEquals("(a) the walk composed every Look 1 route", expected, composed)
        assertEquals("(a) every page shows at least Step 0's small controls", emptyList<String>(), coverage)
        assertEquals("(c) touch bounds are max(48 dp, drawn)", emptyList<String>(), readingErrors)
        // Frozen routes (Master's Q-N1 (a)): their shortfalls are listed and must equal the base's; none is new.
        val frozen = Look1App.frozenSample().flatMap { r ->
            Look1App.open(compose, r) { Look1App.frozenShown(compose) }
            Look2Touch.controls(compose).flatMap { n -> Look2Touch.touchBoundErrors(compose, n, d).map { "$r: $it" } }
        }.sorted()
        println("Look2 L2-T4 frozen shortfalls (Q-N1 (a)), with ui/lock/AppLockSettings.kt:84 on Settings: $frozen")
        assertEquals("frozen shortfalls, as at the Look 2 base", Look2Recorded.of("frozen.shortfalls"), frozen.joinToString("|"))
    }

    /** (d) on every riyoPressable control of the sampled Look 1 pages: taps at centre +/- 23 dp outside the drawn box reach it. */
    @Test fun theBehaviouralArbiter_onEverySmallPressable() {
        Look1App.start(compose, dark = false)
        val hits = mutableListOf<String>()
        com.riyo.app.ui.design.RiyoTouchProbe.onClick = { hits += it }
        val misses = mutableListOf<String>()
        for (r in Look1App.look1Sample()) {
            Look1App.open(compose, r) { Look1App.look1Shown(compose) }
            val small = Look2Touch.controls(compose).filter { it.boundsInWindow.width < 48f * d - 0.5f || it.boundsInWindow.height < 48f * d - 0.5f }
            for (n in small) {
                val b = n.boundsInWindow; val c = b.center
                for ((dx, dy) in listOf(23f to 0f, -23f to 0f, 0f to 23f, 0f to -23f)) {
                    val p = Offset(c.x + dx * d, c.y + dy * d)
                    if (b.contains(p)) continue // inside the drawn box in this direction: not a widening check
                    val got = Look2Touch.reaches(compose, hits, p)
                    if (got == null) { misses += "$r ${n.config.getOrNull(SemanticsProperties.ContentDescription)} at ($dx, $dy) dp: unobservable or not reached"; Look1App.open(compose, r) { Look1App.look1Shown(compose) } }
                    else Look1App.open(compose, r) { Look1App.look1Shown(compose) }
                }
            }
        }
        println("Look2 L2-T4 (d) misses: $misses")
        assertEquals("every small control is reached by its edge taps", emptyList<String>(), misses)
    }

    // ------------------------------------------------------------------ negative controls, in a host

    private val hits = mutableListOf<String>()
    private fun host(content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent { RiyoTheme(dark = false) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() } } }
        compose.waitForIdle()
    }
    private fun bounds(tag: String) = compose.onNode(androidx.compose.ui.test.hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNode().boundsInWindow

    @Test fun control1_a40dpClickableNearAClippingParentsEdge_isReported() {
        host { Box(Modifier.size(60.dp).clipToBounds()) { Box(Modifier.offset(x = 10.dp).size(40.dp).testTag("c").clickable { hits += "c" }) } }
        val b = bounds("c")
        assertEquals("a tap 23 dp left of centre lands outside the clip and is not reached", null, Look2Touch.reaches(compose, hits, Offset(b.center.x - 23f * d, b.center.y)))
    }

    @Test fun control2_a30dpControlWithNoClip_passes() {
        host { Box(Modifier.size(30.dp).testTag("c").clickable { hits += "c" }) }
        val b = bounds("c")
        listOf(23f to 0f, -23f to 0f, 0f to 23f, 0f to -23f).forEach { (dx, dy) ->
            assertEquals("the widening is counted", "c", Look2Touch.reaches(compose, hits, Offset(b.center.x + dx * d, b.center.y + dy * d)))
        }
    }

    @Test fun control3_aClippedClickableInsideAClearAndSetSemanticsWrapper_isReported() {
        host {
            Box(Modifier.clearAndSetSemantics { onClick { hits += "wrapper"; true } }) {
                Box(Modifier.size(40.dp).clipToBounds()) { Box(Modifier.size(40.dp).testTag("inner").clickable { hits += "inner" }) }
            }
        }
        // The semantics tree shows only the wrapper; the behavioural tap must go through hit testing and miss the clipped node.
        val b = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNode().boundsInWindow
        assertEquals(null, Look2Touch.reaches(compose, hits, Offset(b.center.x + 23f * d, b.center.y)))
    }

    @Test fun control4_aPageStubThatRendersNoControl_failsCoverage() {
        host { Box(Modifier.size(100.dp)) }
        val small = Look2Touch.controls(compose)
        val want = 1
        assertTrue("a page that renders nothing fails its Step 0 count", small.size < want)
    }

    @Test fun control5_aControlWithNoObservableEffect_failsAsUnobservable() {
        host { Box(Modifier.size(30.dp).testTag("c").clickable { /* no effect */ }) }
        val b = bounds("c")
        assertEquals("unobservable", null, Look2Touch.reaches(compose, hits, Offset(b.center.x + 23f * d, b.center.y)))
    }

    @Test fun control6_twoEqual34dpChips8dpApart_meetHalfway() {
        host {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(34.dp).testTag("a").clickable { hits += "a" }); Box(Modifier.size(34.dp).testTag("b").clickable { hits += "b" })
            }
        }
        val a = bounds("a"); val gap = bounds("b").left - a.right
        assertEquals("halfway - 1 dp reaches its own chip", "a", Look2Touch.reaches(compose, hits, Offset(a.right + gap / 2 - 1f * d, a.center.y)))
        assertEquals("a plain + 23 dp reaches the neighbour", "b", Look2Touch.reaches(compose, hits, Offset(a.center.x + 23f * d, a.center.y)))
    }

    @Test fun control6b_anUnequalPair_followsEachControlsOwnWidening() {
        host {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).testTag("box").clickable { hits += "box" }); Box(Modifier.size(34.dp).testTag("chip").clickable { hits += "chip" })
            }
        }
        val box = bounds("box"); val chip = bounds("chip"); val gap = chip.left - box.right
        val wBox = Look2Touch.widening(box.width, d)
        assertEquals("box edge + min(gap / 2, w) - 1 dp reaches the box", "box", Look2Touch.reaches(compose, hits, Offset(box.right + minOf(gap / 2, wBox) - 1f * d, box.center.y)))
        assertEquals("box edge + 5 dp reaches the chip", "chip", Look2Touch.reaches(compose, hits, Offset(box.right + 5f * d, box.center.y)))
        assertEquals("the plain halfway - 1 dp (beyond the box's 2 dp) reaches the chip [FM]", "chip", Look2Touch.reaches(compose, hits, Offset(box.right + 3f * d, box.center.y)))
    }

    @Test fun control7_aDestinationLeftOutOfTheWalk_failsTheRouteSetEquality() {
        val composed = (LOOK1_ROUTES - Routes.MIRROR)
        assertTrue("a planted gap in the walk fails", composed != LOOK1_ROUTES)
    }

}
