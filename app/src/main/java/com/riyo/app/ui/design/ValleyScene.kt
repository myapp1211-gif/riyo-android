package com.riyo.app.ui.design

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * THE VALLEY (Gate 8). The Home hero approved by the owner on 6 Oct 2026, ported faithfully from the approved reference
 * docs/design/home-valley/riyo-valley-v2.html (its `scene()` generator): the same seeded layout, colours, layers and
 * proportions. Three scenes, chosen only by the local clock through Home's existing [DayPart] (owner, Gate 8):
 *   DAWN (05:00–08:00)            → SUNRISE: sun low behind the far ridge, thick morning mist;
 *   DAY + DUSK (08:00–20:00)      → AFTERNOON: warm daylight, smoke from the cabin, the meadow in flower;
 *   NIGHT (20:00–05:00)           → NIGHT: moon, stars, a lit window, fireflies.
 * It reads nothing about the user: no attention, mood, sleep or relationship inference. Decorative to screen readers.
 *
 * Motion: the scene is drawn once per size and state into a bitmap (cheap on battery); the only motion is a slow
 * cross-fade when the state changes, and none at all with reduced motion. Home's existing live signals keep their
 * meaning on the river: boats are parcels and rides in progress; the tide (what is waiting) brightens the water.
 */

enum class ValleyState { AFTERNOON, SUNRISE, NIGHT;
    companion object {
        /** Owner decision (Gate 8): reuse Home's existing clock. Dusk keeps the afternoon scene. */
        fun of(part: DayPart): ValleyState = when (part) {
            DayPart.DAWN -> SUNRISE
            DayPart.DAY, DayPart.DUSK -> AFTERNOON
            DayPart.NIGHT -> NIGHT
        }
        fun of(hour: Float): ValleyState = of(DayPart.of(hour))
        /** Owner decision (Gate 8): "Sleep on" only at night and only when the user's own Sleep mode is on. Never inferred. */
        fun showsSleepOn(hour: Float, sleepModeOn: Boolean): Boolean = sleepModeOn && of(hour) == NIGHT
    }
}

/** One stop of a vertical gradient: offset 0..1, colour, opacity. */
private class Stop(val o: Float, val c: Int, val a: Float = 1f)

private class Light(val x: Float, val y: Float, val r: Float, val bloom: Float, val bloomC: Int, val bloomA: Float, val rays: Float,
                    val rayC: Int, val core1: Int, val core2: Int)

private class Cloud(val x: Float, val y: Float, val w: Float, val a: Float)

/** The approved scene parameters, verbatim from the reference (afternoon, sunrise, night). */
private class Spec(
    val seed: Long, val sky: List<Stop>, val light: Light, val clouds: List<Cloud>, val cloudC: Int, val birdC: Int?,
    val ridges: List<List<Stop>>, val rim: Int?, val pine: IntArray, val mistC: Int, val mistA: Float, val flowers: IntArray?,
    val cabin: IntArray, val river: List<Stop>, val reflect: Int, val reflectA: Float, val bank: Int, val glint: Int,
    val trunk: Int, val leaves: IntArray, val lightSide: Float, val near: List<Stop>, val grass: IntArray, val stems: IntArray?,
    val lightC: Int, val lightA: Float, val vignette: Float, val topShade: Int, val topA: Float,
    val night: Boolean = false, val moon: Boolean = false, val stars: Boolean = false, val fireflies: Boolean = false, val grain: Float = .08f,
)

private fun c(hex: Long) = (0xFF000000 or hex).toInt()
private fun s(vararg p: Pair<Float, Long>) = p.map { Stop(it.first, c(it.second)) }

