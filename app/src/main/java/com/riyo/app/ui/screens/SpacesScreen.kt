package com.riyo.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.ui.ListFilter
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.Routes
import com.riyo.app.ui.SpaceDetailViewModel
import com.riyo.app.ui.SpacesViewModel
import com.riyo.app.ui.VirtualCategory
import com.riyo.app.ui.components.CategoryBadge
import com.riyo.app.ui.components.EmptyState
import com.riyo.app.ui.components.FilteredIcon
import com.riyo.app.ui.components.ImportantIcon
import com.riyo.app.ui.components.NotificationRow
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel
import com.riyo.app.ui.components.dayLabel
import com.riyo.app.ui.theme.LocalRiyoColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Spaces tab: every area of life at a glance, in a stable order. */
@Composable
fun SpacesScreen(nav: Nav) {
    val vm: SpacesViewModel = viewModel(factory = RiyoViewModels.Factory)
    val state by vm.state.collectAsStateWithLifecycle()
    val colors = LocalRiyoColors.current

    RiyoScaffold(title = "Spaces", onBack = null) {
        item {
            Text(
                "What happened in each area of your life in the last 24 hours. Tap a Space to see everything in it.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
        items(state.spaces.chunked(2), key = { row -> row.joinToString { it.id } }) { row ->
            Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { s -> SpaceCard(s, Modifier.weight(1f)) { nav.space(s.id) } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        item {
            TextButton(onClick = { nav.to(Routes.MANAGE_SPACES) }, modifier = Modifier.padding(top = 4.dp)) {
                Icon(Icons.Outlined.Add, null, Modifier.padding(end = 6.dp))
                Text("New Space")
            }
        }
        item { SectionLabel("Across all Spaces", Modifier.padding(start = 4.dp)) }
        item {
            ShortcutRow(ImportantIcon, colors.critical, "Needs attention", "${state.attentionCount} open") { nav.tab(Routes.HOME) }
        }
        item {
            ShortcutRow(FilteredIcon, colors.low, "Low priority & filtered", "${state.filteredCount} held back") {
                nav.space(VirtualCategory.FILTERED)
            }
        }
        item {
            ShortcutRow(Icons.Outlined.History, colors.low, "History", "Everything Riyo kept, including handled") {
                nav.to(Routes.HISTORY)
            }
        }
    }
}

@Composable
private fun ShortcutRow(icon: ImageVector, tint: Color, title: String, subtitle: String, onClick: () -> Unit) {
    RiyoCard(onClick = onClick, contentPadding = PaddingValues(16.dp), modifier = Modifier.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CategoryBadge(icon, tint)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** One Space: chronological, searchable, with quick teaching actions on every row. */
@Composable
fun SpaceDetailScreen(nav: Nav) {
    val vm: SpaceDetailViewModel = viewModel(factory = RiyoViewModels.Factory)
    val items by vm.items.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val muted by vm.categoryMuted.collectAsStateWithLifecycle()
    val title by vm.title.collectAsStateWithLifecycle()
    val custom by vm.customSpace.collectAsStateWithLifecycle()
    val snackbar = rememberSnackbar()
    val scope = rememberCoroutineScope()

    RiyoScaffold(
        title = title,
        onBack = nav::back,
        snackbar = snackbar,
        actions = {
            if (vm.isSpace) {
                IconButton(onClick = {
                    vm.toggleCategoryMute()
                    scope.launch {
                        snackbar.showSnackbar(if (muted) "$title unmuted" else "$title muted: new items here will be filtered")
                    }
                }) {
                    Icon(
                        if (muted) Icons.Outlined.NotificationsOff else Icons.Outlined.Notifications,
                        contentDescription = if (muted) "Unmute Space" else "Mute Space",
                    )
                }
            }
        },
        header = {
            Column(Modifier.padding(horizontal = 16.dp)) {
                (vm.category?.description ?: custom?.let { "Your Space. Riyo files things here only when you move them here or add a rule." })?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, bottom = 12.dp),
                    )
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { vm.query.value = it },
                    placeholder = { Text("Search $title") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton(onClick = { vm.query.value = "" }) { Icon(Icons.Outlined.Close, "Clear") }
                    },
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
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ListFilter.entries.forEach { f ->
                        FilterChip(selected = filter == f, onClick = { vm.filter.value = f }, label = { Text(f.label) })
                    }
                }
                if (muted) {
                    Text(
                        "This Space is muted: new notifications here are filtered.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
            }
        },
    ) {
        val list = items ?: return@RiyoScaffold
        if (list.isEmpty()) {
            item { EmptyState("Nothing here", if (query.isBlank()) "Quiet is good." else "No matches for “$query”.") }
            return@RiyoScaffold
        }
        list.groupBy { dayLabel(it.postedAt) }.forEach { (day, dayItems) ->
            item(key = "day-$day") { SectionLabel(day, Modifier.padding(start = 4.dp)) }
            items(dayItems, key = { it.id }) { n ->
                NotificationRow(n, onClick = { nav.notification(n.id) }, trailing = { RowMenu(n, vm, snackbar, scope) })
            }
        }
    }
}

@Composable
private fun RowMenu(n: RiyoNotification, vm: SpaceDetailViewModel, snackbar: SnackbarHostState, scope: CoroutineScope) {
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    fun done(message: String) {
        open = false
        scope.launch { snackbar.showSnackbar(message) }
    }
    if (moving) {
        MoveToSpaceDialog(n, catalog, onDismiss = { moving = false }) { target, always ->
            vm.moveToSpace(n.id, target, always)
            done(if (always) "${n.appName} will go to ${catalog.label(target)} from now on" else "Moved to ${catalog.label(target)}")
        }
    }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Outlined.MoreVert, "Actions") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (n.isPinned) {
                DropdownMenuItem(
                    text = { Text("Unmark important") }, leadingIcon = { Icon(Icons.Outlined.PushPin, null) },
                    onClick = { vm.setPinned(n.id, false); done("Unmarked") },
                )
            } else {
                DropdownMenuItem(
                    text = { Text("Mark important") }, leadingIcon = { Icon(Icons.Outlined.PushPin, null) },
                    onClick = { vm.setPinned(n.id, true); done("Marked important") },
                )
            }
            DropdownMenuItem(
                text = { Text("Mark not important") }, leadingIcon = { Icon(Icons.Outlined.ThumbDown, null) },
                onClick = { vm.notImportant(n.id); done("Got it. Riyo will rank ${n.sender ?: n.appName} lower over time") },
            )
            DropdownMenuItem(
                text = { Text("Move to Space…") }, leadingIcon = { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, null) },
                onClick = { open = false; moving = true },
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Mute ${n.appName}") }, leadingIcon = { Icon(Icons.Outlined.NotificationsOff, null) },
                onClick = { vm.muteApp(n); done("${n.appName} muted. Undo in Settings → Learning") },
            )
            if (n.sender != null) {
                DropdownMenuItem(
                    text = { Text("Prioritize ${n.sender}") }, leadingIcon = { Icon(Icons.Outlined.PersonAdd, null) },
                    onClick = { vm.prioritizeSender(n); done("${n.sender} will always be surfaced") },
                )
            }
            HorizontalDivider()
            val resolved = n.state == AttentionState.HANDLED || n.state == AttentionState.DISMISSED
            DropdownMenuItem(
                text = { Text(if (resolved) "Reopen" else "Mark handled") },
                leadingIcon = { Icon(if (resolved) Icons.Outlined.Restore else Icons.Outlined.Check, null) },
                onClick = { vm.setHandled(n.id, !resolved); done(if (resolved) "Reopened" else "Marked handled. It stays in History") },
            )
            DropdownMenuItem(
                text = { Text("Delete from Riyo") },
                leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null) },
                onClick = { vm.delete(n.id); done("Deleted from Riyo") },
            )
        }
    }
}
