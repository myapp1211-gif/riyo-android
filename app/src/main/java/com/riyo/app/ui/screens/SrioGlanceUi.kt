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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riyo.app.domain.behaviour.BehaviourPattern
import com.riyo.app.domain.behaviour.Confidence
import com.riyo.app.domain.behaviour.DayRollup
import com.riyo.app.domain.behaviour.HourView
import com.riyo.app.domain.behaviour.Insight
import com.riyo.app.domain.behaviour.LaneKind
import com.riyo.app.domain.behaviour.ModePeriod
import com.riyo.app.domain.behaviour.PatternTile
import com.riyo.app.domain.behaviour.RhythmLane
import com.riyo.app.domain.behaviour.Signal
import com.riyo.app.domain.behaviour.SignalKind
import com.riyo.app.domain.behaviour.SrioDayModel
import com.riyo.app.domain.behaviour.SrioGlance
import com.riyo.app.domain.behaviour.SrioText
import com.riyo.app.domain.behaviour.TodayVsUsual
import com.riyo.app.ui.design.RiyoChip
import com.riyo.app.ui.design.reducedMotion
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/*
 * SRIO, SEEN — the redesigned Srio's pieces. The day is an orbit you can touch: drag around it and the
 * hour under your finger opens. Under it three signals, one insight at a time, the day as a ribbon,
 * and everything else one tap away. Every value comes from what Srio measured; nothing is drawn that
 * wasn't.
 */

// ====================================================================== the attention orbit

/** Clock hour under a point, with midnight at the top, clockwise. */
internal fun hourAt(x: Float, y: Float, cx: Float, cy: Float): Int {
    var a = atan2(x - cx, -(y - cy)).toDouble()
    if (a < 0) a += 2 * PI
    return ((a / (2 * PI)) * 24).toInt().coerceIn(0, 23)
}

/**
 * THE DAY ORBIT. Rays: screen time per hour. Warm beads outside: checking. Fine marks inside:
 * switching. A pale arc: the quiet stretch. Olive: Focus. The sun: now. Tap or drag to open an hour;
 * tap the centre to close it. No card around it: it lives on the background.
 */
