package com.riyo.app.ui.screens

import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.width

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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyo.app.BuildConfigInfo
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.SettingsViewModel
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll

@Composable
fun SettingsScreen(nav: Nav, vm: SettingsViewModel, section: SettingsSection? = null) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val s = settings ?: return
    val apps by vm.notifyingApps.collectAsStateWithLifecycle()
    // Back from Android's notification settings: re-read which apps still ping.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { vm.loadApps(); onPauseOrDispose { } }
    var name by remember { mutableStateOf(s.userName) }
    LaunchedEffect(s.userName) { if (name.isBlank()) name = s.userName }
    val snackbar = rememberSnackbar()
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val isDebuggable = (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
    fun say(msg: String) = scope.launch { snackbar.showSnackbar(msg) }
    var pilotName by remember { mutableStateOf(s.pilotName) }
    var pilotPreview by remember { mutableStateOf<String?>(null) }
    var confirmRelay by remember { mutableStateOf(false) }
    var showAllPriority by remember { mutableStateOf(false) }
    val candidates by vm.priorityCandidates.collectAsStateWithLifecycle()

    fun contactsCheck() = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_CONTACTS) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED
    var contactsGranted by remember { mutableStateOf(contactsCheck()) }
    // Access is granted only on the Riyo access screen; re-read it whenever you come back.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { contactsGranted = contactsCheck(); onPauseOrDispose { } }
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

    val c = com.riyo.app.ui.theme.RiyoTheme.colors
    val (title, subtitle) = when (section) {
        SettingsSection.NOTIFICATIONS -> "Notifications" to "What reaches your phone, and what waits in Riyo."
        SettingsSection.SYSTEM -> "System" to "Keeping Riyo running, your setup, and trying it out."
        SettingsSection.PRIORITY -> "Priority people & chats" to "Who reaches you at once when Riyo relays your notifications."
        null -> "Settings" to "How Riyo behaves. Everything you see lives on its own page."
    }
    RiyoScaffold(title = title, onBack = nav::back, snackbar = snackbar, subtitle = subtitle) {
        // PAGES = EXPERIENCE, SETTINGS = CONTROL. The index: one row per area, detail one tap down.
        if (section == null) {
        item { com.riyo.app.ui.design.RiyoSectionHeader("Your Riyo") }
        item {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; vm.setUserName(it) },
                label = { Text("What should Riyo call you?") },
                singleLine = true,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(com.riyo.app.ui.theme.RiyoRadius.pill),
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = c.surfaceElevated, focusedContainerColor = c.surfaceElevated,
                    unfocusedBorderColor = c.divider, focusedBorderColor = c.teal,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item {
            RiyoCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    com.riyo.app.ui.design.RiyoIconTile(com.riyo.app.ui.design.RiyoGlyphs.Appearance, c.terracotta, size = 44.dp)
                    Spacer(Modifier.width(com.riyo.app.ui.theme.RiyoSpacing.m))
                    Column {
                        Text("Theme", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                        Text("Warm light, deep-teal dark, or follow your phone", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                }
                Spacer(Modifier.height(com.riyo.app.ui.theme.RiyoSpacing.s))
                Row(horizontalArrangement = Arrangement.spacedBy(com.riyo.app.ui.theme.RiyoSpacing.xs)) {
                    listOf("SYSTEM" to "System", "LIGHT" to "Light", "DARK" to "Dark").forEach { (key, label) ->
                        com.riyo.app.ui.design.RiyoChip(label, s.themeMode == key, onClick = { vm.setThemeMode(key) })
                    }
                }
            }
        }
        item {
            RiyoCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(com.riyo.app.ui.theme.RiyoSpacing.xs)) {
                com.riyo.app.ui.design.RiyoSettingsRow(com.riyo.app.ui.design.RiyoGlyphs.Notification, c.sun, "Attention & modes", "Your current mode, priorities, areas and quiet periods") { nav.to(Routes.MODES) }
                com.riyo.app.ui.design.RiyoSettingsRow(com.riyo.app.ui.design.RiyoGlyphs.Insight, c.teal, "What Riyo has learned", "Your habits, the people you answer, and Forget") { nav.to(Routes.LEARNED) }
            }
        }
        item { com.riyo.app.ui.design.RiyoSectionHeader("Digital life") }
        item {
            RiyoCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(com.riyo.app.ui.theme.RiyoSpacing.xs)) {
                com.riyo.app.ui.design.RiyoSettingsRow(com.riyo.app.ui.design.RiyoGlyphs.Notification, c.terracotta, "Notifications", "Straight to Riyo, clearing the shade, calm summary, Flow Guard") { nav.to(Routes.settings(SettingsSection.NOTIFICATIONS)) }
                com.riyo.app.ui.design.RiyoSettingsRow(com.riyo.app.ui.design.RiyoGlyphs.Spaces, c.teal, "Spaces & apps", "Each app's attention, area and collection") { nav.to(Routes.APPS) }
                com.riyo.app.ui.design.RiyoSettingsRow(com.riyo.app.ui.design.RiyoGlyphs.Insight, c.olive, "Learning & rules", "What Riyo has learned from you") { nav.to(Routes.LEARNING) }
                com.riyo.app.ui.design.RiyoSettingsRow(com.riyo.app.ui.design.RiyoGlyphs.Srio, c.aqua, "Behaviour", "Srio's measurement, experiments, history, privacy") { nav.to(Routes.BEHAVIOUR) }
                com.riyo.app.ui.design.RiyoSettingsRow(com.riyo.app.ui.design.RiyoGlyphs.Pattern, c.teal, "Insights", "How much noise Riyo kept away") { nav.to(Routes.INSIGHTS) }
            }
        }
        item { com.riyo.app.ui.design.RiyoSectionHeader("Real life") }
        item {
            RiyoCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(com.riyo.app.ui.theme.RiyoSpacing.xs)) {
                com.riyo.app.ui.design.RiyoSettingsRow(com.riyo.app.ui.design.RiyoGlyphs.Lio, c.olive, "Lio", "What Lio may use, its questions, forgetting moments") { nav.to(Routes.LIO_SETTINGS) }
                com.riyo.app.ui.design.RiyoSettingsRow(com.riyo.app.ui.design.RiyoGlyphs.Personal, c.coral, "People & your profile", "Who and what matters to you") { nav.to(Routes.PROFILE) }
            }
        }
        item { com.riyo.app.ui.design.RiyoSectionHeader("Life view") }
        item {
            RiyoCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(com.riyo.app.ui.theme.RiyoSpacing.xs)) {
                com.riyo.app.ui.design.RiyoSettingsRow(com.riyo.app.ui.design.RiyoGlyphs.Tree, c.teal, "Trio", "What shapes your tree, steps, your sun, age, history") { nav.to(Routes.TRIO_SETTINGS) }
            }
        }
        item { com.riyo.app.ui.design.RiyoSectionHeader("Privacy") }
        item {
            RiyoCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(com.riyo.app.ui.theme.RiyoSpacing.xs)) {
                com.riyo.app.ui.design.RiyoSettingsRow(com.riyo.app.ui.design.RiyoGlyphs.Safety, c.teal, "Permissions & access", "What Riyo can use, and its status, in one place") { nav.to(Routes.ACCESS) }
                com.riyo.app.ui.design.RiyoSettingsRow(com.riyo.app.ui.design.RiyoGlyphs.Privacy, c.deepTeal, "Data & privacy", "Sensitive content, retention, forgetting data") { nav.to(Routes.PRIVACY) }
            }
        }
        item { com.riyo.app.ui.design.RiyoSectionHeader("System") }
        item {
            RiyoCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(com.riyo.app.ui.theme.RiyoSpacing.xs)) {
                com.riyo.app.ui.design.RiyoSettingsRow(com.riyo.app.ui.design.RiyoGlyphs.Data, c.brown, "System", "Keep Riyo running, back up your setup, samples, pilot report") { nav.to(Routes.settings(SettingsSection.SYSTEM)) }
                // Developer-only: debug builds show validation metrics; release builds never include this row.
                if (isDebuggable) com.riyo.app.ui.design.RiyoSettingsRow(com.riyo.app.ui.design.RiyoGlyphs.Diagnostics, c.olive, "Diagnostics", "Developer counts (debug builds only)") { nav.to(Routes.DIAGNOSTICS) }
            }
        }
        item { About(vm, nav) }
        }

        if (section == SettingsSection.NOTIFICATIONS) {
        // RIYO RELAY (docs/RIYO_RELAY_ALGORITHM.md): notifications live in Riyo, and Riyo tells you what matters.
        item {
            RiyoCard {
                val relaying = s.relayAll || s.riyoOnlyApps.isNotEmpty()
                var canNotify by remember { mutableStateOf(vm.relayCanNotify()) }
                androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { canNotify = vm.relayCanNotify(); onPauseOrDispose { } }
                ToggleRow(
                    title = "Riyo relay",
                    body = "Off by default. When on, notifications leave your phone's shade and wait in Riyo, and Riyo tells you once: " +
                        "priority people and what needs you at once, everything else in one quiet line per app, the rest in the evening summary. " +
                        "Opening the app or the chat clears it in Riyo too. Calls, codes, money, security and alarms always stay on your phone.",
                    checked = s.relayAll,
                    onChange = { on -> if (on) confirmRelay = true else vm.setRelayAll(false) },
                )
                if (relaying && !canNotify) {
                    Spacer(Modifier.height(8.dp))
                    Text("Relay paused: Riyo can't notify you, so everything stays on your phone.", style = MaterialTheme.typography.bodySmall, color = c.attention)
                    TextButton(onClick = { com.riyo.app.service.AccessReader.openSettings(context, com.riyo.app.domain.access.AccessKind.ALERTS, false) },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("Allow Riyo's notifications", color = c.teal) }
                }
                if (relaying) {
                    Spacer(Modifier.height(8.dp))
                    ToggleRow(
                        title = "Missed calls too",
                        body = "Off: missed calls stay on your phone. On: they wait in Riyo, and a missed call from a priority person still alerts you. " +
                            "A call that is ringing or in progress always stays on your phone.",
                        checked = s.relayMissedCalls,
                        onChange = vm::setRelayMissedCalls,
                    )
                }
            }
        }
        item {
            RiyoCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(com.riyo.app.ui.theme.RiyoSpacing.xs)) {
                com.riyo.app.ui.design.RiyoSettingsRow(com.riyo.app.ui.design.RiyoGlyphs.Notification, c.sun, "Priority people & chats",
                    "Who reaches you at once. Everyone else waits, bundled") { nav.to(Routes.settings(SettingsSection.PRIORITY)) }
            }
        }
        item {
            RiyoCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(com.riyo.app.ui.theme.RiyoSpacing.xs)) {
                val digestOn = s.digestEnabled
                val canPost = rememberCanPost()
                com.riyo.app.ui.design.RiyoSettingsRow(com.riyo.app.ui.design.RiyoGlyphs.Later, c.terracotta, "Calm summary",
                    if (digestOn) "On · ${com.riyo.app.domain.engine.DigestTimes.label(s.digestHours)} · tap to turn off"
                    else "Off · what needs you, twice a day, instead of checking") {
                    if (digestOn) vm.setDigest(false) else { vm.setDigest(true); if (!canPost()) say("Calm summary on. Allow Riyo's reminders in Permissions & access to receive it") }
                }
                com.riyo.app.ui.design.RiyoSettingsRow(com.riyo.app.ui.design.RiyoGlyphs.Insight, c.teal, "Flow Guard",
                    if (s.flowGuard) "On · low-priority notifications wait while you're in a stretch · tap to turn off"
                    else "Off · keep the shade calm while you're focused in one app") { vm.setFlowGuard(!s.flowGuard) }
            }
        }
        item {
            RiyoCard {
                ToggleRow(
                    title = "Let Riyo clear your notification shade",
                    body = "Off by default. When on, a notification leaves your phone's notification shade once Riyo has dealt with it: " +
                        "you opened it in Riyo, you marked it Handled, its order, ride or trip finished, or it was filtered noise. Codes, money, security, calls, " +
                        "anything you pinned, anything that still needs you, and anything Riyo isn't sure about always stay. " +
                        "Riyo keeps its own record. Android limitation: the app's sound has already played by then.",
                    checked = s.autoClearNoise,
                    onChange = vm::setAutoClearNoise,
                )
                // Per app: read it in Riyo instead of on the phone (opening the app marks it seen; needs Srio's usage access).
                if (apps.isNotEmpty()) StraightToRiyo(apps, s.riyoOnlyApps, usage = s.behaviour.enabled, onToggle = vm::setRiyoOnly)
                Spacer(Modifier.height(12.dp))
                Text(
                    "Riyo sends notifications of its own only for the relay, the summaries and reminders you turned on. It never asks you to open it.",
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
                        else nav.to(Routes.ACCESS)                     // never a dialog from here
                    },
                )
            }
        }

        // Life 4A: one quiet notification on the day of a moment you asked Riyo to remember.
        item {
            RiyoCard {
                ToggleRow(
                    title = "Moment reminders",
                    body = "On the day of a birthday or another moment you asked Riyo to remember, one quiet notification at 9 AM. " +
                        "The lock screen shows no name. You can also turn it off for a single moment in People.",
                    checked = s.momentAlerts,
                    onChange = vm::setMomentAlerts,
                )
            }
        }

        }

        if (section == SettingsSection.PRIORITY) {
            item { LaunchedEffect(Unit) { vm.loadPriority() } }
            val list = candidates
            when {
                list == null -> Unit
                list.isEmpty() -> item {
                    RiyoCard { Text("No conversations yet. People and chats who message you will appear here.", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary) }
                }
                else -> {
                    val shown = if (showAllPriority) list else list.take(maxOf(20, list.count { it.priority }))
                    item {
                        Text("Tick the people and chats who should reach you at once. Groups wait, bundled, unless you tick them or someone mentions you. " +
                            "Riyo suggests from the messages it has seen (never your call log), and may ask about a chat you always open; it never changes this list by itself.",
                            style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                    items(shown.size) { i ->
                        val p = shown[i]
                        RiyoCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                com.riyo.app.ui.components.AppIcon(p.pkg, p.appName, 32.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    Text("${if (p.group) "Group · " else ""}${p.appName} · ${p.count} in 30 days" + (if (p.engaged > 0) " · you opened ${p.engaged}" else ""),
                                        style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                                }
                                androidx.compose.material3.Switch(p.priority, { v -> vm.setPriority(p, v) },
                                    modifier = Modifier.semantics { contentDescription = "${p.name} is a priority" })
                            }
                        }
                    }
                    if (!showAllPriority && list.size > shown.size) item {
                        TextButton(onClick = { showAllPriority = true }) { Text("Show all ${list.size}", color = c.teal) }
                    }
                }
            }
        }

        if (section == SettingsSection.SYSTEM) {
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
                    TextButton(onClick = { nav.to(Routes.ACCESS) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("Review access") }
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
                    "Save your rules, your own areas and mode adjustments to a file you choose, to restore after a reinstall or on a new phone. " +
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

        // Pilot: a counts-only report the tester looks at and shares themselves (Riyo has no Internet permission).
        item {
            RiyoCard {
                Text("Pilot report", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Help whoever gave you Riyo see how it's working on this phone. The report is counts only: how many notifications, " +
                        "what Riyo held or surfaced, minutes in Riyo, crashes, which permissions are on. Never your messages, names, numbers, contacts or places. " +
                        "Riyo can't send it; you see it first and share it yourself.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(pilotName, { pilotName = it.take(30) }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true,
                    label = { Text("Name on your reports (optional)") }, placeholder = { Text("e.g. Arjun") })
                androidx.compose.foundation.layout.Row(Modifier.padding(top = 4.dp)) {
                    TextButton(onClick = { vm.setPilotName(pilotName); scope.launch { pilotPreview = vm.pilotPreview() } }) { Text("See what's in it") }
                    TextButton(onClick = { vm.setPilotName(pilotName); vm.sharePilot { ok -> if (!ok) say("Couldn't open sharing") } }) { Text("Share report") }
                }
            }
        }

        }
    }
    // The relay says what it can't undo before it starts (docs/RIYO_RELAY_ALGORITHM.md §1.7).
    if (confirmRelay) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmRelay = false },
            title = { Text("Let Riyo relay your notifications?") },
            text = {
                Text("Notifications will leave your phone's shade and wait in Riyo. Riyo tells you about priority people and what needs you at once, " +
                    "and bundles the rest, one line per app.\n\n" +
                    "• Calls, codes, money, security and alarms always stay on your phone.\n" +
                    "• If Riyo can't notify you, nothing is moved.\n" +
                    "• Android doesn't let Riyo put another app's notification back: turning this off stops relaying, but what already moved stays in Riyo.\n" +
                    "• The app's own sound may still play once; make it Silent in its settings if you like.",
                    style = MaterialTheme.typography.bodySmall)
            },
            confirmButton = { TextButton(onClick = {
                confirmRelay = false
                vm.setRelayAll(true)
                if (!vm.relayCanNotify()) say("Allow Riyo's notifications first; until then everything stays on your phone")
                nav.to(Routes.settings(SettingsSection.PRIORITY))
            }) { Text("Turn on") } },
            dismissButton = { TextButton(onClick = { confirmRelay = false }) { Text("Not now") } },
        )
    }
    // Exactly what the pilot report contains, before anything is shared.
    pilotPreview?.let { text ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pilotPreview = null },
            title = { Text("What's in the report") },
            text = {
                Text(text, style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                    modifier = Modifier.heightIn(max = 460.dp).verticalScroll(androidx.compose.foundation.rememberScrollState()))
            },
            confirmButton = { TextButton(onClick = { pilotPreview = null; vm.sharePilot { ok -> if (!ok) say("Couldn't open sharing") } }) { Text("Share") } },
            dismissButton = { TextButton(onClick = { pilotPreview = null }) { Text("Close") } },
        )
    }
}

