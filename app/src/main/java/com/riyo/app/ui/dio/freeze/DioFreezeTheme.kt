package com.riyo.app.ui.dio.freeze

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import com.riyo.app.ui.theme.RiyoSerif
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.SpaceIds
import com.riyo.app.ui.theme.DarkRiyoColors
import com.riyo.app.ui.theme.LightRiyoColors
import com.riyo.app.ui.theme.Manrope
import com.riyo.app.ui.theme.RiyoPalette
import com.riyo.app.ui.theme.RiyoTheme
import kotlin.math.pow

/*
 * DIO DESIGN FREEZE — VISUAL SYSTEM (prototype, OWNER-DIO-DESIGN-FREEZE-1015; docs/prototype/freeze/VISUAL.md).
 *
 * Dark-first: a near-black navy "night" canvas with glass surfaces (translucent fills + hairline borders, never real
 * blur), restrained cyan energy and warm per-area colours. A light "dawn" variant follows the user's theme. Harmonised
 * with Riyo's tokens: night text is Riyo's cream, the energy colour is Riyo's aqua/teal, needs-me is Riyo's attention
 * tone, coverage is Riyo's warning tone; the navy canvas and the per-area hues are the only new values and live here
 * (the ONLY file in ui/dio/freeze that writes a hex value).
 *
 * Every text token is checked ≥ 4.5:1 against every surface it sits on, in both themes (DioFreezeThemeTest).
 */
@Immutable
data class DioFreezeColors(
    val isDark: Boolean,
    // canvas + organic background
    val canvas: Color,
    val canvasTop: Color,
    val glowCool: Color,
    val glowWarm: Color,
    // glass (translucent fill over the canvas + hairline + a faint top sheen; no blur)
    val glass: Color,
    val glassStrong: Color,
    val glassSheen: Color,
    val hairline: Color,
    val hairlineStrong: Color,
    // text
    val ink: Color,
    val inkSoft: Color,
    val inkFaint: Color,
    // energy (cyan): selection, live, links
    val energy: Color,
    val energyInk: Color,
    val energyContainer: Color,
    // grammar tones
    val needs: Color,
    val needsInk: Color,
    val needsContainer: Color,
    val settled: Color,
    val unknown: Color,
    val unknownInk: Color,
    val unknownContainer: Color,
    val coverage: Color,
    val coverageInk: Color,
    val coverageContainer: Color,
    // badge on a leaf
    val badge: Color,
    val onBadge: Color,
    // tree
    val bark: Color,
    val barkLit: Color,
    // scenes (code-drawn, layered)
    val sceneSkyTop: Color,
    val sceneSkyBottom: Color,
    val sceneFar: Color,
    val sceneMid: Color,
    val sceneGround: Color,
    val sceneObject: Color,
    val sceneObjectShade: Color,
    val sceneWarm: Color,
    val sceneCool: Color,
    // per-area hues (index = DioAreaHue.ordinal)
    val areaHues: List<Color>,
    // DAY DIAL language (restyle): the three states as dots/bars, and the fog ("Riyo couldn't see") hatch.
    val stateNeeds: Color,
    val stateWay: Color,
    val stateSettled: Color,
    val fogHatch: Color,
    val fogFill: Color,
)

/** The per-area colour families (warm, tuned to the mockup). Custom areas take a stable hue from their id. */
enum class DioAreaHue { MONEY, WORK, PERSONAL, SHOPPING, TRAVEL, SOCIAL, ENTERTAINMENT, NEWS, CALENDAR, OTHER }

object DioFreezePalette {
    // The dark teal ground of Riyo itself (DarkRiyoColors.background) with a deeper teal sky at the top edge.
    private val NightCanvas = DarkRiyoColors.background
    private val NightCanvasTop = Color(0xFF0A1C22)