@Composable
internal fun AttentionOrbit(
    d: SrioDayModel, r: DayRollup?, focus: List<ModePeriod>?, picked: Int, onPick: (Int) -> Unit, modifier: Modifier = Modifier,
) {
    val c = RiyoTheme.colors
    val still = reducedMotion()
    var started by remember { mutableStateOf(still) }
    val grow by animateFloatAsState(if (started) 1f else 0f, tween(1400, easing = FastOutSlowInEasing), label = "orbit")
    LaunchedEffect(Unit) { started = true }
    val pulse = if (still) remember { mutableStateOf(0.5f) } else rememberInfiniteTransition(label = "now")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart), label = "pulse")
    val focusOn by animateFloatAsState(if (picked >= 0) 1f else 0f, tween(320), label = "focus")
    val onPickNow by rememberUpdatedState(onPick)
    val nowHour = java.time.LocalTime.now().let { it.hour + it.minute / 60f }
    // Today, the hours still ahead can't be opened: there is nothing to show yet. Dragging past now stops at now.
    val lastHour = if (d.isToday) nowHour.toInt() else 23
    val pick: (Int) -> Unit = { h -> onPickNow(if (h < 0) -1 else h.coerceAtMost(lastHour)) }

    val screen = remember(d, r) { SrioGlance.screen(r, d) }
    val checks = remember(d, r) { SrioGlance.checks(r, d) }
    val switches = remember(r) { SrioGlance.switches(r) }
    val quiet = remember(screen, d.isToday) { SrioGlance.quiet(screen, if (d.isToday) nowHour.toInt() else null) }
    val zone = java.time.ZoneId.systemDefault()
    val dayStart = d.day.atStartOfDay(zone).toInstant().toEpochMilli()
    val maxScreen = (screen.maxOrNull() ?: 0).coerceAtLeast(5)
    val maxChecks = (checks.maxOrNull() ?: 0).coerceAtLeast(1)
    val maxSwitch = (switches.maxOrNull() ?: 0).coerceAtLeast(1)

    val summary = buildString {
        append("Your day as an orbit. ${SrioText.duration(d.screenMs)} on screen.")
        SrioGlance.peak(screen)?.let { (a, b) -> append(" Most screen time ${SrioText.window(a, b)}.") }
        quiet?.let { (a, b) -> append(" Quiet ${SrioText.window(a, b)}.") }
        append(if (picked >= 0) " Showing ${SrioText.window(picked, picked + 1)}." else " Drag around the orbit to open an hour.")
    }
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()
            .semantics {
                contentDescription = summary
                customActions = listOf(
                    CustomAccessibilityAction("Next hour") { pick(if (picked < 0) 0 else (picked + 1).coerceAtMost(lastHour)); true },
                    CustomAccessibilityAction("Previous hour") { pick(if (picked < 0) lastHour else (picked - 1).coerceAtLeast(0)); true },
                    CustomAccessibilityAction("Close the hour") { pick(-1); true },
                )
            }
            .pointerInput(d.day, lastHour) {
                detectTapGestures { o ->
                    val cx = size.width / 2f; val cy = size.height / 2f
                    if (hypot(o.x - cx, o.y - cy) < size.width * 0.2f) pick(-1) else pick(hourAt(o.x, o.y, cx, cy))
                }
            }
            .pointerInput(d.day, lastHour) {
                detectDragGestures { change, _ ->
                    val cx = size.width / 2f; val cy = size.height / 2f
                    if (hypot(change.position.x - cx, change.position.y - cy) > size.width * 0.2f) pick(hourAt(change.position.x, change.position.y, cx, cy))
                }
            }) {
            val cx = size.width / 2f; val cy = size.height / 2f
            val outer = size.minDimension / 2f * 0.80f
            val inner = outer * 0.58f
            fun at(hour: Float, radius: Float): Offset {
                val a = hour / 24f * 2f * PI.toFloat() - PI.toFloat() / 2f
                return Offset(cx + radius * cos(a), cy + radius * sin(a))
            }
            fun arc(color: Color, fromHour: Float, toHour: Float, radius: Float, width: Float, cap: StrokeCap = StrokeCap.Round) =
                drawArc(color, fromHour * 15f - 90f, (toHour - fromHour) * 15f, useCenter = false, style = Stroke(width, cap = cap),
                    topLeft = Offset(cx - radius, cy - radius), size = Size(radius * 2, radius * 2))

            // A soft glow in the middle, and the orbit's own faint track.
            drawCircle(Brush.radialGradient(listOf(c.teal.copy(alpha = if (c.isDark) 0.14f else 0.08f), Color.Transparent), center = Offset(cx, cy), radius = outer),
                radius = outer, center = Offset(cx, cy))
            drawCircle(c.chartTrack.copy(alpha = 0.6f), radius = inner - 12.dp.toPx(), center = Offset(cx, cy), style = Stroke(1.dp.toPx()))
            drawCircle(c.chartTrack.copy(alpha = 0.6f), radius = outer + 12.dp.toPx(), center = Offset(cx, cy), style = Stroke(1.dp.toPx()))
            // Night (11 PM – 6 AM): a faint arc on the inner track, not a block.
            arc(c.deepTeal.copy(alpha = if (c.isDark) 0.55f else 0.25f), 23f, 30f, inner - 12.dp.toPx(), 5.dp.toPx(), StrokeCap.Round)
            // The quiet stretch: a pale arc just outside the rays.
            quiet?.let { (a, b) -> arc(c.cream.copy(alpha = (if (c.isDark) 0.45f else 0.7f) * grow), a.toFloat(), b.toFloat(), outer + 12.dp.toPx(), 3.dp.toPx()) }
            // Focus / Work periods: the outermost arc.
            focus?.forEach { p ->
                val a = ((maxOf(p.start, dayStart) - dayStart) / 3_600_000f).coerceIn(0f, 24f)
                val b = ((minOf(p.end, dayStart + 86_400_000L) - dayStart) / 3_600_000f).coerceIn(0f, 24f)
                if (b > a) arc(c.olive, a, b, outer + 22.dp.toPx(), 4.dp.toPx())
            }
            // The picked hour: a gentle wedge of light.
            if (picked >= 0 && focusOn > 0f) arc(c.terracotta.copy(alpha = 0.16f * focusOn), picked.toFloat(), picked + 1f, (inner + outer) / 2, outer - inner + 22.dp.toPx(), StrokeCap.Butt)

            val width = (2f * PI.toFloat() * inner / 24f) * 0.5f
            for (h in 0 until 24) {
                val mid = h + 0.5f
                val dim = if (picked >= 0 && h != picked) 1f - 0.45f * focusOn else 1f
                drawLine(c.chartTrack.copy(alpha = 0.7f), at(mid, inner), at(mid, outer), strokeWidth = width * 0.35f, cap = StrokeCap.Round)
                val m = screen[h]
                if (m > 0) {
                    val len = inner + (outer - inner) * (m.toFloat() / maxScreen) * grow
                    val col = if (h == picked) c.terracotta else c.teal
                    drawLine(col.copy(alpha = dim), at(mid, inner), at(mid, len.coerceAtLeast(inner + width * 0.6f)),
                        strokeWidth = if (h == picked) width * 1.25f else width, cap = StrokeCap.Round)
                }
                // Checking: a warm bead outside the ray, its size the checks in that hour.
                val k = checks[h]
                if (k > 0) drawCircle(c.sun.copy(alpha = (0.45f + 0.55f * k / maxChecks) * dim * grow),
                    radius = (1.6f + 3.4f * k / maxChecks).dp.toPx(), center = at(mid, outer + 4.dp.toPx() + (outer - inner) * 0.02f))
                // Switching: a fine mark inside the ring.
                val s = switches[h]
                if (s > 0) drawLine(c.aqua.copy(alpha = (0.25f + 0.75f * s / maxSwitch) * dim * grow), at(mid - 0.32f, inner - 6.dp.toPx()), at(mid + 0.32f, inner - 6.dp.toPx()),
                    strokeWidth = (1.5f + 2.5f * s / maxSwitch).dp.toPx(), cap = StrokeCap.Round)
            }
            // Now: the sun, breathing slowly.
            if (d.isToday) {
                val p = at(nowHour, outer + 12.dp.toPx())
                drawCircle(c.sun.copy(alpha = 0.28f * (1f - pulse.value)), radius = (6f + 10f * pulse.value).dp.toPx(), center = p)
                drawCircle(c.sun, radius = 5.dp.toPx(), center = p)
            }
        }
        // The centre: the day's number, or the opened hour's.
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (picked >= 0) SrioText.window(picked, picked + 1) else if (d.isToday) "Today" else d.day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH),
                style = MaterialTheme.typography.labelMedium, color = c.textMuted)
            Text(if (picked >= 0) SrioText.duration(screen[picked] * 60_000L) else SrioText.duration(d.screenMs),
                style = MaterialTheme.typography.headlineLarge.copy(fontSize = 40.sp), color = c.textPrimary, fontWeight = FontWeight.Light)
            Text("on screen", style = MaterialTheme.typography.labelMedium, color = c.textMuted)
        }
        OrbitLabels()
    }
}

