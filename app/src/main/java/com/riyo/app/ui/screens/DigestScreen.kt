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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.DigestLine
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.ui.DigestViewModel
import com.riyo.app.ui.DigestWindow
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.VirtualCategory
import com.riyo.app.ui.components.PriorityDot
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel
import com.riyo.app.ui.components.formatRelative

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DigestScreen(nav: Nav) {
    val vm: DigestViewModel = viewModel(factory = RiyoViewModels.Factory)
    val digest by vm.digest.collectAsStateWithLifecycle()
    val window by vm.window.collectAsStateWithLifecycle()

    RiyoScaffold(title = "Riyo Digest", onBack = null) {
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
                    if (window == DigestWindow.SINCE_LAST_VISIT) "While you were away…" else "Today so far",
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (window == DigestWindow.SINCE_LAST_VISIT) {
                    Text("since ${formatRelative(d.windowStart)}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(10.dp))
                Text(d.headline, style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(4.dp))
                Text("You received ${d.total} notification${if (d.total == 1) "" else "s"}.", style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(16.dp))
                Text("Riyo found:", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                CountLine(PriorityLevel.CRITICAL, d.important, "important") { nav.tab(com.riyo.app.ui.Routes.ATTENTION) }
                CountLine(PriorityLevel.IMPORTANT, d.useful, "useful") { nav.space(VirtualCategory.ALL) }
                CountLine(PriorityLevel.NOISE, d.filtered, "low priority") { nav.space(VirtualCategory.FILTERED) }
            }
        }

        if (d.headlines.isNotEmpty()) {
            item { SectionLabel("Summary · worth your attention", Modifier.padding(start = 4.dp)) }
            d.headlines.forEach { line -> item(key = "h${line.notificationId}") { DigestSentence(line) { nav.notification(line.notificationId) } } }
        }
        if (d.usefulLines.isNotEmpty()) {
            item { SectionLabel("Good to know", Modifier.padding(start = 4.dp)) }
            d.usefulLines.forEach { line -> item(key = "u${line.notificationId}") { DigestSentence(line) { nav.notification(line.notificationId) } } }
        }
        if (d.filtered > 0) {
            item {
                Text(
                    "Riyo kept ${d.filtered} low-value notification${if (d.filtered == 1) "" else "s"} out of your way. You don't need to read them.",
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
private fun CountLine(level: PriorityLevel, count: Int, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PriorityDot(level, 10.dp)
        Spacer(Modifier.width(12.dp))
        Text("$count", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun DigestSentence(line: DigestLine, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.padding(top = 7.dp)) { PriorityDot(line.level) }
        Spacer(Modifier.width(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(line.sentence, style = MaterialTheme.typography.bodyLarge)
            Text("${line.category.emoji} ${line.appName}", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
