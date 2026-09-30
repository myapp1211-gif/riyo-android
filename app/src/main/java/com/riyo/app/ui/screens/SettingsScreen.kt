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
    fun say(msg: String) = scope.launch { snackbar.showSnackbar(msg) }

    var contactsGranted by remember {
        mutableStateOf(androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_CONTACTS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED)
    }
    val contactsPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted ->
        contactsGranted = granted
        if (granted) vm.setUseContacts(true) else say("Riyo won't use contacts.")
    }
    // Setup backup: files the user picks through the system file picker (no storage permission).
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) scope.launch {
            val ok = runCatching {
                val json = vm.exportSetup()
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) } != null
            }.getOrDefault(false)
            say(if (ok) "Setup saved" else "Couldn't save the file")
        }
    }
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) scope.launch {
            val json = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull()
            val added = json?.let { vm.importSetup(it) }
            say(when (added) { null -> "That isn't a Riyo setup file"; 0 -> "Nothing new to add"; else -> "Added $added rule${if (added == 1) "" else "s"}" })
        }
    }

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
        item { NavRow("Your attention profile", "Who and what matters to you, and what you've told Riyo") { nav.to(Routes.PROFILE) } }
        item { NavRow("Behaviour & privacy", "What Srio measures about your phone use, and every switch for it") { nav.to(Routes.BEHAVIOUR) } }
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
                    "Riyo never sends notifications of its own. Open it when you choose to; what matters will be waiting on Home.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Optional: whether a sender is a saved contact. Off by default; asks for the permission only when turned on.
        item {
            RiyoCard {
                ToggleRow(
                    title = "Recognise saved contacts",
                    body = "Riyo checks only whether a message's sender is in your contacts, to rank direct messages from people you know " +
                        "a little higher. It never copies or stores your contacts. Off by default.",
                    checked = s.useContacts && contactsGranted,
                    onChange = { on ->
                        if (!on) vm.setUseContacts(false)
                        else if (contactsGranted) vm.setUseContacts(true)
                        else contactsPermission.launch(android.Manifest.permission.READ_CONTACTS)
                    },
                )
            }
        }

        item { SectionLabel("Reliability", Modifier.padding(start = 4.dp)) }
        item {
            RiyoCard {
                val power = context.getSystemService(android.os.PowerManager::class.java)
                val unrestricted = power?.isIgnoringBatteryOptimizations(context.packageName) == true
                Text("Keep Riyo running", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (unrestricted) "Battery optimisation is off for Riyo, so Android won't stop it from receiving notifications."
                    else "Some phones stop background apps to save battery, and Riyo can miss notifications. " +
                        "In battery settings, set Riyo to \"Don't optimise\" / \"Unrestricted\".",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!unrestricted) {
                    TextButton(onClick = {
                        runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                    }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("Open battery settings") }
                }
                Spacer(Modifier.height(8.dp))
                Text("Tip: add Riyo's \"Attention mode\" tile to Quick Settings to switch modes from anywhere.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        item { SectionLabel("Your setup", Modifier.padding(start = 4.dp)) }
        item {
            RiyoCard {
                Text(
                    "Save your rules, custom Spaces and mode adjustments to a file you choose, to restore after a reinstall or on a new phone. " +
                        "The file contains no notifications or messages.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { exportLauncher.launch("riyo-setup.json") }) { Text("Back up") }
                    TextButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }) { Text("Restore") }
                }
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
