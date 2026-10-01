package com.riyo.app.ui.design

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.riyo.app.ui.theme.RiyoColors
import com.riyo.app.ui.theme.RiyoTheme
import kotlin.math.PI
import kotlin.math.sin

/** The part of the day the sky shows. */
enum class DayPart { DAWN, DAY, DUSK, NIGHT;
    companion object {
        fun of(hour: Float): DayPart = when {
            hour < 5f || hour >= 20f -> NIGHT
            hour < 8f -> DAWN
            hour < 17.5f -> DAY
            else -> DUSK
        }
    }
}

/** Colours of the sky at one moment, including the text colours that read on it. */
@Immutable
data class SkyPalette(val top: Color, val bottom: Color, val text: Color, val textMuted: Color, val night: Boolean)

fun skyPalette(part: DayPart, c: RiyoColors): SkyPalette {
    val nightText = Color(0xFFF3EBDD); val nightMuted = Color(0xFFBFCBC6)
    if (c.isDark) return when (part) {
        DayPart.NIGHT -> SkyPalette(Color(0xFF0A1718), Color(0xFF13292A), nightText, nightMuted, true)
        DayPart.DAWN -> SkyPalette(Color(0xFF2A2420), Color(0xFF16292A), nightText, nightMuted, false)
        DayPart.DAY -> SkyPalette(Color(0xFF173031), Color(0xFF13292A), nightText, nightMuted, false)
        DayPart.DUSK -> SkyPalette(Color(0xFF33261E), Color(0xFF16292A), nightText, nightMuted, false)
    }
    return when (part) {
        DayPart.NIGHT -> SkyPalette(Color(0xFF14292B), Color(0xFF24403F), nightText, nightMuted, true)
        DayPart.DAWN -> SkyPalette(Color(0xFFF6DCC6), Color(0xFFF8EFE4), c.textPrimary, c.textSecondary, false)
        DayPart.DAY -> SkyPalette(Color(0xFFE6F2EF), Color(0xFFF7F1E7), c.textPrimary, c.textSecondary, false)
        DayPart.DUSK -> SkyPalette(Color(0xFFF2CFB2), Color(0xFFF6E4D3), c.textPrimary, c.textSecondary, false)
    }
}

/** Ambient (looping) motion switch. Tests turn it off so Compose can become idle. */
object RiyoAmbient { @Volatile var enabled: Boolean = true }

