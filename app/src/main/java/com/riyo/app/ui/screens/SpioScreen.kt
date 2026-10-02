package com.riyo.app.ui.screens
import androidx.compose.foundation.shape.RoundedCornerShape

import com.riyo.app.ui.components.glyph
import com.riyo.app.ui.theme.tint
import com.riyo.app.ui.theme.RiyoTheme
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoRadius

import com.riyo.app.ui.design.RiyoIcons

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.text.style.TextOverflow
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.engine.SpaceThread
import com.riyo.app.domain.engine.SpaceStats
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import com.riyo.app.domain.engine.SpaceSummary
import com.riyo.app.domain.model.SpaceIcons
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
import com.riyo.app.ui.SpioViewModel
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
fun SpioScreen(nav: Nav) {
    val vm: SpioViewModel = viewModel(factory = RiyoViewModels.Factory)
    val state by vm.state.collectAsStateWithLifecycle()
    val createProblem by vm.createProblem.collectAsStateWithLifecycle()
    val colors = LocalRiyoColors.current
    var creating by remember { mutableStateOf(false) }
    val snackbar = rememberSnackbar()
    val scope = rememberCoroutineScope()
    val period by vm.period.collectAsStateWithLifecycle()
    var focus by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val c = RiyoTheme.colors
    RiyoScaffold(title = "Spio", onBack = null,
        actions = { com.riyo.app.ui.design.RiyoIconButton(com.riyo.app.ui.design.RiyoGlyphs.Settings, "Settings") { nav.to(Routes.SETTINGS) } },
        subtitle = "Your digital world, at a glance.", snackbar = snackbar,
        header = { com.riyo.app.ui.design.RiyoSegmented(com.riyo.app.domain.engine.SpioPeriod.entries.map { it.label }, period.ordinal,
            onSelect = { vm.period.value = com.riyo.app.domain.engine.SpioPeriod.entries[it]; focus = null }) }) {
        if (!state.loaded) return@RiyoScaffold
        val nodes = state.nodes
        val span = if (state.period == com.riyo.app.domain.engine.SpioPeriod.TODAY) "today" else "this week"
        // WHOLE DIGITAL LIFE: the orbit, the count (secondary), one line from the numbers.
        item(key = "orbit") {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(com.riyo.app.domain.engine.SpioMap.countLine(nodes), style = MaterialTheme.typography.labelMedium, color = c.textMuted)
                DigitalOrbit(nodes, focus, onFocus = { focus = it }, onOpen = { nav.space(it.id) })
                Text(com.riyo.app.domain.engine.SpioMap.summary(nodes, state.period), style = MaterialTheme.typography.titleMedium, color = c.textPrimary,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(horizontal = 12.dp))
                if (focus == null) Text("Touch an area, or drag across the orbit.", style = MaterialTheme.typography.labelSmall, color = c.textMuted, modifier = Modifier.padding(top = 6.dp))
            }
        }
        nodes.firstOrNull { it.id == focus }?.let { n ->
            item(key = "focus") {
                AreaFocus(n, state.period, onOpen = { nav.space(n.id) }, onClose = { focus = null },
                    onQuiet = { vm.setVolume(n.id, n.label, com.riyo.app.domain.engine.SpaceVolume.QUIET) }, onDecline = { vm.declineQuiet(n.id) })
            }
        }
        // ATTENTION, then ACTIVITY: only what is true right now.
        val needs = com.riyo.app.domain.engine.SpioMap.needsYou(nodes)
        if (needs.isNotEmpty()) item(key = "needs") {
            SrioLabel("Needs you", "Home has the details")
            AreaPills(needs, warm = true) { nav.space(it.id) }
        }
        val active = com.riyo.app.domain.engine.SpioMap.activeNow(nodes)
        if (state.period == com.riyo.app.domain.engine.SpioPeriod.TODAY) item(key = "active") {
            SrioLabel("Active now")
            if (active.isEmpty()) Text(if (needs.isEmpty()) "Everything is quiet. Nothing needs you right now." else "Nothing else is moving right now.",
                style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(horizontal = 4.dp))
            active.forEach { (n, what) ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { nav.space(n.id) }.padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (n.needs > 0) c.attention else c.teal))
                    Spacer(Modifier.width(12.dp))
                    Text(n.label, style = MaterialTheme.typography.titleSmall, color = c.textPrimary, modifier = Modifier.width(110.dp), maxLines = 1)
                    Text(what, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        // AREAS: a visual list, each row different by its state. Not a grid of identical cards.
        val busy = nodes.filter { it.count > 0 }
        if (busy.isNotEmpty()) item(key = "areas") {
            SrioLabel("Your areas", "$span")
            Column { busy.forEach { n -> AreaRow(n, state.period) { nav.space(n.id) } } }
        }
        val quiet = nodes.filter { it.count == 0 }
        if (quiet.isNotEmpty()) item(key = "quiet") {
            SrioLabel("Quiet")
            AreaPills(quiet, warm = false) { nav.space(it.id) }
        }
        // EXPLORE: what Riyo does for you across every area.
        item(key = "explore") {
            SrioLabel("Explore")
            Column {
                ExploreRow(com.riyo.app.ui.design.RiyoGlyphs.Quiet, colors.low, "Held quietly",
                    if (state.filteredCount == 0) "Nothing needed holding $span" else "${state.filteredCount} kept quietly $span. Riyo kept them out of your attention.") {
                    nav.space(VirtualCategory.FILTERED)
                }
                ExploreRow(com.riyo.app.ui.design.RiyoGlyphs.Pattern, colors.low, "Worth it", "Who and what actually matters to you") { nav.to(Routes.WORTH) }
                ExploreRow(com.riyo.app.ui.design.RiyoGlyphs.Calendar, colors.low, "Life ledger", "Your real-world events: parcels, rides, trips, payments") { nav.to(Routes.LEDGER) }
                ExploreRow(com.riyo.app.ui.design.RiyoGlyphs.History, colors.low, "History", "Things Riyo has already handled") { nav.to(Routes.HISTORY) }
                ExploreRow(com.riyo.app.ui.design.RiyoGlyphs.Add, c.teal, "Add an area", "For a part of your life Riyo doesn't have yet") {
                    vm.createProblem.value = null; creating = true
                }
            }
        }
    }

    if (creating) {
        SpaceEditorDialog(
            title = "Add a life area", confirmLabel = "Add", initialName = "", initialIcon = SpaceIcons.DEFAULT,
            problem = createProblem, onDismiss = { creating = false },
        ) { name, icon -> vm.createSpace(name, icon) { creating = false } }
    }
}

