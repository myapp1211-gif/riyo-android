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
 * N8 (plan R3; sheet e.3; f.1 "the bar follows the tab"; Q6): on Lio, Rio and Mio the bar is Look 1 (probe, ground pixel, label
 * pixels) and the dark Lio-tab seam is gone; on Dio, Fio, Tio and Home the bar has no RiyoLookScope and its look is its label
 * pixels as at 180a4dcd. Over the scene, hook values and alpha only (Look1GroundTest). Orbs are today's on every tab.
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

    private fun tabs(dark: Boolean) {
        val m = if (dark) "dark" else "light"
        val l1 = if (dark) Look1DarkRiyoColors else Look1LightRiyoColors
        Look1App.start(compose, dark)
        val known = (Look1Pages.frozen + Look1Pages.look1).filter { it.slot != null }.associateBy { it.slot!! }
        for (i in 0..6) {
            compose.look1Resume()
            compose.onNodeWithTag("nav-slot-$i").performClick()
            compose.look1Settle(known.getValue(i).known)
            val look1 = i in look1Tabs
            Look1App.checkShown(compose, tabRoutes[i], look1, dark)
            val b = Look1Pixels.capture(compose)
            val slot0 = compose.onNodeWithTag("nav-slot-0").fetchSemanticsNode().boundsInWindow
            val x = (slot0.left + 6).toInt(); val top = slot0.top.toInt()
            val bar = compose.probes(RiyoProbeSite.BAR)
            if (look1) {
                assertEquals("$m tab $i: one Look 1 bar probe", 1, bar.size)
                assertEquals(RiyoLook.LOOK1, bar.single().lookKey())
                assertEquals("$m tab $i: bar ground (probe)", l1.background, bar.single().groundKey())
                assertEquals("$m tab $i: bar content colour", l1.textPrimary, bar.single().contentKey())
                assertEquals("$m tab $i: bar ground (pixel)", Look1Pixels.argb(l1.background.toArgb()), Look1Pixels.argb(b.getPixel(x, top + 6)))
                assertEquals("$m tab $i: hairline (pixel)", Look1Pixels.argb(l1.divider.toArgb()), Look1Pixels.argb(b.getPixel(x, top - 14)))
                // Label pixels: the selected label in the Look 1 main text, the others in the second text (RiyoComponents.kt:519);
                // the Home label sits in the sun's halo (orbs wait for Look 2), so its pixels are not a text check.
                Look1Pages.labels.forEachIndexed { j, l ->
                    if (j == 3) return@forEachIndexed
                    val r = label(l, slot0.top)
                    val err = Look1Pixels.textCheck(b, r, l1.background.toArgb(), (if (i == j) l1.textPrimary else l1.textSecondary).toArgb())
                    assertNull("$m tab $i label $l: $err", err)
                }
                if (dark && i == 2) {
                    // The Lio-tab seam goes (Q6): a page pixel just above the hairline and a bar pixel just below are both Lio's page.
                    assertEquals("dark Lio: page above the hairline", "FF1B1310", Look1Pixels.argb(b.getPixel(x, top - 18)))
                    assertEquals("dark Lio: bar below the hairline", "FF1B1310", Look1Pixels.argb(b.getPixel(x, top - 9)))
                    assertEquals("at 180a4dcd the bar below was today's #0E1B1C", "FF0E1B1C", Look1Recorded.of("dark.tab2.belowHairline"))
                }
            } else {
                assertTrue("$m tab $i: no RiyoLookScope in the bar", bar.isEmpty())
                assertTrue("$m tab $i: no node carries a look", compose.onAllNodes(SemanticsMatcher.keyIsDefined(com.riyo.app.ui.theme.RiyoLookKey), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
                assertEquals("$m tab $i: bar ground as at 180a4dcd", Look1Recorded.of("$m.tab$i.barGround"), Look1Pixels.argb(b.getPixel(x, top + 6)))
                assertEquals("$m tab $i: hairline as at 180a4dcd", Look1Recorded.of("$m.tab$i.hairline"), Look1Pixels.argb(b.getPixel(x, top - 14)))
                // The frozen bar's look: every label's pixels exactly as recorded at 180a4dcd (R2, M2).
                Look1Pages.labels.forEachIndexed { j, l ->
                    val r = label(l, slot0.top)
                    assertEquals("$m tab $i label $l bounds", Look1Recorded.of("$m.tab$i.label$j.bounds"), "${r.left.toInt()},${r.top.toInt()},${r.right.toInt()},${r.bottom.toInt()}")
                    assertEquals("$m tab $i label $l pixels", Look1Recorded.of("$m.tab$i.label$j.hash"), Look1Pixels.regionHash(b, r))
                }
            }
        }
    }

    private fun label(l: String, barTop: Float) = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Text, listOf(AnnotatedString(l))), useUnmergedTree = true)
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