    val Night = DioFreezeColors(
        isDark = true,
        canvas = NightCanvas,
        canvasTop = NightCanvasTop,
        glowCool = RiyoPalette.Aqua.copy(alpha = 0.06f),
        glowWarm = DarkRiyoColors.sun.copy(alpha = 0.03f),
        glass = Color.White.copy(alpha = 0.06f),
        glassStrong = Color.White.copy(alpha = 0.10f),
        glassSheen = Color.White.copy(alpha = 0.05f),
        hairline = Color.White.copy(alpha = 0.10f),
        hairlineStrong = Color.White.copy(alpha = 0.18f),
        ink = DarkRiyoColors.textPrimary,            // Riyo cream
        inkSoft = Color(0xFFBCC6C8),
        inkFaint = Color(0xFFA1AEB3),
        energy = RiyoPalette.Aqua,
        energyInk = Color(0xFF7FDCD8),
        energyContainer = RiyoPalette.Aqua.copy(alpha = 0.14f),
        needs = DarkRiyoColors.attention,
        needsInk = Color(0xFFF0B898),
        needsContainer = DarkRiyoColors.attention.copy(alpha = 0.16f),
        settled = DarkRiyoColors.success,
        unknown = Color(0xFF9FB4BA),
        unknownInk = Color(0xFFB5C6CB),
        unknownContainer = Color(0xFF9FB4BA).copy(alpha = 0.10f),
        coverage = DarkRiyoColors.warning,
        coverageInk = Color(0xFFEDC68A),
        coverageContainer = DarkRiyoColors.warning.copy(alpha = 0.12f),
        badge = DarkRiyoColors.attention,
        onBadge = NightCanvas,
        bark = Color(0xFF2A3B44),
        barkLit = Color(0xFF6E8F8C),
        sceneSkyTop = Color(0xFF0A1420),
        sceneSkyBottom = Color(0xFF243A4C),
        sceneFar = Color(0xFF16263A),
        sceneMid = Color(0xFF0F1C2A),
        sceneGround = Color(0xFF0A121B),
        sceneObject = Color(0xFFCBD5DA),
        sceneObjectShade = Color(0xFF7C8C96),
        sceneWarm = Color(0xFFF7B867),
        sceneCool = RiyoPalette.Aqua,
        areaHues = listOf(
            Color(0xFFF2B65A), // Money: amber
            Color(0xFF79AEF2), // Work: blue
            Color(0xFFF08DA4), // Personal: rose
            Color(0xFFF59C74), // Shopping: coral
            Color(0xFF4FCBB9), // Travel: teal
            Color(0xFF93CF7E), // Social: green
            Color(0xFFB79AF2), // Entertainment: violet
            Color(0xFFDCC69C), // News: sand
            Color(0xFF9DB7EC), // Calendar: periwinkle
            Color(0xFFA2ACB2), // Other: grey
        ),
        stateNeeds = Color(0xFFF2A860),                 // amber: needs me
        stateWay = Color(0xFF52B5B1),                   // teal: on its way
        stateSettled = Color(0xFFF3EBDD).copy(alpha = 0.30f),   // faint sand: settled
        fogHatch = Color(0xFFC9D6D2).copy(alpha = 0.42f),
        fogFill = Color(0xFFC9D6D2).copy(alpha = 0.07f),
    )

