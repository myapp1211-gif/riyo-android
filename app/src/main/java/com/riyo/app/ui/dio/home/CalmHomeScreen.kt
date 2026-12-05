package com.riyo.app.ui.dio.home

import android.content.ComponentName
import android.service.notification.NotificationListenerService
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.GlimpseKind
import com.riyo.app.domain.engine.Horizon
import com.riyo.app.domain.engine.HorizonLayer
import com.riyo.app.domain.engine.PulseLevel
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.service.RiyoNotificationListener
import com.riyo.app.ui.FlowKind
import com.riyo.app.ui.FlowObject
import com.riyo.app.ui.FlowZone
import com.riyo.app.ui.HomeFlow
import com.riyo.app.ui.HomeUiModel
import com.riyo.app.ui.HomeViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.Routes
import com.riyo.app.ui.SettingsViewModel
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.components.formatTime
import com.riyo.app.ui.components.rememberNotificationAccess
import com.riyo.app.ui.design.LogoVariant
import com.riyo.app.ui.design.RiyoLogo
import com.riyo.app.ui.design.RiyoPermissionCard
import com.riyo.app.ui.design.RiyoSkeleton
import com.riyo.app.ui.design.SkyBoat
import com.riyo.app.ui.dio.DioCoverageNotice
import com.riyo.app.ui.dio.DioEntryRow
import com.riyo.app.ui.dio.DioIcons
import com.riyo.app.ui.dio.DioSectionHeader
import com.riyo.app.ui.dio.DioShape
import com.riyo.app.ui.dio.DioSpace
import com.riyo.app.ui.dio.DioSurface
import com.riyo.app.ui.dio.DioTheme
import com.riyo.app.ui.dio.DioType
import com.riyo.app.ui.dio.PrototypeMarker
import com.riyo.app.ui.screens.AttentionSurface
import com.riyo.app.ui.screens.HomeTop
import com.riyo.app.ui.screens.LifeSignal
import com.riyo.app.ui.screens.ObservationLine
import com.riyo.app.ui.screens.SkyState
import com.riyo.app.ui.screens.StorageNotices
import com.riyo.app.ui.screens.WaitingObject
import kotlinx.coroutines.launch

/**
 * CALM HOME (PROTOTYPE, AM-4). Home as a calm personal surface: the day, Riyo's glyph, the Valley, a short NOW (the same
 * objects the planner and [HomeFlow] place in NOW today, as compact lines), one gentle entry to Dio, and the personal
 * life signal and observation. The NEXT/LATER bands, approaching events, the "Coming up"/"Further ahead" bands and the
 * signal line live in Dio. Reads HomeViewModel's existing flows; builds the bands exactly as HomeScreen does, so Home's
 * count, the widget and the calm summary stay one plan (AD-16, AC-A3).
 *
 * The shipped HomeScreen is untouched and one toggle away ([PrototypeHome]).
 */
