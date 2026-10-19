package com.riyo.app.ui.dio.dial.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.dial.DialArc
import com.riyo.app.domain.engine.dio.dial.DialBand
import com.riyo.app.domain.engine.dio.dial.DialTone
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.design.HomeSceneHost
import com.riyo.app.ui.design.LocalBottomBarHeight
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIcons
import com.riyo.app.ui.dio.DioRoutes
import com.riyo.app.ui.dio.PrototypeMarker
import com.riyo.app.ui.dio.freeze.CardAction
import com.riyo.app.ui.dio.freeze.DioFreezePage
import com.riyo.app.ui.dio.freeze.DioFreezeShape
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.dio.freeze.DioFreezeTheme
import com.riyo.app.ui.dio.freeze.DioFreezeType
import com.riyo.app.ui.dio.freeze.GlassSurface
import com.riyo.app.ui.dio.freeze.screens.world.DioWorldAnchor
import com.riyo.app.ui.dio.freeze.screens.world.DioWorldRoutes
import com.riyo.app.ui.dio.freeze.screens.world.pushVisibility
import com.riyo.app.ui.screens.StorageNotices

/*
 * DIO TAB (PROTOTYPE ONLY), the DIO LOOK as the owner's mockup (19 Oct 2026): the live scene behind the tab, a header, the
 * mockup hero words, the centre orb ("N Active Situations", how many need your awareness) with floating area bubbles
 * (real areas only), a thin honesty line when Riyo could not see, the Needs Your Awareness card, What's Changing, then the
 * rest of the situations and the quiet doors. The Day Dial is NOT on this page (owner decision, 19 Oct): the DayDial
 * code, the detail screens and the Dial samples gallery are untouched. See DioLookModel for what each thing shows.
 *
 * Honesty: a screen is never calm over fog (the orb hedges "that Riyo could see", a notice says what Riyo could not see,
 * the fog banner appears for an open gap or one of 10 minutes or more); the counts and statusLines come from DialModel.
 */

/** The Dio tab. Same lastLooked behaviour as the world home (marks the user as having left on ON_STOP / dispose). */
@Composable
fun DialHome(nav: Nav) {
    val vm: DialHomeViewModel = viewModel(factory = DialHomeViewModel.Factory)
    val dial by vm.dial.collectAsStateWithLifecycle()
    val visibility = pushVisibility(vm, dial.world)

    val owner = LocalLifecycleOwner.current
    val current by rememberUpdatedState(dial)
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> if (current.loaded) DioWorldAnchor.record(current.world.world?.lastLooked)
                Lifecycle.Event.ON_STOP -> vm.markLeft()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs); vm.markLeft() }
    }
    LaunchedEffect(dial.loaded, dial.world.world?.lastLooked) {
        if (dial.loaded && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) DioWorldAnchor.record(dial.world.world?.lastLooked)
    }

    // The Dio scene (drawn behind everything by the app shell) shows while this screen does: publish the local clock to it.
    // Decorative only; nothing here is encoded in it. Before the data loads the phone's own clock stands in.
    val hour = if (dial.loaded) dial.spec.nowHour else java.time.LocalTime.now().let { it.hour + it.minute / 60f }
    SideEffect { if (HomeSceneHost.dioHour != hour) HomeSceneHost.dioHour = hour }
    DisposableEffect(Unit) { onDispose { HomeSceneHost.dioHour = null } }

    DialHomeContent(ui = dial, visibility = visibility, onNavigate = nav::to, notices = { StorageNotices() }, onScene = true)
}

/**
 * Everything the tab draws, with no ViewModel and no Nav: tests feed it a DialSpec directly. [onScene]: the app shell draws the
 * Dio scene behind this page. At the default font on a normal phone ([fitsOneScreen]) the page is ONE screen with no scrolling,
 * like the mockup; otherwise it scrolls and also shows the rest (on its way, settled) and the fog banners.
 */
