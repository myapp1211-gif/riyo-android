package com.riyo.app.ui.life

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.riyo.app.domain.life.Atmosphere
import com.riyo.app.domain.life.BranchState
import com.riyo.app.domain.life.Domain
import com.riyo.app.domain.life.LeafType
import com.riyo.app.domain.life.LifeTreeRenderModel
import com.riyo.app.domain.life.Season
import com.riyo.app.domain.life.TreeStage
import com.riyo.app.domain.life.TreePart
import com.riyo.app.ui.design.DayPart
import com.riyo.app.ui.design.reducedMotion
import com.riyo.app.ui.design.skyPalette
import com.riyo.app.ui.theme.RiyoTheme
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan
import kotlin.random.Random

/*
 * LIFE TREE — the living tree, drawn only from LifeTreeRenderModel. One geometry function feeds both
 * the drawing and the taps, so what you touch is exactly what you see. Motion is slow and ambient,
 * stops with the screen, and is absent when the user removed animations; it never feeds any number.
 */

/** Where things are, in pixels, for a given model and size (pure; used to draw and to hit-test). */
data class TreeLayout(
    val ground: Float,
    val crownCenter: Offset,
    val crownRadius: Float,
    val base: Offset,
    val top: Offset,
    val trunkWidth: Float,
    val branches: List<BranchGeo>,
    val leaves: List<LeafGeo>,
    val fallen: List<LeafGeo>,
    val roots: List<List<Offset>>,
)
data class BranchGeo(val domain: Domain, val start: Offset, val ctrl: Offset, val end: Offset, val state: BranchState, val vigor: Float, val bud: Boolean, val blossom: Boolean)
data class LeafGeo(val day: LocalDate, val center: Offset, val angleDeg: Float, val size: Float, val type: LeafType?, val veins: List<Float>, val age: Float)

fun treeLayout(m: LifeTreeRenderModel, w: Float, h: Float, sway: Float = 0f): TreeLayout {
    val ground = h * 0.80f
    val base = Offset(w / 2f, ground)
    // Proportions of a real tree: the trunk is about a third of the height, the crown spreads above it.
    val trunkH = (0.12f + 0.18f * m.growth) * h
    val lean = m.trunk.leanDeg * PI.toFloat() / 180f
    val top = Offset(base.x + sin(lean) * trunkH + sway * 2f, base.y - cos(lean) * trunkH)
    val trunkW = (m.trunk.thickness * w * 0.9f).coerceIn(3f, w * 0.045f)
    fun along(t: Float) = Offset(base.x + (top.x - base.x) * t, base.y + (top.y - base.y) * t)
    // The crown fits the space above the trunk and the width of the page.
    val crown = minOf(w * 0.44f, top.y - h * 0.04f) * (0.5f + 0.5f * m.growth)
    val branches = m.branches.mapIndexed { i, b ->
        val start = along(0.62f + 0.38f * ((i * 0.37f) % 1f))
        val a = (b.angleDeg * 0.9f + sway * (1.2f + i % 3)) * PI.toFloat() / 180f
        val len = crown * (0.45f + 0.55f * b.vigor)
        val end = Offset(start.x + sin(a) * len, start.y - cos(a) * len * 0.85f)
        val ctrl = Offset(start.x + sin(a * 0.5f) * len * 0.5f, start.y - cos(a * 0.5f) * len * 0.7f)
        BranchGeo(b.domain, start, ctrl, end, b.state, b.vigor, b.bud, b.blossom)
    }
    val leafSize = when (m.stage) { TreeStage.SEED -> 0f; TreeStage.SAPLING -> w * 0.026f; TreeStage.YOUNG -> w * 0.032f; TreeStage.MATURE -> w * 0.036f }
    val rnd = Random(m.seed xor 0x1EAFL)
    // Each day's leaf grows in its life area's part of the crown (the sector around that branch), so the
    // crown fills like foliage while the leaf still sits where its day was spent.
    val perBranch = m.leaves.filter { !it.fallen }.groupingBy { it.branch }.eachCount()
    val onTree = m.leaves.filter { !it.fallen && branches.isNotEmpty() }.map { l ->
        val g = branches[l.branch.coerceIn(0, branches.lastIndex)]
        val dir = kotlin.math.atan2(g.end.x - g.start.x, -(g.end.y - g.start.y))
        // A busy branch's sector widens, so its days fill the crown instead of clumping.
        val spread = (rnd.nextFloat() - 0.5f) * minOf(2.6f, 0.9f + (perBranch[l.branch] ?: 1) / 12f)
        val dist = (0.3f + 0.7f * l.t) * hypot(g.end.x - g.start.x, g.end.y - g.start.y)
        val c = Offset(g.start.x + sin(dir + spread) * dist + sway * l.side, g.start.y - cos(dir + spread) * dist * 0.9f)
        LeafGeo(l.day, c, rnd.nextFloat() * 360f + sway * 3 * l.side, leafSize * (0.8f + 0.4f * (1 - l.age)), l.type, l.veins, l.age)
    }
    val fallen = m.leaves.filter { it.fallen }.map { l ->
        LeafGeo(l.day, Offset(base.x + (rnd.nextFloat() - 0.5f) * w * 0.6f, ground + 6f + rnd.nextFloat() * (h - ground) * 0.25f),
            rnd.nextFloat() * 360f, leafSize * 0.8f, l.type, emptyList(), 1f)
    }
    val rootRnd = Random(m.seed xor 0x2007L)
    val nRoots = 4 + (m.roots.steadiness * 3).toInt()
    val roots = (0 until nRoots).map { i ->
        val dir = (i - (nRoots - 1) / 2f) / ((nRoots - 1) / 2f).coerceAtLeast(1f)
        val wobble = (1f - m.roots.steadiness) * 18f
        val pts = (0..6).map { k ->
            val t = k / 6f
            Offset(base.x + dir * m.roots.spread * w * 0.5f * t + (rootRnd.nextFloat() - 0.5f) * wobble * t,
                ground + m.roots.depth * h * t * (0.6f + 0.4f * (1 - kotlin.math.abs(dir))))
        }
        pts
    }
    return TreeLayout(ground, Offset(top.x, top.y - crown * 0.45f), crown * 0.8f, base, top, trunkW, branches, onTree, fallen, roots)
}

