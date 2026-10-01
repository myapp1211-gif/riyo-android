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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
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
import com.riyo.app.domain.life.LifeLight
import com.riyo.app.domain.life.LightKind
import com.riyo.app.domain.life.Provenance
import com.riyo.app.domain.life.TreeMood
import com.riyo.app.domain.life.LifeTreeRenderModel
import com.riyo.app.domain.life.Season
import com.riyo.app.domain.life.TreePart
import com.riyo.app.domain.life.TreeStage
import com.riyo.app.ui.design.reducedMotion
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan
import kotlin.random.Random

/*
 * LIFE TREE — the living tree (a luminous, Tree-of-Souls-like visual language in Riyo's palette).
 * Drawn only from LifeTreeRenderModel; one geometry function feeds both drawing and taps.
 *
 * What you see, and why:
 * - A soft SILHOUETTE of the full-grown tree is always there: the tree your days can grow. The real
 *   tree fills it in as Riyo actually measures your days (growth = measured days). Nothing is faked.
 * - Each recent DAY hangs from its life area's branch as a glowing STRAND with a luminous leaf; colour
 *   and shape follow the day's type, the veins its own rhythm. Fragmented days fall and compost (the
 *   compost glows at night: nothing is wasted).
 * - Branch depth and length follow each life area against your usual; unknown areas stay faint.
 * - Roots glow with your recovery foundations; the pool at the base is your rest window vs your usual.
 * - Sky: your real sun; calm nights show a soft aurora, restless ones a violet haze; mist and wind only
 *   when a pattern persists. Fireflies are time returned. Motion is slow, stops with the screen, and is
 *   absent when animations are off; it never feeds a number.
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
    val limbs: List<Limb> = emptyList(),
    val tips: List<Limb> = emptyList(),
    val strands: List<Strand> = emptyList(),
)
data class BranchGeo(val domain: Domain, val start: Offset, val ctrl: Offset, val end: Offset, val state: BranchState, val vigor: Float, val bud: Boolean, val blossom: Boolean)
data class LeafGeo(val day: LocalDate, val center: Offset, val angleDeg: Float, val size: Float, val type: LeafType?, val veins: List<Float>, val age: Float)
data class Limb(val a: Offset, val c: Offset, val b: Offset, val w0: Float, val w1: Float, val depth: Int, val branch: Int, val known: Boolean)
data class Strand(val anchor: Offset, val ctrl: Offset, val leaf: LeafGeo)

private fun bez(a: Offset, c: Offset, b: Offset, t: Float): Offset {
    val u = 1 - t
    return Offset(u * u * a.x + 2 * u * t * c.x + t * t * b.x, u * u * a.y + 2 * u * t * c.y + t * t * b.y)
}

/**
 * The tree's geometry. [potential] draws the full-grown tree (the silhouette): every life area at a
 * steady vigour, three levels of branching, no lean.
 */
fun treeLayout(m: LifeTreeRenderModel, w: Float, h: Float, sway: Float = 0f, potential: Boolean = false): TreeLayout {
    val ground = h * 0.74f
    val base = Offset(w / 2f, ground)
    val g = if (potential) 1f else m.growth.coerceIn(0.08f, 1f)
    val trunkH = (0.12f + 0.12f * g) * h
    val lean = if (potential) 0f else m.trunk.leanDeg * PI.toFloat() / 180f
    val top = Offset(base.x + sin(lean) * trunkH + sway * 1.5f, base.y - cos(lean) * trunkH)
    val trunkW = (w * (0.022f + 0.030f * g)).coerceAtLeast(4f)
    val crownR = minOf(w * 0.40f, top.y - h * 0.08f) * (0.50f + 0.50f * g)
    val maxDepth = if (potential) 3 else when (m.stage) { TreeStage.SEED -> 0; TreeStage.SAPLING -> 1; TreeStage.YOUNG -> 2; TreeStage.MATURE -> 3 }
    fun along(t: Float) = Offset(base.x + (top.x - base.x) * t, base.y + (top.y - base.y) * t)

    val limbs = ArrayList<Limb>()
    val mains = ArrayList<BranchGeo>()
    fun grow(a: Offset, angle: Float, len: Float, width: Float, depth: Int, branch: Int, known: Boolean, rnd: Random) {
        val ang = angle + sway * 0.012f * (depth + 1)
        val b = Offset(a.x + sin(ang) * len, a.y - cos(ang) * len)
        val bend = (rnd.nextFloat() - 0.5f) * len * 0.22f
        val mid = Offset((a.x + b.x) / 2, (a.y + b.y) / 2)
        val c = Offset(mid.x + cos(ang) * bend, mid.y + sin(ang) * bend - len * 0.06f)
        limbs += Limb(a, c, b, width, width * 0.62f, depth, branch, known)
        if (depth < maxDepth) {
            val spread = 0.30f + rnd.nextFloat() * 0.22f
            val ratio = 0.66f + rnd.nextFloat() * 0.10f
            grow(b, ang - spread, len * ratio, width * 0.62f, depth + 1, branch, known, Random(rnd.nextLong()))
            grow(b, ang + spread * 0.9f, len * (ratio - 0.04f), width * 0.58f, depth + 1, branch, known, Random(rnd.nextLong()))
        }
    }
    val domains = if (potential) Domain.entries.map { it to 0.8f } else m.branches.map { it.domain to it.vigor }
    val angles = mapOf(
        Domain.REST to -66f, Domain.RELATIONSHIPS to -46f, Domain.LEARNING to -27f, Domain.WORK to -9f,
        Domain.CREATION to 10f, Domain.BODY to 29f, Domain.PERSONAL to 48f, Domain.DIGITAL to 67f,
    )
    if (maxDepth > 0 || potential) domains.forEachIndexed { i, (dom, vigor) ->
        val rnd = Random(m.seed + i * 7919L)
        val start = along(0.68f + 0.32f * ((i * 0.41f) % 1f))
        val angle = (angles.getValue(dom) * 0.78f + (rnd.nextFloat() - 0.5f) * 6f) * PI.toFloat() / 180f
        val len = crownR * (0.36f + 0.30f * vigor) / (if (maxDepth >= 2) 1.25f else 1f)
        val st = if (potential) BranchState.STABLE else m.branches.getOrNull(i)?.state ?: BranchState.UNKNOWN
        val known = st != BranchState.UNKNOWN
        val before = limbs.size
        grow(start, angle, len, trunkW * (0.42f + 0.25f * vigor), 0, i, known, rnd)
        val main = limbs[before]
        val b = m.branches.getOrNull(i)
        mains += BranchGeo(dom, main.a, main.c, main.b, st, vigor, !potential && b?.bud == true, !potential && b?.blossom == true)
    }
    val tips = limbs.filter { it.depth == maxDepth }

    // Days as hanging strands, from their life area's branch tips.
    val leafSize = w * when (m.stage) { TreeStage.SEED -> 0.020f; TreeStage.SAPLING -> 0.024f; TreeStage.YOUNG -> 0.028f; TreeStage.MATURE -> 0.031f }
    val strands = if (potential || tips.isEmpty()) emptyList() else m.leaves.filter { !it.fallen }.map { l ->
        val own = tips.filter { it.branch == l.branch }.ifEmpty { tips }
        val tip = own[(abs(l.day.toEpochDay() * 2654435761L) % own.size).toInt()]
        val anchor = bez(tip.a, tip.c, tip.b, 0.55f + 0.45f * l.t)
        val len = h * (0.05f + 0.09f * (0.35f + 0.65f * l.t)) * (0.6f + 0.4f * g)
        val drift = sway * 5f * l.side
        val bead = Offset(anchor.x + drift + l.side * len * 0.12f, anchor.y + len)
        val ctrl = Offset(anchor.x + drift * 0.4f + l.side * len * 0.2f, anchor.y + len * 0.55f)
        Strand(anchor, ctrl, LeafGeo(l.day, bead, 90f + drift * 2f, leafSize * (0.85f + 0.3f * (1 - l.age)), l.type, l.veins, l.age))
    }
    val rnd = Random(m.seed xor 0x1EAFL)
    val fallen = if (potential) emptyList() else m.leaves.filter { it.fallen }.map { l ->
        LeafGeo(l.day, Offset(base.x + (rnd.nextFloat() - 0.5f) * w * 0.55f, ground + 8f + rnd.nextFloat() * (h - ground) * 0.10f),
            rnd.nextFloat() * 360f, leafSize * 0.75f, l.type, emptyList(), 1f)
    }
    val rootRnd = Random(m.seed xor 0x2007L)
    val steady = if (potential) 0.8f else m.roots.steadiness
    val nRoots = 5 + (steady * 4).toInt()
    val roots = (0 until nRoots).map { i ->
        val dir = (i - (nRoots - 1) / 2f) / ((nRoots - 1) / 2f).coerceAtLeast(1f)
        val depth = (h - ground) * (0.25f + 0.55f * (if (potential) 0.8f else m.roots.depth / 0.22f).coerceIn(0.2f, 1f))
        val phase = rootRnd.nextFloat() * 6.28f
        (0..9).map { k ->
            val t = k / 9f
            val spread = t.toDouble().pow(0.55).toFloat()
            val dive = t.toDouble().pow(1.5).toFloat()
            Offset(base.x + dir * w * (0.12f + 0.30f * steady) * spread + sin(phase + t * 5f) * w * 0.018f * t + (rootRnd.nextFloat() - 0.5f) * (1f - steady) * 18f * t,
                ground + 4f + depth * dive * (0.35f + 0.65f * (1 - abs(dir) * 0.6f)))
        }
    }
    return TreeLayout(ground, Offset(top.x, top.y - crownR * 0.42f), crownR * 0.85f, base, top, trunkW, mains,
        strands.map { it.leaf }, fallen, roots, limbs, tips, strands)
}

