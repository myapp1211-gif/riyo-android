package com.riyo.app.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.behaviour.AppLine
import com.riyo.app.domain.behaviour.DayRollup
import com.riyo.app.domain.behaviour.Insight
import com.riyo.app.domain.behaviour.ModePeriod
import com.riyo.app.domain.behaviour.SrioDayModel
import com.riyo.app.domain.behaviour.SrioText
import com.riyo.app.ui.design.RiyoDeltaPill
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIconTile
import com.riyo.app.ui.design.RiyoStat
import com.riyo.app.ui.design.RiyoSurface
import com.riyo.app.ui.theme.RiyoMotion
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme
import com.riyo.app.ui.theme.RiyoType
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/*
 * Phase 4E — Srio you want to look into. The day is a ring laid out like the sun's path: each hour a
 * ray as long as the screen time in it, pull-ins as warm dots, Focus as an outer arc, night shaded,
 * the sun at now. Tap a ray to open that hour. Only numbers that exist are shown.
 */

/** The day's one line: the strongest observation, else the comparison, else how it is forming. */
fun dayLine(d: SrioDayModel, headline: Insight?): String? = headline?.title ?: d.comparison ?: d.forming

/** The ring plus the day's number in its centre. */
@Composable
internal fun DayRingHero(
    d: SrioDayModel, r: DayRollup?, headline: Insight?, focus: List<ModePeriod>?, analysis: Boolean,
    picked: Int, onPick: (Int) -> Unit, onEnableAnalysis: () -> Unit, onInsight: () -> Unit = {},
) {
    val c = RiyoTheme.colors
    RiyoSurface(padding = PaddingValues(RiyoSpacing.xl)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            dayLine(d, headline)?.let {
                Text(it, style = MaterialTheme.typography.titleMedium, color = c.textPrimary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                if (headline != null) TextButton(onClick = onInsight) { Text("See why") } else Spacer(Modifier.height(RiyoSpacing.m))
            }
            Box(Modifier.fillMaxWidth(0.86f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                DayRing(d, r, focus, picked, onPick, Modifier.fillMaxSize())
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (picked >= 0) SrioText.window(picked, picked + 1) else if (d.isToday) "Today" else d.day.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.labelMedium, color = c.textMuted)
                    val ms = if (picked >= 0) d.rhythm.getOrNull(picked)?.screenMs ?: 0L else d.screenMs
                    Text(SrioText.duration(ms), style = MaterialTheme.typography.headlineLarge, color = c.textPrimary)
                    Text("on screen", style = MaterialTheme.typography.labelMedium, color = c.textMuted)
                }
                HourLabels()
            }
            d.comparison?.let { if (headline != null) { Spacer(Modifier.height(RiyoSpacing.s)); RiyoDeltaPill(it) } }
            // Only numbers that exist. Never "0 · off · –".
            val stats = buildList {
                when {
                    r?.checks != null && r.checks > 0 -> add(r.checks.toString() to "estimated checks")
                    d.unlocks > 0 -> add(d.unlocks.toString() to "unlocks")
                }
                if (r != null && r.switches > 0) add(r.switches.toString() to "app switches")
                if (analysis && r?.linked != null && r.linked > 0) add(r.linked.toString() to "pulled in by a notification")
                if (r != null && r.longestMs >= 5 * 60_000L) add(SrioText.duration(r.longestMs) to "longest stretch")
            }.take(3)
            if (stats.isNotEmpty()) {
                Spacer(Modifier.height(RiyoSpacing.l))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    stats.forEachIndexed { i, (v, l) ->
                        if (i > 0) Box(Modifier.width(1.dp).height(36.dp).background(c.divider))
                        RiyoStat(v, l, Modifier.weight(1f))
                    }
                }
            }
            if (!analysis) TextButton(onClick = onEnableAnalysis) { Text("See which notifications pull you in") }
            if (picked < 0) Text("Tap the ring to open an hour.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        }
    }
}

