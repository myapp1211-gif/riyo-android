package com.riyo.app.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.NotificationSignal
import com.riyo.app.domain.engine.SignalCounts
import com.riyo.app.domain.engine.SignalDay
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.Routes
import com.riyo.app.ui.SignalViewModel
import com.riyo.app.ui.theme.RiyoTheme

/*
 * YOUR SIGNAL — what entered your digital world and what Riyo did with it. One stream: everything
 * received splits into what was surfaced and what was held quietly; handled is what has been dealt
 * with. Each number is its own concept; none of them is a grade.
 */

/** The stream: one bar of everything received, surfaced and held quietly as its two named parts. */
@Composable
internal fun SignalStream(s: SignalCounts, modifier: Modifier = Modifier) {
    val c = RiyoTheme.colors
    val total = s.received.coerceAtLeast(1)
    val surfacedF by animateFloatAsState(s.surfaced.toFloat() / total, tween(700), label = "surf")
    val heldF by animateFloatAsState(s.heldQuietly.toFloat() / total, tween(700), label = "held")
    Column(modifier.semantics {
        contentDescription = "${s.received} notifications received, ${s.surfaced} surfaced, ${s.handled} handled, ${s.heldQuietly} held quietly."
    }) {
        Canvas(Modifier.fillMaxWidth().height(14.dp)) {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(c.chartTrack, size = size, cornerRadius = r)
            drawRoundRect(c.olive.copy(alpha = 0.55f), topLeft = Offset(size.width * (1 - heldF), 0f), size = Size(size.width * heldF, size.height), cornerRadius = r)
            drawRoundRect(c.sun, size = Size(size.width * surfacedF, size.height), cornerRadius = r)
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Figure(NotificationSignal.compact(s.received), "received", c.textPrimary)
            Figure(NotificationSignal.compact(s.surfaced), "surfaced", c.sun)
            Figure(NotificationSignal.compact(s.handled), "handled", c.teal)
            Figure(NotificationSignal.compact(s.heldQuietly), "held quietly", c.olive)
        }
    }
}

@Composable
private fun Figure(value: String, label: String, dot: androidx.compose.ui.graphics.Color) {
    val c = RiyoTheme.colors
    Column {
        Text(value, style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(6.dp).height(6.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(5.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = c.textMuted)
        }
    }
}

/** Where it came from: areas by volume, as quiet bars. */
@Composable
internal fun SignalBySpace(bySpace: List<Pair<String, Int>>, max: Int = 7) {
    val c = RiyoTheme.colors
    val top = bySpace.take(max)
    val most = (top.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
    top.forEach { (label, n) ->
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary, modifier = Modifier.width(110.dp), maxLines = 1)
            Box(Modifier.weight(1f).height(8.dp).clip(CircleShape).background(c.chartTrack)) {
                Box(Modifier.fillMaxWidth(n.toFloat() / most).height(8.dp).clip(CircleShape).background(c.teal.copy(alpha = 0.8f)))
            }
            Text(NotificationSignal.compact(n), style = MaterialTheme.typography.labelLarge, color = c.textSecondary,
                modifier = Modifier.width(48.dp).padding(start = 10.dp))
        }
    }
}

/** Received per day, oldest first, today lit. Real counters only; a zero day is a flat mark. */
@Composable
internal fun SignalDays(days: List<SignalDay>) {
    val c = RiyoTheme.colors
    val max = (days.maxOfOrNull { it.received } ?: 0).coerceAtLeast(1)
    Canvas(Modifier.fillMaxWidth().height(72.dp).semantics {
        contentDescription = "Notifications by day: " + days.takeLast(7).joinToString { "${it.day.dayOfWeek.name.take(3).lowercase()} ${it.received}" }
    }) {
        val w = size.width / days.size.coerceAtLeast(1)
        days.forEachIndexed { i, d ->
            val h = if (d.received <= 0) 2.dp.toPx() else size.height * (0.1f + 0.9f * d.received / max)
            drawRoundRect(if (i == days.lastIndex) c.teal else c.teal.copy(alpha = 0.4f), Offset(i * w + w * 0.18f, size.height - h), Size(w * 0.64f, h), CornerRadius(w))
        }
    }
}

/** TODAY'S SIGNAL: opened from Home. The whole picture, then the way into Spio. */
@Composable
internal fun SignalSheet(nav: Nav, onClose: () -> Unit) {
    val vm: SignalViewModel = viewModel(factory = RiyoViewModels.Factory)
    val s by vm.state.collectAsStateWithLifecycle()
    val c = RiyoTheme.colors
    val counts = s.counts ?: return
    Text("TODAY'S SIGNAL", style = MaterialTheme.typography.labelMedium, color = c.textMuted, letterSpacing = 1.6.sp)
    Text("${counts.received} notifications", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary, modifier = Modifier.padding(top = 2.dp))
    SignalStream(counts, Modifier.padding(top = 14.dp))
    s.compare?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 10.dp)) }
    if (counts.bySpace.isNotEmpty()) {
        Text("MOST ACTIVE", style = MaterialTheme.typography.labelMedium, color = c.textMuted, letterSpacing = 1.6.sp, modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))
        SignalBySpace(counts.bySpace)
    }
    TextButton(onClick = { onClose(); nav.to(Routes.SPIO_SIGNAL) }, modifier = Modifier.padding(top = 8.dp)) { Text("View in Spio  →") }
}

/** Spio's notification intelligence: Today, 7 Days, 30 Days. */
@Composable
fun SpioSignalScreen(nav: Nav) {
    val vm: SignalViewModel = viewModel(factory = RiyoViewModels.Factory)
    val s by vm.state.collectAsStateWithLifecycle()
    val period by vm.period.collectAsStateWithLifecycle()
    val c = RiyoTheme.colors
    RiyoScaffold(title = "Your signal", onBack = nav::back, subtitle = "What entered your digital world, and what Riyo did with it.",
        header = { com.riyo.app.ui.design.RiyoSegmented(SignalViewModel.Period.entries.map { it.label }, period.ordinal, onSelect = { vm.period.value = SignalViewModel.Period.entries[it] }) }) {
        val counts = s.counts ?: return@RiyoScaffold
        item(key = "stream") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp)) {
                Text("${counts.received} notifications", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                SignalStream(counts, Modifier.padding(top = 14.dp))
                if (counts.notImportant > 0) Text("${counts.notImportant} you marked not important", style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary, modifier = Modifier.padding(top = 8.dp))
                if (s.period.days > s.keptDays) Text("Riyo keeps notifications for ${s.keptDays} days, so this breakdown covers those; the daily totals below go back 30 days.",
                    style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(top = 8.dp))
            }
        }
        item(key = "days") {
            SrioLabel("Day by day")
            SignalDays(if (s.period == SignalViewModel.Period.MONTH) s.days else s.days.takeLast(7))
            s.compare?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp, start = 4.dp)) }
        }
        if (counts.bySpace.isNotEmpty()) item(key = "spaces") {
            SrioLabel("Where it came from")
            SignalBySpace(counts.bySpace, max = 12)
        }
        item(key = "meaning") {
            Text("Received: notifications Riyo observed and kept. Surfaced: ones Riyo decided deserved your attention. Handled: dealt with, by you in Riyo " +
                "or as Android reported. Held quietly: low-priority ones kept out of your way. Counts only; never the messages.",
                style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(horizontal = 4.dp, vertical = 16.dp))
        }
    }
}