/** What was tapped. */
sealed class TreeHit {
    data class Part(val part: TreePart) : TreeHit()
    data class Branch(val domain: Domain) : TreeHit()
    data class Leaf(val day: LocalDate) : TreeHit()
    data class Light(val light: LifeLight) : TreeHit()
}

/** Where a moment's light sits: on a twig of its life area's branch (the real tree's, else the outline's). */
data class LightSpot(val light: LifeLight, val center: Offset, val radius: Float)

fun lightSpots(real: TreeLayout, outline: TreeLayout, lights: List<LifeLight>, w: Float): List<LightSpot> {
    val src = if (real.tips.isNotEmpty()) real else outline
    if (src.tips.isEmpty()) return emptyList()
    val branchOf = src.branches.mapIndexed { i, b -> b.domain to i }.toMap()
    return lights.map { li ->
        val own = src.tips.filter { it.branch == branchOf[li.kind.domain] }.ifEmpty { src.tips }
        val h = abs(li.id.hashCode().toLong())
        val tip = own[(h % own.size).toInt()]
        val at = bez(tip.a, tip.c, tip.b, 0.55f + 0.4f * ((h / 7 % 100) / 100f))
        LightSpot(li, Offset(at.x + ((h / 13 % 25) - 12).toFloat(), at.y - 6f - (h / 17 % 16).toFloat()), w * 0.013f)
    }
}

fun hitTest(l: TreeLayout, x: Float, y: Float, h: Float, spots: List<LightSpot> = emptyList()): TreeHit {
    spots.minByOrNull { hypot(it.center.x - x, it.center.y - y) }?.takeIf { hypot(it.center.x - x, it.center.y - y) <= it.radius + 18f }
        ?.let { return TreeHit.Light(it.light) }
    l.leaves.minByOrNull { hypot(it.center.x - x, it.center.y - y) }?.takeIf { hypot(it.center.x - x, it.center.y - y) <= it.size * 1.4f + 14f }
        ?.let { return TreeHit.Leaf(it.day) }
    l.fallen.minByOrNull { hypot(it.center.x - x, it.center.y - y) }?.takeIf { hypot(it.center.x - x, it.center.y - y) <= it.size + 12f }
        ?.let { return TreeHit.Leaf(it.day) }
    if (y > l.ground) return TreeHit.Part(TreePart.ROOTS)
    l.branches.forEach { b ->
        for (k in 0..10) {
            val p = bez(b.start, b.ctrl, b.end, k / 10f)
            if (hypot(p.x - x, p.y - y) < 24f) return TreeHit.Branch(b.domain)
        }
    }
    if (abs(x - (l.base.x + l.top.x) / 2) < l.trunkWidth + 18f && y in l.top.y..l.ground) return TreeHit.Part(TreePart.TRUNK)
    return TreeHit.Part(TreePart.SKY)
}

/** Season foliage, and the luminous light the tree gives off at night. Metaphors, never health. */
data class TreePalette(val deep: Color, val mid: Color, val light: Color, val highlight: Color, val glow: Color, val blossom: Color)

fun treePalette(season: Season?, night: Boolean): TreePalette {
    val p = when (season) {
        Season.SPRING -> TreePalette(Color(0xFF2E7A57), Color(0xFF4FA36E), Color(0xFF8ED18F), Color(0xFFD7F5B5), Color(0xFF9CFFD8), Color(0xFFFFB8D2))
        Season.SUMMER -> TreePalette(Color(0xFF1C5E45), Color(0xFF2F8A5C), Color(0xFF5DB878), Color(0xFFC6EFA0), Color(0xFF7CF5E5), Color(0xFFFFE08A))
        Season.AUTUMN -> TreePalette(Color(0xFF7A3E24), Color(0xFFB4602F), Color(0xFFE39A4C), Color(0xFFF7D08A), Color(0xFFFFC08A), Color(0xFFFFD27A))
        Season.WINTER -> TreePalette(Color(0xFF345A63), Color(0xFF5E8E97), Color(0xFF9EC9CF), Color(0xFFE6F6F8), Color(0xFFBDEBFF), Color(0xFFF2F7FF))
        null -> TreePalette(Color(0xFF235F57), Color(0xFF3E8C78), Color(0xFF7CC4A6), Color(0xFFCFF0DC), Color(0xFF8FF3E0), Color(0xFFFFD3A0))
    }
    return if (!night) p else p.copy(deep = lerp(p.deep, Color(0xFF06121A), 0.45f), mid = lerp(p.mid, Color(0xFF06121A), 0.4f), light = lerp(p.light, Color(0xFF0B2230), 0.3f))
}