@Composable
fun DialHomeContent(
    ui: DialHomeUi,
    visibility: VisibilityState,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
    notices: @Composable () -> Unit = {},
    onScene: Boolean = false,
) {
    val spec = ui.spec
    var showRead by rememberSaveable { mutableStateOf(false) }
    var settledOpen by rememberSaveable { mutableStateOf(false) }
    var needsAll by rememberSaveable { mutableStateOf(false) }
    val fit = fitsOneScreen()

    val items = remember(ui, visibility, settledOpen, needsAll, fit) { HomeItems.build(ui, visibility, settledOpen, needsAll, fit) }
    val extras = remember(ui) { DioLookModel.rowExtras(spec, ui.world.world) }
    val listState = rememberLazyListState()
    val barHeight = LocalBottomBarHeight.current
    val open: (DialArc) -> Unit = { onNavigate(DioWorldRoutes.situation(it.id)) }
    val lastLooked = ui.world.world?.lastLooked
    val gutter = Modifier.padding(horizontal = if (fit) 16.dp else DioFreezeSpace.gutter)

    val body: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().then(if (onScene) Modifier else Modifier.navigationBarsPadding()), state = listState,
            userScrollEnabled = !fit,
            contentPadding = PaddingValues(top = 0.dp, bottom = (if (onScene) barHeight else 0.dp) + (if (fit) 0.dp else DioFreezeSpace.section * 2)),
        ) {
            items(items, key = { it.key }) { item ->
                when (item) {
                    is HomeItem.Header -> Column(gutter) {
                        LookHeader(
                            onCentre = { onNavigate(Routes.CENTRE) }, onSearch = { onNavigate(DioWorldRoutes.SEARCH) },
                            onArchive = { onNavigate(DioWorldRoutes.ARCHIVE) }, onInfo = { showRead = true },
                            menu = listOf(
                                "Areas" to { onNavigate(com.riyo.app.ui.dio.freeze.screens.world.DioAreasRoutes.AREAS) },
                                "Apps" to { onNavigate(DioWorldRoutes.APPS) },
                                "Changes since you last looked" to { onNavigate(DioWorldRoutes.away(lastLooked)) },
                                "Archive" to { onNavigate(DioWorldRoutes.ARCHIVE) },
                                "Search" to { onNavigate(DioWorldRoutes.SEARCH) },
                                "Riyo Centre" to { onNavigate(com.riyo.app.ui.dio.centre.CentreRoutes.HOME) },
                                "Dio settings" to { onNavigate(DioWorldRoutes.SETTINGS) },
                            ),
                            notice = item.chip, onNotice = if (item.tapAccess) ({ onNavigate(Routes.ACCESS) }) else null,
                        )
                        // Beyond signed rev 2.6: a build that ships hides the prototype chip (DialText.SHOW_PROTOTYPE_CHIP).
                        if (DialText.SHOW_PROTOTYPE_CHIP) PrototypeMarker(label = DialText.PROTOTYPE_LABEL)
                    }
                    HomeItem.Notices -> Box(gutter) { notices() }
                    HomeItem.Visibility -> Box(gutter) { VisibilityCard(visibility, onNavigate) }
                    HomeItem.Loading -> Text(DialText.LOADING, style = DioFreezeType.body, color = DioFreezeTheme.colors.inkSoft,
                        modifier = gutter.padding(top = DioFreezeSpace.section).semantics { liveRegion = LiveRegionMode.Polite })
                    is HomeItem.Stage -> LookStage(
                        face = item.face, bubbles = item.bubbles,
                        onOrb = { onNavigate(DioRoutes.SITUATIONS) },
                        onBubble = { onNavigate(DioWorldRoutes.area(it.areaId)) },
                    )
                    HomeItem.FogCard -> Box(gutter) { FogCard { onNavigate(Routes.ACCESS) } }
                    is HomeItem.Awareness -> Column(gutter.then(lookCard(Modifier.fillMaxWidth().padding(top = 0.dp))).padding(if (fit) 6.dp else DioFreezeSpace.gap)) {
                        LookSectionHeader(item.title, item.count, dot = item.count > 0, canExpand = item.canExpand, expanded = item.expanded,
                            onToggle = { if (fit) onNavigate(DioRoutes.SITUATIONS) else needsAll = !needsAll }, inCard = true)
                        item.rows.forEach { DialRow(it, extras[it.id], onClick = { open(it) }, framed = true) }
                    }
                    is HomeItem.Section -> Box(gutter) { SectionHeader(item.title, item.count) }
                    is HomeItem.SettledToggle -> Box(gutter) { SettledToggle(item.count, item.open) { settledOpen = !settledOpen } }
                    is HomeItem.Row -> Box(gutter) { DialRow(item.arc, extras[item.arc.id], onClick = { open(item.arc) }, framed = true) }
                    is HomeItem.Changes -> Box(gutter) {
                        LookChanges(item.changes, ui.world.now, ui.world.zone,
                            onOpen = { onNavigate(DioWorldRoutes.situation(it.situationId)) }, onViewAll = { onNavigate(DioWorldRoutes.CHANGES) })
                    }
                }
            }
        }
    }
    // On the scene the page is transparent (the shell draws the sky, hills and mist behind it); otherwise the freeze canvas.
    if (onScene) Box(modifier.fillMaxSize(), content = body) else DioFreezePage(modifier, body)
    if (showRead) ReadSheet(onDismiss = { showRead = false })
}

