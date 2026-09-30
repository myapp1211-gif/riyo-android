package com.riyo.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel

// Calm, warm neutrals with one deep-teal accent and a single amber "focus" color.
private val Ink = Color(0xFF16201F)
private val Teal = Color(0xFF1E4E48)
private val TealSoft = Color(0xFFDCEAE6)
private val Amber = Color(0xFFE6A24C)
private val Paper = Color(0xFFF6F5F1)
private val Card = Color(0xFFFFFFFF)
private val Mist = Color(0xFFEDECE7)

private val LightColors = lightColorScheme(
    primary = Teal,
    onPrimary = Color.White,
    primaryContainer = TealSoft,
    onPrimaryContainer = Color(0xFF0E2E2A),
    secondary = Amber,
    onSecondary = Ink,
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = Mist,
    onSurfaceVariant = Color(0xFF5B6664),
    surfaceContainerLowest = Card,
    surfaceContainerLow = Card,
    surfaceContainer = Color(0xFFF1F0EB),
    surfaceContainerHigh = Mist,
    outline = Color(0xFFBFC6C3),
    outlineVariant = Color(0xFFE2E2DC),
    error = Color(0xFFC2412F),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8FD0C3),
    onPrimary = Color(0xFF00382F),
    primaryContainer = Color(0xFF1F3B37),
    onPrimaryContainer = Color(0xFFCDEBE4),
    secondary = Color(0xFFF2B35B),
    onSecondary = Color(0xFF2A1A00),
    background = Color(0xFF0F1211),
    onBackground = Color(0xFFE3E6E4),
    surface = Color(0xFF0F1211),
    onSurface = Color(0xFFE3E6E4),
    surfaceVariant = Color(0xFF1F2423),
    onSurfaceVariant = Color(0xFFA3ADAA),
    surfaceContainerLowest = Color(0xFF151918),
    surfaceContainerLow = Color(0xFF171B1A),
    surfaceContainer = Color(0xFF1B201F),
    surfaceContainerHigh = Color(0xFF232928),
    outline = Color(0xFF4A5452),
    outlineVariant = Color(0xFF2B3230),
    error = Color(0xFFFF8A76),
)

@Immutable
data class RiyoExtraColors(
    val critical: Color,
    val important: Color,
    val normal: Color,
    val low: Color,
    val noise: Color,
)

val LocalRiyoColors = staticCompositionLocalOf {
    RiyoExtraColors(Color.Red, Color(0xFFE08A2E), Color(0xFF3F8F6B), Color.Gray, Color.LightGray)
}

private val Sans = FontFamily.SansSerif

private val RiyoTypography = Typography(
    displaySmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Light, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = Sans, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = Sans, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Sans, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp),
    labelSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.6.sp),
)

private val RiyoShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(26.dp),
)

@Composable
fun RiyoTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val extra = if (dark) {
        RiyoExtraColors(Color(0xFFFF7F6E), Color(0xFFF2B35B), Color(0xFF7CC4A4), Color(0xFF8A9491), Color(0xFF5B6462))
    } else {
        RiyoExtraColors(Color(0xFFD2452F), Color(0xFFE08A2E), Color(0xFF3F8F6B), Color(0xFF98A09D), Color(0xFFC3C8C5))
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalRiyoColors provides extra) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = RiyoTypography,
            shapes = RiyoShapes,
            content = content,
        )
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

/** A quiet tint per category, used behind category icons. */
fun Category.tint(): Color = when (this) {
    Category.FINANCE -> Color(0xFF3C8C6E)
    Category.WORK -> Color(0xFF3F6FA8)
    Category.PERSONAL -> Color(0xFF2E9A8A)
    Category.SOCIAL -> Color(0xFFB0578D)
    Category.SHOPPING -> Color(0xFFC07A2C)
    Category.ENTERTAINMENT -> Color(0xFF8A5CC0)
    Category.TRAVEL_DELIVERY -> Color(0xFF3E86B5)
    Category.CALENDAR -> Color(0xFFC0564A)
    Category.NEWS -> Color(0xFF6B7478)
    Category.OTHER -> Color(0xFF7B8480)
}
