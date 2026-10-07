package com.riyo.app.ui.screens

import com.riyo.app.ui.AttentionMood
import com.riyo.app.ui.HeldActivity
import com.riyo.app.ui.AttentionImpact
import com.riyo.app.ui.HomeUiModel
import com.riyo.app.ui.HomeUiState
import com.riyo.app.ui.Protection
import com.riyo.app.ui.VirtualCategory
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.semantics.heading

import com.riyo.app.ui.design.*
import com.riyo.app.ui.theme.RiyoRadius
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme
import com.riyo.app.ui.components.glyph
import com.riyo.app.ui.components.spaceGlyph
import com.riyo.app.ui.components.spaceAccent
import com.riyo.app.ui.theme.tint
import androidx.compose.foundation.shape.RoundedCornerShape

import com.riyo.app.ui.design.RiyoIcons

import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.engine.ThreadSummary
import com.riyo.app.domain.engine.ThreadResolver
import com.riyo.app.domain.engine.AttentionThread
import android.service.notification.NotificationListenerService
import android.content.ComponentName
import com.riyo.app.service.ActiveNotificationCache
import com.riyo.app.service.RiyoNotificationListener
import com.riyo.app.domain.model.ReminderKind
import com.riyo.app.domain.model.Reminder
import com.riyo.app.domain.engine.Reminders

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionFilter
import com.riyo.app.domain.engine.EventThread
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.Explainer
import com.riyo.app.domain.engine.SpaceState
import com.riyo.app.domain.engine.SpaceSummary
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.service.NotificationAccess
import com.riyo.app.ui.HomeViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.Routes
import com.riyo.app.ui.SettingsViewModel
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.components.CategoryBadge
import com.riyo.app.ui.components.CustomSpaceBadge
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel
import com.riyo.app.ui.components.eventSummary
import com.riyo.app.ui.components.formatTime
import com.riyo.app.ui.components.rememberNotificationAccess
import com.riyo.app.ui.theme.LocalRiyoColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * HOME answers one question: "What matters in my life right now?"
 *
 * One environment, not a dashboard: the day, Riyo's glyph, the living sky with the horizon path, then the Attention
 * Flow (NOW · NEXT · LATER along one line), one quiet signal line, the life signal (Spio · Srio · Lio · Trio) and at most
 * one observation. When nothing needs you, it says so and stays sparse. Suggestions and settings live in the Riyo Centre.
 */