/** What was tapped. */
sealed class TreeHit {
    data class Part(val part: TreePart) : TreeHit()
    data class Branch(val domain: Domain) : TreeHit()
    data class Leaf(val day: LocalDate) : TreeHit()
}

fun hitTest(l: TreeLayout, x: Float, y: Float, h: Float): TreeHit {
    l.leaves.minByOrNull { hypot(it.center.x - x, it.center.y - y) }?.takeIf { hypot(it.center.x - x, it.center.y - y) <= it.size * 1.3f + 12f }
        ?.let { return TreeHit.Leaf(it.day) }
    l.fallen.minByOrNull { hypot(it.center.x - x, it.center.y - y) }?.takeIf { hypot(it.center.x - x, it.center.y - y) <= it.size + 12f }
        ?.let { return TreeHit.Leaf(it.day) }
    if (y > l.ground) return TreeHit.Part(TreePart.ROOTS)
    l.branches.forEach { b ->
        for (k in 0..10) {
            val t = k / 10f; val u = 1 - t
            val px = u * u * b.start.x + 2 * u * t * b.ctrl.x + t * t * b.end.x
            val py = u * u * b.start.y + 2 * u * t * b.ctrl.y + t * t * b.end.y
            if (hypot(px - x, py - y) < 22f) return TreeHit.Branch(b.domain)
        }
    }
    if (kotlin.math.abs(x - (l.base.x + l.top.x) / 2) < l.trunkWidth + 18f && y in l.top.y..l.ground) return TreeHit.Part(TreePart.TRUNK)
    return TreeHit.Part(TreePart.SKY)
}

/** Season palette: leaves, light and ground. Seasons are metaphors, never health. */
private data class Palette(val leaf: Color, val leafAlt: Color, val tint: Color, val blossom: Color)