/** One screen, no scrolling: the default font, a window at least 340 dp wide and 780 dp tall (a normal phone). */
@Composable
internal fun fitsOneScreen(): Boolean {
    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    return normalFont() && cfg.screenWidthDp >= 340 && cfg.screenHeightDp >= 780
}

/** Riyo's current Visibility headline (paused, no access, disconnected), with the existing screen to fix it. */
@Composable
private fun VisibilityCard(state: VisibilityState, go: (String) -> Unit) {
    val (title, body) = Visibility.headline(state) ?: return
    val c = DioFreezeTheme.colors
    val action = when (state) {
        VisibilityState.NO_ACCESS -> "Turn on notification access" to Routes.ACCESS
        VisibilityState.PAUSED -> "Open privacy settings" to Routes.PRIVACY
        else -> null
    }
    GlassSurface(Modifier.fillMaxWidth().padding(top = DioFreezeSpace.tight), tint = c.coverageContainer) {
        Text(title, style = DioFreezeType.rowTitle, color = c.ink)
        Text(body, style = DioFreezeType.body, color = c.inkSoft)
        if (action != null) CardAction(action.first, { go(action.second) }, c.coverageInk)
    }
}

// ------------------------------------------------------------------------------------------------ the list model

internal sealed interface HomeItem {
    val key: String
    /** The header, with the thin honesty [notice] (tappable to the access screen when [tapAccess]). */
    data class Header(val notice: String?, val tapAccess: Boolean, val chip: DioLookModel.NoticeChip? = null) : HomeItem { override val key = "header" }
    data object Notices : HomeItem { override val key = "notices" }
    data object Visibility : HomeItem { override val key = "visibility" }
    data object Loading : HomeItem { override val key = "loading" }
    /** The hero words, the centre orb and the floating area bubbles. */
    data class Stage(val face: OrbFace, val bubbles: List<AreaBubble>) : HomeItem { override val key = "stage" }
    data object FogCard : HomeItem { override val key = "fog" }
    /** The Needs Your Awareness card: its header and the rows shown (the first 3, or all after "View all"). */
    data class Awareness(val title: String, val count: Int, val rows: List<DialArc>, val canExpand: Boolean, val expanded: Boolean) : HomeItem { override val key = "awareness" }
    data class Section(val id: String, val title: String, val count: Int) : HomeItem { override val key = "section:$id" }
    data class SettledToggle(val count: Int, val open: Boolean) : HomeItem { override val key = "settled-toggle" }
    data class Row(val arc: DialArc) : HomeItem { override val key = "row:${arc.id}" }
    data class Changes(val changes: List<com.riyo.app.domain.engine.dio.world.DioChange>) : HomeItem { override val key = "changes" }
}

