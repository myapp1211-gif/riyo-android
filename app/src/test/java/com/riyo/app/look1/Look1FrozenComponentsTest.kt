package com.riyo.app.look1

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.model.CustomSpace
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.ui.components.CategoryBadge
import com.riyo.app.ui.components.CustomSpaceBadge
import com.riyo.app.ui.components.spaceAccent
import com.riyo.app.ui.design.RiyoAmbient
import com.riyo.app.ui.design.RiyoToggleRow
import com.riyo.app.ui.theme.DarkRiyoColors
import com.riyo.app.ui.theme.LightRiyoColors
import com.riyo.app.ui.theme.Look1DarkRiyoColors
import com.riyo.app.ui.theme.Look1LightRiyoColors
import com.riyo.app.ui.theme.RiyoColors
import com.riyo.app.ui.theme.RiyoLook
import com.riyo.app.ui.theme.RiyoLookScope
import com.riyo.app.ui.theme.RiyoTheme
import com.riyo.app.ui.theme.color
import com.riyo.app.ui.theme.tint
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
 * N5 (plan R3; sheet e.1, R3 M5): the Space badge, the switch and the priority levels drawn as today under TODAY (frozen pages),
 * and with the a.4.2 tones and the Look 1 onPrimary thumb under RiyoLookScope(LOOK1). Flat pixels against literals.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look1FrozenComponentsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @Before fun still() { RiyoAmbient.enabled = false }
    @After fun restore() { RiyoAmbient.enabled = true }
    private val dp = 3f

    private class Stage(val dark: Boolean, val look: RiyoLook, val body: @Composable () -> Unit)
    private val stage = mutableStateOf<Stage?>(null)

    private fun show(dark: Boolean, look: RiyoLook, body: @Composable () -> Unit): android.graphics.Bitmap {
        if (stage.value == null) compose.setContent {
            val s by stage
            s?.let { st -> RiyoTheme(dark = st.dark) { if (st.look == RiyoLook.LOOK1) RiyoLookScope(RiyoLook.LOOK1) { st.body() } else st.body() } }
        }
        compose.runOnIdle { stage.value = Stage(dark, look, body) }
        compose.mainClock.advanceTimeBy(1_000); compose.waitForIdle()
        return Look1Pixels.capture(compose)
    }

    private fun set(dark: Boolean, look: RiyoLook): RiyoColors = when (look) {
        RiyoLook.TODAY -> if (dark) DarkRiyoColors else LightRiyoColors
        RiyoLook.LOOK1 -> if (dark) Look1DarkRiyoColors else Look1LightRiyoColors
    }

    /** The tile's flat area: top centre, 3 dp in (away from the glyph), composited as RiyoIcons.kt:373 draws it. */
    private fun tilePixel(b: android.graphics.Bitmap, tag: String): Int {
        val r = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow
        return b.getPixel(((r.left + r.right) / 2).toInt(), (r.top + 3 * dp).toInt())
    }

    private fun near(what: String, expected: Color, got: Int) {
        val e = expected.toArgb()
        val d = intArrayOf(16, 8, 0).maxOf { s -> kotlin.math.abs(((e shr s) and 255) - ((got shr s) and 255)) }
        println("Look1 N5 $what expected ${Look1Pixels.argb(e)} got ${Look1Pixels.argb(got)} (max channel difference $d)")
        // One step of 8-bit rounding of the 16 % / 22 % alpha; no other difference.
        assertTrue("$what: expected ${Look1Pixels.argb(e)}, got ${Look1Pixels.argb(got)}", d <= 1 && (got ushr 24) == 0xFF)
    }

    @Test fun spaceBadges_todayOnFrozenPages_andTheTonesUnderLook1() {
        for (dark in listOf(false, true)) for (look in listOf(RiyoLook.TODAY, RiyoLook.LOOK1)) {
            val k = set(dark, look)
            val keys = listOf("blue", "green", "purple", "orange", "pink", "red", "gray", "an-unknown-key")
            val b = show(dark, look) {
                Column(Modifier.background(k.surface).padding(8.dp)) {
                    Category.entries.forEach { c -> Box(Modifier.testTag("cat-$c")) { CategoryBadge(c) } }
                    keys.forEach { key -> Box(Modifier.testTag("acc-$key")) { CustomSpaceBadge(CustomSpace("id-$key", "Space", "home", key)) } }
                }
            }
            val a = if (dark) 0.22f else 0.16f
            Category.entries.forEach { c -> near("$c $look dark=$dark", c.tint(look, dark).copy(alpha = a).compositeOver(k.surface), tilePixel(b, "cat-$c")) }
            keys.forEach { key -> near("accent $key $look dark=$dark", spaceAccent(key, look, dark).copy(alpha = a).compositeOver(k.surface), tilePixel(b, "acc-$key")) }
            if (look == RiyoLook.TODAY) Category.entries.forEach { c -> assertEquals(c.tint(), c.tint(look, dark)) }
        }
    }

    /** A switch's flat points from its bounds (52 x 32 dp): checked thumb 16 dp in from the right, track 42 dp in; unchecked thumb 36 dp in, track 12 dp in. */
    private fun switchPixels(b: android.graphics.Bitmap, r: androidx.compose.ui.geometry.Rect, checked: Boolean): Pair<Int, Int> {
        val cy = ((r.top + r.bottom) / 2).toInt()
        val thumb = b.getPixel((r.right - (if (checked) 16 else 36) * dp).toInt(), cy)
        val track = b.getPixel((r.right - (if (checked) 42 else 12) * dp).toInt(), cy)
        return thumb to track
    }

    @Test fun riyoToggleRow_whiteThumbToday_onPrimaryThumbUnderLook1() {
        for (dark in listOf(false, true)) for (look in listOf(RiyoLook.TODAY, RiyoLook.LOOK1)) {
            val k = set(dark, look)
            val b = show(dark, look) {
                Column(Modifier.background(k.surface).width(360.dp)) {
                    RiyoToggleRow("On", "Body", checked = true, onChange = {}, modifier = Modifier.testTag("on"))
                    RiyoToggleRow("Off", "Body", checked = false, onChange = {}, modifier = Modifier.testTag("off"))
                }
            }
            // The switch is the row's last child, at its right edge, centred (RiyoComponents.kt:424-428).
            val on = compose.onNodeWithTag("on").fetchSemanticsNode().boundsInWindow.let { androidx.compose.ui.geometry.Rect(it.right - 52 * dp, it.top, it.right, it.bottom) }
            val off = compose.onNodeWithTag("off").fetchSemanticsNode().boundsInWindow.let { androidx.compose.ui.geometry.Rect(it.right - 52 * dp, it.top, it.right, it.bottom) }
            val (t1, k1) = switchPixels(b, on, true); val (t0, k0) = switchPixels(b, off, false)
            val thumbOn = if (look == RiyoLook.LOOK1) k.onPrimary else Color.White
            assertEquals("RiyoToggleRow on thumb $look dark=$dark", Look1Pixels.argb(thumbOn.toArgb()), Look1Pixels.argb(t1))
            assertEquals("RiyoToggleRow on track $look dark=$dark", Look1Pixels.argb(k.primary.toArgb()), Look1Pixels.argb(k1))
            assertEquals("RiyoToggleRow off thumb $look dark=$dark", Look1Pixels.argb(k.textMuted.toArgb()), Look1Pixels.argb(t0))
            assertEquals("RiyoToggleRow off track $look dark=$dark", Look1Pixels.argb(k.surfaceMuted.toArgb()), Look1Pixels.argb(k0))
        }
    }

    /** The Material Switch as pages draw it (TrioScreen.kt:546: default colours). */
    @Test fun materialSwitch_todaysSchemeOnFrozenPages_andLook1sUnderTheScope() {
        for (dark in listOf(false, true)) for (look in listOf(RiyoLook.TODAY, RiyoLook.LOOK1)) {
            val k = set(dark, look)
            val b = show(dark, look) {
                Column(Modifier.background(k.surface).padding(16.dp)) {
                    Switch(true, onCheckedChange = {}, modifier = Modifier.testTag("m-on"))
                    Switch(false, onCheckedChange = {}, modifier = Modifier.testTag("m-off"))
                }
            }
            val on = compose.onNodeWithTag("m-on").fetchSemanticsNode().boundsInWindow
            val off = compose.onNodeWithTag("m-off").fetchSemanticsNode().boundsInWindow
            fun track(r: androidx.compose.ui.geometry.Rect) = androidx.compose.ui.geometry.Rect((r.left + r.right) / 2 - 26 * dp, r.top, (r.left + r.right) / 2 + 26 * dp, r.bottom)
            val (t1, k1) = switchPixels(b, track(on), true); val (t0, k0) = switchPixels(b, track(off), false)
            assertEquals("Material on thumb $look dark=$dark", Look1Pixels.argb(k.onPrimary.toArgb()), Look1Pixels.argb(t1))
            assertEquals("Material on track $look dark=$dark", Look1Pixels.argb(k.primary.toArgb()), Look1Pixels.argb(k1))
            assertEquals("Material off thumb $look dark=$dark", Look1Pixels.argb(k.outline.toArgb()), Look1Pixels.argb(t0))
            assertEquals("Material off track $look dark=$dark", Look1Pixels.argb(k.surfaceMuted.toArgb()), Look1Pixels.argb(k0))
        }
    }

    @Test fun priorityLevels_underToday_areN1sValues() {
        for (dark in listOf(false, true)) {
            var got: Map<PriorityLevel, Color> = emptyMap()
            show(dark, RiyoLook.TODAY) { got = PriorityLevel.entries.associateWith { it.color() } }
            val t = if (dark) DarkRiyoColors else LightRiyoColors
            assertEquals(t.safety, got[PriorityLevel.CRITICAL]); assertEquals(t.terracotta, got[PriorityLevel.IMPORTANT])
            assertEquals(t.teal, got[PriorityLevel.NORMAL]); assertEquals(t.mist, got[PriorityLevel.LOW])
            assertEquals(if (dark) Color(0xFF3E5657) else Color(0xFFD5CCBF), got[PriorityLevel.NOISE])
        }
    }
}
