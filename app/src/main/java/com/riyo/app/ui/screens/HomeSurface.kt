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
import androidx.compose.foundation.horizontalScroll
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
 * HOME — THE ATTENTION HORIZON. Not a dashboard, not rings: one path from you to the horizon. Now is close
 * (bottom left, where the pulse is), Next further along, Later far off where the path thins into the distance.
 * Points of light on the path are real items, smaller the further they are. When nothing needs you the pulse
 * is still and the words say so. Swipe sideways or tap a stretch of the path to move along the horizon.
 */

/** A point on the path, t in 0..1 (0 = you, 1 = the horizon): one cubic curve, gently S-shaped. */
private fun pathPoint(t: Float, w: Float, h: Float): Offset {
    val p0 = Offset(0.10f * w, 0.74f * h); val p1 = Offset(0.42f * w, 0.90f * h)
    val p2 = Offset(0.52f * w, 0.12f * h); val p3 = Offset(0.94f * w, 0.20f * h)
    val u = 1 - t
    return Offset(
        u * u * u * p0.x + 3 * u * u * t * p1.x + 3 * u * t * t * p2.x + t * t * t * p3.x,
        u * u * u * p0.y + 3 * u * u * t * p1.y + 3 * u * t * t * p2.y + t * t * t * p3.y,
    )
}

/** Where each layer lives on the path. */
private val STRETCH = mapOf(HorizonLayer.NOW to (0.04f to 0.30f), HorizonLayer.NEXT to (0.38f to 0.64f), HorizonLayer.LATER to (0.72f to 0.97f))