/** Sky colours by hour: the page is a place, not a panel. */
data class TreeSky(val top: Color, val bottom: Color, val night: Boolean, val ink: Color, val inkMuted: Color)

fun treeSky(hour: Float): TreeSky = when {
    hour < 5f || hour >= 20f -> TreeSky(Color(0xFF060E22), Color(0xFF0F3440), true, Color(0xFFF3EBDD), Color(0xFFB9C8C4))
    hour < 7.5f -> TreeSky(Color(0xFF3B4A78), Color(0xFFF2B48A), false, Color(0xFFFDF6EB), Color(0xFFF3E3D3))
    hour < 17f -> TreeSky(Color(0xFF8CCAD0), Color(0xFFF7E9D2), false, Color(0xFF14262A), Color(0xFF3E5357))
    hour < 18.7f -> TreeSky(Color(0xFF5D6AA0), Color(0xFFF2A97E), false, Color(0xFFFDF6EB), Color(0xFFF3E3D3))
    else -> TreeSky(Color(0xFF1D2350), Color(0xFF8E5B7A), true, Color(0xFFF3EBDD), Color(0xFFD6C8D6))
}

@Composable
fun LifeTreeCanvas(
    m: LifeTreeRenderModel,
    modifier: Modifier = Modifier,
    highlight: Set<LocalDate>? = null,
    /** Overrides the hour for the day replay (sky and sun follow it). */
    replayHour: Float? = null,
    /** 0..1 activity in the replayed hour (mist and strand sway follow it). */
    replayActivity: Float = 0f,
    /** The tree's visual mood (from Trio's reading): how it moves, never a judgement. */
    mood: TreeMood = TreeMood.STABLE,
    /** Real moments in the chosen range: confirmed ones glow, inferred ones are hollow. */
    lights: List<LifeLight> = emptyList(),
    onTap: (TreeHit) -> Unit = {},
) {
    val animate = !reducedMotion()
    val t = if (animate) {
        val tr = rememberInfiniteTransition(label = "tree")
        val v by tr.animateFloat(0f, 2f * PI.toFloat(), infiniteRepeatable(tween(11_000, easing = LinearEasing), RepeatMode.Restart), label = "wind")
        v
    } else 0f
    val glow = if (animate) {
        val tr = rememberInfiniteTransition(label = "glow")
        val v by tr.animateFloat(0.35f, 1f, infiniteRepeatable(tween(3_200), RepeatMode.Reverse), label = "glow")
        v
    } else 0.7f
    val windAmp = when (m.atmosphere) { Atmosphere.WIND -> 1.5f + m.atmosphereIntensity; Atmosphere.STILL -> 0.25f; else -> 0.7f } + replayActivity
    val sway = sin(t) * windAmp
    val hour = replayHour ?: m.sun.hour
    val sky = treeSky(hour)
    val pal = treePalette(m.season, sky.night)

    val lightsWords = when (val n = lights.count { it.provenance == Provenance.CONFIRMED }) { 0 -> ""; 1 -> " 1 moment you kept glows on it."; else -> " $n moments you kept glow on it." }
    Canvas(modifier
        .semantics { contentDescription = "Trio: your life as a living tree. ${mood.label}. " + m.description + lightsWords }
        .pointerInput(m, lights) {
            detectTapGestures { o ->
                val w = size.width.toFloat(); val h = size.height.toFloat()
                val real = treeLayout(m, w, h)
                onTap(hitTest(real, o.x, o.y, h, lightSpots(real, treeLayout(m, w, h, potential = true), lights, w)))
            }
        }
    ) {
        val w = size.width; val h = size.height
        val lay = treeLayout(m, w, h, sway)
        val outline = treeLayout(m, w, h, sway * 0.6f, potential = true)
        drawSky(m, sky, hour, t, glow)
        drawHills(lay, sky)
        drawMoodGlow(mood, outline, pal, sky, glow)
        drawPotential(outline, sky, pal, glow)
        drawGround(m, lay, sky, pal, glow)
        drawRoots(m, lay, sky, pal, glow)
        val spots = lightSpots(lay, outline, lights, w)
        if (m.stage == TreeStage.SEED) {
            drawSeedling(lay, pal, sky, glow)
            drawLights(spots, sky, glow)
            drawMotes(m, mood, lay, outline, t, glow, sky, pal)
            drawFireflies(m, lay, t, glow, sky)
            return@Canvas
        }
        drawShadow(m, lay, hour)
        drawTrunk(m, lay, sky)
        drawLimbs(lay, sky)
        drawFoliage(m, lay, pal, sky, back = true, glow)
        drawFoliage(m, lay, pal, sky, back = false, glow)
        drawStrands(lay, pal, sky, highlight, glow)
        drawBudsAndBlossoms(lay, pal, glow)
        if (mood == TreeMood.CHANGING) drawNewGrowth(m, lay, pal, sky, glow)
        drawCompost(lay, pal, sky, glow)
        drawAtmosphere(m, sky, glow, replayActivity)
        drawLights(spots, sky, glow)
        drawMotes(m, mood, lay, outline, t, glow, sky, pal)
        if (sky.night || hour >= 18.5f || hour < 5.5f) drawFireflies(m, lay, t, glow, sky)
    }
}

// ---------------------------------------------------------------- moods and moments

/** STABLE holds a calm, warm light in the crown: steady reads as alive, never as empty. */
private fun DrawScope.drawMoodGlow(mood: TreeMood, p: TreeLayout, pal: TreePalette, sky: TreeSky, glow: Float) {
    val a = when (mood) { TreeMood.STABLE -> 0.16f; TreeMood.RECOVERING -> 0.12f; TreeMood.CHANGING -> 0.13f; TreeMood.FRAGMENTED -> 0.07f; TreeMood.FORMING -> 0.09f }
    val col = if (sky.night) pal.glow else lerp(pal.highlight, Color(0xFFFFE6B0), 0.5f)
    val r = p.crownRadius * 1.25f
    drawCircle(Brush.radialGradient(listOf(col.copy(alpha = a * (0.75f + 0.25f * glow)), Color.Transparent), center = p.crownCenter, radius = r),
        radius = r, center = p.crownCenter, blendMode = if (sky.night) BlendMode.Plus else BlendMode.SrcOver)
}

