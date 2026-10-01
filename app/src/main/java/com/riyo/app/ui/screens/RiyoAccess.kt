package com.riyo.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyo.app.domain.access.AccessKind
import com.riyo.app.domain.access.AccessPolicy
import com.riyo.app.domain.access.AccessStatus
import com.riyo.app.domain.access.AccessStep
import com.riyo.app.service.AccessReader
import com.riyo.app.service.NotificationAccess
import com.riyo.app.service.PlaceFinder
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.SettingsViewModel
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme

/*
 * RIYO ACCESS — the only place Riyo asks for anything. Purpose first, Android names only in detail.
 * Rows re-read Android every time you come back, so a change made in Android's settings shows at once.
 */

@Composable
fun RiyoAccessScreen(nav: Nav, vm: SettingsViewModel) {
    RiyoScaffold(title = "Riyo access", onBack = nav::back, subtitle = "Choose what Riyo can use to understand your life") {
        item { RiyoAccessList(vm) }
        item {
            Text("Everything stays on this phone. Riyo has no internet permission, so nothing it reads can leave it. " +
                "Every switch here can be turned off again, in Android's settings.",
                style = MaterialTheme.typography.bodySmall, color = RiyoTheme.colors.textMuted, modifier = Modifier.padding(top = RiyoSpacing.s, start = 4.dp, end = 4.dp))
        }
    }
}

/** The list of access rows, shared by onboarding's last page and Settings → Riyo access. */
@Composable
fun RiyoAccessList(vm: SettingsViewModel, kinds: List<AccessKind> = AccessKind.entries) {
    val ctx = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val asked = settings?.noticedDeclined.orEmpty()
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    var pending by rememberSaveable { mutableStateOf<AccessKind?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val kind = pending ?: return@rememberLauncherForActivityResult
        pending = null
        vm.markAccessAsked(kind)
        if (ok) vm.accessGranted(kind, if (kind == AccessKind.PLACE) PlaceFinder.lastKnown(ctx) else null)
        tick++
    }
    // Health Connect: its own permission screen (chosen type by type), only from here.
    val healthSource = remember { com.riyo.app.data.repository.AndroidHealthData(ctx) }
    var healthTick by remember { mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(tick) { runCatching { healthSource.granted() }; healthTick++ }
    val healthLauncher = rememberLauncherForActivityResult(androidx.health.connect.client.PermissionController.createRequestPermissionResultContract()) {
        vm.markAccessAsked(AccessKind.HEALTH); tick++
    }
    val statuses = remember(tick, healthTick, asked) { AccessReader.all(ctx, asked) }
    Column(verticalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
        kinds.forEach { kind ->
            val status = statuses.getValue(kind)
            AccessRow(kind, status) {
                if (kind == AccessKind.HEALTH) {
                    // Ready and not yet allowed: Health Connect's own dialog. Otherwise its settings (or its install page).
                    val ready = healthSource.availability() == com.riyo.app.data.repository.HealthAvailability.READY
                    if (ready && status != AccessStatus.ON && AccessPolicy.askedKey(kind) !in asked) healthLauncher.launch(com.riyo.app.data.repository.AndroidHealthData.PERMISSIONS)
                    else { vm.markAccessAsked(kind); AccessReader.openHealthConnect(ctx) }
                    return@AccessRow
                }
                val runtime = AccessReader.runtime(kind)
                when (AccessPolicy.step(status, runtime)) {
                    AccessStep.ASK -> { pending = kind; launcher.launch(kind.permission!!) }
                    AccessStep.OPEN_SPECIAL_SETTINGS -> { vm.markAccessAsked(kind); AccessReader.openSettings(ctx, kind, blocked = false) }
                    AccessStep.OPEN_APP_SETTINGS -> AccessReader.openSettings(ctx, kind, blocked = true)
                    AccessStep.NONE -> {}
                }
            }
        }
    }
}

@Composable
private fun AccessRow(kind: AccessKind, status: AccessStatus, onAction: () -> Unit) {
    val c = RiyoTheme.colors
    val ctx = LocalContext.current
    var open by rememberSaveable(kind) { mutableStateOf(false) }
    val on = status == AccessStatus.ON
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surface).clickable { open = !open }
        .animateContentSize().padding(horizontal = RiyoSpacing.m, vertical = RiyoSpacing.s)
        .semantics { contentDescription = "${kind.title}: ${status.label}. ${kind.line}." }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(kind.title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                    if (kind.core) Text("  Core", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                }
                Text(kind.line, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
            Spacer(Modifier.width(RiyoSpacing.xs))
            Box(Modifier.clip(CircleShape).background(if (on) c.teal.copy(alpha = 0.16f) else c.backgroundSecondary).padding(horizontal = 10.dp, vertical = 4.dp)) {
                Text(status.label, style = MaterialTheme.typography.labelMedium, color = if (on) c.teal else c.textMuted)
            }
        }
        val action = AccessPolicy.action(status, AccessReader.runtime(kind))
        if (open) {
            Spacer(Modifier.padding(top = 6.dp))
            listOf("What" to kind.what, "Why" to kind.why, "Where" to kind.where, "Privacy" to kind.privacy).forEach { (k, v) ->
                Text("$k · $v", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(vertical = 2.dp))
            }
            kind.permission?.let { Text("Android: ${it.substringAfterLast('.')}", style = MaterialTheme.typography.labelSmall, color = c.textMuted, modifier = Modifier.padding(top = 2.dp)) }
            if (kind == AccessKind.NOTIFICATIONS && !on) {
                Text("If Android shows the switch greyed out: open App info → ⋮ → \"Allow restricted settings\", then come back.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
                TextButton(onClick = { NotificationAccess.openAppInfo(ctx) }, contentPadding = PaddingValues(0.dp)) { Text("Open App info") }
            }
            if (status == AccessStatus.BLOCKED) Text("Android won't show its question again, so this one is changed in Android's settings.",
                style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(top = 4.dp))
        }
        if (action != null) TextButton(onClick = onAction, contentPadding = PaddingValues(0.dp)) { Text(action, color = if (on) c.textMuted else c.teal) }
    }
}

/**
 * What a feature shows when it lacks access: one calm line and "Review access", which goes to the
 * Riyo access screen. Never a permission dialog, never Android's settings directly.
 */
@Composable
fun ReviewAccess(kind: AccessKind, nav: Nav, modifier: Modifier = Modifier, ink: Color = RiyoTheme.colors.textSecondary, accent: Color = RiyoTheme.colors.teal) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(AccessPolicy.missing(kind), style = MaterialTheme.typography.bodySmall, color = ink, modifier = Modifier.weight(1f, fill = false))
        TextButton(onClick = { nav.to(Routes.ACCESS) }) { Text("Review access", color = accent) }
    }
}
