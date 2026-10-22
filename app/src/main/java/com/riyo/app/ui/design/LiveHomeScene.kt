package com.riyo.app.ui.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.PI
import kotlin.math.sin

/*
 * THE LIVE HOME SCENE. The Home tab's background: a pale warm sky, a big soft sun behind layered blue-grey mountains at
 * the top right, and a winding pale path through dunes that fills the lower screen and runs on under the bottom icon row.
 * A vector drawing in ONE Canvas layer (no bitmap, no asset). It follows the local clock only (Riyo has no location):
 * the sun climbs from about 06:00, is highest at noon and sets about 18:30; at night the moon and a few stars come out.
 * Its colours follow the day part and the theme. Decorative: no data, notification content or counts are encoded in it,
 * and screen readers skip it.
 *
 * Motion is slow and cheap: one phase value, advanced at ~10 frames a second ONLY while the app is on screen (it stops
 * with the lifecycle), drifting the haze and clouds, pulsing the sun's glow and twinkling the stars. The phase is read
 * only while drawing (never in composition), and everything it draws is built once per size/hour and re-used, so nothing
 * above it recomposes and a frame allocates nothing. Reduced motion (or a test) draws it still.
 */

/** Which tab's scene: Home's warm valley path, or Dio's brighter pastel hills with a morning mist. */
enum class SceneStyle { HOME, DIO }

/** Where the sun (or moon) is, as fractions of the screen's width and height. [up] false = below the horizon. */
data class CelestialPos(val x: Float, val y: Float, val up: Boolean)

object LiveHomeSun {
    /** Sun rises 06:00, sets 18:30 (the same arc as [RiyoSky]). Progress 0..1 while up, outside that range otherwise. */
    fun progress(hour: Float): Float = (hour - 6f) / 12.5f

    /** The horizon the mountains hide the sun behind, as a fraction of height. */
    const val HORIZON_Y = 0.30f

    /** Sun position by the clock: east (left) at sunrise, high at noon, right at sunset. Below the horizon at night. */
    fun sun(hour: Float): CelestialPos {
        val p = progress(hour)
        val lift = sin(PI.toFloat() * p)
        val y = HORIZON_Y - 0.21f * lift
        return CelestialPos(0.55f + 0.38f * p.coerceIn(-0.1f, 1.1f), y, up = p in 0f..1f)
    }

    /**
     * The Dio scene's sun: it stays in the upper right of the screen's middle (never under the header buttons, never under the
     * headline): x 62% to 88% of the width, rising from behind the hills at sunrise to about 22% of the height at noon.
     */
    fun dioSun(hour: Float): CelestialPos {
        val p = progress(hour)
        val lift = sin(PI.toFloat() * p)
        return CelestialPos(0.62f + 0.26f * p.coerceIn(-0.1f, 1.1f), 0.34f - 0.12f * lift, up = p in 0f..1f)
    }

    /** The Dio scene's moon: the same upper right, from 20:00 to 05:00. */
    fun dioMoon(hour: Float): CelestialPos {
        val p = (((hour - 20f + 24f) % 24f) / 9f).coerceIn(0f, 1f)
        return CelestialPos(0.64f + 0.22f * p, 0.30f - 0.07f * sin(PI.toFloat() * p), up = true)
    }

    /** True from dusk's end to dawn's start: the moon and stars are out (the same night as [DayPart.NIGHT]). */
    fun isNight(hour: Float): Boolean = DayPart.of(hour) == DayPart.NIGHT

    /** The moon crosses the right of the sky from 20:00 to 05:00. */
    fun moon(hour: Float): CelestialPos {
        val p = (((hour - 20f + 24f) % 24f) / 9f).coerceIn(0f, 1f)
        return CelestialPos(0.62f + 0.30f * p, HORIZON_Y + 0.02f - 0.20f * sin(PI.toFloat() * p), up = true)
    }
}