/** CHANGING: a few fresh buds of light at the newest twigs (where change shows first). */
private fun DrawScope.drawNewGrowth(m: LifeTreeRenderModel, l: TreeLayout, pal: TreePalette, sky: TreeSky, glow: Float) {
    val rnd = Random(m.seed xor 0x9E0L)
    l.tips.shuffled(rnd).take(4).forEach { tip ->
        val c = tip.b
        drawCircle(Brush.radialGradient(listOf(Color(0xFFB8FFB0).copy(alpha = 0.45f * glow), Color.Transparent), center = c, radius = 18f), radius = 18f, center = c,
            blendMode = if (sky.night) BlendMode.Plus else BlendMode.SrcOver)
        drawOval(lerp(pal.light, Color(0xFFD8FFC8), 0.5f), topLeft = Offset(c.x - 4f, c.y - 9f), size = Size(8f, 12f))
    }
}

private fun lightColor(k: LightKind): Color = when (k) {
    LightKind.CONNECTION, LightKind.FAMILY -> Color(0xFFFF9DB5)
    LightKind.CELEBRATION -> Color(0xFFFFD27A)
    LightKind.WORK -> Color(0xFF7FDDF0)
    LightKind.ACHIEVEMENT -> Color(0xFFFFC46B)
    LightKind.LEARNING -> Color(0xFFC1B2FF)
    LightKind.HEALTH -> Color(0xFFFFE07A)
    LightKind.REST -> Color(0xFF9FF0D0)
    LightKind.CREATIVITY -> Color(0xFFFFB38A)
    LightKind.EXPLORATION -> Color(0xFF9FE6A0)
    LightKind.EXPERIENCE -> Color(0xFFFFF2C8)
}

/** A moment you kept is a light; one Riyo only wonders about is a hollow ring (never shown as fact). */
private fun DrawScope.drawLights(spots: List<LightSpot>, sky: TreeSky, glow: Float) {
    spots.forEach { s ->
        val col = lightColor(s.light.kind)
        val r = s.radius
        if (s.light.provenance == Provenance.CONFIRMED) {
            drawCircle(Brush.radialGradient(listOf(col.copy(alpha = (if (sky.night) 0.55f else 0.45f) * (0.7f + 0.3f * glow)), Color.Transparent), center = s.center, radius = r * 3.4f),
                radius = r * 3.4f, center = s.center, blendMode = if (sky.night) BlendMode.Plus else BlendMode.SrcOver)
            drawCircle(col, radius = r, center = s.center)
            drawCircle(Color.White.copy(alpha = 0.85f), radius = r * 0.38f, center = s.center)
        } else {
            drawCircle(col.copy(alpha = 0.7f), radius = r, center = s.center,
                style = Stroke(width = 1.6f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4f, 4f))))
        }
    }
}

/**
 * Slow motes that carry the tree's mood: a few circling the crown when steady, drifting up when
 * changing, scattered when scattered, rising from the roots when settling back. Few, soft, slow.
 */
private fun DrawScope.drawMotes(m: LifeTreeRenderModel, mood: TreeMood, l: TreeLayout, p: TreeLayout, t: Float, glow: Float, sky: TreeSky, pal: TreePalette) {
    val rnd = Random(m.seed xor 0x40E5L)
    val col = if (sky.night) pal.glow else Color(0xFFFFF6DE)
    val baseA = if (sky.night) 0.75f else 0.55f
    val cc = p.crownCenter; val cr = p.crownRadius
    val n = when (mood) { TreeMood.STABLE -> 9; TreeMood.CHANGING -> 14; TreeMood.FRAGMENTED -> 20; TreeMood.RECOVERING -> 12; TreeMood.FORMING -> 6 }
    repeat(n) { i ->
        val ph = rnd.nextFloat() * 6.28f
        val rr = rnd.nextFloat()
        val (pos, a) = when (mood) {
            TreeMood.STABLE, TreeMood.FORMING -> Offset(cc.x + cos(t * 0.25f + ph) * cr * (0.45f + 0.5f * rr), cc.y + sin(t * 0.25f + ph) * cr * (0.3f + 0.35f * rr)) to 0.6f
            TreeMood.CHANGING -> {
                val f = ((t / 6.28f) * 0.5f + rr) % 1f
                Offset(cc.x + (rnd.nextFloat() - 0.5f) * cr * 1.8f + sin(t + ph) * 6f, cc.y + cr * 0.6f - f * cr * 1.4f) to sin(f * PI.toFloat())
            }
            TreeMood.FRAGMENTED -> Offset(cc.x + (rnd.nextFloat() - 0.5f) * cr * 2.4f + sin(t * 1.3f + ph) * 10f,
                cc.y + (rnd.nextFloat() - 0.5f) * cr * 1.6f + cos(t * 1.1f + ph) * 8f) to (0.35f + 0.65f * abs(sin(t * 0.9f + ph)))
            TreeMood.RECOVERING -> {
                val f = ((t / 6.28f) * 0.35f + rr) % 1f
                Offset(l.base.x + (rnd.nextFloat() - 0.5f) * cr * 0.8f, l.ground - f * (l.ground - cc.y)) to sin(f * PI.toFloat())
            }
        }
        val alpha = (baseA * a * (0.6f + 0.4f * glow)).coerceIn(0f, 1f)
        drawCircle(col.copy(alpha = alpha * 0.35f), radius = 7f, center = pos, blendMode = if (sky.night) BlendMode.Plus else BlendMode.SrcOver)
        drawCircle(col.copy(alpha = alpha), radius = 1.8f, center = pos)
    }
}

// ---------------------------------------------------------------- environment

