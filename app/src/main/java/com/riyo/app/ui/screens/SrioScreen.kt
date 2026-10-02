package com.riyo.app.ui.screens

import com.riyo.app.ui.design.RiyoIcons

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.behaviour.AppLine
import com.riyo.app.domain.behaviour.AttentionCategory
import com.riyo.app.domain.behaviour.Basis
import com.riyo.app.domain.behaviour.BehaviourPattern
import com.riyo.app.domain.behaviour.CategoryLine
import com.riyo.app.domain.behaviour.Confidence
import com.riyo.app.domain.behaviour.DayPart
import com.riyo.app.domain.behaviour.DayRollup
import com.riyo.app.domain.behaviour.DayType
import com.riyo.app.domain.behaviour.HourSlot
import com.riyo.app.domain.behaviour.Insight
import com.riyo.app.domain.behaviour.LaneKind
import com.riyo.app.domain.behaviour.ProfileDimension
import com.riyo.app.domain.behaviour.RhythmLane
import com.riyo.app.domain.behaviour.SrioDayModel
import com.riyo.app.domain.behaviour.SrioText
import com.riyo.app.ui.HistoryDay
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.Routes
import com.riyo.app.ui.SrioState
import com.riyo.app.ui.SrioTab
import com.riyo.app.ui.SrioViewModel
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel
import com.riyo.app.ui.components.formatTime
import com.riyo.app.domain.behaviour.SignalKind
import androidx.compose.ui.unit.sp
import com.riyo.app.domain.behaviour.PatternTile
import com.riyo.app.domain.behaviour.SrioGlance
import com.riyo.app.ui.theme.RiyoTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Srio (Phase 3B): the behaviour story. Today surfaces a few numbers, the day's rhythm and at most
 * one observation; everything else is one tap away (progressive disclosure). Patterns and the
 * profile come from evidence with a confidence, and every insight opens to "See why". Observed
 * facts are kept apart from inferred (timing) ones. No scores, streaks or judgement; Riyo's own use
 * is shown apart.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SrioScreen(nav: Nav) {
    val vm: SrioViewModel = viewModel(factory = RiyoViewModels.Factory)
    val s by vm.state.collectAsStateWithLifecycle()
    val tab by vm.tab.collectAsStateWithLifecycle()
    val quietApps by vm.quietApps.collectAsStateWithLifecycle()
    val weekAnswered by vm.weekAnswered.collectAsStateWithLifecycle()
    val life by vm.life.collectAsStateWithLifecycle()
    val forecast by vm.forecast.collectAsStateWithLifecycle()
    val flow by vm.flowGuard.collectAsStateWithLifecycle()
    var picked by rememberSaveable { mutableIntStateOf(-1) }
    var open by remember { mutableStateOf<Insight?>(null) }
    var propose by remember { mutableStateOf<Proposal?>(null) }
    var goalFor by remember { mutableStateOf<Proposal?>(null) }
    var picking by remember { mutableStateOf<String?>(null) }     // "experiment" or "goal"
    var sheet by remember { mutableStateOf<SrioSheet?>(null) }
    var why by remember { mutableStateOf<Why?>(null) }
    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val ctx = LocalContext.current
    val planFocus: (Int) -> Unit = { hour ->
        val at = java.time.LocalDate.now().plusDays(1).atTime(hour, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        com.riyo.app.service.FocusNudge.schedule(ctx, at)
        scope.launch { snackbar.showSnackbar("Riyo will offer Focus at ${SrioText.window(hour, hour + 1).substringBefore('–')} tomorrow") }
    }
    val context = LocalContext.current
    val label: (String) -> String = { appLabel(context, it) }
    // Usage access is granted in system Settings: check again every time the user comes back.
    LifecycleResumeEffect(Unit) { vm.refresh(); onPauseOrDispose { } }

    RiyoScaffold(
        title = "Srio",
        onBack = null,
        actions = { com.riyo.app.ui.design.RiyoIconButton(com.riyo.app.ui.design.RiyoGlyphs.Settings, "Settings") { nav.to(Routes.SETTINGS) } },
        subtitle = "A mirror of your digital behaviour.",
        snackbar = snackbar,
        header = if (s.loaded && s.ready) {
            { com.riyo.app.ui.design.RiyoSegmented(SrioTab.entries.map { it.label }, tab.ordinal, onSelect = { vm.tab.value = SrioTab.entries[it] }) }
        } else null,
    ) {
        if (!s.loaded) return@RiyoScaffold
        if (!s.ready) {
            item { Question("What did you do with your attention today?") }
            item { SrioSetup(s, onEnable = vm::enable, onPrivacy = { nav.to(Routes.BEHAVIOUR) }, onReviewAccess = { nav.to(Routes.ACCESS) }) }
            return@RiyoScaffold
        }
        when (tab) {
            // Today: SEE (orbit) → UNDERSTAND (signals, one insight) → EXPLORE (map, patterns) → ACT (one experiment).
            // Everything else is one tap away. 7 and 30 days show how the days have looked.
            SrioTab.TODAY -> {
                today(s, vm, picked, { picked = it }, onSheet = { sheet = it }, onWhy = { why = it },
                    onPropose = { propose = it }, onNewExperiment = { picking = "experiment" }, onNewGoal = { picking = "goal" },
                    extras = Extras(life != null, forecast != null, s.day?.isToday == true && (flow.first || (s.rollup?.longestMs ?: 0L) >= 30 * 60_000L),
                        s.settings.notificationAnalysis && s.day?.apps?.any { (it.afterNotification ?: 0) > 0 } == true))
            }
            SrioTab.WEEK -> {
                if (!weekAnswered) item(key = "week-q") {
                    WeekQuestion(s.suggestions.isNotEmpty(), onYes = { vm.answerWeek() }, onNotQuite = {
                        vm.answerWeek()
                        val sg = s.suggestions.firstOrNull()
                        if (sg != null) propose = Proposal(sg.type, sg.title, sg.hypothesis, sg.metric, sg.interventions, sg.key)
                        else scope.launch { snackbar.showSnackbar("Thanks. Riyo will suggest something once your days show a clear pattern.") }
                    })
                }
                history(s, 7); trends(s); profile(s)
            }
            SrioTab.MONTH -> { history(s, 30); trends(s); profile(s) }
        }
        item(key = "about") { SrioRow("Behaviour & privacy", "How Srio measures this", onClick = { sheet = SrioSheet.About }) }
    }
    why?.let { w -> WhySheet(w, s, onHide = { p -> vm.notNow(p); why = null }) { why = null } }
    sheet?.let { sh ->
        ModalBottomSheet(onDismissRequest = { sheet = null }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 28.dp).navigationBarsPadding()) {
                SheetBody(sh, s, vm, nav, label, quietApps, life, forecast, flow, planFocus,
                    onProtect = { a ->
                        vm.protectApp(a.packageName, a.label)
                        scope.launch {
                            val r = snackbar.showSnackbar("${a.label}: routine notifications will be held quietly", actionLabel = "Undo", withDismissAction = true)
                            if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) vm.unprotectApp(a.packageName)
                        }
                    }, onWhy = { sheet = null; why = it }, onClose = { sheet = null })
            }
        }
    }
    open?.let { InsightSheet(it) { open = null } }
    propose?.let { p -> ApprovalDialog(p, s, vm, label) { msg -> propose = null; msg?.let { scope.launch { snackbar.showSnackbar(it) } } } }
    goalFor?.let { p -> GoalDialog(p, vm, label) { goalFor = null } }
    picking?.let { what ->
        TemplatePicker(if (what == "goal") "New goal" else "New experiment", s,
            onPick = { p -> picking = null; if (what == "goal") goalFor = p else propose = p }, onDismiss = { picking = null })
    }
}

