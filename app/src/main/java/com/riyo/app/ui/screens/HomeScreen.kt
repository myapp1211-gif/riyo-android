package com.riyo.app.ui.screens

import android.service.notification.NotificationListenerService
import android.content.ComponentName
import com.riyo.app.service.ActiveNotificationCache
import com.riyo.app.service.RiyoNotificationListener
import com.riyo.app.domain.model.ReminderKind
import com.riyo.app.domain.model.Reminder
import com.riyo.app.domain.engine.Reminders
import com.riyo.app.domain.engine.ListenerHealth
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.Shield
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
    val settingsVm: SettingsViewModel = viewModel(factory = RiyoViewModels.Factory)
    val state by vm.state.collectAsStateWithLifecycle()
    val granted = rememberNotificationAccess()
    val context = LocalContext.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val snap = state.snapshot
    val snackbar = rememberSnackbar()
    val scope = rememberCoroutineScope()
    var laterOpen by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(AttentionFilter.ALL.name) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = top + 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "RIYO",
                            style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 4.sp),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { nav.to(Routes.HISTORY) }) { Icon(Icons.Outlined.History, "History") }
                        IconButton(onClick = { nav.to(Routes.INSIGHTS) }) { Icon(Icons.Outlined.Insights, "Insights") }
                        IconButton(onClick = { nav.to(Routes.PRIVACY) }) { Icon(Icons.Outlined.Shield, "Privacy Center") }
                    }
                    val name = state.userName.takeIf { it.isNotBlank() }?.let { ", $it" } ?: ""
                    Text("${state.greeting}$name", style = MaterialTheme.typography.headlineMedium)
                    ModeChip(state.mode) { m ->
                        vm.setMode(m) { changed -> scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(changed.confirmation) } }
                    }
                }
            }

            if (!granted) item { AccessCard(onTurnOn = { NotificationAccess.openSettings(context) }, onDemo = settingsVm::loadDemo, onWhy = { nav.to(Routes.ACCESS) }) }
            if (granted) {
                val health = ListenerHealth.check(true, RiyoNotificationListener.connected, state.lastCapturedAt, state.now)
                if (health != ListenerHealth.OK) item(key = "health") {
                    HealthCard(health) {
                        runCatching { NotificationListenerService.requestRebind(ComponentName(context, RiyoNotificationListener::class.java)) }
                    }
                }
            }
            if (state.showProfilePrompt) item(key = "profile-prompt") {
                ProfilePromptCard(onOpen = { vm.dismissProfilePrompt(); nav.to(Routes.PROFILE) }, onDismiss = vm::dismissProfilePrompt)
            }
            if (!state.processingEnabled) {
                item {
                    RiyoCard(onClick = { nav.to(Routes.PRIVACY) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.PauseCircle, null, tint = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.width(12.dp))
                            Text("Riyo is paused. Nothing new is being stored.", style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }

            if (snap != null) {
                // What matters, in one line.
                item { SectionLabel("Your attention", Modifier.padding(start = 2.dp, top = 4.dp)) }
                item {
                    RiyoCard(contentPadding = PaddingValues(24.dp)) {
                        Crossfade(snap.focus, label = "focus") { f ->
                            Column {
                                Text(f.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Normal)
                                f.detail?.let {
                                    Spacer(Modifier.height(6.dp))
                                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                val plan = snap.plan
                // Light filters: only when there is something to narrow, and never above NOW/TODAY/LATER in weight.
                if (plan.all.size >= 3 && plan.all.any { it.conversation != null }) {
                    item(key = "filters") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AttentionFilter.entries.forEach { f ->
                                FilterChip(selected = filter == f.name, onClick = { filter = f.name }, label = { Text(f.label) })
                            }
                        }
                    }
                }
                val show = AttentionFilter.valueOf(filter)
                if (plan.snoozed > 0) item(key = "snoozed") {
                    Text("${plan.snoozed} snoozed until later", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 2.dp))
                }
                bucket(AttentionBucket.NOW, plan[AttentionBucket.NOW].filter(show::matches), state.now, nav, vm, snackbar, scope, threadOf = plan::threadOf, reminderOf = state.reminders::get)
                bucket(
                    AttentionBucket.TODAY, plan[AttentionBucket.TODAY].filter(show::matches), state.now, nav, vm, snackbar, scope,
                    note = if (plan.movedToToday > 0 && show == AttentionFilter.ALL) "${plan.movedToToday} moved here from Now to keep Now short" else null,
                    threadOf = plan::threadOf, reminderOf = state.reminders::get,
                )
                val later = plan[AttentionBucket.LATER].filter(show::matches)
                if (later.isNotEmpty()) {
                    item(key = "later-header") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SectionLabel("Later · ${later.size}", Modifier.weight(1f).padding(start = 2.dp))
                            IconButton(onClick = { laterOpen = !laterOpen }) {
                                Icon(if (laterOpen) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    if (laterOpen) "Hide later items" else "Show later items")
                            }
                        }
                    }
                    if (laterOpen) {
                        items(later, key = { "a${it.id}" }) { n -> AttentionCard(n, state.now, nav, vm, snackbar, scope, plan.threadOf(n), state.reminders[n.id]) }
                    }
                }
            }

            // While you were away: one line, the Digest has the rest.
            item {
                AnimatedVisibility(visible = state.awayCount > 0) {
                    RiyoCard(onClick = { nav.tab(Routes.DIGEST) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("While you were away", style = MaterialTheme.typography.titleMedium)
                                Text("See what happened, Space by Space", style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            // Spaces with activity in the last 24 h (the Spaces tab shows all nine).
            val active = snap?.spaces?.filter { it.total > 0 }.orEmpty()
            if (active.isNotEmpty()) {
                item {
                    Row(verticalAlignment = Alignment.Bottom) {
                        SectionLabel("Spaces · last 24 hours", Modifier.weight(1f).padding(start = 2.dp))
                        TextButton(onClick = { nav.tab(Routes.SPACES) }) { Text("All Spaces") }
                    }
                }
                items(active.chunked(2), key = { row -> row.joinToString { it.id } }) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { s -> SpaceCard(s, Modifier.weight(1f)) { nav.space(s.id) } }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            item {
                Text(
                    "Your phone receives everything.\nRiyo helps you decide what deserves your attention.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                    textAlign = TextAlign.Center,
                )
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

private fun LazyListScope.bucket(
    b: AttentionBucket,
    list: List<RiyoNotification>,
    now: Long,
    nav: Nav,
    vm: HomeViewModel,
    snackbar: SnackbarHostState,
    scope: CoroutineScope,
    note: String? = null,
    threadOf: (RiyoNotification) -> EventThread? = { null },
    reminderOf: (Long) -> Reminder? = { null },
) {
    if (list.isEmpty()) return
    item(key = "h-${b.name}") {
        Column {
            Row(verticalAlignment = Alignment.Bottom) {
                SectionLabel(b.label, Modifier.padding(start = 2.dp))
                Text("  ${b.hint}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp))
            }
            note?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 2.dp, bottom = 6.dp))
            }
        }
    }
    items(list, key = { "a${it.id}" }) { n -> AttentionCard(n, now, nav, vm, snackbar, scope, threadOf(n), reminderOf(n.id)) }
}

/**
 * One thing that deserves attention: what it is, why it is here, and two honest actions.
 * Shows Riyo's reading (the event) first and the raw notification text only as a fallback.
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
) {
    val safety = AttentionPlanner.isSafetyCritical(n)
    RiyoCard(onClick = { nav.notification(n.id) }, contentPadding = PaddingValues(start = 16.dp, top = 14.dp, end = 8.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Box {
                AppIcon(n.packageName, n.appName, 32.dp)
                if (safety) Box(Modifier.align(Alignment.BottomEnd).size(10.dp).clip(CircleShape).background(LocalRiyoColors.current.critical))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                // Chats read as "who — what": "Sales Team" then "Client meeting moved to 3 PM".
                // Bank SMS also have a "sender": for money events Riyo's reading ("₹45,000 debited") reads better.
                val conv = n.conversation?.takeIf { n.event?.type?.isFinancial != true }
                Text(
                    conv?.name ?: n.event?.title ?: n.title.ifBlank { n.appName },
                    style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                val detail = if (conv != null) n.text.takeIf { it.isNotBlank() }
                else n.event?.let { eventSummary(it).removePrefix(it.title).removePrefix(" · ") }?.takeIf { it.isNotBlank() }
                    ?: n.text.takeIf { it.isNotBlank() && it != n.title }
                detail?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                // One event, several notifications: say so once instead of listing them all.
                thread?.let {
                    Text("${it.summary.substringBeforeLast(" · ")} · ${it.updates - 1} earlier update${if (it.updates == 2) "" else "s"}",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                // Your reminder on it, if any.
                reminder?.let { r ->
                    Text(
                        when {
                            r.isDue(now) -> "⏰ You asked to be reminded"
                            r.kind == ReminderKind.SNOOZE -> "Snoozed until ${formatTime(r.remindAt)}"
                            else -> "⏰ Reminder at ${formatTime(r.remindAt)}"
                        },
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(top = 4.dp),
                    )
                }
                // Why it is here, in two short phrases (full explanation on the detail screen).
                Text(Explainer.explain(n, now, thread = thread).oneLine, style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                val from = n.sender?.takeIf { conv?.isGroup == true }?.let { " · $it" } ?: ""
                Text("${n.appName}$from · ${formatTime(n.postedAt)}", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            CardMenu(n, now, vm, nav, snackbar, scope, reminder)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = {
                vm.notImportant(n.id)
                scope.launch { snackbar.showSnackbar("Got it. Riyo will rank ${n.sender ?: n.appName} lower over time") }
            }) { Text("Not important") }
            TextButton(onClick = {
                vm.done(n.id)
                scope.launch {
                    val r = snackbar.showSnackbar("Handled. It stays in History", actionLabel = "Undo", withDismissAction = true)
                    if (r == SnackbarResult.ActionPerformed) vm.undo(n.id)
                }
            }) {
                Icon(Icons.Outlined.Check, null, Modifier.size(18.dp).padding(end = 2.dp))
                Text("Handled")
            }
        }
    }
}

@Composable
private fun AccessCard(onTurnOn: () -> Unit, onDemo: () -> Unit, onWhy: () -> Unit) {
    RiyoCard {
        Text("Riyo can't see notifications yet", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            "Turn on Notification access so Riyo can organize what arrives from now on. Or explore with sample data first; it goes through the same on-device pipeline.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = onTurnOn) { Text("Turn on") }
            OutlinedButton(onClick = onDemo) { Text("Try sample data") }
        }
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
    val needs = s.needsAttention > 0
    RiyoCard(modifier = modifier, onClick = onClick, contentPadding = PaddingValues(16.dp)) {
        if (s.custom != null) CustomSpaceBadge(s.custom, 36.dp) else CategoryBadge(s.space!!, 36.dp)
        Spacer(Modifier.height(12.dp))
        Text(s.label, style = MaterialTheme.typography.titleSmall)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
            if (needs) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(LocalRiyoColors.current.critical))
                Spacer(Modifier.width(6.dp))
            }
            Text(
                s.attentionLine,
                style = MaterialTheme.typography.labelLarge,
                color = if (needs) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        if (s.total > 0) {
            (listOf(s.notificationsLine) + s.stats.map { it.text }).forEach { line ->
                Text(line, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            Text("0 new items", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        s.latestAt?.let { t ->
            Spacer(Modifier.height(8.dp))
            Text(
                "Latest activity · ${latestTime(t)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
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
 * The current attention mode, and the only place to switch it. A mode changes how Riyo treats
 * attention inside Riyo; it does not silence the phone or change Do Not Disturb.
 */
@Composable
private fun ModeChip(current: com.riyo.app.domain.model.AttentionMode, onPick: (com.riyo.app.domain.model.AttentionMode) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.padding(top = 6.dp)) {
        AssistChip(
            onClick = { open = true },
            label = { Text(current.label) },
            trailingIcon = { Icon(Icons.Outlined.ExpandMore, null, Modifier.size(18.dp)) },
            modifier = Modifier.semantics { contentDescription = "Attention mode: ${current.label}. Change mode" },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            com.riyo.app.domain.model.AttentionMode.entries.forEach { m ->
                DropdownMenuItem(
                    text = {
                        Column(Modifier.padding(vertical = 4.dp)) {
                            Text(m.label, style = MaterialTheme.typography.titleSmall)
                            Text(m.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    trailingIcon = if (m == current) ({ Icon(Icons.Outlined.Check, "Current mode") }) else null,
                    onClick = { open = false; onPick(m) },
                )
            }
        }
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
        IconButton(onClick = { open = true }) { Icon(Icons.Outlined.MoreVert, "More actions") }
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
                DropdownMenuItem(text = { Text(if (on) "Stop prioritizing ${n.sender}" else "Prioritize ${n.sender}") },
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