@Composable
fun CalmHomeScreen(nav: Nav, onShowSigned: () -> Unit) {
    val vm: HomeViewModel = viewModel(factory = RiyoViewModels.Factory)
    val settingsVm: SettingsViewModel = viewModel(factory = RiyoViewModels.Factory)
    val experiment by vm.activeExperiment.collectAsStateWithLifecycle()
    val glimpses by vm.glimpses.collectAsStateWithLifecycle()
    val inRiyo by vm.inRiyo.collectAsStateWithLifecycle()
    val suggestions by vm.suggestionCount.collectAsStateWithLifecycle()
    val packages by vm.packages.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val uiRaw by vm.ui.collectAsStateWithLifecycle()
    val lifeMoment by vm.lifeMoment.collectAsStateWithLifecycle()
    val firstDayRaw by vm.firstDay.collectAsStateWithLifecycle()
    val holdBack by vm.holdBack.collectAsStateWithLifecycle()
    val reconciling by RiyoNotificationListener.reconciling.collectAsStateWithLifecycle()
    val granted = rememberNotificationAccess()
    val context = LocalContext.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    var expanded by rememberSaveable { mutableStateOf(false) }

    // Home's own lifecycle behaviour, unchanged: back from an app → reconcile what you saw there; leaving → "since you
    // last looked" restarts. These are the same HomeViewModel calls the shipped Home makes (no new writes).
    LifecycleResumeEffect(Unit) { vm.reconcileSeen(); onPauseOrDispose { } }
    val lifecycle = LocalLifecycleOwner.current
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) vm.markSeen() }
        lifecycle.lifecycle.addObserver(obs)
        onDispose { lifecycle.lifecycle.removeObserver(obs); vm.markSeen() }
    }

    // Decision 9 coverage, exactly as HomeScreen computes it.
    val visibility = Visibility.state(paused = !state.processingEnabled || state.captureLocked, accessGranted = granted,
        connected = RiyoNotificationListener.connected, lastAliveAt = RiyoNotificationListener.lastAliveAt, now = state.now, reconciling = reconciling,
        disconnectedSince = RiyoNotificationListener.disconnectedSince)
    val blocked = Visibility.headline(visibility)
    val ui = uiRaw.copy(protection = HomeUiModel.protection(visibility))
    val firstDay = firstDayRaw?.let { com.riyo.app.domain.engine.FirstDayReveal.withCoverage(it, visibility.observing) }

    // THE SAME BANDS as HomeScreen (same inputs, same order), so NOW and every count are Home's own.
    val zone = java.time.ZoneId.systemDefault()
    val current = ui.live.filter { Horizon.isNow(it) }
    val approaching = ui.live.filter { !Horizon.isNow(it) }
    // S6a: no Lio question on Home; Lio's questions are answered on the Lio screen.
    val invites = buildList {
        lifeMoment?.let { v -> add(FlowObject("moment:${v.moment.id}", FlowZone.NOW, FlowKind.INVITE, null, "Moments", v.title, v.what, v.whenText, needsYou = false)) }
    }
    val bands = HomeFlow.of(current, approaching, ui.urgent, ui.waiting, ui.people, ui.upcoming, ui.asks, invites,
        routines = HomeFlow.routines(glimpses?.habits.orEmpty(), now = state.now, zone = zone),
        now = state.now, zone = zone, pkgOf = { id -> packages[id] })
    val critical = ui.urgent.count { AttentionPlanner.isSafetyCritical(it.lead) }
    val urgentShown = Horizon.standalone(ui.urgent.map { it.thread.ids }, current).size
    // The Valley headline is Home's, unchanged (same counts as the shipped Home, so the words match the widget).
    val showPrototypeChip = com.riyo.app.ui.dio.prototypeMarkersShown()
    val horizonRaw = Horizon.of(ui.urgent.size, critical, current, ui.people.size, bands[1].objects.size, ui.held?.count ?: 0,
        folded = ui.urgent.size - urgentShown, invites = invites.size, worth = bands[2].objects.size,
        needsYou = HomeFlow.needsYou(bands), allClearAllowed = Visibility.allClear(visibility, holdBack),
        updated = formatTime(RiyoNotificationListener.lastAliveAt ?: state.now))
        .copy(now = bands[0].objects.size, next = bands[1].objects.size, later = bands[2].objects.size, kept = 0)
    val calm = CalmHome.of(bands)
    val horizon = CalmHome.headline(horizonRaw, calm)   // the headline counts the flagged cards below it
    val empty = bands.all { it.objects.isEmpty() } && horizon.pulse == PulseLevel.STILL
    val quiet = empty && Visibility.allClear(visibility, holdBack)

    fun changeMode(m: AttentionMode) {
        vm.setMode(m) { changed -> scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(changed.confirmation) } }
    }
    fun open(o: FlowObject) = when (val t = CalmHome.target(o)) {
        is CalmTarget.Thread -> nav.thread(t.id)
        is CalmTarget.Item -> nav.notification(t.id)
        CalmTarget.Moments -> nav.tab(Routes.RIO)
        CalmTarget.Lio -> nav.to(Routes.LIO)
        CalmTarget.Waiting, CalmTarget.None -> Unit
    }

    // The live Home scene (drawn behind everything by the app shell) is this Home's background: publish the local clock to
    // it while this screen shows, and let it show through. Decorative only; nothing here is encoded in it.
    SideEffect { if (com.riyo.app.ui.design.HomeSceneHost.hour != ui.hour) com.riyo.app.ui.design.HomeSceneHost.hour = ui.hour }
    DisposableEffect(Unit) { onDispose { com.riyo.app.ui.design.HomeSceneHost.hour = null } }
    val barHeight = com.riyo.app.ui.design.LocalBottomBarHeight.current
    val signedHomeLinkAllowed = com.riyo.app.ui.dio.freeze.isDebuggableBuild(androidx.compose.ui.platform.LocalContext.current)
    androidx.compose.runtime.CompositionLocalProvider(com.riyo.app.ui.design.LocalHomeGlass provides com.riyo.app.ui.design.HomeGlass.ALPHA) {
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = DioSpace.gutter, end = DioSpace.gutter, top = top + DioSpace.gap, bottom = barHeight + DioSpace.section),
            verticalArrangement = Arrangement.spacedBy(DioSpace.gap),
        ) {
            item(key = "header") {
                HomeTop(state.now, state.mode, onEndMode = { changeMode(AttentionMode.NORMAL) },
                    waits = inRiyo > 0 || suggestions > 0, onRiyo = { nav.to(Routes.CENTRE) })
            }
            if (showPrototypeChip) item(key = "marker") { PrototypeMarker(label = CalmHome.MARKER) }
            item(key = "storage-notices") { StorageNotices() }
            // Coverage first, with Home's own words (V4 D9).
            if (!granted) item(key = "access") {
                // Sample data is a debug-build tool: a release build offers only "Continue".
                val sampleDataAllowed = com.riyo.app.ui.dio.freeze.isDebuggableBuild(androidx.compose.ui.platform.LocalContext.current)
                Column {
                    RiyoPermissionCard(
                        title = "Notification access",
                        why = "Riyo needs to see incoming notifications so it can understand what deserves your attention. Everything stays on this phone. " +
                            "You can also explore with sample data first; it goes through the same on-device pipeline.",
                        action = "Continue", onAction = { nav.to(Routes.ACCESS) }, secondary = "Try sample data".takeIf { sampleDataAllowed }, onSecondary = { settingsVm.loadDemo(); Unit }.takeIf { sampleDataAllowed },
                    )
                    TextButton(onClick = { nav.to(Routes.ACCESS) }) { Text("Why Riyo needs this") }
                }
            }
            if (visibility == VisibilityState.DISCONNECTED && blocked != null) item(key = "health") {
                DioCoverageNotice(blocked.first, blocked.second, actionLabel = "Reconnect", onAction = {
                    runCatching { NotificationListenerService.requestRebind(ComponentName(context, RiyoNotificationListener::class.java)) }
                })
            }
            if (!state.processingEnabled) item(key = "paused") {
                DioCoverageNotice("Riyo is paused.", "Nothing new is being stored.", paused = true,
                    actionLabel = "Open privacy settings", onAction = { nav.to(Routes.PRIVACY) })
            }
            experiment?.let { e ->
                item(key = "experiment") {
                    Text("Experiment: ${e.title} · day ${e.dayNumber(java.time.LocalDate.now())} of ${e.durationDays}",
                        style = DioType.caption, color = DioTheme.colors.inkFaint,
                        modifier = Modifier.defaultMinSize(minHeight = DioSpace.touch).clickable(role = Role.Button, onClickLabel = "Open Fio") { nav.to(Routes.SRIO) }
                            .padding(horizontal = DioSpace.hair, vertical = DioSpace.gap))
                }
            }
            if (!ui.loaded) {
                item(key = "loading") { RiyoSkeleton(height = DioSpace.world * 0.65f) }
                return@LazyColumn
            }

            // The approved Valley (Gate 8) with Home's own headline. Personal, kept.
            item(key = "surface") {
                val boats = ui.live.filter { it.kind == EventKind.DELIVERY || it.kind == EventKind.RIDE || it.kind == EventKind.TRAVEL }.map { e ->
                    SkyBoat(e.stepIndex?.let { i -> if (e.steps.size > 1) i / (e.steps.size - 1f) else 0.5f } ?: 0.5f, e.done, e.kind == EventKind.DELIVERY)
                }
                AttentionSurface(horizon, HorizonLayer.NOW, {
                    if (!calm.isEmpty) scope.launch { list.animateScrollToItem(list.layoutInfo.totalItemsCount.coerceAtMost(6).coerceAtLeast(0)) }
                }, sky = SkyState(ui.hour, ui.tide, 0, boats, sleepOn = ui.mode == AttentionMode.SLEEP),
                    blocked = blocked, live = true)
            }

            // Contract v2.3 #54 (wording approved by name, 5 Dec 2026): the first-day reveal, once, on the first evening. Counts only.
            firstDay?.let { f ->
                item(key = "first-day") {
                    DioSurface(modifier = Modifier.padding(top = DioSpace.gap)) {
                        Text(f.title, style = DioType.rowTitle, color = DioTheme.colors.ink)
                        Text(f.line, style = DioType.body, color = DioTheme.colors.inkSoft, modifier = Modifier.padding(top = DioSpace.tight))
                        TextButton(onClick = { vm.closeFirstDay() }, modifier = Modifier.defaultMinSize(minHeight = DioSpace.touch)) {
                            Text(com.riyo.app.domain.engine.FirstDayReveal.CLOSE, color = DioTheme.colors.teal)
                        }
                    }
                }
            }

            if (!quiet && !calm.isEmpty) {
                item(key = "now-header") {
                    DioSectionHeader("Now", trailing = calm.hint.takeIf { it != "Now" }?.let { h ->
                        { Text(h, style = DioType.caption, color = DioTheme.colors.inkSoft) }
                    })
                }
                val lines = if (expanded) calm.now else calm.shown
                lines.forEach { o ->
                    item(key = "now-${o.key}") {
                        if (o.kind == FlowKind.WAITING) WaitingObject(o.people) { p -> if (p.isConversation) nav.thread(p.threadId) else nav.notification(p.leadId) }
                        else CalmLine(o) { open(o) }
                    }
                }
                if (calm.more > 0) item(key = "now-more") {
                    TextButton(onClick = { expanded = !expanded }, modifier = Modifier.defaultMinSize(minHeight = DioSpace.touch)) {
                        Text(if (expanded) "Show less" else "+ ${calm.more} more", color = DioTheme.colors.teal)
                    }
                }
            }

            // One gentle entry to Dio: coming up, further ahead, open requests, approaching events and the signal live there.
            item(key = "more-in-dio") {
                Column(Modifier.padding(top = DioSpace.gap)) {
                    DioEntryRow(DioIcons.Explore, DioTheme.colors.teal, CalmHome.DIO_ENTRY_TITLE, CalmHome.dioEntryLine(calm)) { nav.tab(Routes.SPIO) }
                }
            }
            // A quiet Home stays sparse (Phase 3): nothing invented to fill the space.
            if (!quiet) {
                CalmHome.personalGlimpses(glimpses)?.takeIf { it.glimpses.isNotEmpty() }?.let { g ->
                    item(key = "life-signal") {
                        LifeSignal(g) { k -> nav.to(when (k) {
                            GlimpseKind.SPIO -> Routes.SPIO
                            GlimpseKind.SRIO -> Routes.SRIO
                            GlimpseKind.LIO -> Routes.LIO
                            GlimpseKind.TRIO -> Routes.TRIO
                        }) }
                    }
                }
                glimpses?.observation?.let { o -> item(key = "observation") { ObservationLine(o) } }
            }
            // B3 (Slice 0b): the way back to the signed Home is a developer tool, offered in debuggable builds only.
            if (signedHomeLinkAllowed) item(key = "show-signed") {
                TextButton(onClick = onShowSigned, modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = DioSpace.touch).padding(top = DioSpace.section)) {
                    Text(CalmHome.SHOW_SIGNED, style = DioType.caption, color = DioTheme.colors.inkSoft)
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = barHeight))
    }
    }
}

