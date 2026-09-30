package com.riyo.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyo.app.BuildConfigInfo
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.SettingsViewModel
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(nav: Nav, vm: SettingsViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val s = settings ?: return
    var name by remember { mutableStateOf(s.userName) }
    LaunchedEffect(s.userName) { if (name.isBlank()) name = s.userName }
    val snackbar = rememberSnackbar()
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val isDebuggable = (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0

    RiyoScaffold(title = "Settings", onBack = null, snackbar = snackbar) {
        item {
            RiyoCard {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; vm.setUserName(it) },
                    label = { Text("Your name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Baseline Settings (as reviewed on the device). Personalization lives in App rules and
        // Learning & preferences; custom Spaces are created and managed from the Spaces tab.
        item { SectionLabel("Riyo", Modifier.padding(start = 4.dp)) }
        item { NavRow("Privacy Center", "What Riyo stores, retention, delete everything") { nav.to(Routes.PRIVACY) } }
        item { NavRow("Attention & modes", "What each mode does, and how it treats your Spaces") { nav.to(Routes.MODES) } }
        item { NavRow("Apps & notifications", "Each app's default attention, Space and collection") { nav.to(Routes.APPS) } }
        item { NavRow("Learning & preferences", "What Riyo has learned from you, and your rules") { nav.to(Routes.LEARNING) } }
        item { NavRow("Insights", "How much noise Riyo kept away") { nav.to(Routes.INSIGHTS) } }
        item { NavRow("Notification access", "Why Riyo needs it and how to manage it") { nav.to(Routes.ACCESS) } }
        // Developer-only: debug builds show validation metrics; release builds never include this row.
        if (isDebuggable) {
            item { NavRow("Diagnostics (developer)", "Validation counts, false-positive and false-negative candidates") { nav.to(Routes.DIAGNOSTICS) } }
        }

        item { SectionLabel("Behavior", Modifier.padding(start = 4.dp)) }
        item {
            RiyoCard {
                ToggleRow(
                    title = "Clear filtered noise from the shade",
                    body = "Riyo removes Filtered notifications from your notification shade after they arrive. " +
                        "Android limitation: the original app's sound or vibration has already played by then, and Riyo keeps a copy here.",
                    checked = s.autoClearNoise,
                    onChange = vm::setAutoClearNoise,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "Riyo never sends notifications of its own. Open it when you choose to; the digest will be waiting.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item { SectionLabel("Try it out", Modifier.padding(start = 4.dp)) }
        item {
            RiyoCard {
                Text(
                    "Sample notifications (bank alerts, chats, promos, travel) go through the real pipeline, so you can see categorizing and ranking on an emulator.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = {
                        vm.loadDemo()
                        scope.launch { snackbar.showSnackbar("Loaded sample notifications") }
                    }) { Text("Load samples") }
                    TextButton(onClick = {
                        vm.clearDemo()
                        scope.launch { snackbar.showSnackbar("Removed sample notifications") }
                    }) { Text("Remove samples") }
                }
            }
        }

        item {
            Column(Modifier.fillMaxWidth().padding(top = 28.dp, start = 4.dp)) {
                Text("Riyo ${BuildConfigInfo.VERSION}", style = MaterialTheme.typography.titleSmall)
                Text("Less noise. More meaning.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { vm.replayOnboarding(); nav.restartOnboarding() }, modifier = Modifier.padding(top = 4.dp)) {
                    Text("Show introduction again")
                }
            }
        }
    }
}