@Composable
private fun OrbitLabels() {
    val c = RiyoTheme.colors
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val half = maxWidth / 2
        @Composable fun L(text: String, dx: Float, dy: Float) = Text(text, style = MaterialTheme.typography.labelSmall, color = c.textMuted,
            modifier = Modifier.align(Alignment.Center).offset(half * dx, half * dy))
        L("12 AM", 0f, -0.97f); L("6 AM", 0.93f, 0f); L("12 PM", 0f, 0.97f); L("6 PM", -0.93f, 0f)
    }
}

/** What the orbit opens: one hour, in a few figures. Appears in place; tap the centre to close. */
@Composable
internal fun HourPanel(h: HourView, onClose: () -> Unit) {
    val c = RiyoTheme.colors
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surface.copy(alpha = 0.7f)).padding(horizontal = 18.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(SrioText.window(h.hour, h.hour + 1), style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Close", color = c.teal) }
        }
        val figures = buildList {
            add(SrioText.duration(h.screenMin * 60_000L) to "on screen")
            if (h.checks > 0) add("${h.checks}" to if (h.checks == 1) "check" else "checks")
            if (h.switches > 0) add("${h.switches}" to if (h.switches == 1) "switch" else "switches")
            if (h.shortSessions > 0) add("${h.shortSessions}" to "short sessions")
            if ((h.pulledIn ?: 0) > 0) add("${h.pulledIn}" to "after a notification")
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            figures.take(4).forEach { (v, l) ->
                Column {
                    Text(v, style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
                    Text(l, style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                }
            }
        }
        if (h.screenMin == 0 && h.checks == 0) Text("Your phone was quiet this hour.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
        h.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp)) }
    }
}