/** The scene's colours for one day part in one theme. Every hex in the live scene lives here. */
class ScenePalette(
    val skyTop: Color, val skyMid: Color, val skyBottom: Color, val floor: Color,
    val sunCore: Color, val sunGlow: Color,
    val ridgeFar: Color, val ridgeMid: Color, val ridgeNear: Color,
    val haze: Color, val cloud: Color,
    val duneBack: Color, val duneFront: Color, val path: Color, val pathEdge: Color,
    val star: Color, val moon: Color,
) {
    /** The surfaces text can land on directly (header, section titles): used by the contrast tests. */
    val textGrounds: List<Color> get() = listOf(skyTop, skyMid, skyBottom, duneBack, duneFront, path, floor) + ridgeGrounds

    /** The ridges as they look over the sky (their gradients fade out, so these are the strongest they get). */
    val ridgeGrounds: List<Color> get() = listOf(ridgeFar, ridgeMid, ridgeNear).map { it.copy(alpha = 0.95f).compositeOver(skyMid) }
}

object LiveHomePalette {
    private fun c(hex: Long) = Color(0xFF000000 or hex)

    /**
     * Light theme keeps every day part light, because the light theme's text is dark: night is a pale moonlit blue-grey,
     * not black. The dark theme keeps every part dark and low, because its text is light.
     */
    fun of(part: DayPart, dark: Boolean, style: SceneStyle = SceneStyle.HOME): ScenePalette =
        if (style == SceneStyle.DIO && !dark) dioLight(part) else homeOf(part, dark)

    /**
     * The Dio tab's light scene: a brighter pastel sky (blue to peach, lilac at dusk), pale blue-green hills and a soft
     * morning mist. Every day part stays light because the light theme's text is dark. Its dark theme is Home's dark scene.
     */
    private fun dioLight(part: DayPart): ScenePalette = when (part) {
        DayPart.DAWN -> dioLight(0xC4D2F2, 0xF5D8E6, 0xFBD2BC, 0xFAEAE0, 0xFFE2B0, 0xFFC08A, 0xA9ADDC, 0x9AA8D2, 0x86A2C4)
        DayPart.DAY -> dioLight(0xA6D2F2, 0xD3E7F7, 0xF8E2D2, 0xF6F0EA, 0xFFF0C4, 0xFFD58E, 0x9FA9DE, 0x8FA2D4, 0x7BA0C2)
        DayPart.DUSK -> dioLight(0xC5C2EC, 0xF1D0E4, 0xF6C0AC, 0xF8E3D8, 0xFFD2A0, 0xF9A878, 0xB1A8D8, 0xA09ACD, 0x8E88B8)
        DayPart.NIGHT -> dioLight(0xBFCBE9, 0xD3D9F0, 0xE6E2F0, 0xEDEBF2, 0xFFF6E4, 0xCBD6E6, 0xA3A9D0, 0x939CC5, 0x8190B4)
    }

    private fun dioLight(top: Long, mid: Long, bottom: Long, floor: Long, sun: Long, glow: Long, rf: Long, rm: Long, rn: Long) = ScenePalette(
        skyTop = c(top), skyMid = c(mid), skyBottom = c(bottom), floor = c(floor), sunCore = c(sun), sunGlow = c(glow),
        ridgeFar = softD(c(rf)), ridgeMid = softD(c(rm)), ridgeNear = softD(c(rn)), haze = c(0xFFFFFF), cloud = c(0xFFFFFF),
        duneBack = c(0xD2E6C2), duneFront = c(0xEAF0CB), path = c(0xF2F6F1), pathEdge = c(0xFFFFFF),
        star = c(0x7C8BAA), moon = c(0xFFFBF0),
    )

