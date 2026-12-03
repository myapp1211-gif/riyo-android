package com.riyo.app.look1

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.AnnotatedString
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.ui.Routes
import com.riyo.app.ui.design.LiveHomeScene
import com.riyo.app.ui.design.RiyoAmbient
import com.riyo.app.ui.design.RiyoBottomNav
import com.riyo.app.ui.design.SceneStyle
import com.riyo.app.ui.theme.DarkRiyoColors
import com.riyo.app.ui.theme.LightRiyoColors
import com.riyo.app.ui.theme.Look1DarkRiyoColors
import com.riyo.app.ui.theme.Look1LightRiyoColors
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
 * N6 (plan R3; sheet e.9; the clock recipe of R4 re-check LOW 2). Capture: the decor view drawn into a bitmap under native
 * graphics (captureToImage times out here; base run 00a). A canary comes first and is an assertion, never an Assume. Frozen
 * pages are required to equal what 180a4dcd drew (Look1Recorded); Look 1 pages draw the approved values; the scene is drawn
 * with a given hour (Q5 (a)) and required to equal the base.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look1PixelTest {
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    private val tz = java.util.TimeZone.getDefault()
    private val dp = 3f
    @Before fun before() { RiyoAmbient.enabled = false; java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC")) }
    @After fun after() { RiyoAmbient.enabled = true; java.util.TimeZone.setDefault(tz) }

    private fun px(b: Bitmap, p: Pair<Int, Int>) = Look1Pixels.argb(b.getPixel(p.first, p.second))

    /** Samples one page: frozen pages against the base, Look 1 pages against the approved values and the base layout. */
    private fun page(m: String, p: Look1Page, look1: Boolean, b: Bitmap) {
        val l1 = if (m == "dark") Look1DarkRiyoColors else Look1LightRiyoColors
        val k = p.known.find(compose)!!
        val words = k.words() ?: k.config.getOrNull(SemanticsProperties.ContentDescription)
        assertEquals("$m ${p.name}: the named node's words", Look1Recorded.of("$m.${p.name}.known.words"), words.toString())
        p.ground?.let { s ->
            val got = px(b, s.place.at(s.node.find(compose)!!.boundsInWindow, dp))
            assertEquals("$m ${p.name} ground", if (look1) Look1Pixels.argb(l1.background.toArgb()) else Look1Recorded.of("$m.${p.name}.ground").substringAfter(' '), got)
        }
        p.card?.let { s ->
            val got = px(b, s.place.at(s.node.find(compose)!!.boundsInWindow, dp))
            assertEquals("$m ${p.name} card", if (look1) Look1Pixels.argb(l1.surface.toArgb()) else Look1Recorded.of("$m.${p.name}.card").substringAfter(' '), got)
        }
        fun r(x: Rect) = "${x.left.toInt()},${x.top.toInt()},${x.right.toInt()},${x.bottom.toInt()}"
        if (look1) {
            // Restated in the Look 2 build (Look 2 plan R5 P-41 (3)): the sampled elements' places from sheet R10 section 4.3, written
            // here (the 16 dp gutter, Lio's hero line at 18 dp, centred one-row titles), never recorded from the build. 180a4dcd's
            // exact bounds no longer hold, because the gutters, type and hero change by design. A named WEAKER restatement, accepted by
            // Master under the standing build delegation (CHOICE_LOG, 29 Nov): only the horizontal place is pinned; the vertical place
            // is dropped, because sheet R10 gives no vertical value for these elements and recording one from the build is forbidden.
            assertEquals("$m ${p.name}: ${Look2Places.errors(p.name, k.boundsInRoot, c = null, width = b.width.toFloat(), dp = dp)}", emptyList<String>(),
                Look2Places.errors(p.name, k.boundsInRoot, c = null, width = b.width.toFloat(), dp = dp))
            p.cardNode?.let { c -> assertEquals("$m ${p.name}: ${p.cardNodeKey}", emptyList<String>(),
                Look2Places.errors(p.name + "." + p.cardNodeKey, c.find(compose)!!.boundsInRoot, c = null, width = b.width.toFloat(), dp = dp)) }
        } else if (p.name == "tio") {
            // Restated in the Look 2 build (Look 2 plan R5 P-41 (5); the pins draft names it): the new bar is shorter, so the Tio
            // line sits exactly that much lower. Its words (above), its base bounds shifted down, its frozen ink present, and
            // the exact places of its fully covered ink pixels as recorded at the Look 2 base (count and mask hash). This is equal
            // on those pixels and drops the soft edge pixels and the ground, which the old hash held and which cannot survive the move.
            // P-41 (5b), Master's pin restatement (ruling 2, 3 Dec): the shift is the measured 18 px (6 dp), not the plan's 15 px
            // (5 dp). The plan took the base bar as 75 dp, from a 14 dp label line; the base's labelSmall (11 sp) renders a 15 dp line,
            // so the base bar is 76 dp and the 70 dp Look 2 bar is 6 dp shorter. Old value: base + 15f (top and bottom), runs 17 to 22.
            val base = Look1Recorded.of("$m.tio.known.boundsInRoot").split(',').map { it.toFloat() }
            val got = k.boundsInRoot
            val shift = 18f
            assertEquals("$m tio left", base[0], got.left, 1f); assertEquals("$m tio top", base[1] + shift, got.top, 1f)
            assertEquals("$m tio right", base[2], got.right, 1f); assertEquals("$m tio bottom", base[3] + shift, got.bottom, 1f)
            val ink = (if (m == "dark") DarkRiyoColors else LightRiyoColors).textPrimary.toArgb()
            assertTrue("$m tio: the frozen ink is present", ink in Look1Pixels.colours(b, k.boundsInWindow))
            val mask = com.riyo.app.look2.Look2Mask.of(b, k.boundsInWindow, ink)
            assertEquals("$m tio: ink-mask count, as at the Look 2 base", com.riyo.app.look2.Look2Recorded.of("$m.tio.mask.count"), mask.first.toString())
            assertEquals("$m tio: ink-mask hash, as at the Look 2 base", com.riyo.app.look2.Look2Recorded.of("$m.tio.mask.hash"), mask.second)
        } else {
            // The named clock-free line, pixel for pixel as at 180a4dcd.
            assertEquals("$m ${p.name}: the named line's pixels", Look1Recorded.of("$m.${p.name}.known.hash"), Look1Pixels.regionHash(b, k.boundsInWindow))
        }
    }

    /** Material switches by their bounds (52 x 32 dp): on, thumb 16 dp in from the right and track 42 dp in; off, thumb 36 dp in and track 12 dp in. */
    private fun switches(m: String, b: Bitmap, look1: Boolean, recordedPage: String?) {
        val l1 = if (m == "dark") Look1DarkRiyoColors else Look1LightRiyoColors
        val nodes = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState), useUnmergedTree = true).fetchSemanticsNodes()
            .filter { it.boundsInWindow.width > 0 && it.boundsInWindow.bottom <= b.height }
        assertTrue("$m: a switch is drawn", nodes.isNotEmpty())
        nodes.forEachIndexed { i, n ->
            val w = n.boundsInWindow; val cy = ((w.top + w.bottom) / 2).toInt()
            val on = n.config.getOrNull(SemanticsProperties.ToggleableState) == androidx.compose.ui.state.ToggleableState.On
            val thumb = px(b, (w.right - (if (on) 16 else 36) * dp).toInt() to cy)
            val track = px(b, (w.right - (if (on) 42 else 12) * dp).toInt() to cy)
            if (look1) {
                assertEquals("$m switch $i thumb", Look1Pixels.argb((if (on) l1.onPrimary else l1.outline).toArgb()), thumb)
                assertEquals("$m switch $i track", Look1Pixels.argb((if (on) l1.primary else l1.surfaceMuted).toArgb()), track)
            } else {
                val rec = Look1Recorded.of("$m.$recordedPage.toggle$i")
                assertEquals("$m switch $i thumb as at 180a4dcd", rec.substringAfter(if (on) "R-16=" else "R-36=").take(8), thumb)
                assertEquals("$m switch $i track as at 180a4dcd", rec.substringAfter(if (on) "R-42=" else "R-12=").take(8), track)
                val today = if (m == "dark") DarkRiyoColors else LightRiyoColors
                assertEquals(Look1Pixels.argb((if (on) today.onPrimary else today.outline).toArgb()), thumb)
            }
        }
    }

    private fun realApp(dark: Boolean) {
        val m = if (dark) "dark" else "light"
        Look1App.start(compose, dark)
        // The canary: a flat page-ground pixel on a frozen page must equal today's ground exactly, or capture is not working.
        val history = Look1Pages.frozen.first { it.name == "history" }
        Look1App.open(compose, Routes.HISTORY) { history.known.shown(compose) }
        val canary = Look1Pixels.capture(compose)
        val g = history.ground!!
        assertEquals("canary: pixel capture works (history ground)", Look1Pixels.argb((if (dark) DarkRiyoColors else LightRiyoColors).background.toArgb()),
            px(canary, g.place.at(g.node.find(compose)!!.boundsInWindow, dp)))
        // Back to Home, then the seven tabs.
        Look1App.open(compose, Routes.HOME) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag("nav-slot-0")).fetchSemanticsNodes().isNotEmpty() && Look1App.frozenShown(compose) }
        val tabPages = (Look1Pages.frozen + Look1Pages.look1).filter { it.slot != null }.associateBy { it.slot!! }
        for (i in 0..6) {
            compose.look1Resume()
            compose.onNodeWithTag("nav-slot-$i").performClick()
            val p = tabPages.getValue(i)
            // 131 build (Master's ruling 7, the unsteady Fio card sample): the capture waits for the page's sample nodes as well as
            // its known node. Fio's header ("How your attention moved today.") shows before SrioViewModel's state, which is built on
            // Dispatchers.Default in real time, so under load the bitmap was taken before the setup card ("Step 5 of 5") was
            // composed: the card node was then missing (run 21 dark, NullPointerException) or found after the capture (run 21
            // light, the ground colour FFF9F3E9 where the card's FFFCF8F2 belongs). The same samples, read only once they exist.
            compose.look1Settle(p.known, also = listOfNotNull(p.ground?.node, p.card?.node))
            page(m, p, i in setOf(2, 4, 5), Look1Pixels.stableCapture(compose))
        }
        for (p in (Look1Pages.frozen + Look1Pages.look1).filter { it.route != null }) {
            val look1 = p in Look1Pages.look1
            // A page of the other look first, so the page below is proved to be the new one (its look flips).
            if (look1) Look1App.open(compose, Routes.HISTORY) { Look1App.frozenShown(compose) } else Look1App.open(compose, Routes.SETTINGS) { Look1App.look1Shown(compose) }
            Look1App.open(compose, p.route!!.invoke()) { p.known.shown(compose) && listOfNotNull(p.ground?.node, p.card?.node).all { it.shown(compose) } &&
                (if (look1) Look1App.look1Shown(compose) else Look1App.frozenShown(compose)) }
            val b = Look1Pixels.stableCapture(compose)
            page(m, p, look1, b)
            if (p.name == "behaviour") switches(m, b, false, "behaviour")
        }
        // Privacy Center (Look 1): its switch rows, scrolled into view; Behaviour (frozen): as at 180a4dcd.
        for ((route, look1, rec) in listOf(Triple(Routes.PRIVACY, true, null), Triple(Routes.BEHAVIOUR, false, "behaviour.scrolled"))) {
            val p = (Look1Pages.frozen + Look1Pages.look1).first { it.route?.invoke() == route }
            Look1App.open(compose, Routes.HISTORY) { Look1App.frozenShown(compose) && Look1Pages.frozen.first { it.name == "history" }.known.shown(compose) }
            Look1App.open(compose, route) { p.known.shown(compose) }
            compose.look1Resume()
            compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState))
            compose.mainClock.advanceTimeBy(1_000); compose.mainClock.autoAdvance = false; compose.mainClock.advanceTimeBy(400); compose.waitForIdle()
            switches(m, Look1Pixels.stableCapture(compose), look1, rec)
        }
    }

    @Test fun realApp_light() = realApp(false)
    @Test fun realApp_dark() = realApp(true)

    /**
     * N6 point 1: the scene drawn with a given hour, and the bar over it, composed directly. Restated in the Look 2 build (Look 2
     * plan R5 P-41 (1) and (2), named in the plan's pins draft as a forced restatement): (1) the copy is the Look 2 items, and
     * the source check matches C-21's seven texts exactly; (2) the scene above H - 120 dp (above both the old and the new bar)
     * equals its hash recorded at the Look 2 base; the bar region is checked by values written here (each label's ink, the
     * icons' ink, the underline on the selected slot only, the disc); the fade and the wave are checked as source, because their
     * pixel positions move with the bar's height: RiyoComponents.kt's fade-and-wave block is byte-identical to the base's.
     * The old label hashes become colour-presence checks; that is the plan's named exception, forced by the new bar (C-3).
     */
    @Test fun theBarOverTheScene_givenHours_asLook2Draws() {
        val items = com.riyo.app.look2.LOOK2_ITEMS
        val app = Look1Source.src("ui/RiyoApp.kt")
        listOf("SPIO, \"DIO\", com.riyo.app.ui.design.RiyoLucide.BellRing, spoken = \"Dio\"", "SRIO, \"FIO\", com.riyo.app.ui.design.RiyoLucide.Focus, spoken = \"Fio\"",
            "LIO, \"LIO\", com.riyo.app.ui.design.RiyoLucide.Sun, spoken = \"Lio\"", "HOME, \"Home\", com.riyo.app.ui.design.RiyoLucide.House, spoken = \"Home\"",
            "MIO, \"MIO\", com.riyo.app.ui.design.RiyoLucide.Wallet, spoken = \"Mio\"", "RIO, \"RIO\", com.riyo.app.ui.design.RiyoLucide.Users, spoken = \"Rio\"",
            "TRIO, \"TIO\", com.riyo.app.ui.design.RiyoLucide.Network, spoken = \"Tio\"").forEach { assertTrue(it, app.contains("com.riyo.app.ui.design.RiyoNavItem(Routes.$it)")) }
        // The fade and the wave as source (OC-13 (a)): byte-identical to the base's RiyoComponents.kt:446-461.
        val base = com.riyo.app.look2.Look2Source.resource("base_RiyoComponents_446-461.txt")
        assertEquals("87bf7966221ac4c343d07240c8bfe47a9e38b76e0fb9e86b944e6c96c731e367", Look1Source.sha256(base))
        assertTrue("the fade and the wave are the base's, byte for byte", Look1Source.src("ui/design/RiyoComponents.kt").contains(base.readText()))
        data class Combo(val dark: Boolean, val style: SceneStyle, val hour: Float)
        val combos = listOf(false, true).flatMap { d -> listOf(SceneStyle.HOME, SceneStyle.DIO).flatMap { s -> listOf(3f, 6.5f, 12f, 18.5f).map { Combo(d, s, it) } } }
        val state = mutableStateOf(combos.first())
        compose.setContent {
            val c by state
            RiyoTheme(dark = c.dark) {
                Box(Modifier.fillMaxSize()) {
                    LiveHomeScene(hour = c.hour, dark = c.dark, animate = false, style = c.style)
                    Box(Modifier.align(Alignment.BottomCenter)) {
                        RiyoBottomNav(items, if (c.style == SceneStyle.HOME) Routes.HOME else Routes.SPIO, onSelect = {}, modifier = Modifier.testTag("look1-bar"), overScene = true)
                    }
                }
            }
        }
        for (c in combos) {
            compose.runOnIdle { state.value = c }
            compose.waitForIdle(); compose.mainClock.advanceTimeBy(400); compose.waitForIdle()
            val b = Look1Pixels.capture(compose)
            val k = "scene.${if (c.dark) "dark" else "light"}.${c.style}.${c.hour}"
            val above = Rect(0f, 0f, b.width.toFloat(), b.height - 120 * dp)
            assertEquals("$k: the scene above the bar, as at the Look 2 base", com.riyo.app.look2.Look2Recorded.of("$k.aboveBar.hash"), Look1Pixels.regionHash(b, above))
            val pal = com.riyo.app.ui.theme.RiyoBarPalette.look2(c.dark)
            val sel = if (c.style == SceneStyle.HOME) 3 else 0
            for (j in 0..6) {
                val label = compose.onAllNodes(SemanticsMatcher.expectValue(com.riyo.app.ui.theme.RiyoBarLabelKey, Look1Pages.labels[j]), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInWindow
                val ink = when { j == sel -> pal.selected; j == 3 -> pal.homeLabel; else -> pal.unselected }
                assertTrue("$k label $j ink", ink.toArgb() in Look1Pixels.colours(b, label))
                val icon = compose.onNodeWithTag("nav-icon-$j", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
                val iconInk = when { j == 3 -> pal.house; j == sel -> pal.selected; else -> pal.unselected }
                assertTrue("$k icon $j ink", iconInk.toArgb() in Look1Pixels.colours(b, icon))
                val u = compose.onNodeWithTag("nav-underline-$j", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
                val uPx = b.getPixel(((u.left + u.right) / 2).toInt(), ((u.top + u.bottom) / 2).toInt())
                assertEquals("$k underline $j only on the selected slot", j == sel, uPx == pal.underline.toArgb())
            }
            val disc = compose.onNodeWithTag("nav-disc", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
            assertEquals("$k disc", Look1Pixels.argb(pal.disc.toArgb()), px(b, (disc.left + 4 * dp).toInt() to ((disc.top + disc.bottom) / 2).toInt()))
        }
    }
}


/**
 * Look 2 plan R5 P-41 (3): where sheet R10 section 4.3 puts each sampled element, horizontally, at 3 px per dp on the 393 dp test
 * screen. Start-aligned elements sit on the 16 dp gutter (Lio's hero line 18 dp from the screen edge, inside the full-bleed hero);
 * one-row titles are centred (those with today's 4 dp start padding beside a 44 dp back box sit 2 dp right of centre).
 */
internal object Look2Places {
    fun errors(name: String, x: Rect, c: Any?, width: Float, dp: Float): List<String> {
        val out = mutableListOf<String>()
        fun left(wantDp: Float) { if (kotlin.math.abs(x.left - wantDp * dp) > 1f) out += "left ${x.left / dp} dp, wants $wantDp" }
        fun centre(offsetDp: Float) { val cx = (x.left + x.right) / 2; if (kotlin.math.abs(cx - (width / 2 + offsetDp * dp)) > 1.5f) out += "centre ${cx / dp} dp, wants ${width / 2 / dp + offsetDp}" }
        when (name) {
            "lio" -> left(18f)
            "rio" -> left(16f)
            "mio" -> left(16f)
            "rio-dates", "rio-people", "rio-add" -> centre(2f)
            "settings", "privacy" -> centre(0f)
            // MIO Home's tiles (MB-2's drawing, in the 130 base): two tiles 12 dp apart in the 16 dp gutters, each word centred in
            // its tile. The Subscriptions word's centre is the left tile's centre (corrected at the 131 rebase: the earlier "left 32"
            // was read from the pre-MB-2-fix base 7d6cb79d).
            "mio.cardNode" -> { val tile = (width / dp - 16f * 2 - 12f) / 2; centre(16f + tile / 2 - width / dp / 2) }
            "rio-add.cardNode" -> left(16f)
            else -> if (x.left < 16f * dp - 1f || x.right > width - 16f * dp + 1f) out += "outside the 16 dp gutters"
        }
        return out
    }
}

