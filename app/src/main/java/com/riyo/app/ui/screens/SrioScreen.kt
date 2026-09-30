package com.riyo.app.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.riyo.app.domain.behaviour.CategoryLine
import com.riyo.app.domain.behaviour.CheckingPattern
import com.riyo.app.domain.behaviour.DayPart
import com.riyo.app.domain.behaviour.DayType
import com.riyo.app.domain.behaviour.HourSlot
import com.riyo.app.domain.behaviour.PatternResult
import com.riyo.app.domain.behaviour.ProgressDay
import com.riyo.app.domain.behaviour.SrioDayModel
import com.riyo.app.domain.behaviour.SrioText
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
 * Srio: "What did you do with your attention?" Today tells the day's story (how much, when, where,
 * how it moved); Patterns shows what keeps happening, with its evidence; Progress shows change over
 * time. Only defined measurements, compared only with you. No scores, streaks or rewards, and Riyo's
 * own use is shown apart: Riyo aims to be needed less.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SrioScreen(nav: Nav) {
    val vm: SrioViewModel = viewModel(factory = RiyoViewModels.Factory)
    val s by vm.state.collectAsStateWithLifecycle()
    val tab by vm.tab.collectAsStateWithLifecycle()
    // Usage access is granted in system Settings: check again every time the user comes back.
    LifecycleResumeEffect(Unit) { vm.refresh(); onPauseOrDispose { } }

    RiyoScaffold(
        title = "Srio",
        onBack = null,
        header = if (s.loaded && s.ready) {
            {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    SrioTab.entries.forEachIndexed { i, t ->
                        SegmentedButton(
                            selected = tab == t,
                            onClick = { vm.tab.value = t },
                            shape = SegmentedButtonDefaults.itemShape(i, SrioTab.entries.size),
                        ) { Text(t.label) }
                    }
                }
            }
        } else null,
    ) {
        if (!s.loaded) return@RiyoScaffold
        if (!s.ready) {
            item { Question("What did you do with your attention today?") }
            item { SrioSetup(s, onEnable = vm::enable, onPrivacy = { nav.to(Routes.BEHAVIOUR) }) }
            return@RiyoScaffold
        }
        when (tab) {
            SrioTab.TODAY -> today(s, vm, nav)
            SrioTab.PATTERNS -> patterns(s, vm, nav)
            SrioTab.PROGRESS -> progress(s)
        }
        item {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 12.dp)) {
                Muted("Measured from Android's own usage records: which app was on screen and when, and when the screen was on. " +
                    "Not what you read, typed or watched, and not your intent. It stays on this phone.", Modifier)
                TextButton(onClick = { nav.to(Routes.BEHAVIOUR) }, contentPadding = PaddingValues(0.dp)) { Text("Behaviour & privacy") }
            }
        }
    }
}

