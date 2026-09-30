package com.riyo.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import com.riyo.app.ui.components.CategoryBadge

/** Plain sentence about who decided this item's Space. [rule] is the app's Space rule, if any. */
fun spaceSourceLine(n: RiyoNotification, rule: Rule? = null): String = when (n.categorySource) {
    CategorySource.SYSTEM -> "Riyo put this in ${n.category.label}."
    CategorySource.RULE ->
        if (rule?.origin == RuleOrigin.LEARNED) SpaceLearning.learnedRuleExplanation(n.category)
        else "In ${n.category.label} because you chose to always put ${n.appName} here."
    CategorySource.OVERRIDE -> "You moved this to ${n.category.label}. Riyo had put it in ${n.systemCategory.label}."
}

/**
 * Move to Space: pick a Space; optionally "always" for this app. It is a personal correction on
 * top of Riyo's classification, never a change to how Riyo classifies for anyone else.
 */
@Composable
fun MoveToSpaceDialog(n: RiyoNotification, onDismiss: () -> Unit, onMove: (Category, Boolean) -> Unit) {
    var target by remember { mutableStateOf(n.category) }
    var always by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to Space") },
        text = {
            Column {
                (Category.DEFAULT_SPACES + Category.OTHER).forEach { space ->
                    Row(
                        Modifier.fillMaxWidth().clickable { target = space }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = target == space, onClick = { target = space })
                        CategoryBadge(space, 24.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(space.label + if (space == n.systemCategory) "  (Riyo's choice)" else "",
                            style = MaterialTheme.typography.bodyLarge)
                    }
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
            TextButton(onClick = { onMove(target, always); onDismiss() }, enabled = target != n.category || always) { Text("Move") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