private val AFTERNOON = Spec(
    seed = 11, sky = s(0f to 0x78AFBB, .3f to 0xB3D3D1, .52f to 0xEAE3CE, .68f to 0xF3DDBC),
    light = Light(300f, 150f, 30f, 240f, c(0xFFE2B3), .75f, .16f, c(0xFFF3DA), c(0xFFE6B8), c(0xF9C886)),
    clouds = listOf(Cloud(-40f, 214f, 170f, .7f), Cloud(60f, 252f, 130f, .5f), Cloud(120f, 184f, 110f, .45f)), cloudC = c(0xFFFDF8), birdC = c(0x3E4D48),
    ridges = listOf(s(0f to 0x9AADBA, .3f to 0xB7C5C8, 1f to 0xD9DED4), s(0f to 0x7C978E, .3f to 0x9BB0A2, 1f to 0xC9D1C0),
        s(0f to 0x4F6C57, .35f to 0x6C8968, 1f to 0xA4B594), s(0f to 0x7E9A60, .4f to 0x99B178, 1f to 0xBAC48E)),
    rim = c(0xFFF0CF), pine = intArrayOf(c(0x43604B), c(0x526F56)), mistC = c(0xF6EFE2), mistA = .65f,
    flowers = intArrayOf(c(0xF2E3A0), c(0xF7F2E6), c(0xE6B3A3), c(0xC9B6DC)),
    cabin = intArrayOf(c(0xE8DCC6), c(0x7D5A43)), river = s(0f to 0xDCE7E0, .35f to 0x9DC4C6, 1f to 0x4C8A9A), reflect = c(0xFFE7BC), reflectA = .45f,
    bank = c(0xE7DFC6), glint = c(0xFFFDF5), trunk = c(0x4E3E2E),
    leaves = intArrayOf(c(0x4B6743), c(0x5A784E), c(0x6B8959), c(0x7D9A66), c(0x93AF77), c(0xAAC28A)), lightSide = .6f,
    near = s(0f to 0x6E8B50, .5f to 0x5C7844, 1f to 0x4B663A), grass = intArrayOf(c(0x486335), c(0x6E8B50)),
    stems = intArrayOf(c(0xF3E6A6), c(0xE9B8A6), c(0xF7F2E6)), lightC = c(0xFFE3B5), lightA = .22f, vignette = .3f, topShade = c(0x6AA2B0), topA = .35f,
)

private val SUNRISE = Spec(
    seed = 5, sky = s(0f to 0xE9B98C, .3f to 0xF2CFA6, .55f to 0xF5E2C6, .72f to 0xEDE4D1),
    light = Light(150f, 322f, 26f, 260f, c(0xFFD39A), .9f, .12f, c(0xFFEBCB), c(0xFFE0A6), c(0xF7B56A)),
    clouds = listOf(Cloud(-60f, 180f, 190f, .55f), Cloud(80f, 224f, 140f, .45f)), cloudC = c(0xFFF3E4), birdC = c(0x5A3F2E),
    ridges = listOf(s(0f to 0xC7A99A, .3f to 0xD6BDAB, 1f to 0xE8D6C2), s(0f to 0xA99B8C, .3f to 0xBCAF9C, 1f to 0xD8CDB8),
        s(0f to 0x5E6B55, .35f to 0x77856A, 1f to 0xABB496), s(0f to 0x8E9C6A, .4f to 0xA6B07F, 1f to 0xC2C394)),
    rim = c(0xFFE0B0), pine = intArrayOf(c(0x4F5D48), c(0x5D6C53)), mistC = c(0xFBEEDD), mistA = .85f,
    flowers = intArrayOf(c(0xF4E2A6), c(0xF8F0E2), c(0xE9B3A0)),
    cabin = intArrayOf(c(0xEADCC4), c(0x7A5540)), river = s(0f to 0xF4DEC2, .35f to 0xD7C3AE, 1f to 0x6D8E94), reflect = c(0xFFD9A0), reflectA = .45f,
    bank = c(0xEDDCC0), glint = c(0xFFF4DE), trunk = c(0x4A3828),
    leaves = intArrayOf(c(0x4F6143), c(0x5E714E), c(0x6F8259), c(0x839566), c(0x9AAA77), c(0xB3BE8A)), lightSide = -.6f,
    near = s(0f to 0x7A8650, .5f to 0x667345, 1f to 0x525E39), grass = intArrayOf(c(0x4E5A34), c(0x79864F)),
    stems = intArrayOf(c(0xF4E2A6), c(0xF2C9B4)), lightC = c(0xFFD7A0), lightA = .3f, vignette = .26f, topShade = c(0xE2AE80), topA = .3f,
)

