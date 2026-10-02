package com.riyo.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.HorizonLayer
import com.riyo.app.domain.engine.HorizonView
import com.riyo.app.domain.engine.LiveEvent
import com.riyo.app.domain.engine.PulseLevel
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIconTile
import com.riyo.app.ui.design.reducedMotion
import com.riyo.app.ui.theme.RiyoTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * HOME 2.0 — THE ATTENTION SURFACE. Not a dashboard, not a list: a calm field with a pulse in the
 * middle and three rings of proximity around it. Now is closest, Next a little further, Later at the
 * edge. Points of light on the rings are real items. When nothing needs you the pulse is still and
 * the words say so. Swipe the field sideways to move through the horizon; tap the pulse for Now.
 */

/** The field itself. No card: it lives on the background. */
@Composable
internal fun AttentionSurface(v: HorizonView, layer: HorizonLayer, onLayer: (HorizonLayer) -> Unit) {
    val c = RiyoTheme.colors
    val calm = reducedMotion()
    val still = calm || v.pulse == PulseLevel.STILL
    // The pulse breathes only when something deserves you; its depth follows how much.
    val depth = when (v.pulse) { PulseLevel.STILL -> 0f; PulseLevel.GENTLE -> 0.35f; PulseLevel.PRESENT -> 0.65f; PulseLevel.STRONG -> 1f }
    val breath = if (still) remember { mutableStateOf(0.5f) } else rememberInfiniteTransition(label = "pulse")
        .animateFloat(0f, 1f, infiniteRepeatable(tween((4200 - 1600 * depth).toInt(), easing = LinearEasing), RepeatMode.Reverse), label = "breath")
    var started by remember { mutableStateOf(calm) }
    val appear by animateFloatAsState(if (started) 1f else 0f, tween(1100, easing = FastOutSlowInEasing), label = "appear")
    LaunchedEffect(Unit) { started = true }
    val warm by animateColorAsState(when (v.pulse) { PulseLevel.STRONG, PulseLevel.PRESENT -> c.sun; PulseLevel.GENTLE -> c.teal; PulseLevel.STILL -> c.aqua }, tween(800), label = "warm")
    val pickNow by rememberUpdatedState(onLayer)
    val ring = layer.ordinal

    Box(Modifier.fillMaxWidth().aspectRatio(1.25f)
        .semantics {
            contentDescription = v.description
            liveRegion = LiveRegionMode.Polite
            customActions = HorizonLayer.entries.map { l -> CustomAccessibilityAction("Show ${l.label}") { pickNow(l); true } }
        }
        .pointerInput(layer) {
            var dx = 0f
            detectHorizontalDragGestures(onDragStart = { dx = 0f }, onDragEnd = {
                val next = when { dx < -60f -> (ring + 1).coerceAtMost(2); dx > 60f -> (ring - 1).coerceAtLeast(0); else -> ring }
                if (next != ring) pickNow(HorizonLayer.entries[next])
            }) { _, d -> dx += d }
        }
        .pointerInput(Unit) {
            detectTapGestures { o ->
                val cx = size.width / 2f; val cy = size.height / 2f
                val r = kotlin.math.hypot(o.x - cx, o.y - cy) / (minOf(size.width, size.height) / 2f)
                pickNow(when { r < 0.42f -> HorizonLayer.NOW; r < 0.7f -> HorizonLayer.NEXT; else -> HorizonLayer.LATER })
            }
        }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val unit = size.minDimension / 2f
            val radii = listOf(0.34f, 0.58f, 0.82f).map { it * unit }
            // The field: a soft light at the centre, stronger when something deserves you.
            val glowR = unit * (0.55f + 0.18f * depth + 0.06f * depth * breath.value)
            drawCircle(Brush.radialGradient(listOf(warm.copy(alpha = (0.10f + 0.22f * depth) * appear), Color.Transparent), center = center, radius = glowR), radius = glowR, center = center)
            // Three rings of proximity; the chosen one is a little brighter.
            radii.forEachIndexed { i, r ->
                val on = i == ring
                drawCircle(c.textMuted.copy(alpha = (if (on) 0.35f else 0.12f) * appear), radius = r * (0.92f + 0.08f * appear), center = center,
                    style = Stroke(if (on) 1.4.dp.toPx() else 1.dp.toPx()))
            }
            // Points of light: one per real item, on its ring (capped so a busy day stays readable).
            fun lights(count: Int, r: Float, col: Color, phase: Float, size: Float) {
                val n = count.coerceAtMost(12)
                for (k in 0 until n) {
                    val a = phase + 2 * PI.toFloat() * k / n.coerceAtLeast(1)
                    val p = Offset(center.x + r * cos(a), center.y + r * sin(a))
                    drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.45f * appear), Color.Transparent), center = p, radius = size * 3.2f), radius = size * 3.2f, center = p)
                    drawCircle(col.copy(alpha = appear), radius = size, center = p)
                }
            }
            lights(v.now, radii[0], c.sun, -PI.toFloat() / 2, 4.dp.toPx())
            lights(v.next, radii[1], c.teal, -PI.toFloat() / 3, 3.dp.toPx())
            lights(v.later.coerceAtMost(12), radii[2], c.textMuted, -PI.toFloat() / 5, 2.dp.toPx())
            // The pulse.
            val core = (7f + 5f * depth + 3f * depth * breath.value).dp.toPx()
            drawCircle(warm.copy(alpha = 0.22f * (1f - breath.value) * depth), radius = core * (2.2f + 1.6f * breath.value), center = center)
            drawCircle(warm, radius = core, center = center)
            drawCircle(Color.White.copy(alpha = 0.7f), radius = core * 0.35f, center = center)
        }
    }
    // The words sit under the field, never over its light.
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(v.centre, style = MaterialTheme.typography.headlineSmall, color = c.textPrimary, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        v.sub?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp)) }
    }
}

