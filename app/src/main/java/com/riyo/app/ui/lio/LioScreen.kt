package com.riyo.app.ui.lio

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.lio.ExperienceType
import com.riyo.app.domain.lio.LioMemory
import com.riyo.app.domain.lio.MomentCandidate
import com.riyo.app.domain.lio.Presence
import com.riyo.app.domain.lio.Rating
import com.riyo.app.domain.lio.RepeatIntent
import com.riyo.app.domain.lio.ValueTag
import com.riyo.app.domain.lio.Words
import com.riyo.app.ui.LioViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIconButton
import com.riyo.app.ui.design.RiyoPrimaryButton
import com.riyo.app.ui.design.RiyoSectionHeader
import com.riyo.app.ui.design.RiyoTertiaryButton
import com.riyo.app.ui.screens.rememberSnackbar
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val whenFmt = DateTimeFormatter.ofPattern("EEE d MMM · h:mm a", Locale.ENGLISH)

/**
 * Lio: real-life moments Riyo noticed, and the ones you chose to remember. Not a diary, not a
 * location history: possible moments to answer in one tap, remembered moments, and the signals Lio
 * may use (each can be switched off), with forgetting one tap away.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LioScreen(nav: Nav) {
    val vm: LioViewModel = viewModel(factory = RiyoViewModels.Factory)
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = RiyoTheme.colors
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val snackbar = rememberSnackbar()
    val scope = rememberCoroutineScope()
    var why by remember { mutableStateOf<MomentCandidate?>(null) }
    var open by remember { mutableStateOf<Long?>(null) }
    var rateFor by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var capturing by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    fun say(msg: String, undo: (() -> Unit)? = null) = scope.launch {
        snackbar.currentSnackbarData?.dismiss()
        if (snackbar.showSnackbar(msg, actionLabel = if (undo != null) "Undo" else null, withDismissAction = undo != null) == SnackbarResult.ActionPerformed) undo?.invoke()
    }
    val ctx = androidx.compose.ui.platform.LocalContext.current

    Box(Modifier.fillMaxSize().background(c.background)) {
        // While capturing, the list underneath is hidden from TalkBack: only the capture surface is reachable.
        LazyColumn(Modifier.fillMaxSize().then(if (capturing) Modifier.clearAndSetSemantics { } else Modifier), contentPadding = PaddingValues(start = RiyoSpacing.gutter, end = RiyoSpacing.gutter, top = top + RiyoSpacing.xs, bottom = RiyoSpacing.xxl),
            verticalArrangement = Arrangement.spacedBy(RiyoSpacing.m)) {
            item(key = "header") {
                Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Lio", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary, modifier = Modifier.semantics { heading() })
                        Text("Real-life moments, remembered only when you say so.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                    }
                    com.riyo.app.ui.screens.RiyoGlyphButton(false) { nav.to(com.riyo.app.ui.Routes.CENTRE) }
                }
            }
            if (!ui.loaded) return@LazyColumn
            // Log a moment: works whether or not Lio's questions are on. Only what you choose is kept.
            item(key = "log") { LogMomentInvite(firstTime = ui.memories.isEmpty()) { capturing = true } }
            // Lio's questions are set up in Settings (pages show moments; Settings holds the controls).
            if (!ui.enabled) item(key = "intro") {
                TextButton(onClick = { nav.to(com.riyo.app.ui.Routes.LIO_SETTINGS) }) { Text("Lio can also notice possible moments for you. Set it up in Settings", color = c.teal) }
            }
            rateFor?.let { (id, place) ->
                item(key = "rate") { LioRateCard(place, onRate = { r -> vm.rate(id, r); rateFor = null }, onSkip = { rateFor = null }) }
            }
            if (ui.open.isNotEmpty()) {
                item(key = "possible") { RiyoSectionHeader("Possible moments", count = ui.open.size) }
                items(ui.open, key = { "c${it.id}" }) { cand ->
                    LioPromptCard(cand,
                        onYes = { vm.confirm(cand, cand.guess ?: ExperienceType.OTHER, true) { id -> id?.let { rateFor = it to cand.placeLabel } } },
                        onChoose = { t -> vm.confirm(cand, t, false) { id -> id?.let { rateFor = it to cand.placeLabel } } },
                        onNo = { vm.reject(cand) { say("Got it. Not remembered") { vm.reopen(cand) } } },
                        onIgnore = { vm.ignore(cand) { muted -> say(if (muted) "Lio won't ask about ${cand.placeLabel} again" else "Won't ask about this again") { vm.reopen(cand) } } },
                        onWhy = { why = cand })
                }
            } else if (ui.enabled) item(key = "none") {
                Text("Nothing to ask about right now. Lio looks again whenever Riyo opens.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            }
            if (ui.memories.isNotEmpty()) item(key = "moments") { MomentConstellation(ui.memories) { m -> open = m.id } }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
        if (capturing) MomentCapture(onBack = { capturing = false }, onRemember = { m, words, again -> vm.log(m, words, again) })
    }

    why?.let { cand ->
        ModalBottomSheet(onDismissRequest = { why = null }) { WhySheet(cand) }
    }
    ui.memories.firstOrNull { it.id == open }?.let { m ->
        ModalBottomSheet(onDismissRequest = { open = null }) {
            MemorySheet(m, vm) { open = null; vm.forget(m) { undo -> say("Forgotten", undo) } }
        }
    }
}

@Composable
private fun SignalLine(title: String, body: String, on: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            Text(body, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        }
        Switch(on, onChange, enabled = enabled)
    }
}

/** "Why am I seeing this?": the observed evidence and the named reasons, with their weight. No fake percentages. */
@Composable
private fun WhySheet(cand: MomentCandidate) {
    val c = RiyoTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = RiyoSpacing.gutter).padding(bottom = 28.dp)) {
        Text("Why Lio asked", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
        // Invariant 8 #10: how sure Lio is, in words (no fake percentages).
        Text(if (cand.strength == com.riyo.app.domain.lio.Strength.STRONG) "Inferred · fairly confident" else "Inferred · Riyo isn't sure, so it asks without guessing",
            style = MaterialTheme.typography.labelMedium, color = c.textMuted)
        Spacer(Modifier.height(8.dp))
        Text("WHAT WAS OBSERVED", style = MaterialTheme.typography.labelSmall, color = c.textMuted, letterSpacing = 1.6.sp)
        cand.evidence.forEach { e -> Text("• ${e.observed}", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary) }
        if (cand.evidence.isEmpty()) Text("• A payment at ${cand.placeLabel}", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        Spacer(Modifier.height(10.dp))
        Text("WHAT COUNTED", style = MaterialTheme.typography.labelSmall, color = c.textMuted, letterSpacing = 1.6.sp)
        cand.reasons.forEach { r -> Text("${if (r.points >= 0) "+" else "−"} ${r.text}", style = MaterialTheme.typography.bodyMedium, color = if (r.points >= 0) c.textSecondary else c.textMuted) }
        Spacer(Modifier.height(10.dp))
        Text("“${cand.guess?.phrase?.replaceFirstChar { it.uppercase() } ?: "Something"}” is only a guess. Nothing is remembered unless you say so.",
            style = MaterialTheme.typography.bodySmall, color = c.textMuted)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemorySheet(m: LioMemory, vm: LioViewModel, onForget: () -> Unit) {
    val c = RiyoTheme.colors
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = RiyoSpacing.gutter).padding(bottom = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            com.riyo.app.ui.design.RiyoIcon(m.glyph(), LioGreen, size = 26.dp)
            Spacer(Modifier.width(10.dp))
            Text(m.title, style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
        }
        Text(listOfNotNull(m.placeLabel, Instant.ofEpochMilli(m.start).atZone(ZoneId.systemDefault()).format(whenFmt)).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        m.notes?.let { Spacer(Modifier.height(8.dp)); Text("“$it”", style = MaterialTheme.typography.bodyLarge, color = c.textPrimary) }
        Presence.sentence(m)?.let { Spacer(Modifier.height(6.dp)); Text(it, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary) }
        if (m.meaning != null) {
            // A moment you logged: what it meant, and whether you'd do it again. No ratings, no tags: a moment, not a review.
            Section("WHAT IT WAS")
            Chips(com.riyo.app.domain.lio.MomentMeaning.entries, { it == m.meaning }, { it.label }) { vm.setMeaning(m.id, it) }
            Section("WOULD YOU DO IT AGAIN?")
            Chips(againLabels.map { it.first }, { it == m.repeatIntent }, { r -> againLabels.first { it.first == r }.second }) { vm.setRepeat(m.id, if (it == m.repeatIntent) null else it) }
            Spacer(Modifier.height(14.dp))
            Text("You logged this yourself: confirmed by you, the highest trust Riyo has. It glows on Trio.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        } else {
            Section("WHAT IT WAS")
            Chips(ExperienceType.entries, { it == m.experienceType }, { "${it.emoji} ${it.label}" }) { vm.setType(m.id, it) }
            Section("HOW WAS IT?")
            Chips(Rating.entries, { it == m.rating }, { "${it.emoji} ${it.label}" }) { vm.rate(m.id, if (it == m.rating) null else it) }
            Section("WOULD YOU DO IT AGAIN?")
            Chips(RepeatIntent.entries, { it == m.repeatIntent }, { it.label }) { vm.setRepeat(m.id, if (it == m.repeatIntent) null else it) }
            Section("WHAT MADE IT GOOD? (OPTIONAL)")
            Chips(ValueTag.entries, { it in m.valueTags }, { it.label }) { t -> vm.setTags(m.id, if (t in m.valueTags) m.valueTags - t else m.valueTags + t) }
            Spacer(Modifier.height(14.dp))
            Text("Remembered because you confirmed it. Noticed from: ${m.evidenceSummary.ifBlank { "your answer" }}.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        }
        RiyoTertiaryButton("Forget this moment", onForget)
    }
}

@Composable
private fun Section(t: String) {
    Spacer(Modifier.height(14.dp))
    Text(t, style = MaterialTheme.typography.labelSmall, color = RiyoTheme.colors.textMuted, letterSpacing = 1.6.sp)
    Spacer(Modifier.height(6.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Chips(items: List<T>, selected: (T) -> Boolean, label: (T) -> String, onPick: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { t -> com.riyo.app.ui.design.RiyoChip(label(t), selected(t), onClick = { onPick(t) }) }
    }
}

/**
 * SETTINGS → LIO: everything about how Lio works, out of the moments page. Its questions on or off,
 * what it may use (each signal its own switch), muted places, and forgetting everything. Logging a
 * moment and forgetting one moment stay on Lio itself (actions, not configuration).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LioSettingsScreen(nav: Nav) {
    val vm: LioViewModel = viewModel(factory = RiyoViewModels.Factory)
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = RiyoTheme.colors
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var confirmForget by remember { mutableStateOf(false) }
    com.riyo.app.ui.screens.RiyoScaffold(title = "Lio", onBack = nav::back, subtitle = "Data & privacy for your real-life moments.") {
        if (!ui.loaded) return@RiyoScaffold
        item(key = "questions") {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.surface).padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Possible moments", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Text("When a payment at a café, restaurant, cinema or park lines up with a quiet stretch on your phone, Lio asks one small question. " +
                            "Only what you confirm is remembered. Health places and online shopping are never asked about, amounts are never shown.",
                            style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                    }
                    Switch(ui.enabled, { vm.enable(it) }, modifier = Modifier.semantics { contentDescription = "Lio's questions" })
                }
            }
        }
        item(key = "signals") {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.surface).padding(18.dp)) {
                Text("What Lio may use", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                SignalLine("Payments in your notifications", "The place and time of a payment. Never the amount, account or message.", ui.payments, ui.enabled) { vm.setSignals(payments = it) }
                SignalLine("Quiet stretches on your phone", if (ui.behaviourOn) "From Srio: how long the phone stayed mostly idle around then."
                    else "Needs Behaviour measurement (Srio) to be on.", ui.idle, ui.enabled) { vm.setSignals(idle = it) }
                SignalLine("Calendar", "Whether an event lines up, and its kind (dinner, meeting…). Titles are never kept.", ui.calendar, ui.enabled) { on ->
                    // Calendar access is given only on the Riyo access screen: Lio never asks itself.
                    if (!on) vm.setSignals(calendar = false)
                    else if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) == android.content.pm.PackageManager.PERMISSION_GRANTED) vm.setSignals(calendar = true)
                    else nav.to(com.riyo.app.ui.Routes.ACCESS)
                }
                Spacer(Modifier.height(8.dp))
                Text("Location isn't used. Telling one café from the next needs precise location all the time, which Lio doesn't ask for.",
                    style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                if (ui.mutedPlaces > 0) RiyoTertiaryButton("Ask again about ${ui.mutedPlaces} muted ${if (ui.mutedPlaces == 1) "place" else "places"}", { vm.unmutePlaces() })
            }
        }
        item(key = "forget") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                Text("Moments you log yourself are kept whether or not Lio's questions are on. Forget one from its own page in Lio.",
                    style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                RiyoTertiaryButton("Forget all Lio moments", { confirmForget = true }, Modifier.padding(top = 8.dp))
            }
        }
    }
    if (confirmForget) AlertDialog(onDismissRequest = { confirmForget = false },
        title = { Text("Forget all Lio moments?") },
        text = { Text("Every remembered moment, including the ones you logged, and every possible moment is deleted from this phone.") },
        confirmButton = { TextButton(onClick = { confirmForget = false; vm.forgetAll() }) { Text("Forget all", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmForget = false }) { Text("Cancel") } })
}