    /** "Dawn": the light variant. Riyo's warm cream ground, deepened hues so icons and text keep contrast. */
    val Dawn = DioFreezeColors(
        isDark = false,
        canvas = Color(0xFFF6F0E6),
        canvasTop = Color(0xFFEAF1EF),
        glowCool = RiyoPalette.Aqua.copy(alpha = 0.16f),
        glowWarm = RiyoPalette.Sun.copy(alpha = 0.14f),
        glass = Color.White.copy(alpha = 0.62f),
        glassStrong = Color.White.copy(alpha = 0.82f),
        glassSheen = Color.White.copy(alpha = 0.50f),
        hairline = LightRiyoColors.textPrimary.copy(alpha = 0.09f),
        hairlineStrong = LightRiyoColors.textPrimary.copy(alpha = 0.18f),
        ink = LightRiyoColors.textPrimary,
        inkSoft = Color(0xFF4A5557),
        inkFaint = Color(0xFF5C6668),
        energy = RiyoPalette.TealDeep,
        energyInk = Color(0xFF17696A),
        energyContainer = RiyoPalette.Teal.copy(alpha = 0.12f),
        needs = LightRiyoColors.attention,
        needsInk = Color(0xFF8E4628),
        needsContainer = LightRiyoColors.attention.copy(alpha = 0.10f),
        settled = LightRiyoColors.success,
        unknown = Color(0xFF5D7178),
        unknownInk = Color(0xFF4C5F66),
        unknownContainer = Color(0xFF5D7178).copy(alpha = 0.08f),
        coverage = LightRiyoColors.warning,
        coverageInk = Color(0xFF7A5220),
        coverageContainer = LightRiyoColors.warning.copy(alpha = 0.10f),
        badge = Color(0xFF9A4A2A),
        onBadge = Color.White,
        bark = Color(0xFFB9AE9C),
        barkLit = Color(0xFF7E8F78),
        sceneSkyTop = Color(0xFFBFD8DE),
        sceneSkyBottom = Color(0xFFF6D9B8),
        sceneFar = Color(0xFFA9BCC2),
        sceneMid = Color(0xFF7F959C),
        sceneGround = Color(0xFF5E7177),
        sceneObject = Color(0xFFFFFBF5),
        sceneObjectShade = Color(0xFFB4BCC0),
        sceneWarm = Color(0xFFF2A04A),
        sceneCool = RiyoPalette.Teal,
        areaHues = listOf(
            Color(0xFF9A6410), // Money
            Color(0xFF2F62B5), // Work
            Color(0xFFAE3F63), // Personal
            Color(0xFFAE4F2B), // Shopping
            Color(0xFF1B7A70), // Travel
            Color(0xFF4A7637), // Social
            Color(0xFF6E4DB5), // Entertainment
            Color(0xFF7D6236), // News
            Color(0xFF465FA5), // Calendar
            Color(0xFF5C666B), // Other
        ),
        stateNeeds = Color(0xFFB9651F),
        stateWay = Color(0xFF1F7F7D),
        stateSettled = Color(0xFF7D6F58).copy(alpha = 0.45f),
        fogHatch = Color(0xFF4A5557).copy(alpha = 0.40f),
        fogFill = Color(0xFF4A5557).copy(alpha = 0.07f),
    )
}

private val LocalDioFreezeColors = staticCompositionLocalOf<DioFreezeColors?> { null }

object DioFreezeTheme {
    /** Night when Riyo is dark, Dawn when light, unless a [DioFreezeThemeScope] overrides it (gallery). */
    val colors: DioFreezeColors
        @Composable @ReadOnlyComposable get() =
            LocalDioFreezeColors.current ?: if (RiyoTheme.colors.isDark) DioFreezePalette.Night else DioFreezePalette.Dawn
}

/** Forces a variant for a subtree (the gallery shows both). */
@Composable
fun DioFreezeThemeScope(dark: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDioFreezeColors provides if (dark) DioFreezePalette.Night else DioFreezePalette.Dawn, content = content)
}

/** The hue family of an area id (Category names for default areas; "custom:<uuid>" for the user's own). */
fun dioAreaHue(areaId: String): DioAreaHue = when (SpaceIds.defaultOf(areaId)) {
    Category.FINANCE -> DioAreaHue.MONEY
    Category.WORK -> DioAreaHue.WORK
    Category.PERSONAL -> DioAreaHue.PERSONAL
    Category.SHOPPING -> DioAreaHue.SHOPPING
    Category.TRAVEL_DELIVERY -> DioAreaHue.TRAVEL
    Category.SOCIAL -> DioAreaHue.SOCIAL
    Category.ENTERTAINMENT -> DioAreaHue.ENTERTAINMENT
    Category.NEWS -> DioAreaHue.NEWS
    Category.CALENDAR -> DioAreaHue.CALENDAR
    Category.OTHER -> DioAreaHue.OTHER
    null -> if (SpaceIds.isCustom(areaId)) {
        // Stable: the same custom area always gets the same hue (never OTHER's grey, which reads as "unknown").
        val warm = DioAreaHue.entries.filter { it != DioAreaHue.OTHER }
        warm[Math.floorMod(areaId.hashCode(), warm.size)]
    } else DioAreaHue.OTHER
}

fun DioFreezeColors.area(areaId: String): Color = areaHues[dioAreaHue(areaId).ordinal]

/** Spacing (dp), named by role. Mirrors Riyo's scale. */
object DioFreezeSpace {
    val gutter = 20.dp
    val inset = 16.dp
    val gap = 12.dp
    val tight = 8.dp
    val hair = 4.dp
    val section = 28.dp
    val touch = 48.dp
    val row = 68.dp
}

