package com.riyo.app.ui.dio.dial

import com.riyo.app.domain.engine.dio.dial.DialBand
import com.riyo.app.domain.engine.dio.dial.DialTone
import com.riyo.app.ui.dio.freeze.DioContrast
import com.riyo.app.ui.theme.DarkRiyoColors
import com.riyo.app.ui.theme.LightRiyoColors
import com.riyo.app.ui.theme.RiyoColors
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every mark of the dial holds >= 3:1 against the dial background in both themes, measured from the real tokens. */
class DialPaletteTest {
    private fun ratios(c: RiyoColors): Map<String, Double> {
        val bg = c.background
        val out = linkedMapOf<String, Double>()
        for (tone in DialTone.entries) {
            val base = DialPalette.tone(tone, c)
            for (band in DialBand.entries) out["${tone.name}@${band.name}"] = DioContrast.ratio(base.copy(alpha = DialPalette.restAlpha(band, c.isDark)), bg)
            out["${tone.name} dashed due"] = DioContrast.ratio(base.copy(alpha = DialPalette.dueAlpha(c.isDark)), bg)
        }
        out["hatch"] = DioContrast.ratio(DialPalette.hatch(c), bg)
        out["fog notch"] = DioContrast.ratio(DialPalette.notch(c), bg)
        out["last-look edge"] = DioContrast.ratio(DialPalette.wedgeEdge(c), bg)
        return out
    }

    private fun check(name: String, c: RiyoColors) {
        val r = ratios(c)
        println("DIAL CONTRAST $name: " + r.entries.joinToString { "${it.key}=${"%.2f".format(it.value)}" })
        // every tone in the band it can appear in, plus dashed due, hatch, notch, wedge edge
        r.forEach { (k, v) -> assertTrue("$name $k = $v", v >= 3.0) }
    }

    @Test fun darkMarksHoldThreeToOne() = check("dark", DarkRiyoColors)
    @Test fun lightMarksHoldThreeToOne() = check("light", LightRiyoColors)

    private fun guides(name: String, c: RiyoColors) {
        val r = DioContrast.ratio(DialPalette.guide(c), c.background)
        println("DIAL CONTRAST $name guide circles = ${"%.2f".format(r)}")
        assertTrue("$name guide circles = $r", r >= 1.6)
    }

    @Test fun guideCirclesAreFindableInDark() = guides("dark", DarkRiyoColors)
    @Test fun guideCirclesAreFindableInLight() = guides("light", LightRiyoColors)
}
