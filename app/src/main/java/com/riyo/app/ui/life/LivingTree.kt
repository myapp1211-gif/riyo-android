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

// ---------------------------------------------------------------- palette (the app's own colours)

/**
 * Trio in Riyo's own colours: every colour comes from the app's theme tokens, so Trio looks like the
 * rest of Riyo. Light theme: a calm day in cream, aqua, teal, olive and sun. Dark theme: Riyo's deep
 * teal night, where the tree's light glows. Leaf states use the app's accents.
 */
class TrioPalette private constructor(
    val light: Boolean,
    val skyTop: Color, val skyMid: Color, val skyLow: Color, val horizon: Color, val horizonLow: Color, val deep: Color,
    val star: Color, val orbGlow: Color, val orb: Color,
    val ridges: List<Color>, val groundTop: Color, val groundMid: Color,
    /** Glow and energy (trunk, roots, the light of rest). */
    val cyan: Color, val teal: Color, val violet: Color, val magenta: Color, val gold: Color,
    val bark: Color, val barkMid: Color, val barkHi: Color, val limb: Color, val rootWood: Color,
    val pondDeep: Color, val pondMid: Color,
    val foliage: List<Color>,
    private val leaves: Map<LeafState, Color>, private val crystals: Map<CrystalHue, Color>,
    /** How light adds up: additive at night, plain over a light sky (so it never washes out). */
    val glow: BlendMode, val glowScale: Float,
) {
    fun leaf(s: LeafState): Color = leaves.getValue(s)
    fun crystal(h: CrystalHue): Color = crystals.getValue(h)

    companion object {
        private fun mix(a: Color, b: Color, f: Float) = androidx.compose.ui.graphics.lerp(a, b, f)

        fun of(c: com.riyo.app.ui.theme.RiyoColors): TrioPalette = if (!c.isDark) TrioPalette(
            light = true,
            skyTop = mix(c.aqua, Color.White, 0.35f), skyMid = c.aquaContainer, skyLow = mix(c.aquaContainer, c.sandContainer, 0.55f),
            horizon = c.sandContainer, horizonLow = c.background, deep = mix(c.olive, c.deepTeal, 0.55f),
            star = Color.Transparent, orbGlow = c.sun.copy(alpha = 0.22f), orb = c.sun.copy(alpha = 0.45f),
            ridges = listOf(mix(c.mist, c.aquaContainer, 0.45f), mix(c.mist, c.olive, 0.35f), mix(c.olive, c.deepTeal, 0.25f)),
            groundTop = mix(c.olive, c.background, 0.3f), groundMid = mix(c.olive, c.deepTeal, 0.3f),
            cyan = c.teal, teal = c.teal, violet = c.aqua, magenta = c.coral, gold = c.sun,
            bark = mix(c.brown, Color.Black, 0.45f), barkMid = mix(c.brown, Color.Black, 0.2f), barkHi = c.brown, limb = mix(c.brown, Color.Black, 0.3f),
            rootWood = mix(c.brown, Color.Black, 0.3f), pondDeep = c.deepTeal, pondMid = c.teal,
            foliage = listOf(c.teal, c.deepTeal, c.olive, mix(c.aqua, c.teal, 0.5f), mix(c.olive, c.teal, 0.5f), c.coral),
            leaves = mapOf(LeafState.NORMAL to c.teal, LeafState.IMPORTANT to c.sun, LeafState.HIGH_ATTENTION to c.coral,
                LeafState.CALM to mix(c.aqua, c.deepTeal, 0.35f), LeafState.LOW_ACTIVITY to c.mist),
            crystals = mapOf(CrystalHue.CYAN to c.teal, CrystalHue.BLUE to mix(c.aqua, c.deepTeal, 0.5f), CrystalHue.GOLD to c.sun, CrystalHue.PINK to c.coral),
            glow = BlendMode.SrcOver, glowScale = 0.55f,
        ) else TrioPalette(
            light = false,
            skyTop = c.command, skyMid = mix(c.command, c.aquaContainer, 0.45f), skyLow = c.aquaContainer,
            horizon = mix(c.aquaContainer, c.sandContainer, 0.5f), horizonLow = c.backgroundSecondary, deep = c.background,
            star = c.cream, orbGlow = c.cream.copy(alpha = 0.22f), orb = c.cream.copy(alpha = 0.32f),
            ridges = listOf(c.surfaceMuted, c.surface, c.backgroundSecondary),
            groundTop = c.surface, groundMid = c.backgroundSecondary,
            cyan = c.deepTeal, teal = c.teal, violet = c.mist, magenta = c.coral, gold = c.sun,
            bark = mix(c.brown, Color.Black, 0.72f), barkMid = mix(c.brown, Color.Black, 0.55f), barkHi = mix(c.brown, Color.Black, 0.3f),
            limb = mix(c.brown, Color.Black, 0.6f), rootWood = c.surfaceMuted, pondDeep = c.aquaContainer, pondMid = c.teal,
            foliage = listOf(c.teal, c.deepTeal.copy(alpha = 0.8f), c.olive, c.chartSoft, mix(c.teal, c.olive, 0.5f), c.coral),
            leaves = mapOf(LeafState.NORMAL to c.teal, LeafState.IMPORTANT to c.sun, LeafState.HIGH_ATTENTION to c.coral,
                LeafState.CALM to c.deepTeal, LeafState.LOW_ACTIVITY to c.mist),
            crystals = mapOf(CrystalHue.CYAN to c.deepTeal, CrystalHue.BLUE to c.aqua, CrystalHue.GOLD to c.sun, CrystalHue.PINK to c.coral),
            glow = BlendMode.Plus, glowScale = 0.6f,
        )
    }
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

fun buildTree(scene: TrioScene, w: Float, h: Float, seed: Long, pal: TrioPalette = TrioPalette.of(com.riyo.app.ui.theme.DarkRiyoColors)): TreeArt {
    val rnd = Random(seed)
    val ground = h * 0.655f
    val base = Offset(w * 0.5f, ground)
    // It grows from the roots: its size follows how long Riyo has known you (fast at first, then slower).
    val gs = kotlin.math.sqrt(scene.growth.coerceIn(0f, 1f))
    val tw = w * 0.095f * (0.3f + 0.7f * gs)
    val trunkTop = Offset(w * 0.51f, ground - (ground - h * 0.425f) * (0.12f + 0.88f * gs))
    val crx = w * 0.46f * (0.2f + 0.8f * gs); val cry = h * 0.15f * (0.2f + 0.8f * gs)
    val crown = Offset(w * 0.5f, trunkTop.y - cry * 0.8f)
    /** No limbs yet for a seed; one more level of branching as it grows, four when grown. */
    val maxDepth = if (scene.growth < 0.02f) -1 else (1 + (gs * 3.2f).toInt()).coerceAtMost(4)
    val th = ground - trunkTop.y                                   // trunk height: the shape scales with it

    // Trunk: wide flared base, a gentle twist, narrowing into the crown.
    val trunk = Path().apply {
        moveTo(base.x - tw * 1.55f, ground + 6f)
        cubicTo(base.x - tw * 0.85f, ground - th * 0.13f, base.x - tw * 0.95f, ground - th * 0.43f, base.x - tw * 0.45f, ground - th * 0.7f)
        cubicTo(base.x - tw * 0.05f, ground - th * 0.87f, trunkTop.x - tw * 0.55f, trunkTop.y + th * 0.22f, trunkTop.x - tw * 0.35f, trunkTop.y)
        lineTo(trunkTop.x + tw * 0.35f, trunkTop.y)
        cubicTo(trunkTop.x + tw * 0.65f, trunkTop.y + th * 0.26f, base.x + tw * 0.15f, ground - th * 0.74f, base.x + tw * 0.55f, ground - th * 0.43f)
        cubicTo(base.x + tw * 0.85f, ground - th * 0.22f, base.x + tw * 0.95f, ground - th * 0.09f, base.x + tw * 1.6f, ground + 6f)
        close()
    }
    val energy = (0 until 5).map { k ->
        val off = (k - 2) * tw * 0.2f
        Path().apply {
            moveTo(base.x + off * 1.6f, ground)
            cubicTo(base.x + off - tw * 0.3f, ground - th * 0.39f, base.x + off + tw * 0.35f, ground - th * 0.74f, trunkTop.x + off * 0.6f, trunkTop.y + th * 0.04f)
        }
    }
    val bark = Path().apply {
        repeat(9) { i ->
            val x = base.x + (i - 4) * tw * 0.17f
            moveTo(x, ground - 4f)
            cubicTo(x - tw * 0.2f, ground - th * 0.35f, x + tw * 0.2f, ground - th * 0.65f, trunkTop.x + (i - 4) * tw * 0.07f, trunkTop.y + th * 0.09f)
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
        if (depth >= maxDepth) { tips += b to limb; return }
        val n = if (depth == 0) 3 else 2
        repeat(n) { k ->
            val spread = (if (n == 3) (k - 1) * 24f else (k - 0.5f) * 38f) + (r.nextFloat() - 0.5f) * 12f
            grow(b, angle * 0.9f + spread, len * (0.66f + r.nextFloat() * 0.1f), width * 0.56f, depth + 1, limb, Random(r.nextLong()))
        }
    }
    // A young tree has a few limbs; all eight life areas once it has grown.
    val limbsNow = when { maxDepth < 0 -> emptySet(); scene.growth < 0.1f -> setOf(2, 4, 6); scene.growth < 0.3f -> setOf(1, 2, 4, 5, 6); else -> angles.indices.toSet() }
    angles.forEachIndexed { i, ang ->
        if (i !in limbsNow) return@forEachIndexed
        val start = Offset(trunkTop.x + (i - 3.5f) * tw * 0.07f, trunkTop.y + abs(i - 3.5f) * h * 0.006f * gs)
        val len = h * (0.085f + 0.018f * (1f - abs(i - 3.5f) / 3.5f)) * (0.25f + 0.75f * gs)
        grow(start, ang, len, tw * 0.30f, 0, i, Random(seed + i * 7919L))
    }

    // Foliage: the tree's own luminous body (not data). Dense in the middle, open at the edge, sky through.
    val foliageColors = pal.foliage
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
    val foliageCount = (820 * gs * gs).toInt()
    while (placed < foliageCount) {
        val rr0 = kotlin.math.sqrt(fr.nextFloat()) ; val th = fr.nextFloat() * 6.28f
        val c = Offset(crown.x + cos(th) * crx * rr0, crown.y + sin(th) * cry * rr0 * (if (sin(th) > 0) 0.85f else 1f))
        leafPath(foliagePaths[pickColor()], c, fr.nextFloat() * 6.28f, w * (0.02f + fr.nextFloat() * 0.016f), w * 0.0075f)
        placed++
    }
    val crownGlows = (0 until 9).map {
        val th = fr.nextFloat() * 6.28f; val rr0 = fr.nextFloat() * 0.7f
        Triple(Offset(crown.x + cos(th) * crx * rr0, crown.y + sin(th) * cry * rr0), listOf(pal.teal, pal.cyan, pal.violet)[it % 3], crx * (0.22f + fr.nextFloat() * 0.18f))
    }

    // Leaf clusters (data): periods spread around the crown, oldest at one side, the current one brightest.
    val ordered = tips.sortedBy { kotlin.math.atan2(it.first.x - crown.x, crown.y + cry - it.first.y) }
    // Only periods Riyo actually measured grow leaves (and the current one): leaves appear as you live your days.
    val shown = scene.clusters.filter { it.state != LeafState.LOW_ACTIVITY || it.current }
    val clusters = shown.mapIndexed { i, cl ->
        val n = shown.size
        val pick = if (n == 1) crown + Offset(0f, -cry * 0.25f)
            else { val r0 = kotlin.math.sqrt((i + 0.5f) / n) * 0.84f; val th = i * 2.39996f; Offset(crown.x + cos(th) * crx * r0, crown.y + sin(th) * cry * r0) }
        val cr = Random(cl.key.hashCode().toLong())
        // Pull a little inward so a cluster sits in the canopy, not on its edge.
        val anchor = Offset(pick.x + (crown.x - pick.x) * 0.12f + (cr.nextFloat() - 0.5f) * w * 0.02f, pick.y + (crown.y - pick.y) * 0.12f)
        val big = if (n == 1) (0.9f + 1.3f * gs) else if (n <= 8) 1.4f else 1f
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
        ClusterArt(cl, anchor, radius, leaves, veins, pal.leaf(cl.state), cr.nextFloat() * 6.28f)
    }

    // Crystals: hanging under the crown's lower middle, spaced across it, one per key moment.
    val under = tips.filter { abs(it.first.x - crown.x) < crx * 0.62f && it.first.y > crown.y + cry * 0.15f }.sortedBy { it.first.x }
    val crystals = scene.crystals.mapIndexed { i, c ->
        val n = scene.crystals.size
        val t = if (under.isEmpty()) Offset(crown.x + (i - n / 2f) * w * 0.08f, crown.y + cry * 0.8f)
            else under[((i + 0.5f) * under.size / n).toInt().coerceIn(0, under.size - 1)].first
        // Before the tree has branches, a moment is a small light hovering beside the sprout.
        val sprout = limbs.isEmpty()
        val anchor = if (sprout) Offset(base.x + (i - (n - 1) / 2f) * w * 0.07f, base.y - h * 0.11f) else Offset(t.x, t.y)
        val drop = if (sprout) h * 0.02f * Random(c.id.hashCode().toLong() * 7919L).nextFloat()
            else h * (0.035f + 0.10f * Random(c.id.hashCode().toLong() * 7919L).nextFloat())
        val s = w * (if (sprout) 0.014f else 0.019f)
        val center = Offset(anchor.x, anchor.y + drop)
        val gem = Path().apply {
            moveTo(center.x, center.y - s * 1.5f); lineTo(center.x + s * 0.62f, center.y - s * 0.45f); lineTo(center.x + s * 0.55f, center.y + s * 0.7f)
            lineTo(center.x, center.y + s * 1.9f); lineTo(center.x - s * 0.55f, center.y + s * 0.7f); lineTo(center.x - s * 0.62f, center.y - s * 0.45f); close()
        }
        CrystalArt(c, anchor, center, s, gem, pal.crystal(c.hue), i * 1.3f)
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
        val reach = w * (0.16f + 0.30f * abs(dir)) * (0.85f + rr.nextFloat() * 0.3f) * (0.55f + 0.45f * gs)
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
    val ridges = listOf(ridge(h * 0.50f, h * 0.06f, 0.55f, pal.ridges[0]), ridge(h * 0.56f, h * 0.05f, 0.8f, pal.ridges[1]), ridge(h * 0.61f, h * 0.035f, 1.1f, pal.ridges[2]))
    val falls = listOf(Offset(w * 0.12f, h * 0.47f) to h * 0.09f, Offset(w * 0.88f, h * 0.49f) to h * 0.08f)
    val pr = Random(7)
    val plants = (0 until 60).map {
        val x = pr.nextFloat() * w
        val y = if (it < 16) h * (0.555f + pr.nextFloat() * 0.05f) else ground + h * 0.01f + pr.nextFloat() * h * 0.14f
        Triple(Offset(x, y), listOf(pal.cyan, pal.magenta, pal.violet, pal.teal)[pr.nextInt(4)], if (it < 16) 0.8f + pr.nextFloat() else 1.2f + pr.nextFloat() * 2.4f)
    }
    val mr = Random(seed xor 0x40E5L)
    val count = when (scene.mood) { TreeMood.STABLE -> 26; TreeMood.CHANGING -> 34; TreeMood.FRAGMENTED -> 42; TreeMood.RECOVERING -> 30; TreeMood.FORMING -> 20 }
    val motes = (0 until count).map {
        Triple(Offset(mr.nextFloat() * w, h * 0.08f + mr.nextFloat() * h * 0.62f), listOf(pal.cyan, pal.magenta, pal.gold, pal.teal)[mr.nextInt(4)], mr.nextFloat())
    }
    return TreeArt(w, h, ground, base, trunkTop, tw, crown, crx, cry, trunk, energy, bark, limbs, limbEnergy, tips,
        foliagePaths.zip(foliageColors), clusters, crystals, roots, trails, stars, ridges, emptyList(), falls, plants,
        motes, crownGlows)
}

// ---------------------------------------------------------------- taps

sealed class TrioHit {
    data class Cluster(val cluster: LeafCluster) : TrioHit()
    data class Moment(val crystal: Crystal) : TrioHit()
    data class Part(val part: TreePart) : TrioHit()
}

fun hitTree(a: TreeArt, x: Float, y: Float): TrioHit {
    a.crystals.minByOrNull { hypot(it.center.x - x, it.center.y - y) }?.takeIf { hypot(it.center.x - x, it.center.y - y) <= it.size * 2.2f + 16f }
        ?.let { return TrioHit.Moment(it.crystal) }
    a.clusters.minByOrNull { hypot(it.anchor.x - x, it.anchor.y - y) }?.takeIf { hypot(it.anchor.x - x, it.anchor.y - y) <= it.radius + 22f }
        ?.let { return TrioHit.Cluster(it.cluster) }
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
    /** An area being read in "Your tree, in words": its part of the tree is lit. */
    focus: com.riyo.app.domain.life.LifeArea? = null,
    onTap: (TrioHit) -> Unit = {},
) {
    val still = reducedMotion()
    val time: State<Float>; val breath: State<Float>
    if (still) { time = remember { mutableFloatStateOf(0f) }; breath = remember { mutableFloatStateOf(0.85f) } } else {
        val tr = rememberInfiniteTransition(label = "trio")
        time = tr.animateFloat(0f, 2f * PI.toFloat(), infiniteRepeatable(tween(16_000, easing = LinearEasing), RepeatMode.Restart), label = "t")
        breath = tr.animateFloat(0.72f, 1f, infiniteRepeatable(tween(4_200), RepeatMode.Reverse), label = "breath")
    }
    // The app's own colours, light or dark, like every other Riyo screen.
    val colors = com.riyo.app.ui.theme.RiyoTheme.colors
    val pal = remember(colors) { TrioPalette.of(colors) }
    val art = remember { arrayOfNulls<TreeArt>(1) }
    val kept = scene.crystals.count { it.provenance == Provenance.CONFIRMED }
    Spacer(modifier
        .semantics {
            contentDescription = "Trio: your life as a living tree. ${scene.mood.label}. ${scene.clusters.size} leaf clusters" +
                (if (kept > 0) ", $kept key moments you kept" else "") + "."
        }
        .pointerInput(scene) { detectTapGestures { o -> art[0]?.let { onTap(hitTree(it, o.x, o.y)) } } }
        .drawWithCache {
            val a = buildTree(scene, size.width, size.height, seed, pal).also { art[0] = it }
            onDrawBehind { drawWorld(a, scene, time.value, breath.value, replayHour, pal, focus) }
        })
}

// ---------------------------------------------------------------- drawing (per frame: cached paths only)

private fun DrawScope.drawWorld(a: TreeArt, scene: TrioScene, t: Float, glow: Float, replayHour: Float?, pal: TrioPalette, focus: com.riyo.app.domain.life.LifeArea? = null) {
    val w = a.w; val h = a.h
    // Sky and stars.
    drawRect(Brush.verticalGradient(listOf(pal.skyTop, pal.skyMid, pal.skyLow, pal.horizon, pal.horizonLow, pal.deep),
        startY = 0f, endY = h))
    a.stars.forEach { (p, r, ph) ->
        val tw = 0.45f + 0.55f * abs(sin(t * 0.6f + ph))
        drawCircle(pal.star.copy(alpha = pal.star.alpha * (0.25f + 0.6f * tw)), radius = r, center = Offset(p.x + sin(t * 0.05f + ph) * 3f, p.y))
    }
    val moon = if (pal.light) Offset(w * 0.17f, h * 0.36f) else Offset(w * 0.86f, h * 0.11f)
    drawCircle(Brush.radialGradient(listOf(pal.orbGlow, pal.orbGlow.copy(alpha = pal.orbGlow.alpha * 0.3f), Color.Transparent), center = moon, radius = w * 0.24f), radius = w * 0.24f, center = moon)
    drawCircle(Brush.radialGradient(listOf(pal.orb, pal.orb.copy(alpha = pal.orb.alpha * 0.7f)), center = Offset(moon.x - w * 0.03f, moon.y - w * 0.03f), radius = w * 0.12f),
        radius = w * 0.11f, center = moon)
    // Floating cliffs with waterfalls, ridges, mist.
    a.pillars.forEach { drawPath(it, pal.deep) }
    a.falls.forEach { (top, len) ->
        val shimmer = 0.35f + 0.25f * sin(t * 1.5f + top.x)
        drawLine(Brush.verticalGradient(listOf(Color.Transparent, pal.cyan.copy(alpha = shimmer), Color.Transparent), startY = top.y, endY = top.y + len),
            top, Offset(top.x, top.y + len), strokeWidth = w * 0.006f)
    }
    a.ridges.forEach { (p, c) -> drawPath(p, c) }
    listOf(0.47f, 0.58f).forEachIndexed { i, y ->
        val dx = sin(t * 0.2f + i) * w * 0.03f
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, pal.violet.copy(alpha = 0.10f), Color.Transparent), startY = h * y - h * 0.04f, endY = h * y + h * 0.04f),
            topLeft = Offset(dx - w * 0.05f, h * y - h * 0.04f), size = Size(w * 1.1f, h * 0.08f))
    }
    // The crown's own light, held calm (stronger when the rhythm is steady).
    val crownA = when (scene.mood) { TreeMood.STABLE -> 0.30f; TreeMood.RECOVERING -> 0.26f; TreeMood.CHANGING -> 0.26f; TreeMood.FRAGMENTED -> 0.18f; TreeMood.FORMING -> 0.16f }
    drawCircle(Brush.radialGradient(listOf(pal.teal.copy(alpha = crownA * glow * pal.glowScale), pal.violet.copy(alpha = crownA * 0.4f * pal.glowScale), Color.Transparent), center = a.crown, radius = a.crownRx * 1.15f),
        radius = a.crownRx * 1.15f, center = a.crown, blendMode = pal.glow)

    // Ground and glowing plants.
    val mound = Path().apply {
        moveTo(0f, a.ground + h * 0.03f); quadraticTo(w * 0.25f, a.ground - h * 0.012f, w * 0.5f, a.ground - h * 0.006f)
        quadraticTo(w * 0.75f, a.ground - h * 0.012f, w, a.ground + h * 0.03f); lineTo(w, h); lineTo(0f, h); close()
    }
    drawPath(mound, Brush.verticalGradient(listOf(pal.groundTop, pal.groundMid, pal.deep), startY = a.ground - h * 0.01f, endY = h))
    a.plants.forEachIndexed { i, (p, c, r) ->
        val pulse = 0.4f + 0.6f * abs(sin(t * 0.7f + i))
        drawCircle(c.copy(alpha = 0.18f * pulse), radius = r * 4f, center = p, blendMode = pal.glow)
        drawCircle(c.copy(alpha = 0.85f * pulse), radius = r, center = p)
    }

    // Roots: dark wood with light in it. Steadier rhythm, steadier glow; rest is the light that travels
    // along them (more rest against your usual, brighter and slower). The ground stays one continuous
    // landscape: no pond, platform or patch.
    val rootGlow = (scene.roots ?: 0.35f).coerceIn(0.2f, 1f)
    val restLight = (scene.rest ?: 0.35f).coerceIn(0.15f, 1f)
    a.roots.forEach { (p, wd) ->
        drawPath(p, pal.cyan.copy(alpha = 0.16f * rootGlow * glow), style = Stroke(width = wd * 3.2f, cap = StrokeCap.Round), blendMode = pal.glow)
        drawPath(p, pal.rootWood, style = Stroke(width = wd, cap = StrokeCap.Round))
        drawPath(p, pal.cyan.copy(alpha = 0.55f * rootGlow), style = Stroke(width = wd * 0.35f, cap = StrokeCap.Round))
    }
    a.rootTrails.forEachIndexed { i, pts ->
        val f = ((t / 6.28f) * (1f - 0.4f * restLight) + i * 0.33f) % 1f
        val p = pts[(f * (pts.size - 1)).toInt()]
        drawCircle(pal.cyan.copy(alpha = 0.55f * restLight), radius = 6f + 5f * restLight, center = p, blendMode = pal.glow)
        drawCircle(Color.White.copy(alpha = 0.85f * restLight), radius = 2f, center = p)
    }

    // Day one: only roots and a sprout. The tree grows from here as Riyo comes to know your days.
    if (a.limbs.isEmpty()) {
        val b = a.base
        val stem = Path().apply { moveTo(b.x, b.y); quadraticTo(b.x - w * 0.015f, b.y - h * 0.03f, b.x + w * 0.005f, b.y - h * 0.06f) }
        drawCircle(Brush.radialGradient(listOf(pal.teal.copy(alpha = 0.45f * glow), Color.Transparent), center = Offset(b.x, b.y - h * 0.04f), radius = w * 0.12f),
            radius = w * 0.12f, center = Offset(b.x, b.y - h * 0.04f), blendMode = pal.glow)
        drawPath(stem, pal.teal, style = Stroke(width = w * 0.008f, cap = StrokeCap.Round))
        val tip = Offset(b.x + w * 0.005f, b.y - h * 0.06f)
        listOf(-0.5f, 0.6f).forEach { s ->
            val leaf = Path().apply {
                moveTo(tip.x, tip.y); quadraticTo(tip.x + s * w * 0.05f, tip.y - h * 0.03f, tip.x + s * w * 0.075f, tip.y - h * 0.008f)
                quadraticTo(tip.x + s * w * 0.04f, tip.y + h * 0.006f, tip.x, tip.y); close()
            }
            drawPath(leaf, pal.teal.copy(alpha = 0.9f))
        }
        // Moments you remembered: small lights by the sprout, gently breathing. Not growth: light.
        a.crystals.forEach { c ->
            val p = Offset(c.center.x, c.center.y + sin(t * 0.8f + c.phase) * c.size * 0.4f)
            val hollow = c.crystal.provenance == Provenance.INFERRED
            drawCircle(Brush.radialGradient(listOf(c.color.copy(alpha = (if (hollow) 0.18f else 0.5f) * glow), Color.Transparent), center = p, radius = c.size * 2.8f),
                radius = c.size * 2.8f, center = p)
            if (hollow) drawCircle(c.color.copy(alpha = 0.7f), radius = c.size * 0.55f, center = p, style = Stroke(1.2f))
            else { drawCircle(c.color, radius = c.size * 0.55f, center = p); drawCircle(Color.White.copy(alpha = 0.8f), radius = c.size * 0.22f, center = p) }
        }
        return
    }
    // Trunk: dark bark, a soft rim, and energy flowing up through it.
    drawPath(a.trunk, Brush.horizontalGradient(listOf(pal.bark, pal.barkMid, pal.barkHi, pal.barkMid, pal.bark),
        startX = a.base.x - a.trunkWidth * 1.4f, endX = a.base.x + a.trunkWidth * 1.4f))
    drawPath(a.bark, Color.Black.copy(alpha = 0.28f), style = Stroke(width = 1.6f, cap = StrokeCap.Round))
    a.energy.forEach { drawPath(it, pal.cyan.copy(alpha = 0.18f * glow), style = Stroke(width = 9f, cap = StrokeCap.Round), blendMode = pal.glow) }
    a.energy.forEach { drawPath(it, pal.cyan.copy(alpha = 0.55f * glow), style = Stroke(width = 2.2f, cap = StrokeCap.Round)) }
    replayHour?.let { hr ->
        // Replay: a light climbs the trunk with the hours of today.
        val f = (hr / 24f).coerceIn(0f, 1f)
        val p = Offset(a.base.x + (a.trunkTop.x - a.base.x) * f, a.ground + (a.trunkTop.y - a.ground) * f)
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.8f), pal.cyan.copy(alpha = 0.4f), Color.Transparent), center = p, radius = 40f), radius = 40f, center = p, blendMode = pal.glow)
    }

    // Limbs, then the crown's body, then the leaf clusters (data), each breathing a little.
    a.limbs.forEach { (p, wd) -> drawPath(p, pal.limb, style = Stroke(width = wd.coerceAtLeast(1.2f), cap = StrokeCap.Round)) }
    drawPath(a.limbEnergy, pal.cyan.copy(alpha = 0.45f * glow), style = Stroke(width = 1.8f, cap = StrokeCap.Round), blendMode = pal.glow)
    // The crown's inner light, then its luminous body of leaves (the tree itself, not data).
    a.crownGlows.forEach { (c, col, r) ->
        drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.22f * glow * pal.glowScale), Color.Transparent), center = c, radius = r), radius = r, center = c, blendMode = pal.glow)
    }
    val sway = sin(t) * w * 0.004f
    a.foliage.forEachIndexed { i, (p, c) -> translate(left = sway * (1 + i * 0.3f)) { drawPath(p, c.copy(alpha = 0.62f)) } }
    a.clusters.forEach { cl ->
        val dx = sin(t + cl.phase) * w * 0.004f
        val cur = cl.cluster.current
        val haloA = (if (cur) 0.55f else 0.28f) * (if (cl.cluster.state == LeafState.LOW_ACTIVITY) 0.4f else 1f) * glow * pal.glowScale
        drawCircle(Brush.radialGradient(listOf(cl.color.copy(alpha = haloA), Color.Transparent), center = cl.anchor, radius = cl.radius * 2.4f),
            radius = cl.radius * 2.4f, center = Offset(cl.anchor.x + dx, cl.anchor.y), blendMode = pal.glow)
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
                drawCircle(Brush.radialGradient(listOf(c.color.copy(alpha = 0.55f * pulse * pal.glowScale), Color.Transparent), center = c.center, radius = c.size * 4f),
                    radius = c.size * 4f, center = c.center, blendMode = pal.glow)
                drawPath(c.gem, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.95f), c.color, c.color.copy(alpha = 0.75f)),
                    startY = c.center.y - c.size * 1.5f, endY = c.center.y + c.size * 1.9f))
                drawLine(Color.White.copy(alpha = 0.6f), Offset(c.center.x, c.center.y - c.size * 1.4f), Offset(c.center.x, c.center.y + c.size * 1.6f), strokeWidth = 1.2f)
                drawLine(Brush.verticalGradient(listOf(c.color.copy(alpha = 0.5f * pulse), Color.Transparent), startY = c.center.y + c.size * 1.9f, endY = c.center.y + c.size * 6f),
                    Offset(c.center.x, c.center.y + c.size * 1.9f), Offset(c.center.x, c.center.y + c.size * 6f), strokeWidth = 2f)
            }
        }
    }

    focus?.let { drawFocus(a, it, glow, pal) }

    // Floating motes: slow, few; their count follows the tree's mood.
    a.motes.forEachIndexed { i, (p, c, ph) ->
        val f = ((t / 6.28f) * 0.25f + ph) % 1f
        val pos = Offset(p.x + sin(t + i) * 8f, p.y - f * h * 0.08f)
        val al = sin(f * PI.toFloat()) * 0.8f
        drawCircle(c.copy(alpha = 0.25f * al), radius = 6f, center = pos, blendMode = pal.glow)
        drawCircle(c.copy(alpha = al), radius = 1.6f, center = pos)
    }
}

