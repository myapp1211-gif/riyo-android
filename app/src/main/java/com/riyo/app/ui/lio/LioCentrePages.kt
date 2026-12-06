package com.riyo.app.ui.lio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.lio.ExperienceBook
import com.riyo.app.domain.lio.LioCollections
import com.riyo.app.domain.lio.LioMemory
import com.riyo.app.ui.LioCentreUi
import com.riyo.app.ui.LioViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.screens.rememberSnackbar
import com.riyo.app.ui.theme.RiyoSpacing
import kotlinx.coroutines.launch

/*
 * Signed Lio Stage 1A R7: the three inner pages (G3 LIO-03, LIO-07, LIO-11, LIO-14, LIO-18). Each is its own route. With Look 2
 * (the owner's Look 2 approval line, sha256 8d37eb6d80e8f776..., which replaces the G3 answer on inner-page bars, LY-02) the bar
 * shows on them with Lio selected. Each opens the same Moment sheet as the Lio screen.
 */

/** An inner page's top bar: Back, the page's title (a level-1 heading), and an optional menu. */
@Composable
private fun LioTopBar(title: String, onBack: () -> Unit, menu: (@Composable () -> Unit)? = null) {
    val l = lioLook()
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        LioIconButton(LioIcons.Back, "Back", l.text, onBack)
        Spacer(Modifier.width(4.dp))
        Text(title, color = l.ink, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.1).sp, // Look 2 C-11 (L-07)
            modifier = Modifier.weight(1f).semanticsHeading())
        menu?.invoke()
    }
}

/** The page frame: Lio's page colour, the top bar, a list, the "Forgotten" / "Undo" snackbar and the Moment sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LioInnerPage(nav: Nav, vm: LioViewModel, centre: LioCentreUi, title: String, from: SheetFrom, open: LioMemory?, onCloseSheet: () -> Unit,
                         menu: (@Composable () -> Unit)? = null, content: LazyListScope.() -> Unit) {
    val l = lioLook()
    val ui by vm.ui.collectAsStateWithLifecycle()
    val snackbar = rememberSnackbar()
    val scope = rememberCoroutineScope()
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var addFor by remember { mutableStateOf<List<String>?>(null) }
    var newFor by remember { mutableStateOf<List<String>?>(null) }
    Box(Modifier.fillMaxSize().background(l.page)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = com.riyo.app.ui.theme.RiyoDomainLook.gutter, end = com.riyo.app.ui.theme.RiyoDomainLook.gutter,
            top = top + 4.dp, bottom = RiyoSpacing.xxl), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "top") { LioTopBar(title, nav::back, menu) }
            content()
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }
    open?.let { m ->
        ModalBottomSheet(onDismissRequest = onCloseSheet, containerColor = l.page) {
            MemorySheet(m, ui.labels, vm, from, centre, onClose = onCloseSheet,
                onOpenCollection = { id -> onCloseSheet(); if ((from as? SheetFrom.Collection)?.id != id) nav.to(com.riyo.app.ui.Routes.lioCollection(id)) },
                onAddToCollection = { addFor = listOf(m.uid) },
                onNeedMicrophone = { onCloseSheet(); nav.to(com.riyo.app.ui.Routes.ACCESS) }) {
                onCloseSheet()
                vm.forget(m) { undo ->
                    scope.launch {
                        snackbar.currentSnackbarData?.dismiss()
                        if (snackbar.showSnackbar("Forgotten", actionLabel = "Undo", withDismissAction = true) == SnackbarResult.ActionPerformed) undo()
                    }
                }
            }
        }
    }
    addFor?.let { uids ->
        AddToCollectionSheet(centre.collections, already = { col -> uids.all { it in centre.members[col.id].orEmpty() } }, onDismiss = { addFor = null },
            onPick = { col -> vm.addToCollection(col.id, uids); addFor = null }, onNew = { newFor = uids; addFor = null })
    }
    newFor?.let { uids ->
        CollectionNameDialog(LioCentreWords.NEW_COLLECTION, "", onDismiss = { newFor = null }) { name -> vm.createCollection(name, uids); newFor = null }
    }
}

/**
 * One collection (LIO-11, LIO-14, LIO-18): its name, its Moments oldest first (PC-Q6b), no count, no month headings, no search;
 * an empty one shows its name only (PC-Q6d). The menu holds Rename and Delete (OD-14). Opening a Moment offers "Remove from this
 * collection", which acts at once (OD-10).
 */
