package com.riyo.app.ui.people

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.people.PersonNames
import com.riyo.app.domain.rio.CircleNames
import com.riyo.app.domain.rio.RioCircle
import com.riyo.app.domain.rio.RioCircleLayout
import com.riyo.app.ui.Nav
import com.riyo.app.ui.PeopleUi
import com.riyo.app.ui.PeopleViewModel
import com.riyo.app.ui.Routes
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIconButton
import com.riyo.app.ui.design.RiyoPrimaryButton
import com.riyo.app.ui.design.RiyoSecondaryButton
import com.riyo.app.ui.design.RiyoSkeleton
import com.riyo.app.ui.screens.rememberSnackbar
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/*
 * Signed RIO Amendment A (circles): every circles screen around the RIO Circle card (circles phase 0 R4, F-13): RIO-05 (the
 * Circles list), RIO-06 (one circle, its picker, Rename, Move and Delete), RIO-03's Circles part with its "Circles for {name}"
 * sheet, the name sheet, the delete confirmation, the circle results in People search, the more-than-six list on RIO Home and the
 * "Your circles" row (Q9 (a), Master's recorded choice for the build). Every colour here is a role of the app's set
 * (RiyoTheme.colors), which Look 1 sets to the approved Look 1 roles on Look 1 routes; the RIO Circle card itself is
 * RioCirclePicture.kt. Every word is RioCircleWords (or an approved N-03 word). The screens read through the Rio tab's own view
 * model, without its Contacts read; they make no list of anything a screen reader could count, and print no number.
 */

/** Test tags (no words). */
internal const val CIRCLE_NAME_FIELD_TAG = "rio-circle-name"
internal fun circleRowTag(uid: String) = "rio-circle-row-$uid"
internal fun circleChipTag(uid: String) = "rio-circle-chip-$uid"
internal const val CIRCLES_ENTRY_TAG = "rio-circles-entry"
internal const val CIRCLE_MOVE_ROW_TAG = "rio-circle-move"
internal const val CIRCLE_DELETE_ROW_TAG = "rio-circle-delete"

/**
 * Move (the owner's Q-06 a): RIO-06's Move hands the circle to RIO Home, which shows the picture in move mode. In memory only, as
 * [RioPeopleHandOff]; nothing is stored until Done.
 */
internal object RioCircleMove {
    val moving = MutableStateFlow<String?>(null)
}

/**
 * Signed A section 13 q3 ("Yes, by name only"): the circles whose name has a word starting with [query] (the shipped N-01 match,
 * [RioSearch.matches]), A to Z. Only the circle's name is searched: never a member's name, a label or anything else.
 */
internal fun searchCircles(circles: List<RioCircle>, query: String): List<RioCircle> =
    RioCircleLayout.aToZ(circles.filter { RioSearch.matches(it.name, query) })

/** Whether RIO Home shows anything for circles: nothing while nobody is listed and no circle exists (RIO-13). */
internal fun rioHomeShowsCircles(ui: PeopleUi): Boolean = ui.visible.isNotEmpty() || ui.circles.isNotEmpty()

/**
 * RIO Home's circles item (Q8: after the title, before "The year ahead"). People but no circle: RIO-01-NC. One to six circles: the
 * RIO Circle picture. More than six: the plain A to Z list. Nobody listed but circles kept: the "Your circles" row (Q9 (a)). While
 * a move is in hand (RioCircleMove), the picture in move mode.
 */