/** Now · Next · Later, with how many in each. The horizon, as words. */
@Composable
internal fun HorizonSelector(v: HorizonView, layer: HorizonLayer, onLayer: (HorizonLayer) -> Unit) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        HorizonLayer.entries.forEach { l ->
            val on = l == layer
            val n = v.count(l)
            val ink by animateColorAsState(if (on) c.textPrimary else c.textMuted, tween(220), label = "ink")
            Column(Modifier.clip(RoundedCornerShape(16.dp)).semantics { selected = on }
                .clickable(role = Role.Tab, onClickLabel = "Show ${l.label}") { onLayer(l) }
                .padding(horizontal = 18.dp, vertical = 8.dp).heightIn(min = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(l.label.uppercase(), style = MaterialTheme.typography.labelLarge, color = ink, letterSpacing = 1.6.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                    if (n > 0) Text("  $n", style = MaterialTheme.typography.labelLarge, color = if (l == HorizonLayer.NOW) c.sun else c.textSecondary)
                }
                Box(Modifier.padding(top = 6.dp).width(if (on) 22.dp else 0.dp).height(2.dp).clip(CircleShape).background(if (on) c.teal else Color.Transparent))
            }
        }
    }
}

private fun EventKind.mark(): RiyoGlyph = when (this) {
    EventKind.RIDE -> RiyoGlyphs.Ride
    EventKind.TRAVEL, EventKind.STAY -> RiyoGlyphs.Travel
    EventKind.DELIVERY, EventKind.FOOD, EventKind.RETURN -> RiyoGlyphs.Delivery
    EventKind.PAYMENT, EventKind.TRANSACTION -> RiyoGlyphs.Money
    EventKind.MEETING, EventKind.SERVICE, EventKind.APPLICATION -> RiyoGlyphs.Calendar
}