@Composable
private fun Question(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, color = com.riyo.app.ui.theme.RiyoTheme.colors.textPrimary,
        modifier = Modifier.padding(top = com.riyo.app.ui.theme.RiyoSpacing.l, bottom = 4.dp))
}

@Composable
private fun Muted(text: String, modifier: Modifier = Modifier.padding(horizontal = 4.dp)) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM")

private fun dayName(d: LocalDate, today: LocalDate): String = when (d) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    else -> d.format(DateTimeFormatter.ofPattern("EEE d"))
}

private fun appLabel(context: android.content.Context, pkg: String): String = runCatching {
    context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString()
}.getOrDefault(pkg.substringAfterLast('.'))

@Composable
private fun ConfidenceDot(c: Confidence) {
    val color = when (c) {
        Confidence.HIGH -> MaterialTheme.colorScheme.primary
        Confidence.MEDIUM -> MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
        Confidence.LOW -> MaterialTheme.colorScheme.outline
        Confidence.INSUFFICIENT_DATA -> MaterialTheme.colorScheme.outlineVariant
    }
    val t = com.riyo.app.ui.theme.RiyoTheme.colors
    Row(Modifier.clip(CircleShape).background(t.sandContainer).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(if (c == Confidence.HIGH || c == Confidence.MEDIUM) t.terracotta else t.outline))
        Spacer(Modifier.width(6.dp))
        Text(c.label, style = MaterialTheme.typography.labelMedium, color = if (t.isDark) t.cream else t.brown)
    }
}

/** A titled section that opens on tap (progressive disclosure). */
@Composable
private fun Section(title: String, summary: String?, startOpen: Boolean = false, content: @Composable () -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(startOpen) }
    RiyoCard(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                summary?.let { Muted(it, Modifier) }
            }
            Icon(if (open) RiyoIcons.ChevronUp else RiyoIcons.ChevronDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(Modifier.padding(top = 12.dp)) { content() }
        }
    }
}

@Composable
private fun Tile(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
    }
}

