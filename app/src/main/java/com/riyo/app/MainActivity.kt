package com.riyo.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.riyo.app.ui.RiyoApp
import com.riyo.app.ui.storageRead
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Hardening D-8: no picture of Riyo in the app switcher (release builds only; debug leaves screenshots open).
        RecentsProtection.apply(this)
        com.riyo.app.ui.LaunchRoute.offer(intent?.getStringExtra(com.riyo.app.ui.LaunchRoute.EXTRA))
        // Gate C: a birthday card image shared to Riyo (read once; not again after rotation).
        if (savedInstanceState == null) com.riyo.app.ui.IncomingCard.offer(intent)
        // D1 (S6a): Lio looks for possible moments every 30 minutes, only while Riyo is on screen (this activity STARTED);
        // it replaces the loop Home used to start. Not while storage can't be opened (Home isn't shown then either).
        (application as RiyoApplication).container.let { c ->
            if (c.storageProblem == null) com.riyo.app.data.repository.LioScanScheduler.attach(this, lifecycleScope) { c.lio.scan() }
        }
        // A settings file that can't be read is the storage-read state (S1), never a crash; the theme then follows the phone.
        val settings = (application as RiyoApplication).container.let { c -> c.settings.settings.storageRead(c, "MainActivity.theme") }
        // Core Amendment D (app lock, W-2 item 1): one gate around both screens below, so every way into Riyo is checked once.
        val lock = (application as RiyoApplication).container.appLock
        val lockUi = com.riyo.app.ui.lock.AppLockUi(lock, lock.credentialFor(this))
        // Clause (9) and Q-D3: the screenshot switch, and the Recents picture while the lock is on, follow the stored switches.
        lifecycleScope.launch { lock.view.collect { v -> RecentsProtection.update(this@MainActivity, RecentsProtection.protectionFor(v)) } }
        setContent {
            // Appearance: follow the phone unless the user chose light or dark in Settings.
            val mode by settings.collectAsState(initial = null)
            val dark = when (mode?.themeMode) {
                "LIGHT" -> false
                "DARK" -> true
                else -> isSystemInDarkTheme()
            }
            // One storage screen at a time, inside the one gate: storage that can't be opened (SD-1 to SD-7) first, else a read
            // that failed after the open (S1: W-1, W-4, W-5, Try again only). Either replaces every Riyo screen.
            val container = (application as RiyoApplication).container
            val readProblem by container.reads.problem.collectAsState()
            val problem: StorageScreen? = container.storageProblem?.let { storageScreen(it) } ?: readProblem?.let { storageReadScreen(it) }
            RiyoTheme(dark = dark) { com.riyo.app.ui.lock.AppLockGate(lockUi) { if (problem != null) StorageErrorScreen(problem) { restart() } else RiyoApp() } }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        com.riyo.app.ui.LaunchRoute.offer(intent.getStringExtra(com.riyo.app.ui.LaunchRoute.EXTRA))
        com.riyo.app.ui.IncomingCard.offer(intent)
    }

    /** Try again from a fresh process (the key may be available after unlocking the phone). */
    private fun restart() {
        startActivity(android.content.Intent(this, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK))
        Runtime.getRuntime().exit(0)
    }

    // Pilot: opens and minutes in Riyo (counts only).
    override fun onStart() {
        (application as RiyoApplication).container.appLock.screenStarted()   // Core Amendment D clause (4): back after 1 minute = locked
        super.onStart(); com.riyo.app.service.AppForeground.visible = true; com.riyo.app.service.PilotUsage.started()
        // Gate 3, Riyo Core: people deleted 7+ days ago are removed when Riyo comes to the foreground (no background job).
        (application as RiyoApplication).container.let { c -> c.appScope.launch { runCatching { c.personPurge.run() } } }
    }
    // Home re-reads the clock when it comes back (after an OEM freeze it would show the lock-time clock for seconds).
    override fun onResume() { super.onResume(); com.riyo.app.ui.UiClock.refresh() }
    override fun onStop() {
        com.riyo.app.service.PilotUsage.stopped(); com.riyo.app.service.AppForeground.visible = false
        com.riyo.app.service.AppLockScreens.stopped(this)
        // Mio MB-2 (S-17, G-1): going to the background and the screen locking both stop the activity; the Mio visit ends, so
        // names and amounts are hidden again and the visit's "Not now" set is cleared. Memory only.
        (application as RiyoApplication).container.mioVisit.leave()
        super.onStop()
    }
}

/**
 * Contract v4, Decision 7: Riyo couldn't open its encrypted storage, or (S1) couldn't read it after it opened, so it does not
 * run. It never falls back to keeping your data unencrypted, and nothing is captured until this is resolved. [s] is the one
 * storage state's words ([storageScreen] or [storageReadScreen]); only a [StorageScreen.confirm] offers a destructive choice.
 */
