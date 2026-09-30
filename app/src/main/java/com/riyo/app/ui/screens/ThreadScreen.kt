package com.riyo.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.ThreadViewModel
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel
import com.riyo.app.ui.components.formatTime
import com.riyo.app.ui.components.stateLabel

/**
 * A thread, opened on purpose: who, how many, when. Message text stays hidden until you tap "Show
 * messages" (Riyo is shoulder-safe until you choose otherwise). Each notification is still its own
 * record; ✓ Handled and Not important act on every active one.
 */
@Composable
fun ThreadScreen(nav: Nav) {
    val vm: ThreadViewModel = viewModel(factory = RiyoViewModels.Factory)
    val s by vm.state.collectAsStateWithLifecycle()
    var reveal by rememberSaveable { mutableStateOf(false) }
    val first = s.items.firstOrNull()
    // Masked until the user chooses to show messages (a phone number is private too).
    val name = first?.let { if (reveal) it.conversation?.name ?: it.appName else com.riyo.app.domain.engine.PrivacyPresentationPolicy.identity(it) }.orEmpty()

    RiyoScaffold(title = name, onBack = nav::back) {
        if (!s.loaded || first == null) return@RiyoScaffold
        item {
            RiyoCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(first.packageName, first.appName, 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(first.appName, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            (if (s.active.isNotEmpty()) "${s.active.size} new · " else "") +
                                "${s.items.size} message${if (s.items.size == 1) "" else "s"} in total",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                if (s.active.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { vm.handled(); nav.back() }) {
                            Icon(Icons.Outlined.Check, null, Modifier.padding(end = 4.dp)); Text("Handled")
                        }
                        OutlinedButton(onClick = { vm.notImportant(); nav.back() }) { Text("Not important") }
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                SectionLabel("Messages", Modifier.weight(1f).padding(start = 4.dp))
                TextButton(onClick = { reveal = !reveal }) {
                    Icon(if (reveal) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, null, Modifier.padding(end = 6.dp))
                    Text(if (reveal) "Hide messages" else "Show messages")
                }
            }
        }
        s.items.forEach { n ->
            item(key = n.id) {
                val now = System.currentTimeMillis()
                Column(Modifier.fillMaxWidth().clickable { nav.notification(n.id) }.padding(horizontal = 8.dp, vertical = 10.dp)) {
                    Row {
                        Text(formatTime(n.postedAt), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Text(stateLabel(n, now) ?: n.level.label, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (reveal) {
                        n.sender?.takeIf { first.conversation?.isGroup == true }?.let {
                            Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        Text(AttentionLifecycle.displayText(n, now), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}