@Composable
private fun ShortcutRow(icon: com.riyo.app.ui.design.RiyoGlyph, tint: Color, title: String, subtitle: String, onClick: () -> Unit) {
    com.riyo.app.ui.design.RiyoSettingsRow(icon, tint, title, subtitle, onClick = onClick)
}

/** One Space: chronological, searchable, with quick teaching actions on every row. */
@Composable
fun SpaceDetailScreen(nav: Nav) {
    val vm: SpaceDetailViewModel = viewModel(factory = RiyoViewModels.Factory)
    val items by vm.items.collectAsStateWithLifecycle()
    val filteredThreads by vm.filteredThreads.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val muted by vm.categoryMuted.collectAsStateWithLifecycle()
    val title by vm.title.collectAsStateWithLifecycle()
    val custom by vm.customSpace.collectAsStateWithLifecycle()
    val position by vm.customPosition.collectAsStateWithLifecycle()
    val editProblem by vm.editProblem.collectAsStateWithLifecycle()
    val overview by vm.overview.collectAsStateWithLifecycle()
    val lens by vm.lens.collectAsStateWithLifecycle()
    /** Threads the user opened (their notifications are shown only then). */
    val expanded = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    val snackbar = rememberSnackbar()
    val scope = rememberCoroutineScope()
    var manageOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val space = custom
    if (editing && space != null) {
        SpaceEditorDialog(
            title = "Edit area", confirmLabel = "Save", initialName = space.name, initialIcon = space.icon,
            problem = editProblem, onDismiss = { editing = false },
        ) { name, icon -> vm.renameSpace(name, icon) { editing = false } }
    }
    if (confirmDelete && space != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${space.name}?") },
            text = {
                Text("Nothing in History is deleted. Notifications here go back to where Riyo would put them, " +
                    "and rules that move things into ${space.name} are removed.")
            },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.deleteSpace { nav.back() } }) { Text("Delete area") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }

    RiyoScaffold(
        title = title,
        onBack = nav::back,
        snackbar = snackbar,
        actions = {
            // Only your own Spaces can be renamed, reordered or deleted; Riyo's Spaces are fixed.
            if (custom != null) {
                Box {
                    IconButton(onClick = { manageOpen = true }) { Icon(RiyoIcons.More, "Manage area") }
                    DropdownMenu(expanded = manageOpen, onDismissRequest = { manageOpen = false }) {
                        DropdownMenuItem(text = { Text("Rename or change icon") }, leadingIcon = { Icon(RiyoIcons.Edit, null) },
                            onClick = { manageOpen = false; vm.editProblem.value = null; editing = true })
                        DropdownMenuItem(text = { Text("Move earlier") }, leadingIcon = { Icon(RiyoIcons.ChevronUp, null) },
                            enabled = (position?.first ?: 0) > 0, onClick = { manageOpen = false; vm.moveSpace(-1) })
                        DropdownMenuItem(text = { Text("Move later") }, leadingIcon = { Icon(RiyoIcons.ChevronDown, null) },
                            enabled = position?.let { it.first < it.second - 1 } == true, onClick = { manageOpen = false; vm.moveSpace(+1) })
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text("Delete area") }, leadingIcon = { Icon(RiyoIcons.Delete, null) },
                            onClick = { manageOpen = false; confirmDelete = true })
                    }
                }
            }
        },
        header = {
            Column {
                (vm.category?.description ?: custom?.let { "Your area. Riyo files things here only when you move them here or add a rule." })?.let {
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
                    leadingIcon = { Icon(RiyoIcons.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton(onClick = { vm.query.value = "" }) { Icon(RiyoIcons.Close, "Clear") }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    shape = RoundedCornerShape(RiyoRadius.pill),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = RiyoTheme.colors.surfaceElevated,
                        focusedContainerColor = RiyoTheme.colors.surfaceElevated,
                        unfocusedBorderColor = RiyoTheme.colors.divider,
                        focusedBorderColor = RiyoTheme.colors.teal,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ListFilter.entries.forEach { f ->
                        com.riyo.app.ui.design.RiyoChip(f.label, filter == f, onClick = { vm.filter.value = f })
                    }
                }
            }
        },
    ) {
        // Browsing a Space: counts and threads, no message text until you open a thread.
        // A filter chip keeps threads; only a search shows the matching notifications (you asked for them).
        val ov = overview
        if (vm.isSpace && query.isBlank() && filter == ListFilter.ALL && ov != null) {
            item {
                val l = lens
                if (l != null) SpaceLensHeader(l,
                    onVolume = { v ->
                        val before = l.volume
                        vm.setVolume(v)
                        scope.launch {
                            val r = snackbar.showSnackbar("$title: ${v.label}", actionLabel = "Undo", withDismissAction = true)
                            if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) vm.setVolume(before)
                        }
                    },
                    onQuiet = { vm.setVolume(com.riyo.app.domain.engine.SpaceVolume.QUIET) },
                    onDecline = { vm.declineQuiet() })
            }
            if (ov.total == 0) {
                item { EmptyState("Nothing here", "Quiet is good.") }
                return@RiyoScaffold
            }
            if (ov.attention.isNotEmpty()) {
                item { SectionLabel("Attention", Modifier.padding(start = 4.dp, top = 8.dp)) }
                ov.attention.forEach { t -> spaceThread(t, expanded, nav, vm, snackbar, scope) }
            }
            if (ov.activity.isNotEmpty()) {
                item { SectionLabel("Activity", Modifier.padding(start = 4.dp, top = 8.dp)) }
                ov.activity.forEach { t -> spaceThread(t, expanded, nav, vm, snackbar, scope) }
            }
            return@RiyoScaffold
        }
        val list = items ?: return@RiyoScaffold
        if (list.isEmpty()) {
            item { EmptyState("Nothing here", if (query.isBlank()) "Quiet is good." else "No matches for “$query”.") }
            return@RiyoScaffold
        }
        val grouped = filteredThreads
        if (vm.isSpace && grouped != null) {
            grouped.forEach { t -> spaceThread(t, expanded, nav, vm, snackbar, scope) }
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
        MoveToSpaceDialog(n, catalog, onDismiss = { moving = false }) { target, reach ->
            vm.moveToSpace(n.id, target, reach)
            done(moveMessage(n, catalog.label(target), reach))
        }
    }
    Box {
        IconButton(onClick = { open = true }) { Icon(RiyoIcons.More, "Actions") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (n.isPinned) {
                DropdownMenuItem(
                    text = { Text("Unmark important") }, leadingIcon = { Icon(RiyoIcons.Pin, null) },
                    onClick = { vm.setPinned(n.id, false); done("Unmarked") },
                )
            } else {
                DropdownMenuItem(
                    text = { Text("Mark important") }, leadingIcon = { Icon(RiyoIcons.Pin, null) },
                    onClick = { vm.setPinned(n.id, true); done("Marked important") },
                )
            }
            DropdownMenuItem(
                text = { Text("Mark not important") }, leadingIcon = { Icon(RiyoIcons.NotImportant, null) },
                onClick = { vm.notImportant(n.id); done("Got it. Riyo will rank ${PrivacyPresentationPolicy.mask(n.sender ?: n.appName)} lower over time") },
            )
            DropdownMenuItem(
                text = { Text("Move to Space…") }, leadingIcon = { Icon(RiyoIcons.Move, null) },
                onClick = { open = false; moving = true },
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Mute ${n.appName}") }, leadingIcon = { Icon(RiyoIcons.Quiet, null) },
                onClick = { vm.muteApp(n); done("${n.appName} muted. Undo in Settings → Learning") },
            )
            if (n.sender != null) {
                DropdownMenuItem(
                    text = { Text("Prioritize ${PrivacyPresentationPolicy.mask(n.sender.orEmpty())}") }, leadingIcon = { Icon(RiyoIcons.PersonAdd, null) },
                    onClick = { vm.prioritizeSender(n); done("${PrivacyPresentationPolicy.mask(n.sender.orEmpty())} will always be surfaced") },
                )
            }
            HorizontalDivider()
            val resolved = n.state == AttentionState.HANDLED || n.state == AttentionState.DISMISSED
            DropdownMenuItem(
                text = { Text(if (resolved) "Reopen" else "Mark handled") },
                leadingIcon = { Icon(if (resolved) RiyoIcons.Undo else RiyoIcons.Check, null) },
                onClick = { vm.setHandled(n.id, !resolved); done(if (resolved) "Reopened" else "Marked handled. It stays in History") },
            )
            DropdownMenuItem(
                text = { Text("Delete from Riyo") },
                leadingIcon = { Icon(RiyoIcons.Delete, null) },
                onClick = { vm.delete(n.id); done("Deleted from Riyo") },
            )
        }
    }
}

