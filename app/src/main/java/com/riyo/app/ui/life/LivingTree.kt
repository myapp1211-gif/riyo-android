package com.riyo.app.ui.life

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.riyo.app.domain.life.Crystal
import com.riyo.app.domain.life.CrystalHue
import com.riyo.app.domain.life.Domain
import com.riyo.app.domain.life.LeafCluster
import com.riyo.app.domain.life.LeafState
import com.riyo.app.domain.life.Provenance
import com.riyo.app.domain.life.TreeMood
import com.riyo.app.domain.life.TreePart
import com.riyo.app.domain.life.TrioScene
import com.riyo.app.ui.design.reducedMotion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/*
 * TRIO — THE LIVING TREE. An original, bioluminescent life tree in a night landscape: Riyo's visual
 * memory of the user's life. Everything that carries meaning comes from [TrioScene] (real data);
 * the landscape is atmosphere only. No score, no level, no reward: states are colours, not grades.
 *
 * Performance: all geometry (trunk, limbs, roots, every leaf path, landscape) is built once per size
 * and scene in drawWithCache. A frame only reads two animated floats and draws cached paths with
 * small offsets; nothing recomposes while it breathes. Animation stops with the screen, and is
 * still when animations are off.
 */

// ---------------------------------------------------------------- palette (original Riyo night)

internal object Night {
    val skyTop = Color(0xFF070B24); val skyMid = Color(0xFF1A1B57); val skyLow = Color(0xFF3A2A72); val horizon = Color(0xFF5B3A8A)
    val deep = Color(0xFF061218)
    val cyan = Color(0xFF3FE8FF); val teal = Color(0xFF3FE0C8); val violet = Color(0xFF9B7BFF); val magenta = Color(0xFFFF6CC4); val gold = Color(0xFFFFD45C)
    val bark = Color(0xFF1D1520); val barkMid = Color(0xFF33232C); val barkHi = Color(0xFF5E3C3A)
}

fun leafColor(s: LeafState): Color = when (s) {
    LeafState.NORMAL -> Color(0xFF3EE6A8)
    LeafState.IMPORTANT -> Color(0xFFFFD45C)
    LeafState.HIGH_ATTENTION -> Color(0xFFFF6CC4)
    LeafState.CALM -> Color(0xFF4FD8FF)
    LeafState.LOW_ACTIVITY -> Color(0xFF6F86A8)
}

fun crystalColor(h: CrystalHue): Color = when (h) {
    CrystalHue.CYAN -> Color(0xFF31E8FF); CrystalHue.BLUE -> Color(0xFF5B9FFF); CrystalHue.GOLD -> Color(0xFFFFD45C); CrystalHue.PINK -> Color(0xFFFF72C6)
}

// ---------------------------------------------------------------- geometry (built once)

/** Domains on the limbs, left to right: each life area grows on its own limb. */
private val LIMB_ORDER = listOf(Domain.REST, Domain.RELATIONSHIPS, Domain.LEARNING, Domain.WORK, Domain.CREATION, Domain.BODY, Domain.PERSONAL, Domain.DIGITAL)

class TreeArt internal constructor(
    val w: Float, val h: Float,
    val ground: Float, val base: Offset, val trunkTop: Offset, val trunkWidth: Float,
    val crown: Offset, val crownRx: Float, val crownRy: Float,
    val trunk: Path, val energy: List<Path>, val bark: Path,
    val limbs: List<Pair<Path, Float>>, val limbEnergy: Path,
    val tips: List<Pair<Offset, Int>>,
    val foliage: List<Pair<Path, Color>>,
    val clusters: List<ClusterArt>,
    val crystals: List<CrystalArt>,
    val roots: List<Pair<Path, Float>>, val rootTrails: List<List<Offset>>,
    val stars: List<Triple<Offset, Float, Float>>,
    val ridges: List<Pair<Path, Color>>, val pillars: List<Path>, val falls: List<Pair<Offset, Float>>,
    val plants: List<Triple<Offset, Color, Float>>,
    val pond: Offset, val pondRx: Float, val pondRy: Float,
    val motes: List<Triple<Offset, Color, Float>>,
    val crownGlows: List<Triple<Offset, Color, Float>> = emptyList(),
)

class ClusterArt(val cluster: LeafCluster, val anchor: Offset, val radius: Float, val leaves: Path, val veins: Path, val color: Color, val phase: Float)
class CrystalArt(val crystal: Crystal, val anchor: Offset, val center: Offset, val size: Float, val gem: Path, val color: Color, val phase: Float)

