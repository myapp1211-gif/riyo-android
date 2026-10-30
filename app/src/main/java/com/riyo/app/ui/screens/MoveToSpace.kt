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
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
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
fun spaceSourceLine(n: RiyoNotification, rule: Rule? = null, catalog: SpaceCatalog = SpaceCatalog.EMPTY, hide: Boolean = PrivacyPresentationPolicy.hideNames): String {
    val here = catalog.label(n.spaceId)
    return when (n.categorySource) {
        CategorySource.SYSTEM -> "Riyo put this in $here."
        CategorySource.RULE ->
            if (rule?.origin == RuleOrigin.LEARNED) SpaceLearning.learnedRuleExplanation(here)
            else SpaceLearning.ruleExplanation(here, spaceRuleWho(rule, n.appName, hide))
        CategorySource.OVERRIDE -> "You moved this to $here. Riyo had put it in ${n.systemCategory.label}."
    }
}

/** How far a move reaches: "just this" or "always" (for the app, or for this sender). */
enum class MoveScope { THIS_ONLY, APP, SENDER }

/** The sender as the Move-to-space texts print it: never the raw name while Hide names is ON. */
internal fun senderShown(sender: String, hide: Boolean = PrivacyPresentationPolicy.hideNames): String =
    if (hide) MASKED_PERSON else sender

/** The scope option line "Future notifications from <sender>". */
internal fun senderScopeLabel(sender: String, hide: Boolean = PrivacyPresentationPolicy.hideNames): String =
    "Future notifications from ${senderShown(sender, hide)}"

/** Confirmation after a move, in the user's words. */
fun moveMessage(n: RiyoNotification, spaceLabel: String, scope: MoveScope, hide: Boolean = PrivacyPresentationPolicy.hideNames): String = when (scope) {
    MoveScope.THIS_ONLY -> "Moved to $spaceLabel"
    MoveScope.APP -> "${n.appName} will go to $spaceLabel from now on"
    MoveScope.SENDER -> "${n.sender?.let { senderShown(it, hide) } ?: n.appName} will go to $spaceLabel from now on"
}

/**
 * Move to Space, in two light steps: pick a Space (default or your own), then say how far it goes:
 * this notification only, future notifications from this app, or from this sender. A correction
 * can become a personal rule right here, without going to Settings. Riyo's classification is
 * never changed.
 */
@Composable
fun MoveToSpaceDialog(
    n: RiyoNotification,
    catalog: SpaceCatalog,
    onDismiss: () -> Unit,
    onMove: (spaceId: String, scope: MoveScope) -> Unit,
) {
    var target by remember { mutableStateOf(n.spaceId) }
    var choosingScope by remember { mutableStateOf(false) }
    var scope by remember { mutableStateOf(MoveScope.THIS_ONLY) }

    if (choosingScope) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Move to ${catalog.label(target)}") },
            text = {
                Column {
                    ScopeOption("This notification only", null, scope == MoveScope.THIS_ONLY) { scope = MoveScope.THIS_ONLY }
                    ScopeOption("Future notifications from ${n.appName}", "Riyo remembers this as your rule for the app",
                        scope == MoveScope.APP) { scope = MoveScope.APP }
                    n.sender?.takeIf { it.isNotBlank() }?.let { sender ->
                        ScopeOption(senderScopeLabel(sender), "Only this sender in ${n.appName}",
                            scope == MoveScope.SENDER) { scope = MoveScope.SENDER }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { onMove(target, scope); onDismiss() }) { Text("Move") } },
            dismissButton = { TextButton(onClick = { choosingScope = false }) { Text("Back") } },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to area") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                (Category.DEFAULT_SPACES + Category.OTHER).forEach { space ->
                    SpaceOption(space.name, space.label + if (space == n.systemCategory) "  (Riyo's choice)" else "", target, { target = it }) {
                        CategoryBadge(space, 24.dp)
                    }
                }
                if (catalog.enabledCustom.isNotEmpty()) {
                    Text("Your areas", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                    catalog.enabledCustom.forEach { space ->
                        SpaceOption(space.id, space.name, target, { target = it }) { CustomSpaceBadge(space, 24.dp) }
                    }
                } else {
                    Text("Add your own areas with “Add a life area” in Dio.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = { choosingScope = true }) { Text("Next") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ScopeOption(label: String, hint: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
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
