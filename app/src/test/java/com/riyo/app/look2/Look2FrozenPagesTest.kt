package com.riyo.app.look2

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riyo.app.look1.Look1App
import com.riyo.app.look1.Look1Pixels
import com.riyo.app.ui.theme.LightRiyoColors
import com.riyo.app.ui.theme.Manrope
import com.riyo.app.ui.theme.RiyoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * L2-T8 (Look 2 plan R5 section 4; sheet R10 test 8): Dio, Fio, Tio and Home compose as today apart from the bar. Their N6 content
 * samples are Look1PixelTest's, still checked against Look1Recorded (Tio's line as P-41 (5) restates it). Every shared component
 * keeps today's drawing on TODAY: each TODAY body is the base's, line for line, after Look 2's early domain branch (a source
 * check against hashed copies of the base files), and a fixed pixel sample of each, recorded at the base, is drawn again.
 */
class Look2FrozenPagesTest {
    private val bases = mapOf(
        "ui/design/RiyoComponents.kt" to ("base_RiyoComponents.kt.txt" to "069316dc0f780b0e411c1a595d325120c7a40e28b93527645f56c8e49f226ae7"),
        "ui/screens/Common.kt" to ("base_Common.kt.txt" to "f9809d41784b689ffa5774c8136ac8ca73ffc1de1a51b2f2255d190659ac518b"),
        "ui/components/Components.kt" to ("base_Components.kt.txt" to "47d53eb9dee0275db62e9418999d68ab05679da4117e81745a321ca287cbc0d1"),
    )
    private val functions = mapOf(
        "ui/design/RiyoComponents.kt" to listOf("fun RiyoSectionHeader(", "fun RiyoPrimaryButton(", "fun RiyoSecondaryButton(", "fun RiyoTertiaryButton(",
            "fun RiyoChip(", "fun RiyoSegmented(", "fun RiyoEmptyState(", "fun RiyoErrorState(", "fun RiyoSettingsRow(", "fun RiyoToggleRow(",
            "fun RiyoIconButton(glyph: RiyoGlyph"),
        "ui/screens/Common.kt" to listOf("fun RiyoScaffold("),
        "ui/components/Components.kt" to listOf("fun RiyoCard(", "fun SectionLabel("),
    )

    /** A function's body from its first body line after the signature's `) {` to its closing brace. */
    private fun body(text: String, sig: String): String {
        val a = text.indexOf(sig); require(a >= 0) { sig }
        val open = text.indexOf(") {\n", a) + 4
        return text.substring(open, text.indexOf("\n}\n", open))
    }

    /** The TODAY path is the base's: the base body is the tip body's tail (Look 2 only adds its early branch in front). */
    internal fun todayPathErrors(tipText: (String) -> String): List<String> = functions.flatMap { (file, sigs) ->
        val base = Look2Source.resource(bases.getValue(file).first).readText()
        sigs.mapNotNull { sig -> if (!body(tipText(file), sig).endsWith(body(base, sig))) "$file $sig: the TODAY path changed" else null }
    }

    @Test fun theBaseCopiesAreTheBase() {
        bases.values.forEach { (res, sha) -> assertEquals(res, sha, Look2Source.sha256(Look2Source.resource(res))) }
    }

    @Test fun everySharedComponent_keepsTodaysPath_onTodayRoutes() {
        assertEquals(emptyList<String>(), todayPathErrors { Look2Source.src(it) })
    }

    @Test fun control_aPlanted1dpGutterChangeInTodaysScaffold_fails() {
        val errs = todayPathErrors { f -> Look2Source.src(f).let { if (f == "ui/screens/Common.kt") it.replace("start = RiyoSpacing.gutter, end = RiyoSpacing.gutter,", "start = RiyoSpacing.gutter + 1.dp, end = RiyoSpacing.gutter,") else it } }
        assertEquals(listOf("ui/screens/Common.kt fun RiyoScaffold(: the TODAY path changed"), errs)
    }
}

/**
 * P-41 (5)'s controls, in one host (plan R5): the SemiBold line drawn at y and at y + 15 px gives equal masks (the whole-pixel
 * shift keeps the fully covered glyph pixels); the same line in Bold gives a different mask. If either fails, the builder stops and
 * asks (Manrope is one variable font; the Bold control relies on Robolectric's native graphics honouring the weight axis [FM]).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look2TioMaskControlTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    /** One composition per test (a second setContent throws); the line's place and weight are state. */
    private val line = androidx.compose.runtime.mutableStateOf(30 to false)

    private fun show() {
        compose.setContent {
            val (top, bold) = line.value
            RiyoTheme(dark = false) {
                Box(Modifier.padding(top = (top / 3f).dp)) {
                    Text("Grow your Tio", fontFamily = Manrope, fontSize = 22.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold,
                        color = LightRiyoColors.textPrimary, modifier = Modifier.testTag("line"))
                }
            }
        }
    }

    private fun mask(top: Int, bold: Boolean): Pair<Int, String> {
        compose.runOnIdle { line.value = top to bold }
        compose.waitForIdle()
        val r = compose.onNodeWithTag("line").fetchSemanticsNode().boundsInWindow
        return Look2Mask.of(Look1Pixels.capture(compose), r, LightRiyoColors.textPrimary.toArgb())
    }

    @Test fun positive_aWholePixelShift_keepsTheMask() { show(); assertEquals(mask(30, false), mask(45, false)) }
    @Test fun negative_bold_changesTheMask() { show(); assertNotEquals(mask(30, false), mask(30, true)) }
}