@Composable
internal fun RioHomeCircles(ui: PeopleUi, vm: PeopleViewModel, nav: Nav, say: (String) -> Unit) {
    val c = RiyoTheme.colors
    var naming by rememberSaveable { mutableStateOf(false) }
    val movingUid by RioCircleMove.moving.collectAsStateWithLifecycle()
    var target by rememberSaveable(movingUid) { mutableStateOf<Int?>(null) }
    val moving = movingUid?.let { u -> ui.circles.firstOrNull { it.uid == u } }?.takeIf { RioCircleLayout.showsPicture(ui.circles) }
    // A hand-off for a circle that is gone, or for a picture that cannot show, ends with nothing saved.
    LaunchedEffect(movingUid, moving, ui.loaded) { if (ui.loaded && movingUid != null && moving == null) RioCircleMove.moving.value = null }
    fun stopMoving() { target = null; RioCircleMove.moving.value = null }
    when {
        moving != null -> RioCircleCard(c.isDark, ui.circles, ui::shownMembers, moving, target,
            onOpen = { circle -> stopMoving(); nav.to(Routes.rioCircle(circle.uid)) },
            onShowList = { },
            onFreePlace = { target = it },
            onCancel = { stopMoving() },
            onDone = {
                val place = target
                if (place == null) stopMoving() else vm.moveCircle(moving, place, onDone = { stopMoving() }, onFailed = { say(RioCircleWords.SAVE_FAILED) })
            })
        ui.visible.isEmpty() -> if (ui.circles.isNotEmpty()) RioCirclesEntry { nav.to(Routes.RIO_CIRCLES) }
        ui.circles.isEmpty() -> RioCircleEmptyCard(c.isDark, onMakeCircle = { naming = true })
        !RioCircleLayout.showsPicture(ui.circles) -> RioCirclesOverflowList(ui) { nav.to(Routes.rioCircle(it)) }
        else -> RioCircleCard(c.isDark, ui.circles, ui::shownMembers, moving = null, target = null,
            onOpen = { circle -> nav.to(Routes.rioCircle(circle.uid)) },
            onShowList = { nav.to(Routes.RIO_CIRCLES) },
            onFreePlace = { }, onCancel = { }, onDone = { })
    }
    if (naming) CircleNameSheet(RioCircleWords.MAKE_A_CIRCLE, "", onDismiss = { naming = false },
        onSave = { name -> vm.makeCircle(name, onDone = { naming = false }, onFailed = { say(RioCircleWords.SAVE_FAILED) }) })
}

/** RIO Home's Back while a circle is being moved acts as Cancel: nothing is saved. */
@Composable
internal fun RioCircleMoveBack() {
    val moving by RioCircleMove.moving.collectAsStateWithLifecycle()
    androidx.activity.compose.BackHandler(enabled = moving != null) { RioCircleMove.moving.value = null }
}

/**
 * Q9 (a), in words (plan R4 section 9; Master's recorded choice for the build, the owner's own answer still open): while nobody
 * is listed and a circle is kept, one plain row in a card with the approved words "Your circles" and a chevron; no emblem, arcs,
 * marks, member names or count. Spoken W-C36; it opens RIO-05.
 */
@Composable
internal fun RioCirclesEntry(onOpen: () -> Unit) {
    val c = RiyoTheme.colors
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surface).testTag(CIRCLES_ENTRY_TAG)
        .clearAndSetSemantics { contentDescription = RioCircleWords.YOUR_CIRCLES_SPOKEN; role = Role.Button; onClick { onOpen(); true } }) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onOpen).padding(horizontal = RiyoSpacing.m, vertical = RiyoSpacing.s),
            verticalAlignment = Alignment.CenterVertically) {
            Text(RioCircleWords.YOUR_CIRCLES, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.textPrimary)
            Icon(RiyoGlyphs.ChevronRight.vector, null, Modifier.size(20.dp), tint = c.textMuted)
        }
    }
}

/**
 * More than six circles on RIO Home (R5's plain `.card list`, not part of the RIO Circle card): the "Your circles" heading, the
 * approved sentence, one row per circle A to Z (its tile, its name, its shown members A to Z, a chevron). A row opens RIO-06.
 */
@Composable
internal fun RioCirclesOverflowList(ui: PeopleUi, onOpen: (String) -> Unit) {
    val c = RiyoTheme.colors
    Column(Modifier.fillMaxWidth()) {
        Text(RioCircleWords.YOUR_CIRCLES, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = c.textPrimary,
            modifier = Modifier.padding(top = RiyoSpacing.xs, bottom = RiyoSpacing.xxs).semantics { heading() })
        Text(RioCircleWords.MORE_THAN_PLACES, style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
            modifier = Modifier.padding(bottom = RiyoSpacing.xs))
        CircleRows(RioCircleLayout.aToZ(ui.circles), ui, onOpen)
    }
}