    private fun homeOf(part: DayPart, dark: Boolean): ScenePalette = if (dark) when (part) {
        DayPart.DAWN -> dark(0x1B2B33, 0x2A3033, 0x3A302B, 0x211C1A, 0xF3C79B, 0xE9A66E, 0x34505A, 0x2A424B, 0x213640)
        DayPart.DAY -> dark(0x16303A, 0x1C3438, 0x2C3A36, 0x1E2724, 0xF1D9A8, 0xE4B97A, 0x33525E, 0x294651, 0x1F3943)
        DayPart.DUSK -> dark(0x1C2A38, 0x33302F, 0x43322A, 0x241B17, 0xF0B890, 0xE4905F, 0x394A5A, 0x2F3F4E, 0x25333F)
        DayPart.NIGHT -> dark(0x070E16, 0x0E1B25, 0x16262B, 0x0E1816, 0xE6EDF4, 0x9FB4C8, 0x1B2B38, 0x16242F, 0x101C25)
    } else when (part) {
        DayPart.DAWN -> light(0xEEE3E0, 0xF8E6D6, 0xFBDDC6, 0xF9E3D0, 0xFFD9A6, 0xFFC58A, 0xB5BFCB, 0xA6B5C4, 0x93A7B9)
        DayPart.DAY -> light(0xE3ECEF, 0xF3EEE6, 0xFBE9D8, 0xFAEBDD, 0xFFE8B8, 0xFFD79A, 0xB3C6D2, 0xA3BACA, 0x8DA9BC)
        DayPart.DUSK -> light(0xE6E1EA, 0xF8E3D3, 0xF9D3B8, 0xF8DCC6, 0xFFC995, 0xF7A878, 0xBBB8C8, 0xAAAABD, 0x948FA8)
        DayPart.NIGHT -> light(0xD5DCE8, 0xE4E3EA, 0xEDE3E1, 0xEFE6E2, 0xFFF6E4, 0xCBD6E6, 0xA9B5C8, 0x98A7BD, 0x8794AF)
    }

    /** Light-theme ridges stay airy so the dark text over them (section titles) keeps 4.5:1. */
    /** The Dio hills keep more colour than Home's (they are the scene); the contrast tests hold the text over them. */
    private fun softD(x: Color) = androidx.compose.ui.graphics.lerp(x, Color.White, 0.55f)

    private fun soft(x: Color) = androidx.compose.ui.graphics.lerp(x, Color.White, 0.68f)

    private fun light(top: Long, mid: Long, bottom: Long, floor: Long, sun: Long, glow: Long, rf: Long, rm: Long, rn: Long) = ScenePalette(
        skyTop = c(top), skyMid = c(mid), skyBottom = c(bottom), floor = c(floor), sunCore = c(sun), sunGlow = c(glow),
        ridgeFar = soft(c(rf)), ridgeMid = soft(c(rm)), ridgeNear = soft(c(rn)), haze = c(0xFFF4E8), cloud = c(0xFFFBF3),
        duneBack = c(0xF6DFCB), duneFront = c(0xFBEADB), path = c(0xFCEFE2), pathEdge = c(0xFFFAF2),
        star = c(0x7C8BAA), moon = c(0xFFFBF0),
    )

    private fun dark(top: Long, mid: Long, bottom: Long, floor: Long, sun: Long, glow: Long, rf: Long, rm: Long, rn: Long) = ScenePalette(
        skyTop = c(top), skyMid = c(mid), skyBottom = c(bottom), floor = c(floor), sunCore = c(sun), sunGlow = c(glow),
        ridgeFar = c(rf), ridgeMid = c(rm), ridgeNear = c(rn), haze = c(0x8FA3A8), cloud = c(0xB9C6C6),
        duneBack = c(0x2A241F), duneFront = c(0x2F2822), path = c(0x3B3029), pathEdge = c(0x5A4A3C),
        star = c(0xF7E6C8), moon = c(0xFBF6EA),
    )
}

/**
 * Home's frosted cards: the opacity of a card surface over the live scene. 1 (opaque) everywhere except where the Calm Home
 * provides [HomeGlass.ALPHA], so no other screen changes. The contrast tests hold every card text at 4.5:1 over every ground.
 */
val LocalHomeGlass = androidx.compose.runtime.compositionLocalOf { 1f }
object HomeGlass { const val ALPHA = 0.72f }

/** The height of the bottom icon row, so a screen that scrolls behind it can leave room for its last item. */
val LocalBottomBarHeight = androidx.compose.runtime.compositionLocalOf { 0.dp }

/** The Home tab's scene host: Calm Home publishes its clock here while it is showing; the app shell draws the scene behind everything. */
object HomeSceneHost {
    /** Local hour (14.5 = 2:30 PM) while the Calm Home is on screen; null otherwise. Snapshot state. */
    var hour: Float? by androidx.compose.runtime.mutableStateOf<Float?>(null)

