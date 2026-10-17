package com.riyo.app.ui.dio.dial

import androidx.compose.ui.graphics.Color
import com.riyo.app.domain.engine.dio.dial.DialBand
import com.riyo.app.domain.engine.dio.dial.DialTone
import com.riyo.app.ui.theme.RiyoColors

/**
 * DIO DAY DIAL colours (PROTOTYPE ONLY), chosen per theme from Riyo's tokens so every mark holds at least 3:1 against the
 * background (DialPaletteTest measures it from the real tokens). The pale "sun" and "sand" are fine on the dark ground but
 * vanish on cream, so in light mode the same roles read from the deeper tokens (warning, safety, primary, brown).
 */
object DialPalette {
    /** Strength of an arc at rest, by band (inner is strongest). Light mode keeps every band >= 3:1, so its steps are small. */
    fun restAlpha(band: DialBand, dark: Boolean): Float = when (band) {
        DialBand.NEEDS_YOU -> 1f
        DialBand.ON_ITS_WAY -> if (dark) 0.9f else 0.95f
        DialBand.SETTLED -> if (dark) 0.75f else 0.9f
    }
    /** Strength of the dashed run to a due time (a promise, not a fact, so a little lighter than the arc). */
    fun dueAlpha(dark: Boolean): Float = if (dark) 0.8f else 0.9f

    fun tone(tone: DialTone, c: RiyoColors): Color = if (c.isDark) when (tone) {
        DialTone.AMBER -> c.sun
        DialTone.CORAL -> c.coral
        DialTone.TEAL -> c.teal
        DialTone.SAND -> c.sand
    } else when (tone) {
        DialTone.AMBER -> c.warning
        DialTone.CORAL -> c.safety
        DialTone.TEAL -> c.primary
        DialTone.SAND -> c.brown
    }

    /** Fog hatch line colour (before its alpha); thin lines need more strength on the light ground. */
    fun hatch(c: RiyoColors): Color = c.textSecondary.copy(alpha = if (c.isDark) 0.45f else 0.7f)
    fun fogFill(c: RiyoColors): Color = c.textSecondary.copy(alpha = 0.07f)
    /** The warm "what changed" wedge and its dashed edge. */
    fun wedgeFill(c: RiyoColors): Color = tone(DialTone.SAND, c).copy(alpha = if (c.isDark) 0.11f else 0.14f)
    fun wedgeEdge(c: RiyoColors): Color = tone(DialTone.SAND, c).copy(alpha = 0.8f)
    /** Rim notch and marker dot at the centre of a fog window: the sand/brown token, distinct from the grey hatch. */
    fun notch(c: RiyoColors): Color = tone(DialTone.SAND, c)
    /** The four guide circles (44/77/108/130): decor, but findable (>= 1.6:1 in both themes, measured in DialPaletteTest). */
    fun guide(c: RiyoColors): Color = c.textPrimary.copy(alpha = if (c.isDark) 0.19f else 0.30f)
    /** The fainter per-lane guides. */
    fun laneGuide(c: RiyoColors): Color = c.textPrimary.copy(alpha = if (c.isDark) 0.05f else 0.10f)
}
