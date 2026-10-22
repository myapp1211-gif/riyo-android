package com.riyo.app.ui.dio.freeze.screens.apps

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.AppContainer
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.busy.DioBusyApp
import com.riyo.app.domain.engine.dio.busy.DioBusyWords
import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.domain.engine.dio.world.DioLastLooked
import com.riyo.app.domain.engine.dio.world.DioObservation
import com.riyo.app.domain.engine.dio.world.DioWorld
import com.riyo.app.domain.engine.dio.world.DioWorldModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.dio.DioSource
import com.riyo.app.ui.dio.PrototypeMarker
import com.riyo.app.ui.dio.area.DioAreaModel
import com.riyo.app.ui.dio.area.DioAreaRoutes
import com.riyo.app.ui.dio.busy.DioBusyRoutes
import com.riyo.app.ui.dio.dioSourceFlow
import com.riyo.app.ui.dio.dioViewModelFactory
import com.riyo.app.ui.dio.freeze.AppProvenanceRow
import com.riyo.app.ui.dio.freeze.DioAppProvenance
import com.riyo.app.ui.dio.freeze.CardAction
import com.riyo.app.ui.dio.freeze.Chevron
import com.riyo.app.ui.dio.freeze.CoverageBanner
import com.riyo.app.ui.dio.freeze.DioFilter
import com.riyo.app.ui.dio.freeze.DioFreezePage
import com.riyo.app.ui.dio.freeze.DioCalmRow
import com.riyo.app.ui.dio.freeze.DioFogMark
import com.riyo.app.ui.dio.freeze.DioHeroHeader
import com.riyo.app.ui.dio.freeze.DioFreezeSectionHeader
import com.riyo.app.ui.dio.freeze.DioFreezeShape
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.dio.freeze.DioFreezeTheme
import com.riyo.app.ui.dio.freeze.DioFreezeType
import com.riyo.app.ui.dio.freeze.FilterChips
import com.riyo.app.ui.dio.freeze.GlassSurface
import com.riyo.app.ui.dio.freeze.HappeningSection
import com.riyo.app.ui.dio.freeze.NeedsMeSection
import com.riyo.app.ui.dio.freeze.SettledSection
import com.riyo.app.ui.dio.freeze.UnknownCard
import com.riyo.app.ui.dio.freeze.ViewAllButton
import com.riyo.app.ui.dio.rememberDioCoverage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.ZoneId

/*
 * DIO FREEZE wave 2, APPS stream: dio/w/apps (mockup 8), dio/w/apps/{pkg} and dio/w/settings (mockup 12). PROTOTYPE.
 * One ViewModel per screen, one world collection each (dioSourceFlow + lastLooked + Visibility periods + the visibility
 * state the screen observes), mapped off the main thread. Real data only; nothing is written.
 */

private const val DAY = 86_400_000L

/** The shared world for these screens: [DioWorldModel.of] over one [DioSource] snapshot. */
internal fun dioAppsWorld(c: AppContainer, visibility: Flow<VisibilityState?>): Flow<Pair<DioSource, DioWorld>> {
    val since = System.currentTimeMillis() - 30 * DAY
    return combine(dioSourceFlow(c), DioLastLooked.of(c.settings).value, c.visibility.observePeriods(since), visibility) { s, ll, periods, v ->
        s to DioWorldModel.of(s, s.now, s.zone, ll, DioObservation(v, periods))
    }
}

/** The latest observation gap worth a banner: still open or ended within the last day. */
internal fun recentGap(gaps: List<LongRange>, now: Long): LongRange? = com.riyo.app.domain.engine.dio.world.DioWorldModel.bannerGaps(gaps, now).filter { it.last >= now - DAY }.maxByOrNull { it.last }

// ------------------------------------------------------------------------------------------------ Apps