@Composable
private fun Line(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

// ====================================================================== TODAY


/** What a tap on Srio opens: one focused surface at a time. */
private sealed class SrioSheet {
    data class Signal(val kind: SignalKind) : SrioSheet()
    data class Tile(val tile: PatternTile) : SrioSheet()
    data class Experiment(val id: Long) : SrioSheet()
    data class Result(val id: Long) : SrioSheet()
    data class Goal(val id: Long) : SrioSheet()
    object Focus : SrioSheet()
    object Where : SrioSheet()
    object Movement : SrioSheet()
    object Pulls : SrioSheet()
    object Tomorrow : SrioSheet()
    object Flow : SrioSheet()
    object TimeBack : SrioSheet()
    object About : SrioSheet()
}

/** "See why" for an insight, with its pattern when it has one. */
private data class Why(val insight: Insight, val pattern: BehaviourPattern? = null)

/** Which of the quieter extras exist today (each becomes one compact row, never a card). */
private data class Extras(val timeBack: Boolean, val tomorrow: Boolean, val flow: Boolean, val pulls: Boolean)

private fun LazyListScope.today(
    s: SrioState, vm: SrioViewModel, picked: Int, onPick: (Int) -> Unit,
    onSheet: (SrioSheet) -> Unit, onWhy: (Why) -> Unit,
    onPropose: (Proposal) -> Unit, onNewExperiment: () -> Unit, onNewGoal: () -> Unit, extras: Extras,
) {
    val d = s.day
    val todayDate = LocalDate.now()
    if (s.selectable.size > 1) {
        item(key = "days") {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                s.selectable.take(7).forEach { day ->
                    com.riyo.app.ui.design.RiyoChip(dayName(day, todayDate), (d?.day ?: todayDate) == day, onClick = { onPick(-1); vm.select(if (day == todayDate) null else day) })
                }
            }
        }
    }
    if (d == null) {
        item { Muted("Your picture is forming. Riyo is reading what Android has recorded; come back in a moment.", Modifier.padding(horizontal = 4.dp, vertical = 24.dp)) }
        return
    }
    val r = s.rollup
    val nowHour = if (d.isToday) java.time.LocalTime.now().hour else null

    // SEE: the day orbit, the number, you against you.
    item(key = "orbit-${d.day}") {
        Column(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            AttentionOrbit(d, r, s.focusPeriods, picked, onPick, Modifier.fillMaxWidth(0.94f))
            CompareWithYou(s.vsUsual, d.comparison ?: d.forming)
            d.measuredFrom?.let { Muted("Measured since ${formatTime(it)}", Modifier.padding(top = 6.dp)) }
        }
    }
    if (picked >= 0) item(key = "hour") { HourPanel(SrioGlance.hour(picked, r, d)) { onPick(-1) } }

    // UNDERSTAND: three signals, then the day's one revealed fact.
    item(key = "signals-${d.day}") {
        Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            SignalRow(SrioGlance.signals(r, d, s.comparable, nowHour)) { onSheet(SrioSheet.Signal(it)) }
            if (picked < 0) Text("Touch or drag around the orbit to open an hour.", style = MaterialTheme.typography.labelSmall, color = RiyoTheme.colors.textMuted, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 8.dp).fillMaxWidth())
        }
    }
    val insights = (listOfNotNull(s.headline) + s.todayInsights + s.patterns.map { it.second }).distinctBy { it.id }.take(4)
    if (insights.isNotEmpty()) {
        item(key = "insights") {
            SrioLabel("Noticed")
            InsightCarousel(insights) { i -> onWhy(Why(i, s.patterns.firstOrNull { it.second.id == i.id }?.first)) }
        }
    } else SrioGlance.reveal(r, d, nowHour)?.let { line ->
        item(key = "reveal") { SrioLabel("Noticed"); Text(line, style = MaterialTheme.typography.titleMedium, color = RiyoTheme.colors.textPrimary, modifier = Modifier.padding(horizontal = 4.dp)) }
    }

    // EXPLORE: the day as a ribbon, then patterns.
    if (s.lanes.any { it.total > 0 }) item(key = "map-${d.day}") {
        SrioLabel("Your day", SrioText.busiestPart(d.parts))
        BehaviourMap(s.lanes)
    }
    item(key = "patterns") {
        SrioLabel("Patterns")
        val tiles = SrioGlance.tiles(s.patterns)
        when {
            tiles.isNotEmpty() -> PatternTiles(tiles) { onSheet(SrioSheet.Tile(it)) }
            s.patternsForming != null -> Muted("Forming: ${s.patternsForming.first} of ${s.patternsForming.second} comparable days so far. Srio names a pattern only once it's there.")
            else -> Muted("Nothing has been consistent enough across your recent days to call a pattern.")
        }
    }

    // ACT: one small experiment, and what you're already trying.
    s.suggestions.firstOrNull()?.let { sg ->
        item(key = "try") {
            SrioLabel("Try something", "One small experiment")
            val c = RiyoTheme.colors
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.surface.copy(alpha = 0.6f)).padding(18.dp)) {
                Text(sg.title, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                Text(sg.noticed, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 3, modifier = Modifier.padding(top = 4.dp))
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    com.riyo.app.ui.design.RiyoPrimaryButton("Try ${s.settings.experimentDays} days", {
                        onPropose(Proposal(sg.type, sg.title, sg.hypothesis, sg.metric, sg.interventions, sg.key))
                    })
                    TextButton(onClick = { vm.notNow(sg) }) { Text("Not now", color = c.textSecondary) }
                }
            }
        }
    }
    val running = s.active.size
    if (s.active.isNotEmpty() || s.finished.isNotEmpty() || s.goals.isNotEmpty()) item(key = "experiments") {
        SrioLabel("Experiments", if (running > 0) "$running active" else null)
        val c = RiyoTheme.colors
        Column(Modifier.fillMaxWidth()) {
            s.active.forEach { v ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "Open experiment") {
                    onSheet(SrioSheet.Experiment(v.experiment.id))
                }.padding(horizontal = 4.dp, vertical = 10.dp)) {
                    Text(v.experiment.title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                    DayDots(v.dayNumber, v.experiment.durationDays, Modifier.padding(top = 6.dp))
                }
            }
            s.finished.take(3).forEach { v ->
                SrioRow("Finished", v.experiment.title, v.result?.let { "See how it went" } ?: "Nothing to compare", onClick = { onSheet(SrioSheet.Result(v.experiment.id)) })
            }
            s.goals.forEach { g -> SrioRow("Goal", g.goal.title, if (g.met) "At or past your target" else null, onClick = { onSheet(SrioSheet.Goal(g.goal.id)) }) }
        }
    }
    item(key = "own") {
        Row(Modifier.padding(horizontal = 0.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onNewExperiment) { Text("Start your own experiment") }
            TextButton(onClick = onNewGoal) { Text("Set a goal") }
        }
    }

    // DEEPER: compact rows, each opening to the full detail.
    item(key = "deeper-${d.day}") {
        SrioLabel("More about today")
        Column(Modifier.fillMaxWidth()) {
            val focus = s.focusPeriods
            SrioRow("Focus", when {
                focus == null -> "Not recorded for this day"
                focus.isEmpty() || (r?.focusMs ?: 0L) == 0L -> "None recorded ${if (d.isToday) "today" else "this day"}"
                else -> "${focus.size} focused ${if (focus.size == 1) "period" else "periods"} · ${SrioText.duration(r?.focusMs ?: 0)}"
            }, onClick = { onSheet(SrioSheet.Focus) })
            if (d.categories.isNotEmpty()) SrioRow("Where your time went", d.categories.first().let { "Most in ${it.category.label.lowercase()}" },
                d.categories.filter { it.category != AttentionCategory.UNCATEGORISED }.take(2).joinToString(" · ") { "${it.category.label} ${SrioText.duration(it.foregroundMs)}" }.ifBlank { null },
                visual = { SplitBar(d.categories.map { it.foregroundMs }) }, onClick = { onSheet(SrioSheet.Where) })
            else SrioRow("Where your time went", if (s.settings.perAppDetail) SrioText.NOT_ENOUGH else "Per-app detail is off", onClick = { onSheet(SrioSheet.Where) })
            SrioRow("Movement", r?.let { "${it.switches} ${if (it.switches == 1) "switch" else "switches"} · ${SrioText.duration(it.longestMs)} longest stretch" } ?: SrioText.NOT_ENOUGH,
                onClick = { onSheet(SrioSheet.Movement) })
            if (extras.pulls) SrioRow("Pulled in", "Notifications that led to opening an app", onClick = { onSheet(SrioSheet.Pulls) })
            if (extras.timeBack) SrioRow("Time back", "Time away from your phone, against your usual", onClick = { onSheet(SrioSheet.TimeBack) })
            if (extras.tomorrow) SrioRow("Tomorrow", "What your days suggest for tomorrow", onClick = { onSheet(SrioSheet.Tomorrow) })
            if (extras.flow) SrioRow("Flow guard", "Hold notifications during long stretches", onClick = { onSheet(SrioSheet.Flow) })
        }
    }
}

