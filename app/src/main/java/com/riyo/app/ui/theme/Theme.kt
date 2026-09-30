package com.riyo.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel

/*
 * RiyoTheme (Phase 3D): Riyo's tokens are the source of truth; Material 3 only receives a scheme
 * mapped from them, so every Material component (and every existing screen) already speaks Riyo.
 */

/** Material's roles, filled from Riyo's semantic tokens. */
private fun RiyoColors.toMaterial(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = aquaContainer,
        onPrimaryContainer = if (isDark) cream else deepTeal,
        inversePrimary = aqua,
        secondary = terracotta,
        onSecondary = if (isDark) background else Color.White,
        secondaryContainer = sandContainer,
        onSecondaryContainer = if (isDark) cream else brown,
        tertiary = olive,
        onTertiary = if (isDark) background else Color.White,
        tertiaryContainer = if (isDark) Color(0xFF2C3A24) else Color(0xFFE6EDDC),
        onTertiaryContainer = if (isDark) cream else Color(0xFF3C4A2E),
        background = background,
        onBackground = textPrimary,
        surface = background,
        onSurface = textPrimary,
        surfaceVariant = surfaceMuted,
        onSurfaceVariant = textSecondary,
        surfaceTint = Color.Transparent,
        surfaceBright = surfaceElevated,
        surfaceDim = backgroundSecondary,
        surfaceContainerLowest = surfaceElevated,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surfaceMuted,
        surfaceContainerHighest = surfaceMuted,
        inverseSurface = if (isDark) cream else textPrimary,
        inverseOnSurface = if (isDark) background else cream,
        outline = outline,
        outlineVariant = divider,
        scrim = Color(0x66101A1B),
        error = error,
        onError = if (isDark) background else Color.White,
        errorContainer = if (isDark) Color(0xFF4A2A22) else Color(0xFFF8E1D8),
        onErrorContainer = if (isDark) cream else Color(0xFF6E2A1A),
    )
}

private val RiyoShapes = Shapes(
    extraSmall = RoundedCornerShape(RiyoRadius.small),
    small = RoundedCornerShape(RiyoRadius.small),
    medium = RoundedCornerShape(RiyoRadius.medium),
    large = RoundedCornerShape(RiyoRadius.large),
    extraLarge = RoundedCornerShape(RiyoRadius.hero),
)

/** Colours per attention level (kept for existing callers). */
@Immutable
data class RiyoExtraColors(val critical: Color, val important: Color, val normal: Color, val low: Color, val noise: Color)

val LocalRiyoColors = staticCompositionLocalOf { RiyoExtraColors(Color.Red, Color.Red, Color.Red, Color.Gray, Color.Gray) }

/** Access to Riyo tokens from any composable: `RiyoTheme.colors.textMuted`. */
object RiyoTheme {
    val colors: RiyoColors
        @Composable @ReadOnlyComposable get() = LocalRiyoTokens.current
}

@Composable
fun RiyoTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val tokens = if (dark) DarkRiyoColors else LightRiyoColors
    val levels = RiyoExtraColors(
        critical = tokens.safety,
        important = tokens.terracotta,
        normal = tokens.teal,
        low = tokens.mist,
        noise = if (dark) tokens.outline else Color(0xFFD5CCBF),
    )
    CompositionLocalProvider(LocalRiyoTokens provides tokens, LocalRiyoColors provides levels) {
        MaterialTheme(colorScheme = tokens.toMaterial(), typography = RiyoMaterialTypography, shapes = RiyoShapes, content = content)
    }
}

@Composable
fun PriorityLevel.color(): Color {
    val c = LocalRiyoColors.current
    return when (this) {
        PriorityLevel.CRITICAL -> c.critical
        PriorityLevel.IMPORTANT -> c.important
        PriorityLevel.NORMAL -> c.normal
        PriorityLevel.LOW -> c.low
        PriorityLevel.NOISE -> c.noise
    }
}

/** Each Space's accent, from the brand palette only (the reference board's Space icon colours). */
fun Category.tint(): Color = when (this) {
    Category.FINANCE -> RiyoPalette.Sun
    Category.WORK -> RiyoPalette.Teal
    Category.PERSONAL -> RiyoPalette.Coral
    Category.SOCIAL -> RiyoPalette.Olive
    Category.SHOPPING -> RiyoPalette.Terracotta
    Category.ENTERTAINMENT -> RiyoPalette.DeepTeal
    Category.TRAVEL_DELIVERY -> RiyoPalette.Aqua
    Category.CALENDAR -> RiyoPalette.Coral
    Category.NEWS -> RiyoPalette.Brown
    Category.OTHER -> RiyoPalette.Mist
}