@Composable
fun LioCollectionPage(nav: Nav, id: Long) {
    val vm: LioViewModel = viewModel(factory = RiyoViewModels.Factory)
    val ui by vm.ui.collectAsStateWithLifecycle()
    val centre by vm.centre.collectAsStateWithLifecycle()
    val l = lioLook()
    val w = LioCentreWords
    var open by remember { mutableStateOf<Long?>(null) }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    if (!centre.loaded || !ui.loaded) return
    val col = centre.collections.firstOrNull { it.id == id } ?: return
    val moments = LioCollections.moments(ui.memories, centre.members[id].orEmpty())
    LioInnerPage(nav, vm, centre, col.name, SheetFrom.Collection(id), moments.firstOrNull { it.id == open }, { open = null }, menu = {
        Box {
            LioIconButton(LioIcons.More, w.MORE_OPTIONS, l.text, { menu = true })
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(w.RENAME) }, leadingIcon = { LioIcon(LioIcons.Pencil, l.icon, 20.dp) }, onClick = { menu = false; renaming = true })
                DropdownMenuItem(text = { Text(w.DELETE, color = l.danger) }, leadingIcon = { LioIcon(LioIcons.Trash, l.danger, 20.dp) }, onClick = { menu = false; deleting = true })
            }
        }
    }) {
        if (moments.isNotEmpty()) item(key = "moments") {
            LioCard {
                moments.forEachIndexed { i, m ->
                    if (i > 0) LioDivider()
                    EntryRow(m, m.uid in centre.stars, centre.fallback) { open = m.id }
                }
            }
        }
    }
    if (renaming) CollectionNameDialog(w.RENAME, col.name, onDismiss = { renaming = false }) { name -> renaming = false; vm.renameCollection(id, name) }
    if (deleting) DeleteCollectionDialog(onDismiss = { deleting = false }) { deleting = false; vm.deleteCollection(id); nav.back() }
}

/**
 * Left out of earlier books (LIO-07, K-2, C-10): marks made under another period or Start month, which no book shown now uses.
 * Delete only; Delete removes the mark, never the Moment, and acts at once (OD-10). "Kept until you delete it." (OD-12).
 */
@Composable
fun LioLeftOutPage(nav: Nav) {
    val vm: LioViewModel = viewModel(factory = RiyoViewModels.Factory)
    val ui by vm.ui.collectAsStateWithLifecycle()
    val centre by vm.centre.collectAsStateWithLifecycle()
    val l = lioLook()
    val w = LioCentreWords
    if (!centre.loaded || !ui.loaded) return
    val today = remember { java.time.LocalDate.now() }
    val current = ExperienceBook.current(today, centre.cadence, centre.startMonth, centre.nineMonthAnchorYear)
    val byUid = ui.memories.associateBy { it.uid }
    val rows = ExperienceBook.dormant(centre.leftOut, current).mapNotNull { (key, uid) ->
        val m = byUid[uid] ?: return@mapNotNull null
        val p = ExperienceBook.parseKey(key) ?: return@mapNotNull null
        Triple(key, m, p)
    }.sortedWith(compareBy({ it.third.start }, { it.second.start }))
    LioInnerPage(nav, vm, centre, w.LEFT_OUT_EARLIER, SheetFrom.Moments, null, {}) {
        item(key = "kept") { Text(w.KEPT, color = l.text2, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(start = 2.dp)) }
        if (rows.isNotEmpty()) item(key = "marks") {
            LioCard {
                rows.forEachIndexed { i, (key, m, p) ->
                    if (i > 0) LioDivider()
                    val dates = ExperienceBook.dates(p)
                    LioRowContent(m.heading, sub = dates, leading = { LioWell(LioIcons.CircleMinus, outlined = true) }, trailing = {
                        LioOutlinePill(w.DELETE, l.danger, small = true, onClick = { vm.deleteLeftOut(key, m.uid) },
                            modifier = Modifier.clearAndSetSemantics {
                                contentDescription = "${w.DELETE_MARK_ON}${m.heading}, $dates"; role = Role.Button; onClick { vm.deleteLeftOut(key, m.uid); true }
                            })
                    })
                }
            }
        }
    }
}

/**
 * A finished period, opened (LIO-03): its dates as the title and its Moments by month, oldest first. It reads the Moments as
 * they are now; nothing here is a copy (preserved books are out of Stage 1A). "Leave out of this book" is offered for it.
 */
@Composable
fun LioPeriodPage(nav: Nav, key: String) {
    val vm: LioViewModel = viewModel(factory = RiyoViewModels.Factory)
    val ui by vm.ui.collectAsStateWithLifecycle()
    val centre by vm.centre.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<Long?>(null) }
    val period = ExperienceBook.parseKey(key) ?: return
    if (!centre.loaded || !ui.loaded) return
    val entries = ExperienceBook.entries(ui.memories, period, centre.fallback)
    val leftOut = centre.leftOut.filter { it.first == key }.map { it.second }.toSet()
    LioInnerPage(nav, vm, centre, ExperienceBook.dates(period), SheetFrom.Book(key), entries.firstOrNull { it.id == open }, { open = null }) {
        item(key = "entries") {
            androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BookEntries(entries, centre.fallback, centre.stars, leftOut, onOpen = { m -> open = m.id }, onBringBack = { m -> vm.bringBack(key, m.uid) })
            }
        }
    }
}