/** True when the user turned animations off (Settings › Accessibility › Remove animations). */
@Composable
fun reducedMotion(): Boolean {
    val ctx = LocalContext.current
    if (!RiyoAmbient.enabled) return true
    return remember {
        runCatching { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
            .getOrDefault(false)
    }
}

/**
 * THE LIVING SKY. The brand landscape, following the real clock: the sun climbs and sets along an arc
 * on the right (never behind the text), the moon and a few stars come out at night, and the water
 * swells gently when something needs you. Slow, ambient and never a badge; still when the
 * user removed animations.
 *
 * @param hour local time as a fraction (14.5 = 2:30 PM)
 * @param active something needs the user now
 */
@Composable
fun RiyoSky(hour: Float, active: Boolean, modifier: Modifier = Modifier, animate: Boolean = !reducedMotion()) {
    val c = RiyoTheme.colors
    val part = DayPart.of(hour)
    val sky = skyPalette(part, c)
    val drift = if (animate) {
        val t = rememberInfiniteTransition(label = "sky")
        val v by t.animateFloat(0f, 2f, infiniteRepeatable(tween(24_000, easing = LinearEasing), RepeatMode.Restart), label = "drift")
        v
    } else 0f
    val twinkle = if (animate && sky.night) {
        val t = rememberInfiniteTransition(label = "stars")
        val v by t.animateFloat(0.35f, 0.85f, infiniteRepeatable(tween(3_200), RepeatMode.Reverse), label = "twinkle")
        v
    } else 0.6f
    val swell = if (active) 0.075f else 0.05f

    Canvas(modifier.semantics { contentDescription = "" }) {
        val w = size.width; val h = size.height
        drawRect(Brush.verticalGradient(listOf(sky.top, sky.bottom)))

        fun wave(y0: Float, amp: Float, phase: Float): Path = Path().apply {
            moveTo(0f, h * y0)
            val steps = 48
            for (i in 1..steps) {
                val x = w * i / steps
                lineTo(x, h * y0 + amp * h * sin(((i.toFloat() / steps) * 2.2f + phase) * PI.toFloat()))
            }
            lineTo(w, h); lineTo(0f, h); close()
        }

        if (sky.night) {
            // Stars: fixed positions in the upper sky (seeded), gently twinkling.
            val stars = listOf(0.08f to 0.12f, 0.22f to 0.30f, 0.36f to 0.08f, 0.52f to 0.22f, 0.61f to 0.06f, 0.74f to 0.34f,
                0.88f to 0.10f, 0.95f to 0.28f, 0.45f to 0.38f, 0.15f to 0.44f)
            stars.forEachIndexed { i, (sx, sy) ->
                val a = if (i % 2 == 0) twinkle else 1.2f - twinkle
                drawCircle(Color(0xFFF3EBDD).copy(alpha = a.coerceIn(0.2f, 0.9f)), radius = if (i % 3 == 0) 2.6f else 1.8f, center = Offset(w * sx, h * sy))
            }
            // Moon: crosses the right of the sky through the night (20:00 → 05:00).
            val p = (((hour - 20f + 24f) % 24f) / 9f).coerceIn(0f, 1f)
            val mx = w * (0.70f + 0.22f * p); val my = h * (0.46f - 0.30f * sin(PI.toFloat() * p))
            val r = h * 0.085f
            drawCircle(Color(0xFFF3EBDD).copy(alpha = 0.18f), radius = r * 2.2f, center = Offset(mx, my))
            drawCircle(Color(0xFFF3EBDD), radius = r, center = Offset(mx, my))
            drawCircle(sky.top, radius = r * 0.92f, center = Offset(mx + r * 0.42f, my - r * 0.18f))
        } else {
            // Sun: rises at 6, highest at midday, sets around 18:30, along the right side of the card.
            val p = ((hour - 6f) / 12.5f).coerceIn(0f, 1f)
            val sx = w * (0.72f + 0.20f * p); val sy = h * (0.58f - 0.40f * sin(PI.toFloat() * p))
            val r = h * 0.13f
            val warm = if (part == DayPart.DAY) c.sun else lerp(c.sun, c.coral, 0.35f)
            drawCircle(Brush.radialGradient(listOf(warm.copy(alpha = 0.35f), Color.Transparent), center = Offset(sx, sy), radius = r * 2.4f),
                radius = r * 2.4f, center = Offset(sx, sy))
            drawCircle(Brush.verticalGradient(listOf(lerp(warm, Color.White, 0.25f), warm), startY = sy - r, endY = sy + r), radius = r, center = Offset(sx, sy))
        }

        val dark = c.isDark || sky.night
        if (dark) {
            drawPath(wave(0.56f, swell * 0.8f, 0.1f + drift), c.sand.copy(alpha = 0.10f))
            drawPath(wave(0.66f, swell, 0.9f - drift), Brush.verticalGradient(listOf(c.teal.copy(alpha = 0.32f), c.teal.copy(alpha = 0.12f)), startY = h * 0.58f, endY = h))
            drawPath(wave(0.78f, swell * 0.85f, 1.6f + drift * 0.5f), Brush.verticalGradient(listOf(Color(0xFF1E4446), sky.bottom), startY = h * 0.70f, endY = h))
        } else {
            drawPath(wave(0.56f, swell * 0.8f, 0.1f + drift), c.sand.copy(alpha = 0.55f))
            drawPath(wave(0.66f, swell, 0.9f - drift), Brush.verticalGradient(listOf(c.aqua.copy(alpha = 0.55f), c.aqua.copy(alpha = 0.25f)), startY = h * 0.58f, endY = h))
            drawPath(wave(0.78f, swell * 0.85f, 1.6f + drift * 0.5f), Brush.verticalGradient(listOf(c.teal.copy(alpha = 0.75f), c.deepTeal.copy(alpha = 0.85f)), startY = h * 0.70f, endY = h))
        }
    }
}