data class DioAppsState(
    val loaded: Boolean = false,
    val apps: List<DioAppInContext> = emptyList(),
    val busy: List<DioBusyApp> = emptyList(),
    val busyPeriod: SpioPeriod = SpioPeriod.TODAY,
    val gap: LongRange? = null,
    val paused: Boolean = false,
    val now: Long = 0,
    val zone: ZoneId = ZoneId.systemDefault(),
    /** Every observation gap the model reports (for the day ribbon); null = not read. */
    val gaps: List<LongRange>? = null,
    /** D-8: when Riyo first began watching (read-only, null = unknown); the ribbon claims nothing before it. */
    val observingSince: Long? = null,
)

class DioAppsViewModel(c: AppContainer) : ViewModel() {
    val visibility = MutableStateFlow<VisibilityState?>(null)
    val busyPeriod = MutableStateFlow(SpioPeriod.TODAY)
    val state: StateFlow<DioAppsState> = combine(dioAppsWorld(c, visibility), busyPeriod) { (s, w), p ->
        DioAppsState(true, DioAppsModel.of(s, w), DioAppsModel.busy(s, p), p, recentGap(w.coverageGaps, s.now), s.paused, s.now, s.zone, w.coverageGaps, w.observingSince)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DioAppsState())

    companion object { val Factory: ViewModelProvider.Factory = dioViewModelFactory { DioAppsViewModel(it) } }
}

@Composable
fun DioAppsScreen(nav: Nav) {
    val vm: DioAppsViewModel = viewModel(factory = DioAppsViewModel.Factory)
    val st by vm.state.collectAsStateWithLifecycle()
    val coverage = rememberDioCoverage(paused = st.paused, now = st.now.takeIf { it > 0 } ?: System.currentTimeMillis())
    LaunchedEffect(coverage) { vm.visibility.value = coverage }
    DioAppsContent(st, coverage, setBusyPeriod = { vm.busyPeriod.value = it }, go = { nav.to(it) }, back = nav::back)
}

/** The Apps page for a given state (the screen without its ViewModel and NavController: shown by tests). */
@Composable
internal fun DioAppsContent(st: DioAppsState, coverage: VisibilityState, setBusyPeriod: (SpioPeriod) -> Unit, go: (String) -> Unit, back: () -> Unit) {
    val observing = coverage == VisibilityState.OBSERVING
    var filter by rememberSaveable { mutableStateOf(DioAppsFilter.ALL) }
    val c = DioFreezeTheme.colors

    AppsPage {
        item(key = "head") {
            Header(DioAppsWords.TITLE, DioAppsWords.SUBTITLE, back, action = "Dio settings" to { go(DioAppsRoutes.SETTINGS) })
        }
        if (st.now > 0) item(key = "ribbon") { com.riyo.app.ui.dio.freeze.DioDayRibbon(st.gaps ?: listOfNotNull(st.gap).takeIf { st.gap != null }, st.now, st.zone, Modifier.padding(top = DioFreezeSpace.gap), observing, st.observingSince) }
        coverageItems(coverage, st.gap, st.now, st.zone, go)
        if (!st.loaded) { item(key = "loading") { Muted("Loading…") }; return@AppsPage }
        item(key = "filters") {
            FilterChips(
                DioAppsFilter.entries.map { f -> DioFilter(f.name, DioAppsWords.filterLabel(f, observing), DioAppsModel.filter(st.apps, f).size) },
                filter.name, { filter = DioAppsFilter.valueOf(it) }, Modifier.padding(top = DioFreezeSpace.gap),
            )
        }
        val shown = DioAppsModel.filter(st.apps, filter)
        if (shown.isEmpty()) {
            item(key = "empty") {
                val (title, body) = DioAppsWords.empty(filter, observing)
                Column(Modifier.fillMaxWidth().padding(top = DioFreezeSpace.gap)) {
                    Text(title, style = DioFreezeType.rowTitle, color = c.ink)
                    if (body != null) Text(body, style = DioFreezeType.body, color = c.inkSoft)
                }
            }
        } else {
            item(key = "list-h") { Spacer(Modifier.height(DioFreezeSpace.gap)) }
            items(shown, key = { "app:${it.pkg}" }) { a ->
                AppInContextRow(a, observing, onOpen = { go(DioAppsRoutes.app(a.pkg)) })
            }
        }
        item(key = "hidden") { Text(DioAppsWords.HIDDEN_NOTE, style = DioFreezeType.meta, color = c.inkFaint, modifier = Modifier.padding(top = DioFreezeSpace.gap)) }

        // SUPPORTING information only: who sent the most. Never the ordering of the page above.
        item(key = "busy-h") {
            Column(Modifier.padding(top = DioFreezeSpace.gap)) {
                DioFreezeSectionHeader(DioAppsWords.BUSY_TITLE)
                Text(DioAppsWords.busyCaption(st.busyPeriod), style = DioFreezeType.meta, color = c.inkSoft)
                FilterChips(
                    listOf(DioFilter(SpioPeriod.TODAY.name, DioAppsWords.BUSY_PERIOD_TODAY), DioFilter(SpioPeriod.WEEK.name, DioAppsWords.BUSY_PERIOD_WEEK)),
                    st.busyPeriod.name, { setBusyPeriod(SpioPeriod.valueOf(it)) }, Modifier.padding(top = DioFreezeSpace.hair),
                )
            }
        }
        if (st.busy.isEmpty()) item(key = "busy-none") { Muted(DioAppsWords.busyNone(st.busyPeriod, observing)) }
        else items(st.busy, key = { "busy:${it.pkg}" }) { b -> BusyRow(b) { go(DioAppsRoutes.app(b.pkg)) } }
        item(key = "busy-all") {
            Column(Modifier.padding(top = DioFreezeSpace.tight)) {
                ViewAllButton(DioAppsWords.BUSY_ALL, { go(DioBusyRoutes.BUSY) })
                Spacer(Modifier.height(DioFreezeSpace.tight))
                Muted(DioBusyWords.SCOPE)
                Muted(DioBusyWords.NOT_COLLECTED)
            }
        }
    }
}

