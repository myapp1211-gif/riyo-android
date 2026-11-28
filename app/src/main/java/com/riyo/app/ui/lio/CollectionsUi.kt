package com.riyo.app.ui.lio

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riyo.app.ui.design.riyoDialogEdge
import androidx.compose.ui.zIndex
import com.riyo.app.domain.lio.LioCollection
import com.riyo.app.domain.lio.LioCollections
import com.riyo.app.ui.LioCentreUi
import com.riyo.app.ui.LioViewModel

/**
 * Collections (LIO-08 to LIO-13), inside the Lio screen after the Experience Book (OD-01): your collections in your order, by
 * name only (no count, no search, nothing filled in by Riyo: PC-Q1, PC-Q2, PC-Q6). A long press lifts one to drag it; screen
 * readers get "Move up" / "Move down". "Kept until you delete it." sits under the list (OD-12).
 */
@Composable
internal fun CollectionsSection(centre: LioCentreUi, vm: LioViewModel, onOpen: (Long) -> Unit) {
    val l = lioLook()
    val w = LioCentreWords
    var naming by remember { mutableStateOf(false) }
    val byId = centre.collections.associateBy { it.id }
    var order by remember(centre.collections.map { it.id }) { mutableStateOf(centre.collections.map { it.id }) }
    var dragging by remember { mutableStateOf<Long?>(null) }
    var dy by remember { mutableFloatStateOf(0f) }
    val heights = remember { mutableStateMapOf<Long, Int>() }

    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LioSectionTitle(w.COLLECTIONS)
        if (order.isNotEmpty()) {
            LioCard {
                order.forEachIndexed { i, id ->
                    val col = byId[id] ?: return@forEachIndexed
                    if (i > 0) LioDivider()
                    val lifted = dragging == id
                    val actions = buildList {
                        if (i > 0) add(CustomAccessibilityAction(w.MOVE_UP) { vm.reorderCollections(LioCollections.move(order, id, -1)); true })
                        if (i < order.lastIndex) add(CustomAccessibilityAction(w.MOVE_DOWN) { vm.reorderCollections(LioCollections.move(order, id, +1)); true })
                    }
                    Box(Modifier.zIndex(if (lifted) 1f else 0f).graphicsLayer { translationY = if (lifted) dy else 0f }
                        .onSizeChanged { heights[id] = it.height }
                        .then(if (lifted) Modifier.border(2.dp, l.accent, RoundedCornerShape(16.dp)) else Modifier)
                        .pointerInput(id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { dragging = id; dy = 0f },
                                onDragEnd = { dragging = null; dy = 0f; vm.reorderCollections(order) },
                                onDragCancel = { dragging = null; dy = 0f; vm.reorderCollections(order) },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dy += amount.y
                                    val h = (heights[id] ?: 1).toFloat()
                                    val at = order.indexOf(id)
                                    if (dy > h / 2 && at < order.lastIndex) { order = LioCollections.move(order, id, +1); dy -= h }
                                    else if (dy < -h / 2 && at > 0) { order = LioCollections.move(order, id, -1); dy += h }
                                })
                        }
                        .clickable { onOpen(id) }
                        .clearAndSetSemantics {
                            contentDescription = col.name + w.COLLECTION_SUFFIX; role = Role.Button
                            onClick { onOpen(id); true }; customActions = actions
                        }) {
                        LioRowContent(col.name, leading = { LioWell(LioIcons.Folder) },
                            trailing = { LioIcon(if (dragging != null) LioIcons.Grip else LioIcons.Chevron, l.text2, if (dragging != null) 20.dp else 18.dp) })
                    }
                }
            }
            Text(w.KEPT, color = l.text2, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(start = 2.dp))
        }
        LioOutlinePill(w.NEW_COLLECTION, l.link, onClick = { naming = true }, glyph = LioIcons.Plus)
    }
    if (naming) CollectionNameDialog(w.NEW_COLLECTION, "", onDismiss = { naming = false }) { name -> naming = false; vm.createCollection(name) }
}

/**
 * New collection and Rename (LIO-09, LIO-10): the field "Name" with the W-N15 warning under it, Save / Cancel (W-N26). Save is
 * unavailable while the name is blank; the field stops at 60 characters with no counter (OD-13).
 */
