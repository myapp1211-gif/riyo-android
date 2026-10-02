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
 *    was lost.
 */
@Composable
fun StorageNotices(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val c = RiyoTheme.colors
    var erase by remember { mutableStateOf(com.riyo.app.service.EraseEverything.lastReport(context)) }
    val storage = remember { com.riyo.app.data.local.DatabaseStorage(context) }
    var lostAt by remember { mutableStateOf(storage.dataLostAt) }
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
            Text("Riyo started fresh", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            Text("The key that protected Riyo's stored data on this phone was lost, so that data couldn't be opened and was removed: " +
                "notification history, rules, what Riyo learned, Lio memories, people and moments, and Srio history.",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            TextButton(onClick = { storage.acknowledgeLoss(); lostAt = 0L }) { Text("OK", color = c.teal) }
        }
    }
}
