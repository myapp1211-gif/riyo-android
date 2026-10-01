package com.riyo.app.ui.life

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.life.DemoWeeks
import com.riyo.app.domain.life.LifeExplain
import com.riyo.app.domain.life.LifeState
import com.riyo.app.domain.life.PartExplanation
import com.riyo.app.domain.life.RecognitionLevel
import com.riyo.app.domain.life.TreePart
import com.riyo.app.ui.LifeTreeUi
import com.riyo.app.ui.LifeTreeViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.Routes
import com.riyo.app.ui.design.RiyoChip
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIconButton
import com.riyo.app.ui.design.reducedMotion
import com.riyo.app.ui.screens.rememberSnackbar
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.IsoFields

/*
 * LIFE TREE — a separate page. The tree is the hero; below it one sentence and two quiet actions.
 * The empty space is intentional: the tree breathes. Everything else is one tap away.
 */

enum class LifeZoom(val label: String) { DAY("Day"), WEEK("Week"), MONTH("Month"), YEAR("Year"), LIFE("Life") }

private sealed class Sheet {
    data class Part(val e: PartExplanation, val offer: Boolean) : Sheet()
    object Explore : Sheet()
    object Changed : Sheet()
    data class Replayed(val e: PartExplanation) : Sheet()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LifeTreeScreen(nav: Nav) {
    val vm: LifeTreeViewModel = viewModel(factory = RiyoViewModels.Factory)
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = RiyoTheme.colors
    val zone = java.time.ZoneId.systemDefault()
    var zoom by rememberSaveable { mutableStateOf(LifeZoom.MONTH) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    val snackbar = rememberSnackbar()
    val scope = rememberCoroutineScope()
    val replay = remember { Animatable(-1f) }
    val still = reducedMotion()
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    LifecycleResumeEffect(Unit) { vm.refresh(); onPauseOrDispose { } }

    val model = ui.model
    val today = LocalDate.now(zone)
    val replaying = replay.value >= 0f
    val todayDay = ui.days.lastOrNull { it.day == today }
    val activity = if (replaying) todayDay?.hourScreenMin?.let { h -> val mx = (h.maxOrNull() ?: 0).coerceAtLeast(1); h[replay.value.toInt().coerceIn(0, 23)] / mx.toFloat() } ?: 0f else 0f

    // The page is a place: the tree's world fills the screen; words float over its sky and ground.
    val immersive = model != null && zoom != LifeZoom.YEAR && zoom != LifeZoom.LIFE
    val sky = treeSky(if (replaying) replay.value else model?.sun?.hour ?: 12f)
    val ink = if (immersive) sky.ink else c.textPrimary
    val inkMuted = if (immersive) sky.inkMuted else c.textMuted
    val ground = if (sky.night) Color(0xFF071417) else Color(0xFF4E5B3E)

    Box(Modifier.fillMaxSize().background(if (immersive) sky.bottom else c.background)) {
        if (immersive) {
            val highlight = when (zoom) {
                LifeZoom.DAY -> setOf(today)
                LifeZoom.WEEK -> (0L..6L).map { today.minusDays(it) }.toSet()
                else -> null
            }
            LifeTreeCanvas(model!!, Modifier.fillMaxSize(), highlight, if (replaying) replay.value else null, activity) { hit ->
                val r = ui.reading ?: return@LifeTreeCanvas
                sheet = when (hit) {
                    is TreeHit.Leaf -> Sheet.Part(LifeExplain.leaf(hit.day, ui.states.firstOrNull { it.day == hit.day }, ui.days.firstOrNull { it.day == hit.day }), false)
                    is TreeHit.Branch -> Sheet.Part(LifeExplain.branch(hit.domain, r), false)
                    is TreeHit.Part -> when (hit.part) {
                        TreePart.ROOTS -> Sheet.Part(LifeExplain.roots(r, ui.days, zone), true)
                        TreePart.TRUNK -> Sheet.Part(LifeExplain.trunk(r), true)
                        else -> Sheet.Part(LifeExplain.sky(r, model.sun, zone), false)
                    }
                }
            }
        }
        Column(Modifier.fillMaxSize().padding(top = top)) {
            // Header: title, demo label, Explore, and Settings at the top right (it left the bottom bar).
            Row(Modifier.fillMaxWidth().padding(start = RiyoSpacing.gutter, end = RiyoSpacing.s, top = RiyoSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Life Tree", style = MaterialTheme.typography.headlineSmall, color = ink)
                    ui.demo?.let { d ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.clip(CircleShape).background(c.sandContainer).padding(horizontal = 8.dp, vertical = 2.dp)) {
                                Text("Demo · ${d.label}", style = MaterialTheme.typography.labelMedium, color = if (c.isDark) c.cream else c.brown)
                            }
                            TextButton(onClick = { vm.demo(null) }) { Text("Back to my tree", color = ink) }
                        }
                    }
                }
                RiyoIconButton(RiyoGlyphs.Family, "People in your life") { nav.to(Routes.PEOPLE) }
                RiyoIconButton(RiyoGlyphs.Calendar, "Lio: real-life moments") { nav.to(Routes.LIO) }
                RiyoIconButton(RiyoGlyphs.Insight, "Explore your tree") { sheet = Sheet.Explore }
                RiyoIconButton(RiyoGlyphs.Settings, "Settings") { nav.to(Routes.SETTINGS) }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = RiyoSpacing.gutter, vertical = RiyoSpacing.xs),
                horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
                LifeZoom.entries.forEach { z -> RiyoChip(z.label, zoom == z, onClick = { zoom = z }) }
            }
            Row(Modifier.padding(horizontal = RiyoSpacing.gutter), horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
                model?.season?.let { s ->
                    Box(Modifier.clip(CircleShape).background(Color.White.copy(alpha = if (sky.night && immersive) 0.14f else 0.55f))
                        .clickable { ui.reading?.let { sheet = Sheet.Part(LifeExplain.season(it.state), false) } }.padding(horizontal = 10.dp, vertical = 3.dp)) {
                        Text("${s.label} season", style = MaterialTheme.typography.labelMedium, color = if (sky.night && immersive) ink else Color(0xFF1B2628))
                    }
                }
                if (replaying) Box(Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.25f)).padding(horizontal = 10.dp, vertical = 3.dp)) {
                    Text("${replay.value.toInt().coerceIn(0, 23)}:00", style = MaterialTheme.typography.labelMedium, color = Color.White)
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    model == null -> Text("Your tree is waking up…", style = MaterialTheme.typography.bodyMedium, color = c.textMuted, modifier = Modifier.align(Alignment.Center))
                    zoom == LifeZoom.YEAR -> GrowthRings(ui.states, Modifier.fillMaxSize().padding(horizontal = RiyoSpacing.s).clip(RoundedCornerShape(28.dp)))
                    zoom == LifeZoom.LIFE -> LifePath(ui.birthYear, Modifier.fillMaxSize().padding(horizontal = RiyoSpacing.s).clip(RoundedCornerShape(28.dp)))
                }
            }
            // One sentence, and two quiet actions, over the ground. Nothing else: the tree breathes.
            Column(Modifier.fillMaxWidth()
                .background(if (immersive) androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, ground.copy(alpha = 0.78f), ground.copy(alpha = 0.92f)))
                    else androidx.compose.ui.graphics.Brush.verticalGradient(listOf(c.background, c.background)))
                .padding(horizontal = RiyoSpacing.gutter, vertical = RiyoSpacing.s), horizontalAlignment = Alignment.CenterHorizontally) {
                val sentenceInk = if (immersive) Color(0xFFFDF6EB) else c.textPrimary
                Text(model?.sentence ?: "", style = MaterialTheme.typography.titleMedium, color = sentenceInk, textAlign = TextAlign.Center)
                val note = when {
                    model == null -> null
                    model.stage == com.riyo.app.domain.life.TreeStage.SEED || model.stage == com.riyo.app.domain.life.TreeStage.SAPLING ->
                        "The soft outline is the tree your days can grow. It fills in as Riyo measures them."
                    else -> model.completeness.sentence.takeIf { it.isNotEmpty() && it != model.sentence }
                }
                note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = if (immersive) Color(0xFFE3E9E2) else inkMuted, textAlign = TextAlign.Center) }
                Row(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.m)) {
                    val action = if (immersive) Color(0xFF9FF0DE) else c.teal
                    TextButton(onClick = { sheet = Sheet.Changed }) { Text("See what changed", color = action) }
                    if (todayDay?.hourScreenMin != null && !still) TextButton(onClick = {
                        scope.launch {
                            val now = java.time.LocalTime.now(zone).let { it.hour + it.minute / 60f }
                            replay.snapTo(6f)
                            replay.animateTo(now.coerceAtLeast(7f), tween(20_000, easing = LinearEasing))
                            replay.snapTo(-1f)
                            ui.reading?.let { sheet = Sheet.Replayed(LifeExplain.leaf(today, it.state, todayDay)) }
                        }
                    }) { Text(if (replaying) "Replaying…" else "Replay today", color = action) }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }


    sheet?.let { s ->
        ModalBottomSheet(onDismissRequest = { sheet = null }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = RiyoSpacing.gutter).padding(bottom = RiyoSpacing.xxl)) {
                when (s) {
                    is Sheet.Part -> PartSheet(s.e, if (s.offer) ui.offer else null) { o ->
                        vm.tryOffer(o) { msg -> scope.launch { snackbar.showSnackbar(msg) } }; sheet = null
                    }
                    is Sheet.Replayed -> { Text("What changed today?", style = MaterialTheme.typography.titleLarge, color = c.textPrimary); PartSheet(s.e, null) {} }
                    Sheet.Changed -> ChangedSheet(ui)
                    Sheet.Explore -> ExploreSheet(ui, vm, onClose = { sheet = null }, say = { msg -> scope.launch { snackbar.showSnackbar(msg) } })
                }
            }
        }
    }
}

