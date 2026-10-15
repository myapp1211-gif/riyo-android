package com.riyo.app.ui.dio.freeze

import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The freeze visual system's colours: every text token ≥ 4.5:1 on every surface it sits on, in Night and Dawn. */
class DioFreezeThemeTest {
    private val themes = mapOf("Night" to DioFreezePalette.Night, "Dawn" to DioFreezePalette.Dawn)

    @Test fun textTokensMeetAaOnEverySurfaceInBothThemes() {
        val failures = mutableListOf<String>()
        themes.forEach { (name, t) ->
            t.textSurfaces().forEach { (sName, s) ->
                t.textTokens().forEach { (tName, fg) ->
                    val r = DioContrast.ratio(fg, s)
                    if (r < 4.5) failures += "$name $tName on $sName = ${"%.2f".format(r)}"
                }
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun badgeTextMeetsAa() {
        themes.values.forEach { t -> assertTrue(DioContrast.ratio(t.onBadge, t.badge) >= 4.5) }
    }

    @Test fun areaHuesAreVisibleAsIconsOnTheCanvas() {
        // Non-text UI (icons, leaf outlines): WCAG 1.4.11 asks ≥ 3:1.
        themes.forEach { (name, t) ->
            t.areaHues.forEachIndexed { i, h ->
                val r = DioContrast.ratio(h, t.canvas)
                assertTrue("$name ${DioAreaHue.entries[i]} = $r", r >= 3.0)
            }
        }
    }

    @Test fun energyAndSceneOverlayTextKeepContrast() {
        themes.forEach { (name, t) ->
            assertTrue(name, DioContrast.ratio(t.energyInk, t.energyContainer.compositeOver(t.canvas)) >= 4.5)
            // Hero text over a scene sits on the bottom vignette (canvas at 70% over the darkest/lightest scene ground).
            val vignette = t.canvas.copy(alpha = 0.70f).compositeOver(t.sceneSkyBottom)
            assertTrue("$name ink on scene vignette", DioContrast.ratio(t.ink, vignette) >= 4.5)
        }
    }

    @Test fun nightIsDarkAndDawnIsLight() {
        assertTrue(DioContrast.luminance(DioFreezePalette.Night.canvas) < 0.02)
        assertTrue(DioContrast.luminance(DioFreezePalette.Dawn.canvas) > 0.8)
        assertFalse(DioFreezePalette.Dawn.isDark)
    }

    @Test fun contrastFormulaIsWcag() {
        val r = DioContrast.ratio(androidx.compose.ui.graphics.Color.Black, androidx.compose.ui.graphics.Color.White)
        assertTrue(r in 20.9..21.1)
    }
}