/**
 * "Compared with you": a pill under the orbit; tap it for today against your usual by this time, as
 * two quiet bars. Never compared with anyone else.
 */
@Composable
internal fun CompareWithYou(vs: TodayVsUsual?, fallback: String?) {
    val c = RiyoTheme.colors
    val line = SrioGlance.compareLine(vs) ?: fallback ?: return
    var open by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().animateContentSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.clip(CircleShape).background(c.surfaceMuted.copy(alpha = 0.8f))
            .clickable(enabled = vs != null, role = Role.Button, onClickLabel = if (open) "Hide comparison" else "Compare with your usual") { open = !open }
            .padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(c.teal))
            Spacer(Modifier.width(8.dp))
            Text(line, style = MaterialTheme.typography.labelLarge, color = c.textPrimary, maxLines = 2, textAlign = TextAlign.Center)
        }
        if (open && vs != null) {
            val max = maxOf(vs.todayMs, vs.usualByNowMs).coerceAtLeast(1L)
            Column(Modifier.fillMaxWidth(0.86f).padding(top = 12.dp)) {
                CompareBar("Today", vs.todayMs, max, c.teal)
                CompareBar("Your usual ${vs.type.label}", vs.usualByNowMs, max, c.textMuted)
                Text("By this time of day, from ${vs.days} of your own complete ${vs.type.plural}. Only ever you against you.",
                    style = MaterialTheme.typography.labelSmall, color = c.textMuted, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun CompareBar(label: String, ms: Long, max: Long, color: Color) {
    val c = RiyoTheme.colors
    val f by animateFloatAsState((ms.toFloat() / max).coerceIn(0.02f, 1f), tween(600), label = "bar")
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = c.textSecondary, modifier = Modifier.width(120.dp), maxLines = 1)
        Box(Modifier.weight(1f).height(8.dp).clip(CircleShape).background(c.chartTrack)) {
            Box(Modifier.fillMaxWidth(f).height(8.dp).clip(CircleShape).background(color))
        }
        Text(SrioText.duration(ms), style = MaterialTheme.typography.labelMedium, color = c.textPrimary, modifier = Modifier.padding(start = 10.dp).width(56.dp), textAlign = TextAlign.End)
    }
}

// ====================================================================== the three signals

@Composable
internal fun SignalRow(signals: List<Signal>, onOpen: (SignalKind) -> Unit) {
    val c = RiyoTheme.colors
    if (signals.isEmpty()) return
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        signals.forEachIndexed { i, s ->
            if (i > 0) Box(Modifier.width(1.dp).height(56.dp).background(c.divider))
            Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                .clickable(role = Role.Button, onClickLabel = "Open ${s.kind.label.lowercase()}") { onOpen(s.kind) }
                .semantics { contentDescription = "${s.kind.label}: ${s.value} ${s.unit}" + (s.usual?.let { ", your usual ${valueOf(s.kind, it)}" } ?: "") }
                .padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(s.kind.label.uppercase(), style = MaterialTheme.typography.labelSmall, color = c.textMuted, letterSpacing = 1.4.sp)
                Text(s.value, style = MaterialTheme.typography.headlineSmall, color = c.textPrimary, modifier = Modifier.padding(top = 2.dp))
                Text(s.unit, style = MaterialTheme.typography.labelSmall, color = c.textMuted, maxLines = 1)
                MiniHours(s.hourly, signalColor(s.kind), s.window, Modifier.padding(top = 6.dp).width(72.dp).height(14.dp))
            }
        }
    }
}

internal fun valueOf(kind: SignalKind, v: Long) = if (kind == SignalKind.QUIET) SrioGlance.hours(v.toInt()) else "$v"