@Composable
private fun Question(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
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

// ====================================================================== TODAY

private fun LazyListScope.today(s: SrioState, vm: SrioViewModel, nav: Nav) {
    val d = s.day
    val todayDate = LocalDate.now()
    item {
        Question(if (d == null || d.isToday) "What did you do with your attention today?"
        else "What you did with your attention on ${d.day.format(dayFormat)}")
    }
    if (s.selectable.size > 1) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                s.selectable.forEach { day ->
                    FilterChip(
                        selected = (d?.day ?: todayDate) == day,
                        onClick = { vm.select(if (day == todayDate) null else day) },
                        label = { Text(dayName(day, todayDate)) },
                    )
                }
            }
        }
    }
    if (d == null) {
        item {
            RiyoCard {
                Text("Your picture is forming", style = MaterialTheme.typography.titleMedium)
                Text("Riyo is reading what Android has recorded. Come back in a moment.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }
    item(key = "overview-${d.day}") { Overview(d) }
    item(key = "rhythm-${d.day}") { Rhythm(d) }
    if (d.categories.isNotEmpty()) {
        item { SectionLabel("Where your time went", Modifier.padding(start = 4.dp, top = 8.dp)) }
        item(key = "where-${d.day}") { WhereTimeWent(d, onCategory = vm::setCategory) }
    } else if (!s.settings.perAppDetail) {
        item { Muted("Per-app detail is off, so Srio shows totals only. Turn it on in Behaviour & privacy.") }
    }
    item { SectionLabel("How your attention moved", Modifier.padding(start = 4.dp, top = 8.dp)) }
    item(key = "moved-${d.day}") { Movement(d, s.settings.notificationAnalysis, onSettings = { nav.to(Routes.BEHAVIOUR) }) }
    item(key = "available-${d.day}") { Available(d) }
    d.riyo?.let { r -> item(key = "riyo-${d.day}") { RiyoItself(r) } }
}

@Composable
private fun Overview(d: SrioDayModel) {
    RiyoCard(contentPadding = PaddingValues(24.dp)) {
        Text(if (d.isToday) "TODAY" else d.day.format(dayFormat).uppercase(), style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(SrioText.duration(d.screenMs), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Light)
        Text("screen attention · ${SrioText.sessions(d.sessions)}", style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        d.measuredFrom?.let { Muted("Measured since ${formatTime(it)}", Modifier) }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            val c = d.checks
            Tile("${d.unlocks}", "unlocks", Modifier.weight(1f))
            Tile(c?.quick?.toString() ?: "–", "under a minute", Modifier.weight(1f))
            Tile(c?.returnedSoon?.toString() ?: "–", "back within 5 min", Modifier.weight(1f))
        }
        if (d.checks == null) {
            Muted("Quick checks are measured from this version on. ${SrioText.NOT_ENOUGH}", Modifier.padding(top = 8.dp))
        }
        val line = d.comparison ?: d.forming
        if (line != null) {
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.Top) {
                Box(Modifier.padding(top = 7.dp).size(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                Spacer(Modifier.width(10.dp))
                Text(line, style = MaterialTheme.typography.bodyMedium)
            }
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

/** The day as a timeline: minutes on screen in each hour (tap one to see it), then the four parts of the day. */
@Composable
private fun Rhythm(d: SrioDayModel) {
    var picked by rememberSaveable(d.day.toString()) { mutableIntStateOf(-1) }
    RiyoCard {
        Text("Attention rhythm", style = MaterialTheme.typography.titleMedium)
        SrioText.busiestPart(d.parts)?.let { Muted(it, Modifier) }
        Spacer(Modifier.height(14.dp))
        HourChart(d.rhythm, picked) { picked = if (picked == it) -1 else it }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            listOf("12 AM", "6 AM", "12 PM", "6 PM").forEach {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            }
        }
        if (picked < 0) Muted("Tap an hour to see it.", Modifier.padding(top = 4.dp))
        AnimatedVisibility(picked >= 0, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            d.rhythm.getOrNull(picked)?.let { HourDetail(it) }
        }
        Spacer(Modifier.height(16.dp))
        val max = d.parts.maxOf { it.screenMs }.coerceAtLeast(1)
        d.parts.forEach { p ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(p.part.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(92.dp))
                Box(Modifier.weight(1f)) { Bar(p.screenMs.toFloat() / max, partColor(p.part)) }
                Spacer(Modifier.width(10.dp))
                Text(SrioText.duration(p.screenMs), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(64.dp))
            }
        }
    }
}

@Composable
private fun partColor(p: DayPart): Color {
    val base = MaterialTheme.colorScheme.primary
    return when (p) {
        DayPart.MORNING -> base.copy(alpha = 0.45f)
        DayPart.AFTERNOON -> base.copy(alpha = 0.65f)
        DayPart.EVENING -> base.copy(alpha = 0.9f)
        DayPart.LATE_NIGHT -> MaterialTheme.colorScheme.tertiary
    }
}

@Composable
private fun HourChart(slots: List<HourSlot>, picked: Int, onPick: (Int) -> Unit) {
    val max = slots.maxOfOrNull { it.screenMs }?.coerceAtLeast(60_000L) ?: 60_000L
    val colors = DayPart.entries.associateWith { partColor(it) }
    val track = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    val pickedColor = MaterialTheme.colorScheme.secondary
    var started by remember { mutableStateOf(false) }
    val grow by animateFloatAsState(if (started) 1f else 0f, tween(700), label = "rhythm")
    androidx.compose.runtime.LaunchedEffect(Unit) { started = true }
    Canvas(Modifier.fillMaxWidth().height(96.dp).pointerInput(slots) {
        detectTapGestures { o -> onPick((o.x / size.width * 24).toInt().coerceIn(0, 23)) }
    }) {
        val w = size.width / 24f
        slots.forEach { s ->
            val x = s.hour * w + w * 0.18f
            val bw = w * 0.64f
            drawRoundRect(track, Offset(x, 0f), Size(bw, size.height), CornerRadius(bw / 2))
            val h = (s.screenMs.toFloat() / max) * size.height * grow
            if (h > 0f) {
                val part = DayPart.entries.first { s.hour in it.hours }
                drawRoundRect(if (s.hour == picked) pickedColor else colors.getValue(part), Offset(x, size.height - h), Size(bw, h), CornerRadius(bw / 2))
            }
        }
    }
}

@Composable
private fun HourDetail(h: HourSlot) {
    val context = LocalContext.current
    Column(
        Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(12.dp)
    ) {
        Text("${SrioText.window(h.hour, h.hour + 1)} · ${SrioText.duration(h.screenMs)} · ${h.unlocks} unlock${if (h.unlocks == 1) "" else "s"}",
            style = MaterialTheme.typography.titleSmall)
        h.topApps.forEach { (pkg, ms) -> Muted("${appLabel(context, pkg)} ${SrioText.duration(ms)}", Modifier) }
    }
}

/** Categories first (only where known), each opening to its apps; one stacked bar shows the split. */
@Composable
private fun WhereTimeWent(d: SrioDayModel, onCategory: (String, AttentionCategory?) -> Unit) {
    val total = d.categories.sumOf { it.foregroundMs }.coerceAtLeast(1)
    val palette = categoryPalette()
    var open by rememberSaveable(d.day.toString()) { mutableStateOf<String?>(null) }
    RiyoCard {
        Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))) {
            d.categories.forEachIndexed { i, c ->
                val f = c.foregroundMs.toFloat() / total
                if (f > 0.005f) Box(Modifier.weight(f).height(10.dp).background(palette[i % palette.size]))
            }
        }
        Spacer(Modifier.height(12.dp))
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
}

@Composable
private fun categoryPalette(): List<Color> {
    val cs = MaterialTheme.colorScheme
    return listOf(cs.primary, cs.tertiary, cs.secondary, cs.primary.copy(alpha = 0.55f), cs.tertiary.copy(alpha = 0.55f),
        cs.secondary.copy(alpha = 0.55f), cs.outline)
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
        Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, Modifier.padding(start = 6.dp).size(20.dp),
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
                val meaning = listOfNotNull(
                    "${SrioText.duration(a.foregroundMs)} across ${SrioText.sessions(a.sessions)}",
                    "short, repeated sessions".takeIf { a.shortRepeated },
                    a.afterNotification?.takeIf { it > 0 }?.let { "$it soon after its notifications" },
                ).joinToString(" · ")
                Muted(meaning, Modifier)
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

/** Switching between apps, the longest single stretch, and app opens that came soon after a notification. */
@Composable
private fun Movement(d: SrioDayModel, analysis: Boolean, onSettings: () -> Unit) {
    val context = LocalContext.current
    RiyoCard {
        val sw = d.switching
        if (sw == null) {
            Text("Switching", style = MaterialTheme.typography.titleSmall)
            Muted(SrioText.NOT_ENOUGH, Modifier)
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile("${sw.switches}", "switches between apps", Modifier.weight(1f))
                Tile(sw.longest?.let { SrioText.duration(it.durationMs) } ?: "–", "longest stretch in one app", Modifier.weight(1f))
            }
            sw.longest?.let { l -> Muted("Longest: ${appLabel(context, l.packageName)} from ${formatTime(l.start)}", Modifier.padding(top = 8.dp)) }
        }
        Spacer(Modifier.height(16.dp))
        Text("After notifications", style = MaterialTheme.typography.titleSmall)
        val after = d.afterNotifications
        when {
            !analysis -> {
                Muted("Off. Srio can relate app opens to that app's notifications, by timing only. Turn it on in Behaviour & privacy.", Modifier)
                TextButton(onClick = onSettings, contentPadding = PaddingValues(0.dp)) { Text("Behaviour & privacy") }
            }
            after == null -> Muted(SrioText.NOT_ENOUGH, Modifier)
            else -> {
                Text(SrioText.afterNotifications(after), style = MaterialTheme.typography.bodyMedium)
                Muted("Timing only: it doesn't say why an app was opened.", Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun Available(d: SrioDayModel) {
    RiyoCard {
        Text("Time available", style = MaterialTheme.typography.titleSmall)
        val ms = d.availableMs
        when {
            ms != null -> {
                Text(SrioText.duration(ms), style = MaterialTheme.typography.headlineMedium)
                Muted(SrioText.available(ms, DayType.of(d.day)) + if (d.isToday) " by this time" else "", Modifier)
            }
            d.forming != null -> Muted("${SrioText.NOT_ENOUGH} Srio measures this against your own usual, once it knows it.", Modifier)
            else -> Muted("None compared with your usual so far.", Modifier)
        }
    }
}

@Composable
private fun RiyoItself(r: AppLine) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp)) {
        Muted("Riyo itself: ${SrioText.duration(r.foregroundMs)} across ${SrioText.sessions(r.sessions)}. Not counted in where your time went.", Modifier)
        SrioText.riyoNote(r.sessions)?.let { Muted(it, Modifier.padding(top = 2.dp)) }
    }
}

@Composable
private fun Bar(fraction: Float, color: Color = MaterialTheme.colorScheme.primary) {
    val f by animateFloatAsState(fraction.coerceIn(0.02f, 1f), tween(500), label = "bar")
    Box(
        Modifier.fillMaxWidth().padding(vertical = 3.dp).height(6.dp).clip(RoundedCornerShape(3.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Box(Modifier.fillMaxWidth(f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(color))
    }
}

// ====================================================================== PATTERNS

private fun LazyListScope.patterns(s: SrioState, vm: SrioViewModel, nav: Nav) {
    item { Question("What keeps happening?") }
    when (val r = s.patterns) {
        null -> item { Muted(SrioText.NOT_ENOUGH) }
        is PatternResult.NotEnoughData -> item {
            RiyoCard {
                Text("Your picture is still forming", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Muted(SrioText.patternsForming(r), Modifier)
            }
        }
        is PatternResult.Found -> if (r.patterns.isEmpty()) {
            item {
                RiyoCard {
                    Text("No recurring checking pattern", style = MaterialTheme.typography.titleMedium)
                    Muted("Across your last ${r.daysConsidered} comparable days, no time of day stood out consistently.", Modifier)
                }
            }
        } else {
            r.patterns.forEach { p -> item(key = p.key) { PatternCard(p, onYes = { nav.to(Routes.MODES) }, onNotNow = { vm.notNow(p) }) } }
        }
    }
    item {
        Muted("A pattern is a 2-hour window with at least 5 unlocks on at least 4 of your last 7 comparable days, among your 3 busiest. " +
            "Srio never changes anything by itself.", Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
    }
}

@Composable
private fun PatternCard(p: CheckingPattern, onYes: () -> Unit, onNotNow: () -> Unit) {
    RiyoCard {
        Text(SrioText.patternTitle(p), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(10.dp))
        val on = MaterialTheme.colorScheme.primary
        val off = MaterialTheme.colorScheme.surfaceVariant
        Canvas(Modifier.fillMaxWidth().height(14.dp)) {
            val w = size.width / 24f
            (0 until 24).forEach { h ->
                drawRoundRect(if (h in p.startHour until p.endHour) on else off, Offset(h * w + 1f, 0f), Size(w - 2f, size.height), CornerRadius(4f))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(SrioText.patternEvidence(p), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(12.dp))
        Muted(SrioText.PATTERN_OFFER, Modifier)
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = onYes) { Text("Yes") }
            OutlinedButton(onClick = onNotNow) { Text("Not now") }
        }
    }
}

// ====================================================================== PROGRESS

private fun LazyListScope.progress(s: SrioState) {
    item { Question("Is anything changing?") }
    if (s.progress.isEmpty()) {
        item { RiyoCard { Text(SrioText.NOT_ENOUGH, style = MaterialTheme.typography.bodyMedium) } }
        return
    }
    item { ProgressChart(s) }
    item { SectionLabel("Day by day", Modifier.padding(start = 4.dp, top = 8.dp)) }
    item {
        RiyoCard {
            s.progress.forEach { p -> ProgressRow(p) }
            Muted("– = not measured that day. * = only partly measured.", Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun ProgressChart(s: SrioState) {
    var thirty by rememberSaveable { mutableStateOf(false) }
    val days: List<Pair<LocalDate, Long>> =
        if (thirty && s.longer.isNotEmpty()) s.longer.map { it.day to it.screenTimeMs } else s.progress.map { it.day to it.screenMs }
    val ordered = days.reversed()
    RiyoCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Screen attention", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (s.longer.isNotEmpty()) {
                FilterChip(!thirty, { thirty = false }, { Text("7 days") })
                Spacer(Modifier.width(6.dp))
                FilterChip(thirty, { thirty = true }, { Text("30 days") })
            }
        }
        val avg = if (ordered.isEmpty()) 0L else ordered.map { it.second }.average().toLong()
        Muted("Average ${SrioText.duration(avg)} a day over ${ordered.size} day${if (ordered.size == 1) "" else "s"} (dashed line)", Modifier)
        Spacer(Modifier.height(12.dp))
        val bar = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
        val line = MaterialTheme.colorScheme.onSurfaceVariant
        val max = ordered.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
        Crossfade(thirty, label = "range") { _ ->
            Canvas(Modifier.fillMaxWidth().height(110.dp)) {
                val w = size.width / ordered.size.coerceAtLeast(1)
                ordered.forEachIndexed { i, (_, ms) ->
                    val h = ms.toFloat() / max * size.height
                    drawRoundRect(bar, Offset(i * w + w * 0.2f, size.height - h), Size(w * 0.6f, h), CornerRadius(w * 0.2f))
                }
                val y = size.height - avg.toFloat() / max * size.height
                drawLine(line, Offset(0f, y), Offset(size.width, y), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
            }
        }
    }
}

@Composable
private fun ProgressRow(p: ProgressDay) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row {
            Text(p.day.format(dayFormat) + if (p.complete) "" else "*", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(SrioText.duration(p.screenMs), style = MaterialTheme.typography.titleSmall)
        }
        Muted(listOf(
            "${p.sessions} sessions",
            "${p.unlocks} unlocks",
            "quick checks ${p.quickChecks ?: "–"}",
            "longest stretch ${p.longestMs?.let { SrioText.duration(it) } ?: "–"}",
            "available ${p.availableMs?.let { SrioText.duration(it) } ?: "–"}",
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
