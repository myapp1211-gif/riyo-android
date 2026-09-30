package com.riyo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.riyo.app.domain.model.SpaceIcons
import com.riyo.app.domain.model.SpaceNames
import com.riyo.app.ui.components.CategoryBadge
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.spaceIcon

/**
 * Create or rename a Space: a name and an icon, nothing more. The colour is picked automatically
 * so custom Spaces look distinct without adding choices. [problem] explains a refused name.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpaceEditorDialog(
    title: String,
    confirmLabel: String,
    initialName: String,
    initialIcon: String,
    problem: String?,
    onDismiss: () -> Unit,
    onSave: (name: String, icon: String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var icon by remember { mutableStateOf(initialIcon) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = name, onValueChange = { name = it.take(SpaceNames.MAX_LENGTH) }, singleLine = true,
                    label = { Text("Name") }, placeholder = { Text("e.g. Investments") }, isError = problem != null,
                    modifier = Modifier.fillMaxWidth(),
                )
                problem?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 4.dp))
                }
                Spacer(Modifier.height(14.dp))
                Text("Icon", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    SpaceIcons.ALL.forEach { key ->
                        val selected = key == icon
                        Box(
                            Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                                .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { icon = key },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(spaceIcon(key), contentDescription = key,
                                tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name, icon) }) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** "+ Create Space" as a card in the Spaces grid, the same size and shape as a Space card. */
@Composable
fun CreateSpaceCard(modifier: Modifier, onClick: () -> Unit) {
    RiyoCard(modifier = modifier, onClick = onClick, contentPadding = PaddingValues(16.dp)) {
        CategoryBadge(Icons.Outlined.Add, MaterialTheme.colorScheme.primary, 36.dp)
        Spacer(Modifier.height(12.dp))
        Text("Create Space", style = MaterialTheme.typography.titleSmall)
        Text("Family, Clients, Investments…", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