private fun palette(season: Season?, dark: Boolean): Palette = when (season) {
    Season.SPRING -> Palette(Color(0xFF7FC48A), Color(0xFFB7DE8F), Color(0x1A9FE0A0), Color(0xFFF6B7C8))
    Season.SUMMER -> Palette(Color(0xFF3E9B62), Color(0xFF6DB56F), Color(0x14F5C46B), Color(0xFFFFE08A))
    Season.AUTUMN -> Palette(Color(0xFFD9904E), Color(0xFFC9673E), Color(0x1AE0A060), Color(0xFFF2C46B))
    Season.WINTER -> Palette(Color(0xFF8FB3B0), Color(0xFFB9CFCC), Color(0x1A9FB8D8), Color(0xFFE8F0F5))
    null -> Palette(Color(0xFF6FB58A), Color(0xFF9CCB8F), Color.Transparent, Color(0xFFF6D3A0))
}.let { if (dark) it.copy(leaf = lerp(it.leaf, Color.Black, 0.18f), leafAlt = lerp(it.leafAlt, Color.Black, 0.18f)) else it }

@Composable
fun LifeTreeCanvas(
    m: LifeTreeRenderModel,
    modifier: Modifier = Modifier,
    highlight: Set<LocalDate>? = null,
    /** Overrides the hour for the day replay (sky and sun follow it). */
    replayHour: Float? = null,
    /** 0..1 activity in the replayed hour (mist and leaf flutter follow it). */
    replayActivity: Float = 0f,
    onTap: (TreeHit) -> Unit = {},
) {
    val c = RiyoTheme.colors
    val animate = !reducedMotion()
    val t = if (animate) {
        val tr = rememberInfiniteTransition(label = "tree")
        val v by tr.animateFloat(0f, 2f * PI.toFloat(), infiniteRepeatable(tween(9_000, easing = LinearEasing), RepeatMode.Restart), label = "wind")
        v
    } else 0f
    val glow = if (animate) {
        val tr = rememberInfiniteTransition(label = "glow")
        val v by tr.animateFloat(0.3f, 1f, infiniteRepeatable(tween(2_400), RepeatMode.Reverse), label = "glow")
        v
    } else 0.7f
    val windAmp = when (m.atmosphere) {
        Atmosphere.WIND -> 1.6f + m.atmosphereIntensity; Atmosphere.STILL -> 0.25f; else -> 0.7f
    } + replayActivity
    val sway = sin(t) * windAmp
    val hour = replayHour ?: m.sun.hour
    val sky = skyPalette(DayPart.of(hour), c)
    val pal = palette(m.season, c.isDark || sky.night)

    Canvas(modifier
        .semantics { contentDescription = "Your life tree. " + m.description }
        .pointerInput(m) { detectTapGestures { o -> onTap(hitTest(treeLayout(m, size.width.toFloat(), size.height.toFloat()), o.x, o.y, size.height.toFloat())) } }
    ) {
        val w = size.width; val h = size.height
        val lay = treeLayout(m, w, h, sway)
        drawSky(m, sky.top, sky.bottom, pal, hour, glow)
        drawGround(m, lay, c.isDark || sky.night)
        drawRoots(m, lay, c.isDark || sky.night)
        drawShadow(m, lay, hour)
        if (m.stage == TreeStage.SEED) { drawSeed(lay, pal, glow); return@Canvas }
        drawTrunk(m, lay, c.isDark || sky.night)
        drawCanopy(m, lay, pal)
        drawBranches(lay, c.isDark || sky.night, pal)
        drawLeaves(lay.fallen, pal, null, faded = true)
        drawLeaves(lay.leaves, pal, highlight, faded = false)
        drawAtmosphere(m, lay, sky.night, glow, replayActivity)
        if (sky.night || hour >= 18.5f || hour < 5.5f) drawFireflies(m, lay, t, glow)
    }
}

