package com.riyo.app.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/*
 * Riyo design tokens (Phase 3D). The ONLY place brand colours are written as hex: everything else
 * reads semantic tokens through `RiyoTheme.colors` (or the Material scheme mapped from them).
 * Values were sampled from the approved UI reference board and then adjusted only where WCAG AA
 * required it (see docs/RIYO_DESIGN_SYSTEM.md).
 */

/** Raw brand palette (sampled from the reference board). Use semantic tokens in UI code, not these. */
object RiyoPalette {
    val Sand = Color(0xFFF2DBC0)
    val Cream = Color(0xFFFDF6EB)
    val Aqua = Color(0xFF74D0CC)
    val Teal = Color(0xFF2E9A98)
    val TealDeep = Color(0xFF1F7F7D)       // board teal, deepened so white text on it meets AA
    val DeepTeal = Color(0xFF185C5E)
    val NavTeal = Color(0xFF116F74)
    val Olive = Color(0xFF80956B)
    val Terracotta = Color(0xFFCC7956)
    val Coral = Color(0xFFD86A55)          // the board's shopping / personal accent
    val Brown = Color(0xFF6B5742)
    val Mist = Color(0xFFDBE2DB)
    val Sun = Color(0xFFF5A451)
    val WarmWhite = Color(0xFFFFFBF5)
    val Black = Color(0xFF111111)
}

@Immutable
data class RiyoColors(
    val isDark: Boolean,
    // Surfaces
    val background: Color,
    val backgroundSecondary: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceMuted: Color,
    val sandContainer: Color,
    val aquaContainer: Color,
    val divider: Color,
    val outline: Color,
    // Brand
    val sand: Color,
    val cream: Color,
    val aqua: Color,
    val teal: Color,
    val deepTeal: Color,
    val olive: Color,
    val terracotta: Color,
    val coral: Color,
    val brown: Color,
    val mist: Color,
    val sun: Color,
    // Actions
    val primary: Color,
    val onPrimary: Color,
    val navSelected: Color,
    val navUnselected: Color,
    // Text
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val textOnPrimary: Color,
    // Meaning
    val attention: Color,
    val important: Color,
    val safety: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    // Charts
    val chart: Color,
    val chartSoft: Color,
    val chartTrack: Color,
    // Home V3: the Attention Center's calm dark surface (OLED-friendly in dark mode)
    val command: Color,
    val commandEnd: Color,
    val onCommand: Color,
    val onCommandMuted: Color,
)

val LightRiyoColors = RiyoColors(
    isDark = false,
    background = Color(0xFFF9F3E9),
    backgroundSecondary = Color(0xFFF4EDE2),
    surface = Color(0xFFFCF8F2),
    surfaceElevated = RiyoPalette.WarmWhite,
    surfaceMuted = Color(0xFFEDE6DB),
    sandContainer = Color(0xFFFAE8D5),
    aquaContainer = Color(0xFFD9F0EC),
    divider = Color(0xFFEBE2D6),
    outline = Color(0xFFCFC6B8),
    sand = RiyoPalette.Sand,
    cream = RiyoPalette.Cream,
    aqua = RiyoPalette.Aqua,
    teal = RiyoPalette.Teal,
    deepTeal = RiyoPalette.DeepTeal,
    olive = RiyoPalette.Olive,
    terracotta = RiyoPalette.Terracotta,
    coral = RiyoPalette.Coral,
    brown = RiyoPalette.Brown,
    mist = RiyoPalette.Mist,
    sun = RiyoPalette.Sun,
    primary = RiyoPalette.TealDeep,
    onPrimary = Color.White,
    navSelected = RiyoPalette.NavTeal,
    navUnselected = Color(0xFF8E877D),
    textPrimary = Color(0xFF1B2628),
    textSecondary = Color(0xFF535E5F),
    textMuted = Color(0xFF677070),
    textOnPrimary = Color.White,
    attention = Color(0xFFA85A3A),
    important = RiyoPalette.DeepTeal,
    safety = Color(0xFFB4533A),
    success = Color(0xFF5E7A48),
    warning = Color(0xFF9A6B2E),
    error = Color(0xFFB4533A),
    chart = RiyoPalette.Teal,
    chartSoft = RiyoPalette.Aqua,
    chartTrack = Color(0xFFEFE6D9),
    command = Color(0xFF0F2B2C),
    commandEnd = Color(0xFF17403F),
    onCommand = Color(0xFFF3EBDD),
    onCommandMuted = Color(0xFFB7C8C3),
)

