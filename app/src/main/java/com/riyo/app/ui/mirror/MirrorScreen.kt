package com.riyo.app.ui.mirror

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.data.local.MirrorStatementEntity
import com.riyo.app.data.repository.MirrorRepository
import com.riyo.app.domain.lio.LabelKind
import com.riyo.app.domain.lio.LioMemory
import com.riyo.app.domain.mirror.DayShape
import com.riyo.app.domain.mirror.MirrorFormat
import com.riyo.app.domain.mirror.MirrorTemplate
import com.riyo.app.domain.mirror.MirrorText
import com.riyo.app.domain.mirror.Stretch
import com.riyo.app.evidence.Domain
import com.riyo.app.ui.MirrorViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.screens.RiyoScaffold
import com.riyo.app.ui.screens.SrioLabel
import com.riyo.app.ui.theme.RiyoTheme
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

private val rangeFmt = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

/**
 * "Your week, as Riyo saw it" (Freeze §15; PHASE2C1_PLAN M1–M8, N1–N5). Pull-only. Sections in the frozen order:
 * header and coverage line, What stood out, The week's shape, What you recorded, one timeline, Your turn. Neutral text only:
 * no colour says good or bad.
 */
@Composable
fun MirrorScreen(nav: Nav) {
    val vm: MirrorViewModel = viewModel(factory = RiyoViewModels.Factory)
    val ui by vm.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.load() }
    val c = RiyoTheme.colors
    var why by remember { mutableStateOf<MirrorStatementEntity?>(null) }
    var evidenceFor by remember { mutableStateOf<MirrorStatementEntity?>(null) }

    RiyoScaffold(title = "Your week", onBack = nav::back) {
        if (ui.loading) return@RiyoScaffold
        when (val o = ui.opened) {
            null -> item(key = "none") { Text(MirrorText.FIRST_WEEK, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary) }
            is MirrorRepository.Opened.FirstWeekPending -> item(key = "first") { Text(MirrorText.FIRST_WEEK, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary) }
            is MirrorRepository.Opened.Week -> {
                val v = o.view
                // 1. Header and coverage line.
                item(key = "header") {
                    Column(Modifier.padding(horizontal = 4.dp)) {
                        Text(MirrorText.HEADER, style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
                        Text("${v.week.monday.format(rangeFmt)} – ${v.week.monday.plusDays(6).format(rangeFmt)}", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                        Spacer(Modifier.height(6.dp))
                        Text(MirrorText.BASED_ON, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                        if (v.limitedVisibility) Text(MirrorText.LIMITED, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                        if (v.evidenceExpired) Text(MirrorText.EXPIRED, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                        Row {
                            v.previous?.let { p -> TextButton(onClick = { vm.load(p) }) { Text("Previous week", color = c.teal) } }
                            v.next?.let { n -> TextButton(onClick = { vm.load(n) }) { Text("Next week", color = c.teal) } }
                        }
                    }
                }
                // 2. What stood out.
                item(key = "stood-label") { SrioLabel("What stood out") }
                if (v.statements.isEmpty()) item(key = "nothing") { RiyoCard { Text(MirrorText.NOTHING, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary) } }
                v.statements.forEach { s ->
                    item(key = "s-${s.id}") {
                        RiyoCard {
                            Text(s.text, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
                            Row {
                                TextButton(onClick = { evidenceFor = s }) { Text("View evidence", color = c.teal) }
                                TextButton(onClick = { vm.notTrue(s.id) }) { Text("Not true", color = c.teal) }
                                TextButton(onClick = { why = s }) { Text("Why am I seeing this?", color = c.teal) }
                            }
                        }
                    }
                }
                // 3. The week's shape (Level A): counts per covered hour; a day below coverage shows limited visibility, never zero.
                item(key = "shape-label") { SrioLabel("The week's shape") }
                item(key = "shape") { RiyoCard { v.shape.forEach { ShapeRow(it) } } }
                // 4. What you recorded (your own content, shown as yours).
                item(key = "recorded-label") { SrioLabel("What you recorded") }
                item(key = "recorded") {
                    RiyoCard {
                        if (ui.moments.isEmpty()) Text("You haven't recorded anything yet.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                        ui.moments.forEach { MomentLine(it) }
                    }
                }
                // 5. One timeline: your Moments and observed stretches, in time order; no lines, no relating words (N5).
                item(key = "timeline-label") { SrioLabel("Timeline") }
                item(key = "timeline") { RiyoCard { Timeline(ui.moments, v.timeline, v) } }
                // 6. Your turn.
                item(key = "turn-label") { SrioLabel("Your turn") }
                item(key = "turn") { RiyoCard { NoteField(v.note) { vm.setNote(v.week.monday, it) } } }
            }
        }
    }

    why?.let { s ->
        AlertDialog(onDismissRequest = { why = null }, confirmButton = { TextButton(onClick = { why = null }) { Text("Close") } },
            title = { Text("Why am I seeing this?") }, text = { Text(s.why) })
    }
    evidenceFor?.let { s ->
        val v = (ui.opened as? MirrorRepository.Opened.Week)?.view
        val domain = runCatching { MirrorTemplate.valueOf(s.template).domain }.getOrNull()
        AlertDialog(onDismissRequest = { evidenceFor = null }, confirmButton = { TextButton(onClick = { evidenceFor = null }) { Text("Close") } },
            title = { Text("Evidence") },
            text = {
                Column {
                    Text("Based on ${s.evidenceIds.split(';').size} evidence records.", style = MaterialTheme.typography.bodySmall)
                    v?.shape?.forEach { ShapeRow(it, only = domain) }
                }
            })
    }
}

/** One day of the week's shape. Rates are per covered hour; no rate (never zero) when the day is below coverage. */
@Composable
private fun ShapeRow(d: DayShape, only: Domain? = null) {
    val c = RiyoTheme.colors
    val notif = (d.notificationsPerHour?.let { "${MirrorFormat.rate(it)} notifications an hour" } ?: "notifications: limited visibility") +
        " (${d.dioCoveredHours} of ${d.hours} hours covered)"
    val checks = (d.checksPerHour?.let { "${MirrorFormat.rate(it)} phone checks an hour" } ?: "phone checks: limited visibility") +
        " (${d.fioCoveredHours} of ${d.hours} hours covered)"
    val parts = when (only) { Domain.DIO -> listOf(notif); Domain.FIO -> listOf(checks); else -> listOf(notif, checks) }
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(MirrorFormat.day(d.date), style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
        parts.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textSecondary) }
    }
}

/** A Moment as the user's own record: their heading, labels and description, with its provenance (B1, B4). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MomentLine(m: LioMemory) {
    val c = RiyoTheme.colors
    val zone = java.time.ZoneId.systemDefault()
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(m.heading, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
        Text("${m.provenance.replaceFirstChar { it.uppercase() }} · ${MirrorFormat.day(Instant.ofEpochMilli(m.start).atZone(zone).toLocalDate())} ${MirrorFormat.clock(m.start, zone)}",
            style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        val labels = listOfNotNull(m.label(LabelKind.PLACE)?.text, m.label(LabelKind.ACTIVITY)?.text)
        if (labels.isNotEmpty()) Text(labels.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        m.notes?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textSecondary) }
    }
}

/** N5: Moments and eligible observed stretches, chronological, each on its own line. No counts here. */
@Composable
private fun Timeline(moments: List<LioMemory>, stretches: List<Stretch>, v: MirrorRepository.View) {
    val c = RiyoTheme.colors
    val z = v.week.zone
    val items = moments.map { it.start to "${MirrorFormat.day(v.week.dateOf(it.start))} ${MirrorFormat.clock(it.start, z)} · ${it.heading}" } +
        stretches.map { it.start to "${MirrorFormat.day(v.week.dateOf(it.start))} ${MirrorFormat.clock(it.start, z)}–${MirrorFormat.clock(it.end, z)} · Observed stretch without a phone check" }
    items.sortedBy { it.first }.forEach { Text(it.second, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(vertical = 2.dp)) }
}

/** OD-F9 prompt and the optional note (Freeze §22): saved only when you press Save; never read by anything else. */
@Composable
private fun NoteField(value: String?, onSave: (String?) -> Unit) {
    val c = RiyoTheme.colors
    var text by remember(value) { mutableStateOf(value.orEmpty()) }
    Text(MirrorText.PROMPT, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
    Spacer(Modifier.height(6.dp))
    OutlinedTextField(text, { text = it.take(MirrorRepository.MAX_NOTE) }, modifier = Modifier.fillMaxWidth(), maxLines = 4,
        placeholder = { Text("Optional") })
    if (text.trim() != value.orEmpty()) TextButton(onClick = { onSave(text.trim().ifBlank { null }) }) { Text("Save", color = c.teal) }
}