private fun DrawScope.drawSky(m: LifeTreeRenderModel, top: Color, bottom: Color, pal: Palette, hour: Float, glow: Float) {
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(listOf(top, bottom)))
    if (pal.tint != Color.Transparent) drawRect(pal.tint)
    val night = hour < 5.5f || hour >= 19.5f
    if (night) {
        val rnd = Random(m.seed)
        val restless = m.atmosphere == Atmosphere.RESTLESS_NIGHT
        repeat(if (restless) 34 else 22) { i ->
            val a = if (restless) (if (i % 2 == 0) glow else 1.3f - glow) else 0.6f + 0.3f * (i % 3) / 2f
            drawCircle(Color(0xFFF3EBDD).copy(alpha = a.coerceIn(0.15f, 0.95f)), radius = if (i % 4 == 0) 2.4f else 1.5f,
                center = Offset(rnd.nextFloat() * w, rnd.nextFloat() * h * 0.55f))
        }
        if (restless) drawRect(Brush.verticalGradient(listOf(Color(0x335B4B8A), Color.Transparent), endY = h * 0.6f), alpha = m.atmosphereIntensity)
        val mx = w * 0.82f; val my = h * 0.16f
        drawCircle(Color(0xFFF3EBDD).copy(alpha = 0.16f), radius = h * 0.07f, center = Offset(mx, my))
        drawCircle(Color(0xFFF3EBDD), radius = h * 0.035f, center = Offset(mx, my))
        drawCircle(top, radius = h * 0.032f, center = Offset(mx + h * 0.014f, my - h * 0.006f))
    } else {
        // The real sun: across the sky by its azimuth, as high as its elevation (the replay follows the hour).
        val elev = if (m.sun.hour == hour) m.sun.elevationDeg.toFloat() else (sin(((hour - 6f) / 13f) * PI.toFloat()) * 70f)
        val az = if (m.sun.hour == hour) m.sun.azimuthDeg.toFloat() else 90f + (hour - 6f) / 13f * 180f
        val sx = w * (0.08f + 0.84f * ((az - 90f) / 180f).coerceIn(0f, 1f))
        val sy = h * 0.78f - (elev.coerceAtLeast(-5f) / 90f) * h * 0.66f
        drawCircle(Brush.radialGradient(listOf(Color(0x66F5A451), Color.Transparent), center = Offset(sx, sy), radius = h * 0.16f), radius = h * 0.16f, center = Offset(sx, sy))
        drawCircle(Color(0xFFF7B567), radius = h * 0.045f, center = Offset(sx, sy))
    }
    if (m.atmosphere == Atmosphere.SOFT_CLOUD) {
        listOf(0.22f to 0.18f, 0.62f to 0.12f).forEach { (cx, cy) ->
            listOf(-1f, 0f, 1f).forEach { k -> drawCircle(Color.White.copy(alpha = 0.18f * (0.5f + m.atmosphereIntensity)), radius = h * 0.04f, center = Offset(w * cx + k * h * 0.045f, h * cy + kotlin.math.abs(k) * h * 0.01f)) }
        }
    }
}

private fun DrawScope.drawGround(m: LifeTreeRenderModel, l: TreeLayout, dark: Boolean) {
    val w = size.width; val h = size.height
    val sand = if (dark) Color(0xFF2B2A24) else Color(0xFFE9D9BF)
    val loam = if (dark) Color(0xFF1E1A14) else Color(0xFF8B6B4A)
    val soil = lerp(sand, loam, 0.25f + 0.6f * m.soil)
    drawRect(Brush.verticalGradient(listOf(lerp(soil, Color(0xFF6FA26F), if (dark) 0.15f else 0.35f), soil), startY = l.ground, endY = h),
        topLeft = Offset(0f, l.ground), size = Size(w, h - l.ground))
    // Water table: how your rest window compares with your usual (higher = closer to the roots).
    m.water?.let { water ->
        val y = l.ground + (h - l.ground) * (0.95f - 0.6f * water)
        drawRect(Color(0xFF74D0CC).copy(alpha = if (dark) 0.22f else 0.30f), topLeft = Offset(0f, y), size = Size(w, h - y))
        drawLine(Color(0xFF74D0CC).copy(alpha = 0.6f), Offset(0f, y), Offset(w, y), strokeWidth = 2f)
    }
}