/** A deliberate night palette: deep teal near-black, cream text, muted aqua; never pure black or neon. */
val DarkRiyoColors = RiyoColors(
    isDark = true,
    background = Color(0xFF0E1B1C),
    backgroundSecondary = Color(0xFF122324),
    surface = Color(0xFF16292A),
    surfaceElevated = Color(0xFF1C3233),
    surfaceMuted = Color(0xFF223A3B),
    sandContainer = Color(0xFF3A3024),
    aquaContainer = Color(0xFF1E4446),
    divider = Color(0xFF263D3E),
    outline = Color(0xFF3E5657),
    sand = Color(0xFFE3C9A8),
    cream = Color(0xFFF3EBDD),
    aqua = RiyoPalette.Aqua,
    teal = Color(0xFF52B5B1),
    deepTeal = Color(0xFF9FDCD6),
    olive = Color(0xFFA5B88F),
    terracotta = Color(0xFFD9906E),
    coral = Color(0xFFE58C78),
    brown = Color(0xFFC7AE92),
    mist = Color(0xFF8FA09A),
    sun = Color(0xFFF2A860),
    primary = RiyoPalette.Aqua,
    onPrimary = Color(0xFF0E1B1C),
    navSelected = RiyoPalette.Aqua,
    navUnselected = Color(0xFF8A9A96),
    textPrimary = Color(0xFFF3EBDD),
    textSecondary = Color(0xFFBFC8C3),
    textMuted = Color(0xFF94A09C),
    textOnPrimary = Color(0xFF0E1B1C),
    attention = Color(0xFFE3A07F),
    important = RiyoPalette.Aqua,
    safety = Color(0xFFF08F78),
    success = Color(0xFFA5C38D),
    warning = Color(0xFFE7B872),
    error = Color(0xFFF08F78),
    chart = Color(0xFF52B5B1),
    chartSoft = Color(0xFF2E6F6E),
    chartTrack = Color(0xFF1E3435),
    command = Color(0xFF081213),
    commandEnd = Color(0xFF10201F),
    onCommand = Color(0xFFF3EBDD),
    onCommandMuted = Color(0xFFA9B8B4),
)

/*
 * Look 1, the earth-and-terracotta colours, approved by name in the owner's f.1 line (the colour sheet
 * LOOK1_COLOUR_SHEET_DRAFT_R4_2026-11-28.md, sha256 1a52901a..., section a.2 rows 1 to 46 and a.4.1). They sit BESIDE the
 * sets above, which are the frozen set and never move. Only the Look 1 routes (ui/RiyoLookRoutes.kt) draw them.
 * Rows 27 and 28 (navSelected, navUnselected) carry the four values the owner's Look 2 approval line names
 * (LOOK2_APPROVAL_LINE_PASTED.txt, sha256 8d37eb6d80e8f7761aaf03aefdf5f816d386c4b814db79c02c7ae4988146e463): #9A5238 / #E0A286
 * and #7A6C64 / #C3B2A4 (Look 2 plan R5, C-6). Each equals an existing Look 1 role (primary, olive; dark terracotta, olive).
 */
