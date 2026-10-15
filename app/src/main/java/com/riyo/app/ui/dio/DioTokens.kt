package com.riyo.app.ui.dio

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riyo.app.ui.theme.RiyoColors
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme

/*
 * DIO PROTOTYPE VISUAL SYSTEM — semantic tokens (docs/prototype/DIO_VISUAL_SYSTEM.md).
 *
 * Derived from Riyo's own tokens (ui/theme/Tokens.kt), never new hex: the warm sand/cream light canvas and the deep
 * teal night canvas stay Riyo's, with restrained accents (teal, aqua, olive green, sun orange). Every text colour is an
 * existing AA-checked text token. Dark mode comes for free: the source tokens switch with the theme.
 *
 * Every Dio prototype screen reads colours through [DioTheme.colors], spacing through [DioSpace], shapes through
 * [DioShape] and type through [DioType]. No hard-coded colours or dp outside this file and DioSurfaces/DioWorldMap.
 */
@Immutable
data class DioColors(
    val isDark: Boolean,
    /** Page background (warm cream by day, deep teal by night). */
    val canvas: Color,
    /** The "world" field: a soft gradient from [worldTop] to [worldBottom]. */
    val worldTop: Color,
    val worldBottom: Color,
    /** Soft land masses inside the world field (static, low alpha). */
    val landA: Color,
    val landB: Color,
    /** Rounded surfaces: resting and raised (tone, not shadow). */
    val surface: Color,
    val surfaceRaised: Color,
    val surfaceSunk: Color,
    val hairline: Color,
    /** Text: primary, secondary, faint (all AA on [surface] and [canvas]). */
    val ink: Color,
    val inkSoft: Color,
    val inkFaint: Color,
    /** Restrained accents. */
    val teal: Color,
    val aqua: Color,
    val green: Color,
    val orange: Color,
    /** Something in progress right now (paired with a shape cue, never colour alone). */
    val live: Color,
    /** Riyo cannot see fully (coverage); paired with an icon and words. */
    val coverage: Color,
    val coverageContainer: Color,
    /** The "Prototype" marker. */
    val markerInk: Color,
    val markerOutline: Color,
)

private fun RiyoColors.toDio(): DioColors = DioColors(
    isDark = isDark,
    canvas = background,
    worldTop = if (isDark) aquaContainer.copy(alpha = 0.55f).compositeOver(background) else aquaContainer.copy(alpha = 0.75f).compositeOver(background),
    worldBottom = if (isDark) surface else sandContainer.copy(alpha = 0.55f).compositeOver(background),
    landA = olive.copy(alpha = if (isDark) 0.12f else 0.14f),
    landB = sand.copy(alpha = if (isDark) 0.08f else 0.30f),
    surface = surface,
    surfaceRaised = surfaceElevated,
    surfaceSunk = surfaceMuted,
    hairline = divider,
    ink = textPrimary,
    inkSoft = textSecondary,
    inkFaint = textMuted,
    teal = teal,
    aqua = aqua,
    green = olive,
    orange = sun,
    live = teal,
    coverage = warning,
    coverageContainer = sandContainer,
    markerInk = textSecondary,
    markerOutline = outline,
)

private val LightDio = com.riyo.app.ui.theme.LightRiyoColors.toDio()
private val DarkDio = com.riyo.app.ui.theme.DarkRiyoColors.toDio()

object DioTheme {
    val colors: DioColors
        @Composable @ReadOnlyComposable get() = if (RiyoTheme.colors.isDark) DarkDio else LightDio
}

/** Spacing: Riyo's scale, named by role. */
object DioSpace {
    val gutter = RiyoSpacing.gutter
    val inset = RiyoSpacing.m
    val gap = RiyoSpacing.s
    val tight = RiyoSpacing.xs
    val hair = RiyoSpacing.xxs
    val section = RiyoSpacing.xl
    /** Height of the world visual on the landing. */
    val world = 340.dp
    /** Minimum touch target (accessibility). */
    val touch = 48.dp
    /** Minimum height of an entry row. */
    val row = 64.dp
}

/** Soft, rounded, organic: large radii, no sharp corners. */
object DioShape {
    val world = RoundedCornerShape(36.dp)
    val surface = RoundedCornerShape(28.dp)
    val row = RoundedCornerShape(22.dp)
    val tile = RoundedCornerShape(24.dp)
    val pill = RoundedCornerShape(50)
}

/** Restrained type roles over the app's Material typography (scales with the user's font size). */
object DioType {
    val title: TextStyle @Composable @ReadOnlyComposable get() = MaterialTheme.typography.headlineLarge
    val worldLine: TextStyle @Composable @ReadOnlyComposable get() = MaterialTheme.typography.titleMedium
    val section: TextStyle @Composable @ReadOnlyComposable get() =
        MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp)
    val rowTitle: TextStyle @Composable @ReadOnlyComposable get() = MaterialTheme.typography.titleSmall
    val body: TextStyle @Composable @ReadOnlyComposable get() = MaterialTheme.typography.bodyMedium
    val caption: TextStyle @Composable @ReadOnlyComposable get() = MaterialTheme.typography.labelSmall
    val marker: TextStyle @Composable @ReadOnlyComposable get() =
        MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp)
}

/** Motion: one-time entrances only; nothing loops. Durations in ms. */
object DioMotion {
    const val ENTER = 900
    const val FOCUS = 220
}
