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
import androidx.compose.ui.semantics.heading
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
    data class Moment(val crystal: Crystal) : Sheet()
    data class Period(val cluster: LeafCluster) : Sheet()
    object Reading : Sheet()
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
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    LifecycleResumeEffect(Unit) { vm.refresh(); onPauseOrDispose { } }

    val today = LocalDate.now(zone)

    // The range's scene, moments and words: all from real data, recomputed only when they change.
    val lights = remember(zoom, ui.memories, today) { TrioView.lights(zoom, today, zone, ui.memories) }
    // S6c (X11-1): Tio reads no Dio notification rows, so no finished real-world event is passed (no OBSERVED crystal).
    val scene = remember(zoom, ui.reading, ui.states, ui.days, lights, today) {
        TrioScenes.of(zoom, today, zone, ui.reading, ui.states, ui.days, lights, events = emptyList())
    }
    // The six core areas, weighted: what shapes the tree and what Trio says first (never a score).
    val readings = remember(zoom, ui.days, lights, scene, ui.health, ui.stepsOn) {
        com.riyo.app.domain.life.TrioAreas.read(ui.days, today, zoom.days ?: 90L, lights, scene.crystals.count { it.provenance == Provenance.OBSERVED },
            ui.usageAccess && ui.behaviourOn, ui.stepsOn || ui.health.isNotEmpty())
    }
    val lead = remember(readings) { com.riyo.app.domain.life.TrioAreas.lead(readings) }
    var focus by remember { mutableStateOf<com.riyo.app.domain.life.LifeArea?>(null) }
    LaunchedEffect(focus) { if (focus != null) { kotlinx.coroutines.delay(6_000); focus = null } }
    val seed = remember(ui.model) { ui.model?.seed ?: 20261001L }

    Box(Modifier.fillMaxSize().background(c.background)) {
        LivingTree(scene, seed, Modifier.fillMaxSize(), null, focus) { hit ->
            val r = ui.reading
            sheet = when (hit) {
                is TrioHit.Moment -> Sheet.Moment(hit.crystal)
                is TrioHit.Cluster -> if (hit.cluster.from == hit.cluster.to)
                    Sheet.Part(LifeExplain.leaf(hit.cluster.from, ui.states.firstOrNull { it.day == hit.cluster.from }, ui.days.firstOrNull { it.day == hit.cluster.from }), false)
                    else Sheet.Period(hit.cluster)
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
            // Just the title: the tree is the page. Explanations live in Read your tree; controls in Settings → Trio.
            Row(Modifier.fillMaxWidth().padding(start = RiyoSpacing.gutter + 4.dp, end = RiyoSpacing.gutter, top = RiyoSpacing.s), verticalAlignment = Alignment.CenterVertically) {
                Text("Tio", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary, modifier = Modifier.weight(1f).semantics { heading() })
                com.riyo.app.ui.screens.RiyoGlyphButton(false) { nav.to(Routes.CENTRE) }
            }
            // A labelled sample is never mistaken for your own tree.
            ui.demo?.let { d ->
                Row(Modifier.padding(horizontal = RiyoSpacing.gutter + 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Demo · ${d.label}", style = MaterialTheme.typography.labelMedium, color = if (c.isDark) c.cream else c.brown, maxLines = 1)
                    TextButton(onClick = { vm.demo(null) }) { Text("Back to my tree", color = c.teal, maxLines = 1) }
                }
            }
            // Day · Week · Month · Year · Life: one row, the selected one lit.
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = RiyoSpacing.gutter, vertical = RiyoSpacing.s), horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
                LifeZoom.entries.forEach { z -> RiyoChip(z.label, zoom == z, onClick = { zoom = z }) }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (explain) HowTrioWorks(zoom, Modifier.fillMaxSize()) { explain = false }
            }
            // An invitation, one line, and one action. No CTA cluster: the tree is the protagonist.
            Column(Modifier.fillMaxWidth()
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, c.background.copy(alpha = 0.7f), c.background.copy(alpha = 0.92f))))
                .padding(horizontal = RiyoSpacing.gutter + 8.dp).padding(top = RiyoSpacing.l, bottom = RiyoSpacing.s), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Grow your Tio", style = MaterialTheme.typography.titleLarge, color = c.textPrimary, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() })
                Text(TrioView.invitation(lead?.takeIf { zoom != LifeZoom.DAY && ui.demo == null }?.line, ui.demo != null),
                    style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                TextButton(onClick = { sheet = Sheet.Reading }, modifier = Modifier.padding(top = 4.dp)) {
                    Text("Read your tree", color = c.teal, style = MaterialTheme.typography.titleSmall)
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
                    is Sheet.Moment -> MomentSheet(s.crystal)
                    is Sheet.Period -> PeriodSheet(s.cluster)
                    Sheet.Reading -> ReadingSheet(readings, scene, ui, zoom, lights, today, onFocus = { focus = it; sheet = null },
                        onReviewAccess = { sheet = null; nav.to(Routes.ACCESS) }, onLio = { sheet = null; nav.to(Routes.LIO) },
                        onHow = { sheet = null; explain = true }, onPeople = { sheet = null; nav.tab(Routes.RIO) },
                        onDemo = { k -> vm.demo(k); sheet = null }, onSettings = { sheet = null; nav.to(Routes.TRIO_SETTINGS) })
                }
            }
        }
    }
}

