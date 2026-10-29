package com.riyo.app.ui.screens

import com.riyo.app.ui.design.RiyoIcons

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
import com.riyo.app.domain.engine.CommunicationApps
import com.riyo.app.ui.dio.centre.CentreRoutes
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.selection.selectable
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
 * DIO CENTRE → Apps and chats (DIO V2, 25 Oct 2026; was Settings → Apps & notifications). The apps Riyo has seen, each with
 * RIYO's own rule (Riyo priority, Riyo quiet rule, Riyo attention rule: keep out, or Normal), Space and collection choice. A default,
 * not a verdict: people and conversations can have their own settings. These rules are Riyo's, never the source app's mute
 * (R-A): the words say "Riyo", the page says once what Riyo cannot know (RR-02), and nothing here changes another app. No counts
 * ("N seen . M kept quiet" is gone). Chat apps open their own view (CommunicationAppScreen). Hide names is obeyed.
 */
@Composable
fun AppRulesScreen(nav: Nav) {
    val vm: AppRulesViewModel = viewModel(factory = RiyoViewModels.Factory)
    val settingsVm: com.riyo.app.ui.SettingsViewModel = viewModel(factory = RiyoViewModels.Factory)
    val hideNames = settingsVm.settings.collectAsStateWithLifecycle().value?.hideNames == true
    val apps by vm.apps.collectAsStateWithLifecycle()
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<String?>(null) }

    RiyoScaffold(title = AppsAndChatsText.TITLE, onBack = nav::back) {
        item {
            Text(
                AppsAndChatsText.NOTE,
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
        item {
            OutlinedTextField(
                value = query, onValueChange = { vm.query.value = it }, singleLine = true,
                leadingIcon = { Icon(RiyoIcons.Search, null) }, placeholder = { Text("Search apps") },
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
        val chat = if (query.isBlank()) list.filter { CommunicationApps.isCommunication(it.packageName) } else emptyList()
        if (chat.isNotEmpty()) item(key = "chat-h") { Text(AppsAndChatsText.CHAT_APPS, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 4.dp, top = 8.dp)) }
        items(chat, key = { "chat:" + it.packageName }) { row -> AppRuleRow(row, onClick = { nav.to(CentreRoutes.chat(row.packageName)) }) }
        if (chat.isNotEmpty() && list.size > chat.size) item(key = "all-h") { Text(AppsAndChatsText.ALL_APPS, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 4.dp, top = 8.dp)) }
        items(list.filter { it !in chat }, key = { it.packageName }) { row -> AppRuleRow(row, onClick = { open = row.packageName }) }
    }

    // Look the row up live so the sheet reflects removals made inside it.
    apps?.firstOrNull { it.packageName == open }?.let { row ->
        AppRuleSheet(row, catalog, hideNames, onDismiss = { open = null },
            onSave = { space, attention, collect -> vm.apply(row, space, attention, collect); open = null },
            onRemove = { vm.remove(row); open = null },
            onRemovePersonal = vm::removePersonalRule)
    }
}

/** The strings of this screen (DV-20, DV-21 are PROPOSED; RR-01, RR-02 and RR-12 are approved). */
object AppsAndChatsText {
    /** RR-01 (approved). */
    const val TITLE = "Apps and chats"
    /** RR-02 (approved). */
    const val NOTE = "Riyo lists the people and groups it has already seen. It cannot know which chats you have muted inside an app."
    // APPROVED wording (OWNER-DIOV2-WORDING-1029) (DV-21)
    const val CHAT_APPS = "Chat apps"
    // PROPOSED wording, owner approval pending (not on the approved sheet): the header above the other apps
    const val ALL_APPS = "All apps"
    // APPROVED wording (OWNER-DIOV2-WORDING-1029) (DV-20)
    const val SOMEONE = "A person or group"
    /** RR-12 (approved). */
    fun ownSettings(app: String) = "Open $app's own notification settings"
}

/** One row of the list: the app, its Riyo rule in words, and a quiet line when a person or chat has its own rule. No counts. */
@Composable
private fun AppRuleRow(row: AppRow, onClick: () -> Unit) {
    RiyoCard(
        onClick = onClick,
        contentPadding = PaddingValues(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        modifier = Modifier.padding(vertical = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
            AppIcon(row.packageName, row.appName, 36.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(row.appName, style = MaterialTheme.typography.titleSmall)
                Text(
                    row.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (row.state.hasRule) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (row.state.personalRules.isNotEmpty()) {
                    Text("Some people or conversations have their own settings", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary)
                }
            }
            Icon(RiyoIcons.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "Mom · Riyo priority", "Sales Team (conversation) · Riyo quiet rule". With Hide names on the person is not named (Decision 10). */
internal fun personalLine(rule: Rule, hideNames: Boolean = false): String {
    val who = if (hideNames) AppsAndChatsText.SOMEONE else (rule.sender ?: rule.label)
    val kind = if (rule.scope == RuleScope.CONVERSATION && !hideNames) "$who (conversation)" else who
    val treatment = when (rule.action) {
        RuleAction.PRIORITIZE -> AppAttention.PRIORITY.label
        RuleAction.QUIET -> AppAttention.QUIET.label
        RuleAction.MUTE -> AppAttention.IGNORE.label
        RuleAction.NOT_A_PERSON -> "Not a person"
        else -> AppAttention.NORMAL.label
    }
    return "$kind · $treatment"
}

/**
 * The app sheet: Riyo's rule for the app (one choice of four, in a list so long names never clip), the people and conversations
 * with their own settings, Space and Collection, and a link to the app's own notification settings (RR-12; Riyo changes
 * nothing there). Riyo's rules never hide possible fraud, failed payments or security alerts; RR-11 says so.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppRuleSheet(
    row: AppRow,
    catalog: SpaceCatalog,
    hideNames: Boolean,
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
                Text(com.riyo.app.ui.dio.centre.CommunicationText.RIYO_ATTENTION, style = MaterialTheme.typography.labelLarge)   // CV-05 (approved)
                AppAttention.entries.forEach { a ->
                    Row(
                        Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                            .selectable(selected = attention == a, enabled = collect, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = { attention = a }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.RadioButton(selected = attention == a, onClick = null, enabled = collect)
                        Spacer(Modifier.width(8.dp))
                        Text(a.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                if (collect && attention.explain(row.appName).isNotBlank()) {
                    Text(attention.explain(row.appName), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp))
                }
                val ctx = androidx.compose.ui.platform.LocalContext.current
                TextButton(onClick = { com.riyo.app.service.AccessReader.openAppNotificationSettings(ctx, row.packageName) }) {
                    Text(AppsAndChatsText.ownSettings(row.appName))
                }

                if (row.state.personalRules.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Text("People and conversations", style = MaterialTheme.typography.labelLarge)
                    Text("These have their own settings, which win over the app's.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    row.state.personalRules.forEach { r ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(personalLine(r, hideNames), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            TextButton(onClick = { onRemovePersonal(r) }) { Text("Remove") }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text("Area", style = MaterialTheme.typography.labelLarge)
                Box(Modifier.padding(top = 4.dp)) {
                    OutlinedButton(onClick = { spaceMenu = true }, enabled = collect, modifier = Modifier.fillMaxWidth()) {
                        Text(space?.let { "Always in ${catalog.label(it)}" } ?: "Riyo decides", Modifier.weight(1f))
                        Icon(RiyoIcons.ChevronDown, null)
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
