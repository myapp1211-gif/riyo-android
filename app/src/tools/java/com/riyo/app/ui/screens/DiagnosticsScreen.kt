package com.riyo.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.Candidate
import com.riyo.app.ui.DiagnosticsViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel

/**
 * Developer-only validation view (debug builds). Everything is computed on the phone; nothing
 * leaves it. Candidate rows show app, Space, level and event type, never message text.
 */
@Composable
fun DiagnosticsScreen(nav: Nav) {
    val vm: DiagnosticsViewModel = viewModel(factory = RiyoViewModels.Factory)
    val r by vm.report.collectAsStateWithLifecycle()
    val b by vm.behaviour.collectAsStateWithLifecycle()
    val ch by vm.change.collectAsStateWithLifecycle()
    val people by vm.people.collectAsStateWithLifecycle()
    val lio by vm.lio.collectAsStateWithLifecycle()
    val ev by vm.evidence.collectAsStateWithLifecycle()
    val failedSaves by vm.failedSaveAttempts.collectAsStateWithLifecycle()

    RiyoScaffold(title = "Diagnostics", onBack = nav::back) {
        val report = r ?: return@RiyoScaffold
        item { SectionLabel("Pipeline", Modifier.padding(start = 4.dp)) }
        item {
            Metrics(
                "Stored" to report.stored,
                "Ignored by policy (Don't collect)" to report.ignoredByPolicy,
                "Skipped by the listener (ongoing, summaries…)" to report.filteredAtSource,
                "Grouped re-posts" to report.grouped,
                "Failed save attempts today" to failedSaves,
                "Events detected" to report.eventsDetected,
            )
        }
        item { SectionLabel("Attention now", Modifier.padding(start = 4.dp)) }
        item {
            Metrics("Now" to report.now, "Today" to report.today, "Later" to report.later, "Moved from Now to Today" to report.movedToToday)
        }
        item { SectionLabel("By level", Modifier.padding(start = 4.dp)) }
        item {
            Metrics(*com.riyo.app.domain.model.PriorityLevel.entries.map { it.label to (report.byLevel[it] ?: 0) }.toTypedArray())
        }
        item { SectionLabel("Noise by kind", Modifier.padding(start = 4.dp)) }
        item { Metrics(*com.riyo.app.domain.engine.NoiseKind.entries.map { it.label to (report.noiseByKind[it] ?: 0) }.toTypedArray()) }
        item { SectionLabel("Accuracy vs your labels", Modifier.padding(start = 4.dp)) }
        item {
            Metrics(
                "Labelled by you" to report.labelled,
                "Riyo agreed" to report.labelAgreed,
                *report.labelMisses.entries.sortedByDescending { it.value }.map { "Should be ${it.key.substringBefore(" →")}, Riyo said ${it.key.substringAfter("→ ")}" to it.value }.toTypedArray(),
            )
        }
        item { SectionLabel("People & conversations", Modifier.padding(start = 4.dp)) }
        item {
            Metrics(
                "Sender rules" to report.senderRules,
                "Conversation rules" to report.conversationRules,
                "Suggestions waiting" to report.suggestionsPending,
                "Suggestions accepted" to report.suggestionsAccepted,
                "Suggestions declined" to report.suggestionsDeclined,
            )
        }
        item { SectionLabel("Attention mode · ${report.currentMode.label}", Modifier.padding(start = 4.dp)) }
        item {
            Metrics(
                "Mode changes" to report.modeChanges,
                "Kept quiet by a mode" to report.quietedByMode,
                "Surfaced despite the mode (protected)" to report.surfacedDespiteMode,
                "Overrides after a mode held it back" to report.overridesAfterMode,
                "Held back right now" to report.heldNow,
            )
        }
        item { SectionLabel("Lifecycle & feedback", Modifier.padding(start = 4.dp)) }
        item {
            Metrics(
                "Handled" to report.handled, "Not important" to report.dismissed, "Expired" to report.expired,
                "More like this" to report.thumbsUp, "Less like this" to report.thumbsDown, "Moved to another area" to report.corrections,
            )
        }
        item { SectionLabel("By area", Modifier.padding(start = 4.dp)) }
        item { Metrics(*report.bySpace.entries.sortedByDescending { it.value }.map { it.key.label to it.value }.toTypedArray()) }
        if (report.eventsByType.isNotEmpty()) {
            item { SectionLabel("Events by type", Modifier.padding(start = 4.dp)) }
            item { Metrics(*report.eventsByType.entries.sortedByDescending { it.value }.map { it.key.label to it.value }.toTypedArray()) }
        }
        b?.let { (day, roll) ->
            item { SectionLabel("Behaviour · ${day.day}", Modifier.padding(start = 4.dp)) }
            item {
                Metrics(
                    "Screen attention (min)" to (day.screenTimeMs / 60_000).toInt(),
                    "App sessions" to day.sessions,
                    "Unlocks" to day.unlocks,
                    *(roll?.let { r -> listOfNotNull(
                        r.checks?.let { "Estimated checks" to it },
                        r.linked?.let { "Notification-linked interactions" to it },
                        r.bursts?.let { "Notification bursts (thread-first)" to it },
                        "Context switches" to r.switches,
                        "Runs of repeated short sessions" to r.repeatedRuns,
                        r.focusChecks?.let { "Checks during Focus / Work mode" to it },
                        "Longest single-app stretch (min)" to (r.longestMs / 60_000).toInt(),
                    ) } ?: emptyList()).toTypedArray(),
                )
            }
        }
        if (ch.first.isNotEmpty() || ch.second.isNotEmpty()) {
            item { SectionLabel("Experiments & goals", Modifier.padding(start = 4.dp)) }
            item {
                RiyoCard {
                    ch.first.forEach { e ->
                        val r = e.result
                        Text("${e.type.name} · ${e.status.name} · ${e.intervention.name} · ${e.durationDays} days from ${e.startDay}", style = MaterialTheme.typography.titleSmall)
                        Text("${e.metric.kind.name}${e.metric.window?.let { " $it" } ?: ""} · baseline ${e.baseline?.median?.let { "%.1f".format(it) } ?: "–"} (${e.baseline?.days ?: 0} d)" +
                            " · target ${e.target?.let { "%.1f".format(it) } ?: "–"} · result ${r?.value?.let { "%.1f".format(it) } ?: "–"} (${r?.days ?: 0} d)" +
                            " · ${r?.confidence?.name ?: "–"} · held ${e.heldCount} · feedback ${e.feedback?.name ?: "–"}",
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 6.dp))
                    }
                    ch.second.forEach { g ->
                        Text("Goal ${g.metric.kind.name}${g.metric.window?.let { " $it" } ?: ""} · ${g.status.name} · baseline ${g.baseline?.median?.let { "%.1f".format(it) } ?: "–"} · target ${"%.1f".format(g.target)}",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        if (lio.isNotEmpty()) {
            item { SectionLabel("Lio (counts only)", Modifier.padding(start = 4.dp)) }
            item { RiyoCard { lio.toSortedMap().forEach { (k, v) -> Text("$k: $v", style = MaterialTheme.typography.bodySmall) } } }
        }
        if (people.firstOrNull()?.second ?: 0 > 0) {
            item { SectionLabel("People and moments (counts only)", Modifier.padding(start = 4.dp)) }
            item { RiyoCard { people.forEach { (k, v) -> Text("$k: $v", style = MaterialTheme.typography.bodySmall) } } }
        }
        ev?.let { e ->
            item { SectionLabel("Evidence layer (Phase 2A, counts only)", Modifier.padding(start = 4.dp)) }
            item { Metrics(*(e.counts.map { (t, n) -> t.name to n } + ("Queued work" to e.pending) + e.links.map { (s, n) -> "Links $s" to n }).toTypedArray()) }
            if (e.queue.isNotEmpty()) item {
                RiyoCard {
                    Text("Queued work by kind", style = MaterialTheme.typography.titleSmall)
                    e.queue.forEach { q -> Text("${q.kind} · ${q.n} · attempts ${q.maxAttempts}" + (q.lastError?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodySmall) }
                }
            }
            e.coverageByDay.forEach { (domain, days) ->
                if (days.isNotEmpty()) item {
                    RiyoCard {
                        Text("Coverage · ${domain.name}", style = MaterialTheme.typography.titleSmall)
                        days.forEach { (day, states) ->
                            Text("$day · " + states.entries.sortedBy { it.key }.joinToString(" · ") { (s, ms) -> "$s ${ms / 60_000}m" },
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            listOf(com.riyo.app.evidence.Domain.DIO, com.riyo.app.evidence.Domain.FIO).forEach { d ->
                val lines = e.today[d].orEmpty()
                val changes = e.transitions[d].orEmpty()
                if (lines.isNotEmpty() || changes.isNotEmpty()) item {
                    RiyoCard {
                        Text("Today · ${d.name} (a gap between lines is UNKNOWN)", style = MaterialTheme.typography.titleSmall)
                        lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                        if (changes.isNotEmpty()) Text("Permission changes", style = MaterialTheme.typography.titleSmall)
                        changes.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
        candidates("False-positive candidates", report.falsePositives, nav)
        candidates("False-negative candidates", report.falseNegatives, nav)
        candidates("Review: money, travel, calendar below Important", report.reviewBelowImportant, nav)
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.candidates(title: String, list: List<Candidate>, nav: Nav) {
    item { SectionLabel("$title · ${list.size}", Modifier.padding(start = 4.dp)) }
    list.take(50).forEach { c ->
        item(key = "$title-${c.id}") {
            Column(Modifier.fillMaxWidth().clickable { nav.notification(c.id) }.padding(horizontal = 8.dp, vertical = 8.dp)) {
                Text("${c.appName} · ${c.space.label} · ${c.level.label}" + (c.eventType?.let { " · ${it.label}" } ?: ""),
                    style = MaterialTheme.typography.bodyMedium)
                Text(c.why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Metrics(vararg rows: Pair<String, Int>) {
    RiyoCard {
        rows.forEach { (label, value) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text("$value", style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}
