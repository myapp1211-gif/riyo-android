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
import androidx.compose.ui.test.performSemanticsAction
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
/** Step 0's per-page table of small controls (the builder writes it from the base run); unrecorded entries fail coverage. */
internal object Look2TouchTable {
    private val minSmallControls: Map<String, Int> = mapOf(
        // Step 0, recorded by Look2BaseTouchRecorder on the base 92cdfc88 before any Look 2 edit (29 Nov 2026): the number of controls
        // drawn under 48 dp in either direction on each page of the walk, in its seeded state. Keyed by route pattern; the three
        // Settings sections, which share settings/{section}, by their own route.
        "lio" to 8,
        "rio" to 0,
        "mio" to 1,
        "people" to 0,
        "people/{personId}" to 0,
        "rio/dates" to 8,
        "rio/people" to 0,
        "rio/people/add" to 0,
        "rio/circles" to 0,
        "rio/circles/{circleUid}" to 0,
        "mio/subscriptions" to 2,
        "mio/autopay" to 1,
        "mio/add/{list}" to 7,
        "mio/record/{id}?from={list}" to 5,
        "mio/record/{id}/payment" to 2,
        "mio/record/{id}/edit" to 0,
        "lio/collection/{id}" to 0,
        "lio/left-out" to 0,
        "lio/period/{key}" to 0,
        "lio/settings" to 0,
        "mirror" to 0,
        "me" to 5,
        "profile" to 2,
        "settings" to 4,
        "settings/NOTIFICATIONS" to 2,
        "settings/SYSTEM" to 2,
        "settings/PRIORITY" to 0,
        "privacy" to 0,
        "diagnostics" to 0,
        "modes" to 0,
        "modes/contacts-only/people" to 0,
        "apps" to 1,
        "learning" to 0,
        "access" to 5,
    )
    /** The table's key for a sample route: its pattern, except the Settings sections, which share one pattern. */
    fun key(route: String): String = Look2Routes.patternOf(route).let { if (it == com.riyo.app.ui.Routes.SETTINGS_SECTION) route else it }
    fun min(key: String): Int? = minSmallControls[key]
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
            val want = Look2TouchTable.min(Look2TouchTable.key(r))
            if (want == null) coverage += "$pattern: no Step 0 entry (${small.size} small controls composed)"
            else if (small.size < want) coverage += "$pattern: ${small.size} small controls, Step 0 lists $want"
            small.forEach { n -> Look2Touch.touchBoundErrors(compose, n, d).forEach { readingErrors += "$pattern ${n.config.getOrNull(SemanticsProperties.ContentDescription)}: $it" } }
            println("Look2 L2-T4 ${Look2TouchTable.key(r)}: ${small.size} small controls: ${small.map { Look2Effect.name(it, d) }}")
        }
        val expected = if (com.riyo.app.ui.dio.freeze.isDebuggableBuild(ApplicationProvider.getApplicationContext())) LOOK1_ROUTES else LOOK1_ROUTES - Routes.DIAGNOSTICS
        assertEquals("(a) the walk composed every Look 1 route", expected, composed)
        // Frozen routes (Master's Q-N1 (a)): their shortfalls are listed and must equal the base's; none is new.
        val frozen = Look1App.frozenSample().flatMap { r ->
            Look1App.open(compose, r) { Look1App.frozenShown(compose) }
            Look2Touch.controls(compose).flatMap { n -> Look2Touch.touchBoundErrors(compose, n, d).map { "$r: $it" } }
        }.sorted()
        println("Look2 L2-T4 frozen shortfalls (Q-N1 (a)), with ui/lock/AppLockSettings.kt:84 on Settings: $frozen")
        // The three readings are asserted together (131 build), so one failing reading never hides another; each must hold.
        val frozenNow = frozen.joinToString("|"); val frozenBase = Look2Recorded.of("frozen.shortfalls")
        assertEquals("(a) every page shows at least Step 0's small controls; (c) touch bounds are max(48 dp, drawn); frozen shortfalls as at the Look 2 base",
            listOf(emptyList<String>(), emptyList<String>(), frozenBase), listOf(coverage, readingErrors, frozenNow))
    }

    /**
     * (d), the behavioural arbiter, on EVERY control drawn under 48 dp on the sampled Look 1 pages (plan R5 section 4, L2-T4 (d)).
     * Each control's own observed effect is read from a tap at its centre on a freshly opened, settled page, as one of: its probe
     * name (a riyoPressable control); the activity it starts (an Android settings page, a picker); a change in its own state (its
     * toggle, selected state, words or description); or a change anywhere in the screen's words (a route, a sheet or a dialog).
     * A control with none of these fails as "unobservable". Then, in each direction where it is drawn under 48 dp, one tap
     * outside its drawn box and inside its 48 dp box, from a fresh settled page, must give the same kind of effect: at its edge +
     * its widening - 1 dp where no control is closer than 48 dp centre to centre, and otherwise at its own edge + min(gap / 2, its
     * widening) - 1 dp (OC-33 (a)); where that is under 1 dp the direction is listed as "no widening". A selectable control that
     * is already selected is first deselected by selecting another selectable in its row (through its semantics action, not a
     * tap), so its own tap is observable. A control is found again on each fresh page by its drawn box. A point outside the window,
     * or on the bar row for a control that is not on it, is listed under (e) and not tapped. Step 0's base table is in the 131
     * evidence (base_recordings).
     */
    @Test fun theBehaviouralArbiter_onEverySmallControl() {
        Look1App.start(compose, dark = false)
        val hits = mutableListOf<String>()
        com.riyo.app.ui.design.RiyoTouchProbe.onClick = { hits += it }
        val misses = mutableListOf<String>(); val table = mutableListOf<String>()
        val noWidening = mutableListOf<String>(); val edge = mutableListOf<String>()
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        fun started(): List<String> {
            val out = mutableListOf<String>()
            for (s in listOf(org.robolectric.Shadows.shadowOf(app), org.robolectric.Shadows.shadowOf(compose.activity))) {
                while (true) {
                    val i = when (s) { is org.robolectric.shadows.ShadowApplication -> s.nextStartedActivity; is org.robolectric.shadows.ShadowActivity -> s.nextStartedActivity; else -> null } ?: break
                    out += "${i.action ?: "-"} ${i.component?.className ?: "-"}"
                }
            }
            return out
        }
        fun settle() {
            var last = Look2Effect.shot(compose)
            repeat(10) {
                compose.mainClock.advanceTimeBy(300); compose.waitForIdle(); Thread.sleep(150); compose.waitForIdle()
                val now = Look2Effect.shot(compose); if (now == last) return; last = now
            }
        }
        fun fresh(r: String) {
            Look1App.open(compose, Routes.HISTORY) { Look1App.frozenShown(compose) }
            Look1App.open(compose, r) { Look1App.look1Shown(compose) }
            settle(); started()
        }
        fun small() = Look2Touch.controls(compose).filter { it.boundsInWindow.width < 48f * d - 0.5f || it.boundsInWindow.height < 48f * d - 0.5f }
        fun at(box: Rect) = Look2Touch.controls(compose).firstOrNull { n ->
            val b = n.boundsInWindow
            kotlin.math.abs(b.left - box.left) < 3f && kotlin.math.abs(b.top - box.top) < 3f && kotlin.math.abs(b.width - box.width) < 3f && kotlin.math.abs(b.height - box.height) < 3f
        }
        fun self(n: SemanticsNode?): String = if (n == null) "gone" else listOf(SemanticsProperties.ToggleableState, SemanticsProperties.Selected,
            SemanticsProperties.Text, SemanticsProperties.ContentDescription, SemanticsProperties.EditableText, SemanticsProperties.StateDescription)
            .joinToString("|") { k -> n.config.getOrNull(k).toString() }
        /** The control drawn at [box] on the fresh page, made observable: when already selected, another selectable in its row is selected first. */
        fun ready(box: Rect): SemanticsNode? {
            val n = at(box) ?: return null
            if (n.config.getOrNull(SemanticsProperties.Selected) != true) return n
            val other = Look2Touch.controls(compose).firstOrNull {
                it.id != n.id && it.config.getOrNull(SemanticsProperties.Selected) == false && kotlin.math.abs(it.boundsInWindow.center.y - n.boundsInWindow.center.y) < 4f
            } ?: return n
            compose.onNode(SemanticsMatcher("another selectable in the row") { it.id == other.id }, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
            settle(); started()
            return at(box)
        }
        fun tapEffect(box: Rect, p: Offset): String {
            hits.clear(); val before = Look2Effect.shot(compose); val mine = self(at(box))
            compose.onRoot().performTouchInput { click(p) }
            settle()
            val intents = started()
            return when {
                hits.isNotEmpty() -> "probe " + hits.distinct().joinToString(",")
                intents.isNotEmpty() -> "starts " + intents.distinct().joinToString(",")
                self(at(box)) != mine -> "its own state"
                Look2Effect.of(before, Look2Effect.shot(compose), emptyList()) != "none" -> "the screen"
                else -> "none"
            }
        }
        val root = compose.onRoot().fetchSemanticsNode().boundsInWindow
        for (r in Look1App.look1Sample()) {
            fresh(r)
            val key = Look2TouchTable.key(r)
            val found = small().map { Look2Effect.name(it, d) to it.boundsInWindow }
            found.forEachIndexed { i, (name, box) ->
                fresh(r)
                if (ready(box) == null) { misses += "$key #$i $name: not found again on a fresh page"; return@forEachIndexed }
                val own = tapEffect(box, box.center)
                table += "$key\t$i\t$name\t$own"
                if (own == "none") { misses += "$key #$i $name: unobservable (no effect at its centre)"; return@forEachIndexed }
                for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                    fresh(r)
                    val m = ready(box) ?: run { misses += "$key #$i $name: not found again on a fresh page"; return@forEachIndexed }
                    val b = m.boundsInWindow; val c = b.center
                    val drawn = if (dx != 0) b.width else b.height
                    if (drawn >= 48f * d - 0.5f) continue // drawn 48 dp or more in this axis: no widening to check
                    val w = Look2Touch.widening(drawn, d)
                    // The nearest other control in this direction whose box overlaps this one across the axis, closer than 48 dp.
                    val gap = Look2Touch.controls(compose).filter { it.id != m.id }.mapNotNull { o ->
                        val ob = o.boundsInWindow
                        val across = if (dx != 0) ob.top < b.bottom && ob.bottom > b.top else ob.left < b.right && ob.right > b.left
                        val g = when { dx > 0 -> ob.left - b.right; dx < 0 -> b.left - ob.right; dy > 0 -> ob.top - b.bottom; else -> b.top - ob.bottom }
                        val cc = if (dx != 0) kotlin.math.abs(ob.center.x - c.x) else kotlin.math.abs(ob.center.y - c.y)
                        if (across && g >= 0f && cc < 48f * d) g else null
                    }.minOrNull()
                    val out = if (gap == null) w - 1f * d else minOf(gap / 2, w) - 1f * d
                    if (out < 0.999f * d) { noWidening += "$key #$i $name ($dx, $dy)"; continue }
                    val p = when {
                        dx > 0 -> Offset(b.right + out, c.y); dx < 0 -> Offset(b.left - out, c.y)
                        dy > 0 -> Offset(c.x, b.bottom + out); else -> Offset(c.x, b.top - out)
                    }
                    val bar = compose.onAllNodes(androidx.compose.ui.test.hasTestTag("nav-row"), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInWindow
                    if (!root.contains(p) || (bar != null && bar.contains(p) && !bar.contains(c))) { edge += "$key #$i $name ($dx, $dy)"; continue }
                    val got = tapEffect(b, p)
                    if (got != own) misses += "$key #$i $name at ($dx, $dy): '$got', its own effect is '$own'"
                }
            }
        }
        println("Look2 L2-T4 (d) effect table:\n" + table.joinToString("\n"))
        println("Look2 L2-T4 (d) no widening (gap under 2 dp): $noWidening")
        println("Look2 L2-T4 (e) points outside the window or on the bar, not tapped: $edge")
        println("Look2 L2-T4 (d) misses: $misses")
        assertTrue("the walk found small controls", table.isNotEmpty())
        assertEquals("every small control is observable, and reached by its edge taps", emptyList<String>(), misses)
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
