package com.riyo.app.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.behaviour.DayUsage
import com.riyo.app.domain.behaviour.SrioText
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.Routes
import com.riyo.app.ui.SrioState
import com.riyo.app.ui.SrioViewModel
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel
import com.riyo.app.ui.components.formatTime
import java.time.format.DateTimeFormatter

/**
 * Srio: "What am I doing with my attention?" A mirror, not a judge. Phase 3A shows only what Android's
 * usage records measure (screen time, app sessions, per-app time), compared only with you, and says
 * plainly what isn't measured yet. No scores, streaks or rewards.
 */
@Composable
fun SrioScreen(nav: Nav) {
    val vm: SrioViewModel = viewModel(factory = RiyoViewModels.Factory)
    val s by vm.state.collectAsStateWithLifecycle()
    // Usage access is granted in system Settings: check again every time the user comes back.
    LifecycleResumeEffect(Unit) { vm.refresh(); onPauseOrDispose { } }

    RiyoScaffold(title = "Srio", onBack = null) {
        item {
            Text("What you did with your attention", style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
        }
        if (!s.loaded) return@RiyoScaffold
        if (!s.ready) {
            item { SrioSetup(s, onEnable = vm::enable, onPrivacy = { nav.to(Routes.BEHAVIOUR) }) }
            return@RiyoScaffold
        }
        val today = s.today
        if (today == null) {
            item {
                RiyoCard {
                    Text("Your picture is forming", style = MaterialTheme.typography.titleMedium)
                    Text("Riyo is reading what Android has recorded. Pull back in a moment.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            return@RiyoScaffold
        }

        // ---- Today
        item {
            RiyoCard {
                Text("Today", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(SrioText.duration(today.screenTimeMs), style = MaterialTheme.typography.displaySmall)
                Text("screen time · ${SrioText.sessions(today.sessions)}", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (today.measuredFrom > com.riyo.app.domain.behaviour.DailyAggregator.dayStart(today.day, java.time.ZoneId.systemDefault())) {
                    Text("Measured since ${formatTime(today.measuredFrom)}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }

        // ---- Compared with your usual (only you)
        item {
            RiyoCard {
                Text("Compared with your usual", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Text(s.comparison ?: s.forming ?: "", style = MaterialTheme.typography.bodyLarge)
            }
        }

        // ---- Where your time went
        if (s.apps.isNotEmpty()) {
            item { SectionLabel("Where your time went today", Modifier.padding(start = 4.dp, top = 8.dp)) }
            val top = s.apps.take(8)
            val max = top.maxOf { it.foregroundMs }.coerceAtLeast(1)
            top.forEach { app ->
                item(key = "app-${app.packageName}") {
                    val label = rememberAppLabel(app.packageName)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(app.packageName, label, 28.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row {
                                Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(SrioText.duration(app.foregroundMs), style = MaterialTheme.typography.bodyMedium)
                            }
                            Bar(app.foregroundMs.toFloat() / max)
                            Text(SrioText.sessions(app.sessions), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        } else if (!s.settings.perAppDetail) {
            item {
                Text("Per-app detail is off. Turn it on in Behaviour & privacy.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }

        // ---- The last 7 days
        if (s.week.isNotEmpty()) {
            item { SectionLabel("The last 7 days", Modifier.padding(start = 4.dp, top = 8.dp)) }
            item {
                RiyoCard {
                    val max = s.week.maxOf { it.screenTimeMs }.coerceAtLeast(1)
                    s.week.forEach { d -> DayRow(d, max) }
                }
            }
        }

        item {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 12.dp)) {
                Text(SrioText.NOT_MEASURED_YET, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Screen time is time apps were on screen, as Android records it. It isn't a measure of intent or focus. " +
                    "Your Behaviour data stays on this phone.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                TextButton(onClick = { nav.to(Routes.BEHAVIOUR) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                    Text("Behaviour & privacy")
                }
            }
        }
    }
}

@Composable
private fun DayRow(d: DayUsage, max: Long) {
    val label = d.day.format(DateTimeFormatter.ofPattern("EEE d MMM"))
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(96.dp))
        Box(Modifier.weight(1f)) { Bar(d.screenTimeMs.toFloat() / max) }
        Spacer(Modifier.width(10.dp))
        Text(SrioText.duration(d.screenTimeMs) + if (d.complete) "" else "*", style = MaterialTheme.typography.bodyMedium)
    }
    if (!d.complete) {
        Text("* partly measured", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Bar(fraction: Float) {
    Box(Modifier.fillMaxWidth().padding(vertical = 3.dp).height(6.dp).clip(RoundedCornerShape(3.dp))
        .background(MaterialTheme.colorScheme.surfaceVariant)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0.02f, 1f)).height(6.dp).clip(RoundedCornerShape(3.dp))
            .background(MaterialTheme.colorScheme.primary))
    }
}

/** The app's name as Android shows it (falls back to the package name). */
@Composable
private fun rememberAppLabel(pkg: String): String {
    val pm = LocalContext.current.packageManager
    return remember(pkg) {
        runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg.substringAfterLast('.'))
    }
}

/**
 * Behaviour setup, one idea per step: what Srio is, what it measures, privacy, then Android's
 * Usage access (granted in system Settings), then confirm. Nothing is measured until the last step.
 */
@Composable
private fun SrioSetup(s: SrioState, onEnable: () -> Unit, onPrivacy: () -> Unit) {
    val context = LocalContext.current
    var step by rememberSaveable { mutableIntStateOf(if (s.access && !s.settings.enabled) 4 else 0) }
    if (s.access && step == 3) step = 4                            // came back from system Settings with access on
    val steps = listOf(
        "Understand your attention" to "Srio shows how you use your phone: how long apps are on screen and how often you open them. " +
            "It's a mirror, not a judge. You decide what it means.",
        "What Riyo measures" to "From Android's own usage records: which app was on screen, from when to when, and when the screen was on. " +
            "Not what you read, typed or watched.",
        "Your data stays here" to "Everything is measured and kept on this phone. Riyo has no internet access and sends nothing anywhere. " +
            "You can turn it off or clear it at any time.",
        "Allow Usage access" to "Android asks you to allow this in Settings. Find Riyo in the list and turn on \"Permit usage access\", then come back.",
        "You're set" to "Your picture will take a few days to form. Until then, Riyo shows only what it has measured.",
    )
    val (title, body) = steps[step]
    RiyoCard {
        Text("Step ${step + 1} of ${steps.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
            when (step) {
                3 -> Button(onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                }) { Text("Open Usage access") }
                4 -> Button(onClick = onEnable, enabled = s.access) { Text("Start measuring") }
                else -> Button(onClick = { step++ }) { Text("Continue") }
            }
            if (step in 1..3) OutlinedButton(onClick = { step-- }) { Text("Back") }
        }
        if (step == 4 && !s.access) {
            Text("Usage access is still off.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp))
        }
        if (step == 2) TextButton(onClick = onPrivacy, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("Behaviour & privacy") }
    }
    if (s.settings.enabled && !s.access) {
        Text(SrioText.UNAVAILABLE, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp))
    }
}
