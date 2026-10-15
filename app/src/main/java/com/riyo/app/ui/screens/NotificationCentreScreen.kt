package com.riyo.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.service.ActiveNotificationCache
import com.riyo.app.ui.CentreViewModel
import com.riyo.app.ui.HomeViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.Routes
import com.riyo.app.ui.SettingsViewModel
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.formatTime
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIcons
import com.riyo.app.ui.design.RiyoSettingsRow
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.launch

/**
 * THE RIYO CENTRE: everything Riyo is doing behind the scenes, one tap from Riyo's glyph. Not a sixth world: the place
 * for what Riyo kept for you (In Riyo), today, search, history, its suggestions, what it learned, and the controls
 * (rules, modes, settings). Every entry is an existing screen; this only gathers them. Rows show who, app and when,
 * never the message.
 */
@Composable
fun NotificationCentreScreen(nav: Nav) {
    val vm: CentreViewModel = viewModel(factory = RiyoViewModels.Factory)
    val home: HomeViewModel = viewModel(factory = RiyoViewModels.Factory)
    val settingsVm: SettingsViewModel = viewModel(factory = RiyoViewModels.Factory)
    val s by vm.state.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val gaps by vm.gaps.collectAsStateWithLifecycle()
    val homeUi by home.ui.collectAsStateWithLifecycle()
    val prefs by settingsVm.settings.collectAsStateWithLifecycle()
    val priorityOffer by home.priorityOffer.collectAsStateWithLifecycle()
    val riyoOnlyOffer by home.riyoOnlyOffer.collectAsStateWithLifecycle()
    // Contract v4 Decision 11: Riyo's suggestions live here only (not in Rules).
    val learning: com.riyo.app.ui.LearningViewModel = viewModel(factory = RiyoViewModels.Factory)
    val prioritySuggestions by learning.prioritySuggestions.collectAsStateWithLifecycle()
    val moveSuggestions by learning.suggestions.collectAsStateWithLifecycle()
    // The offer for a chat app is worked out from what you did (usage access); refreshed whenever you come here.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { home.reconcileSeen(); onPauseOrDispose { } }
    val context = LocalContext.current
    val c = RiyoTheme.colors
    val snackbar = rememberSnackbar()
    val scope = rememberCoroutineScope()
    var todayAll by rememberSaveable { mutableStateOf(false) }
    fun say(msg: String, undo: (() -> Unit)? = null) = scope.launch {
        snackbar.currentSnackbarData?.dismiss()
        if (snackbar.showSnackbar(msg, actionLabel = if (undo != null) "Undo" else null, withDismissAction = undo != null) == SnackbarResult.ActionPerformed) undo?.invoke()
    }
    fun openRelayed(n: RiyoNotification) {
        vm.opened(n)
        if (ActiveNotificationCache.open(context, n.key, n.packageName) == ActiveNotificationCache.OpenResult.UNAVAILABLE) nav.notification(n.id)
    }

    RiyoScaffold(title = "Riyo Centre", onBack = nav::back, snackbar = snackbar,
        subtitle = "Everything Riyo is doing for you, behind the scenes.") {
        item(key = "search") {
            OutlinedTextField(
                value = query, onValueChange = { vm.query.value = it }, singleLine = true,
                placeholder = { Text("Search people, apps or words") },
                leadingIcon = { Icon(RiyoIcons.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { vm.query.value = "" }) { Icon(RiyoIcons.Close, "Clear search") } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(com.riyo.app.ui.theme.RiyoRadius.pill),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (!s.loaded) return@RiyoScaffold
        val view = s.view ?: return@RiyoScaffold

        // Searching: results only.
        if (query.isNotBlank()) {
            item(key = "results-label") { SrioLabel(if (s.results.isEmpty()) "No matches for “${query.trim()}”" else "${s.results.size} found") }
            s.results.forEach { n -> item(key = "r${n.id}") { CentreRow(n) { nav.notification(n.id) } } }
            return@RiyoScaffold
        }

        // IN RIYO: what Riyo moved out of your phone's shade and you haven't seen.
        item(key = "in-riyo-label") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { SrioLabel("In Riyo", if (view.inRiyoCount > 0) "${view.inRiyoCount} waiting" else null) }
                if (view.inRiyo.isNotEmpty()) TextButton(onClick = { vm.clearAll(view.inRiyo) }) { Text("Clear all", color = c.teal) }
            }
        }
        if (view.inRiyo.isEmpty()) item(key = "in-riyo-none") {
            Text("Nothing waiting. What Riyo moves out of your notification shade waits here until you see it.",
                style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(horizontal = 4.dp))
        } else view.inRiyo.forEach { g ->
            item(key = "g${g.pkg}") {
                RiyoCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(g.pkg, g.appName, 32.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(g.appName, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                            Text("${g.items.size} waiting · latest ${formatTime(g.latestAt)}", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                        }
                        TextButton(onClick = { vm.clear(g.pkg, g.items.map { it.id }) }) { Text("Clear", color = c.textSecondary) }
                    }
                    g.items.take(8).forEach { n -> CentreLine(n) { openRelayed(n) } }
                    if (g.items.size > 8) Text("and ${g.items.size - 8} more", style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }

        // SUGGESTIONS: what Riyo would change for you, one tap, always undoable. Never on Home.
        val shadeOffer = prefs?.autoClearNoise == false && "shade_offer" !in prefs?.noticedDeclined.orEmpty()
        // A14 §2.9: the one-time relay notice. Until it is acknowledged nothing is relayed by default.
        val relayNotice = prefs?.let { it.relayOnSince == null && "relay_notice" !in it.noticedDeclined } == true
        // A14 §2.10: once, after the switch-on, a user-initiated one-tap guide to Riyo's own alert-channel page.
        val dndGuide = prefs?.let { it.relayOnSince != null && "relay_dnd_guide" !in it.noticedDeclined } == true
        val suggestionCount = listOf(priorityOffer, riyoOnlyOffer != null, shadeOffer, relayNotice, dndGuide, homeUi.noticed != null, homeUi.noticed == null && homeUi.digestOffer != null,
            homeUi.billQuestion != null).count { it } + prioritySuggestions.size + moveSuggestions.size
        if (suggestionCount > 0) item(key = "suggestions-label") { SrioLabel("Suggestions", "$suggestionCount") }
        // One bill, many apps (approved 2026-10-04): when Riyo can't tell, it asks once and remembers the answer.
        homeUi.billQuestion?.let { q ->
            item(key = "bill-question-${q.first.id}-${q.second.id}") {
                SuggestionCompact(q.title, q.line, "Same bill", onAccept = { home.answerBill(q, true); say("Riyo will show it once") },
                    onDecline = { home.answerBill(q, false); say("Riyo will keep them apart") }, provenance = q.evidence, declineLabel = "Different")
            }
        }
        prioritySuggestions.forEach { p ->
            item(key = "learned-priority-${p.packageName}|${p.key}") {
                SuggestionCompact(p.question, p.appName, "Yes", onAccept = { learning.acceptPriority(p) }, onDecline = { learning.declinePriority(p) }, provenance = p.evidence)
            }
        }
        moveSuggestions.forEach { m ->
            item(key = "learned-move-${m.packageName}|${m.toSpaceId}") {
                SuggestionCompact(m.question, "Riyo noticed you keep moving these. Nothing changes unless you say so.", "Always do this",
                    onAccept = { learning.accept(m) }, onDecline = { learning.decline(m) }, provenance = "From your own moves on this phone. Nothing changes unless you say so.")
            }
        }
        if (relayNotice) item(key = "relay-notice") {
            SuggestionCompact(RelayNotice.TITLE, RelayNotice.BODY, RelayNotice.ACCEPT,
                onAccept = { home.acknowledgeRelayNotice(); say("New notifications now go to Riyo") },
                onDecline = { home.declineNoticedKey("relay_notice") })
        }
        if (dndGuide) item(key = "relay-dnd-guide") {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            SuggestionCompact(RelayNotice.DND_TITLE, RelayNotice.DND_BODY, RelayNotice.DND_ACTION,
                onAccept = { home.declineNoticedKey("relay_dnd_guide")
                    com.riyo.app.service.AccessReader.openChannelSettings(ctx, ctx.packageName, com.riyo.app.service.RelayPoster.CHANNEL_ALERT) },
                onDecline = { home.declineNoticedKey("relay_dnd_guide") })
        }
        if (priorityOffer) item(key = "priority-offer") {
            SuggestionCompact("Who should reach you at once?", "Riyo moves your notifications out of the shade and tells you about them. " +
                "Tick the people and chats who should alert you right away; everyone else waits, bundled, one quiet line per app.",
                "Choose people", onAccept = { nav.to(Routes.settings(SettingsSection.PRIORITY)) }, onDecline = { home.declineNoticedKey("priority_offer") })
        }
        riyoOnlyOffer?.let { (pkg, appName) ->
            item(key = "riyo-only-$pkg") {
                SuggestionCompact("Keep $appName messages in Riyo?", "New $appName notifications leave your phone's notification shade and wait here; " +
                    "Riyo tells you about them. Opening $appName clears them here too. Calls, codes and money always stay on your phone.",
                    "Keep in Riyo", onAccept = { home.setRiyoOnly(pkg, true); home.riyoOnlyOffer.value = null; say("$appName now lives in Riyo") { home.setRiyoOnly(pkg, false) } },
                    onDecline = { home.declineNoticedKey("riyo_only:$pkg"); home.riyoOnlyOffer.value = null })
            }
        }
        if (shadeOffer) item(key = "shade-offer") {
            SuggestionCompact("Clear what you've seen here from your phone?", "Once you open something in Riyo, mark it Handled, or its order or trip finishes, " +
                "its notification leaves your phone's shade. Codes, money, security, calls and anything still needing you always stay.",
                "Turn on", onAccept = { settingsVm.setAutoClearNoise(true); say("Done") { settingsVm.setAutoClearNoise(false) } },
                onDecline = { home.declineNoticedKey("shade_offer") })
        }
        homeUi.noticed?.let { n ->
            item(key = "noticed-${n.key}") {
                SuggestionCompact(n.line, n.title, n.action, onAccept = {
                    home.acceptNoticed(n)
                    say(if (n.kind == com.riyo.app.domain.engine.NoticedKind.ALWAYS_THROUGH) "Done. They'll always reach you" else "Done. ${n.appName} will be held quietly") { home.undoNoticed(n) }
                }, onDecline = { home.declineNoticed(n) }, provenance = n.evidence)
            }
        }
        if (homeUi.noticed == null) homeUi.digestOffer?.let { hours ->
            item(key = "digest-offer") {
                val canPost = rememberCanPost()
                DigestOfferCard(hours, onTurnOn = {
                    home.enableDigest(hours)
                    say(if (canPost()) "Calm summary on: ${com.riyo.app.domain.engine.DigestTimes.label(hours)}" else "Calm summary on. Allow Riyo's notifications in Permissions to receive it")
                }, onNotNow = { home.declineDigest() }, basisDays = homeUi.digestBasisDays)
            }
        }

        // TODAY: what arrived in the last 24 hours (newest first).
        item(key = "today-label") { SrioLabel("Today", if (view.today.isNotEmpty()) "${view.todayTotal}" else null) }
        val today = if (todayAll) view.today else view.today.take(5)
        if (view.today.isEmpty()) item(key = "today-none") {
            Text("Nothing has arrived in the last 24 hours.", style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(horizontal = 4.dp))
        } else today.forEach { n -> item(key = "t${n.id}") { CentreRow(n) { nav.notification(n.id) } } }
        if (!todayAll && view.today.size > 5) item(key = "today-more") {
            TextButton(onClick = { todayAll = true }) { Text("Show all ${view.today.size}", color = c.teal) }
        }
        // The cap note belongs to the full list: shown only once "Show all" is open (owner decision).
        if (view.todayCapped && todayAll) item(key = "today-cap") {
            TodayCapNote(total = view.todayTotal, shown = view.today.size, expanded = todayAll) { nav.to(Routes.HISTORY) }
        }

        // Decision 9: when Riyo couldn't see (30 min or more). The interval only, never what was missed.
        if (gaps.isNotEmpty()) {
            item(key = "gaps-label") { SrioLabel("When Riyo couldn't see", "${gaps.size}") }
            gaps.take(10).forEach { p ->
                item(key = "gap${p.id}") {
                    Text(com.riyo.app.domain.engine.Visibility.noticeText(p, ::dayAndTime), style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary, modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                }
            }
        }

        // EXPLORE and CONTROL: existing screens, gathered.
        item(key = "explore") {
            SrioLabel("Riyo")
            RiyoCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(com.riyo.app.ui.theme.RiyoSpacing.xs)) {
                // Phase 2C-1 (M1): pull-only entry; no badge, no count, nothing that changes when a week is ready.
                RiyoSettingsRow(RiyoGlyphs.Insight, c.teal, "Your week", com.riyo.app.domain.mirror.MirrorText.HEADER) { nav.to(Routes.MIRROR) }
                RiyoSettingsRow(RiyoGlyphs.History, c.deepTeal, "History", "Handled, expired and kept quietly") { nav.to(Routes.HISTORY) }
                RiyoSettingsRow(RiyoGlyphs.Insight, c.teal, "What Riyo learned", "Your habits, the people you answer, and Forget") { nav.to(Routes.LEARNED) }
            }
        }
        item(key = "control") {
            SrioLabel("Control")
            RiyoCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(com.riyo.app.ui.theme.RiyoSpacing.xs)) {
                RiyoSettingsRow(RiyoGlyphs.Handled, c.terracotta, "Rules", "Your rules, recent changes and undo") { nav.to(Routes.LEARNING) }
                RiyoSettingsRow(RiyoGlyphs.Quiet, c.sun, "Modes", "Normal, Work, Focus, Sleep, Weekend") { nav.to(Routes.MODES) }
                RiyoSettingsRow(RiyoGlyphs.Data, c.brown, "Settings", "Everything you can change, in one place") { nav.to(Routes.SETTINGS) }
            }
        }
    }
}

/** One line inside an app group: who and when (never the message). */
@Composable
private fun CentreLine(n: RiyoNotification, onOpen: () -> Unit) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth().padding(top = 8.dp).clickable(role = Role.Button, onClickLabel = "Open in ${n.appName}", onClick = onOpen)
        .semantics(mergeDescendants = true) { contentDescription = "${PrivacyPresentationPolicy.identity(n)}, ${PrivacyPresentationPolicy.kind(n)}, ${formatTime(n.postedAt)}" }
        .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(PrivacyPresentationPolicy.identity(n), style = MaterialTheme.typography.bodyLarge, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(PrivacyPresentationPolicy.kind(n) + " · " + formatTime(n.postedAt), style = MaterialTheme.typography.bodySmall, color = c.textMuted)
    }
}

/** A row in Today or the search results: the source app, who, what kind, when. */
@Composable
private fun CentreRow(n: RiyoNotification, onOpen: () -> Unit) {
    val c = RiyoTheme.colors
    RiyoCard(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(n.packageName, n.appName, 28.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(PrivacyPresentationPolicy.identity(n), style = MaterialTheme.typography.bodyLarge, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${n.appName} · ${PrivacyPresentationPolicy.kind(n)}", style = MaterialTheme.typography.bodySmall, color = c.textMuted, maxLines = 1)
            }
            Text(latestTime(n.postedAt), style = MaterialTheme.typography.labelSmall, color = c.textMuted)
        }
    }
}

/**
 * Riyo Centre lists at most [com.riyo.app.domain.engine.NotificationCentre.TODAY_MAX] of the last 24 hours. When more
 * arrived, say so and lead to History, which keeps them all. Shown only when the list is actually capped and the user
 * has opened the full list with "Show all" ([expanded]); the true total stays in the Today count either way.
 */
@Composable
internal fun TodayCapNote(total: Int, shown: Int, expanded: Boolean, onHistory: () -> Unit) {
    if (!expanded || total <= shown) return
    Text(
        "Showing the newest $shown of $total from the last 24 hours. History has them all.",
        style = MaterialTheme.typography.bodySmall,
        color = com.riyo.app.ui.theme.RiyoTheme.colors.textMuted,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onHistory)
            .padding(horizontal = 4.dp, vertical = 8.dp),
    )
}