@androidx.compose.runtime.Composable
private fun StorageErrorScreen(s: StorageScreen, onRetry: () -> Unit) {
    val c = com.riyo.app.ui.theme.RiyoTheme.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    val confirming = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.foundation.layout.Column(
        androidx.compose.ui.Modifier.fillMaxSize().background(c.background).padding(24.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        androidx.compose.material3.Text(s.title, style = androidx.compose.material3.MaterialTheme.typography.headlineSmall, color = c.textPrimary)
        androidx.compose.material3.Text(s.body, style = androidx.compose.material3.MaterialTheme.typography.bodyMedium, color = c.textSecondary,
            modifier = androidx.compose.ui.Modifier.padding(top = 12.dp))
        androidx.compose.foundation.layout.Row(androidx.compose.ui.Modifier.padding(top = 12.dp)) {
            androidx.compose.material3.TextButton(onClick = onRetry) { androidx.compose.material3.Text(s.retry, color = c.teal) }
            s.destructive?.let { d ->
                androidx.compose.material3.TextButton(onClick = { confirming.value = true }) { androidx.compose.material3.Text(d, color = c.attention) }
            }
        }
    }
    // SD-1 / SD-6: a destructive reset only after an explicit confirmation; Riyo never does it by itself.
    if (confirming.value && s.confirm != null) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirming.value = false },
        title = { androidx.compose.material3.Text(s.confirm.title) },
        text = { androidx.compose.material3.Text(s.confirm.body) },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                confirming.value = false
                val storage = com.riyo.app.data.local.DatabaseStorage(context)
                // X2 b: only the KEY_LOST Start fresh is recorded, so "Riyo started fresh" can say once what went; every other reset records nothing.
                if (s.confirm.afterKeyLoss) storage.discardAndStartFresh(afterKeyLoss = true) else storage.discardAndStartFresh()
                onRetry()
            }) { androidx.compose.material3.Text(s.confirm.action, color = c.attention) }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { confirming.value = false }) { androidx.compose.material3.Text("Cancel") } },
    )
}

/** A destructive action's confirmation (SD-1, SD-6). [afterKeyLoss]: X2 b, true only for the KEY_LOST Start fresh (SD-6). */
internal data class StorageConfirm(val title: String, val body: String, val action: String, val afterKeyLoss: Boolean = false)

/** What the storage error screen says and offers (SD-7, approved 2026-10-04). [retry] always reruns the one migration path. */
internal data class StorageScreen(val title: String, val body: String, val retry: String = "Try again", val destructive: String? = null, val confirm: StorageConfirm? = null)

/**
 * SD-1 to SD-7 (approved 2026-10-04). Distinguishes data that is intact but inaccessible, data that has been deleted, and a
 * state Riyo cannot currently establish; says Riyo isn't reading new notifications; names a cause only with evidence for it;
 * "about N MB" comes from the actual migration requirement.
 */
