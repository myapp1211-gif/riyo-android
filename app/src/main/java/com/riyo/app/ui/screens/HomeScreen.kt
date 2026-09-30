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
import com.riyo.app.domain.engine.ListenerHealth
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
 * Home answers one question: "what deserves my attention?"
 * NOW → TODAY → LATER first (with ✓ and "Not important" on each item), then Spaces.
 * It is a dashboard, not an inbox: only open attention items appear, never raw notification lists
 * or volume counters.
 */
@Composable
fun HomeScreen(nav: Nav) {
    val vm: HomeViewModel = viewModel(factory = RiyoViewModels.Factory)
    val experiment by vm.activeExperiment.collectAsStateWithLifecycle()
    val settingsVm: SettingsViewModel = viewModel(factory = RiyoViewModels.Factory)
    val state by vm.state.collectAsStateWithLifecycle()
    val uiRaw by vm.ui.collectAsStateWithLifecycle()
    val granted = rememberNotificationAccess()
    val context = LocalContext.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val snackbar = rememberSnackbar()
    val scope = rememberCoroutineScope()
    var waitingOpen by rememberSaveable { mutableStateOf(false) }
    val health = ListenerHealth.check(granted, RiyoNotificationListener.connected, state.lastCapturedAt, state.now)
    val ui = uiRaw.copy(protection = HomeUiModel.protection(state.processingEnabled, granted, health))
    val plan = state.snapshot?.plan
    fun changeMode(m: com.riyo.app.domain.model.AttentionMode) {
        vm.setMode(m) { changed -> scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(changed.confirmation) } }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = RiyoSpacing.gutter, end = RiyoSpacing.gutter, top = top + RiyoSpacing.s, bottom = RiyoSpacing.xxl),
            verticalArrangement = Arrangement.spacedBy(RiyoSpacing.s),
        ) {
            // 1. Header: who, and three quiet controls.
            item(key = "header") {
                HomeHeader(state.greeting, state.userName, state.mode, ui.protection,
                    onMode = { changeMode(it) }, onHistory = { nav.to(Routes.HISTORY) },
                    onProtection = { nav.to(if (ui.protection == Protection.ON || ui.protection == Protection.PAUSED) Routes.PRIVACY else Routes.ACCESS) })
            }
            // Only when something is actually wrong with Riyo's ability to help.
            if (!granted) item(key = "access") { AccessCard(onTurnOn = { NotificationAccess.openSettings(context) }, onDemo = settingsVm::loadDemo, onWhy = { nav.to(Routes.ACCESS) }) }
            if (granted && health != ListenerHealth.OK) item(key = "health") {
                HealthCard(health) { runCatching { NotificationListenerService.requestRebind(ComponentName(context, RiyoNotificationListener::class.java)) } }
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
            if (state.showProfilePrompt) item(key = "profile-prompt") {
                ProfilePromptCard(onOpen = { vm.dismissProfilePrompt(); nav.to(Routes.PROFILE) }, onDismiss = vm::dismissProfilePrompt)
            }
            experiment?.let { e ->
                item(key = "experiment") {
                    Text("Experiment: ${e.title} · day ${e.dayNumber(java.time.LocalDate.now())} of ${e.durationDays}",
                        style = MaterialTheme.typography.bodySmall, color = RiyoTheme.colors.textMuted,
                        modifier = Modifier.padding(horizontal = 4.dp).clickable { nav.to(Routes.SRIO) })
                }
            }

            if (!ui.loaded) {
                item(key = "loading") { RiyoSkeleton(height = 180.dp) }
                return@LazyColumn
            }

            // 2. The Attention Center: "Do I need to do anything right now?"
            item(key = "center") { AttentionCenter(ui) }
            items(ui.urgent, key = { "u${it.lead.id}" }) { h ->
                AttentionCard(h.lead, state.now, nav, vm, snackbar, scope, plan?.threadOf(h.lead), state.reminders[h.lead.id], h.thread)
            }
            if (ui.waiting.isNotEmpty()) {
                item(key = "waiting-header") {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(RiyoRadius.medium)).clickable { waitingOpen = !waitingOpen }
                        .padding(vertical = RiyoSpacing.xs, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Waiting, not urgent", style = MaterialTheme.typography.titleMedium, color = RiyoTheme.colors.textPrimary)
                            Text("${ui.waiting.size} ${if (ui.waiting.size == 1) "item" else "items"} for today or later",
                                style = MaterialTheme.typography.bodySmall, color = RiyoTheme.colors.textSecondary)
                        }
                        Icon(if (waitingOpen) RiyoIcons.ChevronUp else RiyoIcons.ChevronDown, if (waitingOpen) "Hide" else "Show",
                            tint = RiyoTheme.colors.textMuted)
                    }
                }
                if (waitingOpen) items(ui.waiting, key = { "w${it.lead.id}" }) { h ->
                    AttentionCard(h.lead, state.now, nav, vm, snackbar, scope, plan?.threadOf(h.lead), state.reminders[h.lead.id], h.thread)
                }
            }
            // 3. Held quietly (only with real held items).
            ui.held?.let { h -> item(key = "held") { HeldCard(h) { nav.space(VirtualCategory.FILTERED) } } }
            // 4. Attention impact (only real, non-zero facts).
            ui.impact?.let { i -> item(key = "impact") { ImpactCard(i) } }
            // 5. Quick actions (only modes that exist).
            if (ui.actions.isNotEmpty()) item(key = "actions") {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = RiyoSpacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
                    ui.actions.forEach { a ->
                        RiyoChip(a.label, false, onClick = { changeMode(a.mode) },
                            glyph = when (a.mode) {
                                com.riyo.app.domain.model.AttentionMode.FOCUS -> RiyoGlyphs.Insight
                                com.riyo.app.domain.model.AttentionMode.SLEEP -> RiyoGlyphs.Quiet
                                else -> RiyoGlyphs.Home
                            })
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

/** Greeting on the left; Mode, History and Protection as compact icon buttons on the right. */
@Composable
private fun HomeHeader(
    greeting: String, name: String, mode: com.riyo.app.domain.model.AttentionMode, protection: Protection,
    onMode: (com.riyo.app.domain.model.AttentionMode) -> Unit, onHistory: () -> Unit, onProtection: () -> Unit,
) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(if (name.isNotBlank()) "Hello, $name" else greeting, style = MaterialTheme.typography.headlineSmall, color = c.textPrimary,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
            Text(if (name.isNotBlank() && greeting != "Hello") "$greeting · ${mode.label} mode" else "${mode.label} mode",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
        ModeButton(mode, onMode)
        RiyoIconButton(RiyoGlyphs.History, "History", onClick = onHistory)
        RiyoIconButton(if (protection == Protection.ON) RiyoGlyphs.Safety else RiyoGlyphs.Important, "Protection: ${protection.label}",
            tint = if (protection == Protection.ON) c.teal else c.attention, onClick = onProtection)
    }
}

/**
 * The Attention Center. Quiet: a calm dark surface that makes it easy to put the phone down.
 * Active: the same surface, with a warm accent and the count of what needs you now.
 */
@Composable
private fun AttentionCenter(ui: HomeUiState) {
    val c = RiyoTheme.colors
    val active = ui.mood == AttentionMood.ACTIVE
    val accent by androidx.compose.animation.animateColorAsState(if (active) c.sun else c.aqua,
        androidx.compose.animation.core.tween(com.riyo.app.ui.theme.RiyoMotion.LONG), label = "accent")
    val shape = RoundedCornerShape(RiyoRadius.hero)
    Box(
        Modifier.fillMaxWidth().clip(shape)
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(c.command, c.commandEnd)))
            .border(1.dp, accent.copy(alpha = 0.18f), shape)
            .semantics(mergeDescendants = true) {},
    ) {
        // Ambient light, never a badge.
        Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Brush.radialGradient(
            listOf(accent.copy(alpha = if (active) 0.28f else 0.16f), androidx.compose.ui.graphics.Color.Transparent),
            center = androidx.compose.ui.geometry.Offset(900f, -60f), radius = 700f)))
        Column(Modifier.padding(horizontal = RiyoSpacing.xl, vertical = RiyoSpacing.xxl)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
                Spacer(Modifier.width(RiyoSpacing.xs))
                Text(if (active) "Needs your attention" else "All clear", style = MaterialTheme.typography.labelMedium, color = c.onCommandMuted)
            }
            Spacer(Modifier.height(RiyoSpacing.s))
            Crossfade(ui.headline, label = "headline") { h ->
                Text(h, style = MaterialTheme.typography.headlineMedium, color = c.onCommand)
            }
            ui.subline?.let {
                Spacer(Modifier.height(RiyoSpacing.xs))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = c.onCommandMuted)
            }
        }
    }
}