/** One card of circle rows A to Z, a hairline between rows (R4.3 `.card list`). */
@Composable
private fun CircleRows(circles: List<RioCircle>, ui: PeopleUi, onOpen: (String) -> Unit) {
    val c = RiyoTheme.colors
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surface).border(1.dp, c.divider, RoundedCornerShape(20.dp))) {
        circles.forEachIndexed { i, circle ->
            if (i > 0) Box(Modifier.padding(start = 68.dp, end = RiyoSpacing.m).fillMaxWidth().height(1.dp).background(c.divider))
            val shown = ui.shownMembers(circle).map { it.name }
            CircleRow(circle, RioCircleWords.listRow(circle.name, shown), AnnotatedString(circle.name), shown, tile = true) { onOpen(circle.uid) }
        }
    }
}

/**
 * One circle row (RIO-05, the more-than-six list, the circle results in People search): [tile] R4.3's circle tile, the name in
 * bold main text, the shown members A to Z in second text, a chevron. One item, read [spoken] only; a tap opens RIO-06.
 */
@Composable
private fun CircleRow(circle: RioCircle, spoken: String, name: AnnotatedString, shown: List<String>, tile: Boolean, onOpen: () -> Unit) {
    val c = RiyoTheme.colors
    Box(Modifier.testTag(circleRowTag(circle.uid)).clearAndSetSemantics { contentDescription = spoken; role = Role.Button; onClick { onOpen(); true } }) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onOpen).padding(horizontal = RiyoSpacing.m, vertical = RiyoSpacing.s),
            verticalAlignment = Alignment.CenterVertically) {
            if (tile) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(c.aquaContainer), contentAlignment = Alignment.Center) {
                    CircleStrokeGlyph(CircleGlyphs.CIRCLES, c.primary, Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.textPrimary)
                if (shown.isNotEmpty()) Text(shown.joinToString(RioCircleWords.SEPARATOR), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
            Icon(RiyoGlyphs.ChevronRight.vector, null, Modifier.size(20.dp), tint = c.textMuted)
        }
    }
}

/** A top bar as N-03's: Back (W-C15), the title as a heading, and an optional "+" read [plusSpoken]. */
@Composable
private fun CircleTopBar(title: String, onBack: () -> Unit, plusSpoken: String? = null, onPlus: () -> Unit = {}) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = RiyoSpacing.xxs), verticalAlignment = Alignment.CenterVertically) {
        RiyoIconButton(RiyoGlyphs.Back, RioCircleWords.BACK) { onBack() }
        Text(title, style = MaterialTheme.typography.titleLarge, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = RiyoSpacing.xxs).semantics { heading() })
        if (plusSpoken != null) RiyoIconButton(RiyoGlyphs.Add, plusSpoken) { onPlus() }
    }
}

/** R4.3 `.sec`: a section heading. */
@Composable
private fun CircleSectionHeading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = RiyoTheme.colors.textPrimary,
        modifier = Modifier.padding(start = RiyoSpacing.gutter, end = RiyoSpacing.gutter, top = RiyoSpacing.xl, bottom = RiyoSpacing.xs).semantics { heading() })
}

/** R4.3 `.cap`: a caption line under a list. */
@Composable
private fun CircleCaption(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = RiyoTheme.colors.textSecondary,
        modifier = Modifier.padding(horizontal = RiyoSpacing.gutter, vertical = RiyoSpacing.xs))
}

/**
 * R4.3's `.btn.sec2`, in the app's roles: the soft button ground (as the app's tertiary button: sandContainer, its own words colour),
 * with R4.3's plus where drawn. At least 48 tall.
 */
@Composable
private fun CircleSoftButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, plus: Boolean = false) {
    val c = RiyoTheme.colors
    val ink = if (c.isDark) c.cream else c.brown
    Button(onClick = onClick, modifier = modifier.heightIn(min = 48.dp), shape = CircleShape, elevation = null,
        colors = ButtonDefaults.buttonColors(containerColor = c.sandContainer, contentColor = ink),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = RiyoSpacing.l, vertical = RiyoSpacing.s)) {
        if (plus) { CircleStrokeGlyph(CircleGlyphs.PLUS, ink, Modifier.size(18.dp)); Spacer(Modifier.width(RiyoSpacing.xs)) }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun rememberSay(snackbar: androidx.compose.material3.SnackbarHostState): (String) -> Unit {
    val scope = rememberCoroutineScope()
    return remember(snackbar) { { msg: String -> scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(msg) }; Unit } }
}