    /** Local hour while the Dio tab is on screen; null otherwise. Snapshot state. The shell draws the Dio style scene for it. */
    var dioHour: Float? by androidx.compose.runtime.mutableStateOf<Float?>(null)
}

/** Tint of one floating nav orb (fill, glyph) by position: Dio, Fio, Lio, Home, Mio, Rio, Tio. */
object LiveHomeOrbs {
    private fun c(hex: Long) = Color(0xFF000000 or hex)
    private val fills = listOf(c(0xA9E4D6), c(0xD0C9F3), c(0xC0E6B2), c(0xFFE3AA), c(0xFFD2BE), c(0xFFC6D0), c(0xD3D5F8))
    private val glyphs = listOf(c(0x1D7A6E), c(0x5148B5), c(0x3A7F2E), c(0xA8650A), c(0xB84A18), c(0xC3304F), c(0x4651AE))
    fun fill(i: Int, dark: Boolean): Color = fills[i.coerceIn(0, 6)].let { if (dark) it.copy(alpha = 0.28f) else it }
    fun glyph(i: Int, dark: Boolean): Color = glyphs[i.coerceIn(0, 6)].let { if (dark) androidx.compose.ui.graphics.lerp(it, Color.White, 0.55f) else it }
    /** Every orb is [SIZE]; Home, in the middle, is [CENTRE_SIZE] about the same centre line. */
    val SIZE = 34.dp
    val CENTRE_SIZE = 52.dp
    /** The row's slot height: every orb is centred in it; the centre sun overflows it by a few dp each side. */
    val SLOT = 44.dp
    /** The sun's halo radius as a multiple of its own radius (it is drawn outside the slot, so the slot must never clip it). */
    const val HALO = 1.9f
    /** How far the halo reaches from the sun's centre, in dp. */
    val HALO_REACH_DP: Float get() = CENTRE_SIZE.value / 2f * HALO
    /** The ring of the selected orb: its glyph colour, softened. */
    fun ring(i: Int, dark: Boolean): Color = glyph(i, dark).copy(alpha = 0.55f)
}

private const val CYCLE_MS = 120_000f
private const val FRAME_MS = 100L // 10 fps

/**
 * The live scene. [hour] is the local time as a fraction (14.5 = 2:30 PM), from the app's own clock. [animate] false (the
 * default under reduced motion and in tests) draws the still scene.
 */
@Composable
fun LiveHomeScene(hour: Float, dark: Boolean, modifier: Modifier = Modifier, animate: Boolean = !reducedMotion(), style: SceneStyle = SceneStyle.HOME) {
    val phase = remember { mutableFloatStateOf(0f) }
    if (animate) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(lifecycle) {
            // Only while the app is on screen: the loop is cancelled at STOP and restarted at START.
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                var last = System.nanoTime()
                while (true) {
                    // A timer, not a per-frame callback: a redraw about 10 times a second is all a slow drift needs.
                    kotlinx.coroutines.delay(FRAME_MS)
                    val now = System.nanoTime()
                    phase.floatValue = (phase.floatValue + (now - last) / 1_000_000f / CYCLE_MS) % 1f
                    last = now
                }
            }
        }
    }
    val part = DayPart.of(hour)
    val pal = remember(part, dark, style) { LiveHomePalette.of(part, dark, style) }
    Box(modifier.fillMaxSize().clearAndSetSemantics { }) {
        Box(Modifier.fillMaxSize().liveScene(hour, pal, dark, phase, moving = false, dio = style == SceneStyle.DIO))
        if (animate) Box(Modifier.fillMaxSize().liveScene(hour, pal, dark, phase, moving = true, dio = style == SceneStyle.DIO))
    }
}

private const val TWO_PI = (2.0 * PI).toFloat()

