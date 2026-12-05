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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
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
    val hiddenPeople by vm.hiddenPeople.collectAsStateWithLifecycle()
    val removal by vm.removal.collectAsStateWithLifecycle()
    val s = settings ?: return
    // A1 Q1 a / Q2 a: which sealed lists can't be read (key names only), from a fresh read whenever this page shows or settings change.
    var resumes by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { resumes++; onPauseOrDispose { } }
    var sealed by remember { mutableStateOf(s.sealedUnavailable to s.sealedUnreadable) }
    androidx.compose.runtime.LaunchedEffect(s, resumes) { sealed = vm.sealedState() }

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

        // "Proof, not promises" (Master Contract v2.3 #54): what Android itself counted as sent by Riyo's app id, read fresh on
        // every visit. Wording in SentProof, approved by name on 5 Dec 2026.
        item {
            val proof = remember(resumes) { com.riyo.app.domain.engine.SentProof.lines(android.net.TrafficStats.getUidTxBytes(android.os.Process.myUid())) }
            RiyoCard {
                Text(proof.headline, style = if (proof.counted) MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(proof.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = {
                    runCatching {
                        context.startActivity(
                            android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null))
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }) { Text(com.riyo.app.domain.engine.SentProof.SETTINGS_BUTTON) }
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
                // The first two sentences are unchanged. From "Nothing else" to the end of the paragraph, the text is the owner's Stage 1A
                // wording line of 27 Nov 2026 (LINE1, approved by name): their row 20 b merged with the labels wording W-5b, exactly as
                // approved, so it names collections (Lio Stage 1A) and keeps "(a name, up to 3 labels and the relationship context you write, the date)".
                // Signed RIO Amendment A (circles phase 0 R4, W-C32; Q-R3): the same paragraph with the circles clause after the remembered dates.
                // DRAFT wording, not yet approved by name: it awaits the owner's approval by name (plan R4 line A, still draft).
                Text(
                    "For each notification: the app, title, text, time, and Riyo's reading of it (area, priority, event such as amount or due date). " +
                        "Plus what you taught it: rules, reminders, your “more / less like this” feedback, and counts of what you opened or swiped away. " +
                        "Plus what you add yourself: Moments, labels, collections and the people you link in Lio, people and remembered dates (a name, up to 3 labels and the relationship context you write, the date), your circles (the name you give each, who is in it and, if you move it, its place in the RIO Circle picture), the subscriptions and AutoPay records you keep, goals and experiments you chose, your intentions and Rituals, Mirror notes, and your name and birth date if you gave them. Riyo also keeps counts and times worked out from how you use your phone and, with your permission, steps from Health Connect. Riyo copies no phone numbers, email addresses or photos from your contacts. All of it stays on this phone.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Mio MB-2 S-16 (A22-30, A22-33, A22-R2-4 (b), R3C (2), (3)): one card, no heading (V-21), after the "What Riyo stores" block.
        // W-29, W-28, W-31 (the code and guess sentences) and W-87 (UNAPPROVED, batch). W-86 is NOT built (flagged: its first clause is
        // not checked against every store, spec section 11 item 16).
        item {
            RiyoCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        com.riyo.app.domain.mio.recurring.RecurringStrings.PRIVACY_RECORDS, com.riyo.app.domain.mio.recurring.RecurringStrings.PRIVACY_PAYMENTS_KEPT,
                        com.riyo.app.domain.mio.recurring.RecurringStrings.PRIVACY_ONE_WAY_CODE, com.riyo.app.domain.mio.recurring.RecurringStrings.PRIVACY_ONE_WAY_GUESS,
                        com.riyo.app.domain.mio.recurring.RecurringStrings.PRIVACY_CANCELLED_KEPT,
                    ).forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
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
        // Contract v4 Decision 10: one switch for names on Home (and the same collapsed lists in Spio, Centre and History).
        // Moved here from Settings → Notifications (product decision 2026-10-04); behaviour unchanged.
        item {
            RiyoCard {
                ToggleRow(
                    title = "Hide names on Home",
                    body = "Off: Home may show who a message is from: a name, a group, or a masked number. On: only the app and how many, " +
                        "like \"WhatsApp · 2 new messages\". Dio, the Notification Centre and History follow the same rule. Message text, amounts " +
                        "and merchants are never shown on Home either way.",
                    checked = s.hideNames,
                    onChange = vm::setHideNames,
                )
            }
        }
        // Contract v4 Decision 7: what is stored, for how long, and that it is encrypted. Not a switch: always on.
        item {
            RiyoCard {
                Text("Encrypted on this phone, always", style = MaterialTheme.typography.titleSmall)
                Text("Riyo stores the title and text of your notifications on this phone for ${s.retentionDays} ${if (s.retentionDays == 1) "day" else "days"} " +
                    "(you choose 1, 3, 7 or 30 above), encrypted with a key kept in this phone's Android Keystore. It can't be turned off, and nothing leaves the phone. " +
                    A20_TEXT_NOT_SHOWN_SENTENCE,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        // A1 Q1 a: a saved list that can't be read is said here, never shown as empty in silence. Q2 a: one that can never be opened
        // with this phone's key stays as stored unless you start it fresh, behind a confirmation.
        if (sealed.first.isNotEmpty()) item {
            RiyoCard {
                Text(SEALED_UNAVAILABLE_LINE, style = MaterialTheme.typography.bodyMedium)
                if (sealed.second.isNotEmpty()) {
                    Text(SEALED_UNREADABLE_LINE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { confirm = "fresh" }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text(START_FRESH_ACTION) }
                }
            }
        }
        item { NavRow("Per-app controls", "Exclude apps entirely, or prioritize and mute them") { nav.to(Routes.APPS) } }
        item {
            NavRow(
                if (granted) "Notification access: on" else "Notification access: off",
                "Manage it in Riyo access; turning it off disables Riyo completely",
            ) { nav.to(Routes.ACCESS) }
        }

        // Gate 3, Riyo Core People Directory: hidden people, and people being removed (counts only: they are sealed).
        if (hiddenPeople.isNotEmpty() || removal.first > 0) {
            item { SectionLabel("People & privacy", Modifier.padding(start = 4.dp)) }
            item {
                RiyoCard {
                    if (hiddenPeople.isNotEmpty()) {
                        Text("Hidden people", style = MaterialTheme.typography.titleSmall)
                        Text("Not in People or pickers. Their days stay your reminders.", style = MaterialTheme.typography.bodySmall)
                        hiddenPeople.forEach { p ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                // Gate 7A: open their detail (their relationship context, Rituals, dates); they stay hidden.
                                TextButton(onClick = { nav.to(Routes.person(p.id)) }, Modifier.weight(1f)) { Text(p.name, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium) }
                                TextButton(onClick = { vm.unhide(p) }) { Text("Show again") }
                            }
                        }
                    }
                    if (removal.first > 0) {
                        if (hiddenPeople.isNotEmpty()) Spacer(Modifier.height(12.dp))
                        val n = removal.first
                        Text(if (n == 1) "1 person is being removed" else "$n people are being removed", style = MaterialTheme.typography.titleSmall)
                        Text("They're already gone from Riyo. The cleanup finishes within 7 days; it can't be undone.", style = MaterialTheme.typography.bodySmall)
                        if (removal.second > 0) {
                            Text("Riyo couldn't finish removing ${if (removal.second == 1) "1 person" else "${removal.second} people"} yet.",
                                style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { vm.retryRemoval() }) { Text("Retry") }
                        }
                    }
                }
            }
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
                        // OD-07 a, Q-10a a (wording P-10b, owner-approved by name 25 Nov): the count moves into the confirmation.
                        Text("Clear people and moments")
                    }
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { confirm = "everything" }, modifier = Modifier.fillMaxWidth()) {
                    Text("Erase everything", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (confirm == "people") AlertDialog(
        onDismissRequest = { confirm = null },
        title = { Text("Clear people and moments?") },
        // Wording P-10c, owner-approved by name 25 Nov: the only count, in the delete confirmation.
        text = { Text(clearPeopleConfirmText(peopleCounts.first, peopleCounts.second)) },
        confirmButton = { TextButton(onClick = { confirm = null; vm.clearPeople() }) { Text("Clear", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
    )

    if (confirm == "fresh") AlertDialog(
        onDismissRequest = { confirm = null },
        title = { Text(START_FRESH_TITLE) },
        text = { Text(startFreshConfirmText(sealed.second)) },
        confirmButton = { TextButton(onClick = { confirm = null; vm.startUnreadableListsFresh(sealed.second) }) { Text(START_FRESH_CONFIRM, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
    )

    // Mio MB-2 S-15 (signed M4 DH-B, DH-C; Q7): Delete history says W-92 (no count, V-18) and then W-33, runs as ONE transaction with a
    // "Deleting" state and no result claimed before the commit, and on failure says W-80 with Cancel only (V-19). The deleting state is
    // as drawing R3 S-15 records V-20: a progress bar, both buttons dimmed, and no words; "Deleting" (SL-14) is only the bar's
    // spoken label (drawings ACCESSIBILITY A-14; Master's choice on the MB-2 129 re-check's M-1, CHOICE_LOG, 28 Nov). The words W-92,
    // W-33, W-80 and SL-14 are UNAPPROVED (batch). X-01 to X-04 ("Privacy Center", "Delete all history?", "Delete", "Cancel") stay.
    val deleteState by vm.deleteHistory.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(deleteState) {
        if (deleteState == SettingsViewModel.DeleteHistoryState.DONE) { confirm = null; vm.deleteHistoryDismissed() }
    }
    if (confirm == "history") {
        val words = com.riyo.app.domain.mio.recurring.RouteBWords
        val deleting = deleteState == SettingsViewModel.DeleteHistoryState.DELETING
        val failed = deleteState == SettingsViewModel.DeleteHistoryState.FAILED
        AlertDialog(
            onDismissRequest = { if (!deleting) { confirm = null; vm.deleteHistoryDismissed() } },
            title = { Text("Delete all history?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (failed) Text(words.t("W-80"))
                    else {
                        Text(words.t("W-92"))
                        Text(com.riyo.app.domain.mio.recurring.RecurringStrings.DELETE_HISTORY_KEEPS_RECORDS)
                        if (deleting) LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().semantics { contentDescription = words.t("SL-14"); liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
            },
            confirmButton = {
                if (!failed) DeleteHistoryConfirm(enabled = !deleting) { vm.deleteAllHistory() }
            },
            dismissButton = { TextButton(enabled = !deleting, onClick = { confirm = null; vm.deleteHistoryDismissed() }) { Text("Cancel") } },
        )
    }

    confirm?.takeIf { it == "everything" }?.let { _ ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Erase everything?") },
            text = {
                Text(
                    "Everything Riyo stores is permanently deleted from this phone: notification history, people and moments, Lio memories, Fio history, what Riyo learned, rules, settings and diagnostics. " +
                        "Riyo restarts at the beginning and won't read notifications until you set it up again. Your calendar and Health Connect data are not touched."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.resetEverything()
                    confirm = null
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

/**
 * The Delete history dialog's confirm button (X-03 "Delete"): in the error colour while it can be pressed, and dimmed with Cancel
 * while Delete history runs (drawing R3 S-15 records V-20 "buttons dimmed"; the 129 fix-and-screens re-check's C-1). The colour is
 * the button's own content colour, so its disabled colour takes over; a colour set on the Text itself would never dim.
 */
@Composable
internal fun DeleteHistoryConfirm(enabled: Boolean, onDelete: () -> Unit) {
    TextButton(enabled = enabled, onClick = onDelete, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Delete") }
}

@Composable
fun ToggleRow(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        com.riyo.app.ui.design.RiyoDomainSwitch(checked = checked, onChange = onChange) // Look 2 (E-21): 44 x 26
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

/**
 * Wording P-10c (owner-approved by name 25 Nov), with the singular approved by name 25 Nov: a count of one reads
 * "1 person" / "1 moment"; every other number (0 included) keeps "people" / "moments".
 */
internal fun clearPeopleConfirmText(people: Int, moments: Int): String =
    "This deletes ${if (people == 1) "1 person" else "$people people"} and ${if (moments == 1) "1 moment" else "$moments moments"} from this phone. " +
        "Your contacts themselves are not touched."

// A1 Q1 a and Q2 a (owner line 25 Nov 2026): new wording, not shipped until the owner approves it by name.
internal const val SEALED_UNAVAILABLE_LINE = "Some of your saved answers can't be read right now. Nothing was deleted."   // PROPOSED wording, owner approval pending
internal const val SEALED_UNREADABLE_LINE = "Some of them can't be opened with this phone's key. Riyo keeps them as they are unless you start them fresh."   // PROPOSED wording, owner approval pending
internal const val START_FRESH_ACTION = "Start these lists fresh"   // PROPOSED wording, owner approval pending
internal const val START_FRESH_TITLE = "Start these lists fresh?"   // PROPOSED wording, owner approval pending
internal const val START_FRESH_CONFIRM = "Start fresh"   // PROPOSED wording, owner approval pending
/** What each sealed list is, in the confirmation (by key name; never its content). */
internal val SEALED_LIST_LABELS = mapOf(
    com.riyo.app.data.prefs.SealedLists.NOT_NOW to "your “Not now” answers",   // PROPOSED wording, owner approval pending
    com.riyo.app.data.prefs.SealedLists.FORGOTTEN to "patterns you told Riyo to forget",   // PROPOSED wording, owner approval pending
    com.riyo.app.data.prefs.SealedLists.BILL_LINKS to "your “Same bill?” answers",   // PROPOSED wording, owner approval pending
    com.riyo.app.data.prefs.SealedLists.ALLOWED to "your Contacts only list",   // PROPOSED wording, owner approval pending
    com.riyo.app.data.prefs.SealedLists.MEMORY to "what Riyo learned from your answers to suggestions",   // PROPOSED wording, owner approval pending
)

/** The confirmation's text, naming the lists that would start fresh. */
internal fun startFreshConfirmText(names: Set<String>): String =
    "Riyo can't open these with this phone's key: ${names.sorted().mapNotNull { SEALED_LIST_LABELS[it] }.joinToString(", ")}. " +   // PROPOSED wording, owner approval pending
        "Starting fresh removes them from this phone and Riyo begins new ones. Answers you gave since are kept. This can't be undone."   // PROPOSED wording, owner approval pending

/** Restart Riyo so a storage change (encryption on/off) is applied before the database opens. */
private fun restartRiyo(context: android.content.Context) {
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
    launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
    context.startActivity(launch)
    Runtime.getRuntime().exit(0)
}
