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
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.DigestLine
import com.riyo.app.domain.engine.DigestSection
import com.riyo.app.ui.DigestViewModel
import com.riyo.app.ui.DigestWindow
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.Routes
import com.riyo.app.ui.components.CategoryBadge
import com.riyo.app.ui.components.CustomSpaceBadge
import com.riyo.app.ui.components.PriorityDot
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.formatRelative

/**
 * Digest answers "what happened while I wasn't looking?", Space by Space, in events.
 * It is not the Attention list: anything still open is counted once and lives on Home.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DigestScreen(nav: Nav) {
    val vm: DigestViewModel = viewModel(factory = RiyoViewModels.Factory)
    val digest by vm.digest.collectAsStateWithLifecycle()
    val window by vm.window.collectAsStateWithLifecycle()

    RiyoScaffold(title = "Digest", onBack = null) {
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                DigestWindow.entries.forEachIndexed { i, w ->
                    SegmentedButton(
                        selected = window == w,
                        onClick = { vm.window.value = w },
                        shape = SegmentedButtonDefaults.itemShape(i, DigestWindow.entries.size),
                    ) { Text(w.label) }
                }
            }
        }
        val d = digest ?: return@RiyoScaffold

        item {
            RiyoCard {
                Text(
                    if (window == DigestWindow.SINCE_LAST_VISIT) "While you were away" else "Today so far",
                    style = MaterialTheme.typography.headlineSmall,
                )
                if (window == DigestWindow.SINCE_LAST_VISIT) {
                    Text("since ${formatRelative(d.windowStart)}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    if (d.total == 0) "All quiet. Nothing new came in." else d.closing,
                    style = MaterialTheme.typography.bodyLarge,
                )
                if (d.stillOpen > 0) {
                    TextButton(onClick = { nav.tab(Routes.HOME) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                        Text("Go to Home")
                    }
                }
            }
        }

        d.sections.forEach { section -> item(key = "s-${section.id}") { SectionCard(section, nav) } }

        // What a mode held back: counts per Space, never message text. Everything is still in History.
        d.modeQuiet?.let { q ->
            item(key = "mode-quiet") {
                RiyoCard(onClick = { nav.to(com.riyo.app.ui.Routes.HISTORY) }, modifier = Modifier.padding(vertical = 6.dp)) {
                    Text(q.title, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(q.line, style = MaterialTheme.typography.bodyLarge)
                    if (q.breakdown.isNotEmpty()) {
                        Text(q.breakdown, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp))
                    }
                    Text("All of them are in History.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }

        if (d.keptQuiet > 0) {
            item {
                Text(
                    "Riyo kept ${d.keptQuiet} low-value notification${if (d.keptQuiet == 1) "" else "s"} quiet. You don't need to read them.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 16.dp),
                )
            }
        }
        if (window == DigestWindow.SINCE_LAST_VISIT && d.total > 0) {
            item {
                Button(onClick = { vm.markCaughtUp() }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text("I'm caught up")
                }
            }
        }
    }
}

@Composable
private fun SectionCard(section: DigestSection, nav: Nav) {
    RiyoCard(modifier = Modifier.padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (section.custom != null) CustomSpaceBadge(section.custom, 28.dp) else CategoryBadge(section.space!!, 28.dp)
            Spacer(Modifier.width(10.dp))
            Text(section.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (section.more > 0) {
                TextButton(onClick = { nav.space(section.id) }) { Text("+${section.more} more") }
            }
        }
        Spacer(Modifier.height(6.dp))
        section.lines.forEach { line -> DigestBullet(line) { nav.notification(line.notificationId) } }
    }
}

@Composable
private fun DigestBullet(line: DigestLine, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.padding(top = 7.dp)) { PriorityDot(line.level) }
        Spacer(Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(line.sentence, style = MaterialTheme.typography.bodyLarge)
            Text(if (line.handled) "✓ Handled · ${line.appName}" else line.appName, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
