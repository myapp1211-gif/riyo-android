package com.riyo.app.ui.dio.dial.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.dial.DialArc
import com.riyo.app.domain.engine.dio.dial.DialBand
import com.riyo.app.domain.engine.dio.dial.DialSpec
import com.riyo.app.domain.engine.dio.dial.DialTone
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIcons
import com.riyo.app.ui.dio.DioIcons
import com.riyo.app.ui.dio.PrototypeMarker
import com.riyo.app.ui.dio.dial.DayDial
import com.riyo.app.ui.dio.dial.DialRoutes
import com.riyo.app.ui.dio.freeze.CardAction
import com.riyo.app.ui.dio.freeze.DioAreaHue
import com.riyo.app.ui.dio.freeze.DioFreezePage
import com.riyo.app.ui.dio.freeze.DioFreezeShape
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.dio.freeze.DioFreezeTheme
import com.riyo.app.ui.dio.freeze.DioFreezeType
import com.riyo.app.ui.dio.freeze.GlassSurface
import com.riyo.app.ui.dio.freeze.screens.world.DioWorldAnchor
import com.riyo.app.ui.dio.freeze.screens.world.DioWorldRoutes
import com.riyo.app.ui.dio.freeze.screens.world.EntryPill
import com.riyo.app.ui.dio.freeze.screens.world.pushVisibility
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.ui.screens.StorageNotices

/*
 * DIO DAY DIAL HOME (PROTOTYPE ONLY; owner request 16-17 Oct 2026). The Dio tab: a small header, the hero sentence from the
 * spec, the DayDial, a one-line legend, then the needs-you situations as real list rows linked to the dial. The list is the
 * accessible surface (the dial is one described node). Selection is plain screen state: a row tap selects it (and expands
 * one honest detail line), an arc tap selects its row. Beneath the list: quiet doors to the existing screens.
 *
 * Honesty: fog is never quiet (hatch legend + "Check notification access"; the "Nothing is open." state needs NO fog and
 * Riyo observing); the headline, counts and statusLines come from DialModel, never from this file.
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

    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    DialHomeContent(
        ui = dial, visibility = visibility, selectedId = selectedId, onSelect = { selectedId = it },
        onNavigate = nav::to, notices = { StorageNotices() },
    )
}

/** Everything the home draws, with no ViewModel and no Nav: tests feed it a DialSpec directly. */
@Composable
fun DialHomeContent(
    ui: DialHomeUi,
    visibility: VisibilityState,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
    notices: @Composable () -> Unit = {},
) {
    val spec = ui.spec
    var showRead by rememberSaveable { mutableStateOf(false) }
    var settledOpen by rememberSaveable { mutableStateOf(false) }
    val selected = spec.arcs.firstOrNull { it.id == selectedId }
    val settledShown = settledOpen || selected?.band == DialBand.SETTLED

    val items = remember(ui, visibility, settledShown) { HomeItems.build(ui, visibility, settledShown) }
    val listState = rememberLazyListState()
    // An arc tapped on the dial brings its row into view when it is off screen: the row lands second from the top
    // (its section header or the row before it stays above it). A plain index scroll, no negative offsets.
    LaunchedEffect(selected?.id, items.size) {
        val id = selected?.id ?: return@LaunchedEffect
        val index = items.indexOfFirst { it.key == "row:$id" }
        if (index >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
            listState.animateScrollToItem((index - 1).coerceAtLeast(0))
        }
    }

    DioFreezePage(modifier) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), state = listState,
            contentPadding = PaddingValues(start = DioFreezeSpace.gutter, end = DioFreezeSpace.gutter, bottom = DioFreezeSpace.section * 2),
        ) {
            items(items, key = { it.key }) { item ->
                when (item) {
                    HomeItem.Header -> Header(spec, ui.world.zone, ui.loaded, onInfo = { showRead = true }, onRiyo = { onNavigate(Routes.CENTRE) })
                    HomeItem.Notices -> notices()
                    HomeItem.Visibility -> VisibilityCard(visibility, onNavigate)
                    HomeItem.Loading -> Text(DialText.LOADING, style = DioFreezeType.body, color = DioFreezeTheme.colors.inkSoft,
                        modifier = Modifier.padding(top = DioFreezeSpace.section).semantics { liveRegion = LiveRegionMode.Polite })
                    is HomeItem.Hero -> Hero(item.headline, item.subline)
                    HomeItem.Dial -> DayDial(
                        spec = spec, selectedId = selected?.id, onSelect = onSelect, contentDescription = DialText.describe(spec),
                        modifier = Modifier.fillMaxWidth().padding(top = DioFreezeSpace.gap),
                    )
                    is HomeItem.Legend -> Legend(item.fog)
                    HomeItem.FogCard -> FogCard { onNavigate(Routes.ACCESS) }
                    is HomeItem.Section -> SectionHeader(item.title, item.count)
                    is HomeItem.SettledToggle -> SettledToggle(item.count, item.open) { settledOpen = !settledOpen }
                    is HomeItem.Row -> DialRow(
                        arc = item.arc, selected = item.arc.id == selected?.id,
                        onClick = { onSelect(if (item.arc.id == selected?.id) null else item.arc.id) },
                        onOpen = { onNavigate(DialRoutes.situation(item.arc.id)) },
                    )
                    HomeItem.Entries -> Entries(ui, onNavigate)
                }
            }
        }
    }
    if (showRead) ReadSheet(onDismiss = { showRead = false })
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
    data object Header : HomeItem { override val key = "header" }
    data object Notices : HomeItem { override val key = "notices" }
    data object Visibility : HomeItem { override val key = "visibility" }
    data object Loading : HomeItem { override val key = "loading" }
    data class Hero(val headline: String, val subline: String) : HomeItem { override val key = "hero" }
    data object Dial : HomeItem { override val key = "dial" }
    data class Legend(val fog: Boolean) : HomeItem { override val key = "legend" }
    data object FogCard : HomeItem { override val key = "fog" }
    data class Section(val id: String, val title: String, val count: Int) : HomeItem { override val key = "section:$id" }
    data class SettledToggle(val count: Int, val open: Boolean) : HomeItem { override val key = "settled-toggle" }
    data class Row(val arc: DialArc) : HomeItem { override val key = "row:${arc.id}" }
    data object Entries : HomeItem { override val key = "entries" }
}