@Composable
internal fun signalColor(kind: SignalKind): Color = RiyoTheme.colors.let { c ->
    when (kind) { SignalKind.CHECKING -> c.sun; SignalKind.SWITCHING -> c.aqua; SignalKind.QUIET -> c.cream }
}

/** 24 tiny bars: the shape of a measure across the day, its window lit. */
@Composable
internal fun MiniHours(values: List<Int>, color: Color, window: Pair<Int, Int>?, modifier: Modifier) {
    val c = RiyoTheme.colors
    val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
    Canvas(modifier) {
        val w = size.width / 24f
        values.forEachIndexed { h, v ->
            val lit = window?.let { h in it.first until it.second } ?: false
            val bh = if (v <= 0) 1.dp.toPx() else (size.height * (0.2f + 0.8f * v / max))
            drawRoundRect(if (v <= 0) c.chartTrack else color.copy(alpha = if (lit) 1f else 0.45f), Offset(h * w + w * 0.15f, size.height - bh), Size(w * 0.7f, bh), CornerRadius(w))
        }
    }
}

/** A signal, opened: the number, when it peaked, today against your usual, and its shape. */
@Composable
internal fun SignalDetail(s: Signal, extra: @Composable () -> Unit) {
    val c = RiyoTheme.colors
    val color = signalColor(s.kind)
    Text(s.kind.label, style = MaterialTheme.typography.titleLarge, color = c.textPrimary, modifier = Modifier.semantics { heading() })
    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 6.dp)) {
        Text(s.value, style = MaterialTheme.typography.displaySmall, color = c.textPrimary, fontWeight = FontWeight.Light)
        Text("  ${s.unit}", style = MaterialTheme.typography.titleSmall, color = c.textSecondary, modifier = Modifier.padding(bottom = 8.dp))
    }
    s.window?.let { (a, b) ->
        Text((if (s.kind == SignalKind.QUIET) "Quiet " else "Most active ") + SrioText.window(a, b), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
    }
    Spacer(Modifier.height(14.dp))
    MiniHours(s.hourly, color, s.window, Modifier.fillMaxWidth().height(56.dp))
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        listOf("12 AM", "6 AM", "12 PM", "6 PM").forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = c.textMuted, modifier = Modifier.weight(1f)) }
    }
    Spacer(Modifier.height(14.dp))
    if (s.usual != null) {
        val max = maxOf(s.today, s.usual).coerceAtLeast(1L)
        CountBar("Today", valueOf(s.kind, s.today), s.today.toFloat() / max, color)
        CountBar("Your usual", valueOf(s.kind, s.usual), s.usual.toFloat() / max, c.textMuted)
    } else Text("Your usual appears after ${SrioGlance.MIN_USUAL_DAYS} complete days like this one.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
    Spacer(Modifier.height(10.dp))
    extra()
}

@Composable
private fun CountBar(label: String, value: String, f: Float, color: Color) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = c.textSecondary, modifier = Modifier.width(90.dp))
        Box(Modifier.weight(1f).height(8.dp).clip(CircleShape).background(c.chartTrack)) {
            Box(Modifier.fillMaxWidth(f.coerceIn(0.02f, 1f)).height(8.dp).clip(CircleShape).background(color))
        }
        Text(value, style = MaterialTheme.typography.labelMedium, color = c.textPrimary, modifier = Modifier.padding(start = 10.dp).width(40.dp), textAlign = TextAlign.End)
    }
}

// ====================================================================== insights, one at a time

/** A quiet confidence mark: a dot and a word, never a badge. */
@Composable
internal fun QuietConfidence(cf: Confidence) {
    val c = RiyoTheme.colors
    val strong = cf == Confidence.HIGH || cf == Confidence.MEDIUM
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(if (strong) c.teal else c.textMuted))
        Spacer(Modifier.width(6.dp))
        Text(cf.label, style = MaterialTheme.typography.labelSmall, color = c.textMuted)
    }
}