private fun DrawScope.drawRoots(m: LifeTreeRenderModel, l: TreeLayout, dark: Boolean) {
    val ink = if (dark) Color(0xFFBFA987) else Color(0xFF6B5742)
    val effect = if (!m.roots.known) PathEffect.dashPathEffect(floatArrayOf(8f, 8f)) else null
    l.roots.forEach { pts ->
        val p = Path().apply { moveTo(pts.first().x, pts.first().y); pts.drop(1).forEach { lineTo(it.x, it.y) } }
        drawPath(p, ink.copy(alpha = if (m.roots.known) 0.75f else 0.35f), style = Stroke(width = 2.5f + 4f * m.growth, cap = StrokeCap.Round, pathEffect = effect))
    }
}

private fun DrawScope.drawShadow(m: LifeTreeRenderModel, l: TreeLayout, hour: Float) {
    val elev = m.sun.elevationDeg.toFloat()
    if (m.sun.hour != hour || elev <= 2f || m.stage == TreeStage.SEED) return
    val len = ((l.base.y - l.top.y) / tan(elev * PI.toFloat() / 180f)).coerceAtMost(size.width * 0.5f)
    val dir = if (m.sun.azimuthDeg < 180) 1f else -1f                                 // morning sun in the east casts west
    drawOval(Color.Black.copy(alpha = 0.10f), topLeft = Offset(l.base.x + (if (dir > 0) 0f else -len), l.ground - 5f), size = Size(len, 10f))
}

private fun DrawScope.drawSeed(l: TreeLayout, pal: Palette, glow: Float) {
    drawOval(Color(0xFF8B6B4A), topLeft = Offset(l.base.x - 10f, l.ground - 4f), size = Size(20f, 12f))
    drawLine(pal.leaf, Offset(l.base.x, l.ground - 2f), Offset(l.base.x, l.ground - 26f), strokeWidth = 3f, cap = StrokeCap.Round)
    drawOval(pal.leaf.copy(alpha = 0.6f + 0.4f * glow), topLeft = Offset(l.base.x, l.ground - 32f), size = Size(14f, 8f))
    drawOval(pal.leafAlt, topLeft = Offset(l.base.x - 14f, l.ground - 28f), size = Size(14f, 8f))
}

private fun DrawScope.drawTrunk(m: LifeTreeRenderModel, l: TreeLayout, dark: Boolean) {
    val bark = if (dark) Color(0xFF8A7458) else Color(0xFF7A6047)
    val w = l.trunkWidth
    val p = Path().apply {
        moveTo(l.base.x - w, l.base.y)
        quadraticTo((l.base.x + l.top.x) / 2 - w * 0.8f, (l.base.y + l.top.y) / 2, l.top.x - w * 0.35f, l.top.y)
        lineTo(l.top.x + w * 0.35f, l.top.y)
        quadraticTo((l.base.x + l.top.x) / 2 + w * 0.8f, (l.base.y + l.top.y) / 2, l.base.x + w, l.base.y)
        close()
    }
    drawPath(p, Brush.horizontalGradient(listOf(lerp(bark, Color.Black, 0.15f), bark, lerp(bark, Color.White, 0.1f)), startX = l.base.x - w, endX = l.base.x + w),
        alpha = if (m.trunk.known) 1f else 0.6f)
    // Bark grain: more lines when days have been more fragmented.
    val lines = (m.trunk.texture * 6).toInt()
    repeat(lines) { i ->
        val t0 = 0.15f + i * 0.12f
        val a = Offset(l.base.x + (l.top.x - l.base.x) * t0, l.base.y + (l.top.y - l.base.y) * t0)
        drawLine(lerp(bark, Color.Black, 0.3f).copy(alpha = 0.5f), a, Offset(a.x + (if (i % 2 == 0) 1 else -1) * w * 0.5f, a.y - 10f), strokeWidth = 1.5f)
    }
}