internal object HomeItems {
    /**
     * The page, top to bottom. Pure: a function of the spec and what Riyo can see. When Riyo is not observing, a
     * spec with nothing open is NOT read as calm.
     */
    fun build(ui: DialHomeUi, visibility: VisibilityState, settledShown: Boolean): List<HomeItem> {
        val spec = ui.spec
        val out = ArrayList<HomeItem>()
        out += HomeItem.Header
        out += HomeItem.Notices
        if (!ui.loaded) { out += HomeItem.Loading; return out }
        val calmWrongly = !visibility.allClearAllowed && DialText.isEmptyAndObserved(spec)
        out += if (calmWrongly) HomeItem.Hero(DialText.FOG_HEADLINE, "") else HomeItem.Hero(DialText.headline(spec), DialText.subline(spec))
        out += HomeItem.Dial
        out += HomeItem.Legend(fog = DialText.hasFog(spec))
        // Banners (Riyo is blind now; a gap that is open or lasted 10 minutes or more) sit BELOW the dial and the first
        // group, so a large font never pushes the dial off the first screen. Short gaps are fog only: the legend above.
        val banners = ArrayList<HomeItem>()
        if (visibility != VisibilityState.OBSERVING) banners += HomeItem.Visibility
        if (DialText.hasFog(spec) && (ui.bannerGaps.isNotEmpty() || visibility != VisibilityState.OBSERVING)) banners += HomeItem.FogCard
        val knows = DialText.mostlyFog(spec)
        val needs = spec.needsYou
        if (needs.isEmpty()) out += banners
        needs.takeIf { it.isNotEmpty() }?.let { l ->
            out += HomeItem.Section("need", if (knows) "What Riyo knows" else DialText.bandLabel(DialBand.NEEDS_YOU), l.size)
            l.forEach { out += HomeItem.Row(it) }
            out += banners
        }
        spec.onItsWay.takeIf { it.isNotEmpty() }?.let { l ->
            out += HomeItem.Section("way", DialText.bandLabel(DialBand.ON_ITS_WAY), l.size)
            l.forEach { out += HomeItem.Row(it) }
        }
        spec.settled.takeIf { it.isNotEmpty() }?.let { l ->
            out += HomeItem.SettledToggle(l.size, settledShown)
            if (settledShown) l.forEach { out += HomeItem.Row(it) }
        }
        out += HomeItem.Entries
        return out
    }
}

// ------------------------------------------------------------------------------------------------ pieces