private fun leafPath(p: Path, c: Offset, angle: Float, len: Float, wid: Float) {
    val dx = cos(angle); val dy = sin(angle)
    val a = Offset(c.x - dx * len / 2, c.y - dy * len / 2); val b = Offset(c.x + dx * len / 2, c.y + dy * len / 2)
    val px = -dy * wid; val py = dx * wid
    p.moveTo(a.x, a.y); p.quadraticTo(c.x + px, c.y + py, b.x, b.y); p.quadraticTo(c.x - px, c.y - py, a.x, a.y); p.close()
}

private fun inCrown(o: Offset, c: Offset, rx: Float, ry: Float) = ((o.x - c.x) / rx).let { it * it } + ((o.y - c.y) / ry).let { it * it } <= 1f

fun buildTree(scene: TrioScene, w: Float, h: Float, seed: Long): TreeArt {
    val rnd = Random(seed)
    val ground = h * 0.655f
    val base = Offset(w * 0.5f, ground)
    val trunkTop = Offset(w * 0.51f, h * 0.425f)
    val tw = w * 0.095f
    val crown = Offset(w * 0.5f, h * 0.305f); val crx = w * 0.46f; val cry = h * 0.15f

    // Trunk: wide flared base, a gentle twist, narrowing into the crown.
    val trunk = Path().apply {
        moveTo(base.x - tw * 1.55f, ground + 6f)
        cubicTo(base.x - tw * 0.85f, ground - h * 0.03f, base.x - tw * 0.95f, ground - h * 0.10f, base.x - tw * 0.45f, ground - h * 0.16f)
        cubicTo(base.x - tw * 0.05f, ground - h * 0.20f, trunkTop.x - tw * 0.55f, trunkTop.y + h * 0.05f, trunkTop.x - tw * 0.35f, trunkTop.y)
        lineTo(trunkTop.x + tw * 0.35f, trunkTop.y)
        cubicTo(trunkTop.x + tw * 0.65f, trunkTop.y + h * 0.06f, base.x + tw * 0.15f, ground - h * 0.17f, base.x + tw * 0.55f, ground - h * 0.10f)
        cubicTo(base.x + tw * 0.85f, ground - h * 0.05f, base.x + tw * 0.95f, ground - h * 0.02f, base.x + tw * 1.6f, ground + 6f)
        close()
    }
    val energy = (0 until 5).map { k ->
        val off = (k - 2) * tw * 0.2f
        Path().apply {
            moveTo(base.x + off * 1.6f, ground)
            cubicTo(base.x + off - tw * 0.3f, ground - h * 0.09f, base.x + off + tw * 0.35f, ground - h * 0.17f, trunkTop.x + off * 0.6f, trunkTop.y + h * 0.01f)
        }
    }
    val bark = Path().apply {
        repeat(9) { i ->
            val x = base.x + (i - 4) * tw * 0.17f
            moveTo(x, ground - 4f)
            cubicTo(x - tw * 0.2f, ground - h * 0.08f, x + tw * 0.2f, ground - h * 0.15f, trunkTop.x + (i - 4) * tw * 0.07f, trunkTop.y + h * 0.02f)
        }
    }

    // Limbs: eight life areas fanning up and out, branching finer four times, held inside the crown.
    val limbs = ArrayList<Pair<Path, Float>>(); val tips = ArrayList<Pair<Offset, Int>>()
    val limbEnergy = Path()
    val angles = listOf(-62f, -44f, -27f, -10f, 8f, 25f, 42f, 60f)
    fun grow(a: Offset, angle: Float, len: Float, width: Float, depth: Int, limb: Int, r: Random) {
        val rad = angle * PI.toFloat() / 180f
        var b = Offset(a.x + sin(rad) * len, a.y - cos(rad) * len)
        // Keep the crown's dome: a twig that would leave it is drawn back in.
        if (!inCrown(b, crown, crx * 1.04f, cry * 1.08f)) b = Offset(a.x + (b.x - a.x) * 0.6f, a.y + (b.y - a.y) * 0.6f)
        val bend = (r.nextFloat() - 0.5f) * len * 0.3f
        val c = Offset((a.x + b.x) / 2 + cos(rad) * bend, (a.y + b.y) / 2 + sin(rad) * bend - len * 0.06f)
        limbs += Path().apply { moveTo(a.x, a.y); quadraticTo(c.x, c.y, b.x, b.y) } to width
        if (depth <= 1) limbEnergy.apply { moveTo(a.x, a.y); quadraticTo(c.x, c.y, b.x, b.y) }
        if (depth >= 4) { tips += b to limb; return }
        val n = if (depth == 0) 3 else 2
        repeat(n) { k ->
            val spread = (if (n == 3) (k - 1) * 24f else (k - 0.5f) * 38f) + (r.nextFloat() - 0.5f) * 12f
            grow(b, angle * 0.9f + spread, len * (0.66f + r.nextFloat() * 0.1f), width * 0.56f, depth + 1, limb, Random(r.nextLong()))
        }
    }
    angles.forEachIndexed { i, ang ->
        val start = Offset(trunkTop.x + (i - 3.5f) * tw * 0.07f, trunkTop.y + abs(i - 3.5f) * h * 0.006f)
        val len = h * (0.085f + 0.018f * (1f - abs(i - 3.5f) / 3.5f))
        grow(start, ang, len, tw * 0.30f, 0, i, Random(seed + i * 7919L))
    }

    // Foliage: the tree's own luminous body (not data). Dense in the middle, open at the edge, sky through.
    val foliageColors = listOf(Color(0xFF1FA89A), Color(0xFF2BB8D8), Color(0xFF5B48C8), Color(0xFF2E5FBF), Color(0xFF168A6E), Color(0xFFA54295))
    val foliagePaths = foliageColors.map { Path() }
    val fr = Random(seed xor 0xF011AL)
    fun pickColor() = if (fr.nextFloat() < 0.06f) 5 else fr.nextInt(5)
    tips.forEach { (t, _) ->
        repeat(4) {
            val c = Offset(t.x + (fr.nextFloat() - 0.5f) * w * 0.05f, t.y + (fr.nextFloat() - 0.5f) * h * 0.025f)
            leafPath(foliagePaths[pickColor()], c, fr.nextFloat() * 6.28f, w * (0.020f + fr.nextFloat() * 0.012f), w * 0.0075f)
        }
    }
    var placed = 0
    while (placed < 820) {
        val rr0 = kotlin.math.sqrt(fr.nextFloat()) ; val th = fr.nextFloat() * 6.28f
        val c = Offset(crown.x + cos(th) * crx * rr0, crown.y + sin(th) * cry * rr0 * (if (sin(th) > 0) 0.85f else 1f))
        leafPath(foliagePaths[pickColor()], c, fr.nextFloat() * 6.28f, w * (0.02f + fr.nextFloat() * 0.016f), w * 0.0075f)
        placed++
    }
    val crownGlows = (0 until 9).map {
        val th = fr.nextFloat() * 6.28f; val rr0 = fr.nextFloat() * 0.7f
        Triple(Offset(crown.x + cos(th) * crx * rr0, crown.y + sin(th) * cry * rr0), listOf(Night.teal, Night.cyan, Night.violet)[it % 3], crx * (0.22f + fr.nextFloat() * 0.18f))
    }

    // Leaf clusters (data): periods spread around the crown, oldest at one side, the current one brightest.
    val ordered = tips.sortedBy { kotlin.math.atan2(it.first.x - crown.x, crown.y + cry - it.first.y) }
    val clusters = scene.clusters.mapIndexed { i, cl ->
        val n = scene.clusters.size
        val pick = if (n == 1) crown + Offset(0f, -cry * 0.25f)
            else { val r0 = kotlin.math.sqrt((i + 0.5f) / n) * 0.84f; val th = i * 2.39996f; Offset(crown.x + cos(th) * crx * r0, crown.y + sin(th) * cry * r0) }
        val cr = Random(cl.key.hashCode().toLong())
        // Pull a little inward so a cluster sits in the canopy, not on its edge.
        val anchor = Offset(pick.x + (crown.x - pick.x) * 0.12f + (cr.nextFloat() - 0.5f) * w * 0.02f, pick.y + (crown.y - pick.y) * 0.12f)
        val big = if (n == 1) 2.2f else if (n <= 8) 1.4f else 1f
        val radius = w * 0.03f * cl.size * big
        val leaves = Path(); val veins = Path()
        val count = (9 + 10 * cl.size * big).toInt()
        repeat(count) {
            val a = cr.nextFloat() * 6.28f; val d = kotlin.math.sqrt(cr.nextFloat()) * radius
            val c = Offset(anchor.x + cos(a) * d, anchor.y + sin(a) * d * 0.8f)
            val ang = a + (cr.nextFloat() - 0.5f) * 0.8f
            val len = w * (0.02f + 0.011f * cl.size) * (0.8f + cr.nextFloat() * 0.4f) * (if (big > 1f) 1.15f else 1f)
            leafPath(leaves, c, ang, len, len * 0.38f)
            veins.moveTo(c.x - cos(ang) * len * 0.35f, c.y - sin(ang) * len * 0.35f); veins.lineTo(c.x + cos(ang) * len * 0.35f, c.y + sin(ang) * len * 0.35f)
        }
        ClusterArt(cl, anchor, radius, leaves, veins, leafColor(cl.state), cr.nextFloat() * 6.28f)
    }

    // Crystals: hanging under the crown's lower middle, spaced across it, one per key moment.
    val under = tips.filter { abs(it.first.x - crown.x) < crx * 0.62f && it.first.y > crown.y + cry * 0.15f }.sortedBy { it.first.x }
    val crystals = scene.crystals.mapIndexed { i, c ->
        val n = scene.crystals.size
        val t = if (under.isEmpty()) Offset(crown.x + (i - n / 2f) * w * 0.08f, crown.y + cry * 0.8f)
            else under[((i + 0.5f) * under.size / n).toInt().coerceIn(0, under.size - 1)].first
        val anchor = Offset(t.x, t.y)
        val drop = h * (0.035f + 0.10f * Random(c.id.hashCode().toLong() * 7919L).nextFloat())
        val s = w * 0.019f
        val center = Offset(anchor.x, anchor.y + drop)
        val gem = Path().apply {
            moveTo(center.x, center.y - s * 1.5f); lineTo(center.x + s * 0.62f, center.y - s * 0.45f); lineTo(center.x + s * 0.55f, center.y + s * 0.7f)
            lineTo(center.x, center.y + s * 1.9f); lineTo(center.x - s * 0.55f, center.y + s * 0.7f); lineTo(center.x - s * 0.62f, center.y - s * 0.45f); close()
        }
        CrystalArt(c, anchor, center, s, gem, crystalColor(c.hue), i * 1.3f)
    }

    // Roots: arching out along the ground, then down, with finer side roots; light travels along a few.
    val rr = Random(seed xor 0x2007L)
    val roots = ArrayList<Pair<Path, Float>>(); val trails = ArrayList<List<Offset>>()
    fun cubicPts(a: Offset, b: Offset, c: Offset, d: Offset, n: Int) = (0..n).map { k ->
        val t = k / n.toFloat(); val u = 1 - t
        Offset(u * u * u * a.x + 3 * u * u * t * b.x + 3 * u * t * t * c.x + t * t * t * d.x, u * u * u * a.y + 3 * u * u * t * b.y + 3 * u * t * t * c.y + t * t * t * d.y)
    }
    val spreads = listOf(-1f, -0.78f, -0.55f, -0.33f, -0.12f, 0.12f, 0.33f, 0.55f, 0.78f, 1f)
    spreads.forEachIndexed { i, dir ->
        val start = Offset(base.x + dir * tw * 1.1f, ground - 3f)
        val reach = w * (0.16f + 0.30f * abs(dir)) * (0.85f + rr.nextFloat() * 0.3f)
        val end = Offset(base.x + dir * reach, ground + h * (0.13f - 0.07f * abs(dir) + rr.nextFloat() * 0.03f))
        val c1 = Offset(start.x + dir * w * 0.12f, ground + h * 0.004f)
        val c2 = Offset(end.x - dir * w * 0.05f, end.y - h * 0.05f)
        val pts = cubicPts(start, c1, c2, end, 24)
        roots += Path().apply { moveTo(start.x, start.y); cubicTo(c1.x, c1.y, c2.x, c2.y, end.x, end.y) } to (if (abs(dir) < 0.5f) 7f else 5f)
        listOf(0.4f, 0.68f).forEach { f ->
            val m = pts[(f * 24).toInt()]
            val tip = Offset(m.x + dir * w * (0.04f + rr.nextFloat() * 0.05f), m.y + h * (0.03f + rr.nextFloat() * 0.03f))
            roots += Path().apply { moveTo(m.x, m.y); quadraticTo(m.x + dir * w * 0.01f, tip.y - h * 0.012f, tip.x, tip.y) } to 2.2f
        }
        if (i % 3 == 1) trails += pts
    }

    // Atmosphere (no meaning): stars, layered ridges with distant glowing life, glowing plants.
    val sr = Random(42)
    val stars = (0 until 90).map { Triple(Offset(sr.nextFloat() * w, sr.nextFloat() * h * 0.5f), 0.6f + sr.nextFloat() * 1.8f, sr.nextFloat() * 6.28f) }
    fun ridge(y0: Float, amp: Float, k: Float, col: Color) = Path().apply {
        moveTo(0f, h); lineTo(0f, y0)
        for (i in 0..40) { val x = w * i / 40f; lineTo(x, y0 - amp * (0.55f + 0.45f * sin(i * k + y0)) - amp * 0.4f * abs(sin(i * 0.37f * k))) }
        lineTo(w, h); close()
    } to col
    val ridges = listOf(ridge(h * 0.50f, h * 0.06f, 0.55f, Color(0xFF2A2468)), ridge(h * 0.56f, h * 0.05f, 0.8f, Color(0xFF181A4A)), ridge(h * 0.61f, h * 0.035f, 1.1f, Color(0xFF0D1B30)))
    val falls = listOf(Offset(w * 0.12f, h * 0.47f) to h * 0.09f, Offset(w * 0.88f, h * 0.49f) to h * 0.08f)
    val pr = Random(7)
    val plants = (0 until 60).map {
        val x = pr.nextFloat() * w
        val y = if (it < 16) h * (0.555f + pr.nextFloat() * 0.05f) else ground + h * 0.01f + pr.nextFloat() * h * 0.14f
        Triple(Offset(x, y), listOf(Night.cyan, Night.magenta, Night.violet, Night.teal)[pr.nextInt(4)], if (it < 16) 0.8f + pr.nextFloat() else 1.2f + pr.nextFloat() * 2.4f)
    }
    val mr = Random(seed xor 0x40E5L)
    val count = when (scene.mood) { TreeMood.STABLE -> 26; TreeMood.CHANGING -> 34; TreeMood.FRAGMENTED -> 42; TreeMood.RECOVERING -> 30; TreeMood.FORMING -> 20 }
    val motes = (0 until count).map {
        Triple(Offset(mr.nextFloat() * w, h * 0.08f + mr.nextFloat() * h * 0.62f), listOf(Night.cyan, Night.magenta, Night.gold, Night.teal)[mr.nextInt(4)], mr.nextFloat())
    }
    return TreeArt(w, h, ground, base, trunkTop, tw, crown, crx, cry, trunk, energy, bark, limbs, limbEnergy, tips,
        foliagePaths.zip(foliageColors), clusters, crystals, roots, trails, stars, ridges, emptyList(), falls, plants,
        Offset(w * 0.77f, ground + h * 0.085f), w * 0.16f, h * 0.022f, motes, crownGlows)
}

