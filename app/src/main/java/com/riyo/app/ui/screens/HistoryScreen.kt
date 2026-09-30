package com.riyo.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.HistoryFilter
import com.riyo.app.ui.HistoryViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.components.EmptyState
import com.riyo.app.ui.components.NotificationRow
import com.riyo.app.ui.components.SectionLabel
import com.riyo.app.ui.components.dayLabel

/**
 * History: what happened. Deliberately secondary (reached from Home, not a tab) and plain, so it
 * never becomes a second notification shade. Every row says where it stands: handled, not
 * important, expired, or kept quiet.
 */
@Composable
fun HistoryScreen(nav: Nav) {
    val vm: HistoryViewModel = viewModel(factory = RiyoViewModels.Factory)
    val state by vm.state.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()

    RiyoScaffold(
        title = "History",
        onBack = nav::back,
        header = {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(
                    "Everything Riyo kept from the last ${state.retentionDays} day${if (state.retentionDays == 1) "" else "s"}, " +
                        "including things you've handled. What needs you is on Home.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, bottom = 12.dp),
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { vm.query.value = it },
                    placeholder = { Text("Search history") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { vm.query.value = "" }) { Icon(Icons.Outlined.Close, "Clear") } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    shape = MaterialTheme.shapes.medium,
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        unfocusedBorderColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HistoryFilter.entries.forEach { f ->
                        FilterChip(selected = filter == f, onClick = { vm.filter.value = f }, label = { Text(f.label) })
                    }
                }
            }
        },
    ) {
        val list = state.items ?: return@RiyoScaffold
        if (list.isEmpty()) {
            item {
                EmptyState(
                    "Nothing here",
                    when {
                        query.isNotBlank() -> "No matches for “$query”."
                        filter == HistoryFilter.HANDLED -> "Items you mark ✓ Handled on Home stay here."
                        else -> "New notifications will be kept here for ${state.retentionDays} days."
                    },
                )
            }
            return@RiyoScaffold
        }
        list.groupBy { dayLabel(it.postedAt) }.forEach { (day, dayItems) ->
            item(key = "d-$day") { SectionLabel(day, Modifier.padding(start = 4.dp)) }
            items(dayItems, key = { it.id }) { n -> NotificationRow(n, onClick = { nav.notification(n.id) }, now = state.now) }
        }
    }
}