@Composable
private fun PartSheet(e: PartExplanation, offer: com.riyo.app.ui.LifeExperimentOffer?, onTry: (com.riyo.app.ui.LifeExperimentOffer) -> Unit) {
    val c = RiyoTheme.colors
    Text(e.title, style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
    Spacer(Modifier.height(RiyoSpacing.s))
    e.lines.forEach { Text(it, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary, modifier = Modifier.padding(bottom = 6.dp)) }
    e.guidance?.let {
        Text("General guidance (about people in general, not a judgement of you)", style = MaterialTheme.typography.labelMedium, color = c.textMuted, modifier = Modifier.padding(top = 6.dp))
        Text(it, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
    }
    Spacer(Modifier.height(RiyoSpacing.s))
    Text("Based on: ${e.basis}", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
    Text(e.confidence.label, style = MaterialTheme.typography.labelMedium, color = c.textMuted, modifier = Modifier.padding(top = 4.dp))
    offer?.let { o ->
        Spacer(Modifier.height(RiyoSpacing.m))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.aquaContainer.copy(alpha = 0.6f)).padding(RiyoSpacing.m)) {
            Text("Something you could try (optional)", style = MaterialTheme.typography.labelMedium, color = c.textMuted)
            Text(o.title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            Text(o.hypothesis + " Riyo measures before and after; nothing on your phone changes.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            TextButton(onClick = { onTry(o) }, contentPadding = PaddingValues(0.dp)) { Text("Try for 7 days") }
        }
    }
}

@Composable
private fun ChangedSheet(ui: LifeTreeUi) {
    val c = RiyoTheme.colors
    val r = ui.reading
    Text("What changed", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
    if (r == null || r.patterns.isEmpty()) {
        Text("Nothing has held long enough to call a change yet. A change needs to show on most of a week.", style = MaterialTheme.typography.bodyLarge,
            color = c.textSecondary, modifier = Modifier.padding(top = RiyoSpacing.s))
        return
    }
    r.patterns.sortedByDescending { it.persistence }.forEach { p ->
        val line = buildString {
            append(p.type.title)
            p.domain?.let { append(" · ${it.label}") }
            p.hour?.let { append(" · ${com.riyo.app.domain.behaviour.SrioText.window(it, it + 1)}") }
        }
        Column(Modifier.padding(vertical = 6.dp)) {
            Text(line, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            Text("Seen on ${p.persistence} of the last ${p.of} days · ${p.confidence.label}", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        }
    }
    r.associations.forEach { a ->
        Text("${a.a.title} and ${a.b.title.lowercase()} appeared together on ${a.sharedDays} days. They may be related; this doesn't show that one causes the other.",
            style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
    }
    r.returned?.let { t ->
        Text("Time returned", style = MaterialTheme.typography.titleSmall, color = c.textPrimary, modifier = Modifier.padding(top = RiyoSpacing.s))
        val parts = listOfNotNull(t.toSteps?.let { "about $it min walking" }, t.toFocus?.let { "$it min longer focus" }, t.toEarlierRest?.let { "a rest window $it min earlier" })
        Text("About ${t.minutesPerDay} minutes a day more away from your phone than your usual" +
            (if (parts.isNotEmpty()) ", including ${parts.joinToString(", ")}." else ". It returned to life."), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
    }
}

@Composable
private fun ExploreSheet(ui: LifeTreeUi, vm: LifeTreeViewModel, onClose: () -> Unit, say: (String) -> Unit) {
    val c = RiyoTheme.colors
    val ctx = LocalContext.current
    var confirmClear by remember { mutableStateOf(false) }
    var year by remember(ui.birthYear) { mutableStateOf(ui.birthYear?.toString() ?: "") }
    val stepPermission = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) { vm.setSteps(true); say("Steps will be counted on this phone") } else say("Steps stay off")
    }
    val placePermission = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        val p = if (ok) com.riyo.app.service.PlaceFinder.lastKnown(ctx) else null
        if (p != null) { vm.setPlace(p); say("Your tree now follows your real sun") } else say("Couldn't get a location; the sun stays approximate")
    }

    Text("Your tree", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
    if (ui.recognitions.isNotEmpty()) {
        Section("Blooms (real change that held)")
        ui.recognitions.sortedByDescending { it.level.ordinal.let { o -> if (it.level == RecognitionLevel.INACTIVE) -1 else o } }.forEach { r ->
            Column(Modifier.padding(vertical = 4.dp)) {
                Text("${r.kind.title} · ${r.level.label.lowercase()}", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                if (r.evidence.isNotEmpty()) Text(r.evidence, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
        }
    }
    if (ui.records.isNotEmpty()) {
        Section("Your own records (you against you)")
        ui.records.forEach { rec -> Text("${rec.title}: ${rec.value}", style = MaterialTheme.typography.bodyMedium, color = c.textPrimary, modifier = Modifier.padding(vertical = 2.dp)) }
    }

    Section("What helps your tree see")
    if (!ui.behaviourOn || !ui.usageAccess) Text("Phone-use measurement is off, so the tree only knows your notifications. Turn it on in Srio.",
        style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
    Toggle("Count steps (optional)", "On-device step counter for the Body branch. Counts only while you carry your phone. Stays on this phone.", ui.stepsOn) { on ->
        if (!on) vm.setSteps(false)
        else if (!com.riyo.app.service.StepTracker.available(ctx)) say("This phone has no step counter")
        else if (android.os.Build.VERSION.SDK_INT >= 29 && !com.riyo.app.service.StepTracker.permitted(ctx)) stepPermission.launch(android.Manifest.permission.ACTIVITY_RECOGNITION)
        else vm.setSteps(true)
    }
    Toggle("Use my location for the real sun (optional)", "One rough position (about 10 km), only for sunrise and sunset. Never a trail.", ui.placeKnown) { on ->
        if (!on) vm.setPlace(null) else placePermission.launch(android.Manifest.permission.ACCESS_COARSE_LOCATION)
    }
    Text("Age for the life scale (optional)", style = MaterialTheme.typography.titleSmall, color = c.textPrimary, modifier = Modifier.padding(top = RiyoSpacing.s))
    Text("Only to show where you are on the 100-year path. It never predicts anything.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(year, { year = it.filter(Char::isDigit).take(4) }, label = { Text("Birth year") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.width(160.dp))
        TextButton(onClick = {
            val y = year.toIntOrNull()?.takeIf { it in 1900..LocalDate.now().year }
            vm.setBirthYear(y); say(if (y == null) "Age removed" else "Saved on this phone")
        }) { Text(if (year.isEmpty()) "Remove" else "Save") }
    }

    Section("See other weeks (demo, not your data)")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        DemoWeeks.Kind.entries.forEach { k -> RiyoChip(k.label, ui.demo == k, onClick = { vm.demo(k); onClose() }) }
    }

    Section("What Life Tree uses")
    listOf(
        "Android's usage records: when the screen was on, which apps (by category) and for how long, switches and checks.",
        "Your estimated rest window: the longest overnight stretch without phone use. It is not a sleep measurement.",
        "Notification counts (how many came, how many Riyo held). Never their text.",
        "Steps and a rough location only if you turned them on above.",
        "Everything stays on this phone. Nothing is sent anywhere.",
        "Life Tree is a reflection of patterns, not a medical tool. It doesn't diagnose or predict anything about your health or life.",
    ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(vertical = 2.dp)) }
    TextButton(onClick = { confirmClear = true }, contentPadding = PaddingValues(0.dp)) { Text("Clear Life Tree history", color = c.attention) }

    if (confirmClear) AlertDialog(onDismissRequest = { confirmClear = false },
        title = { Text("Clear Life Tree history?") },
        text = { Text("Your tree goes back to a seed. Your notifications and Srio's measurements are not affected.") },
        confirmButton = { TextButton(onClick = { confirmClear = false; vm.clearLifeHistory { say("Life Tree history cleared") }; onClose() }) { Text("Clear") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } })
}

@Composable
private fun Section(t: String) {
    Text(t, style = MaterialTheme.typography.labelLarge, color = RiyoTheme.colors.textMuted, modifier = Modifier.padding(top = RiyoSpacing.l, bottom = 4.dp))
}

@Composable
private fun Toggle(title: String, detail: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
        Switch(on, onCheckedChange = onChange)
    }
}

/**
 * GROWTH RINGS (Year): one ring per week Riyo measured, oldest at the centre. Width = how steady the
 * week was (trunk); grain = fragmented days in it; colour = the season then. A private biography.
 */
@Composable
fun GrowthRings(states: List<LifeState>, modifier: Modifier = Modifier) {
    val c = RiyoTheme.colors
    val weeks = states.groupBy { it.day.get(IsoFields.WEEK_BASED_YEAR) * 100 + it.day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) }.toSortedMap().values.toList()
    Column(modifier.background(if (c.isDark) Color(0xFF1E1A14) else Color(0xFFF1E3CC)), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.weight(1f).fillMaxWidth().semantics { contentDescription = "Growth rings: ${weeks.size} weeks measured." }) {
            val center = Offset(size.width / 2, size.height / 2)
            var r = 6f
            weeks.forEachIndexed { i, wk ->
                val steady = wk.mapNotNull { it.trunk }.takeIf { it.isNotEmpty() }?.average()?.toFloat() ?: 0.5f
                val width = 4f + 10f * steady
                val grain = wk.count { it.leaf == com.riyo.app.domain.life.LeafType.FRAGMENTED }
                val season = wk.lastOrNull()?.season
                val ring = when (season) {
                    com.riyo.app.domain.life.Season.SPRING -> Color(0xFF9CC48A); com.riyo.app.domain.life.Season.SUMMER -> Color(0xFFC9A46A)
                    com.riyo.app.domain.life.Season.AUTUMN -> Color(0xFFB9784A); com.riyo.app.domain.life.Season.WINTER -> Color(0xFF9FB3B0)
                    null -> Color(0xFFB8956A)
                }
                r += width
                drawCircle(ring.copy(alpha = 0.55f + 0.04f * (i % 3)), radius = r, center = center, style = Stroke(width))
                repeat(grain * 3) { k ->
                    val a = (k * 47 + i * 13) % 360 * Math.PI / 180
                    drawCircle(Color(0xFF6B5742).copy(alpha = 0.5f), radius = 1.6f, center = Offset(center.x + (r * kotlin.math.cos(a)).toFloat(), center.y + (r * kotlin.math.sin(a)).toFloat()))
                }
                if (r > size.minDimension / 2 - 8) return@Canvas
            }
        }
        Text(if (weeks.isEmpty()) "Rings appear as weeks are measured." else "${weeks.size} rings: one for each week Riyo has measured. Wider rings were steadier weeks.",
            style = MaterialTheme.typography.bodySmall, color = c.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.padding(12.dp))
    }
}

/**
 * THE LIFE SCALE (Life): 100 small rings along a path: the scale of a human life. Not a prediction,
 * never a countdown. With an optional birth year, the years so far are softly filled and this year glows.
 */
@Composable
fun LifePath(birthYear: Int?, modifier: Modifier = Modifier) {
    val c = RiyoTheme.colors
    val age = birthYear?.let { (LocalDate.now().year - it).coerceIn(0, 100) }
    Column(modifier.background(if (c.isDark) Color(0xFF13292A) else Color(0xFFEAF2EE)), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.weight(1f).fillMaxWidth().semantics { contentDescription = "The scale of a human life, as a path of 100 rings." }) {
            val cols = 10
            val cell = minOf(size.width / (cols + 1), size.height / 11f)
            for (i in 0 until 100) {
                val row = i / cols
                val col = if (row % 2 == 0) i % cols else cols - 1 - i % cols          // a winding path
                val center = Offset((col + 1) * cell, (row + 0.8f) * cell)
                val lived = age != null && i < age
                val now = age != null && i == age
                if (now) drawCircle(Color(0xFFF5A451).copy(alpha = 0.3f), radius = cell * 0.45f, center = center)
                drawCircle(if (lived) Color(0xFF6FB58A).copy(alpha = 0.55f) else (if (c.isDark) Color(0xFF3E5657) else Color(0xFFCFC6B8)),
                    radius = cell * 0.22f, center = center, style = if (lived || now) androidx.compose.ui.graphics.drawscope.Fill else Stroke(2f))
            }
        }
        Text("A hundred years: the scale of a human life. This isn't a prediction or a countdown; it's a way to see time." +
            if (age == null) " Add your birth year in Explore if you'd like to see where you are." else "",
            style = MaterialTheme.typography.bodySmall, color = c.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.padding(12.dp))
    }
}