private val NIGHT = Spec(
    seed = 23, sky = s(0f to 0x050A12, .4f to 0x0D1B28, .62f to 0x18303A, .75f to 0x1D3A3E),
    light = Light(300f, 150f, 24f, 200f, c(0xDDE6F0), .22f, 0f, 0, c(0xFFFFFF), c(0xFFFFFF)),
    clouds = listOf(Cloud(-40f, 230f, 170f, .12f), Cloud(100f, 200f, 120f, .08f)), cloudC = c(0xC9D3E0), birdC = null,
    ridges = listOf(s(0f to 0x1E2C3A, .3f to 0x22323C, 1f to 0x2A3A40), s(0f to 0x17262C, .3f to 0x1C2D30, 1f to 0x233434),
        s(0f to 0x0F1D1C, .35f to 0x142422, 1f to 0x1B2D28), s(0f to 0x1A2D24, .4f to 0x1F3329, 1f to 0x253829)),
    rim = null, pine = intArrayOf(c(0x0B1715), c(0x101E1B)), mistC = c(0x7F95A6), mistA = .18f, flowers = null,
    cabin = intArrayOf(c(0x2B2A26), c(0x1A1814)), river = s(0f to 0x2C4250, .35f to 0x203A47, 1f to 0x13283A), reflect = c(0xE9EEF2), reflectA = .16f,
    bank = c(0x2E3A38), glint = c(0xE8EEF2), trunk = c(0x14110D),
    leaves = intArrayOf(c(0x10221E), c(0x142A24), c(0x18312A), c(0x1D3A30), c(0x234436), c(0x2A4E3D)), lightSide = .6f,
    near = s(0f to 0x13241B, .5f to 0x0F1E16, 1f to 0x0B1711), grass = intArrayOf(c(0x0E1C14), c(0x1A2E21)), stems = null,
    lightC = c(0xC9D8E8), lightA = .08f, vignette = .45f, topShade = c(0x050A12), topA = .3f,
    night = true, moon = true, stars = true, fireflies = true, grain = .1f,
)

private fun specOf(s: ValleyState) = when (s) { ValleyState.AFTERNOON -> AFTERNOON; ValleyState.SUNRISE -> SUNRISE; ValleyState.NIGHT -> NIGHT }

/** The reference's park-miller generator: the same seed gives the same valley, every time. */
private class Rnd(var seed: Long) { fun next(): Float { seed = (seed * 16807) % 2147483647; return ((seed - 1) / 2147483646.0).toFloat() } }

private fun withAlpha(color: Int, a: Float) = (((color ushr 24) * a.coerceIn(0f, 1f)).roundToInt() shl 24) or (color and 0xFFFFFF)

/**
 * Draws the approved scene into a bitmap [wPx]×[hPx]. The reference composes a 390-unit-wide scene of height H, scaling
 * the composition vertically by H/610 ("so shorter heroes keep the composition"); here H follows the hero's aspect.
 */
