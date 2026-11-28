package com.riyo.app.look1

import androidx.compose.ui.graphics.Color
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.people.MomentTone
import com.riyo.app.ui.components.spaceAccent
import com.riyo.app.ui.design.LiveHomeOrbs
import com.riyo.app.ui.dio.freeze.DioContrast
import com.riyo.app.ui.people.momentAccent
import com.riyo.app.ui.theme.Look1DarkRiyoColors
import com.riyo.app.ui.theme.Look1Earth
import com.riyo.app.ui.theme.Look1LightRiyoColors
import com.riyo.app.ui.theme.Look1MaterialRoles
import com.riyo.app.ui.theme.Look1Pair
import com.riyo.app.ui.theme.RiyoColors
import com.riyo.app.ui.theme.RiyoLook
import com.riyo.app.ui.theme.tint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The sheet's colour maths, ported from its own script (look1_colour_sheet_r4_1128\_work\colour.py and probe.py): WCAG 2.x
 * contrast (the formula the code already uses, DioContrast), part opacity composited with the alpha rounded to 8 bits and each
 * channel rounded half to even (as Python's round), CIELAB, CIEDE2000 and Machado, Oliveira and Fernandes (2009) at full
 * severity on linear RGB, the simulated colour rounded to 8 bits.
 */
internal object SheetColour {
    fun hex(c: Color): String = "#%06X".format(c.value.toLong().ushr(32).toInt() and 0xFFFFFF)
    private fun ch(c: Color) = doubleArrayOf(c.red.toDouble(), c.green.toDouble(), c.blue.toDouble())
    private fun r8(x: Double): Int = Math.rint(x * 255.0).toInt().coerceIn(0, 255)
    private fun rgb(r: Int, g: Int, b: Int) = Color(r, g, b)

    /** [fg] at [alpha] (rounded to 8 bits) over the opaque [bg]. */
    fun comp(fg: Color, alpha: Float, bg: Color): Color {
        val a = Math.rint(alpha * 255.0) / 255.0
        val f = ch(fg); val b = ch(bg)
        return rgb(r8(f[0] * a + b[0] * (1 - a)), r8(f[1] * a + b[1] * (1 - a)), r8(f[2] * a + b[2] * (1 - a)))
    }
    fun cr(a: Color, b: Color): Double = DioContrast.ratio(a.copy(alpha = 1f), b.copy(alpha = 1f))
    /** A tint on its soft tile, 16 % (light) or 22 % (dark) over the card (ui/design/RiyoIcons.kt:373). */
    fun tile(tint: Color, card: Color, dark: Boolean) = comp(tint, if (dark) 0.22f else 0.16f, card)

    private fun lin(v: Double) = if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    private fun gam(v0: Double): Double { val v = v0.coerceIn(0.0, 1.0); return if (v <= 0.0031308) 12.92 * v else 1.055 * v.pow(1 / 2.4) - 0.055 }
    private fun linOf(c: Color) = ch(Color(r8(c.red.toDouble()), r8(c.green.toDouble()), r8(c.blue.toDouble()))).map { lin(it) }.toDoubleArray()

    private fun lab(c: Color): DoubleArray {
        val (r, g, b) = linOf(c).toList()
        val x = (0.4124564 * r + 0.3575761 * g + 0.1804375 * b) / 0.95047
        val y = (0.2126729 * r + 0.7151522 * g + 0.0721750 * b) / 1.00000
        val z = (0.0193339 * r + 0.1191920 * g + 0.9503041 * b) / 1.08883
        fun f(t: Double) = if (t > 216.0 / 24389) t.pow(1.0 / 3) else (24389.0 / 27 * t + 16) / 116
        val fx = f(x); val fy = f(y); val fz = f(z)
        return doubleArrayOf(116 * fy - 16, 500 * (fx - fy), 200 * (fy - fz))
    }

    private fun deg(r: Double) = Math.toDegrees(r)
    private fun rad(d: Double) = Math.toRadians(d)
    private fun mod360(d: Double) = ((d % 360) + 360) % 360

    fun de2000(c1: Color, c2: Color): Double {
        val (L1, a1, b1) = lab(c1).toList(); val (L2, a2, b2) = lab(c2).toList()
        val C1 = hypot(a1, b1); val C2 = hypot(a2, b2); val Cb = (C1 + C2) / 2
        val G = 0.5 * (1 - sqrt(Cb.pow(7) / (Cb.pow(7) + 25.0.pow(7))))
        val a1p = (1 + G) * a1; val a2p = (1 + G) * a2
        val C1p = hypot(a1p, b1); val C2p = hypot(a2p, b2)
        val h1p = mod360(deg(atan2(b1, a1p))); val h2p = mod360(deg(atan2(b2, a2p)))
        val dLp = L2 - L1; val dCp = C2p - C1p
        val dhp = if (C1p * C2p == 0.0) 0.0 else (h2p - h1p).let { if (it > 180) it - 360 else if (it < -180) it + 360 else it }
        val dHp = 2 * sqrt(C1p * C2p) * sin(rad(dhp / 2))
        val Lbp = (L1 + L2) / 2; val Cbp = (C1p + C2p) / 2
        val hbp = when {
            C1p * C2p == 0.0 -> h1p + h2p
            kotlin.math.abs(h1p - h2p) <= 180 -> (h1p + h2p) / 2
            h1p + h2p < 360 -> (h1p + h2p + 360) / 2
            else -> (h1p + h2p - 360) / 2
        }
        val T = 1 - 0.17 * cos(rad(hbp - 30)) + 0.24 * cos(rad(2 * hbp)) + 0.32 * cos(rad(3 * hbp + 6)) - 0.20 * cos(rad(4 * hbp - 63))
        val dth = 30 * exp(-((hbp - 275) / 25).pow(2))
        val Rc = 2 * sqrt(Cbp.pow(7) / (Cbp.pow(7) + 25.0.pow(7)))
        val Sl = 1 + 0.015 * (Lbp - 50).pow(2) / sqrt(20 + (Lbp - 50).pow(2))
        val Sc = 1 + 0.045 * Cbp; val Sh = 1 + 0.015 * Cbp * T
        val Rt = -sin(rad(2 * dth)) * Rc
        return sqrt((dLp / Sl).pow(2) + (dCp / Sc).pow(2) + (dHp / Sh).pow(2) + Rt * (dCp / Sc) * (dHp / Sh))
    }

    val CVD = mapOf(
        "protanopia" to arrayOf(doubleArrayOf(0.152286, 1.052583, -0.204868), doubleArrayOf(0.114503, 0.786281, 0.099216), doubleArrayOf(-0.003882, -0.048116, 1.051998)),
        "deuteranopia" to arrayOf(doubleArrayOf(0.367322, 0.860646, -0.227968), doubleArrayOf(0.280085, 0.672501, 0.047413), doubleArrayOf(-0.011820, 0.042940, 0.968881)),
        "tritanopia" to arrayOf(doubleArrayOf(1.255528, -0.076749, -0.178779), doubleArrayOf(-0.078411, 0.930809, 0.147602), doubleArrayOf(0.004733, 0.691367, 0.303900)),
    )

    fun simulate(c: Color, kind: String): Color {
        val l = linOf(c); val m = CVD.getValue(kind)
        val o = (0..2).map { i -> gam((0..2).sumOf { j -> m[i][j] * l[j] }) }
        return rgb(r8(o[0]), r8(o[1]), r8(o[2]))
    }

    /** The smallest CIEDE2000 difference among [colours], in normal vision ([kind] null) or simulated. */
    fun pairMin(colours: Map<String, Color>, kind: String?): Triple<Double, String, String> {
        val names = colours.keys.toList()
        var best: Triple<Double, String, String>? = null
        for (i in names.indices) for (j in i + 1 until names.size) {
            var a = colours.getValue(names[i]); var b = colours.getValue(names[j])
            if (kind != null) { a = simulate(a, kind); b = simulate(b, kind) }
            val d = de2000(a, b)
            if (best == null || d < best.first) best = Triple(d, names[i], names[j])
        }
        return best!!
    }
}

class Look1PaletteTest {
    private val sets = listOf(false to Look1LightRiyoColors, true to Look1DarkRiyoColors)
    private fun mode(d: Boolean) = if (d) "dark" else "light"
    private fun grounds(k: RiyoColors) = linkedMapOf("page" to k.background, "page2" to k.backgroundSecondary, "card" to k.surface,
        "raised" to k.surfaceElevated, "muted" to k.surfaceMuted, "well" to k.sandContainer)
    private val tones = linkedMapOf("Terracotta" to Look1Earth.Terracotta, "Clay" to Look1Earth.Clay, "Brick" to Look1Earth.Brick,
        "Sienna" to Look1Earth.Sienna, "Ochre" to Look1Earth.Ochre, "Khaki" to Look1Earth.Khaki, "Olive" to Look1Earth.Olive,
        "Umber" to Look1Earth.Umber, "Stone" to Look1Earth.Stone)

    private fun need(what: String, fg: Color, bg: Color, mark: Double): Double {
        val r = SheetColour.cr(fg, bg)
        println("Look1 contrast %-70s %s on %s = %.2f (needs %.1f)".format(what, SheetColour.hex(fg), SheetColour.hex(bg), r, mark))
        assertTrue("$what: ${SheetColour.hex(fg)} on ${SheetColour.hex(bg)} is ${"%.2f".format(r)}, needs $mark", r >= mark)
        return r
    }

    @Test fun everyTextAndIconRole_holdsItsMark_onTheSixLook1Grounds_lightAndDark() {
        sets.forEach { (d, k) ->
            val text = linkedMapOf("textPrimary" to k.textPrimary, "textSecondary" to k.textSecondary, "textMuted" to k.textMuted,
                "teal" to k.teal, "deepTeal" to k.deepTeal, "primary" to k.primary, "brown" to k.brown, "attention" to k.attention,
                "error" to k.error, "warning" to k.warning, "success" to k.success,
                "onTertiaryContainer" to Look1MaterialRoles.onTertiaryContainer.of(d))
            val icon = linkedMapOf("aqua" to k.aqua, "terracotta" to k.terracotta, "olive" to k.olive, "sun" to k.sun, "coral" to k.coral)
            grounds(k).forEach { (g, bg) ->
                text.forEach { (n, fg) -> need("${mode(d)} text $n on $g", fg, bg, 4.5) }
                icon.forEach { (n, fg) -> need("${mode(d)} icon $n on $g", fg, bg, 3.0) }
            }
        }
    }

    @Test fun everyFillAndControlPair_holdsItsMark() {
        sets.forEach { (d, k) ->
            val m = mode(d)
            need("$m filled button text", k.onPrimary, k.primary, 4.5)
            need("$m text button on the page", k.primary, k.background, 4.5)
            need("$m text button on a dialog (muted ground)", k.primary, k.surfaceMuted, 4.5)
            need("$m switch on: onPrimary thumb on the primary track", k.onPrimary, k.primary, 3.0)
            need("$m switch off: muted thumb on the muted track", k.textMuted, k.surfaceMuted, 3.0)
            listOf("page" to k.background, "card" to k.surface, "muted" to k.surfaceMuted).forEach { (g, bg) -> need("$m control edge on the $g", k.outline, bg, 3.0) }
            if (!d) need("light selected chip text", k.textOnPrimary, k.deepTeal, 4.5) else need("dark selected chip text", k.textPrimary, k.aquaContainer, 4.5)
            if (!d) need("light count pill text on the accent container", k.deepTeal, k.aquaContainer, 4.5)
            need("$m secondary button text on the well", if (d) k.cream else k.brown, k.sandContainer, 4.5)
            need("$m text on the error container", Look1MaterialRoles.onErrorContainer.of(d), Look1MaterialRoles.errorContainer.of(d), 4.5)
            need("$m onError on error", if (d) k.background else Color.White, k.error, 4.5)
            need("$m onSecondary on the clay fill", if (d) k.background else Color.White, k.terracotta, 4.5)
            need("$m onTertiary on the stone fill", if (d) k.background else Color.White, k.olive, 4.5)
            need("$m snackbar text", if (d) k.background else k.cream, if (d) k.cream else k.textPrimary, 4.5)
            if (d) { need("dark accent text on a card", k.aqua, k.surface, 4.5); need("dark Reveal in the accent on the page", k.aqua, k.background, 4.5) }
            // Restated in the Look 2 build (Look 2 plan R5 P-38): the Look 2 bar's pairs on the Look 1 bar ground (the tab's page colour),
            // at the same marks; text 4.5, icons and marks 3.0 (sheet R10 section 4.1).
            val bar = com.riyo.app.ui.theme.RiyoBarPalette.look2(d)
            need("$m bar selected icon and label", bar.selected, k.background, 4.5)
            need("$m bar other icons and labels", bar.unselected, k.background, 4.5)
            need("$m bar Home label", bar.homeLabel, k.background, 4.5)
            need("$m bar underline", bar.underline, k.background, 3.0)
            need("$m bar Home disc on the ground", bar.disc, k.background, 3.0)
            need("$m bar house on the disc", bar.house, bar.disc, 3.0)
            need("$m bar house on the pressed disc", bar.pressedHouse, bar.pressedDisc, 3.0)
            need("$m bar selected icon on the pressed pill", bar.selected, bar.pressedPill, 3.0)
            need("$m bar other icons on the pressed pill", bar.unselected, bar.pressedPill, 3.0)
            // Settings row icons: the glyph in its tint on a tile of the same tint over the card.
            listOf("teal" to k.teal, "aqua" to k.aqua, "deepTeal" to k.deepTeal, "terracotta" to k.terracotta, "sun" to k.sun,
                "coral" to k.coral, "olive" to k.olive, "brown" to k.brown).forEach { (n, t) -> need("$m Settings row icon $n on its tile", t, SheetColour.tile(t, k.surface, d), 3.0) }
        }
    }

    @Test fun theOrbGlyphs_onTheLook1Bar_lightSolid_andDarkAtTheRim() {
        sets.forEach { (d, k) ->
            for (i in 0..6) {
                val fill = LiveHomeOrbs.fill(i, d); val glyph = LiveHomeOrbs.glyph(i, d)
                if (!d) need("light orb $i glyph on its solid orb", glyph, SheetColour.comp(fill, fill.alpha, k.background), 3.0)
                else {
                    need("dark orb $i glyph at the rim (alpha 0.28)", glyph, SheetColour.comp(fill.copy(alpha = 1f), 0.28f, k.background), 3.0)
                    // At the centre (alpha 0.40) the figures under 3.0 are today's orbs (sheet a.3 "What fails"): printed, not asserted.
                    val centre = SheetColour.comp(fill.copy(alpha = 1f), 0.40f, k.background)
                    println("Look1 contrast dark orb $i glyph at the centre (alpha 0.40, printed only) %.2f".format(SheetColour.cr(glyph, centre)))
                }
            }
        }
    }

    @Test fun theNineTones_hold3_onTheSixLook1Grounds_andOnTheirOwnTile() {
        sets.forEach { (d, k) ->
            tones.forEach { (n, t) ->
                grounds(k).forEach { (g, bg) -> need("${mode(d)} tone $n on $g", t.of(d), bg, 3.0) }
                need("${mode(d)} tone $n on its own tile", t.of(d), SheetColour.tile(t.of(d), k.surface, d), 3.0)
            }
        }
    }

    @Test fun theMappings_areExactlyAsApproved_a42_and_a43() {
        val space = mapOf(Category.FINANCE to "Ochre", Category.WORK to "Sienna", Category.PERSONAL to "Clay", Category.SOCIAL to "Olive",
            Category.SHOPPING to "Terracotta", Category.ENTERTAINMENT to "Brick", Category.TRAVEL_DELIVERY to "Khaki", Category.CALENDAR to "Clay",
            Category.NEWS to "Umber", Category.OTHER to "Stone")
        assertEquals(Category.entries.toSet(), space.keys)
        val keys = mapOf("orange" to "Ochre", "teal" to "Sienna", "pink" to "Clay", "green" to "Olive", "red" to "Terracotta",
            "purple" to "Brick", "blue" to "Khaki", "gray" to "Umber", "an-unknown-key" to "Sienna")
        val kinds = mapOf(MomentTone.CELEBRATE to "Ochre", MomentTone.MARK to "Clay", MomentTone.REMEMBER to "Stone", MomentTone.PLAN to "Brick")
        assertEquals(MomentTone.entries.toSet(), kinds.keys)
        listOf(false, true).forEach { d ->
            space.forEach { (cat, t) -> assertEquals("$cat ${mode(d)}", Look1Literals.tone(t).of(d), cat.tint(RiyoLook.LOOK1, d)) }
            keys.forEach { (key, t) -> assertEquals("accent $key ${mode(d)}", Look1Literals.tone(t).of(d), spaceAccent(key, RiyoLook.LOOK1, d)) }
            kinds.forEach { (kind, t) -> assertEquals("$kind ${mode(d)}", Look1Literals.tone(t).of(d), momentAccent(kind, RiyoLook.LOOK1, d)) }
        }
    }

    /** a.4.6: the smallest difference in each group is not below the sheet's figure (one decimal, as the sheet prints it). */
    @Test fun distinctnessFloors_CIEDE2000_normalAndSimulated() {
        val kinds = listOf(null, "protanopia", "deuteranopia", "tritanopia")
        fun floors(group: String, colours: (Boolean) -> Map<String, Color>, light: List<Double>, dark: List<Double>) {
            listOf(false to light, true to dark).forEach { (d, fl) ->
                kinds.forEachIndexed { i, kind ->
                    val (v, a, b) = SheetColour.pairMin(colours(d), kind)
                    val shown = Math.round(v * 10) / 10.0
                    println("Look1 distinct %s %s %s: %.2f (%s and %s), floor %.1f".format(group, mode(d), kind ?: "normal", v, a, b, fl[i]))
                    assertTrue("$group ${mode(d)} ${kind ?: "normal"}: $shown between $a and $b is below ${fl[i]}", shown >= fl[i])
                }
            }
        }
        floors("nine Space tones", { d -> tones.mapValues { it.value.of(d) } }, listOf(11.8, 7.7, 7.8, 8.0), listOf(10.2, 6.3, 6.2, 6.3))
        floors("four moment tones", { d -> mapOf("Ochre" to Look1Earth.Ochre.of(d), "Clay" to Look1Earth.Clay.of(d), "Stone" to Look1Earth.Stone.of(d), "Brick" to Look1Earth.Brick.of(d)) },
            listOf(15.6, 7.7, 10.7, 10.9), listOf(17.4, 9.9, 11.2, 8.1))
        floors("five status roles", { d -> (if (d) Look1DarkRiyoColors else Look1LightRiyoColors).let { k ->
            mapOf("primary" to k.primary, "attention" to k.attention, "error" to k.error, "warning" to k.warning, "success" to k.success) } },
            listOf(1.7, 2.0, 1.5, 1.4), listOf(5.6, 1.9, 0.4, 1.1))
    }

    @Test fun theMaterialSwitchOffState_andLiosAccent_asLook1PagesDrawThem() {
        val l = Look1LightRiyoColors; val k = Look1DarkRiyoColors
        assertEquals(3.20, need("light Material switch off: outline thumb on the surfaceMuted track", l.outline, l.surfaceMuted, 3.0), 0.005)
        assertEquals(3.14, need("dark Material switch off: outline thumb on the surfaceMuted track", k.outline, k.surfaceMuted, 3.0), 0.005)
        assertEquals(5.77, need("light Material switch on: onPrimary thumb on primary", l.onPrimary, l.primary, 3.0), 0.005)
        assertEquals(8.63, need("dark Material switch on: onPrimary thumb on primary", k.onPrimary, k.primary, 3.0), 0.005)
        val worst = sets.associate { (d, s) -> d to grounds(s).values.minOf { need("${mode(d)} outline border on a Look 1 ground", s.outline, it, 3.0) } }
        assertEquals(3.20, worst.getValue(false), 0.005); assertEquals(3.11, worst.getValue(true), 0.005)
        // Lio's accent (Q8): Lio's own terracotta, the aqua role, as a glyph on the six Look 1 grounds.
        assertEquals(Color(0xFFB96F55), l.aqua); assertEquals(Color(0xFFC27150), k.aqua)
        val lio = sets.associate { (d, s) -> d to grounds(s).values.minOf { need("${mode(d)} Lio accent glyph on a Look 1 ground", s.aqua, it, 3.0) } }
        assertEquals(3.13, lio.getValue(false), 0.005); assertEquals(3.77, lio.getValue(true), 0.005)
    }

    @Test fun theSheetsOwnFiguresComeOut_asAChecksOnThePortedMaths() {
        // A few printed figures from a.3 and a.4.6, so the port is the sheet's maths and not another.
        assertEquals(14.83, SheetColour.cr(Look1LightRiyoColors.textPrimary, Look1LightRiyoColors.background), 0.005)
        assertEquals(2.12, SheetColour.cr(Color.White, Look1DarkRiyoColors.primary), 0.005)
        assertEquals(3.08, SheetColour.cr(Look1LightRiyoColors.aqua, SheetColour.tile(Look1LightRiyoColors.aqua, Look1LightRiyoColors.surface, false)), 0.005)
        assertEquals(12.0, SheetColour.de2000(Look1Earth.Terracotta.light, Look1Earth.Clay.light), 0.05)
        assertEquals(Color(0xFFF4E3D9), SheetColour.tile(Look1LightRiyoColors.aqua, Look1LightRiyoColors.surface, false))
    }
}
