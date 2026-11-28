package com.riyo.app.look1

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import com.riyo.app.ui.design.RiyoAmbient
import com.riyo.app.ui.lio.MomentCapture
import com.riyo.app.ui.theme.RiyoLook
import com.riyo.app.ui.theme.RiyoTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** N11 (plan R3; f.1 "Lio's green replaced by Lio's terracotta accent", Q8 (c)): the source part. */
class Look1LioAccentTest {
    @Test fun lioGreen_isNamedOnlyByItsOwnDeclaration_whichStaysAsWritten() {
        val lio = java.io.File(Look1Source.main, "ui/lio").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        val uses = lio.flatMap { f -> f.readLines().withIndex().filter { (_, l) -> Regex("""\bLioGreen\b""").containsMatchIn(l.substringBefore("//")) }.map { f.name to it.value.trim() } }
        assertEquals(listOf("LioCards.kt" to "val LioGreen = Color(0xFF6FBF8F)"), uses)
        // Outside ui/lio nothing names it either.
        Look1Source.main.walkTopDown().filter { it.isFile && it.extension == "kt" && !it.invariantSeparatorsPath.contains("/ui/lio/") }
            .forEach { assertFalse(it.name, Regex("""\bLioGreen\b""").containsMatchIn(it.readText())) }
    }

    @Test fun theGlyph_theFieldEdge_andTheSelectedTint_readLiosAccent() {
        val screen = Look1Source.src("ui/lio/LioScreen.kt")
        assertTrue(screen.contains("com.riyo.app.ui.design.RiyoIcon(m.glyph(), l.accent, size = 26.dp)"))
        val capture = Look1Source.src("ui/lio/MomentCapture.kt")
        assertTrue(capture.contains("focusedBorderColor = accent,"))
        assertTrue(capture.contains("animateColorAsState(if (selected) accent else c.textSecondary, tween(260), label = \"tint\")"))
        assertEquals("every read of the accent is made in composition (lioLook())", 3, Regex("""val accent = lioLook\(\)\.accent""").findAll(capture).count())
    }

    /**
     * Restated in the Look 2 build (Look 2 plan R5 P-37), in two parts. (1) The colour sets, lioLook() and LioFill (from
     * `data class LioLookColors(` to the LioFill line) are byte-identical to 180a4dcd, by that region's sha256. (2) The whole file
     * equals the Look 2 tip's text, whose diff against 180a4dcd is listed in the build report and re-checked (the Look 2 hunks
     * only: the well icon, the card and button shadows, the row padding, the section title's tracking, the hero, and the
     * pointer nodes outside the clip). 180a4dcd's whole-file sha256 is kept as a record.
     */
    @Test fun lioLook_colourRegionIsByteIdenticalTo180a4dcd_andTheFileIsTheLook2Tips() {
        val t = Look1Source.src("ui/lio/LioLook.kt")
        val a = t.indexOf("@Immutable\ndata class LioLookColors("); val b = t.indexOf("\n", t.indexOf("internal val LioFill:")) + 1
        assertTrue(a >= 0 && b > a)
        assertEquals("the colour sets, lioLook and LioFill, as at 180a4dcd", "3a31b85aa3e3f76b811c08b75c032f3c6f080acb110b879b172d007deb4ffd90", Look1Source.sha256(t.substring(a, b)))
        assertEquals("the whole file, as at the Look 2 tip", LIOLOOK_KT_SHA256_LOOK2, Look1Source.sha256(java.io.File(Look1Source.main, "ui/lio/LioLook.kt")))
        assertEquals("a81d05fa2bf581c5c5b0e56df62ee6bd3f13fd7232a39c4b392874f44ec6aec6", Look1Recorded.LIOLOOK_KT_SHA256)
    }

    private val LIOLOOK_KT_SHA256_LOOK2 = "a9d9e7adb0a87cb6fa979af43f408b5d855e07a41a67816ab08e7bffa28bdbda"
}

/**
 * N11, UI part (and N6's Lio accent sample): in Moment capture, drawn as on the Lio page, the focused field edge and the chosen
 * meaning's glyph are Lio's accent, #B96F55 light / #C27150 dark, and never today's green.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look1LioAccentUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @Before fun still() { RiyoAmbient.enabled = false }
    @After fun restore() { RiyoAmbient.enabled = true }

    private fun check(dark: Boolean) {
        val accent = if (dark) 0xFFC27150.toInt() else 0xFFB96F55.toInt()
        val green = 0xFF6FBF8F.toInt()
        compose.setContent { RiyoTheme(dark = dark, look = RiyoLook.LOOK1) { MomentCapture(onBack = {}, onRemember = { _, _, _ -> }) } }
        compose.waitForIdle()
        compose.onAllNodes(hasContentDescription("Pause, a pause in the day")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_000); compose.waitForIdle()
        val field = SemanticsMatcher.keyIsDefined(SemanticsActions.SetText)
        compose.waitUntil(10_000) { compose.onAllNodes(field).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(field).onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_000); compose.waitForIdle()
        val b = Look1Pixels.capture(compose)
        // The focused field's edge: 2 dp at the field's left side, at its vertical centre.
        val f = compose.onAllNodes(field).onFirst().fetchSemanticsNode().boundsInWindow
        val edge = b.getPixel((f.left + 3).toInt(), ((f.top + f.bottom) / 2).toInt())
        assertEquals("focused field edge", Look1Pixels.argb(accent), Look1Pixels.argb(edge))
        // The chosen meaning's glyph (24 dp, centred in the tile's 56 dp light): its stroke pixels are the accent.
        val tile = compose.onAllNodes(hasContentDescription("Pause, a pause in the day")).onFirst().fetchSemanticsNode().boundsInWindow
        val cx = (tile.left + tile.right) / 2; val dp = 3f
        val glyph = Rect(cx - 12 * dp, tile.top + 6 * dp + 16 * dp, cx + 12 * dp, tile.top + 6 * dp + 40 * dp)
        val cs = Look1Pixels.colours(b, glyph)
        assertTrue("the glyph is drawn in Lio's accent ${Look1Pixels.argb(accent)}", accent in cs)
        assertFalse("today's green is not drawn", green in cs)
    }

    @Test fun light() = check(false)
    @Test fun dark() = check(true)
}