/** One app as a source: icon, name, one state tag in words, and its situations in context. A calm row with the state bar. */
@Composable
private fun AppInContextRow(a: DioAppInContext, observing: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    val context = DioAppsWords.context(a, observing)
    val state = a.state()
    val tag = DioAppsWords.stateTag(state)
    val spoken = "${a.label}. ${tag?.let { "$it. " } ?: ""}${DioAppProvenance.line(a.item)}. $context"
    DioCalmRow(
        title = a.label, line = context, lineColor = if (a.active) c.energyInk else c.inkSoft,
        barColor = when (state) {
            DioAppState.NEEDS -> c.stateNeeds; DioAppState.OPEN -> c.stateWay; DioAppState.SETTLED -> c.stateSettled
            DioAppState.UNFAMILIAR -> c.unknown; DioAppState.NONE -> null
        },
        spoken = spoken, modifier = modifier, onClick = onOpen, clickLabel = "Open ${a.label}",
        leading = { AppIcon(a.pkg, a.label, 32.dp) },
        trailing = {
            if (tag != null) Text(tag, style = DioFreezeType.meta, maxLines = 2, color = when (state) {
                DioAppState.NEEDS -> c.needsInk; DioAppState.OPEN -> c.energyInk; DioAppState.UNFAMILIAR -> c.unknownInk; else -> c.inkSoft
            })
        },
    )
}