// ---------------------------------------------------------------- taps

sealed class TrioHit {
    data class Cluster(val cluster: LeafCluster) : TrioHit()
    data class Moment(val crystal: Crystal) : TrioHit()
    data class Part(val part: TreePart) : TrioHit()
    object Pond : TrioHit()
}

fun hitTree(a: TreeArt, x: Float, y: Float): TrioHit {
    a.crystals.minByOrNull { hypot(it.center.x - x, it.center.y - y) }?.takeIf { hypot(it.center.x - x, it.center.y - y) <= it.size * 2.2f + 16f }
        ?.let { return TrioHit.Moment(it.crystal) }
    a.clusters.minByOrNull { hypot(it.anchor.x - x, it.anchor.y - y) }?.takeIf { hypot(it.anchor.x - x, it.anchor.y - y) <= it.radius + 22f }
        ?.let { return TrioHit.Cluster(it.cluster) }
    if (((x - a.pond.x) / a.pondRx).let { it * it } + ((y - a.pond.y) / (a.pondRy * 2.2f)).let { it * it } <= 1f) return TrioHit.Pond
    if (y > a.ground) return TrioHit.Part(TreePart.ROOTS)
    if (abs(x - a.base.x) < a.trunkWidth * 1.1f && y in a.trunkTop.y..a.ground) return TrioHit.Part(TreePart.TRUNK)
    return TrioHit.Part(TreePart.SKY)
}

