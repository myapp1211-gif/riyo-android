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
    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val ctx = LocalContext.current
    val askPost = rememberNotifyPermission { }
    val planFocus: (Int) -> Unit = { hour ->
        askPost()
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
            item { SrioSetup(s, onEnable = vm::enable, onPrivacy = { nav.to(Routes.BEHAVIOUR) }) }
            return@RiyoScaffold
        }
        when (tab) {
            // Today tells the story in the spec's order; 7 and 30 days show how the days have looked.
            SrioTab.TODAY -> {
                today(s, vm, nav, picked, { picked = it }, quietApps, life, forecast, planFocus, flow, vm::setFlowGuard,
                    onProtect = { a ->
                        vm.protectApp(a.packageName, a.label)
                        scope.launch {
                            val r = snackbar.showSnackbar("${a.label}: routine notifications will be held quietly", actionLabel = "Undo", withDismissAction = true)
                            if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) vm.unprotectApp(a.packageName)
                        }
                    },
                    onUnprotect = { a -> vm.unprotectApp(a.packageName) }) { open = it }
                trends(s)
                patterns(s, vm, onTry = {}) { open = it }
                experiments(s, vm, label, onPropose = { propose = it }, onNewExperiment = { picking = "experiment" }, onNewGoal = { picking = "goal" })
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
                history(s, 7); profile(s)
            }
            SrioTab.MONTH -> { history(s, 30); profile(s) }
        }
        item {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 12.dp)) {
                Muted("Measured from Android's own usage records and the times of notifications Riyo saw: never what you read, " +
                    "typed or watched, and never your intent. It stays on this phone.", Modifier)
                TextButton(onClick = { nav.to(Routes.BEHAVIOUR) }, contentPadding = PaddingValues(0.dp)) { Text("Behaviour & privacy") }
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

private fun LazyListScope.today(
    s: SrioState, vm: SrioViewModel, nav: Nav, picked: Int, onPick: (Int) -> Unit, quietApps: Set<String>,
    life: com.riyo.app.domain.behaviour.LifeMinutes?, forecast: com.riyo.app.domain.behaviour.Forecast?, onPlan: (Int) -> Unit,
    flow: Pair<Boolean, Int>, onFlow: (Boolean) -> Unit,
    onProtect: (AppLine) -> Unit, onUnprotect: (AppLine) -> Unit, onInsight: (Insight) -> Unit,
) {
    val d = s.day
    val todayDate = LocalDate.now()
    if (s.selectable.size > 1) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                s.selectable.forEach { day ->
                    com.riyo.app.ui.design.RiyoChip(dayName(day, todayDate), (d?.day ?: todayDate) == day, onClick = { vm.select(if (day == todayDate) null else day) })
                }
            }
        }
    }
    if (d == null) {
        item {
            RiyoCard {
                Text("Your picture is forming", style = MaterialTheme.typography.titleMedium)
                Muted("Riyo is reading what Android has recorded. Come back in a moment.", Modifier)
            }
        }
        return
    }
    item(key = "ring-${d.day}") {
        DayRingHero(d, s.rollup, s.headline, s.focusPeriods, s.settings.notificationAnalysis, picked, onPick, onEnableAnalysis = vm::enableAnalysis,
            onInsight = { s.headline?.let(onInsight) })
    }
    if (d.isToday) s.active.forEach { v -> item(key = "active-${v.experiment.id}") { ActiveLine(v) } }
    if (d.isToday) life?.let { l -> item(key = "life") { LifeMinutesCard(l) } }
    if (d.isToday) forecast?.let { f -> item(key = "forecast") { ForecastCard(f, onPlan) } }
    val longest = s.rollup?.longestMs ?: 0L
    if (d.isToday && (flow.first || longest >= 30 * 60_000L)) item(key = "flow") { FlowGuardCard(flow.first, flow.second, longest, onFlow) }
    if (s.settings.notificationAnalysis && d.apps.any { (it.afterNotification ?: 0) > 0 }) item(key = "pulls-${d.day}") {
        PullsCard(d.apps, quietApps, onProtect, onUnprotect)
    }
    item(key = "rhythm-${d.day}") { Rhythm(d, s.lanes, picked, onPick) }

    val r = s.rollup
    item(key = "checking-${d.day}") {
        Section("Checking", r?.checks?.let { "$it estimated checks · ${r.unlocks} unlocks" } ?: "${d.unlocks} unlocks") { Checking(d, r) }
    }
    item(key = "focus-${d.day}") {
        Section("Focus", focusSummary(s)) { Focus(s) }
    }
    if (d.categories.isNotEmpty()) {
        item(key = "where-${d.day}") {
            Section("Where your time went", d.categories.firstOrNull()?.let { "Most in ${it.category.label.lowercase()}" }) {
                WhereTimeWent(d, onCategory = vm::setCategory)
            }
        }
    } else if (!s.settings.perAppDetail) {
        item { Muted("Per-app detail is off, so Srio shows totals only. Turn it on in Behaviour & privacy.") }
    }
    item(key = "movement-${d.day}") {
        Section("Movement", r?.let { "${it.switches} switches · longest stretch ${SrioText.duration(it.longestMs)}" }) {
            Movement(d, r, s.settings.notificationAnalysis) { nav.to(Routes.BEHAVIOUR) }
        }
    }
    item(key = "available-${d.day}") { Available(d) }
    d.riyo?.let { rr -> item(key = "riyo-${d.day}") { RiyoItself(rr) } }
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
private fun SrioSetup(s: SrioState, onEnable: () -> Unit, onPrivacy: () -> Unit) {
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
        "Allow Usage access" to "Android asks you to allow this in Settings. Find Riyo in the list and turn on \"Permit usage access\", then come back.",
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
                3 -> Button(onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                }) { Text("Open Usage access") }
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