internal fun renderValley(state: ValleyState, wPx: Int, hPx: Int): Bitmap {
    val p = specOf(state)
    val bmp = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888)
    val cv = android.graphics.Canvas(bmp)
    val k = wPx / 390f
    cv.scale(k, k)
    val H = hPx / k
    val sc = H / 610f
    fun Y(y: Float) = y * sc
    val r = Rnd(p.seed)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    fun fill(color: Int, a: Float = 1f, blur: Float = 0f): Paint = paint.apply {
        reset(); isAntiAlias = true; style = Paint.Style.FILL; this.color = withAlpha(color, a)
        maskFilter = if (blur > 0f) BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL) else null
    }
    fun vgrad(top: Float, bottom: Float, stops: List<Stop>): Shader =
        LinearGradient(0f, top, 0f, bottom, stops.map { withAlpha(it.c, it.a) }.toIntArray(), stops.map { it.o }.toFloatArray(), Shader.TileMode.CLAMP)
    fun radial(cx: Float, cy: Float, rad: Float, colors: IntArray, offsets: FloatArray) = RadialGradient(cx, cy, rad, colors, offsets, Shader.TileMode.CLAMP)

    // sky
    paint.reset(); paint.shader = vgrad(0f, H, p.sky); cv.drawRect(0f, 0f, 390f, H, paint); paint.shader = null

    // stars
    if (p.stars) {
        repeat(70) {
            val sy = r.next() * Y(330f); val sx = r.next() * 390f; val rr = r.next() * .9f + .3f; r.next(); r.next()
            cv.drawCircle(sx, sy, rr, fill(c(0xFFF7E6), .8f))
        }
        val milky = Path().apply { moveTo(-20f, Y(40f)); cubicTo(120f, Y(120f), 260f, Y(160f), 420f, Y(280f)) }
        paint.reset(); paint.isAntiAlias = true; paint.style = Paint.Style.STROKE; paint.strokeWidth = 60f; paint.color = withAlpha(c(0xC9D4E8), .05f)
        paint.maskFilter = BlurMaskFilter(10f, BlurMaskFilter.Blur.NORMAL); cv.drawPath(milky, paint)
    }

    // the light: sun or moon, its bloom and rays
    val L = p.light; val lx = L.x; val ly = Y(L.y)
    paint.reset(); paint.isAntiAlias = true
    paint.shader = radial(lx, ly, L.bloom, intArrayOf(withAlpha(L.bloomC, L.bloomA), withAlpha(L.bloomC, L.bloomA * .45f), withAlpha(L.bloomC, 0f)), floatArrayOf(0f, .3f, 1f))
    cv.drawCircle(lx, ly, L.bloom, paint); paint.shader = null
    if (L.rays > 0f) {
        for (i in 0 until 16) {
            val a = i / 16f * 2f * PI.toFloat(); val a2 = a + .045f
            val ray = Path().apply { moveTo(lx, ly); lineTo(lx + cos(a) * 460f, ly + sin(a) * 460f); lineTo(lx + cos(a2) * 460f, ly + sin(a2) * 460f); close() }
            cv.drawPath(ray, fill(L.rayC, L.rays))
        }
    }
    if (p.moon) {
        paint.reset(); paint.isAntiAlias = true
        paint.shader = radial(lx - 6f, ly - 6f, L.r * 1.2f, intArrayOf(c(0xFBF6EA), c(0xE9E2D2), c(0xCFC8B8)), floatArrayOf(0f, .7f, 1f))
        cv.drawCircle(lx, ly, L.r, paint); paint.shader = null
        cv.drawCircle(lx + 8f, ly - 4f, L.r * .18f, fill(c(0xD8D0BF), .6f)); cv.drawCircle(lx - 7f, ly + 7f, L.r * .12f, fill(c(0xD8D0BF), .5f))
    } else {
        paint.reset(); paint.isAntiAlias = true
        paint.shader = radial(lx - 4f, ly - 5f, L.r, intArrayOf(c(0xFFFDF4), L.core1, L.core2), floatArrayOf(0f, .55f, 1f))
        cv.drawCircle(lx, ly, L.r, paint); paint.shader = null
    }

    // clouds (soft, blurred ellipses)
    p.clouds.forEach { cl ->
        repeat(6) { kk ->
            val cx = cl.x + kk * cl.w / 6f + r.next() * 10f; val cy = Y(cl.y) + (r.next() - .5f) * 8f; val ry = 6f + r.next() * 6f
            cv.drawOval(RectF(cx - cl.w / 4f, cy - ry, cx + cl.w / 4f, cy + ry), fill(p.cloudC, cl.a, 5f))
        }
    }

    // birds
    p.birdC?.let { bc ->
        listOf(Triple(60f, Y(250f), 1f), Triple(78f, Y(242f), .8f), Triple(94f, Y(254f), .7f)).forEach { (bx, by, w) ->
            paint.reset(); paint.isAntiAlias = true; paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.2f * w; paint.strokeCap = Paint.Cap.ROUND; paint.color = bc
            cv.drawPath(Path().apply { moveTo(bx, by); rQuadTo(4f, -4f, 8f, 0f); rQuadTo(4f, -4f, 8f, 0f) }, paint)
        }
    }

    // ridges, with light catching the sun-side edges
    fun ry(x: Float, base: Float, amp: Float, ph: Float) =
        Y(base + amp * (.55f * sin(x / 61f + ph) + .3f * sin(x / 27f + 2.1f * ph) + .15f * sin(x / 9f + 3.7f * ph)))
    fun ridge(base: Float, amp: Float, ph: Float, stops: List<Stop>, rim: Triple<Int, Float, Float>?, step: Int = 5) {
        val d = Path(); val e = Path()
        d.moveTo(-10f, H); d.lineTo(-10f, ry(-10f, base, amp, ph)); e.moveTo(-10f, ry(-10f, base, amp, ph))
        var top = H
        var x = -10
        while (x <= 400) {
            val y = ry(x.toFloat(), base, amp, ph) + (r.next() - .5f) * 1.6f
            d.lineTo(x.toFloat(), y); e.lineTo(x.toFloat(), y); top = min(top, y); x += step
        }
        d.lineTo(400f, H); d.close()
        paint.reset(); paint.isAntiAlias = true; paint.shader = vgrad(top, H, stops); cv.drawPath(d, paint); paint.shader = null
        rim?.let { (rc, rw, ra) ->
            paint.reset(); paint.isAntiAlias = true; paint.style = Paint.Style.STROKE; paint.strokeWidth = rw; paint.color = withAlpha(rc, ra)
            paint.maskFilter = BlurMaskFilter(.6f, BlurMaskFilter.Blur.NORMAL); cv.drawPath(e, paint)
        }
    }
    ridge(336f, 36f, 1.3f, p.ridges[0], p.rim?.let { Triple(it, 1.6f, .55f) })
    cv.drawRect(-40f, Y(350f), 430f, Y(350f) + Y(30f), fill(p.mistC, p.mistA, 10f))
    ridge(368f, 26f, 2.4f, p.ridges[1], p.rim?.let { Triple(it, 1.4f, .4f) })
    ridge(398f, 16f, 3.1f, p.ridges[2], null, 4)
    run {
        var x = -6f
        while (x < 400f) {
            val y = ry(x, 398f, 16f, 3.1f); val h = (6f + r.next() * 11f) * sc; val w = 2.4f + r.next() * 2.6f
            val col = if (r.next() > .5f) p.pine[0] else p.pine[1]
            cv.drawPath(Path().apply { moveTo(x, y + 2f); lineTo(x + w, y - h); lineTo(x + 2 * w, y + 2f); close() }, fill(col, .92f))
            x += 3f + r.next() * 4f
        }
    }
    cv.drawRect(-40f, Y(402f), 430f, Y(402f) + Y(26f), fill(p.mistC, p.mistA * .85f, 10f))
    ridge(446f, 12f, 4.2f, p.ridges[3], null)

    // wildflowers on the meadow
    p.flowers?.let { fl ->
        repeat(60) {
            val fx = r.next() * 390f; val fy = ry(fx, 446f, 12f, 4.2f) + 4f + r.next() * Y(60f)
            if (fx > 180f && fx < 290f && fy < Y(520f)) return@repeat
            val rad = .8f + r.next() * 1.1f; val col = fl[floor(r.next() * fl.size).toInt().coerceIn(0, fl.size - 1)]
            cv.drawCircle(fx, fy, rad, fill(col, .9f))
        }
    }

    // cabin by the tree: smoke by day, a warm window by night
    val cx = 252f; val cy = ry(252f, 446f, 12f, 4.2f) + Y(4f)
    cv.drawRect(cx - 12f, cy - 11f, cx + 12f, cy, fill(p.cabin[0]))
    cv.drawPath(Path().apply { moveTo(cx - 15f, cy - 10f); rLineTo(15f, -10f); rLineTo(15f, 10f); close() }, fill(p.cabin[1]))
    cv.drawRect(cx + 6f, cy - 22f, cx + 9f, cy - 15f, fill(p.cabin[1]))
    if (p.night) {
        cv.drawRect(cx - 5f, cy - 8f, cx, cy - 3f, fill(c(0xFFD58C)))
        cv.drawCircle(cx - 2.5f, cy - 5.5f, 9f, fill(c(0xFFC870), .35f, 3f))
    } else {
        cv.drawRect(cx - 5f, cy - 8f, cx, cy - 3f, fill(c(0x6B5B48)))
        cv.drawCircle(cx + 7.5f, cy - 24f, 3f, fill(c(0xF4EFE6), .5f, 3f))
    }

    // river: sky in the water, the light reflected, glints
    val river = Path().apply {
        moveTo(206f, Y(446f)); cubicTo(214f, Y(470f), 190f, Y(488f), 170f, Y(508f)); cubicTo(140f, Y(538f), 90f, Y(560f), -10f, Y(576f))
        lineTo(-10f, H); lineTo(170f, H); cubicTo(230f, Y(580f), 268f, Y(548f), 274f, Y(512f)); cubicTo(280f, Y(484f), 246f, Y(470f), 236f, Y(446f)); close()
    }
    val rb = RectF(); river.computeBounds(rb, true)
    paint.reset(); paint.isAntiAlias = true; paint.shader = vgrad(rb.top, rb.bottom, p.river); cv.drawPath(river, paint); paint.shader = null
    val refX = if (L.x > 220f) 232f else 206f
    cv.drawOval(RectF(refX - 14f, Y(500f) - Y(44f), refX + 14f, Y(500f) + Y(44f)), fill(p.reflect, p.reflectA, 10f))
    fun bank(path: Path) { paint.reset(); paint.isAntiAlias = true; paint.style = Paint.Style.STROKE; paint.strokeWidth = 2.5f
        paint.color = withAlpha(p.bank, .6f); paint.maskFilter = BlurMaskFilter(.6f, BlurMaskFilter.Blur.NORMAL); cv.drawPath(path, paint) }
    bank(Path().apply { moveTo(206f, Y(446f)); cubicTo(214f, Y(470f), 190f, Y(488f), 170f, Y(508f)); cubicTo(140f, Y(538f), 90f, Y(560f), -10f, Y(576f)) })
    bank(Path().apply { moveTo(236f, Y(446f)); cubicTo(246f, Y(470f), 280f, Y(484f), 274f, Y(512f)); cubicTo(268f, Y(548f), 230f, Y(580f), 170f, H) })
    repeat(16) {
        val t = r.next(); val yy = 452f + t * 128f
        val gx = (if (yy < 510f) 219f else 219f - (yy - 510f) * 1.9f) + (r.next() - .5f) * (if (yy < 510f) 14f else 26f)
        val rx = 3f + r.next() * 7f; r.next(); r.next()
        cv.drawOval(RectF(gx - rx, Y(yy) - .8f, gx + rx, Y(yy) + .8f), fill(p.glint))
    }

    // the tree
    val tb = ry(304f, 446f, 12f, 4.2f) + Y(24f)
    cv.drawPath(Path().apply {
        moveTo(300f, tb); cubicTo(301f, tb - 15f, 299f, tb - 26f, 303f, tb - 44f); lineTo(306f, tb - 44f); cubicTo(304f, tb - 26f, 307f, tb - 14f, 308f, tb); close()
    }, fill(p.trunk))
    paint.reset(); paint.isAntiAlias = true; paint.style = Paint.Style.STROKE; paint.strokeWidth = 3f; paint.strokeCap = Paint.Cap.ROUND; paint.color = p.trunk
    cv.drawPath(Path().apply {
        moveTo(303f, tb - 24f); cubicTo(296f, tb - 32f, 290f, tb - 36f, 284f, tb - 40f)
        moveTo(303f, tb - 32f); cubicTo(310f, tb - 40f, 316f, tb - 44f, 322f, tb - 46f)
    }, paint)
    val ccy = tb - 66f
    repeat(80) {
        val an = r.next() * 2f * PI.toFloat(); val rad = sqrt(r.next()) * 34f
        val lx2 = 304f + cos(an) * rad * 1.15f; val ly2 = ccy + sin(an) * rad * .8f
        val side = (lx2 - 304f) * p.lightSide - (ly2 - ccy)
        val ci = max(0, min(5, (2 + side / 18f + r.next() * 1.4f).roundToInt()))
        cv.drawCircle(lx2, ly2, 5f + r.next() * 8f, fill(p.leaves[ci], .93f))
    }
    cv.drawOval(RectF(306f - 22f, tb + 2f - 3f, 306f + 22f, tb + 2f + 3f), fill(c(0x2E3E28), .35f))
    if (p.fireflies) repeat(9) {
        val fx = 270f + r.next() * 80f; val fy = ccy - 20f + r.next() * 90f; r.next(); r.next()
        cv.drawCircle(fx, fy, 1.6f, fill(c(0xF7E59A), 1f, 3f))
    }

    // near bank, grass, and a few wild stems in the corner
    ridge(560f, 10f, 5.3f, p.near, null, 6)
    run {
        var gx2 = -4f
        while (gx2 < 400f) {
            val by = ry(gx2, 560f, 10f, 5.3f) + 4f; val hh = (8f + r.next() * 16f) * sc
            val qx = gx2 + 1f + r.next() * 3f; val ex = gx2 + (r.next() - .3f) * 6f
            val col = if (r.next() > .5f) p.grass[0] else p.grass[1]; r.next(); r.next()
            paint.reset(); paint.isAntiAlias = true; paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.1f; paint.strokeCap = Paint.Cap.ROUND; paint.color = col
            cv.drawPath(Path().apply { moveTo(gx2, by + 6f); quadTo(qx, by - hh * .5f, ex, by - hh) }, paint)
            gx2 += 2f + r.next() * 3f
        }
    }
    p.stems?.let { st ->
        listOf(350f to 40f, 362f to 54f, 372f to 34f, 340f to 30f).forEachIndexed { i, (bx, sh) ->
            val by2 = H - Y(30f)
            paint.reset(); paint.isAntiAlias = true; paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.2f; paint.color = p.grass[0]
            cv.drawPath(Path().apply { moveTo(bx, by2); quadTo(bx - 4f, by2 - sh * .6f, bx + 2f, by2 - sh) }, paint)
            cv.drawCircle(bx + 2f, by2 - sh, 2.4f, fill(st[i % st.size]))
        }
    }

    // grade: warm light, vignette, grain, headline shade
    paint.reset(); paint.isAntiAlias = true
    paint.shader = radial(lx, ly, 440f, intArrayOf(withAlpha(p.lightC, p.lightA), withAlpha(p.lightC, 0f)), floatArrayOf(0f, 1f)); cv.drawRect(0f, 0f, 390f, H, paint)
    paint.shader = radial(195f, H * .45f, 420f, intArrayOf(withAlpha(c(0x000000), 0f), withAlpha(c(0x000000), 0f), withAlpha(c(0x0B140F), p.vignette)), floatArrayOf(0f, .55f, 1f))
    cv.drawRect(0f, 0f, 390f, H, paint)
    paint.shader = vgrad(0f, Y(190f), listOf(Stop(0f, p.topShade, p.topA), Stop(1f, p.topShade, 0f))); cv.drawRect(0f, 0f, 390f, Y(190f), paint)
    paint.shader = null
    // Film grain (the reference's fractal-noise layer): fine warm specks, from their own fixed seed.
    val g = Rnd(3); val grainC = (0x59 shl 16) or (0x4D shl 8) or 0x38
    val specks = (390f * H / 6f).toInt()
    repeat(specks) {
        val gx = g.next() * 390f; val gy = g.next() * H
        paint.reset(); paint.color = ((g.next() * p.grain * 255f).roundToInt().coerceIn(0, 255) shl 24) or grainC
        cv.drawRect(gx, gy, gx + .6f, gy + .6f, paint)
    }
    return bmp
}

