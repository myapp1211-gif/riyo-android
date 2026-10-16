package com.riyo.app.ui.dio.freeze

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.riyo.app.domain.engine.dio.world.DioAreaSummary
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.domain.model.SpaceIds
import com.riyo.app.ui.components.glyph
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.design.RiyoGlyphs
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.sin

/*
 * DIO FREEZE — THE DIGITAL WORLD: an illuminated organic tree, drawn in code.
 *
 * A trunk rises from the bottom; branches curve out to one leaf per area at a STABLE place (DioTreeLayout). A leaf's
 * glow = DioAreaSummary.activityLevel (AreaActivityGlow); a small number = needsMeCount, only when > 0 (AreaBadge);
 * a leaf with nothing kept and nothing open is dim. Uncertainty is never drawn as certainty: an area Riyo couldn't
 * fully observe has a dashed ring (and no glow when not observed at all), and the tree carries a "Coverage incomplete"
 * overlay when anything in the period was not observed.
 *
 * Motion: one entrance (branches grow, glows fade in). The only repeating motion is a slow breath on leaves with
 * HAPPENING situations, drawn at 10 fps, only while the tree is on screen and the screen is RESUMED, stretched by the
 * animator duration scale and off entirely when animations are off. Only the draw phase repeats (no recomposition).
 */

/** An area's glyph: the default area's own sign; custom areas use the Spaces sign. */
fun dioAreaGlyph(areaId: String): RiyoGlyph = SpaceIds.defaultOf(areaId)?.glyph() ?: RiyoGlyphs.Spaces

/** Spoken description of a leaf (real counts; never "quiet"). */
fun dioLeafDescription(a: DioAreaSummary): String = buildString {
    append(a.label); append(". ")
    val parts = buildList {
        if (a.needsMeCount > 0) add("${a.needsMeCount} in Needs me")
        if (a.happening > 0) add("${a.happening} happening")
        if (a.settledRecentCount > 0) add("${a.settledRecentCount} settled recently")
    }
    if (parts.isEmpty()) append("No open or recently settled situations.") else append(parts.joinToString(", ") + ".")
    DioCoverageText.areaLine(a.coverage)?.let { append(" "); append(it) }
}

@Composable
private fun animatorScale(): Float {
    val ctx = LocalContext.current
    return remember {
        runCatching { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }
            .getOrDefault(1f)
    }
}

@Composable
fun DigitalWorld(
    areas: List<DioAreaSummary>,
    onOpen: (DioAreaSummary, WorldTransition.Origin) -> Unit,
    modifier: Modifier = Modifier,
    coverageIncomplete: Boolean = areas.any(AreaGlowRule::uncertain),
) {
    val c = DioFreezeTheme.colors
    val scale = animatorScale()
    val still = scale == 0f
    val layout = remember(areas.map { it.areaId }) { DioTreeLayout.layout(areas.map { it.areaId }) }

    // One entrance.
    val grow = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) { if (!still) grow.animateTo(1f, tween((DioFreezeMotion.ENTER * scale).toInt(), easing = FastOutSlowInEasing)) }

    // The gated breath (HAPPENING leaves only).
    val breath = remember { mutableFloatStateOf(0f) }
    var onScreen by remember { mutableStateOf(false) }
    val breathing = !still && areas.any(AreaGlowRule::breathes)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(breathing, onScreen) {
        if (!breathing || !onScreen) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val period = (DioFreezeMotion.BREATH * scale).toLong().coerceAtLeast(DioFreezeMotion.BREATH.toLong())
            val start = System.currentTimeMillis()
            while (isActive) {
                breath.floatValue = ((System.currentTimeMillis() - start) % period) / period.toFloat()
                delay(DioFreezeMotion.BREATH_FRAME_MS)
            }
        }
    }

    val density = LocalDensity.current
    BoxWithConstraints(
        modifier.fillMaxWidth()
            .onGloballyPositioned { val b = it.boundsInWindow(); onScreen = b.height > 1f && b.width > 1f }
            .semantics {
                contentDescription = "Your digital world: ${areas.size} areas." + if (coverageIncomplete) " ${DioCoverageText.TREE}." else ""
            },
    ) {
        val wDp = maxWidth
        val hDp = wDp * layout.heightRatio
        val k = DioTreeLayout.scale(wDp.value)
        val node = (DioTreeLayout.NODE_DP * k).dp.coerceAtLeast(44.dp)
        Box(Modifier.fillMaxWidth().height(hDp)) {
            Canvas(Modifier.fillMaxSize().clearAndSetSemantics { }) {
                drawTree(layout, areas, c, grow.value, k)
            }
            areas.forEachIndexed { i, a -> key(a.areaId) {
                val leaf = layout.leaves[i]
                val box = DioTreeLayout.hitBox(leaf, wDp.value)
                val hue = c.area(a.areaId)
                var originBox by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
                Column(
                    Modifier.offset(box[0].dp, box[1].dp).size((box[2] - box[0]).dp, (box[3] - box[1]).dp)
                        .alpha(0.25f + 0.75f * grow.value)
                        .onGloballyPositioned { originBox = it.boundsInRoot() }
                        .clip(DioFreezeShape.row)
                        .clickable(role = Role.Button, onClickLabel = "Open ${a.label}") {
                            val o = WorldTransition.Origin(originBox.center.x, originBox.top + with(density) { (DioTreeLayout.LEAF_ABOVE_DP * k).dp.toPx() }, hue)
                            WorldTransition.record(o)
                            onOpen(a, o)
                        }
                        .semantics(mergeDescendants = true) { contentDescription = dioLeafDescription(a) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(((DioTreeLayout.LEAF_ABOVE_DP * k).dp - node / 2).coerceAtLeast(0.dp)))
                    Box(contentAlignment = Alignment.Center) {
                        AreaActivityGlow(a, hue, node, breath = { breath.floatValue })
                        AreaNode(a, node)
                        Box(Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-4).dp)) { AreaBadge(a.needsMeCount) }
                    }
                    // A canvas-tinted backing so a branch passing behind the label never cuts through the word.
                    Text(a.label, style = DioFreezeType.meta, color = if (AreaGlowRule.dim(a)) c.inkFaint else c.ink,
                        maxLines = 1, softWrap = false, textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 4.dp).wrapContentWidth(unbounded = true).clip(DioFreezeShape.pill)
                            .background(c.canvas.copy(alpha = 0.72f)).padding(horizontal = 6.dp))
                }
            } }
            if (coverageIncomplete) TreeCoverageOverlay(Modifier.align(Alignment.BottomStart).padding(DioFreezeSpace.tight))
        }
    }
}