/** A busiest-apps row: counts, Riyo's kinds and the part of the day; the share as a fine rule (never a chart). */
@Composable
private fun BusyRow(b: DioBusyApp, onOpen: () -> Unit) {
    val c = DioFreezeTheme.colors
    val counts = DioBusyWords.counts(b)
    val detail = DioAppsWords.busyDetail(b)
    Column(Modifier.fillMaxWidth().clip(DioFreezeShape.row)
        .clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "Open ${b.label}", onClick = onOpen)
        .semantics { contentDescription = "${b.label}. $counts. $detail" }.padding(vertical = DioFreezeSpace.tight)) {
        Row(Modifier.defaultMinSize(minHeight = DioFreezeSpace.touch).clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically) {
            AppIcon(b.pkg, b.label, 28.dp)
            Spacer(Modifier.width(DioFreezeSpace.gap))
            Column(Modifier.weight(1f)) {
                Text(b.label, style = DioFreezeType.rowTitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(counts, style = DioFreezeType.meta, color = c.inkSoft, maxLines = 1)
                if (detail.isNotEmpty()) Text(detail, style = DioFreezeType.meta, color = c.inkFaint, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(DioFreezeSpace.tight))
            Chevron()
        }
    }
}

// ------------------------------------------------------------------------------------------------ App detail

data class DioAppDetailState(
    val loaded: Boolean = false,
    val app: DioAppInContext? = null,
    val today: DioBusyApp? = null,
    val week: DioBusyApp? = null,
    val areaLabels: Map<String, String> = emptyMap(),
    val label: (String) -> String = { it },
    val gap: LongRange? = null,
    val paused: Boolean = false,
    val now: Long = 0,
    val zone: ZoneId = ZoneId.systemDefault(),
)

class DioAppDetailViewModel(c: AppContainer, private val pkg: String) : ViewModel() {
    val visibility = MutableStateFlow<VisibilityState?>(null)
    val state: StateFlow<DioAppDetailState> = dioAppsWorld(c, visibility).map { (s, w) ->
        val p = pkg
        val apps = DioAppsModel.of(s, w)
        val app = apps.firstOrNull { it.pkg == p }
        DioAppDetailState(
            loaded = true, app = app,
            today = app?.let { DioAppsModel.busyFor(s, p, SpioPeriod.TODAY) },
            week = app?.let { DioAppsModel.busyFor(s, p, SpioPeriod.WEEK) },
            areaLabels = app?.areaIds.orEmpty().associateWith { s.areaLabel(it) },
            label = DioAppsModel.labelOf(apps),
            gap = recentGap(w.coverageGaps, s.now), paused = s.paused, now = s.now, zone = s.zone,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DioAppDetailState())

    companion object { fun factory(pkg: String): ViewModelProvider.Factory = dioViewModelFactory { DioAppDetailViewModel(it, pkg) } }
}

@Composable
fun DioAppDetailScreen(nav: Nav, pkg: String) {
    val vm: DioAppDetailViewModel = viewModel(key = "dio-app:$pkg", factory = DioAppDetailViewModel.factory(pkg))
    val st by vm.state.collectAsStateWithLifecycle()
    val coverage = rememberDioCoverage(paused = st.paused, now = st.now.takeIf { it > 0 } ?: System.currentTimeMillis())
    LaunchedEffect(coverage) { vm.visibility.value = coverage }
    DioAppDetailContent(st, coverage, go = { nav.to(it) }, back = nav::back)
}

/** The app detail page for a given state (shown by tests without a ViewModel or NavController). */
@Composable
internal fun DioAppDetailContent(st: DioAppDetailState, coverage: VisibilityState, go: (String) -> Unit, back: () -> Unit) {
    val observing = coverage == VisibilityState.OBSERVING
    val c = DioFreezeTheme.colors
    val app = st.app

    AppsPage {
        item(key = "head") {
            Header(app?.label ?: DioAppsWords.TITLE, DioAppsWords.DETAIL_SUBTITLE, back,
                leading = app?.let { a -> { AppIcon(a.pkg, a.label, 40.dp) } })
        }
        coverageItems(coverage, st.gap, st.now, st.zone, go)
        if (!st.loaded) { item(key = "loading") { Muted("Loading…") }; return@AppsPage }
        if (app == null) {
            item(key = "none") {
                GlassSurface(Modifier.fillMaxWidth().padding(top = DioFreezeSpace.gap)) {
                    Text(DioAppsWords.NOT_FOUND, style = DioFreezeType.rowTitle, color = c.ink)
                    Text(DioAppsWords.NOT_FOUND_BODY, style = DioFreezeType.body, color = c.inkSoft)
                }
            }
            item(key = "rules") { LinkRow(RiyoGlyphs.Spaces, "Apps & notifications", DioAppsWords.RULES_BODY) { go(Routes.APPS) } }
            return@AppsPage
        }
        item(key = "context") {
            Text(DioAppsWords.context(app, observing), style = DioFreezeType.title, color = c.ink, modifier = Modifier.padding(top = DioFreezeSpace.gap))
        }
        val open: (com.riyo.app.domain.engine.dio.world.DioSituation) -> Unit = { s -> go(DioAppsRoutes.situation(s.id)) }
        if (app.situations.isEmpty()) {
            item(key = "no-sit") { Muted(DioAppsWords.detailNoSituations(app.label, observing, app.kept)) }
        } else {
            item(key = "needs") { NeedsMeSection(app.situations, st.label, st.now, st.zone, open, limit = Int.MAX_VALUE) }
            item(key = "happening") { HappeningSection(app.situations, st.label, st.now, st.zone, open, limit = Int.MAX_VALUE) }
            val unknown = app.situations.filter { it.grammar == DioGrammar.UNKNOWN }
            if (unknown.isNotEmpty()) {
                item(key = "unknown-h") { DioFreezeSectionHeader(com.riyo.app.ui.dio.freeze.DioGrammarStyle.title(DioGrammar.UNKNOWN), count = unknown.size) }
                items(unknown, key = { "u:${it.id}" }) { s ->
                    UnknownCard(s, st.label, st.now, st.zone, onOpenSource = null, onUseful = null, Modifier.padding(bottom = DioFreezeSpace.tight), onOpen = { open(s) })
                }
            }
            item(key = "settled") { SettledSection(app.situations, st.label, st.now, st.zone, open, limit = Int.MAX_VALUE) }
        }

        item(key = "figures") {
            Column {
                DioFreezeSectionHeader(DioAppsWords.DETAIL_FIGURES)
                Column(Modifier.fillMaxWidth()) {
                    Figures(DioAppsWords.BUSY_PERIOD_TODAY, st.today, DioAppsWords.detailNone(app.label, SpioPeriod.TODAY))
                    Spacer(Modifier.height(DioFreezeSpace.gap))
                    Figures(DioAppsWords.BUSY_PERIOD_WEEK, st.week, DioAppsWords.detailNone(app.label, SpioPeriod.WEEK))
                    Spacer(Modifier.height(DioFreezeSpace.tight))
                    Text(DioBusyWords.SCOPE, style = DioFreezeType.meta, color = c.inkFaint)
                }
            }
        }
        item(key = "links-h") { DioFreezeSectionHeader("More from Riyo") }
        items(app.areaIds, key = { "kept:$it" }) { area ->
            LinkRow(RiyoGlyphs.Spaces, DioAppsWords.keptIn(app.label, st.areaLabels[area] ?: area), "Each notification, newest first",
                Modifier.padding(bottom = DioFreezeSpace.tight)) { go(DioAreaRoutes.item(area, DioAreaModel.appKey(app.pkg))) }
        }
        item(key = "rules") { LinkRow(RiyoGlyphs.Privacy, DioAppsWords.rulesFor(app.label), DioAppsWords.RULES_BODY) { go(Routes.APPS) } }
    }
}

@Composable
private fun Figures(period: String, b: DioBusyApp?, none: String) {
    val c = DioFreezeTheme.colors
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }) {
        Text(period, style = DioFreezeType.overline, color = c.inkSoft)
        if (b == null) { Text(none, style = DioFreezeType.body, color = c.inkSoft); return@Column }
        Text(DioBusyWords.counts(b), style = DioFreezeType.rowTitle, color = c.ink)
        DioAppsWords.busyDetail(b).takeIf { it.isNotEmpty() }?.let { Text(it, style = DioFreezeType.meta, color = c.inkSoft) }
    }
}