/** The same Riyo tokens the dial itself draws with (DayDial), so a row's bar always matches its arc. */
@Composable
fun DialTone.color(): Color = com.riyo.app.ui.theme.RiyoTheme.colors.let { com.riyo.app.ui.dio.dial.DialPalette.tone(this, it) }

private val Serif = FontFamily.Serif

@Composable
private fun Header(spec: DialSpec, zone: java.time.ZoneId, loaded: Boolean, onInfo: () -> Unit, onRiyo: () -> Unit) {
    val c = DioFreezeTheme.colors
    Column(Modifier.fillMaxWidth().padding(top = DioFreezeSpace.gap)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text("Dio", style = DioFreezeType.title, color = c.ink, modifier = Modifier.semantics { heading() })
                if (loaded) {
                    Spacer(Modifier.width(DioFreezeSpace.gap))
                    Text(DialText.dayAndTime(spec, zone), style = DioFreezeType.meta, color = c.inkFaint)
                }
            }
            Text(
                DialText.INFO_LABEL, style = DioFreezeType.chip, color = c.energyInk, maxLines = 1,
                modifier = Modifier.defaultMinSize(minHeight = DioFreezeSpace.touch).clip(DioFreezeShape.pill)
                    .clickable(role = Role.Button, onClickLabel = "Open the guide to reading the dial", onClick = onInfo)
                    .padding(horizontal = DioFreezeSpace.gap, vertical = 14.dp),
            )
            // The same Riyo glyph every tab header carries: one tap to the Riyo Centre.
            com.riyo.app.ui.screens.RiyoGlyphButton(false, onRiyo)
        }
        // Beyond signed rev 2.6 (the dial, "needs you"): the same small marker the freeze surfaces carry.
        PrototypeMarker(label = DialText.PROTOTYPE_LABEL)
    }
}

@Composable
private fun Hero(headline: String, subline: String) {
    val c = DioFreezeTheme.colors
    Column(Modifier.fillMaxWidth().padding(top = DioFreezeSpace.section).semantics(mergeDescendants = true) { heading() }) {
        if (headline.isNotBlank()) Text(
            headline, color = c.ink,
            style = DioFreezeType.display.copy(fontFamily = Serif, fontWeight = FontWeight.Normal, fontSize = 34.sp, lineHeight = 38.sp, letterSpacing = (-0.5).sp),
        )
        if (subline.isNotBlank()) Subline(subline)
    }
}

/** Two lines at most while they would crowd the dial (large fonts); a tap shows the rest. The full text is always what is spoken. */
@Composable
private fun Subline(text: String) {
    val c = DioFreezeTheme.colors
    var expanded by rememberSaveable { mutableStateOf(false) }
    var overflows by remember { mutableStateOf(false) }
    Text(
        text, style = DioFreezeType.tagline, color = c.inkSoft,
        maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow },
        modifier = Modifier.padding(top = DioFreezeSpace.tight).then(
            if (overflows || expanded) Modifier.clickable(role = Role.Button, onClickLabel = if (expanded) "Show less" else "Show the whole line") { expanded = !expanded } else Modifier,
        ),
    )
}

@Composable
private fun Legend(fog: Boolean) {
    val c = DioFreezeTheme.colors
    Column(Modifier.fillMaxWidth().padding(top = DioFreezeSpace.tight)) {
        Text(DialText.SCALE_LEGEND, style = DioFreezeType.meta, color = c.inkFaint)
        if (fog) Row(Modifier.padding(top = DioFreezeSpace.hair), verticalAlignment = Alignment.CenterVertically) {
            HatchSwatch(c.coverageInk)
            Spacer(Modifier.width(6.dp))
            Text(DialText.FOG_LEGEND, style = DioFreezeType.meta, color = c.coverageInk)
        }
    }
}

@Composable
private fun HatchSwatch(color: Color) {
    Canvas(Modifier.size(14.dp).clip(RoundedCornerShape(3.dp)).border(1.dp, color.copy(alpha = 0.7f), RoundedCornerShape(3.dp))) {
        val step = 4.dp.toPx()
        var x = -size.height
        while (x < size.width) {
            drawLine(color, Offset(x, size.height), Offset(x + size.height, 0f), strokeWidth = 1.dp.toPx())
            x += step
        }
    }
}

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
            .clip(DioFreezeShape.pill).background(c.glass).border(1.dp, c.hairline, DioFreezeShape.pill)
            .clickable(role = Role.Button, onClickLabel = if (open) "Hide the settled situations" else "Show the settled situations", onClick = onToggle)
            .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
            .padding(horizontal = DioFreezeSpace.inset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Settled today · $count", style = DioFreezeType.chip, color = c.inkSoft, modifier = Modifier.weight(1f))
        Icon(if (open) RiyoIcons.ChevronUp else RiyoIcons.ChevronDown, contentDescription = null, tint = c.inkSoft, modifier = Modifier.size(20.dp))
    }
}