@Composable
internal fun CollectionNameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val l = lioLook()
    val w = LioCentreWords
    var text by remember { mutableStateOf(LioCollections.capName(initial)) }
    val ok = LioCollections.cleanName(text) != null
    // Look 2 (plan R5 C-28; builder condition C-4): only the title changes, to 17 / 800; the 13 sp label, the field and the 14 sp
    // warning stay. The frame is E-24's 20 dp card with its edge.
    AlertDialog(onDismissRequest = onDismiss, containerColor = l.card, shape = com.riyo.app.ui.design.RiyoDialogShape,
        modifier = Modifier.riyoDialogEdge(),
        title = { Text(title, color = l.ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column {
                Text(w.NAME, color = l.ink, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(text, { text = LioCollections.capName(it) }, singleLine = true, shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = l.fillTop, unfocusedBorderColor = l.outline, focusedTextColor = l.text,
                        unfocusedTextColor = l.text, cursorColor = l.fillTop),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = w.NAME })
                Spacer(Modifier.height(10.dp))
                Text(w.NAME_WARNING, color = l.text2, fontSize = 14.sp, lineHeight = 20.sp)
            }
        },
        confirmButton = { LioFilledButton(w.SAVE, enabled = ok) { if (ok) onSave(text) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(w.CANCEL, color = l.link, fontWeight = FontWeight.ExtraBold) } })
}

/** Delete a collection (LIO-12, W-N16 variant b, W-N24): the collection only; its Moments stay. */
@Composable
internal fun DeleteCollectionDialog(onDismiss: () -> Unit, onDelete: () -> Unit) {
    val l = lioLook()
    val w = LioCentreWords
    // Look 2 (plan R5 C-28; builder condition C-4): the title 17 / 800; the 14.5 sp body stays.
    AlertDialog(onDismissRequest = onDismiss, containerColor = l.card, shape = com.riyo.app.ui.design.RiyoDialogShape,
        modifier = Modifier.riyoDialogEdge(),
        title = { Text(w.DELETE_COLLECTION_TITLE, color = l.ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold) },
        text = { Text(w.DELETE_COLLECTION_BODY, color = l.text2, fontSize = 14.5.sp, lineHeight = 21.sp) },
        confirmButton = { TextButton(onClick = onDelete) { Text(w.DELETE, color = l.danger, fontWeight = FontWeight.ExtraBold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(w.CANCEL, color = l.link, fontWeight = FontWeight.ExtraBold) } })
}

/**
 * Add to collection (LIO-13, PC-Q1c): your collections in your order; tapping one adds the Moment(s) and closes the list. A
 * collection every chosen Moment is already in is ticked and can't be chosen; "New collection" makes one and adds to it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddToCollectionSheet(collections: List<LioCollection>, already: (LioCollection) -> Boolean, onDismiss: () -> Unit,
                                  onPick: (LioCollection) -> Unit, onNew: () -> Unit) {
    val l = lioLook()
    val w = LioCentreWords
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = l.page) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 26.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(w.ADD_TO_COLLECTION, color = l.ink, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(start = 4.dp).semanticsHeading())
            LioCard {
                collections.forEachIndexed { i, col ->
                    if (i > 0) LioDivider()
                    val inIt = already(col)
                    LioRowContent(col.name, titleColor = if (inIt) l.text2 else null, leading = { LioWell(LioIcons.Folder) },
                        trailing = if (inIt) ({ LioIcon(LioIcons.Check, l.icon, 20.dp) }) else null,
                        modifier = Modifier.clickable(enabled = !inIt) { onPick(col) }.clearAndSetSemantics {
                            contentDescription = col.name + if (inIt) w.ALREADY_IN else ""
                            role = Role.Button
                            if (inIt) disabled() else onClick { onPick(col); true }
                        })
                }
                if (collections.isNotEmpty()) LioDivider()
                LioRowContent(w.NEW_COLLECTION, leading = { LioWell(LioIcons.Plus) }, modifier = Modifier.clickable(role = Role.Button, onClick = onNew))
            }
        }
    }
}
