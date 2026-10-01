package com.riyo.app.ui.life

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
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
import com.riyo.app.domain.life.DayPhase
import com.riyo.app.domain.life.DemoWeeks
import com.riyo.app.domain.life.LifeLight
import com.riyo.app.domain.life.LifeZoom
import com.riyo.app.domain.life.Provenance
import com.riyo.app.domain.life.ReplayMoment
import com.riyo.app.domain.life.TrioView
import com.riyo.app.domain.life.LifeExplain
import com.riyo.app.domain.life.LifeState
import com.riyo.app.domain.life.PartExplanation
import com.riyo.app.domain.life.RecognitionLevel
import com.riyo.app.domain.life.TreePart
import com.riyo.app.ui.TrioUi
import com.riyo.app.ui.TrioViewModel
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
 * TRIO — the visual soul of Riyo. The tree is the hero; below it what Riyo observed for the range
 * (Day / Week / Month / Year / Life) and two quiet actions. Moments you kept glow on their branches;
 * the tree's mood moves it, never grades it. Trio never asks for a permission: when it lacks access it
 * says so and points to Riyo access. The empty space is intentional: the tree breathes.
 */

private sealed class Sheet {
    data class Part(val e: PartExplanation, val offer: Boolean) : Sheet()
    object Explore : Sheet()
    object Changed : Sheet()
    object Replayed : Sheet()
    data class Moment(val light: LifeLight) : Sheet()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrioScreen(nav: Nav) {
    val vm: TrioViewModel = viewModel(factory = RiyoViewModels.Factory)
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

    // What this range shows: the tree's mood, the real moments in it, and the words under it.
    val mood = remember(ui.reading) { TrioView.mood(ui.reading) }
    val lights = remember(zoom, ui.memories, ui.candidates, ui.moments, today) {
        TrioView.lights(zoom, today, zone, ui.memories, ui.candidates, ui.moments)
    }
    val insight = remember(zoom, ui.reading, ui.states, ui.days, lights, today) { TrioView.insight(zoom, ui.reading, ui.states, ui.days, lights, today) }
    val nowHour = java.time.LocalTime.now(zone).let { it.hour + it.minute / 60f }
    val todayMoments = remember(ui.days, ui.memories, ui.candidates, ui.moments, today) {
        TrioView.replay(todayDay, TrioView.lights(LifeZoom.DAY, today, zone, ui.memories, ui.candidates, ui.moments), zone, nowHour)
    }
    val nowMoment = if (replaying) todayMoments.lastOrNull { replay.value >= it.start && replay.value < it.end.coerceAtLeast(it.start + 1f) } else null

    // The page is a place: the tree's world fills the screen; words float over its sky and ground.
    val immersive = model != null && zoom != LifeZoom.YEAR && zoom != LifeZoom.LIFE
    val sky = treeSky(if (replaying) replay.value else model?.sun?.hour ?: 12f)
    val ink = if (immersive) sky.ink else c.textPrimary
    val ground = if (sky.night) Color(0xFF071417) else Color(0xFF4E5B3E)