/** The field itself. No card: it lives on the background. */
@Composable
internal fun AttentionSurface(
    v: HorizonView, layer: HorizonLayer, onLayer: (HorizonLayer) -> Unit,
    /** The living sky behind the path (sunrise to night, following the real clock), or null for none. */
    sky: SkyState? = null,
    /** Decision 9: what Riyo can't see right now. Replaces the headline and stills the pulse (never a calm all-clear). */
    blocked: Pair<String, String>? = null,
    /** The Calm Home on the live scene: no Valley card, no field; only the words (same text, counts and coverage), on a frosted panel. */
    live: Boolean = false,
) {
    val c = RiyoTheme.colors
    val calm = reducedMotion()
    val still = live || calm || v.pulse == PulseLevel.STILL || blocked != null
    // The pulse breathes only when something deserves you; its depth follows how much.
    val depth = if (blocked != null) 0f else when (v.pulse) { PulseLevel.STILL -> 0f; PulseLevel.GENTLE -> 0.35f; PulseLevel.PRESENT -> 0.65f; PulseLevel.STRONG -> 1f }
    val breath = if (still) remember { mutableStateOf(0.5f) } else rememberInfiniteTransition(label = "pulse")
        .animateFloat(0f, 1f, infiniteRepeatable(tween((4200 - 1600 * depth).toInt(), easing = LinearEasing), RepeatMode.Reverse), label = "breath")
    var started by remember { mutableStateOf(calm) }
    val appear by animateFloatAsState(if (started) 1f else 0f, tween(1300, easing = FastOutSlowInEasing), label = "appear")
    LaunchedEffect(Unit) { started = true }
    val warm by animateColorAsState(if (blocked != null) c.textMuted else when (v.pulse) { PulseLevel.STRONG, PulseLevel.PRESENT -> c.sun; PulseLevel.GENTLE -> c.teal; PulseLevel.STILL -> c.aqua }, tween(800), label = "warm")
    val pickNow by rememberUpdatedState(onLayer)
    val ring = layer.ordinal

    if (live) {
        // The live scene is the background (drawn by the app shell). Room for the sun, then the same words on a frosted panel.
        Box(Modifier.fillMaxWidth()) {
            if (sky != null && com.riyo.app.ui.design.ValleyState.showsSleepOn(sky.hour, sky.sleepOn)) {
                Text("Sleep on", Modifier.align(Alignment.TopStart).padding(start = 4.dp, top = 4.dp),
                    style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
            }
            Column(
                Modifier.fillMaxWidth().padding(top = 64.dp).clip(RoundedCornerShape(28.dp))
                    .background(c.surface.copy(alpha = com.riyo.app.ui.design.LocalHomeGlass.current))
                    .clickable(role = Role.Button, onClickLabel = "Go to Now") { pickNow(HorizonLayer.NOW) }
                    .semantics(mergeDescendants = true) {
                        contentDescription = blocked?.let { "${it.first}. ${it.second}" } ?: v.description
                        liveRegion = LiveRegionMode.Polite
                    }
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(blocked?.first ?: v.centre, style = MaterialTheme.typography.headlineSmall, color = c.textPrimary, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                (if (blocked != null) blocked.second else v.sub)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp)) }
                v.keptLine?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = c.textMuted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp)) }
                // Parcels and rides in progress stay on Home (they were boats on the Valley's river): a calm line of water under
                // the words, a boat or a light moving along it as the updates arrive. Still, never animated.
                if (sky != null && sky.boats.isNotEmpty()) Canvas(Modifier.fillMaxWidth().padding(top = 10.dp).height(34.dp)) {
                    val w = size.width; val h = size.height; val y0 = h * 0.72f
                    val water = androidx.compose.ui.graphics.Path().apply {
                        moveTo(0f, y0)
                        for (i in 1..32) { val x = w * i / 32f; lineTo(x, y0 + 2.dp.toPx() * kotlin.math.sin(x / w * 6.2832f * 1.5f)) }
                    }
                    drawPath(water, c.teal.copy(alpha = 0.55f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
                    sky.boats.take(3).forEachIndexed { i, b ->
                        val x = w * (if (b.done) 0.9f else 0.10f + 0.70f * b.progress.coerceIn(0f, 1f)) + i * 6.dp.toPx()
                        val a = if (b.done) 0.45f else 1f
                        if (b.boat) {
                            val hw = 8.dp.toPx(); val hh = 4.dp.toPx()
                            drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(x - hw, y0 - hh); lineTo(x + hw, y0 - hh); lineTo(x + hw * 0.6f, y0); lineTo(x - hw * 0.6f, y0); close() }, c.deepTeal.copy(alpha = a))
                            drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(x, y0 - hh); lineTo(x, y0 - hh - 11.dp.toPx()); lineTo(x + 7.dp.toPx(), y0 - hh - 2.dp.toPx()); close() }, c.sun.copy(alpha = a))
                        } else {
                            drawCircle(c.sun.copy(alpha = 0.3f * a), radius = 6.dp.toPx(), center = Offset(x, y0 - 4.dp.toPx()))
                            drawCircle(c.sun.copy(alpha = a), radius = 3.dp.toPx(), center = Offset(x, y0 - 4.dp.toPx()))
                        }
                    }
                }
            }
        }
        return
    }

    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))) {
    sky?.let { s ->
        // Gate 8: the approved Valley (docs/design/home-valley), chosen by the local clock only. The river keeps Home's live
        // signals: boats in progress, and the tide of what is waiting.
        com.riyo.app.ui.design.ValleyScene(s.hour, Modifier.matchParentSize(), tide = s.tide, boats = s.boats)
        if (com.riyo.app.ui.design.ValleyState.showsSleepOn(s.hour, s.sleepOn)) {
            // Only when the user's own Sleep mode is on (owner, Gate 8). Nothing is inferred about sleep.
            Text("Sleep on", Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = 14.dp),
                style = MaterialTheme.typography.labelLarge, color = Color(0xFFF3EBDD))
        }
    }
    Box(Modifier.fillMaxWidth().aspectRatio(1.75f)
        .semantics {
            contentDescription = blocked?.let { "${it.first}. ${it.second}" } ?: v.description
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
            // A tap picks the stretch of the path nearest to it.
            detectTapGestures { o ->
                val w = size.width.toFloat(); val h = size.height.toFloat()
                val t = (0..40).map { it / 40f }.minBy { (pathPoint(it, w, h) - o).getDistance() }
                pickNow(when { t < 0.34f -> HorizonLayer.NOW; t < 0.68f -> HorizonLayer.NEXT; else -> HorizonLayer.LATER })
            }
        }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            val you = pathPoint(0f, w, h)
            // The field: a soft light where you are, stronger when something deserves you.
            val glowR = size.minDimension * (0.38f + 0.14f * depth + 0.05f * depth * breath.value)
            drawCircle(Brush.radialGradient(listOf(warm.copy(alpha = (0.10f + 0.22f * depth) * appear), Color.Transparent), center = you, radius = glowR), radius = glowR, center = you)
            // The path: drawn as it appears, thinning and fading into the distance; the stretch you're on is brighter.
            val steps = 60
            val drawn = (steps * appear).toInt()
            for (i in 0 until drawn) {
                val t0 = i / steps.toFloat(); val t1 = (i + 1) / steps.toFloat()
                val on = STRETCH.getValue(layer).let { (a, b) -> t0 >= a - 0.03f && t1 <= b + 0.03f }
                val fade = 1f - 0.75f * t0
                val col = when { t0 < 0.34f -> warm; t0 < 0.68f -> c.teal; else -> c.textMuted }
                drawLine(col.copy(alpha = (if (on) 0.85f else 0.32f) * fade), pathPoint(t0, w, h), pathPoint(t1, w, h),
                    strokeWidth = ((if (on) 3.2f else 2f) * (1f - 0.6f * t0)).dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
            // Points of light: one per real item, on its stretch (capped so a busy day stays readable), smaller further off.
            fun lights(count: Int, l: HorizonLayer, col: Color, base: Float) {
                val n = count.coerceAtMost(9)
                val (a, b) = STRETCH.getValue(l)
                for (k in 0 until n) {
                    val t = a + (b - a) * (k + 0.5f) / n
                    if (t > appear) continue
                    val p = pathPoint(t, w, h)
                    val r = base * (1f - 0.5f * t)
                    drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.45f), Color.Transparent), center = p, radius = r * 3.2f), radius = r * 3.2f, center = p)
                    drawCircle(col, radius = r, center = p)
                }
            }
            lights(v.next, HorizonLayer.NEXT, c.teal, 4.dp.toPx())
            lights(v.later, HorizonLayer.LATER, c.textSecondary, 3.5.dp.toPx())
            lights((v.now - 1).coerceAtLeast(0), HorizonLayer.NOW, c.sun, 4.5.dp.toPx())
            // The pulse, where you are.
            val core = (7f + 5f * depth + 3f * depth * breath.value).dp.toPx()
            drawCircle(warm.copy(alpha = 0.22f * (1f - breath.value) * depth), radius = core * (2.2f + 1.6f * breath.value), center = you)
            drawCircle(warm, radius = core, center = you)
            drawCircle(Color.White.copy(alpha = 0.7f), radius = core * 0.35f, center = you)
        }
    }
    }
    // The words sit under the field, never over its light.
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(blocked?.first ?: v.centre, style = MaterialTheme.typography.headlineSmall, color = c.textPrimary, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        (if (blocked != null) blocked.second else v.sub)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp)) }
        v.keptLine?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = c.textMuted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp)) }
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
            Box(Modifier.size(40.dp).clip(CircleShape).background(c.teal.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Text("YOU", style = MaterialTheme.typography.labelSmall, color = c.teal, fontWeight = FontWeight.SemiBold)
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


/** A suggestion, collapsed: one line and two choices; the reason on request. */
@Composable
internal fun SuggestionCompact(title: String, line: String, action: String, onAccept: () -> Unit, onDecline: () -> Unit, provenance: String? = null,
                                declineLabel: String = "Not now") {
    val c = RiyoTheme.colors
    var why by rememberSaveable(title) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surface.copy(alpha = 0.45f)).padding(horizontal = 16.dp, vertical = 12.dp).animateContentSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary, modifier = Modifier.weight(1f))
            TextButton(onClick = { why = !why }) { Text(if (why) "Less" else "Why", color = c.textSecondary) }
        }
        // Invariant 8: where an inferred suggestion comes from, always visible (not behind "Why").
        provenance?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = c.textMuted) }
        if (why) Text(line, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Row {
            TextButton(onClick = onAccept, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 0.dp)) { Text(action, color = c.teal) }
            Spacer(Modifier.width(18.dp))
            TextButton(onClick = onDecline, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 0.dp)) { Text(declineLabel, color = c.textSecondary) }
        }
    }
}




/** What the living sky behind the horizon shows: the real hour, the tide of what waits, lanterns kept quietly, boats on the way. */
@androidx.compose.runtime.Immutable
internal data class SkyState(val hour: Float, val tide: Float, val lanterns: Int, val boats: List<com.riyo.app.ui.design.SkyBoat>,
    /** Gate 8: the user's own Sleep mode is on (never inferred). Only then does the night Valley say "Sleep on". */
    val sleepOn: Boolean = false)