/** A needs-you / on-its-way / settled row: colour bar, title, statusLine; selected expands one honest detail line. */
@Composable
private fun DialRow(arc: DialArc, selected: Boolean, onClick: () -> Unit, onOpen: () -> Unit) {
    val c = DioFreezeTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth().padding(top = DioFreezeSpace.tight).clip(shape)
            .background(if (selected) c.glassStrong else Color.Transparent)
            .border(1.dp, if (selected) c.hairlineStrong else Color.Transparent, shape),
    ) {
        Row(
            Modifier.fillMaxWidth().defaultMinSize(minHeight = DioFreezeSpace.touch)
                .clickable(role = Role.Button, onClickLabel = if (selected) "Hide the detail" else "Show on the dial and read more", onClick = onClick)
                .semantics(mergeDescendants = true) { contentDescription = DialText.rowDescription(arc, selected); this.selected = selected }
                .padding(horizontal = DioFreezeSpace.gap, vertical = DioFreezeSpace.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(3.dp).height(32.dp).clip(RoundedCornerShape(2.dp)).background(arc.tone.color().copy(alpha = if (arc.band == DialBand.SETTLED) 0.55f else 1f)))
            Spacer(Modifier.width(DioFreezeSpace.gap))
            Column(Modifier.weight(1f)) {
                Text(arc.title, style = DioFreezeType.rowTitle, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(arc.statusLine, style = DioFreezeType.body, color = c.inkSoft)
            }
        }
        if (selected) {
            Column(Modifier.padding(start = DioFreezeSpace.gap + 3.dp + DioFreezeSpace.gap, end = DioFreezeSpace.gap, bottom = DioFreezeSpace.tight)) {
                Text(DialText.detailLine(arc), style = DioFreezeType.meta, color = c.inkSoft)
                CardAction("Open details", onOpen, c.energyInk, Modifier.semantics { contentDescription = "Open details of ${arc.title}" })
            }
        }
    }
}

/** Quiet doors to the existing screens (unchanged routes). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Entries(ui: DialHomeUi, go: (String) -> Unit) {
    val lastLooked = ui.world.world?.lastLooked
    FlowRow(
        Modifier.fillMaxWidth().padding(top = DioFreezeSpace.section),
        horizontalArrangement = Arrangement.spacedBy(DioFreezeSpace.tight),
        verticalArrangement = Arrangement.spacedBy(DioFreezeSpace.tight),
    ) {
        Entry(RiyoGlyphs.Insight, "Areas") { go(com.riyo.app.ui.dio.freeze.screens.world.DioAreasRoutes.AREAS) }
        Entry(RiyoGlyphs.Phone, "Apps") { go(DioWorldRoutes.APPS) }
        Entry(DioIcons.Changes, "Changes since you last looked") { go(DioWorldRoutes.away(lastLooked)) }
        Entry(DioIcons.Archive, "Archive") { go(DioWorldRoutes.ARCHIVE) }
        Entry(RiyoGlyphs.Search, "Search") { go(DioWorldRoutes.SEARCH) }
        Entry(RiyoGlyphs.Notification, "Riyo Centre") { go(com.riyo.app.ui.dio.centre.CentreRoutes.HOME) }
    }
}

@Composable
private fun Entry(glyph: RiyoGlyph, label: String, onClick: () -> Unit) = EntryPill(glyph, label, onClick)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReadSheet(onDismiss: () -> Unit) {
    val c = DioFreezeTheme.colors
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = DioFreezeSpace.gutter).padding(bottom = DioFreezeSpace.section)) {
            Text(DialText.INFO_TITLE, color = c.ink, modifier = Modifier.semantics { heading() },
                style = DioFreezeType.headline.copy(fontFamily = Serif, fontWeight = FontWeight.Normal))
            DialText.READ_POINTS.forEachIndexed { i, (head, body) ->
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
