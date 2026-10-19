package com.riyo.app.ui.dio.dial

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.riyo.app.ui.design.DayPart
import com.riyo.app.ui.design.LiveHomePalette
import com.riyo.app.ui.design.LiveHomeSun
import com.riyo.app.ui.design.SceneStyle
import com.riyo.app.ui.dio.dial.home.DioLookSurface
import com.riyo.app.ui.dio.freeze.DioContrast
import com.riyo.app.ui.dio.freeze.DioFreezeColors
import com.riyo.app.ui.dio.freeze.DioFreezePalette
import com.riyo.app.ui.dio.freeze.DioTone
import com.riyo.app.ui.dio.freeze.tone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DIO LOOK contrast: every text colour holds 4.5:1 on every ground it can land on, in light and dark, in every day part.
 * Text on a frosted card is checked on the card composited over EVERY ground of the scene (sky, hills, dunes, floor); the hero
 * and header words, which sit straight on the scene, on every ground themselves.
 */
class DioLookContrastTest {
    private val min = 4.5

    private fun cases(): List<Triple<String, DioFreezeColors, com.riyo.app.ui.design.ScenePalette>> =
        DayPart.entries.flatMap { part ->
            listOf(
                Triple("light/$part", DioFreezePalette.Dawn, LiveHomePalette.of(part, dark = false, style = SceneStyle.DIO)),
                Triple("dark/$part", DioFreezePalette.Night, LiveHomePalette.of(part, dark = true, style = SceneStyle.DIO)),
            )
        }

    private fun texts(c: DioFreezeColors) = mapOf(
        "ink" to c.ink, "inkSoft" to c.inkSoft, "inkFaint" to c.inkFaint, "energyInk" to c.energyInk,
        "needsInk" to c.needsInk, "coverageInk" to c.coverageInk,
    )

    @Test fun textStraightOnTheSceneHoldsOnEveryGround() {
        cases().forEach { (name, c, pal) ->
            // the hero and the header use ink, inkSoft and the hero's teal accent
            mapOf("ink" to c.ink, "inkSoft" to c.inkSoft, "heroAccent" to DioLookSurface.heroAccent(c)).forEach { (tn, fg) ->
                pal.textGrounds.forEachIndexed { i, g ->
                    val r = DioContrast.ratio(fg, g)
                    assertTrue("$name $tn on scene ground #$i = $r", r >= min)
                }
            }
        }
    }

    @Test fun textOnAFrostedCardHoldsOverEveryGround() {
        cases().forEach { (name, c, pal) ->
            val card = DioLookSurface.card(c.isDark)
            pal.textGrounds.forEachIndexed { gi, g ->
                val surface = card.compositeOver(g)
                texts(c).forEach { (tn, fg) ->
                    val r = DioContrast.ratio(fg, surface)
                    assertTrue("$name $tn on card over ground #$gi = $r", r >= min)
                }
                // chips: a tone's ink on its own container over the card
                listOf(DioTone.NEEDS, DioTone.LIVE, DioTone.SETTLED).forEach { t ->
                    val tc = c.tone(t)
                    val chip = tc.container.compositeOver(surface)
                    val r = DioContrast.ratio(tc.ink, chip)
                    assertTrue("$name chip $t on card over ground #$gi = $r", r >= min)
                }
            }
        }
    }

    @Test fun textInsideTheOrbHoldsAtItsBrightestAndDarkestFill() {
        cases().forEach { (name, c, pal) ->
            pal.textGrounds.forEachIndexed { gi, g ->
                listOf(DioLookSurface.orbCentre(c.isDark), DioLookSurface.orbEdge(c.isDark)).forEach { fill ->
                    val surface = fill.compositeOver(g)
                    listOf("ink" to c.ink, "inkSoft" to c.inkSoft).forEach { (tn, fg) ->
                        val r = DioContrast.ratio(fg, surface)
                        assertTrue("$name orb $tn over ground #$gi = $r", r >= min)
                    }
                }
            }
        }
    }

    @Test fun whiteGlyphsOnTheGlowingAreaHuesAndInitialsKeepContrast() {
        // The bubble icon orbs use bright hues; the white glyph keeps 3:1 (graphics), and an initial circle's white letter too.
        com.riyo.app.ui.dio.dial.home.DioLookHues.all.forEachIndexed { i, hue ->
            assertTrue("hue #$i = ${DioContrast.ratio(Color.White, hue)}", DioContrast.ratio(Color.White, hue) >= 3.0)
        }
        com.riyo.app.ui.dio.dial.home.DioLookHues.initials.forEachIndexed { i, hue ->
            assertTrue("initial #$i", DioContrast.ratio(Color.White, hue) >= 3.0)
        }
    }

    @Test fun everyDayPartHasADioPaletteAndLightStaysLight() {
        DayPart.entries.forEach { part ->
            val light = LiveHomePalette.of(part, dark = false, style = SceneStyle.DIO)
            val dark = LiveHomePalette.of(part, dark = true, style = SceneStyle.DIO)
            assertTrue("light $part sky stays light", light.skyTop.red + light.skyTop.green + light.skyTop.blue > 2.0f)
            assertTrue("dark $part sky stays dark", dark.skyTop.red + dark.skyTop.green + dark.skyTop.blue < 0.9f)
        }
        // a richer blue than Home's pale sky at day (the mockup)
        val dioDay = LiveHomePalette.of(DayPart.DAY, false, SceneStyle.DIO).skyTop
        assertTrue(DioContrast.luminance(dioDay) > 0.50)
    }

    @Test fun sunAndMoonFollowTheClockOnlyAndAreDeterministic() {
        assertEquals(LiveHomeSun.sun(12f), LiveHomeSun.sun(12f))
        assertFalse(LiveHomeSun.sun(3f).up)
        assertTrue(LiveHomeSun.sun(12f).up)
        assertTrue(LiveHomeSun.isNight(23f))
    }
}
