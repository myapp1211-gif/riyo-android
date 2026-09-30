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