/** A real-world event in NOW: what, where on its path, and how fresh the last word is. */
@Composable
internal fun NowEvent(e: LiveEvent, now: Long, onOpen: () -> Unit) {
    val c = RiyoTheme.colors
    val tone = when { e.alert -> c.attention; e.done -> c.textMuted; else -> c.teal }
    val ago = ((now - e.updatedAt) / 60_000L).coerceAtLeast(0)
    val fresh = if (ago < 1) "just now" else if (ago < 60) "${ago} min ago" else "${ago / 60} h ago"
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.surface.copy(alpha = 0.55f))
        .clickable(role = Role.Button, onClickLabel = "Open ${e.title}", onClick = onOpen)
        .semantics(mergeDescendants = true) { contentDescription = "${e.title}, ${e.stage.label}, updated $fresh in ${e.appName}" }
        .padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RiyoIconTile(e.kind.mark(), tone, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(e.title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Text(e.stage.label, style = MaterialTheme.typography.titleMedium, color = tone)
            }
            Text(fresh, style = MaterialTheme.typography.labelSmall, color = c.textMuted)
        }
        if (e.steps.size > 1 && e.stepIndex != null) {
            val reached = e.stepIndex ?: -1
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                e.steps.indices.forEach { i ->
                    Box(Modifier.weight(1f).height(3.dp).background(if (i <= reached) tone else c.chartTrack))
                    if (i < e.steps.lastIndex) Box(Modifier.size(if (i == reached) 10.dp else 6.dp).clip(CircleShape).background(if (i < reached) tone else if (i == reached) c.sun else c.chartTrack))
                }
            }
        }
        Text(e.appName + if (e.updates > 1) " · ${e.updates} updates" else "", style = MaterialTheme.typography.labelSmall, color = c.textMuted, modifier = Modifier.padding(top = 8.dp))
    }
}

/** "YOU · 9 waiting · Longest 7h 22m": one compact object; open it to see who. */
@Composable
internal fun WaitingObject(people: List<com.riyo.app.domain.engine.PersonWaiting>, onOpen: (com.riyo.app.domain.engine.PersonWaiting) -> Unit) {
    val c = RiyoTheme.colors
    var open by rememberSaveable { mutableStateOf(false) }
    val longest = people.maxOfOrNull { it.waitedMs } ?: 0L
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.surface.copy(alpha = 0.55f)).animateContentSize()) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = if (open) "Hide who is waiting" else "Show who is waiting") { open = !open }
            .padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(c.sun.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Text("YOU", style = MaterialTheme.typography.labelSmall, color = c.sun, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("${people.size} waiting on you", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                Text("Longest ${com.riyo.app.domain.engine.Horizon.longest(longest)}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
            androidx.compose.material3.Icon(if (open) com.riyo.app.ui.design.RiyoIcons.ChevronUp else com.riyo.app.ui.design.RiyoIcons.ChevronDown, null, tint = c.textMuted)
        }
        AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Box(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 14.dp)) { PeopleWaitingRow(people, onOpen) }
        }
    }
}

/** LATER's centrepiece: what Riyo did for you, not a statistic. */
@Composable
internal fun KeptQuietly(count: Int, byMode: Int, onPeek: () -> Unit) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
        .background(Brush.linearGradient(listOf(c.olive.copy(alpha = if (c.isDark) 0.16f else 0.12f), c.surface.copy(alpha = 0.4f))))
        .padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("$count kept quietly", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
            Text(if (byMode > 0) "Riyo kept non-urgent activity out of your attention, $byMode of it because of your mode."
                else "Riyo kept non-urgent activity out of your attention.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
        TextButton(onClick = onPeek) { Text("Peek", color = c.teal) }
    }
}

/** A suggestion, collapsed: one line and two choices; the reason on request. */
@Composable
internal fun SuggestionCompact(title: String, line: String, action: String, onAccept: () -> Unit, onDecline: () -> Unit) {
    val c = RiyoTheme.colors
    var why by rememberSaveable(title) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surface.copy(alpha = 0.45f)).padding(horizontal = 16.dp, vertical = 12.dp).animateContentSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary, modifier = Modifier.weight(1f))
            TextButton(onClick = { why = !why }) { Text(if (why) "Less" else "Why", color = c.textSecondary) }
        }
        if (why) Text(line, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Row {
            TextButton(onClick = onAccept, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 0.dp)) { Text(action, color = c.teal) }
            Spacer(Modifier.width(18.dp))
            TextButton(onClick = onDecline, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 0.dp)) { Text("Not now", color = c.textSecondary) }
        }
    }
}

/** A quiet layer label. */
@Composable
internal fun LayerNote(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = RiyoTheme.colors.textSecondary, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp).semantics { heading() })
}