/** The tree's coverage-incomplete overlay: dashed pill, a sign and words (never colour alone). */
@Composable
private fun TreeCoverageOverlay(modifier: Modifier) {
    val c = DioFreezeTheme.colors
    Row(
        modifier.clip(DioFreezeShape.pill).background(c.coverageContainer.copy(alpha = 0.6f))
            .drawBehind {
                drawRoundRect(c.coverage, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
                    style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
            }
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(RiyoGlyphs.Offline.vector, contentDescription = null, tint = c.coverageInk, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(6.dp))
        Text(DioCoverageText.TREE, style = DioFreezeType.meta, color = c.coverageInk)
    }
}

/** A leaf's node: a glass circle tinted with the area hue, the area's sign; dashed ring when coverage is incomplete. */
@Composable
fun AreaNode(area: DioAreaSummary, size: Dp, modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    val hue = c.area(area.areaId)
    val dim = AreaGlowRule.dim(area)
    val unseen = area.coverage == DioCoverage.NOT_OBSERVED
    Box(
        modifier.size(size).clip(CircleShape)
            .background(Brush.radialGradient(listOf(hue.copy(alpha = if (dim || unseen) 0.10f else 0.34f), c.canvas.copy(alpha = 0.85f))))
            .drawBehind {
                val r = this.size.minDimension / 2f - 1.dp.toPx()
                if (AreaGlowRule.uncertain(area)) drawCircle(hue.copy(alpha = 0.8f), r, style = Stroke(1.4.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
                else drawCircle(hue.copy(alpha = if (dim) 0.30f else 0.70f), r, style = Stroke(1.2.dp.toPx()))
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(dioAreaGlyph(area.areaId).vector, contentDescription = null, tint = if (dim || unseen) c.inkFaint else hue, modifier = Modifier.size(size * 0.46f))
    }
}

/** The small Needs-me count on a leaf. Draws nothing when the count is 0 (AreaBadgeRule). */
@Composable
fun AreaBadge(needsMeCount: Int, modifier: Modifier = Modifier) {
    val text = AreaBadgeRule.text(needsMeCount) ?: return
    val c = DioFreezeTheme.colors
    Box(
        modifier.size(width = if (text.length > 1) 24.dp else 18.dp, height = 18.dp).clip(DioFreezeShape.pill).background(c.badge)
            .border(1.5.dp, c.canvas, DioFreezeShape.pill).clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) { Text(text, style = DioFreezeType.badge, color = c.onBadge, maxLines = 1) }
}

/**
 * The glow behind a leaf: opacity and radius from activityLevel (AreaGlowRule); none when the area was not observed.
 * Leaves with HAPPENING situations breathe gently ([breath] 0..1, read only in the draw phase).
 */
@Composable
fun AreaActivityGlow(area: DioAreaSummary, hue: Color, nodeSize: Dp, breath: () -> Float = { 0f }) {
    val alpha = AreaGlowRule.alpha(area.activityLevel, area.coverage)
    if (alpha <= 0f) return
    val breathes = AreaGlowRule.breathes(area)
    Canvas(Modifier.size(nodeSize).clearAndSetSemantics { }) {
        val b = if (breathes) 0.88f + 0.12f * sin(2 * PI * breath()).toFloat() else 1f
        val r = this.size.minDimension / 2f * AreaGlowRule.radiusFactor(area.activityLevel) * (if (breathes) 0.97f + 0.06f * b else 1f)
        drawCircle(Brush.radialGradient(listOf(hue.copy(alpha = alpha * b), hue.copy(alpha = alpha * 0.25f * b), Color.Transparent), center = center, radius = r),
            radius = r, center = center)
    }
}

/** Trunk, roots, branches and leaf blades. Static apart from the entrance ([grow]). */
private fun DrawScope.drawTree(layout: TreeLayout, areas: List<DioAreaSummary>, c: DioFreezeColors, grow: Float, k: Float) {
    val w = size.width
    val base = Offset(w * 0.5f, size.height)
    val top = Offset(w * 0.5f, layout.trunkTopY * w)
    val trunkLen = (base.y - top.y)
    val growTop = Offset(top.x, base.y - trunkLen * grow.coerceIn(0f, 1f))

    // Ground glow and roots.
    drawCircle(Brush.radialGradient(listOf(c.energy.copy(alpha = if (c.isDark) 0.16f else 0.12f), Color.Transparent), center = base, radius = w * 0.45f),
        radius = w * 0.45f, center = base)
    for (s in listOf(-1f, 1f)) {
        val root = Path().apply { moveTo(base.x, base.y - 6.dp.toPx() * k); quadraticTo(base.x + s * w * 0.06f, base.y - 2.dp.toPx(), base.x + s * w * 0.16f, base.y) }
        drawPath(root, c.bark, style = Stroke(4.dp.toPx() * k, cap = StrokeCap.Round))
    }

    // Tapered trunk with a slight sway.
    val baseHalf = 11.dp.toPx() * k; val topHalf = 3.dp.toPx() * k
    val trunk = Path().apply {
        moveTo(base.x - baseHalf, base.y)
        cubicTo(base.x - baseHalf * 0.6f, base.y - trunkLen * 0.35f, growTop.x + w * 0.03f, growTop.y + trunkLen * 0.35f * grow, growTop.x - topHalf, growTop.y)
        lineTo(growTop.x + topHalf, growTop.y)
        cubicTo(growTop.x + w * 0.035f + topHalf, growTop.y + trunkLen * 0.35f * grow, base.x + baseHalf * 0.6f, base.y - trunkLen * 0.35f, base.x + baseHalf, base.y)
        close()
    }
    drawPath(trunk, Brush.verticalGradient(listOf(c.barkLit, c.bark), startY = growTop.y, endY = base.y))
    // A lit seam up the trunk: the energy rising.
    drawLine(c.energy.copy(alpha = 0.35f * grow), Offset(base.x, base.y - 4.dp.toPx()), growTop, strokeWidth = 1.2.dp.toPx() * k, cap = StrokeCap.Round)

    // Branches and blades.
    areas.forEachIndexed { i, a ->
        val leaf = layout.leaves[i]
        val p = Offset(leaf.x * w, leaf.y * w)
        val attachY = p.y.coerceIn(top.y, base.y - trunkLen * 0.25f)
        val attach = Offset(base.x + w * 0.02f * ((attachY - top.y) / trunkLen), attachY + 18.dp.toPx() * k)
        val end = Offset(attach.x + (p.x - attach.x) * grow, attach.y + (p.y - attach.y) * grow)
        val ctrl = Offset(attach.x + (end.x - attach.x) * 0.15f, end.y + (attach.y - end.y) * 0.15f)
        val hue = c.area(a.areaId)
        val dim = AreaGlowRule.dim(a)
        val unseen = a.coverage == DioCoverage.NOT_OBSERVED
        val path = Path().apply { moveTo(attach.x, attach.y); quadraticTo(ctrl.x, ctrl.y, end.x, end.y) }
        val width = (1.6f + 2.4f * a.activityLevel.coerceIn(0f, 1f)) * k
        drawPath(path, c.bark, style = Stroke(width.dp.toPx() + 1.dp.toPx(), cap = StrokeCap.Round,
            pathEffect = if (unseen) PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())) else null))
        if (!dim && !unseen) drawPath(path, hue.copy(alpha = 0.25f + 0.45f * a.activityLevel.coerceIn(0f, 1f)), style = Stroke(width.dp.toPx() * 0.5f, cap = StrokeCap.Round))

        // The leaf blade behind the node, pointing away from the branch.
        if (grow > 0.6f) {
            val angle = atan2(p.y - ctrl.y, p.x - ctrl.x) * 180f / PI.toFloat()
            val len = 46.dp.toPx() * k; val half = 15.dp.toPx() * k
            rotate(angle + 90f, pivot = p) {
                val blade = Path().apply {
                    moveTo(p.x, p.y + len * 0.35f)
                    quadraticTo(p.x - half * 1.6f, p.y - len * 0.15f, p.x, p.y - len * 0.75f)
                    quadraticTo(p.x + half * 1.6f, p.y - len * 0.15f, p.x, p.y + len * 0.35f)
                    close()
                }
                val a0 = if (dim || unseen) 0.08f else 0.16f + 0.30f * a.activityLevel.coerceIn(0f, 1f)
                drawPath(blade, Brush.verticalGradient(listOf(hue.copy(alpha = a0), hue.copy(alpha = a0 * 0.3f)), startY = p.y - len * 0.75f, endY = p.y + len * 0.35f))
                drawPath(blade, hue.copy(alpha = if (dim || unseen) 0.18f else 0.45f), style = Stroke(1.dp.toPx(),
                    pathEffect = if (AreaGlowRule.uncertain(a)) PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())) else null))
            }
        }
    }
}