@Composable
private fun HourLabels() {
    val c = RiyoTheme.colors
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val half = maxWidth / 2
        @Composable fun L(text: String, dx: Float, dy: Float) =
            Text(text, style = MaterialTheme.typography.labelSmall, color = c.textMuted,
                modifier = Modifier.align(Alignment.Center).offset(half * dx, half * dy))
        L("12 AM", 0f, -0.93f); L("6 AM", 0.9f, 0f); L("12 PM", 0f, 0.93f); L("6 PM", -0.9f, 0f)
    }
}

/** 24 rays around the clock (midnight at the top, clockwise). */
@Composable
internal fun DayRing(d: SrioDayModel, r: DayRollup?, focus: List<ModePeriod>?, picked: Int, onPick: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = RiyoTheme.colors
    var started by remember { mutableStateOf(false) }
    val grow by animateFloatAsState(if (started) 1f else 0f, tween(RiyoMotion.LONG * 2), label = "ring")
    LaunchedEffect(Unit) { started = true }
    val max = d.rhythm.maxOfOrNull { it.screenMs }?.coerceAtLeast(5 * 60_000L) ?: (5 * 60_000L)
    val nowHour = java.time.LocalTime.now().let { it.hour + it.minute / 60f }
    val zone = java.time.ZoneId.systemDefault()
    val dayStart = d.day.atStartOfDay(zone).toInstant().toEpochMilli()
    val desc = d.rhythm.filter { it.screenMs > 0 }.joinToString { "${SrioText.window(it.hour, it.hour + 1)} ${SrioText.duration(it.screenMs)}" }
    Canvas(modifier.semantics { contentDescription = "Your day as a clock. $desc" }.pointerInput(d.day) {
        detectTapGestures { o ->
            val cx = size.width / 2f; val cy = size.height / 2f
            val dist = kotlin.math.hypot(o.x - cx, o.y - cy)
            if (dist < size.width * 0.18f) { onPick(-1); return@detectTapGestures }
            var a = atan2(o.x - cx, -(o.y - cy)).toDouble()          // 0 at top, clockwise
            if (a < 0) a += 2 * PI
            onPick(((a / (2 * PI)) * 24).toInt().coerceIn(0, 23))
        }
    }) {
        val cx = size.width / 2f; val cy = size.height / 2f
        val outer = size.minDimension / 2f * 0.78f
        val inner = outer * 0.6f
        fun at(hour: Float, radius: Float): Offset {
            val a = hour / 24f * 2f * PI.toFloat() - PI.toFloat() / 2f
            return Offset(cx + radius * cos(a), cy + radius * sin(a))
        }
        // Night (11 PM – 6 AM), softly shaded.
        val bandMid = (inner + outer) / 2f; val band = outer - inner + 10.dp.toPx()
        drawArc(c.deepTeal.copy(alpha = if (c.isDark) 0.16f else 0.06f), startAngle = 23f * 15f - 90f, sweepAngle = 7f * 15f, useCenter = false,
            style = Stroke(band), topLeft = Offset(cx - bandMid, cy - bandMid), size = androidx.compose.ui.geometry.Size(bandMid * 2, bandMid * 2))
        // Focus / Work periods: an outer arc.
        focus?.forEach { p ->
            val a = ((maxOf(p.start, dayStart) - dayStart) / 3_600_000f).coerceIn(0f, 24f)
            val b = ((minOf(p.end, dayStart + 86_400_000L) - dayStart) / 3_600_000f).coerceIn(0f, 24f)
            if (b > a) drawArc(c.olive, a * 15f - 90f, (b - a) * 15f, useCenter = false, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round),
                topLeft = Offset(cx - outer - 6.dp.toPx(), cy - outer - 6.dp.toPx()),
                size = androidx.compose.ui.geometry.Size((outer + 6.dp.toPx()) * 2, (outer + 6.dp.toPx()) * 2))
        }
        val width = (2f * PI.toFloat() * inner / 24f) * 0.55f
        for (h in 0 until 24) {
            val mid = h + 0.5f
            drawLine(c.chartTrack, at(mid, inner), at(mid, outer), strokeWidth = width * 0.45f, cap = StrokeCap.Round)
            val ms = d.rhythm.getOrNull(h)?.screenMs ?: 0L
            if (ms > 0) {
                val len = inner + (outer - inner) * (ms.toFloat() / max) * grow
                val color = if (h == picked) c.terracotta else c.teal
                drawLine(color, at(mid, inner), at(mid, len.coerceAtLeast(inner + width * 0.6f)), strokeWidth = width, cap = StrokeCap.Round)
            }
            // Pulled in by a notification this hour: a warm dot just inside the ray.
            val linked = r?.hourLinked?.getOrNull(h) ?: 0
            if (linked > 0) drawCircle(c.sun, radius = (2.5f + linked.coerceAtMost(4)).dp.toPx() / 2f + 1.5f, center = at(mid, inner - 9.dp.toPx()))
        }
        if (d.isToday) {
            val p = at(nowHour, outer + 2.dp.toPx())
            drawCircle(c.sun.copy(alpha = 0.25f), radius = 11.dp.toPx(), center = p)
            drawCircle(c.sun, radius = 5.5.dp.toPx(), center = p)
        }
    }
}

