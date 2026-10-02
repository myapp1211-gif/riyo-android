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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.formatTime
import com.riyo.app.ui.design.RiyoIcons
import com.riyo.app.ui.theme.RiyoTheme

/**
 * The Notification Centre: everything Riyo moved out of your phone's shade and you haven't seen, by app; today's
 * notifications; and search across everything Riyo keeps. Rows show who, app and when (never the message): open one to
 * read it. Opening a relayed item opens the chat in its app, like tapping Riyo's notification.
 */
@Composable
fun NotificationCentreScreen(nav: Nav) {
    val vm: CentreViewModel = viewModel(factory = RiyoViewModels.Factory)
    val s by vm.state.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val c = RiyoTheme.colors
    val snackbar = rememberSnackbar()

    fun openRelayed(n: RiyoNotification) {
        vm.opened(n)
        if (ActiveNotificationCache.open(context, n.key, n.packageName) == ActiveNotificationCache.OpenResult.UNAVAILABLE) nav.notification(n.id)
    }

    RiyoScaffold(title = "Notifications", onBack = nav::back, snackbar = snackbar,
        subtitle = "What Riyo kept for you, today's notifications, and search.") {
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
            s.results.forEach { n -> item(key = "r${n.id}") { CentreRow(n, s.now) { nav.notification(n.id) } } }
            return@RiyoScaffold
        }

        item(key = "in-riyo-label") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { SrioLabel("In Riyo", if (view.inRiyoCount > 0) "${view.inRiyoCount}" else null) }
                if (view.inRiyo.isNotEmpty()) TextButton(onClick = { vm.clearAll(view.inRiyo) }) { Text("Clear all", color = c.teal) }
            }
        }
        if (view.inRiyo.isEmpty()) item(key = "in-riyo-none") {
            RiyoCard {
                Text("Nothing waiting. What Riyo moves out of your notification shade waits here until you see it, in the app or here.",
                    style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
            }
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
                    g.items.take(8).forEach { n -> CentreLine(n, s.now) { openRelayed(n) } }
                    if (g.items.size > 8) Text("and ${g.items.size - 8} more", style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }

        item(key = "today-label") { SrioLabel("Today", if (view.today.isNotEmpty()) "${view.today.size}" else null) }
        if (view.today.isEmpty()) item(key = "today-none") {
            RiyoCard { Text("Nothing has arrived in the last 24 hours.", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary) }
        } else view.today.forEach { n -> item(key = "t${n.id}") { CentreRow(n, s.now) { nav.notification(n.id) } } }
    }
}

/** One line inside an app group: who and when (never the message). */
@Composable
private fun CentreLine(n: RiyoNotification, now: Long, onOpen: () -> Unit) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth().padding(top = 8.dp).clickable(role = Role.Button, onClickLabel = "Open in ${n.appName}", onClick = onOpen)
        .semantics(mergeDescendants = true) { contentDescription = "${PrivacyPresentationPolicy.identity(n)}, ${PrivacyPresentationPolicy.kind(n)}, ${formatTime(n.postedAt)}" }
        .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(PrivacyPresentationPolicy.identity(n), style = MaterialTheme.typography.bodyLarge, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(PrivacyPresentationPolicy.kind(n) + " · " + formatTime(n.postedAt), style = MaterialTheme.typography.bodySmall, color = c.textMuted)
    }
}

/** A row in Today or the search results: app, who, what kind, when. */
@Composable
private fun CentreRow(n: RiyoNotification, now: Long, onOpen: () -> Unit) {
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