val Look1LightRiyoColors = RiyoColors(
    isDark = false,
    background = Color(0xFFFCF1E5),
    backgroundSecondary = Color(0xFFF6E9DC),
    surface = Color(0xFFFFF9F2),
    surfaceElevated = Color(0xFFFFFCF8),
    surfaceMuted = Color(0xFFF2E6D9),
    sandContainer = Color(0xFFFBE6D0),
    aquaContainer = Color(0xFFF1E2D5),
    divider = Color(0xFFF0E0D0),
    outline = Color(0xFF9A7A63),
    sand = Color(0xFFF2DBC0),
    cream = Color(0xFFFDF6EB),
    aqua = Color(0xFFB96F55),
    teal = Color(0xFF8A4418),
    deepTeal = Color(0xFF5A1A0C),
    olive = Color(0xFF7A6C64),
    terracotta = Color(0xFFA9603F),
    coral = Color(0xFFC25A44),
    brown = Color(0xFF6B5742),
    mist = Color(0xFFDBE2DB),
    sun = Color(0xFFB27326),
    primary = Color(0xFF9A5238),
    onPrimary = Color(0xFFFFFFFF),
    navSelected = Color(0xFF9A5238),
    navUnselected = Color(0xFF7A6C64),
    textPrimary = Color(0xFF2E1A10),
    textSecondary = Color(0xFF6E5547),
    textMuted = Color(0xFF76604F),
    textOnPrimary = Color(0xFFFFFFFF),
    attention = Color(0xFF9A4E30),
    important = Color(0xFF5A1A0C),
    safety = Color(0xFFB82A25),
    success = Color(0xFF656B07),
    warning = Color(0xFF825A22),
    error = Color(0xFFB82A25),
    chart = Color(0xFFB96F55),
    chartSoft = Color(0xFFFBE6D0),
    chartTrack = Color(0xFFE8E4DF),
    command = Color(0xFF0F2B2C),
    commandEnd = Color(0xFF17403F),
    onCommand = Color(0xFFF3EBDD),
    onCommandMuted = Color(0xFFB7C8C3),
)

val Look1DarkRiyoColors = RiyoColors(
    isDark = true,
    background = Color(0xFF1B1310),
    backgroundSecondary = Color(0xFF211814),
    surface = Color(0xFF271C16),
    surfaceElevated = Color(0xFF2E221B),
    surfaceMuted = Color(0xFF342B26),
    sandContainer = Color(0xFF3A2A1F),
    aquaContainer = Color(0xFF5C3626),
    divider = Color(0xFF3A2A20),
    outline = Color(0xFF8E735F),
    sand = Color(0xFFE3C9A8),
    cream = Color(0xFFF3E7DC),
    aqua = Color(0xFFC27150),
    teal = Color(0xFFE3A574),
    deepTeal = Color(0xFFF4C9A6),
    olive = Color(0xFFC3B2A4),
    terracotta = Color(0xFFE0A286),
    coral = Color(0xFFE58C78),
    brown = Color(0xFFC7AE92),
    mist = Color(0xFF8FA09A),
    sun = Color(0xFFF2A860),
    primary = Color(0xFFE3A574),
    onPrimary = Color(0xFF1B1310),
    navSelected = Color(0xFFE0A286),
    navUnselected = Color(0xFFC3B2A4),
    textPrimary = Color(0xFFF3E7DC),
    textSecondary = Color(0xFFC4AE9C),
    textMuted = Color(0xFFAE937F),
    textOnPrimary = Color(0xFF1B1310),
    attention = Color(0xFFE3A07F),
    important = Color(0xFFF4C9A6),
    safety = Color(0xFFFF8A80),
    success = Color(0xFFADA96B),
    warning = Color(0xFFE7B872),
    error = Color(0xFFFF8A80),
    chart = Color(0xFFC27150),
    chartSoft = Color(0xFF3A2A1F),
    chartTrack = Color(0xFF4A3C33),
    command = Color(0xFF081213),
    commandEnd = Color(0xFF10201F),
    onCommand = Color(0xFFF3EBDD),
    onCommandMuted = Color(0xFFA9B8B4),
)

/**
 * APPROVED by name: the Look 2 bar's three LIGHT values, darkened "just enough" under the owner's dialog answer of 3 Dec 2026,
 * 13:44 IST ("Darken just enough"), because rows 27 and 28 and the underline/disc failed over the light scene floors (L2-T3,
 * build 131 run 21). Each keeps its hue (HSL, within 0.5 degree) and loses the least lightness that reaches 4.5:1 for the
 * labels and 3:1 for the marks on EVERY light scene floor (Home and Dio, every day part); the worst floor for all three is
 * Home at dusk, #F8DCC6. They replace, on the light bar only: #9A5238 (row 27), #7A6C64 (row 28) and #B96F55 (aqua, as the
 * underline and the disc). Rows 27 and 28 and aqua themselves are unchanged, and the dark bar is unchanged. The owner approved
 * #975138, #6E625B and #B76D54 by name on 3 Dec 2026 (dialog record OWNER_DIALOG_ANSWERS_LOOK2_THRIVE_Q1_Q4_1203.md, sha256
 * 3a4a515b3072f27fb3aba1bbaa3adac72f40ab8be045fa5a8b217f01aeb86a09; Master's pin MP-L2-7).
 */