/**
 * One calm NOW line: the source app's icon and name, Riyo's words for what it is (never the message text) and when.
 * One tap opens it (the detail and thread screens carry Handled / Not important). ≥ 56dp, one button for TalkBack.
 */
@Composable
private fun CalmLine(o: FlowObject, onOpen: () -> Unit) {
    val c = DioTheme.colors
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = DioSpace.row).clip(DioShape.row).background(c.surface.copy(alpha = com.riyo.app.ui.design.LocalHomeGlass.current))
            .clickable(role = Role.Button, onClickLabel = "Open", onClick = onOpen)
            .semantics(mergeDescendants = true) { contentDescription = listOfNotNull(o.appName, o.title, o.detail, o.meta).joinToString(", ") }
            .padding(horizontal = DioSpace.inset, vertical = DioSpace.tight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (o.packageName != null) AppIcon(o.packageName, o.appName ?: "", DioSpace.touch * 0.67f)
        else Box(Modifier.size(DioSpace.touch * 0.67f).clip(CircleShape).background(c.green.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            RiyoLogo(LogoVariant.EMBLEM, height = DioSpace.touch * 0.37f)
        }
        Spacer(Modifier.width(DioSpace.gap))
        Column(Modifier.weight(1f)) {
            o.appName?.let { Text(it, style = DioType.caption, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Text(o.title, style = DioType.rowTitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(DioSpace.tight))
        Text(o.meta, style = DioType.caption, color = if (o.needsYou) c.orange else c.inkFaint, maxLines = 1)
    }
}
