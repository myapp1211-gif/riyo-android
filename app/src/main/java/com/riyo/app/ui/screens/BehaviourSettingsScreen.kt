package com.riyo.app.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.ui.BehaviourSettingsViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel
import kotlinx.coroutines.launch

/** Settings → Behaviour & privacy: what Srio measures, in plain words, and every switch for it. */
@Composable
fun BehaviourSettingsScreen(nav: Nav) {
    val vm: BehaviourSettingsViewModel = viewModel(factory = RiyoViewModels.Factory)
    val s by vm.settings.collectAsStateWithLifecycle()
    val access by vm.access.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = rememberSnackbar()
    val scope = rememberCoroutineScope()
    var confirmClear by remember { mutableStateOf(false) }
    var confirmHold by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) { vm.refreshAccess(); onPauseOrDispose { } }

    RiyoScaffold(title = "Behaviour & privacy", onBack = nav::back, snackbar = snackbar) {
        item {
            Text(
                "Riyo can measure how you use your phone to help you understand your attention. Your Behaviour data stays on this device. " +
                    "Riyo does not send your usage history anywhere.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
        item {
            RiyoCard {
                ToggleRow("Behaviour measurement",
                    "Screen time, app sessions and time per app, from Android's usage records. Off: nothing is measured.",
                    s.enabled, vm::setEnabled)
                Spacer(Modifier.height(14.dp))
                ToggleRow("Per-app detail",
                    "Which apps your time went to. Off: Riyo keeps only daily totals.",
                    s.perAppDetail, vm::setPerApp)
                Spacer(Modifier.height(14.dp))
                ToggleRow("Keep Behaviour history",
                    "Daily totals for 180 days, app sessions for 14 days (needed to compare like with like). Off: only the last 2 days are kept.",
                    s.keepHistory, vm::setHistory)
                Spacer(Modifier.height(14.dp))
                ToggleRow("Notification behaviour analysis",
                    "Srio may relate app opens to that app's notifications, by timing only (opened within 2 minutes). Counts only, on this phone.",
                    s.notificationAnalysis, vm::setNotifications)
            }
        }
        item { SectionLabel("Experiments", Modifier.padding(start = 4.dp, top = 8.dp)) }
        item {
            RiyoCard {
                ToggleRow("Suggest experiments",
                    "Only when a pattern has evidence behind it. You decide every time; nothing starts without your yes.",
                    s.allowSuggestions, vm::setSuggestions)
                Spacer(Modifier.height(14.dp))
                ToggleRow("Riyo may hold notifications for approved experiments",
                    "Only during an experiment you approve, only notifications Riyo rated Low, returned when the window ends. " +
                        "Calls, alarms, codes, money and security always come through. Android has already played the sound; this doesn't silence your phone.",
                    s.allowHold) { v -> if (v) confirmHold = true else vm.setAllowHold(false) }
                Spacer(Modifier.height(14.dp))
                ToggleRow("Show an active experiment on Home",
                    "One quiet line. Off by default: Riyo shouldn't pull you back into the app.",
                    s.homeInsights, vm::setHome)
                Spacer(Modifier.height(14.dp))
                Text("Experiment length", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(3, 7, 14).forEach { d -> FilterChip(s.experimentDays == d, { vm.setDays(d) }, { Text("$d days") }) }
                }
                Spacer(Modifier.height(10.dp))
                Text("Preferred quiet period", style = MaterialTheme.typography.titleSmall)
                WindowChips(s.quietWindow, listOf(21 to 22, 22 to 23, 20 to 22), vm::setQuiet)
                Spacer(Modifier.height(10.dp))
                Text("Preferred focus period", style = MaterialTheme.typography.titleSmall)
                WindowChips(s.focusWindow, listOf(9 to 11, 10 to 12, 14 to 16), vm::setFocus)
            }
        }
        item {
            RiyoCard {
                Text("What Riyo learned about suggestions", style = MaterialTheme.typography.titleSmall)
                val m = s.memory
                val lines = com.riyo.app.domain.behaviour.ExperimentType.entries.mapNotNull { t ->
                    val parts = listOfNotNull(
                        m.accepted[t]?.let { "tried $it" }, m.declined[t]?.let { "not now $it" },
                        m.useful[t]?.let { "useful $it" }, m.notUseful[t]?.let { "not useful $it" },
                    )
                    if (parts.isEmpty()) null else "${t.label}: ${parts.joinToString(", ")}" + if (!m.allows(t)) " (not suggested again)" else ""
                }
                Text(if (lines.isEmpty()) "Nothing yet. Riyo learns only from your answers, never from how often you open it."
                else lines.joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (lines.isNotEmpty()) TextButton(onClick = vm::resetMemory) { Text("Reset") }
            }
        }
        item { SectionLabel("Android permission", Modifier.padding(start = 4.dp, top = 8.dp)) }
        item {
            NavRow(
                if (access) "Usage access: on" else "Usage access: off",
                if (access) "Riyo can read Android's usage records. Turn it off in system Settings at any time."
                else "Needed to measure. Without it Srio shows \"Usage data unavailable\", never zeros.",
            ) { runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) } }
        }
        item { SectionLabel("What Riyo does not do", Modifier.padding(start = 4.dp, top = 8.dp)) }
        item {
            RiyoCard {
                Text(
                    "Riyo doesn't see what you read, type or watch, doesn't use accessibility services, doesn't compare you with anyone else, " +
                        "and never changes your phone's settings on its own.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            OutlinedButton(onClick = { confirmClear = true }, modifier = Modifier.padding(top = 12.dp)) { Text("Clear Behaviour history") }
        }
    }

    if (confirmHold) {
        AlertDialog(
            onDismissRequest = { confirmHold = false },
            title = { Text("Allow Riyo to hold notifications?") },
            text = {
                Text("Only for experiments you approve, only during their time window, and only notifications Riyo rated Low. " +
                    "They come back when the window ends. Calls, alarms, codes, money, security and pinned items are never held. " +
                    "Riyo doesn't change Do Not Disturb or any system setting. You can turn this off at any time.")
            },
            confirmButton = { TextButton(onClick = { confirmHold = false; vm.setAllowHold(true) }) { Text("Allow") } },
            dismissButton = { TextButton(onClick = { confirmHold = false }) { Text("Cancel") } },
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear Behaviour history?") },
            text = { Text("All measured screen time, sessions, daily totals, goals and experiments are deleted from this phone. Notifications and rules are kept.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    vm.clearHistory { scope.launch { snackbar.showSnackbar("Behaviour history cleared") } }
                }) { Text("Clear", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
private fun WindowChips(current: Pair<Int, Int>?, options: List<Pair<Int, Int>>, onPick: (Pair<Int, Int>?) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(current == null, { onPick(null) }, { Text("None") })
        options.forEach { w ->
            FilterChip(current == w, { onPick(w) }, { Text(com.riyo.app.domain.behaviour.SrioText.window(w.first, w.second)) })
        }
    }
}