// ------------------------------------------------------------------ RIO-05: the Circles list

/**
 * RIO-05, the plain list the picture always offers (R4.3 as drawn, in the app's roles): Back, "Circles", "+" (read "Make a
 * circle"); the notice W-C12; "Your circles" with every circle A to Z and its shown members A to Z; the foot W-C13; "Make a circle".
 */
@Composable
fun RioCirclesScreen(nav: Nav) {
    val vm: PeopleViewModel = viewModel(factory = RiyoViewModels.RioPeople)
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = RiyoTheme.colors
    val snackbar = rememberSnackbar()
    val say = rememberSay(snackbar)
    var naming by rememberSaveable { mutableStateOf(false) }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(Modifier.fillMaxSize().background(c.background)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = top + RiyoSpacing.xxs, bottom = RiyoSpacing.xxl).navigationBarsPadding()) {
            CircleTopBar(RioCircleWords.CIRCLES, onBack = { nav.back() }, plusSpoken = RioCircleWords.MAKE_A_CIRCLE, onPlus = { naming = true })
            if (!ui.loaded) {
                RiyoSkeleton(Modifier.padding(horizontal = RiyoSpacing.gutter), height = 240.dp)
                return@Column
            }
            Row(Modifier.padding(horizontal = RiyoSpacing.m).padding(top = RiyoSpacing.s).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.aquaContainer)
                .padding(horizontal = RiyoSpacing.m, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircleStrokeGlyph(CircleGlyphs.INFO, c.textPrimary, Modifier.size(20.dp))
                Text(RioCircleWords.ONLY_FOR_ORGANISING, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
            }
            if (ui.circles.isNotEmpty()) {
                CircleSectionHeading(RioCircleWords.YOUR_CIRCLES)
                Box(Modifier.padding(horizontal = RiyoSpacing.m)) { CircleRows(RioCircleLayout.aToZ(ui.circles), ui) { nav.to(Routes.rioCircle(it)) } }
                CircleCaption(RioCircleWords.LIST_FOOT)
            }
            CircleSoftButton(RioCircleWords.MAKE_A_CIRCLE, { naming = true }, Modifier.fillMaxWidth().padding(RiyoSpacing.m), plus = true)
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }
    if (naming) CircleNameSheet(RioCircleWords.MAKE_A_CIRCLE, "", onDismiss = { naming = false },
        onSave = { name -> vm.makeCircle(name, onDone = { naming = false }, onFailed = { say(RioCircleWords.SAVE_FAILED) }) })
}

// ------------------------------------------------------------------ RIO-06: one circle