private fun com.riyo.app.domain.life.LifeDay.leaf(states: List<LifeState>) = states.lastOrNull { it.day == day }?.leaf

/** Trio's controls are the app's own icon buttons; the one that is open is tinted teal. */
@Composable
private fun TrioButton(glyph: com.riyo.app.ui.design.RiyoGlyph, description: String, selected: Boolean = false, onClick: () -> Unit) =
    RiyoIconButton(glyph, description, tint = if (selected) RiyoTheme.colors.teal else null, onClick = onClick)


/**
 * HOW TRIO WORKS — the reference's eight explanations, only when asked (the lightbulb). The normal
 * screen stays clean. Descriptive words: no state is a grade, and nothing here is a score.
 */
@Composable
private fun HowTrioWorks(zoom: LifeZoom, modifier: Modifier, onClose: () -> Unit) {
    val c = RiyoTheme.colors
    val unit = when (zoom) { LifeZoom.YEAR -> "week"; LifeZoom.LIFE -> "month"; else -> "day" }
    val period = when (zoom) { LifeZoom.DAY -> "day"; LifeZoom.WEEK -> "week"; LifeZoom.MONTH -> "month"; LifeZoom.YEAR -> "year"; LifeZoom.LIFE -> "life so far" }
    val left = listOf(
        Callout("Leaf clusters = ${unit.replaceFirstChar(Char::uppercase)}s", "Each small cluster of leaves represents a $unit.", c.teal),
        Callout("Color = Day state", null, c.sun, legend = true),
        Callout("Tree = Your $period", "It grows as you live your days and fills in as Riyo measures them.", c.teal),
        Callout("Roots = Your rhythm", "Built from when your days start and end, measured over time.", c.aqua),
    )
    val right = listOf(
        Callout("Today's leaves", "Today's growth is brighter so you can easily spot it.", c.sun),
        Callout("Different leaf sizes", "Bigger leaves: the day touched more areas of your life. Smaller: fewer. Both are valid.", c.teal),
        Callout("Crystals = Key moments", "Moments you kept in Lio during the $period appear as glowing crystals.", c.coral),
        Callout("Light in the roots = Quiet nights", "Longer overnight phone inactivity than your usual: brighter light travelling slowly along the roots.", c.aqua),
    )
    Box(modifier.background(c.background.copy(alpha = 0.55f)).clickable(onClick = onClose).padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) { left.forEach { CalloutCard(it) } }
            Spacer(Modifier.width(72.dp))
            Column(Modifier.weight(1f).padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) { right.forEach { CalloutCard(it) } }
        }
    }
}

private class Callout(val title: String, val body: String?, val accent: Color, val legend: Boolean = false)

@Composable
private fun CalloutCard(item: Callout) {
    val c = RiyoTheme.colors
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.surface.copy(alpha = 0.95f))
        .border(1.dp, c.divider, RoundedCornerShape(14.dp)).padding(horizontal = 9.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(item.accent))
            Spacer(Modifier.width(6.dp))
            Text(item.title, style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.5.sp, lineHeight = 15.sp), color = c.textPrimary, fontWeight = FontWeight.SemiBold)
        }
        item.body?.let { Text(it, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, lineHeight = 14.sp), color = c.textSecondary, modifier = Modifier.padding(top = 3.dp)) }
        if (item.legend) LeafState.entries.forEach { s ->
            Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(TrioPalette.of(c).leaf(s)))
                Spacer(Modifier.width(8.dp))
                Text(s.label, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp), color = c.textSecondary)
            }
        }
    }
}

/**
 * YOUR TREE, IN WORDS — the six core areas, most important first: one plain line each, what it rests
 * on, how much it shapes the tree, and the access that would let Riyo see it. Tapping an area lights
 * its part of the tree. Weights are importance, never a score: nothing is added up or graded.
 */
