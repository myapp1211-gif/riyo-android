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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.life.Crystal
import com.riyo.app.domain.life.DayPhase
import com.riyo.app.domain.life.LeafCluster
import com.riyo.app.domain.life.LeafState
import com.riyo.app.domain.life.TrioScenes
import androidx.compose.ui.text.font.FontWeight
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
    data class Moment(val crystal: Crystal) : Sheet()
    data class Period(val cluster: LeafCluster) : Sheet()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrioScreen(nav: Nav) {
    val vm: TrioViewModel = viewModel(factory = RiyoViewModels.Factory)
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = RiyoTheme.colors
    val zone = java.time.ZoneId.systemDefault()
    var zoom by rememberSaveable { mutableStateOf(LifeZoom.MONTH) }
    var explain by rememberSaveable { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    val snackbar = rememberSnackbar()
    val scope = rememberCoroutineScope()
    val replay = remember { Animatable(-1f) }
    val still = reducedMotion()
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    LifecycleResumeEffect(Unit) { vm.refresh(); onPauseOrDispose { } }

    val today = LocalDate.now(zone)
    val replaying = replay.value >= 0f
    val todayDay = ui.days.lastOrNull { it.day == today }

    // The range's scene, moments and words: all from real data, recomputed only when they change.
    val lights = remember(zoom, ui.memories, ui.candidates, ui.moments, today) { TrioView.lights(zoom, today, zone, ui.memories, ui.candidates, ui.moments) }
    val scene = remember(zoom, ui.reading, ui.states, ui.days, lights, ui.events, today) {
        TrioScenes.of(zoom, today, zone, ui.reading, ui.states, ui.days, lights, ui.events)
    }
    val insight = remember(zoom, ui.reading, ui.states, ui.days, lights, today) { TrioView.insight(zoom, ui.reading, ui.states, ui.days, lights, today) }
    val nowHour = java.time.LocalTime.now(zone).let { it.hour + it.minute / 60f }
    val todayMoments = remember(ui.days, ui.memories, ui.candidates, ui.moments, today) {
        TrioView.replay(todayDay, TrioView.lights(LifeZoom.DAY, today, zone, ui.memories, ui.candidates, ui.moments), zone, nowHour)
    }
    val nowMoment = if (replaying) todayMoments.lastOrNull { replay.value >= it.start && replay.value < it.end.coerceAtLeast(it.start + 1f) } else null
    val seed = remember(ui.model) { ui.model?.seed ?: 20261001L }

    Box(Modifier.fillMaxSize().background(Night.deep)) {
        LivingTree(scene, seed, Modifier.fillMaxSize(), if (replaying) replay.value else null) { hit ->
            val r = ui.reading
            sheet = when (hit) {
                is TrioHit.Moment -> Sheet.Moment(hit.crystal)
                is TrioHit.Cluster -> if (hit.cluster.from == hit.cluster.to)
                    Sheet.Part(LifeExplain.leaf(hit.cluster.from, ui.states.firstOrNull { it.day == hit.cluster.from }, ui.days.firstOrNull { it.day == hit.cluster.from }), false)
                    else Sheet.Period(hit.cluster)
                TrioHit.Pond -> r?.let { Sheet.Part(LifeExplain.roots(it, ui.days, zone), true) }
                is TrioHit.Part -> r?.let {
                    when (hit.part) {
                        TreePart.ROOTS -> Sheet.Part(LifeExplain.roots(it, ui.days, zone), true)
                        TreePart.TRUNK -> Sheet.Part(LifeExplain.trunk(it), true)
                        else -> ui.model?.let { m -> Sheet.Part(LifeExplain.sky(it, m.sun, zone), false) }
                    }
                }
            }
        }
        Column(Modifier.fillMaxSize().padding(top = top)) {
            // Title and three quiet controls: Settings, How Trio works, Explore.
            Row(Modifier.fillMaxWidth().padding(start = RiyoSpacing.gutter + 4.dp, end = RiyoSpacing.gutter, top = RiyoSpacing.s), verticalAlignment = Alignment.CenterVertically) {
                Text("Trio", style = MaterialTheme.typography.headlineMedium, color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                NightButton(RiyoGlyphs.Settings, "Settings") { nav.to(Routes.SETTINGS) }
                Spacer(Modifier.width(10.dp))
                NightButton(RiyoGlyphs.Insight, if (explain) "Close how Trio works" else "How Trio works", selected = explain) { explain = !explain }
                Spacer(Modifier.width(10.dp))
                NightButton(RiyoGlyphs.Filter, "Explore your tree") { sheet = Sheet.Explore }
            }
            // A labelled sample is never mistaken for your own tree.
            ui.demo?.let { d ->
                Row(Modifier.padding(horizontal = RiyoSpacing.gutter + 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Demo · ${d.label}", style = MaterialTheme.typography.labelMedium, color = Night.gold, maxLines = 1)
                    TextButton(onClick = { vm.demo(null) }) { Text("Back to my tree", color = Night.teal, maxLines = 1) }
                }
            }
            // Day · Week · Month · Year · Life: one row, the selected one lit.
            Row(Modifier.fillMaxWidth().padding(horizontal = RiyoSpacing.gutter, vertical = RiyoSpacing.s), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LifeZoom.entries.forEach { z -> PeriodPill(z.label, zoom == z, Modifier.weight(if (z == LifeZoom.MONTH || zoom == z) 1.3f else 1f)) { zoom = z } }
            }
            if (replaying) Box(Modifier.padding(horizontal = RiyoSpacing.gutter).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)).padding(horizontal = 10.dp, vertical = 3.dp)) {
                val h = replay.value.toInt().coerceIn(0, 23)
                Text(com.riyo.app.domain.behaviour.SrioText.hour(h) + (nowMoment?.let { " · ${it.label} · ${it.provenance.label.lowercase()}" } ?: ""),
                    style = MaterialTheme.typography.labelMedium, color = Color.White)
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (explain) HowTrioWorks(zoom, Modifier.fillMaxSize()) { explain = false }
            }
            // What Riyo observed for this range, then two light actions.
            Column(Modifier.fillMaxWidth()
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Night.deep.copy(alpha = 0.82f), Night.deep.copy(alpha = 0.96f))))
                .padding(horizontal = RiyoSpacing.gutter, vertical = RiyoSpacing.s), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(insight.title, style = MaterialTheme.typography.titleLarge, color = Color.White, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                insight.detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFC9D3E0), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp)) }
                // Thin picture because an access is off: say so, and point to the one place to change it.
                if (insight.reviewAccess && ui.demo == null) TextButton(onClick = { nav.to(Routes.ACCESS) }) { Text("Review Riyo access", color = Night.teal) }
                Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { sheet = Sheet.Changed }) { Text("See what changed  →", color = Night.teal, style = MaterialTheme.typography.titleSmall) }
                    Box(Modifier.width(1.dp).height(22.dp).background(Night.teal.copy(alpha = 0.35f)))
                    TextButton(onClick = {
                        if (still || todayDay?.hourScreenMin == null) { sheet = Sheet.Replayed; return@TextButton }
                        scope.launch {
                            replay.snapTo(5f)
                            replay.animateTo(nowHour.coerceAtLeast(7f), tween(18_000, easing = LinearEasing))
                            replay.snapTo(-1f)
                            sheet = Sheet.Replayed
                        }
                    }, enabled = !replaying) { Text(if (replaying) "Replaying…" else "Replay today  →", color = Night.teal, style = MaterialTheme.typography.titleSmall) }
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
                    is Sheet.Moment -> MomentSheet(s.crystal)
                    is Sheet.Period -> PeriodSheet(s.cluster)
                    Sheet.Explore -> ExploreSheet(ui, vm, onClose = { sheet = null }, say = { msg -> scope.launch { snackbar.showSnackbar(msg) } },
                        onReviewAccess = { sheet = null; nav.to(Routes.ACCESS) }, onPeople = { sheet = null; nav.to(Routes.PEOPLE) })
                }
            }
        }
    }
}