private fun DrawScope.drawSky(m: LifeTreeRenderModel, sky: TreeSky, hour: Float, t: Float, glow: Float) {
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(listOf(sky.top, sky.bottom), endY = h * 0.78f))
    if (sky.night) {
        val rnd = Random(m.seed)
        val restless = m.atmosphere == Atmosphere.RESTLESS_NIGHT
        repeat(if (restless) 60 else 46) { i ->
            val a = if (restless) (if (i % 2 == 0) glow else 1.3f - glow) else 0.5f + 0.4f * ((i % 5) / 4f)
            val r = if (i % 7 == 0) 2.8f else if (i % 3 == 0) 1.9f else 1.3f
            drawCircle(Color(0xFFF3EBDD).copy(alpha = a.coerceIn(0.15f, 0.95f)), radius = r, center = Offset(rnd.nextFloat() * w, rnd.nextFloat() * h * 0.55f))
        }
        if (restless) {
            drawRect(Brush.verticalGradient(listOf(Color(0x557B5BC4), Color.Transparent), endY = h * 0.6f), alpha = 0.4f + 0.6f * m.atmosphereIntensity)
        } else if (m.roots.known && m.roots.steadiness >= 0.55f) {
            // A calm night: a soft aurora (steady roots, no restless-night pattern).
            val p = Path().apply {
                moveTo(0f, h * 0.22f)
                for (k in 0..24) { val x = w * k / 24f; lineTo(x, h * (0.20f + 0.05f * sin(k * 0.5f + t * 0.3f))) }
                for (k in 24 downTo 0) { val x = w * k / 24f; lineTo(x, h * (0.30f + 0.04f * sin(k * 0.6f + t * 0.3f + 1f))) }
                close()
            }
            drawPath(p, Brush.verticalGradient(listOf(Color(0x0070F5D2), Color(0x5570F5D2), Color(0x00A07CFF)), startY = h * 0.15f, endY = h * 0.36f),
                blendMode = BlendMode.Plus)
        }
        val mx = w * 0.80f; val my = h * 0.13f
        drawCircle(Brush.radialGradient(listOf(Color(0x40F3EBDD), Color.Transparent), center = Offset(mx, my), radius = h * 0.09f), radius = h * 0.09f, center = Offset(mx, my))
        drawCircle(Color(0xFFF3EBDD), radius = h * 0.028f, center = Offset(mx, my))
        drawCircle(sky.top, radius = h * 0.025f, center = Offset(mx + h * 0.012f, my - h * 0.005f))
    } else {
        // The real sun (the replay follows the hour).
        val elev = if (m.sun.hour == hour) m.sun.elevationDeg.toFloat() else (sin(((hour - 6f) / 13f) * PI.toFloat()) * 70f)
        val az = if (m.sun.hour == hour) m.sun.azimuthDeg.toFloat() else 90f + (hour - 6f) / 13f * 180f
        val sx = w * (0.08f + 0.84f * ((az - 90f) / 180f).coerceIn(0f, 1f))
        val sy = h * 0.72f - (elev.coerceAtLeast(-5f) / 90f) * h * 0.62f
        drawCircle(Brush.radialGradient(listOf(Color(0x88FFD7A0), Color(0x22FFC890), Color.Transparent), center = Offset(sx, sy), radius = h * 0.28f), radius = h * 0.28f, center = Offset(sx, sy))
        drawCircle(Color(0xFFFFE2B0), radius = h * 0.036f, center = Offset(sx, sy))
        if (m.atmosphere == Atmosphere.CLEAR || m.atmosphere == Atmosphere.STILL) {
            // Light rays on clear or still days.
            repeat(5) { i ->
                val a = (-0.5f + i * 0.25f) + sin(t * 0.2f) * 0.03f
                val far = Offset(sx + sin(a) * h, sy + cos(a) * h)
                drawLine(Brush.linearGradient(listOf(Color(0x30FFF1D6), Color.Transparent), start = Offset(sx, sy), end = far),
                    Offset(sx, sy), far, strokeWidth = 46f + 18f * (i % 2))
            }
        }
    }
    if (m.atmosphere == Atmosphere.SOFT_CLOUD) {
        listOf(0.2f to 0.16f, 0.66f to 0.10f).forEach { (cx, cy) ->
            listOf(-1f, 0f, 1f).forEach { k ->
                drawCircle(Color.White.copy(alpha = (if (sky.night) 0.08f else 0.30f) * (0.5f + m.atmosphereIntensity)), radius = h * 0.04f,
                    center = Offset(w * cx + k * h * 0.045f, h * cy + abs(k) * h * 0.01f))
            }
        }
    }
}

private fun DrawScope.drawHills(l: TreeLayout, sky: TreeSky) {
    val w = size.width
    listOf(0.84f to 0.12f, 0.92f to 0.20f).forEach { (y0, darken) ->
        val p = Path().apply {
            moveTo(0f, l.ground)
            for (k in 0..20) { val x = w * k / 20f; lineTo(x, l.ground * y0 + sin(k * 0.7f + y0 * 9) * l.ground * 0.025f) }
            lineTo(w, l.ground); close()
        }
        drawPath(p, lerp(sky.bottom, if (sky.night) Color(0xFF02060D) else Color(0xFF6E8F84), 0.35f + darken).copy(alpha = 0.85f))
    }
}

/**
 * The whole tree, always readable: the protagonist even before Riyo has measured much. Drawn as one
 * layer at one alpha (overlaps never bead), with a tapering trunk, clear main limbs and an organic,
 * open canopy of leaf clusters (sky shows through). The measured tree grows brighter over it.
 */
private fun DrawScope.drawPotential(p: TreeLayout, sky: TreeSky, pal: TreePalette, glow: Float) {
    val tint = if (sky.night) lerp(pal.glow, Color(0xFF7FB8B0), 0.35f) else Color(0xFF2A4B47)
    val layerAlpha = if (sky.night) 0.27f + 0.05f * glow else 0.26f
    drawIntoCanvas { it.saveLayer(androidx.compose.ui.geometry.Rect(Offset.Zero, size), androidx.compose.ui.graphics.Paint().apply { alpha = layerAlpha }) }
    drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = 0.30f), Color.Transparent), center = p.crownCenter, radius = p.crownRadius * 1.2f),
        radius = p.crownRadius * 1.2f, center = p.crownCenter)
    // Main limbs read first; twigs stay finer.
    p.limbs.forEach { limb ->
        val path = Path().apply { moveTo(limb.a.x, limb.a.y); quadraticTo(limb.c.x, limb.c.y, limb.b.x, limb.b.y) }
        drawPath(path, tint, style = Stroke(width = (if (limb.depth == 0) 1.25f else 1f) * ((limb.w0 + limb.w1) / 2f).coerceAtLeast(1.4f), cap = StrokeCap.Round))
    }
    val w = p.trunkWidth
    val trunk = Path().apply {
        moveTo(p.base.x - w * 2.0f, p.base.y + 3f)
        quadraticTo(p.base.x - w * 0.8f, p.base.y - w * 0.6f, p.base.x - w * 0.9f, p.base.y - w * 2f)
        quadraticTo((p.base.x + p.top.x) / 2 - w * 0.65f, (p.base.y + p.top.y) / 2, p.top.x - w * 0.4f, p.top.y)
        lineTo(p.top.x + w * 0.4f, p.top.y)
        quadraticTo((p.base.x + p.top.x) / 2 + w * 0.65f, (p.base.y + p.top.y) / 2, p.base.x + w * 0.9f, p.base.y - w * 2f)
        quadraticTo(p.base.x + w * 0.8f, p.base.y - w * 0.6f, p.base.x + w * 2.0f, p.base.y + 3f)
        close()
    }
    drawPath(trunk, tint)
    // Canopy: clusters of leaf shapes around each twig tip, not one cloud.
    val rnd = Random(7)
    val leaf = p.crownRadius * 0.062f
    p.tips.forEach { tip ->
        repeat(6) {
            val c = Offset(tip.b.x + (rnd.nextFloat() - 0.5f) * leaf * 5f, tip.b.y + (rnd.nextFloat() - 0.6f) * leaf * 4f)
            rotate(rnd.nextFloat() * 360f, pivot = c) { drawOval(tint.copy(alpha = 0.75f), topLeft = Offset(c.x - leaf, c.y - leaf * 0.45f), size = Size(leaf * 2f, leaf * 0.9f)) }
        }
    }
    drawIntoCanvas { it.restore() }
}

