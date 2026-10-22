package com.riyo.app.ui.design

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.riyo.app.ui.theme.RiyoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 0.57.1: the Home orb's halo and rays overflow its slot, so the slot must not clip them (the owner saw a flat cut at the top). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class OrbNavHaloTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val items = listOf("a", "b", "c", "home", "d", "e", "f").mapIndexed { i, r -> RiyoNavItem(r, if (r == "home") "Home" else "T$i", RiyoGlyphs.Lio) }
    private var picked: String? = null

    private fun show(over: Boolean, sel: String? = "home") {
        compose.setContent {
            RiyoTheme {
                Box(Modifier.fillMaxWidth().height(200.dp).testTag("stage").background(Color.White), contentAlignment = Alignment.BottomCenter) {
                    RiyoBottomNav(items, sel, onSelect = { picked = it }, overScene = over)
                }
            }
        }
    }

    /**
     * The halo reaches about 49 dp from the sun's centre, and the centre is 24 dp below the slot's top edge (2 dp padding + half
     * the 44 dp slot): so it overflows the slot by about 25 dp. That is only safe if no ancestor clips: the slot (the 0.57.0 bug)
     * and the bar. Compose offers no public clip query and pixel capture is not available under Robolectric here, so the pixel
     * proof is on the emulator (screenshots in the 0.57.1 report); this pins the numbers the fix relies on.
     */
    @Test fun theHaloOverflowsTheSlotByAboutAQuarterOf100dp_soTheSlotMustNotClipIt() {
        val reach = LiveHomeOrbs.HALO_REACH_DP
        val centreFromSlotTop = 2f + LiveHomeOrbs.SLOT.value / 2f
        assertEquals(49.4f, reach, 0.1f)
        assertTrue("overflow above the slot is real (${reach - centreFromSlotTop} dp)", reach - centreFromSlotTop > 20f)
        // the rays stay inside the halo
        assertTrue(LiveHomeOrbs.CENTRE_SIZE.value / 2f * 1.45f < reach)
    }

    @Test fun theSlotsStillSelectAndTapLikeBefore() {
        show(true)
        compose.onNodeWithTag("nav-slot-3").assertIsSelected()
        compose.onNodeWithTag("nav-slot-1").performClick()
        assertEquals("b", picked)
        assertTrue(compose.onNodeWithTag("nav-slot-0").fetchSemanticsNode().boundsInRoot.height >= 47f * compose.density.density)
    }
}
