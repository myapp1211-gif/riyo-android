package com.riyo.app.ui.dio

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.engine.AreaNode
import com.riyo.app.domain.engine.AreaState
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.ui.design.RiyoIcon
import com.riyo.app.ui.design.reducedMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * THE DIGITAL WORLD (prototype, D4). The user at the centre; each area is a place in their world with a STABLE
 * position (its geography does not move from day to day), drawn larger and lit when Riyo kept more there in the period.
 * Faint paths join the centre to each place: solid where something was kept, dashed where Riyo kept nothing in the
 * period. Something in progress gets a ring (shape, not only colour) and a bold label with a dot.
 *
 * No numbers on the map (the counts live in each place's spoken description), no looping motion (one entrance that
 * reduced-motion skips), no blur. Evolved from the rev 2.6 Digital Orbit (SpioMapUi.kt), which stays untouched.
 */

/** Width of a place (node + label); wide enough for "Entertainment" at the caption size. */
private val LABEL_W = 108.dp

/** Where each place sits: an irregular ring (alternating near/far) so the world reads organic, not a dial. */
internal fun dioWorldSlots(n: Int): List<Offset> = (0 until n).map { i ->
    val a = -PI / 2 + 2 * PI * i / n.coerceAtLeast(1) + (if (i % 2 == 0) 0.0 else 0.08)
    val r = if (n <= 4) 0.70 else if (i % 2 == 0) 0.80 else 0.58
    Offset(0.5f + (0.42 * r * cos(a)).toFloat(), 0.5f + (0.42 * r * sin(a)).toFloat())
}

/** Spoken description of a place: never "quiet" for an area with nothing kept (WR W-03 candidate wording). */
internal fun dioAreaDescription(n: AreaNode, period: SpioPeriod): String {
    val span = if (period == SpioPeriod.TODAY) "today" else "in the last 7 days"
    return buildString {
        append(n.label); append(". ")
        when {
            n.count == 0 -> append("No notifications kept $span.")
            else -> append("${n.count} notification${if (n.count == 1) "" else "s"} kept $span.")
        }
        if (n.state == AreaState.ACTIVE) append(" Something in progress or recent.")
    }
}

