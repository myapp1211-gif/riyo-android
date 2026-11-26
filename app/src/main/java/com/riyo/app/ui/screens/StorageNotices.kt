package com.riyo.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.theme.RiyoTheme

/**
 * Contract v4: what Riyo must say about its own storage, once.
 *  - Decision 6: after Erase everything, whether it was verified, what (if anything) remains, and the Android grants
 *    Riyo can't remove itself.
 *  - Decision 7: if the encryption key was lost, the stored data was unrecoverable and Riyo started clean; it names what
 *    was lost. X2 b: shown once after the person confirmed Start fresh on the KEY_LOST screen (SD-6).
 *  - Decision 7 / §23 item 8, Y5 a: once after Riyo's private matching code (the ID salt) was replaced (recorded with a count).
 * The wording of both cards is approved by name by the owner (ledger L2483 item 4), without the optional Settings line.
 */
@Composable
fun StorageNotices(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val c = RiyoTheme.colors
    var erase by remember { mutableStateOf(com.riyo.app.service.EraseEverything.lastReport(context)) }
    val storage = remember { com.riyo.app.data.local.DatabaseStorage(context) }
    var lostAt by remember { mutableStateOf(storage.dataLostAt) }
    var saltAt by remember { mutableStateOf(storage.saltReplacedUnseen) }
    Column(modifier.fillMaxWidth()) {
        erase?.let { (r, _) ->
            RiyoCard {
                Text(if (r.ok) "Riyo erased everything it stored" else "Riyo erased its data, but not all of it",
                    style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                if (!r.ok) Text("Still on this phone: ${r.remaining.joinToString(", ")}.", style = MaterialTheme.typography.bodySmall, color = c.attention)
                val grants = com.riyo.app.domain.access.AccessKind.entries.filter { runCatching { com.riyo.app.service.AccessReader.granted(context, it) }.getOrDefault(false) }
                if (grants.isNotEmpty()) Text("Riyo can't remove Android permissions itself. Still allowed: ${grants.joinToString(", ") { it.title }}. " +
                    "You can turn them off in Android's settings.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                    modifier = Modifier.padding(top = 6.dp))
                Text("Riyo won't read notifications until you finish setting it up.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                    modifier = Modifier.padding(top = 6.dp))
                TextButton(onClick = { com.riyo.app.service.EraseEverything.acknowledge(context); erase = null }) { Text("OK", color = c.teal) }
            }
        }
        if (lostAt > 0) RiyoCard {
            Text(KEY_LOSS_NOTICE_TITLE, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            Text(KEY_LOSS_NOTICE_BODY, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            TextButton(onClick = { storage.acknowledgeLoss(); lostAt = 0L }) { Text("OK", color = c.teal) }
        }
        saltAt?.let { at ->
            RiyoCard {
                Text(SALT_NOTICE_TITLE, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Text(saltNoticeBody(at), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                TextButton(onClick = { storage.acknowledgeSaltReplaced(); saltAt = null }) { Text("OK", color = c.teal) }
            }
        }
    }
}

/** X2 b, approved by name (L2483 item 4), as proposed in KEY_SIDE_FINDINGS_X1_X4_2026-11-25 section 3.3. */
internal const val KEY_LOSS_NOTICE_TITLE = "Riyo started fresh"
internal const val KEY_LOSS_NOTICE_BODY = "You chose Start fresh because Riyo's encryption key was no longer available on this phone, so Riyo's previous " +
    "history couldn't be opened. It was deleted: notification history, rules and reminders, what Riyo learned from your notifications, Lio " +
    "memories, people, moments and relationship notes, your profile, Fio history, the Life Mirror, and the subscriptions and AutoPay you kept."

/** Y5 a, approved by name (L2483 item 4), as proposed in Y1_Y5_CHECK_2026-11-25 section 6.4; {date} = the day of the replacement. */
internal const val SALT_NOTICE_TITLE = "Some earlier answers may come back"
internal fun saltNoticeBody(at: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
    val date = java.time.Instant.ofEpochMilli(at).atZone(zone).toLocalDate().format(SALT_NOTICE_DATE)
    return "To recognise people and bills without keeping their names or card numbers, Riyo uses a private code that stays on this phone. " +
        "On $date that code could no longer be opened, so Riyo made a new one. Nothing you wrote was deleted. But Riyo can no longer match " +
        "some earlier answers to what they were about: an offer you said \"Not now\" to, a pattern you asked Riyo to forget, or a \"Same bill?\" " +
        "question may come back once, and for a few weeks Riyo may count the same person twice."
}
/** The date in the Y5 notice, e.g. "26 November 2026" (engineering format; the year is kept because a replacement can be older). */
private val SALT_NOTICE_DATE: java.time.format.DateTimeFormatter = java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.ENGLISH)