private fun com.riyo.app.domain.life.LifeDay.leaf(states: List<LifeState>) = states.lastOrNull { it.day == day }?.leaf

/** A control in the night sky: small dark glass, a thin teal edge. Never a toolbar. */
@Composable
private fun NightButton(glyph: com.riyo.app.ui.design.RiyoGlyph, description: String, selected: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick, role = androidx.compose.ui.semantics.Role.Button)
        .semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0xFF0B1A2A).copy(alpha = if (selected) 0.95f else 0.72f))
            .border(1.dp, Night.teal.copy(alpha = if (selected) 0.9f else 0.45f), CircleShape), contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(glyph.vector, null, tint = Color.White.copy(alpha = 0.92f), modifier = Modifier.size(19.dp))
        }
    }
}

/** One period pill. Selected: deep teal, a lit edge and a check. */
@Composable
private fun PeriodPill(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.height(40.dp).clip(CircleShape)
        .background(if (selected) Color(0xFF0E3A3C) else Color(0xFF0D1C2A).copy(alpha = 0.78f))
        .border(if (selected) 1.5.dp else 0.dp, if (selected) Night.teal else Color.Transparent, CircleShape)
        .clickable(onClick = onClick, role = androidx.compose.ui.semantics.Role.Tab)
        .semantics { contentDescription = label + if (selected) ", selected" else "" }, contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selected) { Text("✓", color = Color.White, style = MaterialTheme.typography.labelLarge); Spacer(Modifier.width(4.dp)) }
            Text(label, color = if (selected) Color.White else Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

/**
 * HOW TRIO WORKS — the reference's eight explanations, only when asked (the lightbulb). The normal
 * screen stays clean. Descriptive words: no state is a grade, and nothing here is a score.
 */
@Composable
private fun HowTrioWorks(zoom: LifeZoom, modifier: Modifier, onClose: () -> Unit) {
    val unit = when (zoom) { LifeZoom.YEAR -> "week"; LifeZoom.LIFE -> "month"; else -> "day" }
    val period = when (zoom) { LifeZoom.DAY -> "day"; LifeZoom.WEEK -> "week"; LifeZoom.MONTH -> "month"; LifeZoom.YEAR -> "year"; LifeZoom.LIFE -> "life so far" }
    val left = listOf(
        Callout("Leaf clusters = ${unit.replaceFirstChar(Char::uppercase)}s", "Each small cluster of leaves represents a $unit.", Night.teal),
        Callout("Color = Day state", null, Night.gold, legend = true),
        Callout("Tree = Your $period", "It grows as you live your days and fills in as Riyo measures them.", Night.teal),
        Callout("Roots = Your consistency", "Built from your daily rhythm, focus, and mindful behaviour over time.", Night.cyan),
    )
    val right = listOf(
        Callout("Today's leaves", "Today's growth is brighter so you can easily spot it.", Night.gold),
        Callout("Different leaf sizes", "Bigger leaves mean richer, more balanced days. Smaller leaves mean lighter days. Both are valid.", Night.teal),
        Callout("Crystals = Key moments", "Important events of the $period appear as glowing crystals (e.g., deliveries, travel, achievements or meaningful moments).", Night.magenta),
        Callout("Pond = Your rest", "A calm environment grows when you take rest and maintain balance.", Night.cyan),
    )
    Box(modifier.background(Color.Black.copy(alpha = 0.25f)).clickable(onClick = onClose).padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) { left.forEach { CalloutCard(it) } }
            Spacer(Modifier.width(72.dp))
            Column(Modifier.weight(1f).padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) { right.forEach { CalloutCard(it) } }
        }
    }
}