@Composable
fun DioWorldMap(areas: List<AreaNode>, period: SpioPeriod, onOpen: (AreaNode) -> Unit, modifier: Modifier = Modifier) {
    val c = DioTheme.colors
    val still = reducedMotion()
    var started by remember { mutableStateOf(still) }
    LaunchedEffect(Unit) { started = true }
    val grow by animateFloatAsState(if (started) 1f else 0f, tween(if (still) 0 else DioMotion.ENTER, easing = FastOutSlowInEasing), label = "dio-world")
    val density = LocalDensity.current
    val slots = remember(areas.size) { dioWorldSlots(areas.size) }
    val anyKept = areas.any { it.count > 0 }

    BoxWithConstraints(
        modifier.fillMaxWidth().height(DioSpace.world).clip(DioShape.world)
            .background(Brush.verticalGradient(listOf(c.worldTop, c.worldBottom)))
            .border(1.dp, c.hairline, DioShape.world)
            .semantics {
                contentDescription = "Your digital world: ${areas.size} areas around you. " +
                    (if (anyKept) "" else "Riyo kept no notifications ${if (period == SpioPeriod.TODAY) "today" else "in the last 7 days"}. ")
            },
    ) {
        val w = with(density) { maxWidth.toPx() }
        val h = with(density) { maxHeight.toPx() }
        fun nodeSize(n: AreaNode): Dp = if (n.count == 0) 40.dp else (42 + 26 * n.weight).dp
        Canvas(Modifier.fillMaxSize()) {
            // Two soft land masses: the world's ground. Static.
            drawCircle(c.landA, radius = w * 0.55f, center = Offset(w * 0.18f, h * 1.02f))
            drawCircle(c.landB, radius = w * 0.48f, center = Offset(w * 0.92f, h * 0.95f))
            val center = Offset(w / 2f, h / 2f)
            drawCircle(Brush.radialGradient(listOf(c.teal.copy(alpha = if (c.isDark) 0.30f else 0.20f), Color.Transparent), center = center, radius = w * 0.16f),
                radius = w * 0.16f, center = center)
            areas.forEachIndexed { i, n ->
                val p = Offset(slots[i].x * w, slots[i].y * h)
                val end = Offset(center.x + (p.x - center.x) * grow, center.y + (p.y - center.y) * grow)
                // A gentle curve, not a spoke: the control point leans sideways.
                val mid = Offset((center.x + end.x) / 2f + (end.y - center.y) * 0.18f, (center.y + end.y) / 2f - (end.x - center.x) * 0.18f)
                val path = Path().apply { moveTo(center.x, center.y); quadraticTo(mid.x, mid.y, end.x, end.y) }
                val alpha = when { n.state == AreaState.ACTIVE -> 0.55f; n.count > 0 -> 0.32f; else -> 0.20f }
                drawPath(path, c.teal.copy(alpha = alpha), style = Stroke(
                    width = (1f + 2f * n.weight).dp.toPx(),
                    pathEffect = if (n.count == 0) PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 5.dp.toPx())) else null,
                ))
                if (n.state == AreaState.ACTIVE && grow > 0.95f) {
                    val r = nodeSize(n).toPx() / 2 + 7.dp.toPx()
                    drawCircle(Brush.radialGradient(listOf(c.live.copy(alpha = 0.28f), Color.Transparent), center = p, radius = r + 10.dp.toPx()), radius = r + 10.dp.toPx(), center = p)
                    drawCircle(c.live.copy(alpha = 0.75f), radius = r, center = p, style = Stroke(1.5.dp.toPx()))
                }
            }
            drawCircle(c.teal, radius = 6.dp.toPx(), center = center)
            drawCircle(c.surfaceRaised, radius = 2.5.dp.toPx(), center = center)
        }
        Text("You", style = DioType.caption, color = c.inkSoft,
            modifier = Modifier.align(Alignment.Center).offset(y = 18.dp).clearAndSetSemantics { })
        // Two passes (integration fix, emulator pass): the places first, then every label on top, so a neighbouring
        // place never covers a label. Each label sits on a soft pill so a ring or path never runs through the text.
        for (labelPass in listOf(false, true)) areas.forEachIndexed { i, n ->
            val size = nodeSize(n)
            val px = slots[i].x * w
            val py = slots[i].y * h
            val tint = n.dioTint()
            val kept = n.count > 0
            val active = n.state == AreaState.ACTIVE
            val place = Modifier.offset(x = with(density) { px.toDp() } - LABEL_W / 2, y = with(density) { py.toDp() } - size / 2)
                .width(LABEL_W).defaultMinSize(minHeight = DioSpace.touch)
                .alpha((if (kept) 1f else 0.62f) * (0.2f + 0.8f * grow))
            Column(
                if (labelPass) place.clearAndSetSemantics { }
                else place.clip(DioShape.row)
                    .clickable(role = Role.Button, onClickLabel = "Open ${n.label}") { onOpen(n) }
                    .semantics(mergeDescendants = true) { contentDescription = dioAreaDescription(n, period) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (labelPass) Spacer(Modifier.size(size))
                else Box(
                    Modifier.size(size).clip(CircleShape)
                        .background(if (kept) Brush.radialGradient(listOf(tint.copy(alpha = if (c.isDark) 0.42f else 0.30f), c.surface))
                            else Brush.radialGradient(listOf(c.surface, c.surface)))
                        .border(1.dp, if (kept) tint.copy(alpha = 0.55f) else c.hairline, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { RiyoIcon(n.dioGlyph(), tint, size = size * 0.52f) }
                Row(Modifier.padding(top = 3.dp).alpha(if (labelPass) 1f else 0f).clip(DioShape.pill).background(c.worldTop.copy(alpha = 0.82f))
                    .padding(horizontal = 5.dp, vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (active) { Box(Modifier.size(6.dp).clip(CircleShape).background(c.live)); Spacer(Modifier.width(4.dp)) }
                    Text(n.label, style = DioType.caption.copy(fontWeight = if (active) FontWeight.Bold else FontWeight.Normal),
                        color = if (kept) c.ink else c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                }
            }
        }
    }
}