/** Lower-priority activity Riyo is keeping out of attention. Never "blocked": Android still delivered it. */
@Composable
private fun HeldCard(h: HeldActivity, onPeek: () -> Unit) {
    val c = RiyoTheme.colors
    RiyoSurface {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RiyoIconTile(RiyoGlyphs.Quiet, c.olive, size = 44.dp)
            Spacer(Modifier.width(RiyoSpacing.s))
            Column(Modifier.weight(1f)) {
                Text("${h.count} ${if (h.count == 1) "item" else "items"} held quietly", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Text(if (h.heldByMode > 0) "Kept out of your attention, ${h.heldByMode} by your current mode." else "Non-urgent activity is being kept out of your attention.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
            TextButton(onClick = onPeek) { Text("Peek") }
        }
    }
}

/** Today's facts. "Stayed out of your attention", never "saved"; time only from the behaviour baseline. */
@Composable
private fun ImpactCard(i: AttentionImpact) {
    val c = RiyoTheme.colors
    RiyoSurface {
        Row(verticalAlignment = Alignment.Top) {
            RiyoIconTile(RiyoGlyphs.Pattern, c.teal, size = 44.dp)
            Spacer(Modifier.width(RiyoSpacing.s))
            Column(Modifier.weight(1f)) {
                Text("Today", style = MaterialTheme.typography.labelMedium, color = c.textMuted)
                if (i.keptOutToday > 0) Text(HomeUiModel.keptOutLine(i.keptOutToday), style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                i.belowUsualMs?.let { Text(HomeUiModel.belowUsualLine(it, i.dayType), style = MaterialTheme.typography.bodyMedium, color = c.textPrimary) }
            }
        }
    }
}

/** The current mode as a compact icon button with the full menu (a mode changes Riyo, not the phone). */
@Composable
private fun ModeButton(current: com.riyo.app.domain.model.AttentionMode, onPick: (com.riyo.app.domain.model.AttentionMode) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        RiyoIconButton(if (current == com.riyo.app.domain.model.AttentionMode.NORMAL) RiyoGlyphs.Notification else RiyoGlyphs.Quiet,
            "Attention mode: ${current.label}. Change mode", tint = if (current == com.riyo.app.domain.model.AttentionMode.NORMAL) null else RiyoTheme.colors.teal) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            com.riyo.app.domain.model.AttentionMode.entries.forEach { m ->
                DropdownMenuItem(
                    text = {
                        Column(Modifier.padding(vertical = 4.dp)) {
                            Text(m.label, style = MaterialTheme.typography.titleSmall)
                            Text(m.description, style = MaterialTheme.typography.bodySmall, color = RiyoTheme.colors.textSecondary)
                        }
                    },
                    trailingIcon = if (m == current) ({ Icon(RiyoIcons.Check, "Current mode") }) else null,
                    onClick = { open = false; onPick(m) },
                )
            }
        }
    }
}

/**
 * A THREAD CARD: one person, one conversation, or one thing that deserves attention, however many
 * notifications it took. Shoulder-safe: built only from [ThreadSummary] (app, who/where, how many,
 * when, how important, why), never the message text. Tap to open the thread and read it.
 */
@Composable
private fun AttentionCard(
    n: RiyoNotification,
    now: Long,
    nav: Nav,
    vm: HomeViewModel,
    snackbar: SnackbarHostState,
    scope: CoroutineScope,
    /** The real-world event this is the latest update of ("Package delivery · Out for delivery · 3 updates"). */
    thread: EventThread? = null,
    reminder: Reminder? = null,
    /** The attention thread [n] leads (its active notifications). */
    at: AttentionThread = AttentionThread(ThreadResolver.threadId(n), n, listOf(n)),
) {
    val summary = ThreadSummary.of(at, now, ::formatTime, thread)
    RiyoThreadCard(
        summary = summary,
        packageName = n.packageName,
        level = at.level,
        count = at.count,
        onOpen = { if (at.count > 1 || at.isConversation) nav.thread(at.id) else nav.notification(n.id) },
        reminderLine = reminder?.let { r ->
            when {
                r.isDue(now) -> "You asked to be reminded"
                r.kind == ReminderKind.SNOOZE -> "Snoozed until ${formatTime(r.remindAt)}"
                else -> "Reminder at ${formatTime(r.remindAt)}"
            }
        },
        menu = { CardMenu(n, now, vm, nav, snackbar, scope, reminder) },
        onNotImportant = {
            vm.notImportantThread(at)
            scope.launch { snackbar.showSnackbar("Got it. Riyo will rank ${PrivacyPresentationPolicy.mask(n.sender ?: n.appName)} lower over time") }
        },
        onHandled = {
            vm.doneThread(at)
            scope.launch {
                val r = snackbar.showSnackbar(if (at.count > 1) "Handled ${at.count} notifications. They stay in History" else "Handled. It stays in History",
                    actionLabel = "Undo", withDismissAction = true)
                if (r == SnackbarResult.ActionPerformed) vm.undoThread(at)
            }
        },
    )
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
            DropdownMenuItem(text = { Text("Details & move to Space") }, onClick = { open = false; nav.notification(n.id) })
        }
    }
}

/** Shown only when Riyo may be missing notifications, with the one fix that helps. */
@Composable
private fun HealthCard(health: ListenerHealth, onReconnect: () -> Unit) {
    RiyoCard {
        Text(health.title, style = MaterialTheme.typography.titleMedium)
        Text(health.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onReconnect, contentPadding = PaddingValues(0.dp)) { Text("Reconnect") }
    }
}

/** A one-time nudge: personalisation starts with a few people and apps you choose. */
@Composable
private fun ProfilePromptCard(onOpen: () -> Unit, onDismiss: () -> Unit) {
    RiyoCard(onClick = onOpen) {
        Text("Tell Riyo who matters", style = MaterialTheme.typography.titleMedium)
        Text("Pick the people and apps that should always reach you. Riyo still reads each message.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row {
            TextButton(onClick = onOpen, contentPadding = PaddingValues(0.dp)) { Text("Choose") }
            Spacer(Modifier.width(12.dp))
            TextButton(onClick = onDismiss, contentPadding = PaddingValues(0.dp)) { Text("Not now") }
        }
    }
}
