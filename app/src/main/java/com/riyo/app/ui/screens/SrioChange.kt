package com.riyo.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.behaviour.Confidence
import com.riyo.app.domain.behaviour.Ease
import com.riyo.app.domain.behaviour.ExperimentStatus
import com.riyo.app.domain.behaviour.ExperimentText
import com.riyo.app.domain.behaviour.ExperimentType
import com.riyo.app.domain.behaviour.Feedback
import com.riyo.app.domain.behaviour.GoalStatus
import com.riyo.app.domain.behaviour.Intervention
import com.riyo.app.domain.behaviour.MetricBaseline
import com.riyo.app.domain.behaviour.MetricKind
import com.riyo.app.domain.behaviour.MetricSpec
import com.riyo.app.domain.behaviour.SrioText
import com.riyo.app.domain.behaviour.Suggestion
import com.riyo.app.domain.behaviour.TimeUse
import com.riyo.app.ui.ExperimentView
import com.riyo.app.ui.GoalView
import com.riyo.app.ui.SrioState
import com.riyo.app.ui.SrioViewModel
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel
import java.time.format.DateTimeFormatter

/*
 * Phase 3C in Srio: a personal behaviour laboratory. Suggestions come only from evidence, nothing
 * starts without an explicit yes, results are described conservatively, and the reward is the change
 * itself: no points, badges or streaks, and no notifications from Riyo about any of it.
 */

/** A proposed experiment waiting for the user's decision (nothing is stored until they approve). */
data class Proposal(
    val type: ExperimentType,
    val title: String,
    val hypothesis: String,
    val metric: MetricSpec,
    val interventions: List<Intervention>,
    val suggestionKey: String? = null,
)

private val shortDate = DateTimeFormatter.ofPattern("d MMM")

private fun unit(m: MetricSpec, v: Double) = ExperimentText.number(v, m.kind.unit)

// ====================================================================== EXPERIMENTS