@Composable
fun HomeScreen(nav: Nav) {
    val vm: HomeViewModel = viewModel(factory = RiyoViewModels.Factory)
    val experiment by vm.activeExperiment.collectAsStateWithLifecycle()
    val settingsVm: SettingsViewModel = viewModel(factory = RiyoViewModels.Factory)
    val glimpses by vm.glimpses.collectAsStateWithLifecycle()
    val inRiyo by vm.inRiyo.collectAsStateWithLifecycle()
    val suggestions by vm.suggestionCount.collectAsStateWithLifecycle()
    val signalCounts by vm.signal.collectAsStateWithLifecycle()
    val packages by vm.packages.collectAsStateWithLifecycle()
    // Back from WhatsApp (or any app Riyo relays): what you saw there leaves Attention.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { vm.reconcileSeen(); onPauseOrDispose { } }
    val state by vm.state.collectAsStateWithLifecycle()
    val uiRaw by vm.ui.collectAsStateWithLifecycle()
    val lifeMoment by vm.lifeMoment.collectAsStateWithLifecycle()
    val lioVm: com.riyo.app.ui.LioViewModel = viewModel(factory = RiyoViewModels.Factory)
    val lio by lioVm.ui.collectAsStateWithLifecycle()
    val granted = rememberNotificationAccess()
    val context = LocalContext.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val snackbar = rememberSnackbar()
    val scope = rememberCoroutineScope()
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    var expanded by rememberSaveable { mutableStateOf(setOf<String>()) }
    // After a yes to Lio: "How was it?" (one tap, optional), in the same place.
    var lioRate by remember { mutableStateOf<Pair<Long, String>?>(null) }
    // Decision 9: what Riyo can see right now. Unknown is never healthy; silence is never blindness.
    val reconciling by RiyoNotificationListener.reconciling.collectAsStateWithLifecycle()
    val visibility = com.riyo.app.domain.engine.Visibility.state(paused = !state.processingEnabled || state.captureLocked, accessGranted = granted,
        connected = RiyoNotificationListener.connected, lastAliveAt = RiyoNotificationListener.lastAliveAt, now = state.now, reconciling = reconciling)
    val blocked = com.riyo.app.domain.engine.Visibility.headline(visibility)
    val gapNotice by vm.gapNotice.collectAsStateWithLifecycle()
    val ui = uiRaw.copy(protection = HomeUiModel.protection(visibility))
    fun changeMode(m: com.riyo.app.domain.model.AttentionMode) {
        vm.setMode(m) { changed -> scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(changed.confirmation) } }
    }
    fun say(msg: String, undo: (() -> Unit)? = null) = scope.launch {
        snackbar.currentSnackbarData?.dismiss()
        val r = snackbar.showSnackbar(msg, actionLabel = if (undo != null) "Undo" else null, withDismissAction = undo != null)
        if (r == SnackbarResult.ActionPerformed) undo?.invoke()
    }
    fun handled(at: AttentionThread) {
        vm.doneThread(at)
        say(if (at.count > 1) "Handled ${at.count} notifications. They stay in History" else "Handled. It stays in History") { vm.undoThread(at) }
    }
    fun notImportant(at: AttentionThread) {
        vm.notImportantThread(at)
        say("Got it. Riyo will rank ${PrivacyPresentationPolicy.mask(at.lead.sender ?: at.lead.appName)} lower over time") { vm.undoThread(at) }
    }
    // "Since you last looked" counts from when you leave Home.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) vm.markSeen() }
        lifecycle.lifecycle.addObserver(obs)
        onDispose { lifecycle.lifecycle.removeObserver(obs); vm.markSeen() }
    }

    // THE FLOW, from what the domain already decided (planner, live events, freshness, coming up, asks, habits).
    val zone = java.time.ZoneId.systemDefault()
    val current = ui.live.filter { com.riyo.app.domain.engine.Horizon.isNow(it) }
    val approaching = ui.live.filter { !com.riyo.app.domain.engine.Horizon.isNow(it) }
    val invites = buildList {
        lifeMoment?.let { v -> add(com.riyo.app.ui.FlowObject("moment:${v.moment.id}", com.riyo.app.ui.FlowZone.NOW, com.riyo.app.ui.FlowKind.INVITE,
            null, "Moments", v.title, v.what, v.whenText, needsYou = false)) }
        lioRate?.let { r -> add(com.riyo.app.ui.FlowObject("lio-rate", com.riyo.app.ui.FlowZone.NOW, com.riyo.app.ui.FlowKind.INVITE,
            null, "Lio", r.second, "How was it?", "", needsYou = false)) }
        if (lioRate == null)         lio.open.firstOrNull()?.let { cand -> add(com.riyo.app.ui.FlowObject("lio:${cand.id}", com.riyo.app.ui.FlowZone.NOW, com.riyo.app.ui.FlowKind.INVITE,
            null, "Lio", cand.category.label, "A moment to confirm, if you like", formatTime(cand.start), needsYou = false)) }
    }
    val bands = com.riyo.app.ui.HomeFlow.of(current, approaching, ui.urgent, ui.waiting, ui.people, ui.upcoming, ui.asks, invites,
        routines = com.riyo.app.ui.HomeFlow.routines(glimpses?.habits.orEmpty(), now = state.now, zone = zone),
        now = state.now, zone = zone, pkgOf = { id -> packages[id] })
    val critical = ui.urgent.count { com.riyo.app.domain.engine.AttentionPlanner.isSafetyCritical(it.lead) }
    val urgentShown = com.riyo.app.domain.engine.Horizon.standalone(ui.urgent.map { it.thread.ids }, current).size
    val horizon = com.riyo.app.domain.engine.Horizon.of(ui.urgent.size, critical, current, ui.people.size, bands[1].objects.size, ui.held?.count ?: 0,
        folded = ui.urgent.size - urgentShown, invites = invites.size, worth = bands[2].objects.size,
        needsYou = com.riyo.app.ui.HomeFlow.needsYou(bands), allClearAllowed = com.riyo.app.domain.engine.Visibility.allClear(visibility, gapNotice))
        // "Kept out of your way" is said once, in the signal line below (one window, one number).
        .copy(now = bands[0].objects.size, next = bands[1].objects.size, later = bands[2].objects.size, kept = 0)
    // The all-clear is a claim about visibility: only while Riyo observes (never paused, blind or unknown).
    val empty = bands.all { it.objects.isEmpty() } && horizon.pulse == com.riyo.app.domain.engine.PulseLevel.STILL
    val quiet = empty && com.riyo.app.domain.engine.Visibility.allClear(visibility, gapNotice)

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = RiyoSpacing.gutter, end = RiyoSpacing.gutter, top = top + RiyoSpacing.s, bottom = RiyoSpacing.xxl),
            verticalArrangement = Arrangement.spacedBy(RiyoSpacing.s),
        ) {
            item(key = "header") {
                HomeTop(state.now, state.mode, onEndMode = { changeMode(com.riyo.app.domain.model.AttentionMode.NORMAL) },
                    waits = inRiyo > 0 || suggestions > 0, onRiyo = { nav.to(Routes.CENTRE) })
            }
            item(key = "storage-notices") { StorageNotices() }
            // Only when something is actually wrong with Riyo's ability to help.
            if (!granted) item(key = "access") { AccessCard(onTurnOn = { nav.to(Routes.ACCESS) }, onDemo = settingsVm::loadDemo, onWhy = { nav.to(Routes.ACCESS) }) }
            if (visibility == com.riyo.app.domain.engine.VisibilityState.DISCONNECTED) item(key = "health") {
                HealthCard(blocked!!.first, blocked.second) { runCatching { NotificationListenerService.requestRebind(ComponentName(context, RiyoNotificationListener::class.java)) } }
            }
            if (!state.processingEnabled) item(key = "paused") {
                RiyoCard(onClick = { nav.to(Routes.PRIVACY) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(RiyoIcons.Pause, null, tint = RiyoTheme.colors.attention)
                        Spacer(Modifier.width(12.dp))
                        Text("Riyo is paused. Nothing new is being stored.", style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            experiment?.let { e ->
                item(key = "experiment") {
                    Text("Experiment: ${e.title} · day ${e.dayNumber(java.time.LocalDate.now())} of ${e.durationDays}",
                        style = MaterialTheme.typography.bodySmall, color = RiyoTheme.colors.textMuted,
                        modifier = Modifier.padding(horizontal = 4.dp).clickable { nav.to(Routes.SRIO) })
                }
            }
            if (!ui.loaded) {
                item(key = "loading") { RiyoSkeleton(height = 220.dp) }
                return@LazyColumn
            }

            // The living sky and the horizon path: the pulse is felt (glow, breath, brightness), never labelled.
            item(key = "surface") {
                val boats = ui.live.filter { it.kind == com.riyo.app.domain.engine.EventKind.DELIVERY || it.kind == com.riyo.app.domain.engine.EventKind.RIDE || it.kind == com.riyo.app.domain.engine.EventKind.TRAVEL }.map { e ->
                    com.riyo.app.ui.design.SkyBoat(e.stepIndex?.let { i -> if (e.steps.size > 1) i / (e.steps.size - 1f) else 0.5f } ?: 0.5f, e.done, e.kind == com.riyo.app.domain.engine.EventKind.DELIVERY)
                }
                Column {
                    AttentionSurface(horizon, com.riyo.app.domain.engine.HorizonLayer.NOW, {
                        // A tap on the path brings the flow into view.
                        if (!quiet) scope.launch { list.animateScrollToItem(list.layoutInfo.totalItemsCount.coerceAtMost(3).coerceAtLeast(0)) }
                    }, sky = SkyState(ui.hour, ui.tide, 0, ui.live.let { boats }, sleepOn = ui.mode == com.riyo.app.domain.model.AttentionMode.SLEEP),
                        // Recovered from a gap with nothing to show: never an all-clear (Decision 9).
                        blocked = blocked ?: if (empty && gapNotice != null) com.riyo.app.domain.engine.Visibility.recovered(gapNotice) else null)
                }
            }

            // Decision 9: one inline notice for a recovered gap (10 min or more): the interval only, never what was missed.
            gapNotice?.let { p ->
                item(key = "gap-${p.id}") {
                    androidx.compose.runtime.LaunchedEffect(p.id) { vm.noticeSeen(p.id) }
                    GapNotice(com.riyo.app.domain.engine.Visibility.noticeText(p) { t -> formatTime(t) }) { vm.dismissNotice(p.id) }
                }
            }

            if (quiet) {
                // Nothing needs you: that is the message. Only the quiet signal, nothing invented to fill the space.
                signalCounts?.let { s -> item(key = "signal") { SignalLine(s.received, s.surfaced, s.heldQuietly) { nav.to(Routes.SPIO) } } }
                return@LazyColumn
            }

            item(key = "flow") {
                AttentionFlow(bands, horizon.pulse,
                    onOpen = { o ->
                        when {
                            o.kind == com.riyo.app.ui.FlowKind.INVITE && o.key.startsWith("moment:") -> nav.tab(Routes.RIO)
                            o.kind == com.riyo.app.ui.FlowKind.INVITE -> nav.to(Routes.LIO)
                            o.kind == com.riyo.app.ui.FlowKind.ROUTINE -> nav.to(Routes.LEARNED)
                            o.thread != null -> if (o.thread.thread.count > 1 || o.thread.thread.isConversation) nav.thread(o.thread.thread.id) else nav.notification(o.thread.lead.id)
                            o.threadId != null -> nav.thread(o.threadId)
                            o.leadId != null -> nav.notification(o.leadId)
                        }
                    },
                    actions = { o -> FlowActions(o, state.now, vm, nav, snackbar, scope, ::handled, ::notImportant, state.reminders) },
                    expanded = expanded.mapNotNull { runCatching { com.riyo.app.ui.FlowZone.valueOf(it) }.getOrNull() }.toSet(),
                    onExpand = { z -> expanded = if (z.name in expanded) expanded - z.name else expanded + z.name },
                    waitingObject = { o -> WaitingObject(o.people) { p -> if (p.isConversation) nav.thread(p.threadId) else nav.notification(p.leadId) } },
                    invite = { o ->
                        val v = lifeMoment
                        val cand = lio.open.firstOrNull()
                        val rate = lioRate
                        when {
                            o.key.startsWith("moment:") && v != null -> {
                                fun acted(open: suspend () -> Unit) = scope.launch {
                                    open(); vm.momentHandled(v)
                                    say("Done for this time. Riyo will remember next time") { vm.momentUndo(v) }
                                }
                                // Ruling C3: Call / Message open the phone picker; handled only once someone was picked.
                                val reach = com.riyo.app.ui.people.rememberReach { acted { } }
                                com.riyo.app.ui.people.LifeMomentCard(v,
                                    onCall = { reach(com.riyo.app.ui.people.Reach.CALL) },
                                    onMessage = { reach(com.riyo.app.ui.people.Reach.MESSAGE) },
                                    onPlan = { acted { com.riyo.app.ui.people.MomentActions.plan(context, v) } },
                                    onLater = { vm.momentLater(v); say("Later, then") { vm.momentUndo(v) } },
                                    onOpen = { nav.tab(Routes.RIO) })
                            }
                            o.key == "lio-rate" && rate != null ->
                                com.riyo.app.ui.lio.LioRateCard(rate.second, onRate = { r -> lioVm.rate(rate.first, r); lioRate = null }, onSkip = { lioRate = null })
                            o.key.startsWith("lio:") && cand != null ->
                                com.riyo.app.ui.lio.LioPromptCard(cand,
                                    onYes = { lioVm.confirm(cand, cand.guess ?: com.riyo.app.domain.lio.ExperienceType.OTHER, true) { id -> id?.let { lioRate = it to cand.category.label } } },
                                    onChoose = { t -> lioVm.confirm(cand, t, false) { id -> id?.let { lioRate = it to cand.category.label } } },
                                    onNo = { lioVm.reject(cand) { say("Got it. Not remembered") { lioVm.reopen(cand) } } },
                                    onIgnore = { lioVm.ignore(cand) { muted -> say(if (muted) "Lio won't ask about this place again" else "Won't ask about this again") { lioVm.reopen(cand) } } },
                                    onWhy = { nav.to(Routes.LIO) }, collapsed = true)
                        }
                    },
                )
            }
            signalCounts?.let { s -> item(key = "signal") { SignalLine(s.received, s.surfaced, s.heldQuietly) { nav.to(Routes.SPIO) } } }
            glimpses?.takeIf { it.glimpses.isNotEmpty() }?.let { g ->
                item(key = "life-signal") {
                    LifeSignal(g) { k -> nav.to(when (k) {
                        com.riyo.app.domain.engine.GlimpseKind.SPIO -> Routes.SPIO
                        com.riyo.app.domain.engine.GlimpseKind.SRIO -> Routes.SRIO
                        com.riyo.app.domain.engine.GlimpseKind.LIO -> Routes.LIO
                        com.riyo.app.domain.engine.GlimpseKind.TRIO -> Routes.TRIO
                    }) }
                }
            }
            glimpses?.observation?.let { o -> item(key = "observation") { ObservationLine(o) } }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

/**
 * The real actions of a NOW object, only where Riyo can do them: open the source app (through its own tap action when
 * Riyo still has it, else its launcher), Handled and Not important for threads, and the item's menu.
 */
@Composable
private fun FlowActions(
    o: com.riyo.app.ui.FlowObject, now: Long, vm: HomeViewModel, nav: Nav, snackbar: SnackbarHostState, scope: CoroutineScope,
    handled: (AttentionThread) -> Unit, notImportant: (AttentionThread) -> Unit, reminders: Map<Long, Reminder>,
) {
    val context = LocalContext.current
    val c = RiyoTheme.colors
    val pkg = o.packageName ?: return
    val lead = o.thread?.lead
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (lead?.isDemo != true) TextButton(onClick = {
            if (ActiveNotificationCache.open(context, lead?.key.orEmpty(), pkg) == ActiveNotificationCache.OpenResult.UNAVAILABLE) {
                scope.launch { snackbar.showSnackbar("${o.appName} can't be opened from here.") }
            }
        }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Open ${o.appName}", color = c.teal, maxLines = 1) }
        o.thread?.let { h ->
            TextButton(onClick = { handled(h.thread) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Handled", color = c.textSecondary) }
            TextButton(onClick = { notImportant(h.thread) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Not important", color = c.textSecondary) }
            Spacer(Modifier.weight(1f))
            CardMenu(h.lead, now, vm, nav, snackbar, scope, reminders[h.lead.id])
        }
    }
}

@Composable
private fun AccessCard(onTurnOn: () -> Unit, onDemo: () -> Unit, onWhy: () -> Unit) {
    Column {
        RiyoPermissionCard(
            title = "Notification access",
            why = "Riyo needs to see incoming notifications so it can understand what deserves your attention. Everything stays on this phone. " +
                "You can also explore with sample data first; it goes through the same on-device pipeline.",
            action = "Continue", onAction = onTurnOn, secondary = "Try sample data", onSecondary = onDemo,
        )
        TextButton(onClick = onWhy) { Text("Why Riyo needs this") }
    }
}

/**
 * A Space at a glance: ACTIVITY, not content. Name, then how many things need attention, then a few
 * counts that fit the Space ("8 notifications · 3 transactions"), then when something last happened.
 * Never message text, names, numbers or amounts: tap the Space to see what's inside.
 */
@Composable
fun SpaceCard(s: SpaceSummary, modifier: Modifier, onClick: () -> Unit) {
    val glyph = s.custom?.let { spaceGlyph(it.icon) } ?: s.space!!.glyph()
    val tint = s.custom?.let { spaceAccent(it.accent) } ?: s.space!!.tint()
    RiyoSpaceCard(
        glyph = glyph, tint = tint, label = s.label,
        lines = if (s.total > 0) listOf(s.notificationsLine) + s.stats.map { it.text } else listOf("Nothing new"),
        attentionLine = s.attentionLine.takeIf { s.needsAttention > 0 }, needsAttention = s.needsAttention > 0,
        latest = s.latestAt?.let { "Latest · ${latestTime(it)}" },
        onClick = onClick, modifier = modifier,
    )
}

/** "4:32 PM" today, otherwise "Yesterday" / a date: when, never what. */
fun latestTime(ts: Long): String {
    val zone = java.time.ZoneId.systemDefault()
    val day = java.time.Instant.ofEpochMilli(ts).atZone(zone).toLocalDate()
    val today = java.time.LocalDate.now(zone)
    return when (day) {
        today -> formatTime(ts)
        today.minusDays(1) -> "Yesterday"
        else -> day.format(java.time.format.DateTimeFormatter.ofPattern("d MMM"))
    }
}

/** "4:32 PM" today, otherwise "Yesterday 4:32 PM" / "3 Oct 4:32 PM": the time is never said twice. */
fun dayAndTime(ts: Long): String = latestTime(ts).let { d -> if (d == formatTime(ts)) d else "$d ${formatTime(ts)}" }

/**
 * Per-item controls, only the ones that fit the item: keep in Attention, remind me, snooze,
 * prioritize the person or conversation, open the source app, details (Move to Space lives there).
 * Riyo never replies, pays or approves anything from here.
 */
@Composable
private fun CardMenu(
    n: RiyoNotification,
    now: Long,
    vm: HomeViewModel,
    nav: Nav,
    snackbar: SnackbarHostState,
    scope: CoroutineScope,
    reminder: Reminder?,
) {
    var open by remember { mutableStateOf(false) }
    val context = LocalContext.current
    fun say(msg: String) = scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(msg) }
    Box {
        IconButton(onClick = { open = true }) { Icon(RiyoIcons.More, "More actions") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(if (n.isPinned) "Stop keeping in Attention" else "Keep in Attention") },
                onClick = { open = false; vm.setPinned(n.id, !n.isPinned) },
            )
            Reminders.quickTimes(now).forEach { (label, at) ->
                DropdownMenuItem(text = { Text("Remind me: ${label.lowercase()}") }, onClick = {
                    open = false
                    vm.remind(n.id, at, ReminderKind.REMIND) { ok ->
                        say(if (ok) "Riyo will bring this to the top of Now at ${formatTime(at)}" else "That time has passed")
                    }
                })
            }
            val tomorrow = Reminders.quickTimes(now).last().second
            DropdownMenuItem(text = { Text("Snooze until tomorrow morning") }, onClick = {
                open = false
                vm.remind(n.id, tomorrow, ReminderKind.SNOOZE) { ok -> if (ok) say("Snoozed. It comes back tomorrow at ${formatTime(tomorrow)}") }
            })
            if (reminder != null) {
                DropdownMenuItem(text = { Text("Cancel reminder") }, onClick = { open = false; vm.cancelReminder(n.id) })
            }
            val group = n.conversation?.takeIf { it.isGroup }
            if (group != null) {
                val on = vm.isPrioritized(n, conversation = true)
                DropdownMenuItem(text = { Text(if (on) "Stop prioritizing ${group.name}" else "Prioritize ${group.name}") },
                    onClick = { open = false; vm.togglePriority(n, conversation = true) })
            }
            if (n.sender != null && n.event?.type?.isFinancial != true) {
                val on = vm.isPrioritized(n, conversation = false)
                DropdownMenuItem(text = { Text(if (on) "Stop prioritizing ${PrivacyPresentationPolicy.mask(n.sender.orEmpty())}" else "Prioritize ${PrivacyPresentationPolicy.mask(n.sender.orEmpty())}") },
                    onClick = { open = false; vm.togglePriority(n, conversation = false) })
            }
            if (!n.isDemo) {
                DropdownMenuItem(text = { Text("Open ${n.appName}") }, onClick = {
                    open = false
                    if (ActiveNotificationCache.open(context, n.key, n.packageName) == ActiveNotificationCache.OpenResult.UNAVAILABLE) {
                        say("${n.appName} can't be opened from here.")
                    }
                })
            }
            DropdownMenuItem(text = { Text("Details & move to another area") }, onClick = { open = false; nav.notification(n.id) })
        }
    }
}

/** Shown only when Riyo may be missing notifications, with the one fix that helps. */
@Composable
private fun HealthCard(title: String, detail: String, onReconnect: () -> Unit) {
    RiyoCard {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onReconnect, contentPadding = PaddingValues(0.dp)) { Text("Reconnect") }
    }
}


/** Decision 9: a recovered unobserved interval. Factual, dismissible, gone after 24 h. Never claims what was missed. */
@Composable
private fun GapNotice(text: String, onDismiss: () -> Unit) {
    RiyoCard {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = RiyoTheme.colors.textSecondary)
        TextButton(onClick = onDismiss, contentPadding = PaddingValues(0.dp)) { Text("Dismiss", color = RiyoTheme.colors.teal) }
    }
}