/** Rounded geometry: nothing sharp. */
object DioFreezeShape {
    val hero = RoundedCornerShape(32.dp)
    val card = RoundedCornerShape(24.dp)
    val row = RoundedCornerShape(20.dp)
    val thumb = RoundedCornerShape(16.dp)
    val pill = RoundedCornerShape(50)
}

/** Editorial Manrope hierarchy (sp, so it follows the user's font size). */
object DioFreezeType {
    val display = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 44.sp, letterSpacing = (-1.2).sp)
    val tagline = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Normal, fontSize = 17.sp, lineHeight = 24.sp, letterSpacing = (-0.1).sp)
    val headline = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.5).sp)
    val title = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 25.sp, letterSpacing = (-0.2).sp)
    val rowTitle = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp)
    val body = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp)
    val meta = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, fontFeatureSettings = "tnum")
    val overline = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 1.4.sp)
    val badge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp, lineHeight = 13.sp, fontFeatureSettings = "tnum")
    val chip = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp)

    // DAY DIAL language. RiyoSerif = Instrument Serif (SIL OFL, bundled; owner approved 2026-10-17).
    /** The hero line of a screen: serif, calm, sentence case. */
    val serifHero = TextStyle(fontFamily = RiyoSerif, fontWeight = FontWeight.Normal, fontSize = 32.sp, lineHeight = 36.sp, letterSpacing = (-0.3).sp)
    val serifTitle = TextStyle(fontFamily = RiyoSerif, fontWeight = FontWeight.Normal, fontSize = 22.sp, lineHeight = 28.sp)
    /** Serif variants of the shared headline/display styles (Instrument Serif has Regular only). */
    val serifSheetTitle = headline.copy(fontFamily = RiyoSerif, fontWeight = FontWeight.Normal)
    val serifDialHeadline = display.copy(fontFamily = RiyoSerif, fontWeight = FontWeight.Normal, fontSize = 34.sp, lineHeight = 38.sp, letterSpacing = (-0.5).sp)
    val serifSituationTitle = display.copy(fontFamily = RiyoSerif, fontWeight = FontWeight.Normal, fontSize = 32.sp, lineHeight = 36.sp, letterSpacing = (-0.4).sp)
    /** Small-caps section label (spaced capitals). */
    val sectionLabel = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 1.8.sp)
}

/** Motion constants (ms). One entrance; the only repeating motion is the gated HAPPENING breath in [DigitalWorld]. */
object DioFreezeMotion {
    const val ENTER = 900
    const val TRANSITION = 420
    /** One breath of a HAPPENING leaf (in + out). */
    const val BREATH = 4800
    /** Frame budget of the breath: one draw every 100 ms (10 fps), never the display rate. */
    const val BREATH_FRAME_MS = 100L
}

/** WCAG 2.x contrast, pure (tests and runtime checks). */
object DioContrast {
    private fun channel(c: Float): Double = if (c <= 0.03928f) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    fun luminance(c: Color): Double = 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
    /** Ratio of [fg] (composited over [bg] if translucent) against [bg], which must be opaque. */
    fun ratio(fg: Color, bg: Color): Double {
        val f = luminance(if (fg.alpha < 1f) fg.compositeOver(bg) else fg)
        val b = luminance(bg)
        return (maxOf(f, b) + 0.05) / (minOf(f, b) + 0.05)
    }
}

/** The opaque surfaces text can sit on, per theme (canvas, glass, strong glass, and the tone containers). */
fun DioFreezeColors.textSurfaces(): Map<String, Color> = mapOf(
    "canvas" to canvas,
    "canvasTop" to canvasTop,
    "glass" to glass.compositeOver(canvas),
    "glassStrong" to glassStrong.compositeOver(canvas),
    "needsContainer" to needsContainer.compositeOver(glass.compositeOver(canvas)),
    "unknownContainer" to unknownContainer.compositeOver(glass.compositeOver(canvas)),
    "coverageContainer" to coverageContainer.compositeOver(canvas),
    "energyContainer" to energyContainer.compositeOver(canvas),
)

/** Every colour used for text, per theme. */
fun DioFreezeColors.textTokens(): Map<String, Color> = mapOf(
    "ink" to ink, "inkSoft" to inkSoft, "inkFaint" to inkFaint, "energyInk" to energyInk,
    "needsInk" to needsInk, "unknownInk" to unknownInk, "coverageInk" to coverageInk,
)