/** Swipe between a few insights; "See why" opens the evidence. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun InsightCarousel(insights: List<Insight>, onWhy: (Insight) -> Unit) {
    val c = RiyoTheme.colors
    if (insights.isEmpty()) return
    val pager = rememberPagerState { insights.size }
    Column(Modifier.fillMaxWidth()) {
        HorizontalPager(pager, pageSpacing = 12.dp, modifier = Modifier.fillMaxWidth()) { page ->
            val i = insights[page]
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(c.teal.copy(alpha = if (c.isDark) 0.16f else 0.10f), c.surface.copy(alpha = 0.5f))))
                .clickable(role = Role.Button, onClickLabel = "See why") { onWhy(i) }
                .padding(horizontal = 20.dp, vertical = 18.dp).heightIn(min = 112.dp)) {
                Text(i.title, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                Text(i.observed.replaceFirstChar { it.uppercase() }.let { if (it.endsWith(".")) it else "$it." }, style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary, maxLines = 2, modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.weight(1f, fill = false))
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { QuietConfidence(i.confidence) }
                    Text("See why  →", style = MaterialTheme.typography.labelLarge, color = c.teal)
                }
            }
        }
        if (insights.size > 1) Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.Center) {
            insights.indices.forEach { k ->
                val on = k == pager.currentPage
                Box(Modifier.padding(horizontal = 3.dp).size(width = if (on) 16.dp else 6.dp, height = 6.dp).clip(CircleShape)
                    .background(if (on) c.teal else c.chartTrack))
            }
        }
    }
}

/** "See why", visually: the pattern's measure on each recent comparable day. */
@Composable
internal fun WhyBars(unit: String, series: List<Pair<java.time.LocalDate, Long>>, highlight: Color) {
    val c = RiyoTheme.colors
    if (series.isEmpty()) return
    val max = series.maxOf { it.second }.coerceAtLeast(1L)
    Row(Modifier.fillMaxWidth().height(150.dp).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        series.forEach { (day, v) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$v", style = MaterialTheme.typography.labelMedium, color = c.textPrimary)
                val f by animateFloatAsState((v.toFloat() / max).coerceIn(0.03f, 1f), tween(700), label = "why")
                Box(Modifier.padding(vertical = 4.dp).width(18.dp).height(90.dp * f).clip(RoundedCornerShape(9.dp)).background(highlight))
                Text(day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH), style = MaterialTheme.typography.labelSmall, color = c.textMuted)
            }
        }
    }
    Text("${series.size} of your recent comparable days · $unit", style = MaterialTheme.typography.labelSmall, color = c.textMuted, modifier = Modifier.padding(top = 6.dp))
}

// ====================================================================== the behaviour map

/**
 * The day as one ribbon, midnight to midnight. Pick a layer (what you used, checking, switching,
 * Focus) and its busiest window is named; tap the ribbon for any hour.
 */