/**
 * The base recorder (Look 2 plan R5 section 8 step 1). Run by the builder ON THE BASE COMMIT, before any Look 2 edit, with
 * -Dlook2.record=true; it uses only APIs the base has (RiyoBottomNav with glyph items, LiveHomeScene, the Look 1 pixel support),
 * so this file and Look2Support.kt can be copied to the base and run there. It prints the values for Look2Recorded. It never runs
 * in the normal suite.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look2BaseRecorder {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun recordTheSceneAboveTheBar() {
        assumeTrue("run only to record at the base", System.getProperty("look2.record") == "true")
        val items = listOf(com.riyo.app.ui.design.RiyoNavItem(com.riyo.app.ui.Routes.SPIO, "Dio", com.riyo.app.ui.design.RiyoGlyphs.Spaces))
        val combos = listOf(false, true).flatMap { d -> listOf(com.riyo.app.ui.design.SceneStyle.HOME, com.riyo.app.ui.design.SceneStyle.DIO).flatMap { s -> listOf(3f, 6.5f, 12f, 18.5f).map { Triple(d, s, it) } } }
        val state = androidx.compose.runtime.mutableStateOf(combos.first())
        compose.setContent {
            val c = state.value
            RiyoTheme(dark = c.first) {
                Box(androidx.compose.ui.Modifier.padding(0.dp)) {
                    com.riyo.app.ui.design.LiveHomeScene(hour = c.third, dark = c.first, animate = false, style = c.second)
                    Box(androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.BottomCenter)) {
                        com.riyo.app.ui.design.RiyoBottomNav(items, null, onSelect = {}, overScene = true)
                    }
                }
            }
        }
        for (c in combos) {
            compose.runOnIdle { state.value = c }
            compose.waitForIdle(); compose.mainClock.advanceTimeBy(400); compose.waitForIdle()
            val b = Look1Pixels.capture(compose)
            val k = "scene.${if (c.first) "dark" else "light"}.${c.second}.${c.third}"
            println("LOOK2-RECORD \"$k.aboveBar.hash\" to \"${Look1Pixels.regionHash(b, Rect(0f, 0f, b.width.toFloat(), b.height - 120 * 3f))}\",")
        }
    }

    @Test fun recordTheTioMask_light() = recordTheTioMask(false)
    @Test fun recordTheTioMask_dark() = recordTheTioMask(true)

    private fun recordTheTioMask(dark: Boolean) {
        assumeTrue("run only to record at the base", System.getProperty("look2.record") == "true")
        run {
            Look1App.start(compose, dark)
            compose.onNodeWithTag("nav-slot-6").performClick()
            compose.mainClock.advanceTimeBy(2_000); compose.waitForIdle()
            val n = compose.onAllNodes(androidx.compose.ui.test.hasText("Grow your Tio"), useUnmergedTree = true).fetchSemanticsNodes().first()
            val ink = (if (dark) com.riyo.app.ui.theme.DarkRiyoColors else LightRiyoColors).textPrimary.toArgb()
            val m = Look2Mask.of(Look1Pixels.stableCapture(compose), n.boundsInWindow, ink)
            val mode = if (dark) "dark" else "light"
            println("LOOK2-RECORD \"$mode.tio.mask.count\" to \"${m.first}\", \"$mode.tio.mask.hash\" to \"${m.second}\",")
            assertTrue(m.first > 0)
        }
    }
}

/**
 * Look 2 plan R5 P-41 (5): the exact-ink mask of a region: the sorted (x, y) places, relative to the region's top-left, of the
 * pixels whose colour is exactly [ink]; its count and its sha256. Kept in this file so the recorder runs at the base unchanged.
 */
internal object Look2Mask {
    fun of(b: android.graphics.Bitmap, r: Rect, ink: Int): Pair<Int, String> {
        val pts = mutableListOf<String>()
        val x0 = r.left.toInt(); val y0 = r.top.toInt()
        for (y in y0 until r.bottom.toInt().coerceAtMost(b.height)) for (x in x0 until r.right.toInt().coerceAtMost(b.width))
            if (b.getPixel(x, y) == ink) pts += "${x - x0},${y - y0}"
        return pts.size to com.riyo.app.look1.Look1Source.sha256(pts.joinToString(";"))
    }
}