// ---------------------------------------------------------------- the composable

@Composable
fun LivingTree(
    scene: TrioScene,
    seed: Long,
    modifier: Modifier = Modifier,
    /** 0..24 while replaying today: a light climbs the trunk with the hours. */
    replayHour: Float? = null,
    onTap: (TrioHit) -> Unit = {},
) {
    val still = reducedMotion()
    val time: State<Float>; val breath: State<Float>
    if (still) { time = remember { mutableFloatStateOf(0f) }; breath = remember { mutableFloatStateOf(0.85f) } } else {
        val tr = rememberInfiniteTransition(label = "trio")
        time = tr.animateFloat(0f, 2f * PI.toFloat(), infiniteRepeatable(tween(16_000, easing = LinearEasing), RepeatMode.Restart), label = "t")
        breath = tr.animateFloat(0.72f, 1f, infiniteRepeatable(tween(4_200), RepeatMode.Reverse), label = "breath")
    }
    val art = remember { arrayOfNulls<TreeArt>(1) }
    val kept = scene.crystals.count { it.provenance == Provenance.CONFIRMED }
    Spacer(modifier
        .semantics {
            contentDescription = "Trio: your life as a living tree. ${scene.mood.label}. ${scene.clusters.size} leaf clusters" +
                (if (kept > 0) ", $kept key moments you kept" else "") + "."
        }
        .pointerInput(scene) { detectTapGestures { o -> art[0]?.let { onTap(hitTree(it, o.x, o.y)) } } }
        .drawWithCache {
            val a = buildTree(scene, size.width, size.height, seed).also { art[0] = it }
            onDrawBehind { drawWorld(a, scene, time.value, breath.value, replayHour) }
        })
}