private class Callout(val title: String, val body: String?, val accent: Color, val legend: Boolean = false)

@Composable
private fun CalloutCard(c: Callout) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF0A1726).copy(alpha = 0.86f))
        .border(1.dp, Night.teal.copy(alpha = 0.45f), RoundedCornerShape(14.dp)).padding(horizontal = 9.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(c.accent))
            Spacer(Modifier.width(6.dp))
            Text(c.title, style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.5.sp, lineHeight = 15.sp), color = Color.White, fontWeight = FontWeight.SemiBold)
        }
        c.body?.let { Text(it, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, lineHeight = 14.sp), color = Color(0xFFD5DEE8), modifier = Modifier.padding(top = 3.dp)) }
        if (c.legend) LeafState.entries.forEach { s ->
            Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(leafColor(s)))
                Spacer(Modifier.width(8.dp))
                Text(s.label, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp), color = Color(0xFFD5DEE8))
            }
        }
    }
}

@Composable
private fun ProvenanceTag(p: Provenance) {
    val c = RiyoTheme.colors
    Text("${p.label} · ${p.meaning}", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
}

@Composable
private fun MomentSheet(m: Crystal) {
    val c = RiyoTheme.colors
    Text("A key moment", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
    Spacer(Modifier.height(RiyoSpacing.xs))
    Text(m.label, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
    Text("${m.day.dayOfMonth} ${m.day.month.name.lowercase().replaceFirstChar(Char::uppercase)}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
    Spacer(Modifier.height(RiyoSpacing.s))
    ProvenanceTag(m.provenance)
    Text(when (m.provenance) {
        Provenance.CONFIRMED -> "It glows on your tree because you kept it."
        Provenance.OBSERVED -> "A real-world event Riyo saw finish in your notifications. Shown as context, never as a memory."
        Provenance.INFERRED -> "Only an outline: Riyo wonders about this one. Answer it in Lio, or let it pass."
    }, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun PeriodSheet(cl: LeafCluster) {
    val c = RiyoTheme.colors
    val fmt = java.time.format.DateTimeFormatter.ofPattern("d MMM")
    Text("${cl.from.format(fmt)} – ${cl.to.format(fmt)}", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
    Spacer(Modifier.height(RiyoSpacing.xs))
    Text(cl.state.label, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
    Text(cl.state.meaning, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
    cl.domain?.let { Text("Grew mostly from ${it.label.lowercase()}.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp)) }
    Spacer(Modifier.height(RiyoSpacing.s))
    ProvenanceTag(Provenance.OBSERVED)
    Text("A description of the period, not a grade: no colour is better than another.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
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
private fun ExploreSheet(ui: TrioUi, vm: TrioViewModel, onClose: () -> Unit, say: (String) -> Unit, onReviewAccess: () -> Unit, onPeople: () -> Unit) {
    val c = RiyoTheme.colors
    val ctx = LocalContext.current
    var confirmClear by remember { mutableStateOf(false) }
    var year by remember(ui.birthYear) { mutableStateOf(ui.birthYear?.toString() ?: "") }

    Text("Your tree", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
    TextButton(onClick = onPeople, contentPadding = PaddingValues(0.dp)) { Text("People in your life") }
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