private fun DrawScope.drawGround(m: LifeTreeRenderModel, l: TreeLayout, sky: TreeSky, pal: TreePalette, glow: Float) {
    val w = size.width; val h = size.height
    val hill = Path().apply {
        moveTo(0f, l.ground + h * 0.02f)
        quadraticTo(w * 0.25f, l.ground - h * 0.015f, w * 0.5f, l.ground - h * 0.01f)
        quadraticTo(w * 0.75f, l.ground - h * 0.015f, w, l.ground + h * 0.02f)
        lineTo(w, h); lineTo(0f, h); close()
    }
    val grass = if (sky.night) Color(0xFF0D2A2A) else Color(0xFF6D9B6B)
    val soilDark = if (sky.night) Color(0xFF071417) else Color(0xFF4E5B3E)
    drawPath(hill, Brush.verticalGradient(listOf(grass, lerp(soilDark, Color(0xFF3B2C1E), 0.3f + 0.5f * m.soil)), startY = l.ground - h * 0.02f, endY = h))
    // Grass blades along the crest (their tips glow at night with the compost: nothing is wasted).
    val rnd = Random(m.seed xor 0x6A55L)
    repeat(70) { i ->
        val x = w * i / 70f + rnd.nextFloat() * 8f
        val y = l.ground + abs(x - w / 2) / (w / 2) * h * 0.022f - h * 0.008f
        val hgt = 10f + rnd.nextFloat() * 18f
        drawLine(grass.copy(alpha = 0.9f), Offset(x, y + 4f), Offset(x + (rnd.nextFloat() - 0.5f) * 8f, y - hgt), strokeWidth = 2f, cap = StrokeCap.Round)
        if (sky.night && m.soil > 0.05f && i % 4 == 0) drawCircle(pal.glow.copy(alpha = (0.25f + 0.5f * m.soil) * glow), radius = 2f, center = Offset(x, y - hgt))
    }
    // The pool at the base: your rest window vs your usual (estimated). Larger = closer to or above usual.
    m.water?.let { water ->
        val r = w * (0.08f + 0.14f * water)
        val c = Offset(l.base.x + w * 0.30f, l.ground + h * 0.035f)
        drawOval(Brush.radialGradient(listOf(Color(0xFF8FF3E0).copy(alpha = if (sky.night) 0.55f else 0.65f), Color(0xFF2E9A98).copy(alpha = 0.35f), Color.Transparent),
            center = c, radius = r), topLeft = Offset(c.x - r, c.y - r * 0.28f), size = Size(r * 2, r * 0.56f))
        if (sky.night) drawOval(pal.glow.copy(alpha = 0.18f * glow), topLeft = Offset(c.x - r * 1.2f, c.y - r * 0.34f), size = Size(r * 2.4f, r * 0.68f), blendMode = BlendMode.Plus)
    }
}

private fun DrawScope.drawRoots(m: LifeTreeRenderModel, l: TreeLayout, sky: TreeSky, pal: TreePalette, glow: Float) {
    val ink = if (sky.night) lerp(pal.glow, Color(0xFF6B5742), 0.35f) else Color(0xFF5B4632)
    val steady = if (m.roots.known) m.roots.steadiness else 0.4f
    l.roots.forEach { pts ->
        val p = Path().apply { moveTo(pts.first().x, pts.first().y); for (k in 1 until pts.size) { val a = pts[k - 1]; val b = pts[k]; quadraticTo(a.x, a.y, (a.x + b.x) / 2, (a.y + b.y) / 2) } }
        val wdt = 5f + 6f * m.growth
        if (sky.night && m.roots.known) drawPath(p, pal.glow.copy(alpha = 0.10f + 0.22f * steady * glow), style = Stroke(width = wdt * 3f, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
        drawPath(p, ink.copy(alpha = if (m.roots.known) 0.9f else 0.55f), style = Stroke(width = wdt * 0.6f, cap = StrokeCap.Round))
        val head = Path().apply { moveTo(pts[0].x, pts[0].y); quadraticTo(pts[1].x, pts[1].y, pts[3].x, pts[3].y) }
        drawPath(head, ink.copy(alpha = if (m.roots.known) 0.95f else 0.6f), style = Stroke(width = wdt * 1.35f, cap = StrokeCap.Round))
    }
}

private fun DrawScope.drawShadow(m: LifeTreeRenderModel, l: TreeLayout, hour: Float) {
    val elev = m.sun.elevationDeg.toFloat()
    if (m.sun.hour != hour || elev <= 2f) return
    val len = ((l.base.y - l.crownCenter.y) / tan(elev * PI.toFloat() / 180f)).coerceAtMost(size.width * 0.6f)
    val dir = if (m.sun.azimuthDeg < 180) -1f else 1f
    drawOval(Color.Black.copy(alpha = 0.12f), topLeft = Offset(l.base.x + (if (dir > 0) 0f else -len), l.ground - 6f), size = Size(len, 14f))
}

// ---------------------------------------------------------------- the tree

private fun DrawScope.drawTrunk(m: LifeTreeRenderModel, l: TreeLayout, sky: TreeSky) {
    val bark = if (sky.night) Color(0xFF3A3530) else Color(0xFF6E5440)
    val w = l.trunkWidth
    // A flared base, a gently twisting trunk: lean comes from your rhythm (trunk state).
    val p = Path().apply {
        moveTo(l.base.x - w * 2.2f, l.base.y + 4f)
        quadraticTo(l.base.x - w * 0.9f, l.base.y - w * 0.6f, l.base.x - w, l.base.y - w * 2f)
        quadraticTo((l.base.x + l.top.x) / 2 - w * 0.75f, (l.base.y + l.top.y) / 2, l.top.x - w * 0.42f, l.top.y)
        lineTo(l.top.x + w * 0.42f, l.top.y)
        quadraticTo((l.base.x + l.top.x) / 2 + w * 0.75f, (l.base.y + l.top.y) / 2, l.base.x + w, l.base.y - w * 2f)
        quadraticTo(l.base.x + w * 0.9f, l.base.y - w * 0.6f, l.base.x + w * 2.2f, l.base.y + 4f)
        close()
    }
    drawPath(p, Brush.horizontalGradient(listOf(lerp(bark, Color.Black, 0.35f), bark, lerp(bark, Color.White, 0.18f), lerp(bark, Color.Black, 0.2f)),
        startX = l.base.x - w * 1.4f, endX = l.base.x + w * 1.4f), alpha = if (m.trunk.known) 1f else 0.85f)
    // A soft rim of light down one side gives the trunk its roundness.
    val rim = Path().apply {
        moveTo(l.base.x + w * 0.55f, l.base.y - w * 1.6f)
        quadraticTo((l.base.x + l.top.x) / 2 + w * 0.45f, (l.base.y + l.top.y) / 2, l.top.x + w * 0.22f, l.top.y + 4f)
    }
    drawPath(rim, lerp(bark, Color.White, if (sky.night) 0.25f else 0.4f).copy(alpha = 0.5f), style = Stroke(width = (w * 0.18f).coerceAtLeast(1.5f), cap = StrokeCap.Round))
    // Bark grain: more lines when days have been more fragmented (trunk texture).
    val lines = 2 + (m.trunk.texture * 7).toInt()
    repeat(lines) { i ->
        val t0 = 0.12f + i * (0.8f / lines)
        val a = Offset(l.base.x + (l.top.x - l.base.x) * t0 + (if (i % 2 == 0) -w * 0.3f else w * 0.25f), l.base.y + (l.top.y - l.base.y) * t0)
        drawLine(lerp(bark, Color.Black, 0.45f).copy(alpha = 0.45f), a, Offset(a.x + w * 0.15f, a.y - 22f), strokeWidth = 2f, cap = StrokeCap.Round)
    }
}

private fun DrawScope.drawLimb(limb: Limb, color: Color) {
    val p = Path().apply { moveTo(limb.a.x, limb.a.y); quadraticTo(limb.c.x, limb.c.y, limb.b.x, limb.b.y) }
    drawPath(p, color, style = Stroke(width = ((limb.w0 + limb.w1) / 2f).coerceAtLeast(1.2f), cap = StrokeCap.Round))
}

private fun DrawScope.drawLimbs(l: TreeLayout, sky: TreeSky) {
    val bark = if (sky.night) Color(0xFF3A3530) else Color(0xFF6E5440)
    l.limbs.sortedBy { it.depth }.forEach { limb ->
        if (limb.known) drawLimb(limb, bark)
        else drawPath(Path().apply { moveTo(limb.a.x, limb.a.y); quadraticTo(limb.c.x, limb.c.y, limb.b.x, limb.b.y) }, bark.copy(alpha = 0.45f),
            style = Stroke(width = 2.5f, cap = StrokeCap.Round, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 9f))))
    }
}