internal object HomeItems {
    /**
     * The page, top to bottom. Pure: a function of the spec and what Riyo can see. When Riyo is not observing, a
     * spec with nothing open is NOT read as calm.
     */
    fun build(ui: DialHomeUi, visibility: VisibilityState, settledShown: Boolean, needsAll: Boolean = false, fit: Boolean = false): List<HomeItem> {
        val spec = ui.spec
        val out = ArrayList<HomeItem>()
        // The fog banners (Riyo is blind now; a gap that is open or lasted 10 minutes or more) keep their rule; on the one-screen
        // page they are the tappable honesty line in the header instead of a card.
        val banner = DialText.hasFog(spec) && (ui.bannerGaps.isNotEmpty() || visibility != VisibilityState.OBSERVING)
        val blindBanner = visibility != VisibilityState.OBSERVING
        out += HomeItem.Header(DioLookModel.notice(spec, visibility).takeIf { ui.loaded }, tapAccess = ui.loaded && (blindBanner || banner), chip = DioLookModel.noticeChip(spec, visibility).takeIf { ui.loaded })
        out += HomeItem.Notices
        if (!ui.loaded) { out += HomeItem.Loading; return out }
        out += HomeItem.Stage(DioLookModel.orb(spec, visibility), DioLookModel.bubbles(ui.world.world, ui.world.now))
        val banners = ArrayList<HomeItem>()
        if (!fit) {
            if (blindBanner) banners += HomeItem.Visibility
            if (banner) banners += HomeItem.FogCard
        }
        val knows = DialText.mostlyFog(spec)
        val needs = spec.needsYou
        if (needs.isEmpty()) out += banners
        needs.takeIf { it.isNotEmpty() }?.let { l ->
            val shown = DioLookModel.visibleNeeds(l, needsAll && !fit, null)
            out += HomeItem.Awareness(if (knows) "What Riyo knows" else DioLookCopy.AWARENESS, l.size, shown,
                canExpand = l.size > DioLookCopy.AWARENESS_LIMIT, expanded = shown.size == l.size)
            out += banners
        }
        DioLookModel.changes(ui.world.world).takeIf { it.isNotEmpty() }?.let { out += HomeItem.Changes(it) }
        if (!fit) {
            spec.onItsWay.takeIf { it.isNotEmpty() }?.let { l ->
                out += HomeItem.Section("way", DialText.bandLabel(DialBand.ON_ITS_WAY), l.size)
                l.forEach { out += HomeItem.Row(it) }
            }
            spec.settled.takeIf { it.isNotEmpty() }?.let { l ->
                out += HomeItem.SettledToggle(l.size, settledShown)
                if (settledShown) l.forEach { out += HomeItem.Row(it) }
            }
        }
        return out
    }
}

// ------------------------------------------------------------------------------------------------ pieces

/** The same Riyo tokens the dial itself draws with (DayDial); kept for the dial detail screens. */
@Composable
fun DialTone.color(): Color = com.riyo.app.ui.theme.RiyoTheme.colors.let { com.riyo.app.ui.dio.dial.DialPalette.tone(this, it) }

@Composable
private fun FogCard(onCheck: () -> Unit) {
    val c = DioFreezeTheme.colors
    GlassSurface(Modifier.fillMaxWidth().padding(top = DioFreezeSpace.gap), tint = c.coverageContainer) {
        Text(DialText.FOG_EXPLAIN, style = DioFreezeType.body, color = c.ink)
        CardAction(DialText.FOG_ACTION, onCheck, c.coverageInk)
    }
}

@Composable
private fun SectionHeader(title: String, count: Int) {
    val c = DioFreezeTheme.colors
    Row(Modifier.fillMaxWidth().padding(top = DioFreezeSpace.section, bottom = DioFreezeSpace.hair).semantics(mergeDescendants = true) { heading() }) {
        Text(title.uppercase(), style = DioFreezeType.overline, color = c.inkSoft)
        Spacer(Modifier.width(6.dp))
        Text("$count", style = DioFreezeType.overline, color = c.inkFaint)
    }
}

/** The settled group's door: a pill button with a chevron; collapsed or expanded is shown by the chevron and spoken as state. */
@Composable
private fun SettledToggle(count: Int, open: Boolean, onToggle: () -> Unit) {
    val c = DioFreezeTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(top = DioFreezeSpace.gap).defaultMinSize(minHeight = DioFreezeSpace.touch)
            .then(lookCard(Modifier, shape = DioFreezeShape.pill))
            .clickable(role = Role.Button, onClickLabel = if (open) "Hide the settled situations" else "Show the settled situations", onClick = onToggle)
            .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
            .padding(horizontal = DioFreezeSpace.inset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Settled today · $count", style = DioFreezeType.chip, color = c.inkSoft, modifier = Modifier.weight(1f))
        Icon(if (open) RiyoIcons.ChevronUp else RiyoIcons.ChevronDown, contentDescription = null, tint = c.inkSoft, modifier = Modifier.size(20.dp))
    }
}