// ------------------------------------------------------------------------------------------------ Settings

@Composable
fun DioSettingsScreen(nav: Nav) = DioSettingsContent(go = { nav.to(it) }, back = nav::back)

/** The Dio settings page (shown by tests without a NavController). */
@Composable
internal fun DioSettingsContent(go: (String) -> Unit, back: () -> Unit) {
    AppsPage {
        item(key = "head") { Header(DioAppsWords.SETTINGS_TITLE, DioAppsWords.SETTINGS_SUBTITLE, back) }
        item(key = "gap") { Spacer(Modifier.height(DioFreezeSpace.gap)) }
        items(DioAppsSettings.rows, key = { it.key }) { r ->
            LinkRow(glyphOf(r.key), r.title, r.body) { go(r.route) }
        }
        // PROTOTYPE: the day dial's sample days (spread, rest, fog, empty, crowded; dark and light) live in the component gallery.
        item(key = "dial-samples") {
            Column(Modifier.padding(top = DioFreezeSpace.gap)) {
                LinkRow(RiyoGlyphs.Data, "Dial samples (prototype)", "Realistic sample days to review the day dial.") { go(com.riyo.app.ui.dio.freeze.DioFreezeRoutes.GALLERY) }
                PrototypeMarker(Modifier.padding(start = DioFreezeSpace.inset, top = DioFreezeSpace.hair))
            }
        }
    }
}

