package com.riyo.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import com.riyo.app.domain.engine.AppAttention
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.ui.AppRow
import com.riyo.app.ui.AppRulesViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.components.EmptyState
import com.riyo.app.ui.components.RiyoCard

/**
 * Settings → Apps & notifications (the existing App rules screen, extended in 2C V2). The apps Riyo
 * has seen, each with a default attention level, Space and collection choice. A default, not a
 * verdict: people and conversations can have their own settings, and Riyo still reads each message.
 */
@Composable
fun AppRulesScreen(nav: Nav) {
    val vm: AppRulesViewModel = viewModel(factory = RiyoViewModels.Factory)
    val apps by vm.apps.collectAsStateWithLifecycle()
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<String?>(null) }

    RiyoScaffold(title = "Apps & notifications", onBack = nav::back) {
        item {
            Text(
                "Set the default attention level for each app. Riyo can still understand individual messages and events, " +
                    "and people or conversations can have their own settings.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
        item {
            OutlinedTextField(
                value = query, onValueChange = { vm.query.value = it }, singleLine = true,
                leadingIcon = { Icon(Icons.Outlined.Search, null) }, placeholder = { Text("Search apps") },
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            )
        }
        val list = apps ?: return@RiyoScaffold
        if (list.isEmpty()) {
            item {
                EmptyState(if (query.isBlank()) "No apps yet" else "No matching apps",
                    if (query.isBlank()) "Apps appear here once they send a notification." else "Try another name.")
            }
        }
        items(list, key = { it.packageName }) { row ->
            RiyoCard(
                onClick = { open = row.packageName },
                contentPadding = PaddingValues(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                modifier = Modifier.padding(vertical = 4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(row.packageName, row.appName, 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(row.appName, style = MaterialTheme.typography.titleSmall)
                        Text(
                            row.summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (row.state.hasRule) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (row.state.collect) {
                            Text("${row.count} seen · ${row.filtered} kept quiet", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (row.state.personalRules.isNotEmpty()) {
                            Text("Some people or conversations have their own settings", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    // Look the row up live so the sheet reflects removals made inside it.
    apps?.firstOrNull { it.packageName == open }?.let { row ->
        AppRuleSheet(row, catalog, onDismiss = { open = null },
            onSave = { space, attention, collect -> vm.apply(row, space, attention, collect); open = null },
            onRemove = { vm.remove(row); open = null },
            onRemovePersonal = vm::removePersonalRule)
    }
}

/** "Mom · Priority", "Sales Team (conversation) · Quiet". */
private fun personalLine(rule: Rule): String {
    val who = rule.sender ?: rule.label
    val kind = if (rule.scope == RuleScope.CONVERSATION) "$who (conversation)" else who
    val treatment = when (rule.action) {
        RuleAction.PRIORITIZE -> "Priority"
        RuleAction.QUIET -> "Quiet"
        RuleAction.MUTE -> "Ignore"
        else -> "Normal"
    }
    return "$kind · $treatment"
}

/**
 * The app sheet: Attention (Priority / Normal / Quiet / Ignore), the people and conversations with
 * their own settings, Space and Collection. Ignore and Quiet never hide possible fraud, failed
 * payments or security alerts; the sheet says so.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppRuleSheet(
    row: AppRow,
    catalog: SpaceCatalog,
    onDismiss: () -> Unit,
    onSave: (spaceId: String?, attention: AppAttention, collect: Boolean) -> Unit,
    onRemove: () -> Unit,
    onRemovePersonal: (Rule) -> Unit,
) {
    var space by remember { mutableStateOf(row.state.spaceId) }
    var attention by remember { mutableStateOf(row.state.attention) }
    var collect by remember { mutableStateOf(row.state.collect) }
    var spaceMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(row.appName) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Attention", style = MaterialTheme.typography.labelLarge)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    AppAttention.entries.forEachIndexed { i, a ->
                        SegmentedButton(
                            selected = attention == a, enabled = collect, onClick = { attention = a },
                            shape = SegmentedButtonDefaults.itemShape(i, AppAttention.entries.size),
                        ) { Text(a.label, maxLines = 1) }
                    }
                }
                if (collect) {
                    Text(attention.explain, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp))
                }

                if (row.state.personalRules.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Text("People and conversations", style = MaterialTheme.typography.labelLarge)
                    Text("These have their own settings, which win over the app's.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    row.state.personalRules.forEach { r ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(personalLine(r), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            TextButton(onClick = { onRemovePersonal(r) }) { Text("Remove") }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text("Space", style = MaterialTheme.typography.labelLarge)
                Box(Modifier.padding(top = 4.dp)) {
                    OutlinedButton(onClick = { spaceMenu = true }, enabled = collect, modifier = Modifier.fillMaxWidth()) {
                        Text(space?.let { "Always in ${catalog.label(it)}" } ?: "Riyo decides", Modifier.weight(1f))
                        Icon(Icons.Outlined.ExpandMore, null)
                    }
                    DropdownMenu(expanded = spaceMenu, onDismissRequest = { spaceMenu = false }) {
                        DropdownMenuItem(text = { Text("Riyo decides") }, onClick = { space = null; spaceMenu = false })
                        (Category.DEFAULT_SPACES + Category.OTHER).forEach { c ->
                            DropdownMenuItem(text = { Text(c.label) }, onClick = { space = c.name; spaceMenu = false })
                        }
                        catalog.enabledCustom.forEach { s ->
                            DropdownMenuItem(text = { Text(s.name) }, onClick = { space = s.id; spaceMenu = false })
                        }
                    }
                }
                if (row.state.spaceLearned && space == row.state.spaceId) {
                    Text("Set from your earlier choices, with your OK.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                }

                Spacer(Modifier.height(14.dp))
                Text("Collection", style = MaterialTheme.typography.labelLarge)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    SegmentedButton(selected = collect, onClick = { collect = true }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text("Collect") }
                    SegmentedButton(selected = !collect, onClick = { collect = false }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text("Don't collect") }
                }
                if (!collect && row.state.collect) {
                    Text("Riyo will stop storing ${row.appName} and delete the ${row.count} it has.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 4.dp))
                }

                Spacer(Modifier.height(14.dp))
                Text(if (row.state.hasRule) "App setting: active" else "App setting: none, Riyo decides",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (row.state.hasRule) {
                    TextButton(onClick = onRemove, contentPadding = PaddingValues(0.dp)) { Text("Reset this app") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(space, attention, collect) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
