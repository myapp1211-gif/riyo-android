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
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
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


/** A timed moment on the day line ("3 PM · Meeting"). */
@Immutable data class SkyMark(val hour: Float, val label: String)

/** Something in progress on the water: a parcel ([boat]) or a ride/trip (a light), at [progress] 0..1 along its path. */
@Immutable data class SkyBoat(val progress: Float, val done: Boolean, val boat: Boolean)

/**
 * THE LIVING SKY. The brand landscape, following the real clock: the sun climbs and sets along an arc
 * on the right (never behind the text), the moon and a few stars come out at night. Phase 4H makes it
 * carry real state, without a single counter:
 * - the TIDE rises with what is waiting and falls as the user clears things;
 * - LANTERNS on the horizon are what Riyo is holding quietly;
 * - BOATS on the water are parcels and rides in progress, moving as updates arrive;
 * - the DAY LINE along the bottom marks today's timed moments, with now on it.
 * Slow and ambient; still when the user removed animations.
 *
 * @param hour local time as a fraction (14.5 = 2:30 PM)
 * @param active something needs the user now
 */
@Composable
fun RiyoSky(
    hour: Float, active: Boolean, modifier: Modifier = Modifier, animate: Boolean = !reducedMotion(),
    tide: Float = 0f, lanterns: Int = 0, boats: List<SkyBoat> = emptyList(), marks: List<SkyMark> = emptyList(), nowHour: Float = hour,
) {
    val c = RiyoTheme.colors
    val part = DayPart.of(hour)
    val sky = skyPalette(part, c)
    val drift = if (animate) {
        val t = rememberInfiniteTransition(label = "sky")
        val v by t.animateFloat(0f, 2f, infiniteRepeatable(tween(24_000, easing = LinearEasing), RepeatMode.Restart), label = "drift")
        v
    } else 0f
    val twinkle = if (animate && (sky.night || lanterns > 0)) {
        val t = rememberInfiniteTransition(label = "stars")
        val v by t.animateFloat(0.35f, 0.85f, infiniteRepeatable(tween(3_200), RepeatMode.Reverse), label = "twinkle")
        v
    } else 0.6f
    val tideNow by androidx.compose.animation.core.animateFloatAsState(tide.coerceIn(0f, 1f), tween(1_200), label = "tide")
    val swell = (if (active) 0.075f else 0.05f) + tideNow * 0.02f
    val rise = tideNow * 0.05f
    val ink = Color(0xFFF3EBDD)
    val density = androidx.compose.ui.platform.LocalDensity.current
    val labelPaint = androidx.compose.runtime.remember(density) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 10.5f * density.fontScale * density.density
            textAlign = android.graphics.Paint.Align.CENTER
            color = android.graphics.Color.argb(235, 0xF3, 0xEB, 0xDD)
        }
    }

    Canvas(modifier.semantics { contentDescription = "" }) {
        val w = size.width; val h = size.height
        drawRect(Brush.verticalGradient(listOf(sky.top, sky.bottom)))

        fun waveY(x: Float, y0: Float, amp: Float, phase: Float) = h * y0 + amp * h * sin(((x / w) * 2.2f + phase) * PI.toFloat())
        fun wave(y0: Float, amp: Float, phase: Float): Path = Path().apply {
            moveTo(0f, waveY(0f, y0, amp, phase))
            val steps = 48
            for (i in 1..steps) { val x = w * i / steps; lineTo(x, waveY(x, y0, amp, phase)) }
            lineTo(w, h); lineTo(0f, h); close()
        }

        if (sky.night) {
            // Stars: fixed positions in the upper sky (seeded), gently twinkling.
            val stars = listOf(0.08f to 0.12f, 0.22f to 0.30f, 0.36f to 0.08f, 0.52f to 0.22f, 0.61f to 0.06f, 0.74f to 0.34f,
                0.88f to 0.10f, 0.95f to 0.28f, 0.45f to 0.38f, 0.15f to 0.44f)
            stars.forEachIndexed { i, (sx, sy) ->
                val a = if (i % 2 == 0) twinkle else 1.2f - twinkle
                drawCircle(ink.copy(alpha = a.coerceIn(0.2f, 0.9f)), radius = if (i % 3 == 0) 2.6f else 1.8f, center = Offset(w * sx, h * sy))
            }
            // Moon: crosses the right of the sky through the night (20:00 → 05:00).
            val p = (((hour - 20f + 24f) % 24f) / 9f).coerceIn(0f, 1f)
            val mx = w * (0.70f + 0.22f * p); val my = h * (0.46f - 0.30f * sin(PI.toFloat() * p))
            val r = h * 0.085f
            drawCircle(ink.copy(alpha = 0.18f), radius = r * 2.2f, center = Offset(mx, my))
            drawCircle(ink, radius = r, center = Offset(mx, my))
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
        val y1 = 0.56f - rise; val y2 = 0.66f - rise; val y3 = 0.78f - rise
        val p1 = 0.1f + drift; val p2 = 0.9f - drift; val p3 = 1.6f + drift * 0.5f

        // Lanterns: what Riyo is holding quietly, far out on the horizon (up to 7 drawn; the count is said elsewhere).
        repeat(lanterns.coerceAtMost(7)) { i ->
            val x = w * (0.56f + 0.045f * i)
            val y = waveY(x, y1, swell * 0.8f, p1) - 5.dp.toPx() + sin((drift + i * 0.37f) * PI.toFloat()) * 1.5.dp.toPx()
            val glow = if (i % 2 == 0) twinkle else 1.2f - twinkle
            drawCircle(c.sun.copy(alpha = 0.22f * glow + 0.08f), radius = 5.dp.toPx(), center = Offset(x, y))
            drawCircle(lerp(c.sun, Color.White, 0.35f), radius = 2.dp.toPx(), center = Offset(x, y))
        }

        if (dark) {
            drawPath(wave(y1, swell * 0.8f, p1), c.sand.copy(alpha = 0.10f))
            drawPath(wave(y2, swell, p2), Brush.verticalGradient(listOf(c.teal.copy(alpha = 0.32f), c.teal.copy(alpha = 0.12f)), startY = h * y2, endY = h))
        } else {
            drawPath(wave(y1, swell * 0.8f, p1), c.sand.copy(alpha = 0.55f))
            drawPath(wave(y2, swell, p2), Brush.verticalGradient(listOf(c.aqua.copy(alpha = 0.55f), c.aqua.copy(alpha = 0.25f)), startY = h * y2, endY = h))
        }

        if (dark) drawPath(wave(y3, swell * 0.85f, p3), Brush.verticalGradient(listOf(Color(0xFF1E4446), sky.bottom), startY = h * y3, endY = h))
        else drawPath(wave(y3, swell * 0.85f, p3), Brush.verticalGradient(listOf(c.teal.copy(alpha = 0.75f), c.deepTeal.copy(alpha = 0.85f)), startY = h * y3, endY = h))

        // Boats and lights on the water: things on their way, moving along their path.
        boats.take(3).forEachIndexed { i, b ->
            val x = w * (if (b.done) 0.9f else 0.10f + 0.70f * b.progress.coerceIn(0f, 1f)) + i * 6.dp.toPx()
            val y = waveY(x, y3, swell * 0.85f, p3)
            val a = if (b.done) 0.45f else 1f
            val hullInk = if (dark) ink else c.deepTeal
            if (b.boat) {
                val hw = 9.dp.toPx(); val hh = 4.dp.toPx()
                drawPath(Path().apply { moveTo(x - hw, y - hh); lineTo(x + hw, y - hh); lineTo(x + hw * 0.6f, y); lineTo(x - hw * 0.6f, y); close() }, hullInk.copy(alpha = a))
                drawPath(Path().apply { moveTo(x, y - hh); lineTo(x, y - hh - 11.dp.toPx()); lineTo(x + 7.dp.toPx(), y - hh - 2.dp.toPx()); close() },
                    (if (dark) c.sun else c.cream).copy(alpha = a))
            } else {
                drawLine(c.sun.copy(alpha = 0.35f * a), Offset(x - 16.dp.toPx(), y - 3.dp.toPx()), Offset(x, y - 3.dp.toPx()), strokeWidth = 2.dp.toPx())
                drawCircle(c.sun.copy(alpha = 0.3f * a), radius = 6.dp.toPx(), center = Offset(x, y - 3.dp.toPx()))
                drawCircle(lerp(c.sun, Color.White, 0.3f).copy(alpha = a), radius = 3.dp.toPx(), center = Offset(x, y - 3.dp.toPx()))
            }
        }

        // The day line: 6 AM → 11 PM along the bottom, today's timed moments on it, and now.
        if (marks.isNotEmpty()) {
            val ly = h - 16.dp.toPx()
            val x0 = w * 0.06f; val x1 = w * 0.94f
            fun xOf(hh: Float) = x0 + (x1 - x0) * ((hh - 6f) / 17f).coerceIn(0f, 1f)
            drawLine(ink.copy(alpha = 0.35f), Offset(x0, ly), Offset(x1, ly), strokeWidth = 1.dp.toPx(),
                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
            val nx = xOf(nowHour)
            drawLine(ink.copy(alpha = 0.8f), Offset(x0, ly), Offset(nx, ly), strokeWidth = 1.5.dp.toPx())
            drawCircle(c.sun, radius = 3.5.dp.toPx(), center = Offset(nx, ly))
            var lastLabelX = -1e9f
            var above = false
            marks.forEach { m ->
                val mx = xOf(m.hour)
                val past = m.hour < nowHour
                drawCircle(ink.copy(alpha = if (past) 0.45f else 1f), radius = 3.dp.toPx(), center = Offset(mx, ly))
                above = if (mx - lastLabelX < 90.dp.toPx()) !above else true
                val ty = if (above) ly - 8.dp.toPx() else ly + 13.dp.toPx()
                labelPaint.alpha = if (past) 130 else 235
                drawContext.canvas.nativeCanvas.drawText(m.label, mx.coerceIn(40.dp.toPx(), w - 40.dp.toPx()), ty, labelPaint)
                lastLabelX = mx
            }
        }
    }
}