/**
 * A situation row, as the mockup: the source app's icon on the left, the title, its status line and a real counts line, the
 * pill chip and the time of its latest moment on the right, a chevron. [extra].title / .detail are the one place a future,
 * approved topic title and detail line would go; today the title is the situation's own and the detail is a counts line.
 * Tap opens the situation. Spoken: DialText.rowDescription. Dense at the default font (the one-screen page).
 */
@Composable
private fun DialRow(arc: DialArc, extra: RowExtra?, onClick: () -> Unit, framed: Boolean = false) {
    val c = DioFreezeTheme.colors
    val large = !normalFont()
    val titleStyle = if (large) DioFreezeType.rowTitle else DioFreezeType.rowTitle.copy(fontSize = 14.sp, lineHeight = 17.sp).dense()
    val lineStyle = if (large) DioFreezeType.body else DioFreezeType.body.copy(fontSize = 12.sp, lineHeight = 14.sp).dense()
    Row(
        (if (framed) lookCard(Modifier.fillMaxWidth().padding(top = if (large) DioFreezeSpace.tight else 3.dp), shape = RoundedCornerShape(16.dp))
        else Modifier.fillMaxWidth().padding(top = DioFreezeSpace.tight))
            .clickable(role = Role.Button, onClickLabel = "Open ${extra?.title ?: arc.title}", onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = DialText.rowDescription(arc, false) + (extra?.detail?.let { " $it." } ?: "") }
            .padding(horizontal = if (large) DioFreezeSpace.gap else 8.dp, vertical = if (large) DioFreezeSpace.gap else 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowLeading(extra?.app, arc.band, if (large) 48.dp else 38.dp)
        Spacer(Modifier.width(if (large) DioFreezeSpace.gap else 8.dp))
        if (large) Column(Modifier.weight(1f)) {
            Text(extra?.title ?: arc.title, style = titleStyle, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(arc.statusLine, style = lineStyle, color = c.inkSoft)
            extra?.detail?.let { Text(it, style = lineStyle, color = c.inkSoft) }
            RowTrailing(arc.band, extra?.time, inline = true)
        } else Column(Modifier.weight(1f)) {
            // The mockup's row: the title with the chip and the time at its right, then one line (the status and the real
            // counts) that spans the whole width and ends with an ellipsis only at its own end, never mid-word.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(extra?.title ?: arc.title, style = titleStyle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(6.dp))
                RowTrailing(arc.band, extra?.time, inline = true, topPad = 0.dp)
            }
            Text(listOfNotNull(arc.statusLine, extra?.detail).joinToString(" · "), style = lineStyle, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(RiyoGlyphs.ChevronRight.vector, contentDescription = null, tint = c.inkSoft, modifier = Modifier.size(if (large) 18.dp else 16.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReadSheet(onDismiss: () -> Unit) {
    val c = DioFreezeTheme.colors
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = DioFreezeSpace.gutter).padding(bottom = DioFreezeSpace.section)) {
            Text(DialText.INFO_TITLE, color = c.ink, modifier = Modifier.semantics { heading() },
                style = DioFreezeType.serifSheetTitle)
            DioLookCopy.HOW_POINTS.forEachIndexed { i, (head, body) ->
                Row(Modifier.padding(top = DioFreezeSpace.gap).semantics(mergeDescendants = true) {}) {
                    Text("${i + 1}", style = DioFreezeType.badge, color = c.energyInk, modifier = Modifier.width(24.dp).padding(top = 3.dp))
                    Column {
                        Text(head, style = DioFreezeType.rowTitle, color = c.ink)
                        Text(body, style = DioFreezeType.body, color = c.inkSoft)
                    }
                }
            }
            CardAction("Done", onDismiss, c.energyInk, Modifier.padding(top = DioFreezeSpace.gap))
        }
    }
}
