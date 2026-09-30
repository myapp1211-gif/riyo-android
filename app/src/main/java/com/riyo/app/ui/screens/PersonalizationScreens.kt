package com.riyo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.RuleGroup
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.CustomSpace
import com.riyo.app.domain.model.SpaceAccents
import com.riyo.app.domain.model.SpaceIcons
import com.riyo.app.domain.model.SpaceNames
import com.riyo.app.ui.ManageSpacesViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.RulesViewModel
import com.riyo.app.ui.components.CategoryBadge
import com.riyo.app.ui.components.CustomSpaceBadge
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel
import com.riyo.app.ui.components.spaceAccent
import com.riyo.app.ui.components.spaceIcon

/** Settings → Spaces: Riyo's Spaces (fixed) and yours (create, edit, reorder, turn off, delete). */
@Composable
fun ManageSpacesScreen(nav: Nav) {
    val vm: ManageSpacesViewModel = viewModel(factory = RiyoViewModels.Factory)
    val spaces by vm.spaces.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<CustomSpace?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<CustomSpace?>(null) }

    RiyoScaffold(title = "Spaces", onBack = nav::back) {
        item {
            Text(
                "Spaces are where things live. Create your own and move apps or single notifications into them. " +
                    "Riyo still understands what each notification is, so money stays money wherever you keep it.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
        item { SectionLabel("Your Spaces", Modifier.padding(start = 4.dp)) }
        val list = spaces.orEmpty()
        if (list.isEmpty()) {
            item {
                Text("None yet. For example: Family, Clients, Investments, Health.", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
        items(list, key = { it.id }) { s ->
            val i = list.indexOf(s)
            RiyoCard(contentPadding = PaddingValues(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CustomSpaceBadge(s, 32.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.name, style = MaterialTheme.typography.titleSmall)
                        Text(if (s.enabled) "On" else "Off: its items go back to Riyo's Spaces until you turn it on",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = s.enabled, onCheckedChange = { vm.setEnabled(s, it) })
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    IconButton(onClick = { vm.move(s, -1) }, enabled = i > 0) { Icon(Icons.Outlined.KeyboardArrowUp, "Move up") }
                    IconButton(onClick = { vm.move(s, +1) }, enabled = i < list.lastIndex) { Icon(Icons.Outlined.KeyboardArrowDown, "Move down") }
                    IconButton(onClick = { editing = s }) { Icon(Icons.Outlined.Edit, "Edit") }
                    IconButton(onClick = { deleting = s }) { Icon(Icons.Outlined.DeleteOutline, "Delete") }
                }
            }
        }
        item {
            Button(onClick = { vm.message.value = null; creating = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Icon(Icons.Outlined.Add, null, Modifier.padding(end = 6.dp))
                Text("Create Space")
            }
        }
        item { SectionLabel("Riyo's Spaces", Modifier.padding(start = 4.dp)) }
        items(Category.DEFAULT_SPACES, key = { "d${it.name}" }) { c ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                CategoryBadge(c, 28.dp)
                Spacer(Modifier.width(12.dp))
                Text(c.label, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }

    if (creating) {
        SpaceEditorDialog(null, vm, onDismiss = { creating = false }) { name, icon, accent ->
            vm.create(name, icon, accent) { creating = false }
        }
    }
    editing?.let { s ->
        SpaceEditorDialog(s, vm, onDismiss = { editing = null }) { name, icon, accent ->
            vm.edit(s, name, icon, accent) { editing = null }
        }
    }
    deleting?.let { s ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${s.name}?") },
            text = {
                Text(
                    "Nothing in History is deleted. Notifications in ${s.name} go back to where Riyo would put them, " +
                        "and rules that move things into ${s.name} are removed. To keep them, turn the Space off instead.",
                )
            },
            confirmButton = { TextButton(onClick = { vm.delete(s); deleting = null }) { Text("Delete Space") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpaceEditorDialog(
    space: CustomSpace?,
    vm: ManageSpacesViewModel,
    onDismiss: () -> Unit,
    onSave: (name: String, icon: String, accent: String) -> Unit,
) {
    var name by remember { mutableStateOf(space?.name ?: "") }
    var icon by remember { mutableStateOf(space?.icon ?: SpaceIcons.DEFAULT) }
    var accent by remember { mutableStateOf(space?.accent ?: SpaceAccents.DEFAULT) }
    val message by vm.message.collectAsStateWithLifecycle()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (space == null) "New Space" else "Edit Space") },
        text = {
            Column {
                OutlinedTextField(
                    value = name, onValueChange = { name = it.take(SpaceNames.MAX_LENGTH) }, singleLine = true,
                    label = { Text("Name") }, isError = message != null, modifier = Modifier.fillMaxWidth(),
                )
                message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp)) }
                Spacer(Modifier.height(12.dp))
                Text("Icon", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                    SpaceIcons.ALL.forEach { key ->
                        val selected = key == icon
                        Box(
                            Modifier.size(38.dp).clip(RoundedCornerShape(10.dp))
                                .background(if (selected) spaceAccent(accent).copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { icon = key },
                            contentAlignment = Alignment.Center,
                        ) { Icon(spaceIcon(key), key, tint = if (selected) spaceAccent(accent) else MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Colour", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                    SpaceAccents.ALL.forEach { key ->
                        Box(
                            Modifier.size(28.dp).clip(CircleShape).background(spaceAccent(key))
                                .then(if (key == accent) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                                .clickable { accent = key },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name, icon, accent) }) { Text(if (space == null) "Create" else "Save") } },
        dismissButton = { TextButton(onClick = { vm.message.value = null; onDismiss() }) { Text("Cancel") } },
    )
}

/** Settings → Rules: every rule as a plain sentence, each removable. No automation builder. */
@Composable
fun RulesScreen(nav: Nav) {
    val vm: RulesViewModel = viewModel(factory = RiyoViewModels.Factory)
    val lines by vm.lines.collectAsStateWithLifecycle()

    RiyoScaffold(title = "Rules", onBack = nav::back) {
        item {
            Text(
                "Rules are things you told Riyo to do. They always come before what Riyo learns. " +
                    "Add them from any notification (Move to Space, Always surface, Mute).",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
        val list = lines ?: return@RiyoScaffold
        if (list.isEmpty()) {
            item {
                Text("No rules yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp))
            }
        }
        RuleGroup.entries.forEach { group ->
            val inGroup = list.filter { it.second.group == group }
            if (inGroup.isEmpty()) return@forEach
            item(key = "g${group.name}") { SectionLabel(group.title, Modifier.padding(start = 4.dp)) }
            items(inGroup, key = { it.first.id }) { (rule, line) ->
                RiyoCard(contentPadding = PaddingValues(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(line.text, style = MaterialTheme.typography.titleSmall)
                            line.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        IconButton(onClick = { vm.remove(rule) }) { Icon(Icons.Outlined.Close, "Remove rule") }
                    }
                }
            }
        }
    }
}
