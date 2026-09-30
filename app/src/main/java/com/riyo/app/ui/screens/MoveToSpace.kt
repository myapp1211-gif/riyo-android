package com.riyo.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import com.riyo.app.domain.engine.SpaceLearning
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.CategorySource
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleOrigin
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.ui.components.CategoryBadge
import com.riyo.app.ui.components.CustomSpaceBadge

/**
 * Plain sentence about who decided this item's Space. [rule] is the Space rule that applies, if
 * any. Never "AI decided": it names the user's own choice or Riyo's.
 */
fun spaceSourceLine(n: RiyoNotification, rule: Rule? = null, catalog: SpaceCatalog = SpaceCatalog.EMPTY): String {
    val here = catalog.label(n.spaceId)
    return when (n.categorySource) {
        CategorySource.SYSTEM -> "Riyo put this in $here."
        CategorySource.RULE ->
            if (rule?.origin == RuleOrigin.LEARNED) SpaceLearning.learnedRuleExplanation(here)
            else SpaceLearning.ruleExplanation(here, rule?.label ?: n.appName)
        CategorySource.OVERRIDE -> "You moved this to $here. Riyo had put it in ${n.systemCategory.label}."
    }
}

/**
 * Move to Space: pick a default or custom Space; optionally "always" for this app. It is a personal
 * correction on top of Riyo's classification, never a change to how Riyo classifies.
 */
@Composable
fun MoveToSpaceDialog(
    n: RiyoNotification,
    catalog: SpaceCatalog,
    onDismiss: () -> Unit,
    onMove: (spaceId: String, always: Boolean) -> Unit,
) {
    var target by remember { mutableStateOf(n.spaceId) }
    var always by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to Space") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                (Category.DEFAULT_SPACES + Category.OTHER).forEach { space ->
                    SpaceOption(space.name, space.label + if (space == n.systemCategory) "  (Riyo's choice)" else "", target, { target = it }) {
                        CategoryBadge(space, 24.dp)
                    }
                }
                if (catalog.enabledCustom.isNotEmpty()) {
                    Text("Your Spaces", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                    catalog.enabledCustom.forEach { space ->
                        SpaceOption(space.id, space.name, target, { target = it }) { CustomSpaceBadge(space, 24.dp) }
                    }
                } else {
                    Text("Create your own Spaces in Settings → Spaces.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                }
                Row(
                    Modifier.fillMaxWidth().clickable { always = !always }.padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = always, onCheckedChange = { always = it })
                    Text("Always put ${n.appName} here", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onMove(target, always); onDismiss() }, enabled = target != n.spaceId || always) { Text("Move") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SpaceOption(id: String, label: String, selected: String, onSelect: (String) -> Unit, badge: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onSelect(id) }.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected == id, onClick = { onSelect(id) })
        badge()
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