@Composable
internal fun BehaviourMap(lanes: List<RhythmLane>, categories: List<com.riyo.app.domain.behaviour.CategoryLine> = emptyList(), onApps: () -> Unit = {}) {
    val c = RiyoTheme.colors
    val shown = lanes.filter { it.total > 0 }
    if (shown.isEmpty()) return
    var layer by rememberSaveable { mutableStateOf(0) }
    var hour by rememberSaveable { mutableStateOf(-1) }
    val lane = shown[layer.coerceIn(0, shown.lastIndex)]
    val color = laneColorOf(lane.kind)
    val max = (lane.values.maxOrNull() ?: 0).coerceAtLeast(1)
    fun amount(v: Int) = when (lane.kind) {
        LaneKind.CATEGORY, LaneKind.FOCUS -> SrioText.duration(v * 60_000L)
        LaneKind.REPEATED -> "$v short ${if (v == 1) "session" else "sessions"}"
        LaneKind.SWITCHING -> "$v ${if (v == 1) "switch" else "switches"}"
    }
    Column(Modifier.fillMaxWidth()) {
        // One line of chips at their natural width; the row scrolls sideways when they don't fit. Never "Soci / al".
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            shown.forEachIndexed { i, l -> RiyoChip(l.label, i == layer, onClick = { layer = i; hour = -1 }) }
        }
        // The chosen one, right here: how much, how often, when.
        val cat = categories.firstOrNull { it.category.label == lane.label }
        val total = lane.values.sum()
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(lane.label.uppercase(), style = MaterialTheme.typography.labelSmall, color = c.textMuted, letterSpacing = 1.4.sp)
                Text(when (lane.kind) {
                    LaneKind.CATEGORY, LaneKind.FOCUS -> SrioText.duration((cat?.foregroundMs ?: total * 60_000L))
                    else -> amount(total)
                }, style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                cat?.let { k ->
                    val sessions = k.apps.sumOf { it.sessions }
                    Text("$sessions ${if (sessions == 1) "session" else "sessions"} · ${k.apps.size} ${if (k.apps.size == 1) "app" else "apps"}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
            }
            if (cat != null) TextButton(onClick = onApps) { Text("See apps", color = c.teal) }
        }
        Canvas(Modifier.fillMaxWidth().height(40.dp)
            .semantics { contentDescription = "${lane.label} through the day. " + (SrioGlance.peak(lane.values)?.let { (a, b) -> "Most ${SrioText.window(a, b)}." } ?: "") }
            .pointerInput(lane) { detectTapGestures { o -> val h = (o.x / size.width * 24).toInt().coerceIn(0, 23); hour = if (hour == h) -1 else h } }) {
            val w = size.width / 24f
            // Faint other layers behind: the day's whole texture.
            shown.filter { it != lane }.forEach { o ->
                val m = (o.values.maxOrNull() ?: 0).coerceAtLeast(1)
                o.values.forEachIndexed { h, v -> if (v > 0) drawRoundRect(c.textMuted.copy(alpha = 0.10f * v / m), Offset(h * w, 0f), Size(w, size.height)) }
            }
            lane.values.forEachIndexed { h, v ->
                val a = if (v <= 0) 0f else 0.25f + 0.75f * v / max
                drawRoundRect(c.chartTrack.copy(alpha = 0.5f), Offset(h * w + 1f, size.height * 0.3f), Size(w - 2f, size.height * 0.4f), CornerRadius(4f))
                if (a > 0f) drawRoundRect(color.copy(alpha = a), Offset(h * w + 1f, size.height * (0.5f - 0.5f * a)), Size(w - 2f, size.height * a), CornerRadius(5f))
                if (h == hour) drawRoundRect(c.textPrimary, Offset(h * w, 0f), Size(w, size.height), CornerRadius(5f), style = Stroke(1.5f))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            listOf("12 AM", "6 AM", "12 PM", "6 PM").forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = c.textMuted, modifier = Modifier.weight(1f)) }
        }
        val caption = if (hour >= 0) "${SrioText.window(hour, hour + 1)} · ${amount(lane.values[hour])}"
            else SrioGlance.peak(lane.values)?.let { (a, b) -> "Most ${lane.label.lowercase()}: ${SrioText.window(a, b)} · ${amount((a until b).sumOf { lane.values[it] })}" }
        caption?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp)) }
    }
}

@Composable
private fun laneColorOf(kind: LaneKind): Color = RiyoTheme.colors.let { c ->
    when (kind) { LaneKind.CATEGORY -> c.teal; LaneKind.REPEATED -> c.sun; LaneKind.SWITCHING -> c.aqua; LaneKind.FOCUS -> c.olive }
}

// ====================================================================== patterns, compact

@Composable
internal fun PatternTiles(tiles: List<PatternTile>, onOpen: (PatternTile) -> Unit) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.take(3).forEach { t ->
            Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(c.surface.copy(alpha = 0.6f))
                .clickable(role = Role.Button, onClickLabel = "Open pattern") { onOpen(t) }
                .semantics { contentDescription = "${t.title}: ${t.word}. ${t.confidence.label}." }
                .padding(14.dp).heightIn(min = 104.dp)) {
                Text(t.title, style = MaterialTheme.typography.labelMedium, color = c.textMuted, maxLines = 1)
                Text(t.word, style = MaterialTheme.typography.titleSmall, color = c.textPrimary, modifier = Modifier.padding(top = 4.dp), maxLines = 3)
                Spacer(Modifier.weight(1f, fill = false))
                Canvas(Modifier.fillMaxWidth().padding(top = 10.dp).height(6.dp)) {
                    val w = size.width / 24f
                    for (h in 0 until 24) {
                        val inside = t.hours?.let { (a, b) -> if (a < b) h in a until b else h >= a || h < b } ?: false
                        drawRoundRect(if (inside) c.teal else c.chartTrack, Offset(h * w + 0.5f, 0f), Size(w - 1f, size.height), CornerRadius(3f))
                    }
                }
            }
        }
    }
}