// ---------------------------------------------------------------- drawing (per frame: cached paths only)

private fun DrawScope.drawWorld(a: TreeArt, scene: TrioScene, t: Float, glow: Float, replayHour: Float?) {
    val w = a.w; val h = a.h
    // Sky and stars.
    drawRect(Brush.verticalGradient(listOf(Night.skyTop, Night.skyMid, Night.skyLow, Night.horizon, Color(0xFF123247), Night.deep),
        startY = 0f, endY = h))
    a.stars.forEach { (p, r, ph) ->
        val tw = 0.45f + 0.55f * abs(sin(t * 0.6f + ph))
        drawCircle(Color.White.copy(alpha = 0.25f + 0.6f * tw), radius = r, center = Offset(p.x + sin(t * 0.05f + ph) * 3f, p.y))
    }
    val moon = Offset(w * 0.86f, h * 0.11f)
    drawCircle(Brush.radialGradient(listOf(Color(0x44B9A6FF), Color(0x14B9A6FF), Color.Transparent), center = moon, radius = w * 0.24f), radius = w * 0.24f, center = moon)
    drawCircle(Brush.radialGradient(listOf(Color(0xFF8E7FD6).copy(alpha = 0.32f), Color(0xFF5C4FA8).copy(alpha = 0.22f)), center = Offset(moon.x - w * 0.03f, moon.y - w * 0.03f), radius = w * 0.12f),
        radius = w * 0.11f, center = moon)
    // Floating cliffs with waterfalls, ridges, mist.
    a.pillars.forEach { drawPath(it, Color(0xFF0D1030).copy(alpha = 0.85f)) }
    a.falls.forEach { (top, len) ->
        val shimmer = 0.35f + 0.25f * sin(t * 1.5f + top.x)
        drawLine(Brush.verticalGradient(listOf(Color(0x00BFF6FF), Night.cyan.copy(alpha = shimmer), Color(0x00BFF6FF)), startY = top.y, endY = top.y + len),
            top, Offset(top.x, top.y + len), strokeWidth = w * 0.006f)
    }
    a.ridges.forEach { (p, c) -> drawPath(p, c) }
    listOf(0.47f, 0.58f).forEachIndexed { i, y ->
        val dx = sin(t * 0.2f + i) * w * 0.03f
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Night.violet.copy(alpha = 0.10f), Color.Transparent), startY = h * y - h * 0.04f, endY = h * y + h * 0.04f),
            topLeft = Offset(dx - w * 0.05f, h * y - h * 0.04f), size = Size(w * 1.1f, h * 0.08f))
    }
    // The crown's own light, held calm (stronger when the rhythm is steady).
    val crownA = when (scene.mood) { TreeMood.STABLE -> 0.30f; TreeMood.RECOVERING -> 0.26f; TreeMood.CHANGING -> 0.26f; TreeMood.FRAGMENTED -> 0.18f; TreeMood.FORMING -> 0.16f }
    drawCircle(Brush.radialGradient(listOf(Night.teal.copy(alpha = crownA * glow), Night.violet.copy(alpha = crownA * 0.4f), Color.Transparent), center = a.crown, radius = a.crownRx * 1.15f),
        radius = a.crownRx * 1.15f, center = a.crown, blendMode = BlendMode.Plus)

    // Ground and glowing plants.
    val mound = Path().apply {
        moveTo(0f, a.ground + h * 0.03f); quadraticTo(w * 0.25f, a.ground - h * 0.012f, w * 0.5f, a.ground - h * 0.006f)
        quadraticTo(w * 0.75f, a.ground - h * 0.012f, w, a.ground + h * 0.03f); lineTo(w, h); lineTo(0f, h); close()
    }
    drawPath(mound, Brush.verticalGradient(listOf(Color(0xFF0C2A34), Color(0xFF071820), Night.deep), startY = a.ground - h * 0.01f, endY = h))
    a.plants.forEachIndexed { i, (p, c, r) ->
        val pulse = 0.4f + 0.6f * abs(sin(t * 0.7f + i))
        drawCircle(c.copy(alpha = 0.18f * pulse), radius = r * 4f, center = p, blendMode = BlendMode.Plus)
        drawCircle(c.copy(alpha = 0.85f * pulse), radius = r, center = p)
    }

    // Roots: dark wood with light in it; steadier rhythm, steadier glow. Light travels along a few.
    val rootGlow = (scene.roots ?: 0.35f).coerceIn(0.2f, 1f)
    a.roots.forEach { (p, wd) ->
        drawPath(p, Night.cyan.copy(alpha = 0.16f * rootGlow * glow), style = Stroke(width = wd * 3.2f, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
        drawPath(p, Color(0xFF1C2A3A), style = Stroke(width = wd, cap = StrokeCap.Round))
        drawPath(p, Night.cyan.copy(alpha = 0.55f * rootGlow), style = Stroke(width = wd * 0.35f, cap = StrokeCap.Round))
    }
    a.rootTrails.forEachIndexed { i, pts ->
        val f = ((t / 6.28f) * 0.8f + i * 0.33f) % 1f
        val p = pts[(f * (pts.size - 1)).toInt()]
        drawCircle(Night.cyan.copy(alpha = 0.5f * rootGlow), radius = 8f, center = p, blendMode = BlendMode.Plus)
        drawCircle(Color.White.copy(alpha = 0.8f * rootGlow), radius = 2f, center = p)
    }

    // The pond (rest): larger and brighter when the estimated rest window is near or above usual.
    val rest = scene.rest ?: 0.35f
    val prx = a.pondRx * (0.75f + 0.4f * rest); val pry = a.pondRy * (0.85f + 0.35f * rest)
    drawOval(Color(0xFF06222E), topLeft = Offset(a.pond.x - prx, a.pond.y - pry), size = Size(prx * 2, pry * 2))
    drawOval(Brush.radialGradient(listOf(Night.cyan.copy(alpha = 0.6f + 0.25f * rest), Color(0xFF1E8FB0).copy(alpha = 0.5f), Color(0xFF0B4A63).copy(alpha = 0.6f)), center = a.pond, radius = prx),
        topLeft = Offset(a.pond.x - prx, a.pond.y - pry), size = Size(prx * 2, pry * 2))
    drawOval(Brush.radialGradient(listOf(Night.cyan.copy(alpha = 0.3f * glow), Color.Transparent), center = a.pond, radius = prx * 1.5f),
        topLeft = Offset(a.pond.x - prx * 1.5f, a.pond.y - pry * 2.5f), size = Size(prx * 3, pry * 5), blendMode = BlendMode.Plus)
    repeat(2) { k ->
        val f = ((t / 6.28f) + k * 0.5f) % 1f
        drawOval(Color.White.copy(alpha = 0.35f * (1 - f)), topLeft = Offset(a.pond.x - prx * f, a.pond.y - pry * f), size = Size(prx * 2 * f, pry * 2 * f), style = Stroke(1.4f))
    }

    // Trunk: dark bark, a soft rim, and energy flowing up through it.
    drawPath(a.trunk, Brush.horizontalGradient(listOf(Night.bark, Night.barkMid, Night.barkHi, Night.barkMid, Night.bark),
        startX = a.base.x - a.trunkWidth * 1.4f, endX = a.base.x + a.trunkWidth * 1.4f))
    drawPath(a.bark, Color.Black.copy(alpha = 0.28f), style = Stroke(width = 1.6f, cap = StrokeCap.Round))
    a.energy.forEach { drawPath(it, Night.cyan.copy(alpha = 0.18f * glow), style = Stroke(width = 9f, cap = StrokeCap.Round), blendMode = BlendMode.Plus) }
    a.energy.forEach { drawPath(it, Night.cyan.copy(alpha = 0.55f * glow), style = Stroke(width = 2.2f, cap = StrokeCap.Round)) }
    replayHour?.let { hr ->
        // Replay: a light climbs the trunk with the hours of today.
        val f = (hr / 24f).coerceIn(0f, 1f)
        val p = Offset(a.base.x + (a.trunkTop.x - a.base.x) * f, a.ground + (a.trunkTop.y - a.ground) * f)
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.8f), Night.cyan.copy(alpha = 0.4f), Color.Transparent), center = p, radius = 40f), radius = 40f, center = p, blendMode = BlendMode.Plus)
    }

    // Limbs, then the crown's body, then the leaf clusters (data), each breathing a little.
    a.limbs.forEach { (p, wd) -> drawPath(p, Color(0xFF2E2230), style = Stroke(width = wd.coerceAtLeast(1.2f), cap = StrokeCap.Round)) }
    drawPath(a.limbEnergy, Night.cyan.copy(alpha = 0.45f * glow), style = Stroke(width = 1.8f, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
    // The crown's inner light, then its luminous body of leaves (the tree itself, not data).
    a.crownGlows.forEach { (c, col, r) ->
        drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.22f * glow), Color.Transparent), center = c, radius = r), radius = r, center = c, blendMode = BlendMode.Plus)
    }
    val sway = sin(t) * w * 0.004f
    a.foliage.forEachIndexed { i, (p, c) -> translate(left = sway * (1 + i * 0.3f)) { drawPath(p, c.copy(alpha = 0.62f)) } }
    a.clusters.forEach { cl ->
        val dx = sin(t + cl.phase) * w * 0.004f
        val cur = cl.cluster.current
        val haloA = (if (cur) 0.55f else 0.28f) * (if (cl.cluster.state == LeafState.LOW_ACTIVITY) 0.4f else 1f) * glow
        drawCircle(Brush.radialGradient(listOf(cl.color.copy(alpha = haloA), Color.Transparent), center = cl.anchor, radius = cl.radius * 2.4f),
            radius = cl.radius * 2.4f, center = Offset(cl.anchor.x + dx, cl.anchor.y), blendMode = BlendMode.Plus)
        translate(left = dx) {
            drawPath(cl.leaves, cl.color.copy(alpha = if (cur) 1f else if (cl.cluster.state == LeafState.LOW_ACTIVITY) 0.55f else 0.85f))
            drawPath(cl.veins, Color.White.copy(alpha = if (cur) 0.55f else 0.25f), style = Stroke(width = 1f))
        }
    }

    // Crystals: key moments, hanging and glowing; an open question is only an outline.
    a.crystals.forEach { c ->
        val dx = sin(t * 0.8f + c.phase) * c.size * 0.5f
        translate(left = dx) {
            drawLine(c.color.copy(alpha = 0.45f), c.anchor, Offset(c.center.x, c.center.y - c.size * 1.5f), strokeWidth = 1.1f)
            if (c.crystal.provenance == Provenance.INFERRED) {
                drawPath(c.gem, c.color.copy(alpha = 0.7f), style = Stroke(width = 1.6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f))))
            } else {
                val pulse = 0.65f + 0.35f * abs(sin(t * 0.5f + c.phase))
                drawCircle(Brush.radialGradient(listOf(c.color.copy(alpha = 0.55f * pulse), Color.Transparent), center = c.center, radius = c.size * 4f),
                    radius = c.size * 4f, center = c.center, blendMode = BlendMode.Plus)
                drawPath(c.gem, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.95f), c.color, c.color.copy(alpha = 0.75f)),
                    startY = c.center.y - c.size * 1.5f, endY = c.center.y + c.size * 1.9f))
                drawLine(Color.White.copy(alpha = 0.6f), Offset(c.center.x, c.center.y - c.size * 1.4f), Offset(c.center.x, c.center.y + c.size * 1.6f), strokeWidth = 1.2f)
                drawLine(Brush.verticalGradient(listOf(c.color.copy(alpha = 0.5f * pulse), Color.Transparent), startY = c.center.y + c.size * 1.9f, endY = c.center.y + c.size * 6f),
                    Offset(c.center.x, c.center.y + c.size * 1.9f), Offset(c.center.x, c.center.y + c.size * 6f), strokeWidth = 2f)
            }
        }
    }

    // Floating motes: slow, few; their count follows the tree's mood.
    a.motes.forEachIndexed { i, (p, c, ph) ->
        val f = ((t / 6.28f) * 0.25f + ph) % 1f
        val pos = Offset(p.x + sin(t + i) * 8f, p.y - f * h * 0.08f)
        val al = sin(f * PI.toFloat()) * 0.8f
        drawCircle(c.copy(alpha = 0.25f * al), radius = 6f, center = pos, blendMode = BlendMode.Plus)
        drawCircle(c.copy(alpha = al), radius = 1.6f, center = pos)
    }
}