private fun glyphOf(key: String): RiyoGlyph = when (key) {
    "apps" -> RiyoGlyphs.Spaces
    "areas" -> RiyoGlyphs.Spaces
    "attention" -> RiyoGlyphs.Notification
    "privacy" -> RiyoGlyphs.Privacy
    "notifications" -> RiyoGlyphs.Notification
    "theme" -> RiyoGlyphs.Appearance
    else -> RiyoGlyphs.Data
}

// ------------------------------------------------------------------------------------------------ shared pieces

@Composable
private fun AppsPage(content: LazyListScope.() -> Unit) {
    DioFreezePage {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            contentPadding = PaddingValues(start = DioFreezeSpace.gutter, end = DioFreezeSpace.gutter, bottom = DioFreezeSpace.section * 2),
            content = content,
        )
    }
}

@Composable
private fun Header(title: String, subtitle: String, back: () -> Unit, leading: (@Composable () -> Unit)? = null, action: Pair<String, () -> Unit>? = null) {
    val c = DioFreezeTheme.colors
    DioHeroHeader(title, subtitle, back, leading = leading, trailing = {
        if (action != null) CardAction(action.first, action.second, c.energyInk)
        PrototypeMarker()
    })
}

/** Coverage first: the current visibility state (with the existing way to fix it) and the latest observation gap, as fog marks. */
private fun LazyListScope.coverageItems(coverage: VisibilityState, gap: LongRange?, now: Long, zone: ZoneId, go: (String) -> Unit) {
    Visibility.headline(coverage)?.let { (title, body) ->
        item(key = "coverage-state") {
            val c = DioFreezeTheme.colors
            DioFogMark(title, body, Modifier.padding(top = DioFreezeSpace.gap), action = when (coverage) {
                VisibilityState.NO_ACCESS -> ({ CardAction("Turn on notification access", { go(Routes.ACCESS) }, c.coverageInk) })
                VisibilityState.PAUSED -> ({ CardAction("Open privacy settings", { go(Routes.PRIVACY) }, c.coverageInk) })
                else -> null
            })
        }
    }
    if (gap != null && now > 0) item(key = "coverage-gap") {
        CoverageBanner(gap, now, zone, onReview = { go(Routes.ACCESS) }, Modifier.padding(top = DioFreezeSpace.gap))
    }
}

@Composable
private fun LinkRow(glyph: RiyoGlyph, title: String, body: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = DioFreezeTheme.colors
    DioCalmRow(
        title = title, line = body, barColor = null, spoken = "$title. $body", modifier = modifier, onClick = onClick, clickLabel = "Open $title",
        leading = { Icon(glyph.vector, contentDescription = null, tint = c.energyInk, modifier = Modifier.size(22.dp)) },
    )
}

@Composable
private fun Muted(text: String) {
    Text(text, style = DioFreezeType.body, color = DioFreezeTheme.colors.inkSoft, modifier = Modifier.padding(vertical = DioFreezeSpace.hair))
}