/**
 * RIO-06 (R4.3 as drawn, in the app's roles; no "more" menu): Back and the circle's name; "People in {circle}" with its shown
 * members A to Z (no labels, the owner's Q-18), "Listed A to Z."; "Add or remove people" (not shown while nobody is listed) and
 * "Rename"; Move (or the approved "Not available" line); "Delete circle" with "The people in it stay in Riyo.". It closes back
 * when the circle is deleted, here or elsewhere.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RioCircleScreen(nav: Nav, circleUid: String) {
    val vm: PeopleViewModel = viewModel(factory = RiyoViewModels.RioPeople)
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = RiyoTheme.colors
    val snackbar = rememberSnackbar()
    val say = rememberSay(snackbar)
    var picking by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var left by remember { mutableStateOf(false) }
    fun leave() { if (!left) { left = true; nav.back() } }
    val circle = ui.circles.firstOrNull { it.uid == circleUid }
    LaunchedEffect(ui.loaded, circle == null) { if (ui.loaded && circle == null) leave() }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(Modifier.fillMaxSize().background(c.background)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = top + RiyoSpacing.xxs, bottom = RiyoSpacing.xxl).navigationBarsPadding()) {
            CircleTopBar(circle?.name.orEmpty(), onBack = { leave() })
            if (!ui.loaded || circle == null) {
                RiyoSkeleton(Modifier.padding(horizontal = RiyoSpacing.gutter), height = 240.dp)
                return@Column
            }
            val shown = ui.shownMembers(circle)
            CircleSectionHeading(RioCircleWords.peopleIn(circle.name))
            if (shown.isNotEmpty()) {
                Column(Modifier.padding(horizontal = RiyoSpacing.m).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surface)
                    .border(1.dp, c.divider, RoundedCornerShape(20.dp))) {
                    shown.forEachIndexed { i, p ->
                        if (i > 0) Box(Modifier.padding(start = 68.dp, end = RiyoSpacing.m).fillMaxWidth().height(1.dp).background(c.divider))
                        MemberRow(p) { nav.to(Routes.person(p.id)) }
                    }
                }
                CircleCaption(RioCircleWords.LISTED_A_TO_Z)
            }
            Row(Modifier.padding(horizontal = RiyoSpacing.m).padding(top = RiyoSpacing.s), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (ui.visible.isNotEmpty()) CircleSoftButton(RioCircleWords.ADD_OR_REMOVE, { picking = true })
                CircleSoftButton(RioCircleWords.RENAME, { renaming = true })
            }
            val canMove = RioCircleLayout.canMove(ui.circles)
            Column(Modifier.padding(horizontal = RiyoSpacing.m).padding(top = RiyoSpacing.m).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surface)
                .border(1.dp, c.divider, RoundedCornerShape(20.dp))) {
                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).testTag(CIRCLE_MOVE_ROW_TAG)
                    .clickable(enabled = canMove, role = Role.Button) { RioCircleMove.moving.value = circle.uid; nav.tab(Routes.RIO) }
                    .padding(horizontal = RiyoSpacing.m, vertical = RiyoSpacing.s), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(c.aquaContainer), contentAlignment = Alignment.Center) {
                        Icon(RiyoGlyphs.Move.vector, null, Modifier.size(22.dp), tint = c.primary)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(RioCircleWords.MOVE, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.textPrimary)
                        Text(if (canMove) RioCircleWords.MOVE_LINE else RioCircleWords.NOT_AVAILABLE, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                    if (canMove) Icon(RiyoGlyphs.ChevronRight.vector, null, Modifier.size(20.dp), tint = c.textMuted)
                }
            }
            // R4.3 `.dzone`: the delete row in its own card with the error edge.
            Column(Modifier.padding(horizontal = RiyoSpacing.m).padding(top = RiyoSpacing.xl).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surface)
                .border(1.5.dp, c.error, RoundedCornerShape(20.dp))) {
                Column(Modifier.fillMaxWidth().heightIn(min = 64.dp).testTag(CIRCLE_DELETE_ROW_TAG).clickable(role = Role.Button) { confirmDelete = true }
                    .padding(horizontal = RiyoSpacing.m, vertical = RiyoSpacing.s), verticalArrangement = Arrangement.Center) {
                    Text(RioCircleWords.DELETE_CIRCLE, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.error)
                    Text(RioCircleWords.PEOPLE_STAY, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }
    if (circle == null) return
    if (picking) ModalBottomSheet(onDismissRequest = { picking = false }) {
        TickSheet(RioCircleWords.whoIsIn(circle.name), RioCircleWords.PICKER_LINE,
            ui.visible.map { p -> TickRow(p.name, p.uid in circle.memberUids) { on -> vm.setInCircle(circle, p, on, onFailed = { say(RioCircleWords.SAVE_FAILED) }) } },
            onDone = { picking = false })
    }
    if (renaming) CircleNameSheet(RioCircleWords.renameTitle(circle.name), circle.name, onDismiss = { renaming = false },
        onSave = { name -> vm.renameCircle(circle, name, onDone = { renaming = false }, onFailed = { say(RioCircleWords.SAVE_FAILED) }) })
    // The delete confirmation, in words (plan R4 section 6; the shipped clear dialog's form): the title, the line, Keep and Delete.
    if (confirmDelete) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(RioCircleWords.deleteTitle(circle.name)) },
        text = { Text(RioCircleWords.PEOPLE_STAY) },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                confirmDelete = false
                vm.deleteCircle(circle, onDone = { leave() }, onFailed = { say(RioCircleWords.DELETE_FAILED) })
            }) { Text(RioCircleWords.DELETE) }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmDelete = false }) { Text(RioCircleWords.KEEP) } },
    )
}

/** A member of one circle: their initial, their name (no labels, Q-18), a chevron; read A-004 with no labels ("{name}. Opens {name}'s page."). */
@Composable
private fun MemberRow(p: Person, onOpen: () -> Unit) {
    val c = RiyoTheme.colors
    Box(Modifier.testTag(personRowTag(p.id)).clearAndSetSemantics { contentDescription = personRowSpoken(p.name, emptyList()); role = Role.Button; onClick { onOpen(); true } }) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onOpen).padding(horizontal = RiyoSpacing.m, vertical = RiyoSpacing.s),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(c.surfaceMuted), contentAlignment = Alignment.Center) {
                Text(p.initial, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = c.textPrimary)
            }
            Spacer(Modifier.width(12.dp))
            Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.textPrimary)
            Icon(RiyoGlyphs.ChevronRight.vector, null, Modifier.size(20.dp), tint = c.textMuted)
        }
    }
}

