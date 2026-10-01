package com.riyo.app.ui.screens

import com.riyo.app.ui.design.RiyoIcons

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyo.app.domain.engine.RetentionPolicy
import com.riyo.app.service.NotificationAccess
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.SettingsViewModel
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel
import com.riyo.app.ui.components.rememberNotificationAccess

@Composable
fun PrivacyCenterScreen(nav: Nav, vm: SettingsViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val stored by vm.storedCount.collectAsStateWithLifecycle()
    val granted = rememberNotificationAccess()
    val context = LocalContext.current
    var confirm by remember { mutableStateOf<String?>(null) }
    val peopleCounts by vm.peopleCounts.collectAsStateWithLifecycle()
    val s = settings ?: return

    RiyoScaffold(title = "Privacy Center", onBack = nav::back) {
        item {
            Text(
                "Your notifications can contain sensitive information.\nRiyo processes them locally on your device.",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            )
        }
        item {
            RiyoCard {
                Text("$stored", style = MaterialTheme.typography.displaySmall)
                Text("notifications stored on this phone", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Text("Kept for ${s.retentionDays} day${if (s.retentionDays == 1) "" else "s"}, then deleted automatically.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        item { SectionLabel("How Riyo handles your data", Modifier.padding(start = 4.dp)) }
        item {
            RiyoCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrivacyPoint(com.riyo.app.ui.design.RiyoGlyphs.Phone, "On-device only",
                        "Categorizing, ranking, learning and summaries all run locally. There is no Riyo server and no account.")
                    PrivacyPoint(com.riyo.app.ui.design.RiyoGlyphs.Offline, "Physically offline",
                        "This app does not request the Internet permission, so Android blocks every network connection it could make.")
                    PrivacyPoint(com.riyo.app.ui.design.RiyoGlyphs.Ignore, "Not backed up",
                        "Riyo opts out of Android cloud backup and device transfer. History never lands in a backup.")
                    PrivacyPoint(com.riyo.app.ui.design.RiyoGlyphs.Privacy, "Never sold or shared", "No ads, no analytics SDKs, no data brokers. Ever.")
                    PrivacyPoint(com.riyo.app.ui.design.RiyoGlyphs.Insight, "Cloud AI: off",
                        "Not available in this version. If it's ever added, it will be opt-in, explain exactly what is sent, and stay off until you turn it on.")
                }
            }
        }

        item { SectionLabel("What Riyo stores", Modifier.padding(start = 4.dp)) }
        item {
            RiyoCard {
                Text(
                    "For each notification: the app, title, text, time, and Riyo's reading of it (Space, priority, event such as amount or due date). " +
                        "Plus what you taught it: rules, reminders, your “more / less like this” feedback, and counts of what you opened or swiped away. Nothing else: no location, no identifiers, " +
                        "and your contacts are never copied: an optional setting only checks whether a sender is a saved contact, and People keeps only the people and dates you confirm " +
                        "(a name, your relationship, the date, a link to open the contact). Never a phone number or an email address.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item { SectionLabel("What Android allows (and doesn't)", Modifier.padding(start = 4.dp)) }
        item {
            RiyoCard {
                Text(
                    "Riyo sees a notification only after Android has shown it. It can't stop the original app's sound or vibration, " +
                        "read old notifications you cleared before granting access, or see content an app hides. " +
                        "Riyo helps you stop reacting to every notification; it doesn't block them.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item { SectionLabel("Controls", Modifier.padding(start = 4.dp)) }
        item {
            RiyoCard {
                ToggleRow(
                    title = "Process notifications",
                    body = if (s.processingEnabled) "Riyo is organizing new notifications." else "Paused: new notifications are not stored or analyzed.",
                    checked = s.processingEnabled,
                    onChange = vm::setProcessingEnabled,
                )
                Spacer(Modifier.height(16.dp))
                Text("Keep history for", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RetentionPolicy.ALLOWED_DAYS.forEach { d ->
                        FilterChip(selected = s.retentionDays == d, onClick = { vm.setRetentionDays(d) }, label = { Text(if (d == 1) "1 day" else "$d days") })
                    }
                }
            }
        }
        // Optional at-rest encryption. Applied by restarting Riyo (the database is converted before it opens).
        item {
            RiyoCard {
                val encrypted = vm.storageEncrypted
                ToggleRow(
                    title = "Encrypt stored data",
                    body = (if (encrypted) "On: Riyo's database is encrypted with a key kept in this phone's secure hardware (Android Keystore)."
                    else "Off: Riyo's database is protected by Android's app sandbox. Turn on to also encrypt it with a key only this phone holds.") +
                        if (vm.storageConversionFailed) " The last change couldn't be applied, so nothing was changed." else "",
                    checked = encrypted,
                    onChange = { confirm = if (it) "encrypt" else "decrypt" },
                )
            }
        }
        item { NavRow("Per-app controls", "Exclude apps entirely, or prioritize and mute them") { nav.to(Routes.APPS) } }
        item {
            NavRow(
                if (granted) "Notification access: on" else "Notification access: off",
                "Turn it off in system settings to disable Riyo completely",
            ) { NotificationAccess.openSettings(context) }
        }

        item { SectionLabel("Delete", Modifier.padding(start = 4.dp)) }
        item {
            RiyoCard {
                OutlinedButton(onClick = { confirm = "history" }, modifier = Modifier.fillMaxWidth()) {
                    Icon(RiyoIcons.Delete, null, Modifier.padding(end = 8.dp))
                    Text("Delete all notification history")
                }
                if (peopleCounts.first + peopleCounts.second > 0) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { confirm = "people" }, modifier = Modifier.fillMaxWidth()) {
                        Icon(RiyoIcons.Delete, null, Modifier.padding(end = 8.dp))
                        Text("Clear people and moments (${peopleCounts.first} / ${peopleCounts.second})")
                    }
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { confirm = "everything" }, modifier = Modifier.fillMaxWidth()) {
                    Text("Erase everything (history, rules, learning, people)", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (confirm == "people") AlertDialog(
        onDismissRequest = { confirm = null },
        title = { Text("Clear people and moments?") },
        text = { Text("Every person and moment you told Riyo about is deleted from this phone. Your contacts themselves are not touched.") },
        confirmButton = { TextButton(onClick = { confirm = null; vm.clearPeople() }) { Text("Clear", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
    )

    if (confirm == "encrypt" || confirm == "decrypt") {
        val on = confirm == "encrypt"
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (on) "Encrypt stored data?" else "Turn off encryption?") },
            text = {
                Text(
                    (if (on) "Riyo will restart and encrypt its database. Nothing is deleted, and nothing leaves the phone. " +
                        "While this is on, developer tools that copy Riyo's database over USB can't read it."
                    else "Riyo will restart and store its database unencrypted again (still private to Riyo). Nothing is deleted.")
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    vm.requestEncryption(on)
                    restartRiyo(context)
                }) { Text("Restart Riyo") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }

    confirm?.takeIf { it == "history" || it == "everything" }?.let { which ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (which == "history") "Delete all history?" else "Erase everything?") },
            text = {
                Text(
                    if (which == "history") "All $stored stored notifications are permanently deleted from this phone. Rules and learning are kept."
                    else "History, rules and everything Riyo learned are permanently deleted. Settings are kept."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (which == "history") vm.deleteAllHistory() else vm.resetEverything()
                    confirm = null
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

@Composable
fun ToggleRow(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun NavRow(title: String, body: String, onClick: () -> Unit) {
    RiyoCard(onClick = onClick, modifier = Modifier.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(RiyoIcons.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Restart Riyo so a storage change (encryption on/off) is applied before the database opens. */
private fun restartRiyo(context: android.content.Context) {
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
    launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
    context.startActivity(launch)
    Runtime.getRuntime().exit(0)
}