/**
 * One thread in a Space: who or what (a conversation, an event, an app), how many, how important and
 * when. Tap to open it and see its notifications; closed, it shows no message text.
 */
private fun androidx.compose.foundation.lazy.LazyListScope.spaceThread(
    t: SpaceThread,
    expanded: MutableList<String>,
    nav: Nav,
    vm: SpaceDetailViewModel,
    snackbar: SnackbarHostState,
    scope: CoroutineScope,
) {
    item(key = "t-${t.key}") {
        val open = t.key in expanded
        RiyoCard(
            onClick = { if (open) expanded.remove(t.key) else expanded.add(t.key) },
            contentPadding = PaddingValues(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            modifier = Modifier.padding(vertical = 4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(t.packageName, t.appName, 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(t.description, if (t.title != t.appName) t.appName else null).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        com.riyo.app.ui.design.RiyoAttentionBadge(t.level)
                        Text(" · ${latestTime(t.latestAt)}", style = MaterialTheme.typography.labelMedium, color = RiyoTheme.colors.textMuted)
                    }
                    if (t.open > 0) Text("${t.open} need${if (t.open == 1) "s" else ""} attention", style = MaterialTheme.typography.labelMedium, color = RiyoTheme.colors.attention)
                }
                Icon(if (open) RiyoIcons.ChevronUp else RiyoIcons.ChevronDown, if (open) "Close thread" else "Open thread")
            }
        }
    }
    if (t.key in expanded) {
        items(t.items, key = { "ti-${t.key}-${it.id}" }) { n ->
            NotificationRow(n, onClick = { nav.notification(n.id) }, trailing = { RowMenu(n, vm, snackbar, scope) })
        }
    }
}

/** The top of a Space: its icon, what needs attention, and its activity as statistics (never content). */
@Composable
private fun SpaceHero(glyph: com.riyo.app.ui.design.RiyoGlyph, tint: Color, attention: String, needs: Boolean, lines: List<String>) {
    val c = RiyoTheme.colors
    com.riyo.app.ui.design.RiyoSurface {
        Row(verticalAlignment = Alignment.CenterVertically) {
            com.riyo.app.ui.design.RiyoIconTile(glyph, tint, size = 64.dp)
            Spacer(Modifier.width(RiyoSpacing.m))
            Column(Modifier.weight(1f)) {
                Text("Today", style = MaterialTheme.typography.labelMedium, color = c.textMuted)
                com.riyo.app.ui.design.RiyoStatLine(attention, numberColor = if (needs) c.attention else c.teal)
                lines.forEach { com.riyo.app.ui.design.RiyoStatLine(it) }
            }
        }
    }
}