private fun DrawScope.drawBranches(l: TreeLayout, dark: Boolean, pal: Palette) {
    val bark = if (dark) Color(0xFF8A7458) else Color(0xFF7A6047)
    l.branches.forEach { b ->
        val unknown = b.state == BranchState.UNKNOWN
        val p = Path().apply { moveTo(b.start.x, b.start.y); quadraticTo(b.ctrl.x, b.ctrl.y, b.end.x, b.end.y) }
        drawPath(p, bark.copy(alpha = if (unknown) 0.35f else 0.95f), style = Stroke(width = 2f + 5f * b.vigor, cap = StrokeCap.Round,
            pathEffect = if (unknown) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null))
        if (b.bud) {
            drawOval(pal.leafAlt, topLeft = Offset(b.end.x - 5f, b.end.y - 12f), size = Size(10f, 16f))
            drawLine(pal.leaf, Offset(b.end.x, b.end.y + 2f), Offset(b.end.x, b.end.y - 6f), strokeWidth = 2f)
        }
        if (b.blossom) {
            // A recognition that's established blooms at the branch tip.
            val petal = if (b.domain == Domain.REST) Color(0xFFE8E4F8) else pal.blossom
            repeat(5) { k ->
                val a = k * 72f * PI.toFloat() / 180f
                drawCircle(petal, radius = 6f, center = Offset(b.end.x + cos(a) * 7f, b.end.y + sin(a) * 7f))
            }
            drawCircle(Color(0xFFF5A451), radius = 4f, center = b.end)
        }
    }
}

private fun leafColor(type: LeafType?, pal: Palette): Color = when (type) {
    LeafType.FOCUSED -> lerp(pal.leaf, Color(0xFF1F7F7D), 0.25f)
    LeafType.ACTIVE -> lerp(pal.leafAlt, Color(0xFFF5C46B), 0.2f)
    LeafType.CONNECTED -> lerp(pal.leaf, Color(0xFFD86A55), 0.18f)
    LeafType.DIGITALLY_FULL -> lerp(pal.leaf, Color(0xFF7D7AA8), 0.25f)
    LeafType.FRAGMENTED -> lerp(pal.leafAlt, Color(0xFFB0A070), 0.3f)
    LeafType.RECOVERY -> lerp(pal.leafAlt, Color(0xFF74D0CC), 0.25f)
    LeafType.STABLE -> pal.leaf
    LeafType.MIXED -> lerp(pal.leaf, pal.leafAlt, 0.5f)
    null -> pal.leaf.copy(alpha = 0.3f)
}

/** Each leaf is a day; its shape follows the day's type and its veins the day's own rhythm. */
private fun DrawScope.drawLeaves(leaves: List<LeafGeo>, pal: Palette, highlight: Set<LocalDate>?, faded: Boolean) {
    leaves.forEach { g ->
        val dim = highlight != null && g.day !in highlight
        val base = if (faded) lerp(leafColor(g.type, pal), Color(0xFF9A7A55), 0.55f) else leafColor(g.type, pal)
        val color = base.copy(alpha = (if (dim) 0.25f else 1f) * (if (g.type == null) 0.35f else 0.92f))
        val s = g.size
        rotate(g.angleDeg, pivot = g.center) {
            val (len, wid) = when (g.type) {
                LeafType.FOCUSED -> s * 1.5f to s * 0.55f
                LeafType.ACTIVE, LeafType.RECOVERY -> s * 1.0f to s * 0.85f
                LeafType.DIGITALLY_FULL -> s * 1.3f to s * 1.0f
                else -> s * 1.25f to s * 0.7f
            }
            val path = Path().apply {
                moveTo(g.center.x - len / 2, g.center.y)
                if (g.type == LeafType.FRAGMENTED) {
                    // A serrated edge for a fragmented day (a shape, not a judgement).
                    for (k in 0..6) { val x = g.center.x - len / 2 + len * k / 6f; lineTo(x, g.center.y - wid / 2 * sin(PI.toFloat() * k / 6f) - (if (k % 2 == 0) 2f else -1f)) }
                    for (k in 6 downTo 0) { val x = g.center.x - len / 2 + len * k / 6f; lineTo(x, g.center.y + wid / 2 * sin(PI.toFloat() * k / 6f) + (if (k % 2 == 0) 2f else -1f)) }
                } else {
                    quadraticTo(g.center.x, g.center.y - wid, g.center.x + len / 2, g.center.y)
                    quadraticTo(g.center.x, g.center.y + wid, g.center.x - len / 2, g.center.y)
                }
                close()
            }
            drawPath(path, color)
            if (g.type == LeafType.CONNECTED) drawCircle(color, radius = wid * 0.35f, center = Offset(g.center.x - len * 0.2f, g.center.y - wid * 0.15f))
            // Veins: the day's rhythm in six 4-hour shares (a fingerprint).
            if (g.veins.isNotEmpty() && !faded && !dim) {
                val vein = lerp(color, Color.White, 0.45f)
                drawLine(vein, Offset(g.center.x - len / 2, g.center.y), Offset(g.center.x + len / 2, g.center.y), strokeWidth = 1f)
                g.veins.forEachIndexed { k, v ->
                    if (v <= 0.02f) return@forEachIndexed
                    val x = g.center.x - len / 2 + len * (k + 0.5f) / 6f
                    val dy = wid * 0.45f * (0.3f + 0.7f * (v * 3f).coerceAtMost(1f)) * (if (k % 2 == 0) -1 else 1)
                    drawLine(vein, Offset(x, g.center.y), Offset(x + len * 0.06f, g.center.y + dy), strokeWidth = 1f)
                }
            }
        }
    }
}