object Look2LightBarApproved {
    /** Was #9A5238; worst 4.52:1 (Home dusk); 5.31 on the Look 1 bar ground, 5.36 on the frozen ground. */
    val selected = Color(0xFF975138)
    /** Was #7A6C64; worst 4.51:1 (Home dusk); 5.29 on the Look 1 bar ground, 5.34 on the frozen ground. */
    val unselected = Color(0xFF6E625B)
    /** Was #B96F55; worst 3.01:1 (Home dusk); 3.54 on the Look 1 bar ground; the white house on it 3.94. */
    val mark = Color(0xFFB76D54)
}

/** A Look 1 value with its light and dark form. */
@Immutable
data class Look1Pair(val light: Color, val dark: Color) {
    fun of(dark: Boolean): Color = if (dark) this.dark else light
}

/** Look 1's own values for the five Material roles that Theme.kt writes by hand (sheet a.2 rows 42 to 46). */
object Look1MaterialRoles {
    val tertiaryContainer = Look1Pair(Color(0xFFFBE6D0), Color(0xFF3A2A1F))
    val onTertiaryContainer = Look1Pair(Color(0xFF2E1A10), Color(0xFFF3E7DC))
    val errorContainer = Look1Pair(Color(0xFFF3DDD2), Color(0xFF45281F))
    val onErrorContainer = Look1Pair(Color(0xFF6E2A1A), Color(0xFFF0B39C))
    val scrim = Look1Pair(Color(0x66493F3A), Color(0x99000000))
}

/** The nine earth tones (sheet a.4.1): Space colours (a.4.2) and Rio's moment-kind dots (a.4.3), on Look 1 pages only. */
object Look1Earth {
    val Terracotta = Look1Pair(Color(0xFF7A4629), Color(0xFFB16E4C))
    val Clay = Look1Pair(Color(0xFF845E57), Color(0xFFDCB2A6))
    val Brick = Look1Pair(Color(0xFF6E1F19), Color(0xFFD1746E))
    val Sienna = Look1Pair(Color(0xFFA16846), Color(0xFFBD864E))
    val Ochre = Look1Pair(Color(0xFF9B7E25), Color(0xFFC29F46))
    val Khaki = Look1Pair(Color(0xFF887E6B), Color(0xFFD2BF94))
    val Olive = Look1Pair(Color(0xFF656B07), Color(0xFFADA96B))
    val Umber = Look1Pair(Color(0xFF433430), Color(0xFF8F7D78))
    val Stone = Look1Pair(Color(0xFF575452), Color(0xFF969490))
}

val LocalRiyoTokens = staticCompositionLocalOf { LightRiyoColors }

/** Spacing scale (dp). Nothing else. */
object RiyoSpacing {
    val xxs = 4.dp
    val xs = 8.dp
    val s = 12.dp
    val m = 16.dp
    val l = 20.dp
    val xl = 24.dp
    val xxl = 32.dp
    val xxxl = 40.dp
    val huge = 48.dp
    /** Side margin of every screen. */
    val gutter = 20.dp
    /** Inside a card. */
    val card = 16.dp
    /** Between sections. */
    val section = 24.dp
}

/** Corner radii. */
object RiyoRadius {
    val small = 10.dp
    val medium = 16.dp
    val large = 24.dp
    val hero = 28.dp
    val pill = 999.dp
}

/** Elevation: almost none. Surfaces separate by tone; only floating things get a whisper of shadow. */
object RiyoElevation {
    val none = 0.dp
    val floating = 2.dp
    /** Shadow tint for floating elements (warm, never black). */
    val shadowAlpha = 0.06f
}

object RiyoMotion {
    const val SHORT = 150
    const val MEDIUM = 250
    const val LONG = 400
    val easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    /** Screens rise this far while fading in. */
    val rise = 8.dp
}

object RiyoIconSize {
    val inline = 20.dp
    val nav = 26.dp
    val space = 32.dp
    val tile = 48.dp
    val hero = 56.dp
}

object RiyoOpacity {
    const val disabled = 0.38f
    const val subtle = 0.6f
    const val tint = 0.14f
}