@Composable
private fun ReadingSheet(readings: List<com.riyo.app.domain.life.AreaReading>, scene: com.riyo.app.domain.life.TrioScene,
                         ui: TrioUi, zoom: LifeZoom, lights: List<LifeLight>, today: LocalDate,
                         onFocus: (com.riyo.app.domain.life.LifeArea) -> Unit, onReviewAccess: () -> Unit, onLio: () -> Unit,
                         onHow: () -> Unit = {}, onPeople: () -> Unit = {}, onDemo: (DemoWeeks.Kind) -> Unit = {}, onSettings: () -> Unit = {}) {
    val c = RiyoTheme.colors
    val stage = when {
        scene.growth < 0.02f -> "a seed with roots"; scene.growth < 0.1f -> "a sprout"; scene.growth < 0.3f -> "a sapling"
        scene.growth < 0.7f -> "a young tree"; scene.growth < 1f -> "growing into its crown"; else -> "fully grown"
    }
    val shares = com.riyo.app.domain.life.TrioAreas.shares(readings)
    val insight = remember(zoom, ui.reading, ui.states, ui.days, lights, today) { TrioView.insight(zoom, ui.reading, ui.states, ui.days, lights, today) }
    Text("Your tree, in words", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
    Text("Day ${scene.daysKnown} with Riyo · your tree is $stage.", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(top = 2.dp))
    Text("It grows from the roots as Riyo comes to know your days, and is fully grown after about three months. A hard week never makes it smaller.",
        style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(top = 4.dp))
    // What the range has been showing: the reading that used to sit under the tree.
    Text(insight.title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary, modifier = Modifier.padding(top = RiyoSpacing.m))
    insight.detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(top = 2.dp)) }
    if (insight.reviewAccess && ui.demo == null) TextButton(onClick = onReviewAccess, contentPadding = PaddingValues(0.dp)) { Text("Review Riyo access", color = c.teal) }
    // Lio ↔ Trio: what you choose to remember becomes a light on its branch.
    val kept = lights.count { it.provenance == Provenance.CONFIRMED }
    Column(Modifier.fillMaxWidth().padding(top = RiyoSpacing.s).clip(RoundedCornerShape(16.dp)).background(c.teal.copy(alpha = 0.10f)).padding(RiyoSpacing.m)) {
        Text(if (kept == 0) "Moments you remember become small lights on your tree."
            else "$kept ${if (kept == 1) "moment you remembered glows" else "moments you remembered glow"} on your tree ${zoom.span}.",
            style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
        Text("Each one sits on the branch of what it meant. One moment is a small light, never a sudden change.",
            style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 2.dp))
        TextButton(onClick = onLio, contentPadding = PaddingValues(0.dp)) { Text("Log a moment in Lio", color = c.teal) }
    }
    readings.sortedByDescending { it.area.weight }.forEach { r ->
        Column(Modifier.fillMaxWidth().padding(top = RiyoSpacing.s).clip(RoundedCornerShape(16.dp)).background(c.surface)
            .clickable { onFocus(r.area) }.padding(RiyoSpacing.m)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(r.area.title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary, modifier = Modifier.weight(1f))
                Text("shapes ${r.area.weight}% of your tree", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
            }
            Text(r.line, style = MaterialTheme.typography.bodyMedium, color = if (r.known) c.textPrimary else c.textSecondary, modifier = Modifier.padding(top = 4.dp))
            Text("${r.basis.label} · ${r.area.sources}", style = MaterialTheme.typography.labelSmall, color = c.textMuted, modifier = Modifier.padding(top = 4.dp))
            Text("On the tree: ${r.area.treePart}. Tap to see it.", style = MaterialTheme.typography.labelSmall, color = c.teal, modifier = Modifier.padding(top = 2.dp))
            if (r.missing != null) TextButton(onClick = onReviewAccess, contentPadding = PaddingValues(0.dp)) { Text("Review access", color = c.teal) }
        }
    }
    ChangedSection(ui)
    Text("What shapes your tree", style = MaterialTheme.typography.titleSmall, color = c.textPrimary, modifier = Modifier.padding(top = RiyoSpacing.l))
    Text("Six areas shape Tio: rest 25%, rhythm 20%, movement 15%, attention 15%, connection 15% and moments 10%. The bigger the share, " +
        "the more that area moves the tree and the sooner Tio mentions a change in it.",
        style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
    Text("These are not scores. Nothing is added up and nothing is graded: you're only ever compared with your own usual, never with anyone else. " +
        "When Riyo can't see an area, it says so and that share goes to the areas it can see.",
        style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
    val unseen = readings.filter { !it.known }.map { it.area.title.lowercase() }
    if (unseen.isNotEmpty()) Text("Right now Riyo can't see ${unseen.joinToString(" or ")}, so the tree is shaped by " +
        shares.filterValues { it > 0f }.entries.sortedByDescending { it.value }.joinToString(", ") { "${it.key.title.lowercase()} ${(it.value * 100).toInt()}%" } + ".",
        style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(top = 4.dp))
    Text("Riyo describes behaviour, not health. It doesn't diagnose anything.", style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(top = 4.dp))
    // Exploring further: how to read the tree, your people, what held, your own records, and sample weeks.
    Row(Modifier.padding(top = RiyoSpacing.s), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(onClick = onHow, contentPadding = PaddingValues(horizontal = 0.dp)) { Text("How Tio works") }
        TextButton(onClick = onPeople) { Text("People in your life") }
    }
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
    Section("See other weeks (demo, not your data)")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        DemoWeeks.Kind.entries.forEach { k -> RiyoChip(k.label, ui.demo == k, onClick = { onDemo(k) }) }
    }
    TextButton(onClick = onSettings, contentPadding = PaddingValues(horizontal = 0.dp), modifier = Modifier.padding(top = RiyoSpacing.s)) { Text("What Tio uses, and its settings") }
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
    // S6a (7b): no INFERRED light reaches Tio any more, so that case shows no text (its line was removed, no new wording).
    // S6c (11b): no OBSERVED crystal is made any more (Tio reads no notification rows), so that case shows no text either.
    when (m.provenance) {
        Provenance.CONFIRMED -> "It glows on your tree because you kept it."
        Provenance.OBSERVED -> null
        Provenance.INFERRED -> null
    }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp)) }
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

