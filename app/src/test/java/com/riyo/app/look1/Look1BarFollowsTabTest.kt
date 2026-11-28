package com.riyo.app.look1

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.AnnotatedString
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.ui.Routes
import com.riyo.app.ui.design.LiveHomeOrbs
import com.riyo.app.ui.design.RiyoAmbient
import com.riyo.app.ui.theme.Look1DarkRiyoColors
import com.riyo.app.ui.theme.Look1LightRiyoColors
import com.riyo.app.ui.theme.RiyoLook
import com.riyo.app.ui.theme.RiyoProbeSite
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * N8 (plan R3; sheet e.3; f.1 "the bar follows the tab"; Q6), restated in the Look 2 build (plan R5 P-39): on Lio, Rio and Mio the
 * bar is Look 1 (probe, ground and hairline pixels) and the dark Lio-tab seam is gone; on Dio, Fio, Tio and Home the bar has no
 * RiyoLookScope and its ground and hairline are the frozen set's. Its accents are Look 2's on every tab (OC-02 (a)). Over the
 * scene, hook values and alpha only (Look1GroundTest). The orb literals stay true (LiveHomeOrbs is unchanged in its frozen file).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look1BarFollowsTabTest {
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    private val tz = java.util.TimeZone.getDefault()
    @Before fun before() { RiyoAmbient.enabled = false; java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC")) }
    @After fun after() { RiyoAmbient.enabled = true; java.util.TimeZone.setDefault(tz) }

    private val look1Tabs = setOf(2, 4, 5)
    private val tabRoutes = listOf(Routes.SPIO, Routes.SRIO, Routes.LIO, Routes.HOME, Routes.MIO, Routes.RIO, Routes.TRIO)

    /*
     * Restated in the Look 2 build (Look 2 plan R5 P-39; the owner's Look 2 approval line, sha256 8d37eb6d80e8f776..., with its own
     * clause OC-02 (a)): one assertion for each of the old ones, written from sheet R10 section 4.1 (never recorded from the build).
     * (1) The new row draws its hairline inside its own top 1 dp, so the hairline is the band [top, top + 1 dp) and the ground is
     * sampled 1 dp below it, on every tab, against the tab look's divider and background. (2) The dark Lio seam. (3) Labels are
     * found by their visible capital (RiyoBarLabelKey), since their text is cleared from semantics. (4) Label bounds from the
     * geometry, the same under both OC-02 branches. (5) Label pixels in the branch's ink, Home's label now checked too. (6) The
     * probe checks and the frozen tabs' "no probe, no look key" checks are unchanged.
     */
    private fun tabs(dark: Boolean) {
        val m = if (dark) "dark" else "light"
        val l1 = if (dark) Look1DarkRiyoColors else Look1LightRiyoColors
        val frozenSet = if (dark) com.riyo.app.ui.theme.DarkRiyoColors else com.riyo.app.ui.theme.LightRiyoColors
        val pal = com.riyo.app.ui.theme.RiyoBarPalette.look2(dark)
        Look1App.start(compose, dark)
        val d = compose.density.density
        val known = (Look1Pages.frozen + Look1Pages.look1).filter { it.slot != null }.associateBy { it.slot!! }
        for (i in 0..6) {
            compose.look1Resume()
            compose.onNodeWithTag("nav-slot-$i").performClick()
            compose.look1Settle(known.getValue(i).known)
            val look1 = i in look1Tabs
            val look = if (look1) l1 else frozenSet
            Look1App.checkShown(compose, tabRoutes[i], look1, dark)
            val b = Look1Pixels.capture(compose)
            val row = compose.onNodeWithTag("nav-row", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
            val slot0 = compose.onNodeWithTag("nav-slot-0").fetchSemanticsNode().boundsInWindow
            val x = (slot0.left + 6).toInt(); val top = row.top.toInt()
            // (1) The hairline band and the ground below it, at the same exact argb equality.
            assertEquals("$m tab $i: hairline (pixel, inside the row's top 1 dp)", Look1Pixels.argb(look.divider.toArgb()), Look1Pixels.argb(b.getPixel(x, top + kotlin.math.floor(d / 2).toInt())))
            assertEquals("$m tab $i: bar ground (pixel, 1 dp below the hairline)", Look1Pixels.argb(look.background.toArgb()), Look1Pixels.argb(b.getPixel(x, top + (2 * d).toInt())))
            val bar = compose.probes(RiyoProbeSite.BAR)
            if (look1) {
                // (6) unchanged: the Look 1 probe, its ground and content keys.
                assertEquals("$m tab $i: one Look 1 bar probe", 1, bar.size)
                assertEquals(RiyoLook.LOOK1, bar.single().lookKey())
                assertEquals("$m tab $i: bar ground (probe)", l1.background, bar.single().groundKey())
                assertEquals("$m tab $i: bar content colour", l1.textPrimary, bar.single().contentKey())
                if (dark && i == 2) {
                    // (2) The Lio-tab seam stays gone (Q6): the page just above the hairline and the bar below it are both Lio's page.
                    assertEquals("dark Lio: page above the hairline", "FF1B1310", Look1Pixels.argb(b.getPixel(x, top - (3 * d).toInt())))
                    assertEquals("dark Lio: bar below the hairline", "FF1B1310", Look1Pixels.argb(b.getPixel(x, top + (2 * d).toInt())))
                    assertEquals("at 180a4dcd the bar below was today's #0E1B1C", "FF0E1B1C", Look1Recorded.of("dark.tab2.belowHairline"))
                }
            } else {
                // (6) unchanged: no RiyoLookScope and no look key on the frozen bar.
                assertTrue("$m tab $i: no RiyoLookScope in the bar", bar.isEmpty())
                assertTrue("$m tab $i: no node carries a look", compose.onAllNodes(SemanticsMatcher.keyIsDefined(com.riyo.app.ui.theme.RiyoLookKey), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
            }
            Look1Pages.labels.forEachIndexed { j, l ->
                // (3) by the visible capital, at or below the row's top.
                val r = label(l, row.top)
                // (4) bounds from the geometry (6 + 40 + 2 dp below the row's top, a 15 sp line, centred in slot j, the measured width).
                val slot = compose.onNodeWithTag("nav-slot-$j").fetchSemanticsNode().boundsInWindow
                assertEquals("$m tab $i label $l top", row.top + 48 * d, r.top, 1f)
                assertEquals("$m tab $i label $l bottom", row.top + 63 * d, r.bottom, 1f)
                assertEquals("$m tab $i label $l centre", (slot.left + slot.right) / 2, (r.left + r.right) / 2, 1f)
                assertEquals("$m tab $i label $l width", com.riyo.app.look2.Look2Text.labelWidthPx(l, i == j, d).toFloat(), r.width, 1f)
                // (5) the ink the branch gives (OC-02 (a): look2's on every tab); the Home label is now checked too (no halo).
                val ink = when { i == j -> pal.selected; j == 3 -> pal.homeLabel; else -> pal.unselected }
                val err = Look1Pixels.textCheck(b, r, look.background.toArgb(), ink.toArgb())
                assertNull("$m tab $i label $l: $err", err)
            }
        }
    }

    /** A bar label by its visible text (Look 2 plan R5 P-39 (3)): the test-only RiyoBarLabelKey, in the unmerged tree. */
    private fun label(l: String, barTop: Float) = compose.onAllNodes(SemanticsMatcher.expectValue(com.riyo.app.ui.theme.RiyoBarLabelKey, l), useUnmergedTree = true)
        .fetchSemanticsNodes().first { it.boundsInWindow.top >= barTop }.boundsInWindow

    @Test fun light() = tabs(false)
    @Test fun dark() = tabs(true)

    /** The orbs wait for Look 2: today's fills, glyphs and rings on every tab (ui/design/LiveHomeScene.kt:187-204). */
    @Test fun orbsAreTodays() {
        val fills = listOf(0xFFA9E4D6, 0xFFD0C9F3, 0xFFC0E6B2, 0xFFFFE3AA, 0xFFFFD2BE, 0xFFFFC6D0, 0xFFD3D5F8).map { Color(it.toInt()) }
        val glyphs = listOf(0xFF1D7A6E, 0xFF5148B5, 0xFF3A7F2E, 0xFFA8650A, 0xFFB84A18, 0xFFC3304F, 0xFF4651AE).map { Color(it.toInt()) }
        for (i in 0..6) {
            assertEquals(fills[i], LiveHomeOrbs.fill(i, false)); assertEquals(fills[i].copy(alpha = 0.28f), LiveHomeOrbs.fill(i, true))
            assertEquals(glyphs[i], LiveHomeOrbs.glyph(i, false)); assertEquals(lerp(glyphs[i], Color.White, 0.55f), LiveHomeOrbs.glyph(i, true))
            assertEquals(glyphs[i].copy(alpha = 0.55f), LiveHomeOrbs.ring(i, false)); assertEquals(lerp(glyphs[i], Color.White, 0.55f).copy(alpha = 0.55f), LiveHomeOrbs.ring(i, true))
        }
    }
}