private fun DrawScope.drawAtmosphere(m: LifeTreeRenderModel, l: TreeLayout, night: Boolean, glow: Float, replay: Float) {
    val w = size.width; val h = size.height
    val mist = (if (m.atmosphere == Atmosphere.MIST) 0.15f + 0.25f * m.atmosphereIntensity else 0f) + replay * 0.12f
    if (mist > 0f) {
        listOf(0.45f, 0.6f, 0.72f).forEachIndexed { i, y ->
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.White.copy(alpha = mist * (0.6f + 0.4f * glow)), Color.Transparent),
                startY = h * y - 30f, endY = h * y + 30f), topLeft = Offset(0f, h * y - 30f), size = Size(w, 60f))
            if (i == 2) return@forEachIndexed
        }
    }
    if (m.atmosphere == Atmosphere.WIND) {
        repeat(3) { i ->
            val y = h * (0.25f + 0.12f * i)
            val x = (w * (0.1f + 0.3f * i) + glow * 40f) % w
            drawLine(Color.White.copy(alpha = 0.25f * m.atmosphereIntensity), Offset(x, y), Offset(x + w * 0.12f, y - 4f), strokeWidth = 2f, cap = StrokeCap.Round)
        }
    }
}

/** Fireflies at dusk: one for every ten minutes a day returned to life above your usual. */
private fun DrawScope.drawFireflies(m: LifeTreeRenderModel, l: TreeLayout, t: Float, glow: Float) {
    if (m.fireflies <= 0) return
    val rnd = Random(m.seed xor 0xF1L)
    repeat(m.fireflies) { i ->
        val bx = rnd.nextFloat() * size.width; val by = l.top.y + rnd.nextFloat() * (l.ground - l.top.y)
        val x = bx + sin(t + i) * 12f; val y = by + cos(t * 0.7f + i) * 8f
        val a = if (i % 2 == 0) glow else 1.3f - glow
        drawCircle(Color(0xFFFFF2A8).copy(alpha = 0.25f * a), radius = 9f, center = Offset(x, y))
        drawCircle(Color(0xFFFFF2A8).copy(alpha = a.coerceIn(0.2f, 1f)), radius = 2.6f, center = Offset(x, y))
    }
}

/** The crown's soft mass: as full as the number of measured days (leaves) it carries. */
private fun DrawScope.drawCanopy(m: LifeTreeRenderModel, l: TreeLayout, pal: Palette) {
    val density = (l.leaves.size / 30f).coerceIn(0f, 1f)
    if (density <= 0f) return
    val r = l.crownRadius
    listOf(Offset(0f, 0f) to 1f, Offset(-r * 0.45f, r * 0.15f) to 0.7f, Offset(r * 0.45f, r * 0.15f) to 0.7f, Offset(0f, -r * 0.35f) to 0.65f).forEach { (o, k) ->
        drawCircle(Brush.radialGradient(listOf(pal.leaf.copy(alpha = 0.32f * density), pal.leafAlt.copy(alpha = 0.08f * density)),
            center = l.crownCenter + o, radius = r * k), radius = r * k, center = l.crownCenter + o)
    }
}
