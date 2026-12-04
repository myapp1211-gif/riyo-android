package com.riyo.app.look2

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.riyo.app.ui.design.RiyoBareIconButton
import com.riyo.app.ui.design.RiyoGlyphButtonBare
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoPrimaryButton
import com.riyo.app.ui.design.RiyoSecondaryButton
import com.riyo.app.ui.design.riyoPressable
import com.riyo.app.ui.lio.LioIconButton
import com.riyo.app.ui.lio.LioOutlinePill
import com.riyo.app.ui.theme.RiyoDomain
import com.riyo.app.ui.theme.RiyoDomainScope
import com.riyo.app.ui.theme.RiyoLook
import com.riyo.app.ui.theme.RiyoLookScope
import com.riyo.app.ui.theme.RiyoMetricsFor
import com.riyo.app.ui.theme.RiyoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Re-check R1 finding F1 (Tell Riyo stored the date it read when Remember first appeared). Cause, confirmed in the bytecode of
 * 9dc12210: Look 2's shared [riyoPressable] built its click lambda `{ probe; onClick() }` inside `composed { }`, and the Compose
 * compiler remembers that lambda keyed on `onClick` by equals. A reference to a local function (`::save`) is a Kotlin
 * FunctionReference whose equals compares only its owner, name and signature, not the values it captured, so a new `::save`
 * holding the new date was "equal" to the first one and the first lambda (with the first date) stayed. Material's Button (the base,
 * and the TODAY path) hands onClick straight to `clickable`, which takes each new instance.
 *
 * Each case composes a control whose onClick captures a value, changes the value after the first composition, taps the control
 * with a real touch, and asserts that the LATEST value ran. On 9dc12210 every riyoPressable case fails (run 42 of the fix round 2
 * evidence); the Material (TODAY) cases pass there and after the fix.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look2LatestOnClickTest {
    @get:Rule val compose = createComposeRule()

    private class Case(val name: String, val domain: RiyoDomain, val find: androidx.compose.ui.test.SemanticsMatcher,
                       val control: @Composable (onClick: () -> Unit) -> Unit)

    private val cases: List<Case> = buildList {
        for (d in listOf(RiyoDomain.TODAY, RiyoDomain.LIO, RiyoDomain.RIO, RiyoDomain.MIO, RiyoDomain.SHARED)) {
            add(Case("RiyoPrimaryButton on $d", d, hasText("Go") and hasClickAction()) { RiyoPrimaryButton("Go", it) })
            add(Case("RiyoSecondaryButton on $d", d, hasText("Go") and hasClickAction()) { RiyoSecondaryButton("Go", it) })
        }
        for (d in listOf(RiyoDomain.LIO, RiyoDomain.RIO, RiyoDomain.MIO, RiyoDomain.SHARED)) {
            add(Case("RiyoBareIconButton on $d", d, hasContentDescription("Bare")) { RiyoBareIconButton(RiyoGlyphs.Home.vector, "Bare", RiyoMetricsFor(d)!!, onClick = it) })
        }
        add(Case("RiyoGlyphButtonBare", RiyoDomain.RIO, hasContentDescription("Riyo Centre")) { RiyoGlyphButtonBare(false, it) })
        add(Case("LioIconButton", RiyoDomain.LIO, hasContentDescription("Lio icon")) { LioIconButton(RiyoGlyphs.Home, "Lio icon", Color.Black, it) })
        add(Case("LioOutlinePill", RiyoDomain.LIO, hasText("Pill") and hasClickAction()) { LioOutlinePill("Pill", Color.Black, it) })
        add(Case("riyoPressable itself", RiyoDomain.SHARED, hasContentDescription("Pressable")) { cb ->
            Box(Modifier.size(40.dp).riyoPressable(Role.Button, cb, CircleShape, Color.Gray, "test-pressable").semantics { contentDescription = "Pressable" })
        })
    }

    /** Runs every case: first composition with value 1, then the value becomes [to], then one real tap. Returns what each tap ran. */
    private fun run(to: Int, useReference: Boolean): Map<String, List<Int>> {
        var index by mutableIntStateOf(-1)
        var value by mutableIntStateOf(1)
        val seen = mutableListOf<Int>()
        compose.setContent {
            RiyoTheme(dark = false) {
                RiyoLookScope(RiyoLook.LOOK1) {
                    val c = cases.getOrNull(index)
                    if (c != null) key(index) {
                        RiyoDomainScope(c.domain) { Holder(value, seen, useReference, c.control) }
                    }
                }
            }
        }
        val out = linkedMapOf<String, List<Int>>()
        cases.forEachIndexed { i, c ->
            compose.runOnIdle { value = 1; index = i }
            compose.waitForIdle()
            compose.runOnIdle { value = to }
            compose.waitForIdle()
            seen.clear()
            compose.onNode(c.find).performClick()
            compose.waitForIdle()
            out[c.name] = seen.toList()
        }
        return out
    }

    /** A function reference to a local function (as TellRiyo's `::save`), or a lambda, each capturing [value] by value. */
    @Composable
    private fun Holder(value: Int, seen: MutableList<Int>, useReference: Boolean, control: @Composable (() -> Unit) -> Unit) {
        val captured = value
        fun act() { seen += captured }
        if (useReference) control(::act) else control({ seen += captured })
    }

    @Test fun aLocalFunctionReference_theLatestCaptureRuns_onEveryLook2PressableAndButton() {
        val got = run(to = 25, useReference = true)
        val expected = got.keys.associateWith { listOf(25) }
        assertEquals("every control runs the onClick of its latest composition (F1: a stale first onClick stores the first value)", expected, got)
    }

    @Test fun aLambdaCapturingState_theLatestCaptureRuns_onEveryLook2PressableAndButton() {
        val got = run(to = 25, useReference = false)
        val expected = got.keys.associateWith { listOf(25) }
        assertEquals("every control runs the onClick of its latest composition", expected, got)
    }

    /** Negative control: the checker sees a stale value. The planted control keeps its FIRST onClick on purpose. */
    @Test fun control_aControlThatKeepsItsFirstOnClick_isCaught() {
        var value by mutableIntStateOf(1)
        val seen = mutableListOf<Int>()
        compose.setContent {
            RiyoTheme(dark = false) {
                Holder(value, seen, useReference = true) { cb ->
                    val first = androidx.compose.runtime.remember { cb } // planted: the first onClick only
                    RiyoPrimaryButton("Go", first)
                }
            }
        }
        compose.runOnIdle { value = 25 }
        compose.waitForIdle()
        compose.onNode(hasText("Go") and hasClickAction()).performClick()
        compose.waitForIdle()
        assertEquals("the planted control is caught: it ran the first value", listOf(1), seen.toList())
    }
}