/**
 * WORLD TRANSITION: from a tree leaf into its area, spatially. The leaf records where it was ([Origin], root
 * coordinates + hue) when tapped; the area screen applies [worldEnter], which grows the page out of that point
 * (scale + circular reveal centred on the leaf) instead of a standard page slide. One run per entry; instant when
 * animations are off. Works with the existing NavHost (no shared-element host needed).
 */
object WorldTransition {
    data class Origin(val x: Float, val y: Float, val hue: Color)

    /** The last leaf the user opened (in memory only; nothing is stored). */
    var lastOrigin: Origin? by mutableStateOf(null)
        private set

    fun record(origin: Origin) { lastOrigin = origin }

    /** Pure: the reveal radius for progress t (0..1) in a page of w × h, from the origin point. */
    fun revealRadius(t: Float, origin: Offset, w: Float, h: Float): Float {
        val far = listOf(Offset(0f, 0f), Offset(w, 0f), Offset(0f, h), Offset(w, h)).maxOf { (it - origin).getDistance() }
        return far * t.coerceIn(0f, 1f)
    }
}

/** Grows this page out of [WorldTransition.lastOrigin]: scale 0.92 → 1 around the leaf + circular reveal + fade. */
@Composable
fun Modifier.worldEnter(): Modifier {
    val origin = WorldTransition.lastOrigin
    val scale = animatorScale()
    val t = remember { Animatable(if (origin == null || scale == 0f) 1f else 0f) }
    LaunchedEffect(Unit) { if (t.value < 1f) t.animateTo(1f, tween((DioFreezeMotion.TRANSITION * scale).toInt(), easing = FastOutSlowInEasing)) }
    var pageOffset by remember { mutableStateOf(Offset.Zero) }
    return this
        .onGloballyPositioned { pageOffset = it.boundsInRoot().topLeft }
        .graphicsLayer {
            val p = t.value
            if (origin != null && p < 1f && size.width > 0f && size.height > 0f) {
                val o = Offset(origin.x - pageOffset.x, origin.y - pageOffset.y)
                transformOrigin = TransformOrigin((o.x / size.width).coerceIn(0f, 1f), (o.y / size.height).coerceIn(0f, 1f))
                scaleX = 0.92f + 0.08f * p; scaleY = scaleX
                alpha = 0.35f + 0.65f * p
                clip = true
                shape = GenericShape { s, _ -> addOval(Rect(center = o, radius = WorldTransition.revealRadius(p, o, s.width, s.height).coerceAtLeast(1f))) }
            }
        }
}