/** The body of whichever sheet is open. The old detail, intact, one tap deep. */
@Composable
private fun SheetBody(
    sh: SrioSheet, s: SrioState, vm: SrioViewModel, nav: Nav, label: (String) -> String, quietApps: Set<String>,
    life: com.riyo.app.domain.behaviour.LifeMinutes?, forecast: com.riyo.app.domain.behaviour.Forecast?, flow: Pair<Boolean, Int>, planFocus: (Int) -> Unit,
    onProtect: (AppLine) -> Unit, onWhy: (Why) -> Unit, onClose: () -> Unit,
) {
    val d = s.day
    val r = s.rollup
    val c = RiyoTheme.colors
    @Composable fun details(title: String, content: @Composable () -> Unit) {
        var open by rememberSaveable(title) { mutableStateOf(false) }
        TextButton(onClick = { open = !open }, contentPadding = PaddingValues(0.dp)) { Text(if (open) "Hide details" else title, color = c.teal) }
        AnimatedVisibility(open) { Column { content() } }
    }
    when (sh) {
        is SrioSheet.Signal -> {
            val nowHour = if (d?.isToday == true) java.time.LocalTime.now().hour else null
            val sig = d?.let { SrioGlance.signals(r, it, s.comparable, nowHour).firstOrNull { x -> x.kind == sh.kind } }
            if (sig == null) { Text(SrioText.NOT_ENOUGH, color = c.textSecondary); return }
            SignalDetail(sig) {
                when (sh.kind) {
                    SignalKind.CHECKING -> {
                        val runs = r?.repeatedApps.orEmpty()
                        if (runs.isNotEmpty()) {
                            var apps by rememberSaveable { mutableStateOf(false) }
                            Text("${r?.repeatedRuns ?: 0} runs of short, repeated sessions", style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                            TextButton(onClick = { apps = !apps }, contentPadding = PaddingValues(0.dp)) { Text(if (apps) "Hide apps" else "See apps", color = c.teal) }
                            AnimatedVisibility(apps) {
                                Column { runs.entries.sortedByDescending { it.value }.forEach { (pkg, n) -> Line(label(pkg), "$n ${if (n == 1) "run" else "runs"}") } }
                            }
                        }
                        details("How checking is counted") { Checking(d, r) }
                    }
                    SignalKind.SWITCHING -> details("Switching in detail") { Movement(d, r, s.settings.notificationAnalysis) { onClose(); nav.to(Routes.BEHAVIOUR) } }
                    SignalKind.QUIET -> Muted("Quiet means an hour between 7 AM and 11 PM with at most a minute of screen time. " +
                        "It isn't a measure of rest: only of the phone staying put.", Modifier)
                }
            }
        }
        is SrioSheet.Tile -> TileItems(sh.tile, label) { (p, i) -> onWhy(Why(i, p)) }
        is SrioSheet.Experiment -> s.active.firstOrNull { it.experiment.id == sh.id }?.let { ActiveCard(it, label) { vm.stop(it.experiment.id); onClose() } }
        is SrioSheet.Result -> s.finished.firstOrNull { it.experiment.id == sh.id }?.let { ResultCard(it, label, vm) }
        is SrioSheet.Goal -> s.goals.firstOrNull { it.goal.id == sh.id }?.let { GoalCard(it, label) { vm.setGoalStatus(it.goal.id, com.riyo.app.domain.behaviour.GoalStatus.CANCELLED); onClose() } }
        SrioSheet.Focus -> { Text("Focus", style = MaterialTheme.typography.titleLarge, color = c.textPrimary); Spacer(Modifier.height(8.dp)); Focus(s) }
        SrioSheet.Where -> {
            Text("Where your time went", style = MaterialTheme.typography.titleLarge, color = c.textPrimary); Spacer(Modifier.height(8.dp))
            if (d != null && d.categories.isNotEmpty()) WhereTimeWent(d, onCategory = vm::setCategory)
            else Muted(if (s.settings.perAppDetail) SrioText.NOT_ENOUGH else "Per-app detail is off, so Srio shows totals only. Turn it on in Behaviour & privacy.", Modifier)
        }
        SrioSheet.Movement -> { Text("Movement", style = MaterialTheme.typography.titleLarge, color = c.textPrimary); Spacer(Modifier.height(8.dp))
            if (d != null) Movement(d, r, s.settings.notificationAnalysis) { onClose(); nav.to(Routes.BEHAVIOUR) } }
        SrioSheet.Pulls -> d?.let { PullsCard(it.apps, quietApps, onProtect) { a -> vm.unprotectApp(a.packageName) } }
        SrioSheet.TimeBack -> life?.let { LifeMinutesCard(it) }
        SrioSheet.Tomorrow -> forecast?.let { ForecastCard(it) { h -> planFocus(h); onClose() } }
        SrioSheet.Flow -> FlowGuardCard(flow.first, flow.second, r?.longestMs ?: 0L, vm::setFlowGuard)
        SrioSheet.About -> {
            Text("Behaviour & privacy", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
            Text("Measured from Android's own usage records and the times of notifications Riyo saw: never what you read, typed or watched, " +
                "and never your intent. It stays on this phone.", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(top = 8.dp))
            Text("An estimated check is the screen being on for 2 seconds or more. A switch is opening another app within a minute. " +
                "Your usual is the median of your own complete days of the same kind: weekdays with weekdays, weekends with weekends.",
                style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(top = 8.dp))
            d?.let { Available(it) }
            d?.riyo?.let { RiyoItself(it) }
            TextButton(onClick = { onClose(); nav.to(Routes.BEHAVIOUR) }, contentPadding = PaddingValues(0.dp)) { Text("Open Behaviour & privacy") }
        }
    }
}

/** "See why": the evidence as bars by day when there is a pattern, then the full explanation one tap deeper. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WhySheet(w: Why, s: SrioState, onHide: (BehaviourPattern) -> Unit, onDismiss: () -> Unit) {
    val c = RiyoTheme.colors
    val i = w.insight
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 28.dp).navigationBarsPadding()) {
            Text(i.title, style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
            Box(Modifier.padding(top = 6.dp)) { QuietConfidence(i.confidence) }
            w.pattern?.let { p ->
                val (unit, series) = SrioGlance.series(p, s.history.mapNotNull { it.rollup })
                WhyBars(unit, series, c.teal)
            } ?: Text(i.why, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary, modifier = Modifier.padding(top = 12.dp))
            var more by rememberSaveable(i.id) { mutableStateOf(false) }
            TextButton(onClick = { more = !more }, contentPadding = PaddingValues(0.dp), modifier = Modifier.padding(top = 8.dp)) {
                Text(if (more) "Less" else "How Srio knows this", color = c.teal)
            }
            AnimatedVisibility(more) {
                Column {
                    @Composable fun block(label: String, text: String?) {
                        if (text.isNullOrBlank()) return
                        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = c.textMuted, letterSpacing = 1.4.sp, modifier = Modifier.padding(top = 12.dp))
                        Text(text, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                    }
                    block("What was noticed", i.summary)
                    if (w.pattern != null) block("Why", i.why)
                    block("Your usual", i.usual)
                    block("Observed", i.observed)
                    block("Time period", i.window)
                    block("Kind of evidence", i.basis.label)
                    block("How it's calculated", i.calculation)
                }
            }
            w.pattern?.let { p -> TextButton(onClick = { onHide(p) }, contentPadding = PaddingValues(0.dp)) { Text("Hide for a week", color = c.textSecondary) } }
        }
    }
}

@Composable
private fun Overview(d: SrioDayModel, r: DayRollup?, analysis: Boolean) {
    val c = com.riyo.app.ui.theme.RiyoTheme.colors
    com.riyo.app.ui.design.RiyoSurface(padding = PaddingValues(com.riyo.app.ui.theme.RiyoSpacing.xl)) {
        Column {
            Text(if (d.isToday) "Your attention today" else "Your attention on ${d.day.format(dayFormat)}",
                style = MaterialTheme.typography.titleSmall, color = c.textSecondary)
            // The number is the hero.
            Text(SrioText.duration(d.screenMs), style = com.riyo.app.ui.theme.RiyoType.hero, color = c.textPrimary)
            (d.comparison ?: d.forming)?.let { com.riyo.app.ui.design.RiyoDeltaPill(it, Modifier.padding(top = com.riyo.app.ui.theme.RiyoSpacing.xxs)) }
            d.measuredFrom?.let { Muted("Measured since ${formatTime(it)}", Modifier.padding(top = 4.dp)) }
            Spacer(Modifier.height(com.riyo.app.ui.theme.RiyoSpacing.l))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                com.riyo.app.ui.design.RiyoStat(r?.checks?.toString() ?: "${d.unlocks}", if (r?.checks != null) "estimated checks" else "unlocks", Modifier.weight(1f))
                Box(Modifier.width(1.dp).height(36.dp).background(c.divider))
                com.riyo.app.ui.design.RiyoStat(if (!analysis) "off" else r?.linked?.toString() ?: "–", "notification linked", Modifier.weight(1f))
                Box(Modifier.width(1.dp).height(36.dp).background(c.divider))
                com.riyo.app.ui.design.RiyoStat(r?.switches?.toString() ?: "–", "context switches", Modifier.weight(1f))
            }
        }
    }
}

/** The day as lanes (where attention went, repeated checking, switching, focus mode), tappable by hour. */
@Composable
private fun Rhythm(d: SrioDayModel, lanes: List<RhythmLane>, picked: Int, onPick: (Int) -> Unit) {
    RiyoCard {
        Text("Attention rhythm", style = MaterialTheme.typography.titleMedium)
        SrioText.busiestPart(d.parts)?.let { Muted(it, Modifier) }
        Spacer(Modifier.height(10.dp))
        lanes.forEach { lane -> LaneRow(lane, picked) { onPick(if (picked == it) -1 else it) } }
        HourAxis()
        AnimatedVisibility(picked >= 0, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            d.rhythm.getOrNull(picked)?.let { HourDetail(it, lanes) }
        }
    }
}

@Composable
private fun HourAxis() {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        listOf("12 AM", "6 AM", "12 PM", "6 PM").forEach {
            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun laneColor(kind: LaneKind, index: Int): Color {
    val cs = MaterialTheme.colorScheme
    return when (kind) {
        LaneKind.CATEGORY -> listOf(cs.primary, cs.tertiary, cs.secondary, cs.outline)[index % 4]
        LaneKind.REPEATED -> cs.error.copy(alpha = 0.7f)
        LaneKind.SWITCHING -> cs.secondary
        LaneKind.FOCUS -> cs.tertiary
    }
}

@Composable
private fun LaneRow(lane: RhythmLane, picked: Int, onPick: (Int) -> Unit) {
    val color = laneColor(lane.kind, lane.label.hashCode().let { if (it < 0) -it else it })
    val max = lane.values.maxOrNull()?.coerceAtLeast(1) ?: 1
    val track = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
    val ring = MaterialTheme.colorScheme.onSurface
    Column(Modifier.padding(vertical = 3.dp)) {
        Text(lane.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Canvas(Modifier.fillMaxWidth().height(12.dp).pointerInput(lane) {
            detectTapGestures { o -> onPick((o.x / size.width * 24).toInt().coerceIn(0, 23)) }
        }) {
            val w = size.width / 24f
            lane.values.forEachIndexed { h, v ->
                val a = if (v <= 0) 0f else 0.25f + 0.75f * (v.toFloat() / max)
                drawRoundRect(track, Offset(h * w + 1f, 0f), Size(w - 2f, size.height), CornerRadius(3f))
                if (a > 0f) drawRoundRect(color.copy(alpha = a), Offset(h * w + 1f, 0f), Size(w - 2f, size.height), CornerRadius(3f))
                if (h == picked) drawRoundRect(ring, Offset(h * w + 1f, 0f), Size(w - 2f, size.height), CornerRadius(3f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f))
            }
        }
    }
}

@Composable
private fun HourChart(slots: List<HourSlot>, picked: Int, onPick: (Int) -> Unit) {
    val max = slots.maxOfOrNull { it.screenMs }?.coerceAtLeast(60_000L) ?: 60_000L
    val c = com.riyo.app.ui.theme.RiyoTheme.colors
    var started by remember { mutableStateOf(false) }
    val grow by animateFloatAsState(if (started) 1f else 0f, tween(com.riyo.app.ui.theme.RiyoMotion.LONG * 2), label = "rhythm")
    LaunchedEffect(Unit) { started = true }
    val nowHour = java.time.LocalTime.now().hour
    // The day as a landscape (the reference board's rhythm): soft hills of attention, bars per hour, the sun at now.
    Canvas(Modifier.fillMaxWidth().height(120.dp).pointerInput(slots) {
        detectTapGestures { o -> onPick((o.x / size.width * 24).toInt().coerceIn(0, 23)) }
    }) {
        val w = size.width / 24f
        val base = size.height
        val hill = androidx.compose.ui.graphics.Path().apply {
            moveTo(0f, base)
            val pts = (0 until 24).map { h ->
                val v = (slots.getOrNull(h - 1)?.screenMs ?: 0L) * 0.25f + (slots.getOrNull(h)?.screenMs ?: 0L) * 0.5f + (slots.getOrNull(h + 1)?.screenMs ?: 0L) * 0.25f
                Offset(h * w + w / 2, base - (v / max) * base * 0.8f * grow - base * 0.06f)
            }
            lineTo(0f, pts.first().y)
            pts.zipWithNext().forEach { (a, b) -> cubicTo((a.x + b.x) / 2, a.y, (a.x + b.x) / 2, b.y, b.x, b.y) }
            lineTo(size.width, pts.last().y); lineTo(size.width, base); close()
        }
        drawPath(hill, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(c.aqua.copy(alpha = 0.35f), c.aqua.copy(alpha = 0.08f)), startY = 0f, endY = base))
        slots.forEach { s ->
            val x = s.hour * w + w * 0.26f
            val bw = w * 0.48f
            val h = (s.screenMs.toFloat() / max) * base * 0.9f * grow
            if (h > 0f) drawRoundRect(
                if (s.hour == picked) androidx.compose.ui.graphics.SolidColor(c.terracotta)
                else androidx.compose.ui.graphics.Brush.verticalGradient(listOf(c.teal, c.teal.copy(alpha = 0.55f)), startY = base - h, endY = base),
                Offset(x, base - h), Size(bw, h), CornerRadius(bw / 2))
        }
        val sx = nowHour * w + w / 2
        drawCircle(c.sun.copy(alpha = 0.25f), radius = 14.dp.toPx(), center = Offset(sx, 14.dp.toPx()))
        drawCircle(c.sun, radius = 7.dp.toPx(), center = Offset(sx, 14.dp.toPx()))
    }
}

@Composable
private fun HourDetail(h: HourSlot, lanes: List<RhythmLane>) {
    val context = LocalContext.current
    Column(
        Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(12.dp)
    ) {
        Text("${SrioText.window(h.hour, h.hour + 1)} · ${SrioText.duration(h.screenMs)} · ${h.unlocks} unlock${if (h.unlocks == 1) "" else "s"}",
            style = MaterialTheme.typography.titleSmall)
        lanes.filter { it.values[h.hour] > 0 }.forEach { l ->
            val v = l.values[h.hour]
            Muted(when (l.kind) {
                LaneKind.CATEGORY, LaneKind.FOCUS -> "${l.label}: ${v}m"
                LaneKind.REPEATED -> "Repeated checking: $v short session${if (v == 1) "" else "s"} in a run"
                LaneKind.SWITCHING -> "App switching: $v"
            }, Modifier)
        }
        h.topApps.forEach { (pkg, ms) -> Muted("${appLabel(context, pkg)} ${SrioText.duration(ms)}", Modifier) }
    }
}

/** The one observation (if any): templated, with its confidence, opening to the evidence. */
@Composable
private fun Observation(i: Insight, onOpen: () -> Unit) {
    val c = com.riyo.app.ui.theme.RiyoTheme.colors
    com.riyo.app.ui.design.RiyoSurface(onClick = onOpen) {
        Row(verticalAlignment = Alignment.Top) {
            com.riyo.app.ui.design.RiyoIconTile(com.riyo.app.ui.design.RiyoGlyphs.Insight, c.teal, size = 44.dp)
            Spacer(Modifier.width(com.riyo.app.ui.theme.RiyoSpacing.s))
            Column(Modifier.weight(1f)) {
                Text("Something I noticed", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Text(i.title, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                Text(i.summary, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { ConfidenceDot(i.confidence) }
                    TextButton(onClick = onOpen) { Text("See why") }
                }
            }
        }
    }
}

@Composable
private fun Checking(d: SrioDayModel, r: DayRollup?) {
    val context = LocalContext.current
    Line("Unlocks (as Android records them)", "${d.unlocks}")
    Line("Estimated phone checks", r?.checks?.toString() ?: "–")
    Line("Checks under a minute", d.checks?.quick?.toString() ?: "–")
    Line("Back within 5 min of the screen going off", d.checks?.returnedSoon?.toString() ?: "–")
    Line("Runs of short, repeated sessions", r?.repeatedRuns?.toString() ?: "–")
    r?.repeatedApps?.entries?.sortedByDescending { it.value }?.take(3)?.forEach { (pkg, n) ->
        Muted("${appLabel(context, pkg)}: $n run${if (n == 1) "" else "s"}", Modifier.padding(start = 8.dp))
    }
    Muted("An estimated check is the screen being on for 2 seconds or more: Android doesn't say whether you or a notification turned it on. " +
        "A run is 3 or more sessions of one app, each under a minute, no more than 5 minutes apart.", Modifier.padding(top = 8.dp))
}

private fun focusSummary(s: SrioState): String = when {
    s.focusPeriods == null -> "Measured from this version on"
    s.focusPeriods.isEmpty() -> "No Focus or Work mode this day"
    else -> "${SrioText.duration(s.rollup?.focusMs ?: 0)} in Focus or Work mode"
}

@Composable
private fun Focus(s: SrioState) {
    val r = s.rollup
    val periods = s.focusPeriods
    when {
        periods == null -> Muted("Riyo starts recording when you switch modes from this version on, so earlier days can't show focus periods.", Modifier)
        periods.isEmpty() || r?.focusMs == null || r.focusMs == 0L -> {
            Muted("No Focus or Work mode periods this day.", Modifier)
            r?.longestMs?.takeIf { it > 0 }?.let { Line("Longest uninterrupted stretch in one app", SrioText.duration(it)) }
        }
        else -> {
            periods.forEach { p -> Muted("${p.mode.lowercase().replaceFirstChar { it.uppercase() }}: ${formatTime(p.start)} – ${formatTime(p.end)}", Modifier) }
            Spacer(Modifier.height(6.dp))
            Line("Time in Focus or Work mode", SrioText.duration(r.focusMs))
            Line("Phone checks during it (estimated)", "${r.focusChecks ?: 0}")
            Line("App switches during it", "${r.focusSwitches ?: 0}")
            r.focusLinked?.let { Line("Of which soon after a notification", "$it") }
            Muted("Observed during the mode; timing only, not a cause.", Modifier.padding(top = 6.dp))
        }
    }
}

/** Categories first (only where known), each opening to its apps; one stacked bar shows the split. */
@Composable
private fun WhereTimeWent(d: SrioDayModel, onCategory: (String, AttentionCategory?) -> Unit) {
    val total = d.categories.sumOf { it.foregroundMs }.coerceAtLeast(1)
    val cs = MaterialTheme.colorScheme
    val palette = listOf(cs.primary, cs.tertiary, cs.secondary, cs.primary.copy(alpha = 0.55f), cs.tertiary.copy(alpha = 0.55f),
        cs.secondary.copy(alpha = 0.55f), cs.outline)
    var open by rememberSaveable(d.day.toString()) { mutableStateOf<String?>(null) }
    Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))) {
        d.categories.forEachIndexed { i, c ->
            val f = c.foregroundMs.toFloat() / total
            if (f > 0.005f) Box(Modifier.weight(f).height(10.dp).background(palette[i % palette.size]))
        }
    }
    Spacer(Modifier.height(8.dp))
    d.categories.forEachIndexed { i, c ->
        val key = c.category.name
        CategoryRow(c, palette[i % palette.size], open == key) { open = if (open == key) null else key }
        AnimatedVisibility(open == key, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(Modifier.padding(start = 8.dp, bottom = 8.dp)) {
                if (c.category == AttentionCategory.UNCATEGORISED) {
                    Muted("Riyo doesn't guess what an app is for. Tap an app to say.", Modifier.padding(bottom = 6.dp))
                }
                c.apps.forEach { a -> AppRow(a, onCategory) }
            }
        }
    }
}

@Composable
private fun CategoryRow(c: CategoryLine, color: Color, expanded: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(c.category.label, style = MaterialTheme.typography.titleSmall)
            Text("${c.apps.size} app${if (c.apps.size == 1) "" else "s"}", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(SrioText.duration(c.foregroundMs), style = MaterialTheme.typography.titleSmall)
        Icon(if (expanded) RiyoIcons.ChevronUp else RiyoIcons.ChevronDown, null, Modifier.padding(start = 6.dp).size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AppRow(a: AppLine, onCategory: (String, AttentionCategory?) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { menu = true }.padding(vertical = 6.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(a.packageName, a.label, 28.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(a.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Muted(listOfNotNull(
                    "${SrioText.duration(a.foregroundMs)} across ${SrioText.sessions(a.sessions)}",
                    "short, repeated sessions".takeIf { a.shortRepeated },
                ).joinToString(" · "), Modifier)
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            Text("What is ${a.label} for? Now: ${a.category.label} (${a.source.explanation.lowercase()})",
                style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            AttentionCategory.entries.filter { it != AttentionCategory.UNCATEGORISED }.forEach { c ->
                DropdownMenuItem(text = { Text(c.label) }, onClick = { onCategory(a.packageName, c); menu = false })
            }
            DropdownMenuItem(text = { Text("Let Riyo decide") }, onClick = { onCategory(a.packageName, null); menu = false })
        }
    }
}

@Composable
private fun Movement(d: SrioDayModel, r: DayRollup?, analysis: Boolean, onSettings: () -> Unit) {
    val context = LocalContext.current
    if (r == null) { Muted(SrioText.NOT_ENOUGH, Modifier); return }
    Line("App switches", "${r.switches}")
    Line("Back-and-forth (A → B → A)", "${r.backAndForth}")
    Line("Hours with a lot of switching", "${r.highSwitchHours}")
    Line("Longest stretch in one app", SrioText.duration(r.longestMs))
    d.switching?.longest?.let { l -> Muted("${appLabel(context, l.packageName)} from ${formatTime(l.start)}", Modifier.padding(start = 8.dp)) }
    Spacer(Modifier.height(10.dp))
    Text("Notifications and what followed", style = MaterialTheme.typography.titleSmall)
    when {
        !analysis -> {
            Muted("Off. Srio can relate app opens to that app's notifications, by timing only. Turn it on in Behaviour & privacy.", Modifier)
            TextButton(onClick = onSettings, contentPadding = PaddingValues(0.dp)) { Text("Behaviour & privacy") }
        }
        r.bursts == null -> Muted("Measured from when you turned it on.", Modifier)
        else -> {
            Line("Notifications", "${r.burstNotifications ?: 0} in ${r.bursts} burst${if (r.bursts == 1) "" else "s"}")
            Line("Bursts followed by opening that app within 2 min", "${r.respondedBursts ?: 0}")
            Line("App opens within 2 min of that app's notification", "${r.linked ?: 0}")
            Muted("A burst is notifications from one conversation close together, so 5 messages from one chat count once. " +
                "${Basis.INFERRED.label}.", Modifier.padding(top = 6.dp))
        }
    }
    Muted("A switch is opening another app within a minute with the screen on. Switching is information, not a judgement.", Modifier.padding(top = 8.dp))
}

@Composable
private fun Available(d: SrioDayModel) {
    val ms = d.availableMs ?: return
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
        Text("${SrioText.duration(ms)} less than your usual ${DayType.of(d.day).label}${if (d.isToday) " by this time" else ""}",
            style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun RiyoItself(r: AppLine) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp)) {
        Muted("Riyo itself: ${SrioText.duration(r.foregroundMs)} across ${SrioText.sessions(r.sessions)}. Not counted in where your time went.", Modifier)
        SrioText.riyoNote(r.sessions)?.let { Muted(it, Modifier.padding(top = 2.dp)) }
    }
}

// ====================================================================== PATTERNS

private fun LazyListScope.patterns(s: SrioState, vm: SrioViewModel, onTry: () -> Unit, onInsight: (Insight) -> Unit) {
    item { Question("What pattern is emerging?") }
    if (s.suggestions.isNotEmpty()) {
        item {
            RiyoCard(onClick = onTry) {
                Text("Would you like to try something?", style = MaterialTheme.typography.titleSmall)
                Muted("${s.suggestions.size} experiment${if (s.suggestions.size == 1) "" else "s"} based on these patterns. Nothing starts unless you choose it.", Modifier)
            }
        }
    }
    s.patternsForming?.let { (have, need) ->
        item {
            RiyoCard {
                Text("Your picture is still forming", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Muted("${SrioText.NOT_ENOUGH} Patterns need $need complete ${DayType.of(LocalDate.now()).plural} measured in detail; " +
                    "so far there are $have. Srio only describes a pattern once the evidence is there.", Modifier)
            }
        }
    }
    if (s.patternsForming == null && s.patterns.isEmpty()) {
        item {
            RiyoCard {
                Text("No consistent pattern right now", style = MaterialTheme.typography.titleMedium)
                Muted("Nothing was consistent enough across your recent comparable days to describe.", Modifier)
            }
        }
    }
    s.patterns.forEach { (p, i) -> item(key = p.key) { PatternRow(p, i, onOpen = { onInsight(i) }, onHide = { vm.notNow(p) }) } }
    if (s.todayInsights.isNotEmpty()) {
        item { SectionLabel("Compared with your usual", Modifier.padding(start = 4.dp, top = 8.dp)) }
        s.todayInsights.forEach { i ->
            item(key = i.id) {
                RiyoCard(onClick = { onInsight(i) }) {
                    Text(i.title, style = MaterialTheme.typography.titleSmall)
                    Muted(i.summary, Modifier)
                    Box(Modifier.padding(top = 6.dp)) { ConfidenceDot(i.confidence) }
                }
            }
        }
    }
    item {
        Muted("Patterns come from your own complete days of the same kind (weekdays or weekends), never from other people. " +
            "A pattern not seen on your last 3 comparable days is no longer shown.", Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
    }
}

@Composable
private fun PatternRow(p: BehaviourPattern, i: Insight, onOpen: () -> Unit, onHide: () -> Unit) {
    var open by rememberSaveable(p.key) { mutableStateOf(false) }
    RiyoCard {
        Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(i.title, style = MaterialTheme.typography.titleMedium)
                Box(Modifier.padding(top = 4.dp)) { ConfidenceDot(p.confidence) }
            }
            Icon(if (open) RiyoIcons.ChevronUp else RiyoIcons.ChevronDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (p.startHour != null && p.endHour != null) {
            Spacer(Modifier.height(10.dp))
            val on = MaterialTheme.colorScheme.primary
            val off = MaterialTheme.colorScheme.surfaceVariant
            Canvas(Modifier.fillMaxWidth().height(10.dp)) {
                val w = size.width / 24f
                (0 until 24).forEach { h ->
                    val inside = if (p.startHour < p.endHour) h in p.startHour until p.endHour else h >= p.startHour || h < p.endHour
                    drawRoundRect(if (inside) on else off, Offset(h * w + 1f, 0f), Size(w - 2f, size.height), CornerRadius(3f))
                }
            }
        }
        AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(Modifier.padding(top = 10.dp)) {
                Text(i.summary, style = MaterialTheme.typography.bodyMedium)
                Muted("Observed on ${i.observed}.", Modifier.padding(top = 4.dp))
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = onOpen) { Text("See why") }
                    OutlinedButton(onClick = onHide) { Text("Hide for a week") }
                }
            }
        }
    }
}

// ====================================================================== INSIGHT DETAIL

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InsightSheet(i: Insight, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
            @Composable fun block(label: String, text: String?) {
                if (text.isNullOrBlank()) return
                Text(label.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 14.dp))
                Text(text, style = MaterialTheme.typography.bodyLarge)
            }
            Text(i.title, style = MaterialTheme.typography.titleLarge)
            block("What we noticed", i.summary)
            block("Why we think this", i.why)
            block("Your usual", i.usual)
            block("Observed", i.observed)
            block("Time period", i.window)
            Text("CONFIDENCE", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 14.dp))
            ConfidenceDot(i.confidence)
            block("Kind of evidence", i.basis.label)
            block("How it's calculated", i.calculation)
            if (i.related.isNotEmpty()) block("Related behaviour", i.related.joinToString(" · "))
        }
    }
}

// ====================================================================== PROFILE

private fun LazyListScope.profile(s: SrioState) {
    item { Question("Your attention profile") }
    item {
        Muted("Measured tendencies from your own days: not a label, a score or a diagnosis, and never compared with other people.",
            Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
    }
    s.profile.forEach { d -> item(key = "profile-${d.name}") { Dimension(d) } }
}

@Composable
private fun Dimension(d: ProfileDimension) {
    var open by rememberSaveable(d.name) { mutableStateOf(false) }
    RiyoCard(onClick = { open = !open }) {
        Text(d.name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(d.statement, style = MaterialTheme.typography.bodyLarge)
        if (d.confidence != Confidence.INSUFFICIENT_DATA) Box(Modifier.padding(top = 6.dp)) { ConfidenceDot(d.confidence) }
        AnimatedVisibility(open) {
            Column(Modifier.padding(top = 6.dp)) {
                Muted(d.detail, Modifier)
                if (d.basis == Basis.INFERRED) Muted(Basis.INFERRED.label + ".", Modifier)
            }
        }
    }
}

// ====================================================================== HISTORY

private fun LazyListScope.history(s: SrioState, range: Int) {
    item { Question(if (range <= 7) "Your last 7 days" else "Your last 30 days") }
    if (s.history.isEmpty()) {
        item { RiyoCard { Text(SrioText.NOT_ENOUGH, style = MaterialTheme.typography.bodyMedium) } }
        return
    }
    item(key = "chart-$range") { HistoryChart(s.history.take(range)) }
    item { SectionLabel("Weekdays and weekends, described separately", Modifier.padding(start = 4.dp, top = 8.dp)) }
    item {
        RiyoCard {
            s.types.forEach { t ->
                Text(t.type.plural.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
                if (t.screenMin == null) Muted("${SrioText.NOT_ENOUGH} (${t.days} of ${com.riyo.app.domain.behaviour.Baseline.need(t.type)} complete days)", Modifier)
                else Muted(listOfNotNull(
                    "typically ${SrioText.duration(t.screenMin * 60_000)}",
                    "${t.unlocks} unlocks",
                    t.checks?.let { "$it estimated checks" },
                    "${t.switches} switches",
                ).joinToString(" · ") + " (median of ${t.days} days)", Modifier)
            }
            Muted("Described side by side; neither is measured against the other.", Modifier.padding(top = 8.dp))
        }
    }
    item { SectionLabel("Day by day", Modifier.padding(start = 4.dp, top = 8.dp)) }
    item {
        RiyoCard {
            s.history.take(range).forEach { h -> HistoryRow(h) }
            Muted("– = not measured that day. * = only partly measured.", Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun HistoryChart(days: List<HistoryDay>) {
    val ordered = days.reversed()
    RiyoCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Screen attention", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        }
        val avg = if (ordered.isEmpty()) 0L else ordered.map { it.screenMs }.average().toLong()
        Muted("Average ${SrioText.duration(avg)} a day over ${ordered.size} day${if (ordered.size == 1) "" else "s"} (dashed line)", Modifier)
        Spacer(Modifier.height(12.dp))
        val bar = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
        val weekend = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.75f)
        val line = MaterialTheme.colorScheme.onSurfaceVariant
        val max = ordered.maxOfOrNull { it.screenMs }?.coerceAtLeast(1) ?: 1
        Canvas(Modifier.fillMaxWidth().height(110.dp)) {
            val w = size.width / ordered.size.coerceAtLeast(1)
            ordered.forEachIndexed { i, d ->
                val h = d.screenMs.toFloat() / max * size.height
                drawRoundRect(if (DayType.of(d.day) == DayType.WEEKEND) weekend else bar, Offset(i * w + w * 0.2f, size.height - h),
                    Size(w * 0.6f, h), CornerRadius(w * 0.2f))
            }
            val y = size.height - avg.toFloat() / max * size.height
            drawLine(line, Offset(0f, y), Offset(size.width, y), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
        }
        Muted("Weekend days in a second colour.", Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun HistoryRow(h: HistoryDay) {
    val r = h.rollup
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row {
            Text(h.day.format(dayFormat) + if (h.complete) "" else "*", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(SrioText.duration(h.screenMs), style = MaterialTheme.typography.titleSmall)
        }
        Muted(listOf(
            "${h.sessions} sessions",
            "${r?.unlocks ?: "–"} unlocks",
            "checks ${r?.checks ?: "–"}",
            "switches ${r?.switches ?: "–"}",
            "linked ${r?.linked ?: "–"}",
            "longest ${r?.longestMs?.let { SrioText.duration(it) } ?: "–"}",
        ).joinToString(" · "), Modifier)
    }
}

// ====================================================================== SETUP

/**
 * Behaviour setup, one idea per step: what Srio is, what it measures, privacy, then Android's
 * Usage access (granted in system Settings), then confirm. Nothing is measured until the last step.
 */
@Composable
private fun SrioSetup(s: SrioState, onEnable: () -> Unit, onPrivacy: () -> Unit, onReviewAccess: () -> Unit) {
    val context = LocalContext.current
    var step by rememberSaveable { mutableIntStateOf(if (s.access && !s.settings.enabled) 4 else 0) }
    if (s.access && step == 3) step = 4                            // came back from system Settings with access on
    val steps = listOf(
        "Understand your attention" to "Srio shows how you use your phone: when, how often and where your attention goes. " +
            "It's a mirror, not a judge. You decide what it means.",
        "What Riyo measures" to "From Android's own usage records: which app was on screen, from when to when, and when the screen was on. " +
            "Not what you read, typed or watched.",
        "Your data stays here" to "Everything is measured and kept on this phone. Riyo has no internet access and sends nothing anywhere. " +
            "You can turn it off or clear it at any time.",
        "Allow phone use" to "In Riyo access, turn on \"Your phone use\". Android shows its list: find Riyo, turn on \"Permit usage access\", then come back.",
        "You're set" to "Your picture will take a few days to form. Until then, Riyo shows only what it has measured.",
    )
    val (title, body) = steps[step]
    RiyoCard {
        Text("Step ${step + 1} of ${steps.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            when (step) {
                // Access is given in one place (Riyo access), never from inside Srio.
                3 -> Button(onClick = onReviewAccess) { Text("Allow in Riyo access") }
                4 -> Button(onClick = onEnable, enabled = s.access) { Text("Start measuring") }
                else -> Button(onClick = { step++ }) { Text("Continue") }
            }
            if (step in 1..3) OutlinedButton(onClick = { step-- }) { Text("Back") }
        }
        if (step == 4 && !s.access) {
            Text("Usage access is still off.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp))
        }
        if (step == 2) TextButton(onClick = onPrivacy, contentPadding = PaddingValues(0.dp)) { Text("Behaviour & privacy") }
    }
    if (s.settings.enabled && !s.access) {
        Text(SrioText.UNAVAILABLE, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp))
    }
}
