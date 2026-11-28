package com.riyo.app.rio.circles

import androidx.compose.ui.graphics.Color
import com.riyo.app.ui.theme.RioCircleTones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * Circles phase 0 R4, T-K1, with the values Q12 (b) gives the RIO Circle card (R5's exact values, RioCircleTones; Master's recorded
 * choice for the build): every text and control pair the card draws passes WCAG 2.x (4.5:1 for words, 3:1 for icons, edges and
 * rings), in light and in dark. The owner's Look 2 answer "Closest passing colour" would replace a value that failed; by section
 * 8a's computation none fails, so none is replaced, and this test fails (naming the pair) if one ever did. The decorative pairs are
 * reported, not asserted. Plain JVM.
 */
class RioCirclePictureContrastTest {
    private fun channel(c: Float): Double = if (c <= 0.03928f) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    private fun luminance(c: Color): Double = 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
    private fun ratio(a: Color, b: Color): Double {
        val la = luminance(a); val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }
    private fun r2(x: Double) = Math.round(x * 100) / 100.0

    private class Theme(val name: String, val card: Color, val heroTop: Color, val outlineStrong: Color, val canvas: Color, val avatar: Color,
                        val t1: Color, val t2: Color, val brand: Color, val onBrand: Color, val tintAccent: Color, val muted: Color, val arc: Color)

    private val light = with(RioCircleTones) { Theme("light", cardLight, heroTopLight, outlineStrongLight, canvasLight, avatarLight, t1Light, t2Light, brandLight, onBrandLight, tintAccentLight, mutedLight, arcLight) }
    private val dark = with(RioCircleTones) { Theme("dark", cardDark, heroTopDark, outlineStrongDark, canvasDark, avatarDark, t1Dark, t2Dark, brandDark, onBrandDark, tintAccentDark, mutedDark, arcDark) }

    @Test fun t_k1_everyTextAndControlPairOfTheCardPasses_inLightAndDark_andNothingWasReplaced() {
        val expected = mapOf(
            // pair to (light, dark), section 8a's computed ratios (R4)
            "initials on the person mark" to (7.23 to 9.56),
            "circle names on the card" to (9.57 to 13.78),
            "circle names on the card top" to (8.45 to 13.06),
            "captions and Free place on the card" to (6.63 to 8.21),
            "captions and Free place on the card top" to (5.85 to 7.78),
            "the + and Show as a list on the card" to (4.93 to 5.89),
            "the move bar's words on its ground" to (9.11 to 11.82),
            "Done's words on its fill" to (5.26 to 6.71),
            "Cancel's and Make a circle's words on their ground" to (7.01 to 11.29),
            "the mark edge against the card" to (3.80 to 4.01),
            "the mark edge against the card top" to (3.35 to 3.80),
            "the free place edge against its fill" to (3.58 to 4.56),
            "the moving ring against the card" to (4.93 to 5.89),
            "the moving ring against the card top" to (4.35 to 5.58),
            "the emblem's ring and dot on its disc" to (5.26 to 6.71),
            "the emblem's disc against its ground ring" to (4.93 to 5.89),
            "RIO-01-NC: the 56 emblem's disc against the card top" to (4.35 to 5.58),
        )
        listOf(light, dark).forEach { t ->
            val words = mapOf(
                "initials on the person mark" to ratio(t.t1, t.avatar),
                "circle names on the card" to ratio(t.t1, t.card),
                "circle names on the card top" to ratio(t.t1, t.heroTop),
                "captions and Free place on the card" to ratio(t.t2, t.card),
                "captions and Free place on the card top" to ratio(t.t2, t.heroTop),
                "the + and Show as a list on the card" to ratio(t.brand, t.card),
                "the move bar's words on its ground" to ratio(t.t1, t.tintAccent),
                "Done's words on its fill" to ratio(t.onBrand, t.brand),
                "Cancel's and Make a circle's words on their ground" to ratio(t.t1, t.muted),
            )
            val controls = mapOf(
                "the mark edge against the card" to ratio(t.outlineStrong, t.card),
                "the mark edge against the card top" to ratio(t.outlineStrong, t.heroTop),
                "the free place edge against its fill" to ratio(t.outlineStrong, t.canvas),
                "the moving ring against the card" to ratio(t.brand, t.card),
                "the moving ring against the card top" to ratio(t.brand, t.heroTop),
                "the emblem's ring and dot on its disc" to ratio(t.onBrand, t.brand),
                "the emblem's disc against its ground ring" to ratio(t.brand, t.card),
                "RIO-01-NC: the 56 emblem's disc against the card top" to ratio(t.brand, t.heroTop),
            )
            words.forEach { (pair, r) -> assertTrue("${t.name}: $pair is ${r2(r)}:1, under 4.5:1 (closest passing colour needed)", r >= 4.5) }
            controls.forEach { (pair, r) -> assertTrue("${t.name}: $pair is ${r2(r)}:1, under 3:1 (closest passing colour needed)", r >= 3.0) }
            (words + controls).forEach { (pair, r) ->
                val want = expected.getValue(pair).let { if (t === light) it.first else it.second }
                assertEquals("${t.name}: $pair as section 8a computed it", want, r2(r), 0.011)
            }
            // Reported, not asserted (decorative, the owner's Q-12; or carried by the initials).
            println("T-K1 ${t.name}: person mark against the circle mark ${r2(ratio(t.avatar, t.card))}; arcs against the card ${r2(ratio(t.arc, t.card))}, " +
                "the card top ${r2(ratio(t.arc, t.heroTop))}; mark edge over an arc ${r2(ratio(t.outlineStrong, t.arc))}; free place fill against the card ${r2(ratio(t.canvas, t.card))}")
        }
    }
}