/** One tick row of a picker: the name (a person's or a circle's) and Android's own tick state; no new words. */
private class TickRow(val name: String, val on: Boolean, val onChange: (Boolean) -> Unit)

/** The picker and "Circles for {name}": a title, a line, tick rows A to Z, and Done (W-C04). Nothing is suggested. */
@Composable
private fun TickSheet(title: String, line: String, rows: List<TickRow>, onDone: () -> Unit) {
    val c = RiyoTheme.colors
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = RiyoSpacing.gutter).padding(bottom = 28.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        Text(line, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(top = RiyoSpacing.xxs, bottom = RiyoSpacing.s))
        rows.forEach { r ->
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(value = r.on, role = Role.Checkbox, onValueChange = r.onChange),
                verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = r.on, onCheckedChange = null)
                Spacer(Modifier.width(12.dp))
                Text(r.name, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
            }
        }
        RiyoPrimaryButton(RioCircleWords.DONE, onDone, Modifier.fillMaxWidth().padding(top = RiyoSpacing.m))
    }
}

// ------------------------------------------------------------------ the name sheet (make and rename)

/**
 * The name sheet, in words (plan R4 section 6; Q1: as Add someone's name step): the title, the name field (inside
 * [NoKeyboardLearning], Q-R5), "Up to 40 characters.", the keyboard notice (W-C29, once, Q6), Cancel and Save. A 41st character is
 * cut at a whole character; Save waits for a name. A refused or failed save keeps the sheet and what was typed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CircleNameSheet(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val c = RiyoTheme.colors
    var name by rememberSaveable { mutableStateOf(initial) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = RiyoSpacing.gutter).padding(bottom = 28.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = c.textPrimary, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(RiyoSpacing.s))
            NoKeyboardLearning {
                OutlinedTextField(name, { name = PersonNames.cut(it, CircleNames.MAX) }, Modifier.fillMaxWidth().testTag(CIRCLE_NAME_FIELD_TAG), singleLine = true,
                    label = { Text(RioCircleWords.NAME) })
            }
            Text(RioCircleWords.UP_TO_40, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = RiyoSpacing.xxs))
            Text(RioCircleWords.KEYBOARD, style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(top = RiyoSpacing.xxs))
            Row(Modifier.fillMaxWidth().padding(top = RiyoSpacing.m), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RiyoSecondaryButton(RioCircleWords.CANCEL, onDismiss, Modifier.weight(1f))
                RiyoPrimaryButton(RioCircleWords.SAVE, { onSave(name) }, Modifier.weight(1f), enabled = CircleNames.clean(name) != null)
            }
        }
    }
}

// ------------------------------------------------------------------ RIO-03: the person page's Circles part

/**
 * RIO-03 (R4.3 as drawn, in the app's roles): "Circles", the circles this person is in A to Z as chips (each opens RIO-06, read
 * W-C10), and "+ Add to a circle", which opens "Circles for {name}". It also shows on a hidden person's own page (from the Privacy
 * Center), the one place a hidden member can be taken out (C-Q7). Nothing shows while no circle exists.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun PersonCirclesSection(p: Person, ui: PeopleUi, vm: PeopleViewModel, onOpenCircle: (String) -> Unit, onFailed: () -> Unit) {
    if (ui.circles.isEmpty()) return
    val c = RiyoTheme.colors
    var choosing by remember(p.id) { mutableStateOf(false) }
    val theirs = ui.circlesOf(p)
    Text(RioCircleWords.CIRCLES, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = c.textPrimary,
        modifier = Modifier.padding(bottom = RiyoSpacing.xs).semantics { heading() })
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surface).padding(horizontal = RiyoSpacing.m, vertical = RiyoSpacing.xs)) {
        if (theirs.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            theirs.forEach { circle -> CircleChip(circle) { onOpenCircle(circle.uid) } }
        }
        Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { choosing = true }, contentAlignment = Alignment.CenterStart) {
            Text(RioCircleWords.ADD_TO_A_CIRCLE, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = if (c.isDark) c.aqua else c.primary)
        }
    }
    if (choosing) ModalBottomSheet(onDismissRequest = { choosing = false }) {
        TickSheet(RioCircleWords.circlesFor(p.name), RioCircleWords.circlesForLine(p.name),
            RioCircleLayout.aToZ(ui.circles).map { circle -> TickRow(circle.name, p.uid in circle.memberUids) { on -> vm.setInCircle(circle, p, on, onFailed) } },
            onDone = { choosing = false })
    }
}

/** A circle on a person's page: R4.3's chip (36 drawn, in a 48 tap area), the circle's name; read W-C10, it opens RIO-06. */
@Composable
private fun CircleChip(circle: RioCircle, onOpen: () -> Unit) {
    val c = RiyoTheme.colors
    Box(Modifier.testTag(circleChipTag(circle.uid))
        .clearAndSetSemantics { contentDescription = RioCircleWords.opens(circle.name); role = Role.Button; onClick { onOpen(); true } }) {
        Box(Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).clickable(onClick = onOpen), contentAlignment = Alignment.Center) {
            Row(Modifier.heightIn(min = 36.dp).clip(CircleShape).background(c.surfaceMuted).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CircleStrokeGlyph(CircleGlyphs.CIRCLES, c.textPrimary, Modifier.size(16.dp))
                Text(circle.name, style = MaterialTheme.typography.labelMedium, color = c.textPrimary, maxLines = 1, softWrap = false)
            }
        }
    }
}