/**
 * STRAIGHT TO RIYO — apps you choose to read in Riyo instead of on your phone. Their notifications leave
 * the phone's shade as they arrive and wait in Riyo; opening the app yourself marks them seen. Android
 * plays an app's sound before Riyo can act, so each app chosen shows whether it still pings, with one tap
 * to its own notification settings to make it Silent (a silent app's notifications still reach Riyo).
 * Codes, calls, money and security always stay on the phone.
 */
@Composable
private fun StraightToRiyo(apps: List<Triple<String, String, Int>>, chosen: Set<String>, usage: Boolean, onToggle: (String, Boolean) -> Unit) {
    val c = com.riyo.app.ui.theme.RiyoTheme.colors
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var all by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    // Chosen apps first, then the busiest; a short list unless you ask for all.
    val ordered = apps.sortedByDescending { it.first in chosen }
    val shown = if (all) ordered else ordered.take(maxOf(8, chosen.size))
    Spacer(Modifier.height(16.dp))
    Text("Straight to Riyo", style = MaterialTheme.typography.titleSmall)
    Text("Choose apps to read in Riyo instead of on your phone. Their notifications leave your notification shade and wait here; Riyo tells you about them (at once for your priority people, otherwise one quiet line per app). " +
        (if (usage) "Opening the app yourself marks them seen. " else "Turn on Behaviour measurement (Srio) so opening the app marks them seen; until then, mark them done in Riyo. ") +
        "Codes, calls, money and security always stay on your phone.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    shown.forEach { (pkg, name, count) ->
        val on = pkg in chosen
        val loud = com.riyo.app.service.AppLoudness.of(pkg)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            com.riyo.app.ui.components.AppIcon(pkg, name, 32.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.bodyLarge)
                Text(when {
                    !on -> "$count this week"
                    loud == true -> "In Riyo · still pings when it arrives"
                    loud == false -> "In Riyo · silent"
                    else -> "In Riyo"
                }, style = MaterialTheme.typography.bodySmall, color = if (on && loud == true) c.attention else c.textMuted)
                if (on && loud != false) androidx.compose.material3.TextButton(onClick = {
                    com.riyo.app.service.AccessReader.openAppNotificationSettings(ctx, pkg)
                }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("Make $name silent", color = c.teal) }
            }
            androidx.compose.material3.Switch(on, { v -> onToggle(pkg, v) },
                modifier = Modifier.semantics { contentDescription = "Send $name straight to Riyo" })
        }
    }
    if (!all && apps.size > shown.size) androidx.compose.material3.TextButton(onClick = { all = true }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
        Text("Show all ${apps.size} apps", color = c.teal)
    }
}

/** The sub-pages of Settings. Null is the index. */
enum class SettingsSection { NOTIFICATIONS, SYSTEM, PRIORITY }

/** About Riyo: the approved stacked logo (emblem only on dark), version, tagline. */
@Composable
private fun About(vm: SettingsViewModel, nav: Nav) {
    val c = com.riyo.app.ui.theme.RiyoTheme.colors
    Column(Modifier.fillMaxWidth().padding(top = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        com.riyo.app.ui.design.RiyoLogo(com.riyo.app.ui.design.LogoVariant.STACKED, height = 132.dp)
        Spacer(Modifier.height(com.riyo.app.ui.theme.RiyoSpacing.s))
        Text("Riyo ${BuildConfigInfo.VERSION}", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
        Text(androidx.compose.ui.res.stringResource(com.riyo.app.R.string.tagline), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        TextButton(onClick = { vm.replayOnboarding(); nav.restartOnboarding() }, modifier = Modifier.padding(top = 4.dp)) {
            Text("Show introduction again")
        }
    }
}
