package com.riyo.app.ui.dio.dial

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.engine.dio.dial.DialSpec
import com.riyo.app.ui.theme.RiyoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class DayDialTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val desc = "Sample day dial"

    private fun show(spec: DialSpec, dark: Boolean, fontScale: Float = 1f, selected: String? = null, onSelect: (String?) -> Unit = {}) {
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                RiyoTheme(dark = dark) { DayDial(spec, selected, onSelect, desc, Modifier.size(360.dp)) }
            }
        }
    }

    @Test fun composesEverySampleInBothThemesWithLargeFontAndExposesOneNode() {
        val spec = androidx.compose.runtime.mutableStateOf(DialSamples.restDay())
        val dark = androidx.compose.runtime.mutableStateOf(true)
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, 2f)) {
                RiyoTheme(dark = dark.value) { DayDial(spec.value, spec.value.arcs.firstOrNull()?.id, {}, desc, Modifier.size(360.dp)) }
            }
        }
        for ((name, s) in DialSamples.all()) for (isDark in listOf(true, false)) {
            spec.value = s; dark.value = isDark
            compose.waitForIdle()
            assertEquals("$name dark=$isDark", 1, compose.onAllNodes(hasContentDescription(desc)).fetchSemanticsNodes().size)
        }
    }

    @Test fun tapOnAnArcSelectsItAndTapOnEmptySpaceClears() {
        val spec = DialSamples.restDay()
        val got = mutableListOf<String?>()
        show(spec, dark = true) { got += it }
        val counts = DialGeometry.laneCounts(spec)
        val n1 = spec.arcs.first { it.id == "n1" }
        val onArc = DialGeometry.pointAt(12f, DialGeometry.laneRadius(n1.band, n1.lane, counts[0]))
        val empty = DialGeometry.pointAt(2f, 120f)
        compose.onNode(hasContentDescription(desc)).performTouchInput {
            val unit = width / 2f / DialGeometry.EXTENT
            click(Offset(width / 2f + onArc.x * unit, height / 2f + onArc.y * unit))
        }
        compose.onNode(hasContentDescription(desc)).performTouchInput {
            val unit = width / 2f / DialGeometry.EXTENT
            click(Offset(width / 2f + empty.x * unit, height / 2f + empty.y * unit))
        }
        assertEquals(listOf<String?>("n1", null), got)
    }
}
