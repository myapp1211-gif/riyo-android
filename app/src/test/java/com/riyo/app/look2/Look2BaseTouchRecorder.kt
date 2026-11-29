package com.riyo.app.look2

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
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
}