/** Where boats ride on the river (its centre line from the bend to the near bank), at progress 0..1. */
private fun riverPoint(t: Float, H: Float): Offset {
    val yy = 452f + t.coerceIn(0f, 1f) * 120f
    val x = if (yy < 510f) 219f else 219f - (yy - 510f) * 1.9f
    return Offset(x, yy * H / 610f)
}

/**
 * The Valley hero for Home. Decorative: screen readers skip it (Home's own text carries every meaning). [tide] (0..1, what
 * is waiting) lights the water a little; [boats] are parcels and rides in progress, drifting down the river.
 */
@Composable
fun ValleyScene(hour: Float, modifier: Modifier = Modifier, tide: Float = 0f, boats: List<SkyBoat> = emptyList()) {
    val state = ValleyState.of(hour)
    val still = reducedMotion()
    BoxWithConstraints(modifier.clearAndSetSemantics { }) {
        val density = LocalDensity.current
        val wPx = with(density) { maxWidth.roundToPx() }.coerceAtLeast(1)
        val hPx = with(density) { maxHeight.roundToPx() }.coerceAtLeast(1)
        val tideNow by animateFloatAsState(tide.coerceIn(0f, 1f), if (still) tween(0) else tween(1_200), label = "tide")
        // A slow cross-fade when the hour crosses into another scene; an instant change with reduced motion.
        androidx.compose.animation.Crossfade(state, label = "valley",
            animationSpec = if (still) androidx.compose.animation.core.snap() else tween(1_500)) { shown ->
            val image: ImageBitmap = remember(shown, wPx, hPx) { renderValley(shown, wPx, hPx).asImageBitmap() }
            Canvas(Modifier.fillMaxSize()) {
                drawImage(image)
                drawRiverLife(shown, tideNow, boats)
            }
        }
    }
}

