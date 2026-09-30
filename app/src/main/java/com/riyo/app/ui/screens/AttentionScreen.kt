package com.riyo.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.ui.AttentionViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.components.EmptyState
import com.riyo.app.ui.components.NotificationRow
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Only what Riyo believes deserves attention, grouped by *when* it matters.
 * Everything else stays in its Space. ✓ = handled, 👎 = "this wasn't important" (teaches Riyo).
 */
@Composable
fun AttentionScreen(nav: Nav) {
    val vm: AttentionViewModel = viewModel(factory = RiyoViewModels.Factory)
    val plan by vm.plan.collectAsStateWithLifecycle()
    val snackbar = rememberSnackbar()
    val scope = rememberCoroutineScope()

    RiyoScaffold(title = "Attention", onBack = null, snackbar = snackbar) {
        val groups = plan ?: return@RiyoScaffold
        val total = groups.values.sumOf { it.size }
        item {
            Text(
                if (total == 0) "Nothing needs you right now."
                else "$total thing${if (total == 1) "" else "s"} Riyo thinks deserve${if (total == 1) "s" else ""} your attention. Mark ✓ when handled.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
        if (total == 0) {
            item { EmptyState("You're clear", "If something important arrives, it will appear here. No need to keep checking.") }
            return@RiyoScaffold
        }
        groups.forEach { (bucket, list) ->
            if (list.isEmpty()) return@forEach
            item(key = "b-${bucket.name}") {
                Row(verticalAlignment = Alignment.Bottom) {
                    SectionLabel(bucket.label, Modifier.padding(start = 4.dp))
                    Text(
                        "  ${bucket.hint}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
            }
            items(list, key = { it.id }) { n -> AttentionItem(n, nav, vm, snackbar, scope) }
        }
    }
}

@Composable
private fun AttentionItem(
    n: RiyoNotification,
    nav: Nav,
    vm: AttentionViewModel,
    snackbar: SnackbarHostState,
    scope: CoroutineScope,
) {
    RiyoCard(contentPadding = PaddingValues(4.dp), modifier = Modifier.padding(vertical = 4.dp)) {
        NotificationRow(n, onClick = { nav.notification(n.id) }, trailing = {
            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                IconButton(onClick = {
                    vm.done(n.id)
                    scope.launch {
                        val r = snackbar.showSnackbar("Marked as handled", actionLabel = "Undo", withDismissAction = true)
                        if (r == SnackbarResult.ActionPerformed) vm.undo(n.id)
                    }
                }) { Icon(Icons.Outlined.Check, contentDescription = "Handled") }
                IconButton(onClick = {
                    vm.notImportant(n.id)
                    scope.launch { snackbar.showSnackbar("Thanks. Riyo will rank ${n.sender ?: n.appName} lower over time") }
                }) { Icon(Icons.Outlined.ThumbDown, contentDescription = "Not important", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        })
    }
}