/**
 * "What pulled you in": the apps whose own notifications were followed by opening them within two
 * minutes, with one tap to hold their routine notifications quietly (real updates still come through).
 */
@Composable
internal fun PullsCard(apps: List<AppLine>, quietApps: Set<String>, onProtect: (AppLine) -> Unit, onUndo: (AppLine) -> Unit) {
    val c = RiyoTheme.colors
    val pulls = apps.filter { (it.afterNotification ?: 0) > 0 }.sortedByDescending { it.afterNotification }.take(3)
    if (pulls.isEmpty()) return
    RiyoSurface {
        Column {
            Text("What pulled you in", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
            Text("Opens that came within 2 minutes of that app's own notification.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            Spacer(Modifier.height(RiyoSpacing.s))
            val top = pulls.first().afterNotification ?: 1
            pulls.forEach { a ->
                val n = a.afterNotification ?: 0
                val held = a.packageName in quietApps
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(a.label, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
                        Box(Modifier.padding(top = 4.dp).fillMaxWidth(0.9f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.chartTrack)) {
                            Box(Modifier.fillMaxWidth(n / top.toFloat()).height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.sun))
                        }
                        Text(if (n == 1) "Pulled you in once" else "Pulled you in $n times", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                    }
                    if (held) TextButton(onClick = { onUndo(a) }) { Text("Held quietly ✓", color = c.success) }
                    else TextButton(onClick = { onProtect(a) }) { Text("Protect") }
                }
            }
            Text("Protect holds that app's routine notifications in Held quietly; people and real updates still come through.",
                style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** Once a week, one question. "Not quite" turns the best evidence into a one-tap experiment. */
@Composable
internal fun WeekQuestion(hasIdea: Boolean, onYes: () -> Unit, onNotQuite: () -> Unit) {
    val c = RiyoTheme.colors
    RiyoSurface(color = c.sandContainer) {
        Row(verticalAlignment = Alignment.Top) {
            RiyoIconTile(RiyoGlyphs.Insight, c.terracotta, size = 40.dp)
            Spacer(Modifier.width(RiyoSpacing.s))
            Column(Modifier.weight(1f)) {
                Text("Was this week how you wanted it?", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Text(if (hasIdea) "If not, Riyo has one small thing to try, based on your own week." else "Your answer stays on this phone.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.m)) {
                    TextButton(onClick = onYes, contentPadding = PaddingValues(0.dp)) { Text("Yes, mostly") }
                    TextButton(onClick = onNotQuite, contentPadding = PaddingValues(0.dp)) { Text("Not quite") }
                }
            }
        }
    }
}

/**
 * Phase 5C — LIFE MINUTES: the time away from the phone, measured. "Reclaimed" only above the user's own
 * usual by this time (≥ 3 comparable days), so the number is evidence, not a guess.
 */
@Composable
internal fun LifeMinutesCard(l: com.riyo.app.domain.behaviour.LifeMinutes) {
    val c = RiyoTheme.colors
    RiyoSurface {
        Row(verticalAlignment = Alignment.Top) {
            RiyoIconTile(RiyoGlyphs.Personal, c.olive, size = 44.dp)
            Spacer(Modifier.width(RiyoSpacing.s))
            Column(Modifier.weight(1f)) {
                Text("Life minutes", style = MaterialTheme.typography.labelMedium, color = c.textMuted)
                Text("${SrioText.duration(l.awayMs)} away from your phone", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                if (l.longestFrom != null && l.longestTo != null && l.longestMs >= 15 * 60_000L) {
                    Text("Longest stretch: ${SrioText.duration(l.longestMs)} (${com.riyo.app.ui.components.formatTime(l.longestFrom)} – ${com.riyo.app.ui.components.formatTime(l.longestTo)})",
                        style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
                l.reclaimedMs?.let { RiyoDeltaPill("${SrioText.duration(it)} more than your usual ${l.type.label} by now", Modifier.padding(top = 6.dp)) }
                    ?: if (l.usualByNowMs == null) Text("Your usual is still forming.", style = MaterialTheme.typography.bodySmall, color = c.textMuted) else Unit
                Text("Waking hours, gaps of 5 minutes or more between screen-on times.", style = MaterialTheme.typography.labelSmall, color = c.textMuted,
                    modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

/** Phase 5C — tomorrow's attention weather, with one tap to plan Focus for the calmest stretch. */
@Composable
internal fun ForecastCard(f: com.riyo.app.domain.behaviour.Forecast, onPlan: ((Int) -> Unit)?) {
    val c = RiyoTheme.colors
    RiyoSurface {
        Column {
            Text("Tomorrow's attention forecast", style = MaterialTheme.typography.labelMedium, color = c.textMuted)
            Text(f.headline, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
            Spacer(Modifier.height(RiyoSpacing.s))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
                f.parts.forEach { p ->
                    val tone = when (p.weather) { com.riyo.app.domain.behaviour.Weather.CALM -> c.aquaContainer; com.riyo.app.domain.behaviour.Weather.BUSY -> c.sandContainer
                        com.riyo.app.domain.behaviour.Weather.STORMY -> c.attention.copy(alpha = 0.18f) }
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(tone).padding(10.dp)) {
                        Text(p.name, style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                        Text(p.weather.label.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                        Text(if (p.expected == 1) "~1 interruption" else "~${p.expected} interruptions", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                        p.known.firstOrNull()?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = c.textSecondary, maxLines = 1) }
                    }
                }
            }
            f.calmest?.let { (a, b) ->
                Row(Modifier.fillMaxWidth().padding(top = RiyoSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                    Text("Calmest stretch: ${SrioText.window(a, b)}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.weight(1f))
                    if (onPlan != null) TextButton(onClick = { onPlan(a) }) { Text("Plan Focus") }
                }
            }
            Text("From your own last ${f.days} similar days and what's already known for tomorrow.", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
        }
    }
}

/**
 * Phase 5D — FLOW GUARD. Offered when the user already has real stretches; once on, says what it did.
 * Honest about Android: the sound has already played; Riyo keeps the shade calm, it doesn't silence.
 */
@Composable
internal fun FlowGuardCard(on: Boolean, heldToday: Int, longestMs: Long, onToggle: (Boolean) -> Unit) {
    val c = RiyoTheme.colors
    RiyoSurface(color = if (on) c.surface else c.aquaContainer.copy(alpha = 0.6f)) {
        Row(verticalAlignment = Alignment.Top) {
            RiyoIconTile(RiyoGlyphs.Insight, c.teal, size = 40.dp)
            Spacer(Modifier.width(RiyoSpacing.s))
            Column(Modifier.weight(1f)) {
                Text("Flow Guard", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Text(
                    if (on) (if (heldToday > 0) "$heldToday low-priority notification${if (heldToday == 1) "" else "s"} waited while you were in a stretch today."
                        else "On. When you've been in one app for 20 minutes, low-priority notifications from other apps wait.")
                    else "You had a ${SrioText.duration(longestMs)} stretch today. Want Riyo to keep low-priority notifications out of your shade during stretches like that?",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                Text("Android plays the sound before Riyo sees a notification, so this keeps your shade calm; it doesn't silence your phone.",
                    style = MaterialTheme.typography.labelSmall, color = c.textMuted, modifier = Modifier.padding(top = 4.dp))
                TextButton(onClick = { onToggle(!on) }, contentPadding = PaddingValues(horizontal = 0.dp)) { Text(if (on) "Turn off" else "Turn on") }
            }
        }
    }
}