/** Inside "Read your tree": WHAT changed, WHEN, WHY it stands out, and the EVIDENCE. Never invented to make the screen interesting. */
@Composable
private fun ChangedSection(ui: TrioUi) {
    val c = RiyoTheme.colors
    val r = ui.reading
    val notes = TrioView.changes(r)
    Text("What changed", style = MaterialTheme.typography.titleSmall, color = c.textPrimary, modifier = Modifier.padding(top = RiyoSpacing.l))
    if (notes.isEmpty()) {
        Text("Nothing significant changed in your recent rhythm.", style = MaterialTheme.typography.bodyMedium,
            color = c.textSecondary, modifier = Modifier.padding(top = 2.dp))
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

/**
 * SETTINGS → TRIO: what shapes the tree and the optional sources it may use (steps, your sun, age), what
 * Trio uses, and clearing its history. The tree page itself keeps no controls.
 */
@Composable
fun TrioSettingsScreen(nav: Nav) {
    val vm: TrioViewModel = viewModel(factory = RiyoViewModels.Factory)
    val ui by vm.ui.collectAsStateWithLifecycle()
    val snackbar = rememberSnackbar()
    val scope = rememberCoroutineScope()
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { vm.refresh(); onPauseOrDispose { } }
    com.riyo.app.ui.screens.RiyoScaffold(title = "Tio", onBack = nav::back, subtitle = "What shapes your tree, and what it may use.", snackbar = snackbar) {
        item { Column { TrioControls(ui, vm, say = { msg -> scope.launch { snackbar.showSnackbar(msg) } }, onReviewAccess = { nav.to(Routes.ACCESS) }) } }
    }
}

@Composable
private fun TrioControls(ui: TrioUi, vm: TrioViewModel, say: (String) -> Unit, onReviewAccess: () -> Unit) {
    val c = RiyoTheme.colors
    val ctx = LocalContext.current
    var confirmClear by remember { mutableStateOf(false) }
    var year by remember(ui.birthYear) { mutableStateOf(ui.birthYear?.toString() ?: "") }

    Section("What helps your tree see")
    if (!ui.behaviourOn || !ui.usageAccess) Text("Phone-use measurement is off, so the tree can't show your phone rhythm yet. Turn it on in Fio.",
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

    Section("What Tio uses")
    listOf(
        "Android's usage records: when the screen was on, which apps (by category) and for how long, switches and checks.",
        "Which apps send you notifications, used only to sort apps into areas. Never their text.",
        "Your estimated rest window: the longest overnight stretch without phone use. It is not a sleep measurement.",
        "Moments you kept in Lio glow on the tree.",
        "Steps and a rough location only if you turned them on.",
        "Everything stays on this phone. Nothing is sent anywhere.",
        "Tio is a reflection of patterns, not a medical tool. It doesn't diagnose or predict anything about your health or life, and it never rates you.",
    ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(vertical = 2.dp)) }
    TextButton(onClick = onReviewAccess, contentPadding = PaddingValues(0.dp)) { Text("Review Riyo access") }
    TextButton(onClick = { confirmClear = true }, contentPadding = PaddingValues(0.dp)) { Text("Clear Tio history", color = c.attention) }

    if (confirmClear) AlertDialog(onDismissRequest = { confirmClear = false },
        title = { Text("Clear Tio history?") },
        text = { Text("Your tree goes back to a seed. Your notifications and Fio's measurements are not affected.") },
        confirmButton = { TextButton(onClick = { confirmClear = false; vm.clearLifeHistory { say("Tio history cleared") } }) { Text("Clear") } },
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