    Box(Modifier.fillMaxSize().background(if (immersive) sky.bottom else c.background)) {
        if (immersive) {
            val highlight = when (zoom) {
                LifeZoom.DAY -> setOf(today)
                LifeZoom.WEEK -> (0L..6L).map { today.minusDays(it) }.toSet()
                else -> null
            }
            LifeTreeCanvas(model!!, Modifier.fillMaxSize(), highlight, if (replaying) replay.value else null, activity, mood, lights) { hit ->
                if (hit is TreeHit.Light) { sheet = Sheet.Moment(hit.light); return@LifeTreeCanvas }
                val r = ui.reading ?: return@LifeTreeCanvas
                sheet = when (hit) {
                    is TreeHit.Leaf -> Sheet.Part(LifeExplain.leaf(hit.day, ui.states.firstOrNull { it.day == hit.day }, ui.days.firstOrNull { it.day == hit.day }), false)
                    is TreeHit.Branch -> Sheet.Part(LifeExplain.branch(hit.domain, r), false)
                    is TreeHit.Part -> when (hit.part) {
                        TreePart.ROOTS -> Sheet.Part(LifeExplain.roots(r, ui.days, zone), true)
                        TreePart.TRUNK -> Sheet.Part(LifeExplain.trunk(r), true)
                        else -> Sheet.Part(LifeExplain.sky(r, model.sun, zone), false)
                    }
                    is TreeHit.Light -> null
                }
            }
        }
        Column(Modifier.fillMaxSize().padding(top = top)) {
            // Header: the title, and three quiet controls that belong to the sky rather than a toolbar.
            Row(Modifier.fillMaxWidth().padding(start = RiyoSpacing.gutter, end = RiyoSpacing.s, top = RiyoSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Trio", style = MaterialTheme.typography.headlineSmall, color = ink)
                    ui.demo?.let { d ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.clip(CircleShape).background(c.sandContainer).padding(horizontal = 8.dp, vertical = 2.dp)) {
                                Text("Demo · ${d.label}", style = MaterialTheme.typography.labelMedium, color = if (c.isDark) c.cream else c.brown)
                            }
                            TextButton(onClick = { vm.demo(null) }) { Text("Back to my tree", color = ink) }
                        }
                    }
                }
                SkyButton(RiyoGlyphs.Family, "People in your life", ink, immersive) { nav.to(Routes.PEOPLE) }
                SkyButton(RiyoGlyphs.Insight, "Explore your tree", ink, immersive) { sheet = Sheet.Explore }
                SkyButton(RiyoGlyphs.Settings, "Settings", ink, immersive) { nav.to(Routes.SETTINGS) }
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
                if (replaying) Box(Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.28f)).padding(horizontal = 10.dp, vertical = 3.dp)) {
                    val h = replay.value.toInt().coerceIn(0, 23)
                    Text("${com.riyo.app.domain.behaviour.SrioText.hour(h)}" + (nowMoment?.let { " · ${it.label} · ${it.provenance.label.lowercase()}" } ?: ""),
                        style = MaterialTheme.typography.labelMedium, color = Color.White)
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    model == null -> Text("Your tree is waking up…", style = MaterialTheme.typography.bodyMedium, color = c.textMuted, modifier = Modifier.align(Alignment.Center))
                    zoom == LifeZoom.YEAR -> GrowthRings(ui.states, Modifier.fillMaxSize().padding(horizontal = RiyoSpacing.s).clip(RoundedCornerShape(28.dp)))
                    zoom == LifeZoom.LIFE -> LifePath(ui.birthYear, Modifier.fillMaxSize().padding(horizontal = RiyoSpacing.s).clip(RoundedCornerShape(28.dp)))
                }
            }
            // The words under the tree: what Riyo observed for this range, then two quiet actions.
            Column(Modifier.fillMaxWidth()
                .background(if (immersive) androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, ground.copy(alpha = 0.78f), ground.copy(alpha = 0.92f)))
                    else androidx.compose.ui.graphics.Brush.verticalGradient(listOf(c.background, c.background)))
                .padding(horizontal = RiyoSpacing.gutter, vertical = RiyoSpacing.s), horizontalAlignment = Alignment.CenterHorizontally) {
                val sentenceInk = if (immersive) Color(0xFFFDF6EB) else c.textPrimary
                val action = if (immersive) Color(0xFF9FF0DE) else c.teal
                if (model != null) {
                    Text(insight.title, style = MaterialTheme.typography.titleMedium, color = sentenceInk, textAlign = TextAlign.Center)
                    insight.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = if (immersive) Color(0xFFE3E9E2) else c.textMuted, textAlign = TextAlign.Center) }
                    // Thin picture because an access is off: say so, and point to the one place to change it.
                    if (insight.reviewAccess && ui.demo == null) TextButton(onClick = { nav.to(Routes.ACCESS) }) { Text("Review Riyo access", color = action) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.m)) {
                    TextButton(onClick = { sheet = Sheet.Changed }) { Text("See what changed", color = action) }
                    TextButton(onClick = {
                        if (still || todayDay?.hourScreenMin == null) { sheet = Sheet.Replayed; return@TextButton }
                        scope.launch {
                            replay.snapTo(5f)
                            replay.animateTo(nowHour.coerceAtLeast(7f), tween(18_000, easing = LinearEasing))
                            replay.snapTo(-1f)
                            sheet = Sheet.Replayed
                        }
                    }, enabled = !replaying) { Text(if (replaying) "Replaying…" else "Replay today", color = action) }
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
                    Sheet.Replayed -> ReplaySheet(todayMoments, todayDay?.leaf(ui.states))
                    Sheet.Changed -> ChangedSheet(ui)
                    is Sheet.Moment -> MomentSheet(s.light)
                    Sheet.Explore -> ExploreSheet(ui, vm, onClose = { sheet = null }, say = { msg -> scope.launch { snackbar.showSnackbar(msg) } },
                        onReviewAccess = { sheet = null; nav.to(Routes.ACCESS) })
                }
            }
        }
    }
}