// ------------------------------------------------------------------ People search: the circle results (the third undrawn piece)

/**
 * Plan R4 section 1.1 item 5 (R2, M-5), in words: after the last people letter group (or straight under the results line), the
 * heading "Circles", drawn and announced as N-01's letter headings, then one card with a row per matching circle A to Z: the
 * name in bold main text with the matched part bold and underlined, its shown members A to Z in second text with no marking, a
 * chevron. No person mark, initial, count or "+". Each row is one item, read W-C35 (or W-C10 when nobody is shown).
 */
@Composable
internal fun CircleSearchResults(hits: List<RioCircle>, query: String, membersOf: (RioCircle) -> List<Person>, onOpen: (String) -> Unit) {
    val c = RiyoTheme.colors
    Text(RioCircleWords.CIRCLES, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, color = c.textSecondary, letterSpacing = 1.sp,
        modifier = Modifier.padding(start = RiyoSpacing.gutter, end = RiyoSpacing.gutter, top = RiyoSpacing.m, bottom = RiyoSpacing.xxs).semantics { heading() })
    Column(Modifier.padding(horizontal = RiyoSpacing.gutter).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surface)) {
        hits.forEachIndexed { i, circle ->
            if (i > 0) Box(Modifier.padding(start = RiyoSpacing.m, end = RiyoSpacing.m).fillMaxWidth().height(1.dp).background(c.divider))
            val shown = membersOf(circle).map { it.name }
            CircleRow(circle, RioCircleWords.searchRow(circle.name, shown), RioSearch.marked(circle.name, query), shown, tile = false) { onOpen(circle.uid) }
        }
    }
}
