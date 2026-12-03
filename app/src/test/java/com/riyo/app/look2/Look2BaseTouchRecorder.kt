package com.riyo.app.look2

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
import com.riyo.app.ui.Routes
import com.riyo.app.ui.design.RiyoAmbient
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The base recorder for L2-T4 (Look 2 plan R5 section 8 step 1: "the small-control table per page, with each control's observed
 * effect (L2-T4)" and "Record the base values: the frozen-route touch shortfalls (L2-T4)"). Run by the builder ON THE BASE COMMIT,
 * before any Look 2 edit, with -Dlook2.record=true (JAVA_TOOL_OPTIONS), together with Look2TouchReading.kt, which uses only APIs
 * the base has. It prints, per Look 1 sample route: the number of small controls (drawn under 48 dp in either direction), and for
 * each one its name and the effect of a tap at its centre from a freshly opened page; then the frozen routes' touch shortfalls.
 * The printed values go into Look2TouchTable and Look2Recorded. It never runs in the normal suite.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look2BaseTouchRecorder {
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    @Before fun before() { RiyoAmbient.enabled = false }
    @After fun after() { RiyoAmbient.enabled = true }

    private val d get() = compose.density.density
    private fun small() = Look2Touch.controls(compose).filter { it.boundsInWindow.width < 48f * d - 0.5f || it.boundsInWindow.height < 48f * d - 0.5f }

    /** A fresh page: a frozen page first, so the Look 1 page is composed anew (nav.external is singleTop). */
    private fun fresh(r: String) {
        Look1App.open(compose, Routes.HISTORY) { Look1App.frozenShown(compose) }
        Look1App.open(compose, r) { Look1App.look1Shown(compose) }
    }

    @Test fun recordSmallControls_andTheirEffects() {
        assumeTrue("run only to record at the base", System.getProperty("look2.record") == "true")
        Look1App.start(compose, dark = false)
        for (r in Look1App.look1Sample()) {
            fresh(r)
            val pattern = Look2Routes.patternOf(r)
            val names = small().map { Look2Effect.name(it, d) }
            println("LOOK2-RECORD-COUNT \"$pattern\" to ${names.size},")
            names.forEachIndexed { i, name ->
                fresh(r)
                val n = small().getOrNull(i)
                val now = n?.let { Look2Effect.name(it, d) }
                if (now != name) { println("LOOK2-RECORD-EFFECT\t$pattern\t$i\t$name\tMOVED ($now)"); return@forEachIndexed }
                val before = Look2Effect.shot(compose)
                compose.onRoot().performTouchInput { click(n.boundsInWindow.center) }
                compose.mainClock.advanceTimeBy(600); compose.waitForIdle()
                val e = Look2Effect.of(before, Look2Effect.shot(compose), emptyList())
                val kind = listOfNotNull(if (n.config.getOrNull(SemanticsProperties.ToggleableState) != null) "toggle" else null,
                    if (n.config.getOrNull(SemanticsProperties.Selected) != null) "select" else null).joinToString(",").ifEmpty { "click" }
                println("LOOK2-RECORD-EFFECT\t$pattern\t$i\t$name\t$kind\t$e")
            }
        }
    }

    /** The frozen shortfalls, in the same order and state as L2-T4's own reading (every Look 1 sample opened first, no tap). */
    @Test fun recordFrozenShortfalls() {
        assumeTrue("run only to record at the base", System.getProperty("look2.record") == "true")
        Look1App.start(compose, dark = false)
        for (r in Look1App.look1Sample()) Look1App.open(compose, r) { Look1App.look1Shown(compose) }
        val frozen = Look1App.frozenSample().flatMap { r ->
            Look1App.open(compose, r) { Look1App.frozenShown(compose) }
            Look2Touch.controls(compose).flatMap { n -> Look2Touch.touchBoundErrors(compose, n, d).map { "$r: $it" } }
        }.sorted()
        println("LOOK2-RECORD \"frozen.shortfalls\" to \"${frozen.joinToString("|")}\",")
    }

    /**
     * MP-L2-4 (Master's named pin, 3 Dec 2026; a measurement-method restatement, not a weakening): the base re-record, run ON THE
     * BASE 92cdfc88 with -Dlook2.record=true, together with Look2TouchReading.kt, whose Look2Coverage is the very code the test
     * reads with. Per Look 1 sample route it prints three counts of small controls, so each change from the old Step 0 table has
     * a measured reason: A, the old method (fresh, unsettled, the window's view: as recordSmallControls_andTheirEffects read it);
     * B, settled, the window's view (A to B: read before the page had loaded); C, MP-L2-4 (settled, full drawn size, the value the
     * test asserts; B to C: a control cut by an edge). Then every control an edge cut, with its window view and full size, Lio's
     * "Show finished periods" measured once in view, and the frozen shortfalls read both ways (old: unsettled, the cut size).
     * The old recorded values are kept; the new ones go to new files.
     */
    @Test fun recordMpL24_coverageAndFrozen() {
        assumeTrue("run only to record at the base", System.getProperty("look2.record") == "true")
        Look1App.start(compose, dark = false)
        fun wx(n: androidx.compose.ui.semantics.SemanticsNode) = "${"%.0f".format(n.boundsInWindow.width / d)}x${"%.0f".format(n.boundsInWindow.height / d)}"
        for (r in Look1App.look1Sample()) {
            Look1App.open(compose, Routes.HISTORY) { Look1App.frozenShown(compose) }
            Look1App.open(compose, r) { Look1App.look1Shown(compose) }
            val a = small().map { "${Look2Effect.name(it, d)} (window ${wx(it)})" }
            Look2Touch.settle(compose)
            val all = Look2Touch.controls(compose)
            val b = small().map { "${Look2Effect.name(it, d)} (window ${wx(it)})" }
            val cut = all.filter { Look2Touch.clipped(it) }.map { "${Look2Effect.name(it, d)} (window ${wx(it)})" }
            val page = Look2Coverage.read(compose, d)
            val key = Look2Routes.patternOf(r).let { if (it == Routes.SETTINGS_SECTION) r else it } // as Look2TouchTable.key
            println("LOOK2-MPL24-COUNT \"$key\" to ${page.small.size},	A=${a.size}	B=${b.size}	C=${page.small.size}")
            println("LOOK2-MPL24-A	$key	$a"); println("LOOK2-MPL24-B	$key	$b"); println("LOOK2-MPL24-C	$key	${page.small}")
            println("LOOK2-MPL24-CUT	$key	$cut"); println("LOOK2-MPL24-INVIEW	$key	${page.broughtIntoView}"); println("LOOK2-MPL24-C-ERRORS	$key	${page.errors}")
            if (key == Routes.LIO) {
                val sfp = Look2Touch.controls(compose).filter { Look2Effect.name(it, d).contains("Show finished periods") }
                if (sfp.isEmpty()) println("LOOK2-MPL24-SFP	not on the page as a control")
                sfp.forEach { n0 ->
                    val before = "${Look2Effect.name(n0, d)} window ${wx(n0)}"
                    val n = Look2Touch.intoView(compose, n0.id)
                    println("LOOK2-MPL24-SFP	$before -> in view: ${n?.let { "${Look2Effect.name(it, d)} window ${wx(it)} cut=${Look2Touch.clipped(it)} small=${Look2Touch.small(it, d)}" } ?: "gone"}")
                }
            }
        }
        val oldFrozen = mutableListOf<String>(); val newFrozen = mutableListOf<String>()
        for (r in Look1App.frozenSample()) {
            Look1App.open(compose, r) { Look1App.frozenShown(compose) }
            Look2Touch.controls(compose).forEach { n ->
                val w = maxOf(48f, n.boundsInRoot.width / d); val h = maxOf(48f, n.boundsInRoot.height / d)
                val i = compose.onNode(androidx.compose.ui.test.SemanticsMatcher("node ${n.id}") { it.id == n.id }, useUnmergedTree = true)
                runCatching { i.assertTouchWidthIsEqualTo(w.dp) }.onFailure { oldFrozen += "$r: touch width, wants $w dp" }
                runCatching { i.assertTouchHeightIsEqualTo(h.dp) }.onFailure { oldFrozen += "$r: touch height, wants $h dp" }
                if (Look2Touch.clipped(n)) println("LOOK2-MPL24-FROZEN-CUT	$r	${Look2Effect.name(n, d)} (window ${wx(n)})")
            }
            newFrozen += Look2Coverage.frozenPage(compose, r, d)
        }
        println("LOOK2-MPL24-FROZEN-OLD-METHOD \"frozen.shortfalls\" to \"${oldFrozen.sorted().joinToString("|")}\",")
        println("LOOK2-MPL24 \"frozen.shortfalls.mpl24\" to \"${newFrozen.sorted().joinToString("|")}\",")
    }
}