// ====================================================================== small rows and labels

/** A section label: small caps, generous space. Hierarchy from type, not boxes. */
@Composable
internal fun SrioLabel(text: String, trailing: String? = null) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = RiyoSpacing.xl, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), style = MaterialTheme.typography.labelMedium, color = c.textMuted, letterSpacing = 1.6.sp,
            modifier = Modifier.weight(1f).semantics { heading() })
        trailing?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = c.textSecondary) }
    }
}

/** One compact line that opens to detail: label, value, an optional visual. Divider-free. */
@Composable
internal fun SrioRow(label: String, value: String, sub: String? = null, visual: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClickLabel = "Open $label", onClick = onClick)
        .padding(horizontal = 4.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = c.textMuted, letterSpacing = 1.4.sp)
            Text(value, style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.padding(top = 2.dp))
            sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 1) }
        }
        visual?.let { Box(Modifier.padding(start = 12.dp)) { it() } }
        androidx.compose.material3.Icon(com.riyo.app.ui.design.RiyoIcons.ChevronRight, null, tint = c.textMuted, modifier = Modifier.padding(start = 8.dp).size(18.dp))
    }
}

/** Experiment progress: one dot per day, today's ring, the rest hollow. */
@Composable
internal fun DayDots(day: Int, of: Int, modifier: Modifier = Modifier) {
    val c = RiyoTheme.colors
    Row(modifier.semantics { stateDescription = "Day $day of $of" }, verticalAlignment = Alignment.CenterVertically) {
        (1..of.coerceAtMost(14)).forEach { k ->
            Box(Modifier.padding(end = 4.dp).size(7.dp).clip(CircleShape).background(when {
                k < day -> c.teal; k == day -> c.sun; else -> c.chartTrack
            }))
        }
        Text("  Day $day / $of", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
    }
}

/** A thin stacked bar of where time went (categories), for the compact row. */
@Composable
internal fun SplitBar(parts: List<Long>, modifier: Modifier = Modifier) {
    val c = RiyoTheme.colors
    val total = parts.sum().coerceAtLeast(1L)
    val palette = listOf(c.teal, c.aqua, c.sun, c.olive, c.terracotta, c.textMuted)
    Row(modifier.width(88.dp).height(8.dp).clip(CircleShape)) {
        parts.forEachIndexed { i, p -> val f = p.toFloat() / total; if (f > 0.01f) Box(Modifier.weight(f).fillMaxSize().background(palette[i % palette.size])) }
    }
}

/** For selected semantics on custom chips elsewhere. */
internal fun Modifier.selectedState(on: Boolean): Modifier = semantics { selected = on; role = Role.Tab }

/** Patterns behind a tile, each with its own "See why". */
@Composable
internal fun TileItems(t: PatternTile, label: (String) -> String, onWhy: (Pair<BehaviourPattern, Insight>) -> Unit) {
    val c = RiyoTheme.colors
    var apps by rememberSaveable(t.title) { mutableStateOf(false) }
    Text(t.title, style = MaterialTheme.typography.labelLarge, color = c.textMuted)
    Text(t.word, style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
    Spacer(Modifier.height(8.dp))
    t.items.forEach { pi ->
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { onWhy(pi) }.padding(vertical = 10.dp, horizontal = 4.dp)) {
            Text(if (pi.first.evidence.packageName != null && !apps) "Short, repeated sessions in an app" else pi.second.title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { QuietConfidence(pi.first.confidence) }
                Text("See why  →", style = MaterialTheme.typography.labelLarge, color = c.teal)
            }
        }
    }
    if (t.apps.isNotEmpty()) {
        TextButton(onClick = { apps = !apps }) { Text(if (apps) "Hide apps" else "See apps (${t.apps.size})", color = c.teal) }
        AnimatedVisibility(apps, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column { t.apps.forEach { Text(label(it), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(vertical = 2.dp, horizontal = 4.dp)) } }
        }
    }
}