internal fun storageScreen(p: StorageProblem, now: Long = System.currentTimeMillis()): StorageScreen {

    val notReading = "Riyo isn't reading new notifications until encryption finishes."
    val space = p.shortfallBytes?.takeIf { it > 0 }?.let { "Free up about ${(it + MB - 1) / MB} MB, then tap Try again." }
        ?: "Free up some space on your phone, then tap Try again."
    val base: StorageScreen = when (p.kind) {
        com.riyo.app.data.local.StorageFailure.CONVERSION_PENDING, com.riyo.app.data.local.StorageFailure.CONVERSION_FAILED -> StorageScreen("Riyo couldn't finish encrypting your data",
            "Your notification history is safe and unchanged on this phone, but it isn't encrypted yet, so Riyo won't open it. $notReading " +
                if (p.kind == com.riyo.app.data.local.StorageFailure.CONVERSION_PENDING) "Restart your phone, then tap Try again."            // evidence: Android's key store wasn't available
                else "Tap Try again. If it keeps failing, restarting your phone can help.")             // cause not established
        com.riyo.app.data.local.StorageFailure.CONVERSION_INTERRUPTED -> StorageScreen("Riyo was interrupted while encrypting your data",
            "Every copy of your data was kept. Riyo will finish or undo the change safely before it opens anything. Riyo isn't reading new notifications until then.")
        com.riyo.app.data.local.StorageFailure.ENCRYPTED_UNAVAILABLE -> StorageScreen("Riyo can't open its encrypted storage right now",
            "Nothing was deleted. Android didn't give Riyo access to its encryption key; this is often temporary. Riyo isn't reading new notifications until it can open its storage. " +
                "Unlock or restart your phone, then tap Try again.")
        com.riyo.app.data.local.StorageFailure.KEY_LOST -> StorageScreen("Riyo can't open your previous history",
            "Riyo's encryption key is no longer available on this phone, so your previous Riyo history can't be opened. Nothing has been deleted. " +
                "Riyo isn't reading new notifications until you choose. If you haven't yet, restart your phone and tap Try again; this can sometimes be temporary.",
            destructive = "Start fresh",
            confirm = StorageConfirm("Start fresh?", "Riyo deletes its previous history, which can't be opened, and starts again with new encrypted storage. This can't be undone.", "Start fresh",
                afterKeyLoss = true))                                                                          // X2 b
        com.riyo.app.data.local.StorageFailure.INSUFFICIENT_STORAGE -> StorageScreen("Riyo needs more free space to encrypt your data",
            "Your data is safe and unchanged. $notReading $space")
        // DP-2 (D-S2), wording approved conversationally by the owner (4 Nov 2026): refuse, delete nothing, let the owner decide.
        com.riyo.app.data.local.StorageFailure.NEWER_DATA -> StorageScreen("Riyo's saved notes are from a newer version",
            "These notes were saved by a newer version of Riyo than the one now installed. Nothing has been deleted. Riyo isn't reading new notifications until you choose. " +
                "Install the newer version of Riyo to keep your notes, or tap Try again.",
            destructive = "Erase and start fresh",
            confirm = StorageConfirm("Erase and start fresh?", "Riyo deletes its saved notes and starts again. This can't be undone.", "Erase and start fresh"))
        com.riyo.app.data.local.StorageFailure.MIGRATION_FAILED -> StorageScreen("Riyo couldn't open its storage",
            "Riyo tried to update its saved notes and couldn't finish. Your notes were not changed. Riyo isn't reading new notifications until this is fixed. " +
                "Tap Try again; if it keeps happening, restart your phone.")
    }
    // SD-1: after 7 days stuck with unencrypted data, the explicit choice. The clock itself changes nothing.
    val stuck = p.stuckSince?.let { now - it >= com.riyo.app.data.local.DatabaseStorage.RECOVERY_WINDOW_MS } == true &&
        p.kind in setOf(com.riyo.app.data.local.StorageFailure.CONVERSION_PENDING, com.riyo.app.data.local.StorageFailure.CONVERSION_FAILED, com.riyo.app.data.local.StorageFailure.CONVERSION_INTERRUPTED, com.riyo.app.data.local.StorageFailure.INSUFFICIENT_STORAGE)
    return if (!stuck) base else StorageScreen("Riyo still can't encrypt your data",
        base.body + " It's been 7 days. You can keep trying, or erase Riyo's data and start fresh with encrypted storage.",
        retry = "Keep trying", destructive = "Erase and start fresh",
        confirm = StorageConfirm("Erase Riyo's data?", "Your notification history on this phone will be deleted and Riyo starts fresh with encrypted storage. This can't be undone.", "Erase"))
}
private const val MB = 1024L * 1024L

/** The headline for a storage state (out-of-app surfaces). */
internal fun storageWords(kind: com.riyo.app.data.local.StorageFailure): Pair<String, String> =
    storageScreen(StorageProblem(kind, "")).let { it.title to it.body }

/**
 * S1 and S2 (owner, 26 Nov 2026): a read failed after Riyo's storage opened. Wording approved by name: W-1 (title), W-4 (body, for
 * EVERY cause; W-2 and W-3 are not used) and W-5 (the last sentence), with the existing approved button "Try again". It says that
 * nothing was deleted, offers Try again only (S5: no erase or export choice) and makes no claim about reading notifications.
 */
internal fun storageReadScreen(@Suppress("UNUSED_PARAMETER") p: com.riyo.app.data.local.StorageReadProblem): StorageScreen {
    val title = "Riyo couldn't read its saved data"                                                                          // W-1, approved by name
    val body = "Riyo couldn't read what it keeps on this phone just now. Nothing was deleted. Tap Try again. If it keeps happening, restart your phone."   // W-4, approved by name
    val hides = "Riyo won't show its screens until it can read them again, so nothing looks empty or calm by mistake."          // W-5, approved by name
    return StorageScreen(title, "$body $hides")
}

/**
 * S6 (owner, 26 Nov 2026): the headline and line the widget and the shade summary show for a read failure. The words are W-1 and
 * W-4 + W-5 (approved by name for the storage-read screen); their placement on these out-of-app surfaces is PROPOSED wording,
 * owner approval pending.
 */
internal fun storageReadWords(): Pair<String, String> =
    storageReadScreen(com.riyo.app.data.local.StorageReadProblem(com.riyo.app.data.local.StorageReadFailure.UNREADABLE, "", 0L)).let { it.title to it.body }
