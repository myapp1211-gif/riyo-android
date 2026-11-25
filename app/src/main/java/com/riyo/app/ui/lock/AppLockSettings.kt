package com.riyo.app.ui.lock

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.riyo.app.RecentsProtection
import com.riyo.app.domain.lock.LockNote
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.theme.RiyoTheme

/**
 * Core Amendment D in Settings (Privacy): the "Lock Riyo" switch, the screenshot switch (clause (9), D4 a, default off) and the
 * plain limits text (clauses (6) and (11); it states the 1 minute of D3 b). There is no scope and no timeout control: D1 a and
 * D3 b fix them. Turning the lock off asks for the phone's own credential first (clause (1)); it can be turned on only when the
 * phone has a screen lock (clause (8)). Shown only inside the gate (it needs the phone's prompt).
 */
@Composable
fun AppLockSettingsCard() {
    val lock = LocalAppLock.current ?: return
    val view by lock.controller.view.collectAsState()
    val prefs = view.prefs ?: return
    var secure by remember { mutableStateOf(runCatching { lock.credential.isDeviceSecure() }.getOrDefault(false)) }
    // Back from the phone's own Settings: is there a screen lock now?
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        secure = runCatching { lock.credential.isDeviceSecure() }.getOrDefault(false)
        lock.controller.refreshScreenLockNote(lock.credential)
        onPauseOrDispose { }
    }
    val c = RiyoTheme.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    val debuggable = (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
    RiyoCard(Modifier.testTag(SETTINGS_CARD_TAG)) {
        LockSwitchRow(AppLockWords.LOCK_TITLE, AppLockWords.LOCK_SUBTITLE, prefs.lockOn, enabled = secure || prefs.lockOn, tag = LOCK_SWITCH_TAG) { on ->
            if (on) lock.controller.turnOn(lock.credential) else lock.controller.turnOff(lock.credential)
        }
        val note = view.note ?: if (!secure && !prefs.lockOn) LockNote.NO_SCREEN_LOCK else null
        if (note != null && note != LockNote.BIOMETRIC_UNAVAILABLE) {
            Text(AppLockWords.note(note), style = MaterialTheme.typography.bodySmall, color = c.attention, modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(AppLockWords.LIMITS, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Spacer(Modifier.height(12.dp))
        LockSwitchRow(AppLockWords.SCREENSHOT_TITLE, AppLockWords.SCREENSHOT_SUBTITLE, prefs.screenshotBlock, enabled = true, tag = SCREENSHOT_SWITCH_TAG) {
            lock.controller.setScreenshotBlock(it)
        }
        // Android 8 to 12 release builds: Hardening D-8 already blocks screenshots there (FLAG_SECURE), with the switch off too.
        if (RecentsProtection.modeFor(android.os.Build.VERSION.SDK_INT, debuggable) == RecentsProtection.Mode.SECURE_FLAG) {
            Text(AppLockWords.SCREENSHOT_ALREADY_BLOCKED, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun LockSwitchRow(title: String, body: String, checked: Boolean, enabled: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    val c = RiyoTheme.colors
    Row(
        Modifier.fillMaxWidth().testTag(tag).toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = if (enabled) c.textPrimary else c.textSecondary)
            Text(body, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
}

const val SETTINGS_CARD_TAG = "riyo_lock_settings"
const val LOCK_SWITCH_TAG = "riyo_lock_switch"
const val SCREENSHOT_SWITCH_TAG = "riyo_screenshot_switch"