private fun com.riyo.app.domain.life.LifeDay.leaf(states: List<LifeState>) = states.lastOrNull { it.day == day }?.leaf

/** A control that sits in the sky: small, translucent, no border. Not a toolbar. */
@Composable
private fun SkyButton(glyph: com.riyo.app.ui.design.RiyoGlyph, description: String, ink: Color, immersive: Boolean, onClick: () -> Unit) {
    if (!immersive) { RiyoIconButton(glyph, description, onClick = onClick); return }
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick, role = androidx.compose.ui.semantics.Role.Button)
        .semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.10f)), contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(glyph.vector, null, tint = ink.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun ProvenanceTag(p: Provenance) {
    val c = RiyoTheme.colors
    Text("${p.label} · ${p.meaning}", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
}

@Composable
private fun MomentSheet(l: LifeLight) {
    val c = RiyoTheme.colors
    Text(l.kind.label, style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
    Spacer(Modifier.height(RiyoSpacing.xs))
    Text(l.label, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
    Text("${l.day.dayOfMonth} ${l.day.month.name.lowercase().replaceFirstChar(Char::uppercase)}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
    Spacer(Modifier.height(RiyoSpacing.s))
    ProvenanceTag(l.provenance)
    Text(if (l.provenance == Provenance.CONFIRMED) "It glows on its branch because you kept it."
        else "A hollow light: Riyo only wonders about this one. Answer it in Lio, or let it pass.",
        style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun ReplaySheet(moments: List<ReplayMoment>, leaf: com.riyo.app.domain.life.LeafType?) {
    val c = RiyoTheme.colors
    Text("Today, as Riyo saw it", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
    leaf?.let { Text("${it.label} so far.", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary) }
    if (moments.isEmpty()) {
        Text("Riyo doesn't have enough of today yet to replay it. Phone use from Srio, and moments you keep in Lio, fill this in.",
            style = MaterialTheme.typography.bodyLarge, color = c.textSecondary, modifier = Modifier.padding(top = RiyoSpacing.s))
        return
    }
    // In time order, under Night / Morning / Afternoon / Evening / Night (early and late nights stay apart).
    moments.sortedBy { it.start }.fold(emptyList<Pair<DayPhase, MutableList<ReplayMoment>>>()) { acc, m ->
        if (acc.lastOrNull()?.first == m.phase) { acc.last().second += m; acc } else acc + (m.phase to mutableListOf(m))
    }.forEach { (phase, list) ->
            Text(phase.label, style = MaterialTheme.typography.labelLarge, color = c.textMuted, modifier = Modifier.padding(top = RiyoSpacing.s, bottom = 2.dp))
            list.forEach { m ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    val dot = when (m.provenance) { Provenance.CONFIRMED -> c.teal; Provenance.OBSERVED -> c.textSecondary; Provenance.INFERRED -> c.textMuted }
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (m.provenance == Provenance.INFERRED) Color.Transparent else dot)
                        .then(if (m.provenance == Provenance.INFERRED) Modifier.border(1.dp, dot, CircleShape) else Modifier))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.label, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                        Text("${hourText(m.start)}–${hourText(m.end)} · ${m.provenance.label.lowercase()}", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                    }
                }
            }
        }
    Spacer(Modifier.height(RiyoSpacing.s))
    Text("Observed: measured on this phone. Inferred: Riyo's estimate. Confirmed: you told Riyo. Nothing in between is filled in.",
        style = MaterialTheme.typography.bodySmall, color = c.textMuted)
}

private fun hourText(h: Float): String {
    val hh = h.toInt().coerceIn(0, 24); val mm = ((h - hh) * 60).toInt().coerceIn(0, 59)
    val x = hh % 24
    return "${if (x % 12 == 0) 12 else x % 12}:${mm.toString().padStart(2, '0')} ${if (x < 12) "AM" else "PM"}"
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

/** WHAT changed, WHEN, WHY it stands out, and the EVIDENCE. Never invented to make the screen interesting. */
@Composable
private fun ChangedSheet(ui: TrioUi) {
    val c = RiyoTheme.colors
    val r = ui.reading
    val notes = TrioView.changes(r)
    Text("What changed", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
    if (notes.isEmpty()) {
        Text("Nothing significant changed in your recent rhythm.", style = MaterialTheme.typography.bodyLarge,
            color = c.textPrimary, modifier = Modifier.padding(top = RiyoSpacing.s))
        Text("A change needs to show on most days of a week before Riyo calls it one.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        return
    }
    notes.forEach { n ->
        Column(Modifier.padding(vertical = 8.dp)) {
            Text(n.what, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            Text("When · ${n.whenText}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            Text("Why it stands out · ${n.why}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            Text("Evidence · ${n.evidence}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            ProvenanceTag(n.provenance)
        }
    }
    r?.associations?.forEach { a ->
        Text("${a.a.title} and ${a.b.title.lowercase()} appeared together on ${a.sharedDays} days. They may be related; this doesn't show that one causes the other.",
            style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
    }
    r?.returned?.let { t ->
        Text("Time returned", style = MaterialTheme.typography.titleSmall, color = c.textPrimary, modifier = Modifier.padding(top = RiyoSpacing.s))
        val parts = listOfNotNull(t.toSteps?.let { "about $it min walking" }, t.toFocus?.let { "$it min longer focus" }, t.toEarlierRest?.let { "a rest window $it min earlier" })
        Text("About ${t.minutesPerDay} minutes a day more away from your phone than your usual" +
            (if (parts.isNotEmpty()) ", including ${parts.joinToString(", ")}." else ". It returned to life."), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
    }
}

@Composable
private fun ExploreSheet(ui: TrioUi, vm: TrioViewModel, onClose: () -> Unit, say: (String) -> Unit, onReviewAccess: () -> Unit) {
    val c = RiyoTheme.colors
    val ctx = LocalContext.current
    var confirmClear by remember { mutableStateOf(false) }
    var year by remember(ui.birthYear) { mutableStateOf(ui.birthYear?.toString() ?: "") }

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
    // Trio never asks for a permission itself: without access, a switch points to Riyo access.
    Toggle("Count steps (optional)", "On-device step counter for the Body branch. Counts only while you carry your phone. Stays on this phone.", ui.stepsOn) { on ->
        when {
            !on -> vm.setSteps(false)
            !com.riyo.app.service.StepTracker.available(ctx) -> say("This phone has no step counter")
            !com.riyo.app.service.StepTracker.permitted(ctx) -> onReviewAccess()
            else -> vm.setSteps(true)
        }
    }
    Toggle("Use my location for the real sun (optional)", "One rough position (about 10 km), only for sunrise and sunset. Never a trail.", ui.placeKnown) { on ->
        when {
            !on -> vm.setPlace(null)
            !com.riyo.app.service.PlaceFinder.permitted(ctx) -> onReviewAccess()
            else -> com.riyo.app.service.PlaceFinder.lastKnown(ctx)?.let { vm.setPlace(it); say("Your tree now follows your real sun") }
                ?: say("Couldn't get a location; the sun stays approximate")
        }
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

    Section("What Trio uses")
    listOf(
        "Android's usage records: when the screen was on, which apps (by category) and for how long, switches and checks.",
        "Your estimated rest window: the longest overnight stretch without phone use. It is not a sleep measurement.",
        "Notification counts (how many came, how many Riyo held). Never their text.",
        "Moments you kept in Lio and dates you saved in People: they glow on the tree. Lio's open questions show as hollow lights.",
        "Steps and a rough location only if you turned them on.",
        "Everything stays on this phone. Nothing is sent anywhere.",
        "Trio is a reflection of patterns, not a medical tool. It doesn't diagnose or predict anything about your health or life, and it never rates you.",
    ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(vertical = 2.dp)) }
    TextButton(onClick = onReviewAccess, contentPadding = PaddingValues(0.dp)) { Text("Review Riyo access") }
    TextButton(onClick = { confirmClear = true }, contentPadding = PaddingValues(0.dp)) { Text("Clear Trio history", color = c.attention) }

    if (confirmClear) AlertDialog(onDismissRequest = { confirmClear = false },
        title = { Text("Clear Trio history?") },
        text = { Text("Your tree goes back to a seed. Your notifications and Srio's measurements are not affected.") },
        confirmButton = { TextButton(onClick = { confirmClear = false; vm.clearLifeHistory { say("Trio history cleared") }; onClose() }) { Text("Clear") } },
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