private fun DrawScope.drawRiverLife(state: ValleyState, tide: Float, boats: List<SkyBoat>) {
    val k = size.width / 390f; val H = size.height / k
    val warm = if (state == ValleyState.NIGHT) Color(0xFFE9EEF2) else Color(0xFFFFF4DE)
    if (tide > 0f) {
        // What is waiting brightens the water a little (it never flashes).
        val c = riverPoint(.45f, H)
        drawCircle(warm.copy(alpha = .10f + .18f * tide), radius = 16f * k, center = Offset(c.x * k, c.y * k))
    }
    boats.forEach { b ->
        val pt = riverPoint(b.progress, H); val x = pt.x * k; val y = pt.y * k
        val ink = if (state == ValleyState.NIGHT) Color(0xFFE9EEF2) else Color(0xFF3E4D48)
        if (b.boat) {
            val hull = androidx.compose.ui.graphics.Path().apply { moveTo(x - 5f * k, y); lineTo(x + 5f * k, y); lineTo(x + 3f * k, y + 2.4f * k); lineTo(x - 3f * k, y + 2.4f * k); close() }
            drawPath(hull, ink.copy(alpha = if (b.done) .45f else .85f))
        } else {
            drawCircle(warm.copy(alpha = if (b.done) .35f else .85f), radius = 1.8f * k, center = Offset(x, y))
        }
    }
}