/** The crown: as full as the days Riyo has measured (density), in the season's colours. */
private fun DrawScope.drawFoliage(m: LifeTreeRenderModel, l: TreeLayout, pal: TreePalette, sky: TreeSky, back: Boolean, glow: Float) {
    if (l.tips.isEmpty()) return
    val density = (l.leaves.size / 28f).coerceIn(0.2f, 1f) * (0.45f + 0.55f * m.growth)
    val rnd = Random(m.seed xor (if (back) 0xBACCL else 0xF407L))
    val r0 = l.crownRadius * 0.16f
    l.tips.forEach { tip ->
        val knownA = if (tip.known) 1f else 0.25f
        if (!tip.known) { repeat(if (back) 0 else 5) { val c = Offset(tip.b.x + (rnd.nextFloat() - 0.5f) * r0 * 2.2f, tip.b.y + (rnd.nextFloat() - 0.5f) * r0 * 1.8f); drawCircle(pal.light.copy(alpha = 0.35f), radius = 2.2f, center = c) }; return@forEach }
        if (back) {
            // The crown's body: soft, overlapping masses in the season's deep colour.
            repeat(2) {
                val c = Offset(tip.b.x + (rnd.nextFloat() - 0.5f) * r0 * 1.4f, tip.b.y + (rnd.nextFloat() - 0.5f) * r0 * 1.2f)
                drawCircle(Brush.radialGradient(listOf(pal.mid.copy(alpha = 0.55f * knownA * density), pal.deep.copy(alpha = 0.0f)), center = c, radius = r0 * 1.5f),
                    radius = r0 * 1.5f, center = c)
            }
        }
        val n = ((if (back) 5 else 7) + density * (if (back) 6 else 9)).toInt()
        repeat(n) {
            val c = Offset(tip.b.x + (rnd.nextFloat() - 0.5f) * r0 * 2.6f, tip.b.y + (rnd.nextFloat() - 0.55f) * r0 * 2.2f)
            val len = r0 * (0.38f + 0.22f * rnd.nextFloat()); val wid = len * 0.48f
            val col = if (back) lerp(pal.deep, pal.mid, rnd.nextFloat() * 0.5f) else lerp(pal.mid, pal.light, 0.3f + rnd.nextFloat() * 0.7f)
            rotate(rnd.nextFloat() * 360f, pivot = c) {
                drawOval(col.copy(alpha = (if (back) 0.9f else 0.85f) * knownA), topLeft = Offset(c.x - len / 2, c.y - wid / 2), size = Size(len, wid))
            }
            if (!back && rnd.nextFloat() < 0.18f) drawCircle(pal.highlight.copy(alpha = 0.35f * knownA), radius = wid * 0.35f, center = c)
        }
        if (sky.night && !back && tip.known) drawCircle(Brush.radialGradient(listOf(pal.glow.copy(alpha = 0.09f * glow * density), Color.Transparent), center = tip.b, radius = r0 * 1.8f), radius = r0 * 1.8f, center = tip.b, blendMode = BlendMode.Plus)
    }
}

private fun leafGlow(type: LeafType?, pal: TreePalette): Color = when (type) {
    LeafType.FOCUSED -> Color(0xFF5FD3E8)
    LeafType.ACTIVE -> Color(0xFFFFD36E)
    LeafType.CONNECTED -> Color(0xFFFF9DB5)
    LeafType.DIGITALLY_FULL -> Color(0xFFA99BFF)
    LeafType.FRAGMENTED -> Color(0xFFE8C27A)
    LeafType.RECOVERY -> Color(0xFF8FF0C8)
    LeafType.STABLE -> pal.light
    LeafType.MIXED -> Color(0xFFCFE7B0)
    null -> Color.White.copy(alpha = 0.35f)
}