internal fun LazyListScope.experiments(
    s: SrioState, vm: SrioViewModel, label: (String) -> String,
    onPropose: (Proposal) -> Unit, onNewExperiment: () -> Unit, onNewGoal: () -> Unit,
) {
    item {
        Text("What am I trying?", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
    }
    if (s.suggestions.isNotEmpty()) {
        item { SectionLabel("Would you like to try something?", Modifier.padding(start = 4.dp, top = 4.dp)) }
        s.suggestions.forEach { sg -> item(key = sg.key) { SuggestionCard(sg, s.settings.experimentDays, onTry = { onPropose(sg.toProposal()) }, onNotNow = { vm.notNow(sg) }) } }
    }
    if (s.active.isNotEmpty()) {
        item { SectionLabel("Active", Modifier.padding(start = 4.dp, top = 8.dp)) }
        s.active.forEach { v -> item(key = "a${v.experiment.id}") { ActiveCard(v, label) { vm.stop(v.experiment.id) } } }
    }
    if (s.finished.isNotEmpty()) {
        item { SectionLabel("Completed", Modifier.padding(start = 4.dp, top = 8.dp)) }
        s.finished.forEach { v -> item(key = "c${v.experiment.id}") { ResultCard(v, label, vm) } }
    }
    if (s.goals.isNotEmpty()) {
        item { SectionLabel("Goals", Modifier.padding(start = 4.dp, top = 8.dp)) }
        s.goals.forEach { g -> item(key = "g${g.goal.id}") { GoalCard(g, label) { vm.setGoalStatus(g.goal.id, GoalStatus.CANCELLED) } } }
    }
    item {
        Row(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onNewExperiment) { Text("New experiment") }
            OutlinedButton(onClick = onNewGoal) { Text("New goal") }
        }
    }
    if (s.suggestions.isEmpty() && s.active.isEmpty() && s.finished.isEmpty() && s.goals.isEmpty()) {
        item {
            Text(if (s.settings.allowSuggestions) "No suggestions yet. Riyo suggests an experiment only when a pattern has enough evidence behind it; you can also start your own."
            else "Suggestions are off (Behaviour & privacy). You can still start your own experiment or goal.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
        }
    }
    item {
        Text("Riyo never blocks apps, changes Do Not Disturb or system settings, or sends you reminders about experiments. Results wait here until you look.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
    }
}

private fun Suggestion.toProposal() = Proposal(type, title, hypothesis, metric, interventions, key)

@Composable
private fun SuggestionCard(s: Suggestion, days: Int, onTry: () -> Unit, onNotNow: () -> Unit) {
    RiyoCard {
        Text(s.title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text("What we noticed: ${s.noticed}", style = MaterialTheme.typography.bodyMedium)
        Text("The idea: ${s.hypothesis}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp))
        Text(s.confidence.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = onTry) { Text("Try for $days days") }
            OutlinedButton(onClick = onNotNow) { Text("Not now") }
        }
    }
}

@Composable
private fun ActiveCard(v: ExperimentView, label: (String) -> String, onStop: () -> Unit) {
    val e = v.experiment
    var confirmStop by remember { mutableStateOf(false) }
    RiyoCard {
        Text(e.title, style = MaterialTheme.typography.titleMedium)
        Text("Day ${v.dayNumber} of ${e.durationDays} · ${if (v.daysLeft == 0) "last day" else "${v.daysLeft} day${if (v.daysLeft == 1) "" else "s"} to go"}",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LinearProgressIndicator(progress = { v.dayNumber.toFloat() / e.durationDays }, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp))
        Text("Measuring: ${e.metric.describe(label)}", style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Figure("Your usual", e.baseline?.let { unit(e.metric, it.median) } ?: "–", Modifier.weight(1f))
            Figure("So far", v.result?.let { unit(e.metric, it.value) } ?: "–", Modifier.weight(1f))
            Figure("Target", e.target?.let { unit(e.metric, it) } ?: "–", Modifier.weight(1f))
        }
        if (v.result == null) Text("Measured from the first complete day.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        Text("${e.intervention.label}${if (e.intervention == Intervention.HOLD_LOW_PRIORITY) " · ${e.heldCount} held so far" else ""}",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        TextButton(onClick = { confirmStop = true }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("Stop experiment") }
    }
    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text("Stop this experiment?") },
            text = { Text("Riyo stops measuring it${if (e.intervention == Intervention.HOLD_LOW_PRIORITY) " and stops holding notifications" else ""}. What was measured so far is kept.") },
            confirmButton = { TextButton(onClick = { confirmStop = false; onStop() }) { Text("Stop") } },
            dismissButton = { TextButton(onClick = { confirmStop = false }) { Text("Keep going") } },
        )
    }
}

@Composable
private fun Figure(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.titleMedium)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResultCard(v: ExperimentView, label: (String) -> String, vm: SrioViewModel) {
    val e = v.experiment
    val r = v.result
    RiyoCard {
        Text(e.title, style = MaterialTheme.typography.titleMedium)
        Text(if (e.status == ExperimentStatus.STOPPED) "Stopped · ${e.startDay.format(shortDate)}" else "Completed ${e.endDay.format(shortDate)} · ${e.durationDays} days",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (r == null) {
            Text("No complete day was measured during it, so there's nothing to compare.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
        } else {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
                Figure("before (your usual)", r.baseline?.let { unit(e.metric, it.median) } ?: "–", Modifier.weight(1f))
                Figure("during", unit(e.metric, r.value), Modifier.weight(1f))
                ExperimentText.percent(r)?.let { Figure("change", it, Modifier.weight(1f)) }
            }
            Text(ExperimentText.resultLine(e, r, label), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
            ExperimentText.coincided(r)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            ExperimentText.lessScreen(r)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Text("${r.confidence.label} · ${r.days} measured day${if (r.days == 1) "" else "s"} against ${r.baseline?.days ?: 0} before",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text("Did this feel useful?", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Feedback.entries.forEach { f -> FilterChip(e.feedback == f, { vm.feedback(e.id, f) }, { Text(f.label) }) }
        }
        if (e.feedback != null) {
            Text("Was it easy or difficult?", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Ease.entries.forEach { x -> FilterChip(e.ease == x, { vm.reflect(e.id, x, null, null) }, { Text(x.label) }) }
            }
            Text("Would you keep this?", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(e.keep == true, { vm.reflect(e.id, null, true, null) }, { Text("Yes") })
                FilterChip(e.keep == false, { vm.reflect(e.id, null, false, null) }, { Text("No") })
            }
            if (r?.lessScreenMin != null) {
                Text("Where did the time go? (optional, only what you say)", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeUse.entries.forEach { t ->
                        val on = t in e.timeUse
                        FilterChip(on, { vm.reflect(e.id, null, null, if (on) e.timeUse - t else e.timeUse + t) }, { Text(t.label) })
                    }
                }
            }
        }
    }
}

@Composable
private fun GoalCard(g: GoalView, label: (String) -> String, onCancel: () -> Unit) {
    val m = g.goal.metric
    RiyoCard {
        Text(g.goal.title, style = MaterialTheme.typography.titleMedium)
        Text(m.describe(label), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Figure("your usual", g.goal.baseline?.let { unit(m, it.median) } ?: "–", Modifier.weight(1f))
            Figure("recently", g.current?.let { unit(m, it) } ?: "–", Modifier.weight(1f))
            Figure("target", unit(m, g.goal.target), Modifier.weight(1f))
        }
        if (g.current != null && g.goal.baseline != null) LinearProgressIndicator(progress = { g.progress }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
        Text(when {
            g.goal.status == GoalStatus.COMPLETED -> "Reached by its end date."
            g.current == null -> "Measured from the first complete day."
            g.met -> "At or past your target over the last ${g.days} measured day${if (g.days == 1) "" else "s"}."
            else -> "Average of the last ${g.days} measured day${if (g.days == 1) "" else "s"}."
        }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (g.goal.status == GoalStatus.ACTIVE) TextButton(onClick = onCancel, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("Remove goal") }
    }
}

// ====================================================================== APPROVAL

/**
 * The explicit yes. Shows what will be measured, the baseline, and exactly what (if anything) Riyo
 * will do; nothing is stored or changed until "Start experiment".
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ApprovalDialog(p: Proposal, s: SrioState, vm: SrioViewModel, label: (String) -> String, onDone: (String?) -> Unit) {
    var intervention by remember(p) { mutableStateOf(Intervention.SELF_DIRECTED) }
    var days by remember(p) { mutableStateOf(s.settings.experimentDays) }
    var baseline by remember(p) { mutableStateOf<MetricBaseline?>(null) }
    var loaded by remember(p) { mutableStateOf(false) }
    LaunchedEffect(p) { baseline = vm.baselineFor(p.metric); loaded = true }
    val target = baseline?.let { b -> if (p.metric.kind.lowerIsBetter) kotlin.math.floor(b.median * 0.7) else kotlin.math.ceil(b.median * 1.2) }
    AlertDialog(
        onDismissRequest = { onDone(null) },
        title = { Text(p.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(p.hypothesis, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                Text("Measured: ${p.metric.describe(label)}", style = MaterialTheme.typography.bodySmall)
                Text(when {
                    !loaded -> ""
                    baseline == null -> "Riyo has no measured days for this yet, so there's no baseline: the result can't be compared."
                    baseline!!.days < 5 -> "Your usual so far: ${unit(p.metric, baseline!!.median)} (only ${baseline!!.days} days, so the comparison will be tentative)."
                    else -> "Your usual: ${unit(p.metric, baseline!!.median)} (last ${baseline!!.days} days). Suggested target: ${target?.let { unit(p.metric, it) }}."
                }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                Text("How", style = MaterialTheme.typography.titleSmall)
                p.interventions.filter { it != Intervention.HOLD_LOW_PRIORITY || p.metric.hours.isNotEmpty() }.forEach { i ->
                    val enabled = i != Intervention.HOLD_LOW_PRIORITY || s.settings.allowHold
                    Row(Modifier.fillMaxWidth().selectable(intervention == i, enabled = enabled) { intervention = i }.padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                        RadioButton(intervention == i, onClick = { if (enabled) intervention = i }, enabled = enabled)
                        Column {
                            Text(i.label + if (i == Intervention.HOLD_LOW_PRIORITY && p.metric.window != null) " (${p.metric.window})" else "",
                                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(i.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (!enabled) Text("Turn on \"Riyo may hold notifications for approved experiments\" in Behaviour & privacy to choose this.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                Text("For how long", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(3, 7, 14).forEach { d -> FilterChip(days == d, { days = d }, { Text("$d days") }) }
                }
                Spacer(Modifier.height(8.dp))
                Text(if (intervention == Intervention.HOLD_LOW_PRIORITY)
                    "Allow Riyo to hold low-priority notifications ${p.metric.window} for $days days? They come back when the window ends. Nothing else changes."
                else "Riyo will only measure. Nothing on your phone changes.",
                    style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.start(p.type, p.title, p.hypothesis, p.metric, intervention, days, target, approved = true) { msg -> onDone(msg) }
            }) { Text(if (intervention == Intervention.HOLD_LOW_PRIORITY) "Allow and start" else "Start experiment") }
        },
        dismissButton = { TextButton(onClick = { onDone(null) }) { Text("Cancel") } },
    )
}

/** Measurable templates only: what the user can choose to try or aim for. */
internal fun templates(s: SrioState): List<Proposal> {
    val quiet = s.settings.quietWindow ?: (21 to 23)
    val focus = s.settings.focusWindow ?: (9 to 11)
    val w = { a: Pair<Int, Int> -> SrioText.window(a.first, a.second) }
    return listOf(
        Proposal(ExperimentType.EVENING_CHECKS, "Fewer checks, ${w(quiet)}", "Fewer interruptions in this window may mean fewer checks in it.",
            MetricSpec(MetricKind.CHECKS_IN_WINDOW, quiet.first, quiet.second), Intervention.entries),
        Proposal(ExperimentType.SLEEP, "Protect late-night time", "Keeping the phone out of the late evening may reduce late-night use.",
            MetricSpec(MetricKind.LATE_NIGHT), listOf(Intervention.SELF_DIRECTED)),
        Proposal(ExperimentType.FOCUS_WINDOW, "A protected period, ${w(focus)}", "Protecting this window from interruptions may mean fewer app switches in it.",
            MetricSpec(MetricKind.SWITCHES_IN_WINDOW, focus.first, focus.second), Intervention.entries),
        Proposal(ExperimentType.CUSTOM, "Longer uninterrupted stretches", "Fewer interruptions may allow longer stretches in one app.",
            MetricSpec(MetricKind.LONGEST_STRETCH), listOf(Intervention.SELF_DIRECTED)),
        Proposal(ExperimentType.CUSTOM, "Less screen time", "Deciding in advance when to use the phone may reduce screen time.",
            MetricSpec(MetricKind.SCREEN_TIME), listOf(Intervention.SELF_DIRECTED)),
    ) + s.recentApps.take(4).map { (pkg, name) ->
        Proposal(ExperimentType.APP, "Fewer opens of $name", "Deciding when to open it may reduce repeated opens.",
            MetricSpec(MetricKind.APP_SESSIONS, packageName = pkg), listOf(Intervention.SELF_DIRECTED))
    }
}

@Composable
internal fun TemplatePicker(title: String, s: SrioState, onPick: (Proposal) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Only things Riyo can measure.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                templates(s).forEach { p ->
                    TextButton(onClick = { onPick(p) }, modifier = Modifier.fillMaxWidth()) { Text(p.title, modifier = Modifier.fillMaxWidth()) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A goal: a template, a target (starting from your usual) and an optional end. */
@Composable
internal fun GoalDialog(p: Proposal, vm: SrioViewModel, label: (String) -> String, onDone: () -> Unit) {
    var baseline by remember(p) { mutableStateOf<MetricBaseline?>(null) }
    var target by rememberSaveable(p.title) { mutableStateOf<Double?>(null) }
    var weeks by remember(p) { mutableStateOf<Int?>(4) }
    LaunchedEffect(p) {
        baseline = vm.baselineFor(p.metric)
        if (target == null) target = baseline?.let { b -> if (p.metric.kind.lowerIsBetter) kotlin.math.floor(b.median * 0.7) else kotlin.math.ceil(b.median * 1.2) }
            ?: if (p.metric.kind.lowerIsBetter) 10.0 else 30.0
    }
    val step = if (p.metric.kind.unit == "min") 5.0 else 1.0
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(p.title) },
        text = {
            Column {
                Text("Measured: ${p.metric.describe(label)}", style = MaterialTheme.typography.bodySmall)
                Text(baseline?.let { "Your usual: ${unit(p.metric, it.median)} (last ${it.days} days)" } ?: "No measured days yet: no baseline.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                Text("Target (${if (p.metric.kind.lowerIsBetter) "at most" else "at least"})", style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { target = ((target ?: 0.0) - step).coerceAtLeast(0.0) }) { Text("−") }
                    Text(target?.let { unit(p.metric, it) } ?: "–", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp))
                    OutlinedButton(onClick = { target = (target ?: 0.0) + step }) { Text("+") }
                }
                Text("For", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(2, 4).forEach { w -> FilterChip(weeks == w, { weeks = w }, { Text("$w weeks") }) }
                    FilterChip(weeks == null, { weeks = null }, { Text("Ongoing") })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { target?.let { vm.createGoal(p.title, p.metric, it, weeks?.let { w -> w * 7 }) }; onDone() }, enabled = target != null) { Text("Set goal") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}

// ====================================================================== PROGRESS

internal fun LazyListScope.trends(s: SrioState) {
    item {
        Text("Is anything changing?", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
    }
    item {
        RiyoCard {
            Text("Your last 7 days against your earlier weeks", style = MaterialTheme.typography.titleSmall)
            if (s.trends.isEmpty()) {
                Text("${SrioText.NOT_ENOUGH} Trends need 5 complete days in the last week and 5 in the 3 weeks before" +
                    if (s.trendDaysNeeded > 0) " (${s.trendDaysNeeded} more earlier days)." else ".",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            s.trends.forEach { t ->
                val rel = t.relative
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                    Text(t.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(when {
                        rel == null -> "–"
                        kotlin.math.abs(rel) < 0.05 -> "about the same"
                        rel < 0 -> "↓ ${Math.round(-rel * 100)}%"
                        else -> "↑ ${Math.round(rel * 100)}%"
                    }, style = MaterialTheme.typography.titleSmall)
                }
            }
            if (s.trends.isNotEmpty()) Text("Medians of your own days; up or down is information, not a verdict.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val done = s.finished.filter { it.result?.baseline != null }
    if (done.isNotEmpty()) {
        item { SectionLabel("What your experiments showed", Modifier.padding(start = 4.dp, top = 8.dp)) }
        item {
            RiyoCard {
                done.forEach { v ->
                    val r = v.result!!
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(v.experiment.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text("${unit(v.experiment.metric, r.baseline!!.median)} → ${unit(v.experiment.metric, r.value)}", style = MaterialTheme.typography.titleSmall)
                    }
                    if (r.change != null && r.change != com.riyo.app.domain.behaviour.Change.ABOUT_THE_SAME && r.confidence >= Confidence.MEDIUM) {
                        Text("Your behaviour changed during it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** Today: the active experiments in one line each (never more than that on the first screen). */
@Composable
internal fun ActiveLine(v: ExperimentView) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)) {
        Text("Active experiment: ${v.experiment.title}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text("Day ${v.dayNumber} of ${v.experiment.durationDays}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
