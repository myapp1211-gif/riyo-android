package com.riyo.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riyo.app.domain.behaviour.SrioText
import com.riyo.app.domain.engine.AreaNode
import com.riyo.app.domain.engine.AreaState
import com.riyo.app.domain.engine.SpaceVolume
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.ui.design.RiyoIcon
import com.riyo.app.ui.design.RiyoIconTile
import com.riyo.app.ui.design.reducedMotion
import com.riyo.app.ui.theme.RiyoTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/*
 * THE DIGITAL LIFE ORBIT — your areas around one quiet core. Size is how much happened; glow is how
 * alive it is now; a warm ring is something that needs you; quiet areas sit dim and still. Touch an
 * area (or drag across the orbit) and it comes forward while the rest recede. Every node comes from
 * the real counts; nothing pulses that isn't happening.
 */

@Composable
private fun AreaNode.tint(): Color = lens.tint()

/** Where each node sits: evenly round an ellipse, first area at the top, in the areas' stable order. */
internal fun orbitPositions(n: Int, w: Float, h: Float): List<Offset> {
    if (n == 0) return emptyList()
    val cx = w / 2f; val cy = h / 2f
    val rx = w * 0.36f; val ry = h * 0.36f
    return (0 until n).map { i ->
        val a = -PI / 2 + 2 * PI * i / n
        Offset(cx + (rx * cos(a)).toFloat(), cy + (ry * sin(a)).toFloat())
    }
}

