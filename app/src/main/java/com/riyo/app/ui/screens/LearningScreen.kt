package com.riyo.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.LearningExplainer
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import com.riyo.app.ui.AppMode
import com.riyo.app.ui.AppRow
import com.riyo.app.ui.AppRulesViewModel
import com.riyo.app.ui.LearningViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.components.EmptyState
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel

@Composable
fun LearningScreen(nav: Nav) {
    val vm: LearningViewModel = viewModel(factory = RiyoViewModels.Factory)
    val learned by vm.learned.collectAsStateWithLifecycle()
    val rules by vm.rules.collectAsStateWithLifecycle()
    var confirmReset by remember { mutableStateOf(false) }

    RiyoScaffold(title = "Learning", onBack = nav::back) {
        item {
            Text(
                "Riyo learns what deserves your attention from what you open, what you swipe away, and what you mark useful. " +
                    "It needs at least 5 signals before changing anything, and adjusts by at most 15 points. It learns on this phone only, " +
                    "and it never tries to make you open more.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        item { SectionLabel("Your rules", Modifier.padding(start = 4.dp)) }
        val visibleRules = rules.filter { it.action != RuleAction.EXCLUDE }
        if (visibleRules.isEmpty()) {
            item {
                Text("No rules yet. Open any notification and use 👍/👎 or the Rules chips, or set per-app rules in App rules.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
        items(visibleRules, key = { "r${it.id}" }) { rule -> RuleRow(rule) { vm.removeRule(rule.id) } }

        item { SectionLabel("What Riyo has noticed", Modifier.padding(start = 4.dp)) }
        if (learned.isEmpty()) {
            item {
                Text("Nothing yet. Patterns appear after you've interacted with a few notifications.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
        items(learned, key = { "l${it.packageName}|${it.sender}" }) { p ->
            RiyoCard(contentPadding = PaddingValues(16.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(p.packageName, p.displayName, 32.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.displayName, style = MaterialTheme.typography.titleSmall)
                        Text(LearningExplainer.describe(p.snapshot),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        when {
                            p.adjustment > 0 -> "Higher"
                            p.adjustment < 0 -> "Lower"
                            else -> "—"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = when {
                            p.adjustment > 0 -> MaterialTheme.colorScheme.primary
                            p.adjustment < 0 -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
        item {
            TextButton(onClick = { confirmReset = true }, modifier = Modifier.padding(top = 12.dp)) {
                Text("Reset everything Riyo has learned")
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset learning?") },
            text = { Text("Riyo forgets what it learned from your behavior. Your explicit rules are kept.") },
            confirmButton = { TextButton(onClick = { vm.resetLearning(); confirmReset = false }) { Text("Reset") } },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun RuleRow(rule: Rule, onRemove: () -> Unit) {
    val verb = when (rule.action) {
        RuleAction.MUTE -> "Mute"
        RuleAction.PRIORITIZE -> "Prioritize"
        RuleAction.MOVE_TO_SPACE -> "Always in ${rule.targetSpace?.label ?: "a Space"}"
        RuleAction.EXCLUDE -> "Don't collect"
    }
    val what = when (rule.scope) {
        RuleScope.APP -> "app"
        RuleScope.SENDER -> "sender"
        RuleScope.CATEGORY -> "category"
        RuleScope.APP_CATEGORY -> "type"
    }
    RiyoCard(contentPadding = PaddingValues(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), modifier = Modifier.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(rule.label, style = MaterialTheme.typography.titleSmall)
                Text("$verb · $what", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onRemove) { Icon(Icons.Outlined.Close, "Remove rule") }
        }
    }
}

@Composable
fun AppRulesScreen(nav: Nav) {
    val vm: AppRulesViewModel = viewModel(factory = RiyoViewModels.Factory)
    val apps by vm.apps.collectAsStateWithLifecycle()
    var pendingExclude by remember { mutableStateOf<AppRow?>(null) }

    RiyoScaffold(title = "App rules", onBack = nav::back) {
        item {
            Text(
                "Smart lets Riyo decide. Prioritize and Mute override it. “Don't collect” stops Riyo from storing anything from that app and erases what it has.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
        val list = apps ?: return@RiyoScaffold
        if (list.isEmpty()) {
            item { EmptyState("No apps yet", "Apps appear here once they send a notification.") }
        }
        items(list, key = { it.packageName }) { row ->
            RiyoCard(contentPadding = PaddingValues(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(row.packageName, row.appName, 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(row.appName, style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (row.mode == AppMode.EXCLUDE) "Not collected"
                            else "${row.count} stored · ${row.filtered} filtered",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ModePicker(row.mode) { mode ->
                        if (mode == AppMode.EXCLUDE) pendingExclude = row else vm.setMode(row, mode)
                    }
                }
            }
        }
    }

    pendingExclude?.let { row ->
        AlertDialog(
            onDismissRequest = { pendingExclude = null },
            title = { Text("Stop collecting ${row.appName}?") },
            text = { Text("Riyo will ignore this app's notifications and delete the ${row.count} it has stored. You can undo this later.") },
            confirmButton = { TextButton(onClick = { vm.setMode(row, AppMode.EXCLUDE); pendingExclude = null }) { Text("Stop collecting") } },
            dismissButton = { TextButton(onClick = { pendingExclude = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ModePicker(mode: AppMode, onPick: (AppMode) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Text(mode.label)
            Icon(Icons.Outlined.ExpandMore, null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            AppMode.entries.forEach { m ->
                DropdownMenuItem(text = { Text(m.label) }, onClick = { open = false; if (m != mode) onPick(m) })
            }
        }
    }
}