/** Lights the part of the tree an area shapes, so the picture is learnt by reading it. */
private fun DrawScope.drawFocus(a: TreeArt, area: com.riyo.app.domain.life.LifeArea, glow: Float, pal: TrioPalette) {
    val ring = pal.gold.copy(alpha = 0.45f + 0.4f * glow)
    fun around(c: Offset, r: Float) = drawCircle(ring, radius = r, center = c, style = Stroke(width = 3f))
    when (area) {
        // Rest is the light travelling along the roots: trace those paths.
        com.riyo.app.domain.life.LifeArea.REST -> a.rootTrails.forEach { pts ->
            pts.forEachIndexed { i, p -> if (i % 4 == 0) drawCircle(ring, radius = 3.5f, center = p) }
        }
        com.riyo.app.domain.life.LifeArea.RHYTHM -> {
            a.roots.forEach { (p, wd) -> drawPath(p, ring, style = Stroke(width = wd * 0.9f, cap = StrokeCap.Round)) }
            drawPath(a.trunk, ring, style = Stroke(width = 3f))
        }
        com.riyo.app.domain.life.LifeArea.MOVEMENT, com.riyo.app.domain.life.LifeArea.ATTENTION -> a.clusters.forEach { around(it.anchor, it.radius * 1.4f) }
        com.riyo.app.domain.life.LifeArea.CONNECTION -> {
            a.clusters.filter { it.cluster.domain == Domain.RELATIONSHIPS }.forEach { around(it.anchor, it.radius * 1.4f) }
            a.crystals.filter { it.crystal.hue == CrystalHue.PINK }.forEach { around(it.center, it.size * 2.6f) }
        }
        com.riyo.app.domain.life.LifeArea.MOMENTS -> a.crystals.forEach { around(it.center, it.size * 2.6f) }
    }
}
