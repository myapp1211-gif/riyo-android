package com.riyo.app.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.SpaceSummary
import com.riyo.app.service.NotificationAccess
import com.riyo.app.ui.HomeViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.Routes
import com.riyo.app.ui.SettingsViewModel
import com.riyo.app.ui.components.CategoryBadge
import com.riyo.app.ui.components.NotificationRow
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel
import com.riyo.app.ui.components.formatTime
import com.riyo.app.ui.components.rememberNotificationAccess
import com.riyo.app.ui.theme.LocalRiyoColors

/**
 * v0.2 Home: answers one question, "what actually deserves my attention?", then gets
 * out of the way. It is a dashboard, not an inbox: no full notification list here.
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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = top + 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Wordmark + greeting
        item {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "RIYO",
                        style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 4.sp),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { nav.to(Routes.INSIGHTS) }) { Icon(Icons.Outlined.Insights, "Insights") }
                    IconButton(onClick = { nav.to(Routes.PRIVACY) }) { Icon(Icons.Outlined.Shield, "Privacy Center") }
                }
                val name = state.userName.takeIf { it.isNotBlank() }?.let { ", $it" } ?: ""
                Text("${state.greeting}$name", style = MaterialTheme.typography.headlineMedium)
            }
        }

        // Setup / paused states
        if (!granted) {
            item {
                RiyoCard {
                    Text("Riyo can't see notifications yet", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Turn on Notification access so Riyo can organize what arrives from now on. Or explore with sample data first; it goes through the same on-device pipeline.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { NotificationAccess.openSettings(context) }) { Text("Turn on") }
                        OutlinedButton(onClick = { settingsVm.loadDemo() }) { Text("Try sample data") }
                    }
                    TextButton(onClick = { nav.to(Routes.ACCESS) }) { Text("Why Riyo needs this") }
                }
            }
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

        // Your attention today
        if (snap != null) {
            item { SectionLabel("Your attention today", Modifier.padding(start = 2.dp)) }
            item {
                RiyoCard(onClick = { nav.tab(Routes.ATTENTION) }, contentPadding = PaddingValues(24.dp)) {
                    Crossfade(snap.headline, label = "headline") { h ->
                        Text(h, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Normal)
                    }
                    Spacer(Modifier.height(20.dp))
                    val c = LocalRiyoColors.current
                    Row(Modifier.fillMaxWidth()) {
                        CountStat(snap.importantToday, "Important", c.critical, Modifier.weight(1f))
                        CountStat(snap.usefulToday, "Useful", c.important, Modifier.weight(1f))
                        CountStat(snap.filteredToday, "Filtered", c.noise, Modifier.weight(1f))
                    }
                }
            }

            // Now: at most three, so Home never becomes an inbox.
            if (snap.nowItems.isNotEmpty()) {
                item { SectionLabel("Now", Modifier.padding(start = 2.dp)) }
                items(snap.nowItems.take(3), key = { "now${it.id}" }) { n ->
                    RiyoCard(contentPadding = PaddingValues(4.dp)) { NotificationRow(n, onClick = { nav.notification(n.id) }) }
                }
                if (snap.openAttention.size > 3) {
                    item {
                        TextButton(onClick = { nav.tab(Routes.ATTENTION) }) {
                            Text("See all ${snap.openAttention.size} in Attention")
                        }
                    }
                }
            }
        }

        // While you were away
        item {
            AnimatedVisibility(visible = state.awayCount > 0) {
                RiyoCard(onClick = { nav.tab(Routes.DIGEST) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("While you were away", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${state.awayCount} notifications · ${state.awayImportant} worth a look · read the digest",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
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
            items(active.chunked(2), key = { row -> row.joinToString { it.space.name } }) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { s -> SpaceCard(s, Modifier.weight(1f)) { nav.space(s.space.name) } }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        } else if (state.loaded && granted) {
            item {
                Text(
                    "New notifications will appear here, already sorted into Spaces. You can put the phone down.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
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
}

@Composable
private fun CountStat(value: Int, label: String, dot: Color, modifier: Modifier) {
    Column(modifier) {
        Text("$value", style = MaterialTheme.typography.displaySmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A Space at a glance: count, what needs attention, unread, and the latest activity. */
@Composable
fun SpaceCard(s: SpaceSummary, modifier: Modifier, onClick: () -> Unit) {
    RiyoCard(modifier = modifier, onClick = onClick, contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CategoryBadge(s.space, 36.dp)
            Spacer(Modifier.weight(1f))
            if (s.needsAttention > 0) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(LocalRiyoColors.current.critical))
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(s.space.label, style = MaterialTheme.typography.titleSmall)
        Text(
            "${s.total} notification${if (s.total == 1) "" else "s"}" + if (s.unread > 0) " · ${s.unread} unread" else "",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            when (s.needsAttention) {
                0 -> "Nothing needs you"
                1 -> "1 needs attention"
                else -> "${s.needsAttention} need attention"
            },
            style = MaterialTheme.typography.labelMedium,
            color = if (s.needsAttention > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        s.latest?.let { l ->
            Spacer(Modifier.height(8.dp))
            Text(
                "${l.appName} · ${formatTime(l.postedAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
