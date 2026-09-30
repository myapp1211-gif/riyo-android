package com.riyo.app.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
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

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear Behaviour history?") },
            text = { Text("All measured screen time, sessions and daily totals are deleted from this phone. Notifications and rules are kept.") },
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