/** Each day hangs as a glowing strand; its leaf's colour and shape follow the day, its veins the day's rhythm. */
private fun DrawScope.drawStrands(l: TreeLayout, pal: TreePalette, sky: TreeSky, highlight: Set<LocalDate>?, glow: Float) {
    l.strands.forEach { s ->
        val g = s.leaf
        val dim = highlight != null && g.day !in highlight
        val col = leafGlow(g.type, pal)
        val a = (if (dim) 0.22f else 1f) * (if (g.type == null) 0.4f else 1f)
        val strand = Path().apply { moveTo(s.anchor.x, s.anchor.y); quadraticTo(s.ctrl.x, s.ctrl.y, g.center.x, g.center.y - g.size * 0.6f) }
        drawPath(strand, col.copy(alpha = (if (sky.night) 0.55f else 0.45f) * a), style = Stroke(width = 1.6f, cap = StrokeCap.Round))
        if (sky.night) drawPath(strand, col.copy(alpha = 0.18f * a * glow), style = Stroke(width = 5f, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
        val haloA = (if (sky.night) 0.30f else 0.22f) * a * (0.6f + 0.4f * glow)
        drawCircle(Brush.radialGradient(listOf(col.copy(alpha = haloA), Color.Transparent), center = g.center, radius = g.size * 1.7f),
            radius = g.size * 1.7f, center = g.center, blendMode = if (sky.night) BlendMode.Plus else BlendMode.SrcOver)
        drawLeafShape(g, col.copy(alpha = 0.95f * a), lerp(col, Color.White, 0.55f).copy(alpha = 0.9f * a), withVeins = !dim)
    }
}

private fun DrawScope.drawLeafShape(g: LeafGeo, fill: Color, vein: Color, withVeins: Boolean) {
    val s = g.size
    rotate(g.angleDeg, pivot = g.center) {
        val (len, wid) = when (g.type) {
            LeafType.FOCUSED -> s * 1.6f to s * 0.55f
            LeafType.ACTIVE, LeafType.RECOVERY -> s * 1.05f to s * 0.85f
            LeafType.DIGITALLY_FULL -> s * 1.3f to s * 1.0f
            else -> s * 1.3f to s * 0.7f
        }
        val path = Path().apply {
            moveTo(g.center.x - len / 2, g.center.y)
            if (g.type == LeafType.FRAGMENTED) {
                for (k in 0..6) { val x = g.center.x - len / 2 + len * k / 6f; lineTo(x, g.center.y - wid / 2 * sin(PI.toFloat() * k / 6f) - (if (k % 2 == 0) 2f else -1f)) }
                for (k in 6 downTo 0) { val x = g.center.x - len / 2 + len * k / 6f; lineTo(x, g.center.y + wid / 2 * sin(PI.toFloat() * k / 6f) + (if (k % 2 == 0) 2f else -1f)) }
            } else {
                quadraticTo(g.center.x, g.center.y - wid, g.center.x + len / 2, g.center.y)
                quadraticTo(g.center.x, g.center.y + wid, g.center.x - len / 2, g.center.y)
            }
            close()
        }
        drawPath(path, fill)
        if (g.type == LeafType.CONNECTED) drawCircle(fill, radius = wid * 0.35f, center = Offset(g.center.x - len * 0.2f, g.center.y - wid * 0.15f))
        if (withVeins && g.veins.isNotEmpty()) {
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

private fun DrawScope.drawBudsAndBlossoms(l: TreeLayout, pal: TreePalette, glow: Float) {
    l.branches.forEach { b ->
        if (b.bud) {
            drawCircle(Brush.radialGradient(listOf(pal.glow.copy(alpha = 0.4f * glow), Color.Transparent), center = b.end, radius = 22f), radius = 22f, center = b.end, blendMode = BlendMode.Plus)
            drawOval(pal.light, topLeft = Offset(b.end.x - 6f, b.end.y - 14f), size = Size(12f, 18f))
        }
        if (b.blossom) {
            // A recognition that's established blooms at its branch.
            val petal = if (b.domain == Domain.REST) Color(0xFFEDE6FF) else pal.blossom
            drawCircle(Brush.radialGradient(listOf(petal.copy(alpha = 0.45f * glow), Color.Transparent), center = b.end, radius = 28f), radius = 28f, center = b.end, blendMode = BlendMode.Plus)
            repeat(5) { k ->
                val a = k * 72f * PI.toFloat() / 180f
                drawCircle(petal, radius = 7f, center = Offset(b.end.x + cos(a) * 8f, b.end.y + sin(a) * 8f))
            }
            drawCircle(Color(0xFFFFC46B), radius = 4.5f, center = b.end)
        }
    }
}

/** Fragmented days fall and become compost; at night it glows a little: nothing is wasted. */
private fun DrawScope.drawCompost(l: TreeLayout, pal: TreePalette, sky: TreeSky, glow: Float) {
    l.fallen.forEach { g ->
        val col = lerp(leafGlow(g.type, pal), Color(0xFF8A6A45), 0.55f)
        if (sky.night) drawCircle(Brush.radialGradient(listOf(pal.glow.copy(alpha = 0.22f * glow), Color.Transparent), center = g.center, radius = g.size * 1.8f), radius = g.size * 1.8f, center = g.center, blendMode = BlendMode.Plus)
        drawLeafShape(g, col.copy(alpha = 0.85f), col, withVeins = false)
    }
}

private fun DrawScope.drawSeedling(l: TreeLayout, pal: TreePalette, sky: TreeSky, glow: Float) {
    val c = Offset(l.base.x, l.ground - 6f)
    drawCircle(pal.glow.copy(alpha = (if (sky.night) 0.35f else 0.2f) * glow), radius = 46f, center = c, blendMode = if (sky.night) BlendMode.Plus else BlendMode.SrcOver)
    drawLine(pal.mid, Offset(c.x, c.y + 4f), Offset(c.x, c.y - 34f), strokeWidth = 4f, cap = StrokeCap.Round)
    rotate(-30f, pivot = Offset(c.x, c.y - 30f)) { drawOval(pal.light, topLeft = Offset(c.x, c.y - 38f), size = Size(26f, 12f)) }
    rotate(30f, pivot = Offset(c.x, c.y - 26f)) { drawOval(pal.mid, topLeft = Offset(c.x - 24f, c.y - 32f), size = Size(24f, 11f)) }
}

private fun DrawScope.drawAtmosphere(m: LifeTreeRenderModel, sky: TreeSky, glow: Float, replay: Float) {
    val w = size.width; val h = size.height
    val mist = (if (m.atmosphere == Atmosphere.MIST) 0.14f + 0.22f * m.atmosphereIntensity else 0f) + replay * 0.12f
    if (mist > 0f) {
        listOf(0.42f, 0.58f, 0.70f).forEach { y ->
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.White.copy(alpha = mist * (0.6f + 0.4f * glow) * (if (sky.night) 0.5f else 1f)), Color.Transparent),
                startY = h * y - 40f, endY = h * y + 40f), topLeft = Offset(0f, h * y - 40f), size = Size(w, 80f))
        }
    }
    if (m.atmosphere == Atmosphere.WIND) {
        repeat(4) { i ->
            val y = h * (0.22f + 0.1f * i)
            val x = (w * (0.08f + 0.27f * i) + glow * 60f) % w
            drawLine(Color.White.copy(alpha = 0.3f * m.atmosphereIntensity), Offset(x, y), Offset(x + w * 0.14f, y - 5f), strokeWidth = 2.2f, cap = StrokeCap.Round)
        }
    }
}

/** Fireflies at dusk and night: one for every ten minutes a day returned to life above your usual. */
private fun DrawScope.drawFireflies(m: LifeTreeRenderModel, l: TreeLayout, t: Float, glow: Float, sky: TreeSky) {
    if (m.fireflies <= 0) return
    val rnd = Random(m.seed xor 0xF1L)
    repeat(m.fireflies) { i ->
        val bx = l.base.x + (rnd.nextFloat() - 0.5f) * size.width * 0.9f
        val by = l.crownCenter.y + rnd.nextFloat() * (l.ground - l.crownCenter.y)
        val p = Offset(bx + sin(t + i) * 14f, by + cos(t * 0.7f + i) * 10f)
        val a = if (i % 2 == 0) glow else 1.3f - glow
        drawCircle(Color(0xFFFFF2A8).copy(alpha = 0.3f * a), radius = 12f, center = p, blendMode = if (sky.night) BlendMode.Plus else BlendMode.SrcOver)
        drawCircle(Color(0xFFFFF7C8).copy(alpha = a.coerceIn(0.3f, 1f)), radius = 2.8f, center = p)
    }
}
