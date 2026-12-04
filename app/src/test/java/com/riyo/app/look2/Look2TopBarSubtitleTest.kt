package com.riyo.app.look2

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.riyo.app.ui.design.RiyoDomainTopBar
import com.riyo.app.ui.theme.RiyoDomain
import com.riyo.app.ui.theme.RiyoDomainScope
import com.riyo.app.ui.theme.RiyoMetricsFor
import com.riyo.app.ui.theme.RiyoTheme
import com.riyo.app.ui.theme.riyoDomainColors
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Re-check R1 finding F2: the inner-page subtitle is never cut. At 9dc12210 RiyoDomainTopBar drew it with one line and an
 * ellipsis, so Settings read "How Riyo behaves. Everything you see lives on its ow…". At the base (Common.kt) it wrapped, and no
 * approved Look 2 drawing gives it one line (sheet R10 E-08 and M-02 set its type only). The real Settings subtitle, on every
 * Look 2 domain, light and dark, at the phone width: its whole text is laid out, over more than one line, with no line cut.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE) // real text measuring, as the pixel tests use
class Look2TopBarSubtitleTest {
    @get:Rule val compose = createComposeRule()

    private val subtitle = "How Riyo behaves. Everything you see lives on its own page."

    private fun layout(words: String = subtitle): TextLayoutResult {
        val out = mutableListOf<TextLayoutResult>()
        compose.onNode(hasText(words)).fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!.invoke(out)
        return out.single()
    }

    /** What is wrong with the laid-out subtitle: a cut line, an ellipsis, or a missing word. Empty when it is whole. */
    internal fun faults(r: TextLayoutResult, text: String): List<String> = buildList {
        if (r.layoutInput.text.text != text) add("the text is not the subtitle")
        // A line is cut when its ink reaches past the drawn box (read from each line's own edges; Compose's hasVisualOverflow also
        // counts the paragraph's layout width, which for start-aligned text is the full constraint even when every glyph fits).
        (0 until r.lineCount).filter { r.getLineRight(it) > r.size.width + 0.5f || r.getLineLeft(it) < -0.5f || r.getLineBottom(it) > r.size.height + 0.5f }
            .forEach { add("line $it is cut (right ${r.getLineRight(it)}, bottom ${r.getLineBottom(it)}, box ${r.size})") }
        if ((0 until r.lineCount).any { r.isLineEllipsized(it) }) add("an ellipsis")
        if (r.lineCount < 1 || r.getLineEnd(r.lineCount - 1, visibleEnd = true) != text.length) add("not every character is laid out")
    }

    /** The real Settings subtitle, and a longer one that cannot fit on one line, on every Look 2 domain, light and dark. */
    @Test fun theSubtitle_wrapsWhole_onEveryLook2Domain_lightAndDark() {
        val long = "$subtitle Every word of a longer subtitle is shown too, on as many lines as it needs."
        var case by androidx.compose.runtime.mutableStateOf(Triple(RiyoDomain.RIO, false, subtitle))
        compose.setContent {
            val (d, dark, words) = case
            RiyoTheme(dark = dark) {
                RiyoDomainScope(d) {
                    RiyoDomainTopBar("Settings", words, onBack = {}, m = RiyoMetricsFor(d)!!, secondText = riyoDomainColors(d, dark)!!.secondText)
                }
            }
        }
        val got = linkedMapOf<String, List<String>>()
        val lines = linkedMapOf<String, Int>()
        for (words in listOf(subtitle, long)) for (d in listOf(RiyoDomain.LIO, RiyoDomain.RIO, RiyoDomain.MIO, RiyoDomain.SHARED)) for (dark in listOf(false, true)) {
            compose.runOnIdle { case = Triple(d, dark, words) }
            compose.waitForIdle()
            val r = layout(words)
            val k = "${if (words == long) "long" else "Settings"} $d ${if (dark) "dark" else "light"}"
            got[k] = faults(r, words)
            lines[k] = r.lineCount
        }
        assertEquals("the subtitle is whole: every word laid out, no ellipsis, no cut line ($lines lines)", got.keys.associateWith { emptyList<String>() }, got)
        assertEquals("the longer subtitle wraps onto more than one line, as at the base: $lines", emptyList<String>(),
            lines.filter { (k, n) -> k.startsWith("long") && n < 2 }.keys.toList())
        assertEquals("the Settings subtitle wraps where one line is too narrow (it was cut on the device at 9dc12210): $lines", emptyList<String>(),
            lines.filter { (k, n) -> k.startsWith("Settings") && !k.contains("LIO") && n < 2 }.keys.toList())
    }

    /** Negative control: the checker reports a subtitle drawn as 9dc12210 drew it (one line, an ellipsis). */
    @Test fun control_aOneLineEllipsizedSubtitle_isCaught() {
        compose.setContent {
            RiyoTheme(dark = false) {
                androidx.compose.material3.Text(subtitle, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    style = RiyoMetricsFor(RiyoDomain.RIO)!!.topBarSubtitle, modifier = androidx.compose.ui.Modifier.width(300.dp))
            }
        }
        compose.waitForIdle()
        val f = faults(layout(), subtitle)
        assertEquals(true, f.contains("an ellipsis") && f.contains("not every character is laid out"))
    }

}