private fun Modifier.liveScene(hour: Float, pal: ScenePalette, dark: Boolean, phase: androidx.compose.runtime.FloatState, moving: Boolean, dio: Boolean = false): Modifier = drawWithCache {
    val w = size.width; val h = size.height
    val night = LiveHomeSun.isNight(hour)
    val body = if (dio) (if (night) LiveHomeSun.dioMoon(hour) else LiveHomeSun.dioSun(hour)) else if (night) LiveHomeSun.moon(hour) else LiveHomeSun.sun(hour)
    val bx = body.x * w; val by = body.y * h
    val r = if (dio) w * 0.10f else w * 0.085f

    val sky = Brush.verticalGradient(listOf(pal.skyTop, pal.skyMid, pal.skyBottom, pal.floor), 0f, h)
    val ringR = w * 0.40f
    val glow = Brush.radialGradient(listOf(pal.sunGlow.copy(alpha = if (dark) 0.22f else if (night) 0.30f else 0.55f), pal.sunGlow.copy(alpha = if (dark) 0.08f else 0.18f), Color.Transparent), Offset(bx, by), ringR)
    val coreA = if (dark) 0.72f else 1f
    val core = Brush.radialGradient(listOf(pal.sunCore.copy(alpha = coreA), pal.sunCore.copy(alpha = coreA * 0.85f)), Offset(bx, by), r)

    // Ridges: three layers of sums of sines, right-weighted (the tall peak sits at the top right).
    fun ridge(base: Float, amp: Float, peakX: Float, peakH: Float, ph: Float): Path = Path().apply {
        moveTo(-10f, h)
        var x = -10f
        while (x <= w + 20f) {
            val u = x / w
            val peak = peakH * kotlin.math.exp((-((u - peakX) * (u - peakX)) / 0.035f))
            val y = h * (base - peak) - amp * h * (0.55f * sin(u * 7f + ph) + 0.3f * sin(u * 17f + 2.1f * ph) + 0.15f * sin(u * 41f + 3.7f * ph))
            lineTo(x, y)
            x += w / 56f
        }
        lineTo(w + 20f, h); close()
    }
    val far = ridge(0.325f, 0.012f, 0.62f, 0.05f, 1.3f)
    val mid = ridge(0.345f, 0.010f, 0.86f, 0.095f, 2.4f)
    val near = ridge(0.365f, 0.008f, 1.0f, 0.045f, 3.3f)
    val farB = Brush.verticalGradient(listOf(pal.ridgeFar.copy(alpha = 0.85f), pal.ridgeFar.copy(alpha = 0f)), h * 0.24f, h * 0.45f)
    val midB = Brush.verticalGradient(listOf(pal.ridgeMid.copy(alpha = 0.95f), pal.ridgeMid.copy(alpha = 0f)), h * 0.26f, h * 0.46f)
    val nearB = Brush.verticalGradient(listOf(pal.ridgeNear, pal.ridgeNear.copy(alpha = 0f)), h * 0.28f, h * 0.47f)

    // Dunes and the winding path (it keeps winding down behind the bottom icon row).
    val duneBack = Path().apply {
        moveTo(-10f, h * 0.43f); cubicTo(w * 0.25f, h * 0.38f, w * 0.55f, h * 0.47f, w * 1.1f, h * 0.40f); lineTo(w * 1.1f, h); lineTo(-10f, h); close()
    }
    val duneBackB = Brush.verticalGradient(listOf(pal.duneBack, pal.duneBack.copy(alpha = 0.0f)), h * 0.38f, h * 0.80f)
    val duneFront = Path().apply {
        moveTo(w * 1.1f, h * 0.58f); cubicTo(w * 0.80f, h * 0.50f, w * 0.40f, h * 0.60f, w * 0.0f, h * 0.55f)
        lineTo(-10f, h); lineTo(w * 1.1f, h); close()
    }
    val duneFrontB = Brush.verticalGradient(listOf(pal.duneFront, pal.floor), h * 0.52f, h)
    val trail = Path().apply {
        moveTo(w * 1.05f, h * 0.47f)
        cubicTo(w * 0.55f, h * 0.45f, w * 0.05f, h * 0.50f, w * 0.10f, h * 0.60f)
        cubicTo(w * 0.16f, h * 0.70f, w * 0.95f, h * 0.62f, w * 0.85f, h * 0.78f)
        cubicTo(w * 0.78f, h * 0.90f, w * 0.30f, h * 0.88f, w * 0.40f, h * 1.05f)
    }
    val trailWide = Stroke(w * 0.17f, cap = StrokeCap.Round)
    val trailEdge = Stroke(w * 0.012f, cap = StrokeCap.Round)
    val trailCore = Stroke(w * 0.07f, cap = StrokeCap.Round)

    // Drifting haze/clouds: soft radial blobs drawn at the origin and translated (no allocation per frame).
    val blobR = w * 0.5f
    val hazeB = Brush.radialGradient(listOf(pal.haze.copy(alpha = if (dark) 0.14f else 0.55f), Color.Transparent), Offset.Zero, blobR)
    val cloudB = Brush.radialGradient(listOf(pal.cloud.copy(alpha = if (dark) 0.10f else 0.60f), Color.Transparent), Offset.Zero, blobR)
    val sheenB = Brush.radialGradient(listOf(pal.pathEdge.copy(alpha = if (dark) 0.10f else 0.50f), Color.Transparent), Offset.Zero, blobR)

    val mist = Brush.verticalGradient(listOf(Color.Transparent, pal.haze.copy(alpha = if (dark) 0.10f else 0.50f), Color.Transparent), h * 0.36f, h * 0.70f)

    // Dio only: a fourth, greener ridge (the valley) and bokeh dots in the sky; rays are drawn from the sun.
    val valley = if (dio) ridge(0.392f, 0.010f, 0.25f, 0.025f, 4.1f) else far
    val valleyB = Brush.verticalGradient(listOf(pal.duneBack.copy(alpha = 0.95f), pal.duneBack.copy(alpha = 0f)), h * 0.33f, h * 0.52f)
    val horizonGlow = Brush.radialGradient(listOf((if (dark) Color(0xFFE9A66E).copy(alpha = 0.10f) else Color(0xFFFFD9A8).copy(alpha = 0.55f)), Color.Transparent), Offset(w * 0.5f, h * 0.40f), w * 1.0f)
    val treeA = if (dark) Color(0xFF2A5446).copy(alpha = 0.85f) else Color(0xFF6FB48A).copy(alpha = 0.80f)
    val treeB = if (dark) Color(0xFF1B382F).copy(alpha = 0.90f) else Color(0xFF3F8A66).copy(alpha = 0.78f)
    val riverC = if (dark) Color(0xFF9FC8D0).copy(alpha = 0.22f) else Color.White.copy(alpha = 0.78f)
    val cloudWhite = if (dark) Color.White.copy(alpha = 0.055f) else Color.White.copy(alpha = 0.60f)
    val cloudWarm = if (dark) Color(0xFFE9A66E).copy(alpha = 0.05f) else Color(0xFFFFCFA3).copy(alpha = 0.42f)
    val snow = if (dark) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.40f)
    // tree clusters on the valley ridge: (x, y of the base, height) as fractions of the width / height / width. Small conifers
    // (two stacked triangles) and round trees (a ball on a trunk) in two greens; they stand behind the cards.
    val trees = floatArrayOf(
        0.020f, 0.438f, 0.036f, 0.060f, 0.446f, 0.030f, 0.100f, 0.441f, 0.026f, 0.140f, 0.450f, 0.022f,
        0.640f, 0.440f, 0.024f, 0.700f, 0.446f, 0.030f, 0.770f, 0.438f, 0.034f, 0.840f, 0.447f, 0.028f, 0.905f, 0.440f, 0.036f, 0.960f, 0.448f, 0.030f,
        0.300f, 0.458f, 0.018f, 0.560f, 0.462f, 0.016f,
    )
    val bokeh = floatArrayOf(0.12f, 0.06f, 0.012f, 0.30f, 0.12f, 0.008f, 0.52f, 0.05f, 0.010f, 0.88f, 0.10f, 0.009f, 0.18f, 0.20f, 0.007f, 0.44f, 0.17f, 0.011f, 0.72f, 0.25f, 0.008f, 0.95f, 0.22f, 0.012f)

    val stars = floatArrayOf(0.08f, 0.10f, 0.22f, 0.17f, 0.36f, 0.07f, 0.50f, 0.15f, 0.64f, 0.05f, 0.14f, 0.22f, 0.30f, 0.25f, 0.45f, 0.24f, 0.93f, 0.12f, 0.80f, 0.20f)

    if (!moving) onDrawBehind {
        // THE STILL LAYER: sky, sun (or moon), ridges, dunes and the path. It reads no animated state, so it is drawn once
        // and re-used while only the moving layer above it redraws.
        drawRect(sky, size = Size(w, h))
        if (dio) drawCircle(horizonGlow, radius = w * 1.0f, center = Offset(w * 0.5f, h * 0.40f))
        if (body.up || night) {
            drawCircle(glow, radius = ringR, center = Offset(bx, by))
            drawCircle(pal.sunGlow.copy(alpha = if (dark) 0.07f else if (night) 0.18f else 0.22f), radius = ringR * 0.62f, center = Offset(bx, by), style = Stroke(w * 0.003f))
            drawCircle(core, radius = r, center = Offset(bx, by))
        } else {
            // Below the horizon: only its glow along the ridge line (dawn and dusk light).
            drawCircle(glow, radius = ringR * 0.8f, center = Offset(bx, by), alpha = 0.7f)
        }
        if (dio && !night) {
            // Soft rays fanning from the sun (very faint) and bokeh light in the sky.
            val rayA = if (dark) 0.05f else 0.16f
            for (i in 0 until 10) {
                val a = (-170f + i * 15f) * (PI.toFloat() / 180f)
                val c0 = kotlin.math.cos(a); val s0 = sin(a)
                drawLine(pal.sunGlow.copy(alpha = rayA), Offset(bx + c0 * r * 1.5f, by + s0 * r * 1.5f), Offset(bx + c0 * r * 4.2f, by + s0 * r * 4.2f), strokeWidth = w * 0.006f, cap = StrokeCap.Round)
            }
        }
        if (dio) for (i in 0 until bokeh.size / 3) {
            drawCircle(Color.White.copy(alpha = if (dark) 0.07f else 0.30f), radius = w * bokeh[3 * i + 2], center = Offset(w * bokeh[3 * i], h * bokeh[3 * i + 1]))
        }
        drawPath(far, farB)
        drawPath(mid, midB)
        drawPath(near, nearB)
        if (dio) {
            // soft snow-light on the far range's tallest peaks
            fun glint(px: Float, py: Float, wd: Float, ht: Float) {
                drawPath(Path().apply { moveTo(px * w, py * h); lineTo((px - wd) * w, (py + ht) * h); lineTo((px + wd * 0.6f) * w, (py + ht * 0.9f) * h); close() }, snow)
            }
            glint(0.62f, 0.277f, 0.032f, 0.024f); glint(0.86f, 0.255f, 0.036f, 0.027f); glint(0.30f, 0.303f, 0.024f, 0.017f)
        }
        if (dio) drawPath(valley, valleyB)
        drawPath(duneBack, duneBackB)
        drawPath(duneFront, duneFrontB)
        if (!dio) {
            drawPath(trail, pal.path.copy(alpha = if (dark) 0.55f else 0.85f), style = trailWide)
            drawPath(trail, pal.pathEdge.copy(alpha = if (dark) 0.22f else 0.70f), style = trailEdge)
            drawPath(trail, pal.pathEdge.copy(alpha = if (dark) 0.10f else 0.45f), style = trailCore)
        } else {
            // Dio: a soft still mist lying between the hills and the valley (no path).
            drawRect(mist, topLeft = Offset(0f, h * 0.36f), size = Size(w, h * 0.34f))
            // The valley: a pale winding river, then two greens of tree clusters.
            drawPath(trail, riverC, style = Stroke(w * 0.030f, cap = StrokeCap.Round))
            drawPath(trail, Color.White.copy(alpha = if (dark) 0.10f else 0.55f), style = Stroke(w * 0.010f, cap = StrokeCap.Round))
            for (i in 0 until trees.size / 3) {
                val tx = trees[3 * i] * w; val by = trees[3 * i + 1] * h; val th = trees[3 * i + 2] * w
                val trunkW = th * 0.10f
                drawRect(treeB, Offset(tx - trunkW / 2f, by - th * 0.18f), Size(trunkW, th * 0.18f))
                if (i % 3 == 1) {
                    // a round tree
                    drawCircle(treeB, th * 0.30f, Offset(tx, by - th * 0.50f))
                    drawCircle(treeA, th * 0.22f, Offset(tx - th * 0.06f, by - th * 0.56f))
                } else {
                    // a conifer: two stacked triangles
                    drawPath(Path().apply { moveTo(tx, by - th); lineTo(tx - th * 0.30f, by - th * 0.38f); lineTo(tx + th * 0.30f, by - th * 0.38f); close() }, treeA)
                    drawPath(Path().apply { moveTo(tx, by - th * 0.72f); lineTo(tx - th * 0.38f, by - th * 0.15f); lineTo(tx + th * 0.38f, by - th * 0.15f); close() }, treeB)
                }
            }
            // Painted-cloud banks: layered soft ovals with warm underlight.
            fun bank(x: Float, y: Float, bw: Float) {
                val t = bw * 0.18f
                drawOval(cloudWarm, Offset(x * w, y * h + t * 0.55f), Size(bw * w, t))
                drawOval(cloudWhite, Offset((x + 0.02f) * w, y * h), Size(bw * w * 0.8f, t))
                drawOval(cloudWhite, Offset((x + 0.07f) * w, y * h - t * 0.55f), Size(bw * w * 0.5f, t * 0.9f))
                drawOval(cloudWhite, Offset((x + bw * 0.45f) * w, y * h - t * 0.30f), Size(bw * w * 0.45f, t * 0.8f))
            }
            bank(0.04f, 0.115f, 0.34f); bank(0.58f, 0.175f, 0.40f); bank(0.20f, 0.285f, 0.36f); bank(0.70f, 0.318f, 0.30f)
        }
    } else onDrawBehind {
        // THE MOVING LAYER: soft light only (glow pulse, stars, drifting cloud and haze), a few cached radial brushes
        // moved by translate/scale: nothing is allocated per frame.
        val p = phase.floatValue
        val pulse = 0.5f + 0.5f * sin(TWO_PI * p * 8f)          // period 15 s
        if (body.up || night) drawCircle(glow, radius = ringR * (1f + 0.04f * pulse), center = Offset(bx, by), alpha = 0.35f * pulse)
        if (night) {
            for (i in 0 until stars.size / 2) {
                val a = 0.35f + 0.45f * (0.5f + 0.5f * sin(TWO_PI * (p * 6f + i * 0.137f)))
                drawCircle(pal.star.copy(alpha = a), radius = if (i % 3 == 0) w * 0.0042f else w * 0.003f, center = Offset(w * stars[2 * i], h * stars[2 * i + 1]))
            }
        }
        val cv = drawContext.canvas
        fun blob(brush: Brush, fx: Float, y: Float, sx: Float, sy: Float, speed: Float, wrap: Float) {
            // A whole number of laps per cycle, so the loop has no seam.
            val x = ((fx - p * speed * wrap) % wrap + wrap) % wrap - 0.35f
            cv.save(); cv.translate(x * w, y * h); cv.scale(sx, sy)
            drawCircle(brush, radius = blobR, center = Offset.Zero)
            cv.restore()
        }
        blob(cloudB, 0.9f, 0.19f, 0.9f, 0.16f, 2f, 1.7f)
        blob(cloudB, 1.4f, 0.12f, 0.6f, 0.10f, 1f, 1.7f)
        blob(hazeB, 1.1f, 0.44f, 1.6f, 0.12f, 1f, 1.7f)
        // Slow light travelling over the path and the floor behind the bottom icon row.
        if (dio) blob(hazeB, 0.2f, 0.52f, 1.7f, 0.10f, 1f, 1.7f) else blob(sheenB, 0.3f, 0.62f, 1.2f, 0.10f, 1f, 1.7f)
        blob(hazeB, 0.8f, 0.93f, 1.6f, 0.10f, 1f, 1.7f)
    }
}