@Composable
internal fun DigitalOrbit(nodes: List<AreaNode>, focus: String?, onFocus: (String?) -> Unit, onOpen: (AreaNode) -> Unit) {
    val c = RiyoTheme.colors
    val still = reducedMotion()
    val shown = nodes.filter { it.state != AreaState.EMPTY }
    var started by remember { mutableStateOf(still) }
    val grow by animateFloatAsState(if (started) 1f else 0f, tween(1200, easing = FastOutSlowInEasing), label = "orbit")
    LaunchedEffect(Unit) { started = true }
    // Motion only where something is happening: an attention ring breathes, active nodes glow softly. All still otherwise.
    val anyAlive = shown.any { it.state == AreaState.ATTENTION || it.state == AreaState.ACTIVE }
    val breath = if (still || !anyAlive) remember { mutableStateOf(0.5f) } else rememberInfiniteTransition(label = "alive")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Reverse), label = "breath")
    val pickNow by rememberUpdatedState(onFocus)
    val density = LocalDensity.current

    BoxWithConstraints(Modifier.fillMaxWidth().height(360.dp)
        .semantics { contentDescription = "Your digital life as an orbit of ${shown.size} areas. " + shown.joinToString(". ") { a11y(it) } }) {
        val w = with(density) { maxWidth.toPx() }; val h = with(density) { maxHeight.toPx() }
        val pos = remember(shown.size, w, h) { orbitPositions(shown.size, w, h) }
        fun nodeSize(n: AreaNode): Dp = (34 + 26 * n.weight).dp
        // Drag across the orbit: the area under your finger comes forward.
        Box(Modifier.fillMaxSize().pointerInput(shown.map { it.id }) {
            detectDragGestures { change, _ ->
                val p = change.position
                pos.indices.minByOrNull { hypot(pos[it].x - p.x, pos[it].y - p.y) }
                    ?.takeIf { hypot(pos[it].x - p.x, pos[it].y - p.y) < size.width * 0.16f }?.let { pickNow(shown[it].id) }
            }
        })
        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(w / 2f, h / 2f)
            // The core: Riyo, quiet light.
            drawCircle(Brush.radialGradient(listOf(c.teal.copy(alpha = if (c.isDark) 0.28f else 0.18f), Color.Transparent), center = center, radius = w * 0.2f),
                radius = w * 0.2f, center = center)
            drawCircle(c.chartTrack.copy(alpha = 0.5f), radius = w * 0.36f, center = center, style = Stroke(1.dp.toPx()))
            shown.forEachIndexed { i, n ->
                val p = pos[i]
                val recede = if (focus != null && focus != n.id) 0.3f else 1f
                val strength = when (n.state) { AreaState.ATTENTION -> 0.55f; AreaState.ACTIVE -> 0.45f; AreaState.STEADY -> 0.22f; else -> 0.08f }
                // A thread of light from the core, as strong as the area is alive.
                val end = Offset(center.x + (p.x - center.x) * grow, center.y + (p.y - center.y) * grow)
                drawLine(c.teal.copy(alpha = strength * recede), center, end, strokeWidth = (0.8f + 2.2f * n.weight).dp.toPx())
                if (n.state == AreaState.ATTENTION || n.state == AreaState.ACTIVE) {
                    val r = nodeSize(n).toPx() / 2 + (8 + 8 * breath.value).dp.toPx()
                    val col = if (n.state == AreaState.ATTENTION) c.attention else c.teal
                    drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.35f * recede), Color.Transparent), center = p, radius = r), radius = r, center = p)
                }
            }
            drawCircle(c.teal.copy(alpha = 0.9f), radius = 5.dp.toPx(), center = center)
            drawCircle(c.textPrimary.copy(alpha = 0.9f), radius = 2.dp.toPx(), center = center)
        }
        Text("Riyo", style = MaterialTheme.typography.labelSmall, color = c.textMuted,
            modifier = Modifier.align(Alignment.Center).offset(y = 16.dp))
        shown.forEachIndexed { i, n ->
            val size = nodeSize(n)
            val p = pos[i]
            val on = focus == n.id
            val recede by animateFloatAsState(if (focus != null && !on) 0.35f else 1f, tween(280), label = "recede")
            val lift by animateFloatAsState(if (on) 1.18f else 1f, tween(280, easing = FastOutSlowInEasing), label = "lift")
            val dim = when (n.state) { AreaState.QUIET -> 0.45f; AreaState.STEADY -> 0.85f; else -> 1f }
            Column(Modifier.offset(x = with(density) { p.x.toDp() } - 44.dp, y = with(density) { p.y.toDp() } - size / 2)
                .width(88.dp).alpha(recede * dim * (0.3f + 0.7f * grow)), horizontalAlignment = Alignment.CenterHorizontally) {
                Box {
                Box(Modifier.size(size).scale(lift).clip(CircleShape)
                    .background(c.background).background(Brush.radialGradient(listOf(n.tint().copy(alpha = if (c.isDark) 0.38f else 0.26f), c.surface)))
                    .then(if (n.state == AreaState.ATTENTION) Modifier.border(2.dp, c.attention, CircleShape)
                        else if (on) Modifier.border(1.5.dp, n.tint(), CircleShape) else Modifier.border(1.dp, c.divider, CircleShape))
                    .semantics { selected = on; contentDescription = a11y(n) }
                    .clickable(role = Role.Button, onClickLabel = if (on) "Open ${n.label}" else "Focus ${n.label}") { if (on) onOpen(n) else onFocus(n.id) },
                    contentAlignment = Alignment.Center) {
                    RiyoIcon(n.lens.glyph(), n.tint(), size = size * 0.5f)
                }
                // Its notification count, read at a glance: a small pill of the orbit, not an Android badge.
                // Volume is not importance: the warm ring (needs you) is what says this area matters now.
                if (n.count > 0) Text(com.riyo.app.domain.engine.NotificationSignal.compact(n.count), style = MaterialTheme.typography.labelSmall,
                    color = if (n.state == AreaState.ATTENTION) c.textPrimary else c.textSecondary,
                    modifier = Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-4).dp).clip(CircleShape)
                        .background(c.surface).border(1.dp, if (n.state == AreaState.ATTENTION) c.attention.copy(alpha = 0.7f) else c.divider, CircleShape)
                        .padding(horizontal = 6.dp, vertical = 1.dp).clearAndSetSemantics { })
                }
                Text(n.label, style = MaterialTheme.typography.labelSmall, color = if (on) c.textPrimary else c.textSecondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

internal fun a11y(n: AreaNode): String = buildString {
    append(n.label); append(", ${n.state.label}")
    n.primary?.let { append(", $it") }
    append(", ${n.count} notification${if (n.count == 1) "" else "s"}")
    if (n.needs > 0) append(", ${n.needs} need${if (n.needs == 1) "s" else ""} you")
}

/** The focused area, in place: what is happening there, its activity signature, and the way in. */
@Composable
internal fun AreaFocus(n: AreaNode, period: SpioPeriod, onOpen: () -> Unit, onClose: () -> Unit, onQuiet: () -> Unit, onDecline: () -> Unit) {
    val c = RiyoTheme.colors
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
        .background(Brush.linearGradient(listOf(n.tint().copy(alpha = if (c.isDark) 0.18f else 0.12f), c.surface.copy(alpha = 0.6f))))
        .padding(18.dp).animateContentSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RiyoIconTile(n.lens.glyph(), n.tint(), size = 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(n.label.uppercase(), style = MaterialTheme.typography.labelLarge, color = c.textPrimary, letterSpacing = 1.4.sp)
                if (n.state != AreaState.ATTENTION) Text(n.state.label.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelMedium, color = c.textMuted)
            }
            TextButton(onClick = onClose) { Text("Close", color = c.textSecondary) }
        }
        n.primary?.let { Text(it, style = MaterialTheme.typography.titleLarge, color = c.textPrimary, modifier = Modifier.padding(top = 10.dp)) }
        if (n.needs > 0) Text("${n.needs} need${if (n.needs == 1) "s" else ""} you", style = MaterialTheme.typography.titleSmall, color = c.attention, modifier = Modifier.padding(top = 2.dp))
        n.lens.lens?.takeIf { it != n.primary }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp)) }
        Text("${n.count} notification${if (n.count == 1) "" else "s"} ${if (period == SpioPeriod.TODAY) "today" else "this week"}",
            style = MaterialTheme.typography.labelMedium, color = c.textMuted, modifier = Modifier.padding(top = 6.dp))
        ActivitySignature(n.activity, n.tint(), period, Modifier.padding(top = 12.dp).fillMaxWidth().height(40.dp))
        n.peak?.let { (a, b) -> Text("Most active around ${SrioText.window(a, b)}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp)) }
        if (n.lens.volume != SpaceVolume.SMART) Text(n.lens.volume.detail, style = MaterialTheme.typography.labelMedium, color = c.teal, modifier = Modifier.padding(top = 6.dp))
        if (n.lens.suggestQuiet) QuietSuggestion(n.lens, onQuiet, onDecline)
        com.riyo.app.ui.design.RiyoPrimaryButton("Open ${n.label}", onOpen, Modifier.padding(top = 12.dp))
    }
}

