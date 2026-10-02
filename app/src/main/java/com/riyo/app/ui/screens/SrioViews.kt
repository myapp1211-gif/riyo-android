package com.riyo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.SrioViewModel
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.launch

/*
 * SRIO, ONE TAP DEEPER — a pattern is something Riyo OBSERVED; an experiment is something YOU CHOSE TO
 * TRY. They live apart: Noticed holds every pattern with its evidence, Experiments holds suggestions,
 * what's running, what finished and goals. Today shows at most a line of each.
 */

private fun appName(ctx: android.content.Context, pkg: String): String = runCatching {
    ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
}.getOrDefault(pkg.substringAfterLast('.'))

/** Everything you're trying: suggested, active (with Stop inside), completed and goals. */
@Composable
fun SrioExperimentsScreen(nav: Nav) {
    val vm: SrioViewModel = viewModel(factory = RiyoViewModels.Factory)
    val s by vm.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val label: (String) -> String = { appName(ctx, it) }
    var propose by remember { mutableStateOf<Proposal?>(null) }
    var goalFor by remember { mutableStateOf<Proposal?>(null) }
    var picking by remember { mutableStateOf<String?>(null) }
    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }
    val scope = rememberCoroutineScope()
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { vm.refresh(); onPauseOrDispose { } }
    RiyoScaffold(title = "Experiments", onBack = nav::back, subtitle = "Small things you choose to try. Riyo measures before and after.", snackbar = snackbar) {
        if (!s.loaded) return@RiyoScaffold
        experiments(s, vm, label, onPropose = { propose = it }, onNewExperiment = { picking = "experiment" }, onNewGoal = { picking = "goal" })
    }
    propose?.let { p -> ApprovalDialog(p, s, vm, label) { msg -> propose = null; msg?.let { scope.launch { snackbar.showSnackbar(it) } } } }
    goalFor?.let { p -> GoalDialog(p, vm, label) { goalFor = null } }
    picking?.let { what ->
        TemplatePicker(if (what == "goal") "New goal" else "New experiment", s,
            onPick = { p -> picking = null; if (what == "goal") goalFor = p else propose = p }, onDismiss = { picking = null })
    }
}

/** Everything Riyo noticed: each pattern with its confidence and, one tap away, the evidence. */
@Composable
fun SrioNoticedScreen(nav: Nav) {
    val vm: SrioViewModel = viewModel(factory = RiyoViewModels.Factory)
    val s by vm.state.collectAsStateWithLifecycle()
    var why by remember { mutableStateOf<Why?>(null) }
    val c = RiyoTheme.colors
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { vm.refresh(); onPauseOrDispose { } }
    RiyoScaffold(title = "Noticed", onBack = nav::back, subtitle = "Patterns from your own days. Observed, never judged.") {
        if (!s.loaded) return@RiyoScaffold
        s.patternsForming?.let { (have, need) ->
            item { Text("Still getting to know your days: $have of $need comparable days so far. Riyo names a pattern only once it's there.",
                style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) }
        }
        if (s.patterns.isEmpty() && s.todayInsights.isEmpty() && s.patternsForming == null) item {
            Text("Nothing has been consistent enough across your recent days to call a pattern.", style = MaterialTheme.typography.bodyMedium,
                color = c.textSecondary, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
        }
        val tiles = com.riyo.app.domain.behaviour.SrioGlance.tiles(s.patterns)
        tiles.forEach { t ->
            item(key = "tile-${t.title}-${t.word}") {
                SrioLabel(t.title, t.word)
                t.items.forEach { (p, i) -> NoticedRow(i.title, i.observed, p.confidence) { why = Why(i, p) } }
            }
        }
        if (s.todayInsights.isNotEmpty()) item(key = "today") {
            SrioLabel("Today, against your usual")
            s.todayInsights.forEach { i -> NoticedRow(i.title, i.observed, i.confidence) { why = Why(i) } }
        }
        item {
            Text("Patterns come from your own complete days of the same kind (weekdays or weekends), never from other people. " +
                "A pattern not seen on your last 3 comparable days is no longer shown.",
                style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(horizontal = 4.dp, vertical = 16.dp))
        }
    }
    why?.let { w -> WhySheet(w, s, onHide = { p -> vm.notNow(p); why = null }) { why = null } }
}

@Composable
private fun NoticedRow(title: String, observed: String, confidence: com.riyo.app.domain.behaviour.Confidence, onOpen: () -> Unit) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClickLabel = "See why", onClick = onOpen)
        .padding(horizontal = 4.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(c.teal))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            Text(observed.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 2)
            Box(Modifier.padding(top = 2.dp)) { QuietConfidence(confidence) }
        }
        Text("See why", style = MaterialTheme.typography.labelLarge, color = c.teal)
    }
}
