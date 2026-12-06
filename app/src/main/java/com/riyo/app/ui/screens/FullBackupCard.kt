package com.riyo.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.riyo.app.data.backup.FullBackup
import com.riyo.app.domain.backup.BackupCrypto
import com.riyo.app.ui.SettingsViewModel
import com.riyo.app.ui.components.RiyoCard
import kotlinx.coroutines.launch

/**
 * Contract v2.3 #50 FULL BACKUP FILE, in Settings > System. Wording approved by name on 5 Dec 2026.
 * Save: a password (twice), then a place chosen with the system file picker. Restore: a confirmation that it replaces
 * everything, the file, its password, then a restart to finish. Riyo never stores the password.
 */
object FullBackupText {
    const val TITLE = "Full backup"
    const val BODY = "Save everything Riyo keeps on this phone to one file, locked with a password you choose, to restore after a reset or on a new phone. " +
        "Riyo never stores the password and never sends the file anywhere. Without the password, the file can't be opened."
    const val SAVE = "Save a full backup"
    const val RESTORE = "Restore a full backup"
    const val SAVE_TITLE = "Choose a password"
    const val SAVE_NOTE = "Riyo can't recover this password. Write it down somewhere safe."
    const val PASSWORD = "Password"
    const val REPEAT = "Password again"
    const val CONTINUE = "Continue"
    const val CANCEL = "Cancel"
    const val TOO_SHORT = "At least 8 characters"
    const val DIFFERENT = "The two passwords are different"
    const val CONFIRM_TITLE = "Replace Riyo's data?"
    const val CONFIRM_BODY = "Restoring replaces everything in Riyo on this phone with the backup. What is here now is kept aside on this phone " +
        "until you erase everything."
    const val CHOOSE = "Choose the file"
    const val OPEN_TITLE = "This backup's password"
    const val RESTART_TITLE = "Ready to restore"
    const val RESTART_BODY = "Riyo will restart to finish restoring your backup."
    const val RESTART = "Restart Riyo"
    const val NOT_NOW = "Riyo's storage isn't working right now, so there is nothing whole to back up. Nothing was changed."
    const val THEIRS = "Full backup saved. The file is yours: keep it and its password safe. Erasing Riyo doesn't delete it."
    fun leftOut(n: Int) = if (n == 1) " 1 setting couldn't be read and isn't in it." else " $n settings couldn't be read and aren't in it."
    /** v1.1 Moments bundle (wording approved by name, 5 Dec 2026). */
    fun photosLeftOut(n: Int) = if (n == 1) " 1 Moment photo couldn't be read and isn't in it." else " $n Moment photos couldn't be read and aren't in it."
    /** Contract v2.3 #51 (b) (wording approved by name, 5 Dec 2026). */
    /** Contract v2.3 #53 (DRAFT wording). */
    fun voicesLeftOut(n: Int) = if (n == 1) " 1 voice note couldn't be read and isn't in it." else " $n voice notes couldn't be read and aren't in it."
    /** Contract v2.3 #52 (DRAFT wording). */
    const val YEAR_LEFT_OUT = " Riyo Year's counts couldn't be read and aren't in it."
    fun lettersLeftOut(n: Int) = if (n == 1) " 1 sealed letter couldn't be read and isn't in it." else " $n sealed letters couldn't be read and aren't in it."
    fun fileName(today: java.time.LocalDate) = "riyo-backup-$today.riyobackup"
}

private enum class Ask { SAVE, OPEN }

@Composable
internal fun FullBackupCard(vm: SettingsViewModel, say: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ask by remember { mutableStateOf<Ask?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var restartReady by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf<CharArray?>(null) }
    var pendingRestore by remember { mutableStateOf<android.net.Uri?>(null) }

    val saveTo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val pw = password; password = null
        if (uri == null || pw == null) { pw?.fill(' '); return@rememberLauncherForActivityResult }
        busy = true
        scope.launch {
            val r = vm.saveFullBackup(uri, pw); pw.fill(' '); busy = false
            say(when (r) {
                is FullBackup.Saved.Ok -> FullBackupText.THEIRS + (if (r.settingsLeftOut > 0) FullBackupText.leftOut(r.settingsLeftOut) else "") +
                    (if (r.photosLeftOut > 0) FullBackupText.photosLeftOut(r.photosLeftOut) else "") +
                    (if (r.lettersLeftOut > 0) FullBackupText.lettersLeftOut(r.lettersLeftOut) else "") +
                    (if (r.yearLeftOut) FullBackupText.YEAR_LEFT_OUT else "") +
                    (if (r.voicesLeftOut > 0) FullBackupText.voicesLeftOut(r.voicesLeftOut) else "")
                is FullBackup.Saved.Failed -> "${r.why}. Nothing was changed."
            })
        }
    }
    val openFrom = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { pendingRestore = uri; ask = Ask.OPEN }
    }

    RiyoCard {
        Text(FullBackupText.TITLE, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(FullBackupText.BODY, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(enabled = !busy, onClick = { if (vm.fullBackupPossible) ask = Ask.SAVE else say(FullBackupText.NOT_NOW) }) { Text(FullBackupText.SAVE) }
        }
        TextButton(enabled = !busy, onClick = { confirm = true }) { Text(FullBackupText.RESTORE) }
    }

    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(FullBackupText.CONFIRM_TITLE) },
        text = { Text(FullBackupText.CONFIRM_BODY) },
        confirmButton = { TextButton(onClick = { confirm = false; openFrom.launch(arrayOf("*/*")) }) { Text(FullBackupText.CHOOSE) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(FullBackupText.CANCEL) } },
    )

    ask?.let { mode ->
        PasswordDialog(twice = mode == Ask.SAVE, onCancel = { ask = null; pendingRestore = null }) { pw ->
            ask = null
            if (mode == Ask.SAVE) { password = pw; saveTo.launch(FullBackupText.fileName(java.time.LocalDate.now())) }
            else {
                val uri = pendingRestore ?: return@PasswordDialog; pendingRestore = null
                busy = true
                scope.launch {
                    val r = vm.prepareRestore(uri, pw); pw.fill(' '); busy = false
                    when (r) {
                        is FullBackup.Prepared.Ready -> restartReady = true
                        is FullBackup.Prepared.Refused -> say(r.why)
                    }
                }
            }
        }
    }

    if (restartReady) AlertDialog(
        onDismissRequest = { },
        title = { Text(FullBackupText.RESTART_TITLE) },
        text = { Text(FullBackupText.RESTART_BODY) },
        confirmButton = { TextButton(onClick = { com.riyo.app.service.EraseEverything.restart(context) }) { Text(FullBackupText.RESTART) } },
    )
}

@Composable
private fun PasswordDialog(twice: Boolean, onCancel: () -> Unit, onDone: (CharArray) -> Unit) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    val problem = when {
        a.length < BackupCrypto.MIN_PASSWORD -> FullBackupText.TOO_SHORT
        twice && a != b -> FullBackupText.DIFFERENT
        else -> null
    }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(if (twice) FullBackupText.SAVE_TITLE else FullBackupText.OPEN_TITLE) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (twice) Text(FullBackupText.SAVE_NOTE, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(a, { a = it }, label = { Text(FullBackupText.PASSWORD) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                if (twice) OutlinedTextField(b, { b = it }, label = { Text(FullBackupText.REPEAT) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                if (problem != null && a.isNotEmpty()) Text(problem, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(enabled = problem == null, onClick = { onDone(a.toCharArray()) }) { Text(FullBackupText.CONTINUE) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(FullBackupText.CANCEL) } },
    )
}