/** An area's activity: hours of today, or the last 7 days. Real counts only; the latest is lit. */
@Composable
internal fun ActivitySignature(values: List<Int>, tint: Color, period: SpioPeriod, modifier: Modifier) {
    val c = RiyoTheme.colors
    val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
    val nowHour = java.time.LocalTime.now().hour
    Canvas(modifier.semantics { contentDescription = (if (period == SpioPeriod.TODAY) "Activity by hour today: " else "Activity by day this week: ") + values.joinToString(", ") }) {
        val n = values.size.coerceAtLeast(1)
        val w = size.width / n
        values.forEachIndexed { i, v ->
            val bh = if (v <= 0) 1.5.dp.toPx() else size.height * (0.15f + 0.85f * v / max)
            val latest = if (period == SpioPeriod.TODAY) i == nowHour else i == values.lastIndex
            drawRoundRect(if (v <= 0) c.chartTrack.copy(alpha = 0.35f) else tint.copy(alpha = if (latest) 1f else 0.55f), Offset(i * w + w * 0.18f, size.height - bh), Size(w * 0.64f, bh), CornerRadius(w))
        }
    }
}

/** One area in "Your areas": its meaning first, its activity as a line, its state in its treatment (not in words). */
@Composable
internal fun AreaRow(n: AreaNode, period: SpioPeriod, onOpen: () -> Unit) {
    val c = RiyoTheme.colors
    val dim = when (n.state) { AreaState.QUIET, AreaState.EMPTY -> 0.5f; AreaState.STEADY -> 0.85f; else -> 1f }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClickLabel = "Open ${n.label}", onClick = onOpen)
        .semantics { contentDescription = a11y(n) }.padding(horizontal = 4.dp, vertical = 10.dp).alpha(dim),
        verticalAlignment = Alignment.CenterVertically) {
        Box {
            RiyoIconTile(n.lens.glyph(), n.tint(), size = 40.dp)
            if (n.state == AreaState.ATTENTION) Box(Modifier.align(Alignment.TopEnd).size(10.dp).clip(CircleShape).background(c.attention).border(1.5.dp, c.background, CircleShape))
            else if (n.state == AreaState.ACTIVE) Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(CircleShape).background(c.teal).border(1.5.dp, c.background, CircleShape))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(n.label, style = MaterialTheme.typography.titleSmall, color = c.textPrimary, modifier = Modifier.weight(1f, fill = false))
                if (n.needs > 0) Text("  ${n.needs} need${if (n.needs == 1) "s" else ""} you", style = MaterialTheme.typography.labelMedium, color = c.attention)
            }
            Text(listOfNotNull(n.primary, "${n.count} notification${if (n.count == 1) "" else "s"}").joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            ActivitySignature(n.activity, n.tint(), period, Modifier.padding(top = 6.dp).fillMaxWidth().height(14.dp))
        }
    }
}

/** Small pills for areas: needs you (warm) or quiet (dim). Tap to open. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AreaPills(nodes: List<AreaNode>, warm: Boolean, onOpen: (AreaNode) -> Unit) {
    val c = RiyoTheme.colors
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        nodes.forEach { n ->
            Row(Modifier.heightIn(min = 40.dp).clip(CircleShape).background(if (warm) c.attention.copy(alpha = 0.14f) else c.surfaceMuted.copy(alpha = 0.6f))
                .clickable(role = Role.Button, onClickLabel = "Open ${n.label}") { onOpen(n) }
                .semantics { contentDescription = a11y(n) }
                .padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                RiyoIconTile(n.lens.glyph(), n.tint(), size = 26.dp)
                Spacer(Modifier.width(8.dp))
                Text(n.label, style = MaterialTheme.typography.labelLarge, color = if (warm) c.textPrimary else c.textSecondary)
                if (warm) Text("  ${n.needs}", style = MaterialTheme.typography.labelLarge, color = c.attention, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** An EXPLORE line: a glyph, a title, a meaning. Compact, no card. */
@Composable
internal fun ExploreRow(glyph: com.riyo.app.ui.design.RiyoGlyph, tint: Color, title: String, sub: String, onClick: () -> Unit) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClickLabel = "Open $title", onClick = onClick)
        .padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        RiyoIconTile(glyph, tint, size = 36.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 2)
        }
        androidx.compose.material3.Icon(com.riyo.app.ui.design.RiyoIcons.ChevronRight, null, tint = c.textMuted, modifier = Modifier.size(18.dp))
    }
}
