package com.riyo.app.ui.dio.freeze.screens.world

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.domain.engine.dio.world.DioSituation
import com.riyo.app.domain.engine.dio.world.DioSituationType
import com.riyo.app.ui.Nav
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.dio.PrototypeMarker
import com.riyo.app.ui.dio.freeze.AppProvenanceRow
import com.riyo.app.ui.dio.freeze.ArchiveItem
import com.riyo.app.ui.dio.freeze.ChangeCard
import com.riyo.app.ui.dio.freeze.DioCoverageText
import com.riyo.app.ui.dio.freeze.DioFilter
import com.riyo.app.ui.dio.freeze.DioFreezeSectionHeader
import com.riyo.app.ui.dio.freeze.DioFreezeShape
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.dio.freeze.DioFreezeTheme
import com.riyo.app.ui.dio.freeze.DioFreezeType
import com.riyo.app.ui.dio.freeze.DioGrammarStyle
import com.riyo.app.ui.dio.freeze.FilterChips
import com.riyo.app.ui.dio.freeze.GlassSurface
import com.riyo.app.ui.dio.freeze.HappeningSection
import com.riyo.app.ui.dio.freeze.NeedsMeSection
import com.riyo.app.ui.dio.freeze.SettledSection
import com.riyo.app.ui.dio.freeze.SituationCard
import com.riyo.app.ui.dio.freeze.DioIconButton
import com.riyo.app.ui.dio.freeze.DioFogMark
import com.riyo.app.ui.dio.freeze.DioHeroHeader
import com.riyo.app.ui.dio.freeze.DioStateDots
import com.riyo.app.ui.dio.freeze.DioStateLegend
import com.riyo.app.ui.dio.freeze.DioAppProvenance
import com.riyo.app.ui.dio.freeze.SituationLifecycle
import com.riyo.app.ui.dio.freeze.SituationScene
import com.riyo.app.ui.dio.freeze.SourceBadge
import com.riyo.app.ui.dio.freeze.UnknownCard
import com.riyo.app.ui.dio.freeze.ViewAllButton
import com.riyo.app.ui.dio.freeze.area
import com.riyo.app.ui.dio.freeze.dioAreaGlyph
import com.riyo.app.ui.dio.freeze.rememberAppLabel
import com.riyo.app.ui.dio.freeze.tone
import com.riyo.app.ui.dio.freeze.worldEnter
import java.time.ZoneId

/*
 * dio/w/area/{areaId} — ONE AREA (mockups 2, 5, 8). The same grammar for every area, data-driven (no per-app UI):
 * a hero (area colour, the scene of the area's dominant situation type, title, one-line summary from real counts, the
 * lifecycle preview of the leading open situation), filter chips (Overview · Situations · Changes · Archive · Apps),
 * then NEEDS ME / HAPPENING / SETTLED, UNKNOWN as neutral cards, and apps as provenance. Shopping is situations first
 * (never an app launcher); Social/Personal show conversations with Riyo's hedged lines; Travel shows bookings with their
 * lifecycle. Grows out of the tapped leaf (Modifier.worldEnter()).
 */
@Composable
fun DioAreaWorldScreen(nav: Nav, areaId: String) {
    val vm: DioAreaWorldViewModel = viewModel(factory = DioAreaWorldViewModel.Factory)
    val ui by vm.ui.collectAsStateWithLifecycle()
    pushVisibility(vm, ui)
    DioAreaWorldContent(ui, areaId, go = { nav.to(it) }, back = nav::back, modifier = Modifier.worldEnter())
}

/** The area page for a given state (the screen without its ViewModel and NavController: shown by tests). */
@Composable
internal fun DioAreaWorldContent(ui: DioWorldUi, areaId: String, go: (String) -> Unit, back: () -> Unit, modifier: Modifier = Modifier) {
    var filter by rememberSaveable(areaId) { mutableStateOf(AreaFilter.OVERVIEW) }
    val appLabel = rememberAppLabel()
    val ctx = LocalContext.current
    val c = DioFreezeTheme.colors

    WorldPage(modifier) {
        val world = ui.world
        if (!ui.loaded || world == null) {
            item(key = "top") { DioHeroHeader(DioAreaText.LOADING_TITLE, null, back) }
            item(key = "loading") { Text(DioWorldHomeText.LOADING, style = DioFreezeType.body, color = c.inkSoft, modifier = Modifier.padding(top = DioFreezeSpace.section)) }
            return@WorldPage
        }
        val v = DioAreaText.view(world, areaId)
        if (v.area == null && v.open.isEmpty() && v.settled.isEmpty()) {
            item(key = "top") { DioHeroHeader(DioAreaText.NOT_FOUND, null, back) }
            return@WorldPage
        }
        val open: (DioSituation) -> Unit = { go(DioWorldRoutes.situation(it.id)) }
        item(key = "hero") { AreaHero(areaId, v, ui.zone, back, go, open) }
        item(key = "filters") {
            FilterChips(AreaFilter.entries.map { DioFilter(it.name, it.label, v.count(it)) }, filter.name, { filter = AreaFilter.valueOf(it) },
                Modifier.padding(top = DioFreezeSpace.gap))
        }
        when (filter) {
            AreaFilter.OVERVIEW -> overview(v, ui, appLabel, open, go, ctx) { filter = it }
            AreaFilter.SITUATIONS -> situations(v, ui, appLabel, open, ctx)
            AreaFilter.CHANGES -> {
                if (v.changes.isEmpty()) item(key = "ch-empty") { Empty(DioAreaText.changesEmpty(world.lastLooked, v.area?.coverage)) }
                else {
                    item(key = "ch-h") { DioFreezeSectionHeader("Since you last looked", count = v.changes.size) }
                    v.changes.forEach { ch -> item(key = "ch-${ch.situationId}-${ch.type}-${ch.at}") { ChangeCard(ch, ui.now, ui.zone, onOpen = { go(DioWorldRoutes.situation(it.situationId)) }) } }
                }
                if (v.earlier.isNotEmpty()) {
                    item(key = "ch-e-h") { DioFreezeSectionHeader(DioAreaText.EARLIER, count = v.earlier.size) }
                    v.earlier.take(DioAreaText.EARLIER_LIMIT).forEach { ch -> item(key = "ch-e-${ch.situationId}-${ch.type}-${ch.at}") { ChangeCard(ch, ui.now, ui.zone, onOpen = { go(DioWorldRoutes.situation(it.situationId)) }) } }
                }
                item(key = "ch-all") { ViewAllButton("All changes", { go(DioWorldRoutes.CHANGES) }, Modifier.padding(top = DioFreezeSpace.gap)) }
            }
            AreaFilter.ARCHIVE -> {
                if (v.settled.isEmpty()) item(key = "ar-empty") { Empty(DioAreaText.archiveEmpty(v.area?.coverage)) }
                else {
                    item(key = "ar-h") { DioFreezeSectionHeader(DioGrammarStyle.title(DioGrammar.SETTLED), count = v.settled.size) }
                    v.settled.forEach { s -> item(key = "ar-${s.id}") { ArchiveItem(s, appLabel, ui.zone, open) } }
                }
                item(key = "ar-all") { ViewAllButton("Open the Archive", { go(DioWorldRoutes.ARCHIVE) }, Modifier.padding(top = DioFreezeSpace.gap)) }
            }
            AreaFilter.APPS -> {
                if (v.apps.isEmpty()) item(key = "ap-empty") { Empty(DioAreaText.EMPTY_APPS) }
                else {
                    item(key = "ap-h") { DioFreezeSectionHeader("Where Riyo saw it", count = v.apps.size) }
                    v.apps.forEach { a -> item(key = "ap-${a.source}") { AppProvenanceRow(a, appText(a, appLabel), onOpen = { go(DioWorldRoutes.app(a.pkg)) }) } }
                }
                item(key = "ap-all") { ViewAllButton("All apps", { go(DioWorldRoutes.APPS) }, Modifier.padding(top = DioFreezeSpace.gap)) }
            }
        }
    }
}

private fun LazyListScope.overview(
    v: DioAreaView, ui: DioWorldUi, appLabel: (String) -> String, open: (DioSituation) -> Unit, go: (String) -> Unit,
    ctx: android.content.Context, setFilter: (AreaFilter) -> Unit,
) {
    DioAreaText.conversationLine(v)?.let { line ->
        item(key = "conv") { Text(line, style = DioFreezeType.meta, color = DioFreezeTheme.colors.inkSoft, modifier = Modifier.padding(top = DioFreezeSpace.gap)) }
    }
    val nothingOpen = v.open.isEmpty()
    item(key = "needs") {
        NeedsMeSection(v.needsMe, appLabel, ui.now, ui.zone, open, limit = 3, onViewAll = { setFilter(AreaFilter.SITUATIONS) },
            footer = { s -> SituationStoryFooter(s, ui.zone, showLifecycle = s.id != v.lead?.id) })
    }
    item(key = "happening") {
        HappeningSection(v.happening, appLabel, ui.now, ui.zone, open, limit = 5, onViewAll = { setFilter(AreaFilter.SITUATIONS) },
            emptyLine = if (nothingOpen) emptyOpen(v.area?.coverage) else null,
            footer = { s -> SituationStoryFooter(s, ui.zone, showLifecycle = s.id != v.lead?.id) })
    }
    if (v.unknown.isNotEmpty()) {
        item(key = "unknown-h") { DioFreezeSectionHeader(DioGrammarStyle.title(DioGrammar.UNKNOWN), count = v.unknown.size, accent = DioFreezeTheme.colors.tone(DioGrammarStyle.tone(DioGrammar.UNKNOWN)).accent) }
        v.unknown.take(3).forEach { s ->
            item(key = "u-${s.id}") {
                UnknownCard(s, appLabel, ui.now, ui.zone, onOpenSource = s.packageOf(0)?.let { p -> { openApp(ctx, p) } }, onUseful = null,
                    modifier = Modifier.padding(bottom = DioFreezeSpace.tight), onOpen = { open(s) })
            }
        }
        if (v.unknown.size > 3) item(key = "u-all") { ViewAllButton("View all ${v.unknown.size}", { setFilter(AreaFilter.SITUATIONS) }) }
    }
    item(key = "settled") { SettledSection(v.settled, appLabel, ui.now, ui.zone, open, limit = 3, onViewAll = { setFilter(AreaFilter.ARCHIVE) }) }
    if (v.apps.isNotEmpty()) {
        item(key = "apps") {
            Column(Modifier.fillMaxWidth()) {
                DioFreezeSectionHeader("Apps", count = v.apps.size)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(DioFreezeSpace.tight)) {
                    v.apps.forEach { a ->
                        Box(Modifier.defaultMinSize(minHeight = DioFreezeSpace.touch).clip(DioFreezeShape.pill)
                            .clickable(role = Role.Button, onClickLabel = "Open ${appText(a, appLabel)}") { go(DioWorldRoutes.app(a.pkg)) },
                            contentAlignment = Alignment.Center) {
                            SourceBadge(appText(a, appLabel), packageName = a.packageName)
                        }
                    }
                }
            }
        }
    }
}

/** An app's display text: the label as is when the model gave its package, else resolved from the source string. */
private fun appText(a: DioAppProvenance.Item, appLabel: (String) -> String): String = if (a.packageName != null) a.source else appLabel(a.source)

private fun emptyOpen(coverage: DioCoverage?): String =
    if (coverage == DioCoverage.COVERED) DioAreaText.EMPTY_OPEN else "No open situations Riyo could see in this area."

private fun LazyListScope.situations(v: DioAreaView, ui: DioWorldUi, appLabel: (String) -> String, open: (DioSituation) -> Unit, ctx: android.content.Context) {
    if (v.open.isEmpty()) { item(key = "s-empty") { Empty(emptyOpen(v.area?.coverage)) }; return }
    listOf(DioGrammar.NEEDS_ME to v.needsMe, DioGrammar.HAPPENING to v.happening).forEach { (g, list) ->
        if (list.isEmpty()) return@forEach
        item(key = "s-h-$g") {
            DioFreezeSectionHeader(DioGrammarStyle.title(g), count = list.size, prototype = DioGrammarStyle.prototypeMarked(g),
                accent = DioFreezeTheme.colors.tone(DioGrammarStyle.tone(g)).accent)
        }
        list.forEach { s ->
            item(key = "s-${s.id}") {
                SituationCard(s, appLabel, ui.now, ui.zone, open, Modifier.padding(bottom = DioFreezeSpace.tight), footer = { SituationStoryFooter(s, ui.zone) })
            }
        }
    }
    if (v.unknown.isNotEmpty()) {
        item(key = "s-h-unknown") { DioFreezeSectionHeader(DioGrammarStyle.title(DioGrammar.UNKNOWN), count = v.unknown.size) }
        v.unknown.forEach { s ->
            item(key = "s-u-${s.id}") {
                UnknownCard(s, appLabel, ui.now, ui.zone, onOpenSource = s.packageOf(0)?.let { p -> { openApp(ctx, p) } }, onUseful = null,
                    modifier = Modifier.padding(bottom = DioFreezeSpace.tight), onOpen = { open(s) })
            }
        }
    }
}

@Composable
private fun Empty(text: String) {
    Text(text, style = DioFreezeType.body, color = DioFreezeTheme.colors.inkSoft, modifier = Modifier.padding(top = DioFreezeSpace.section))
}

/** The hero of an area (DAY DIAL language): serif name, real-count summary, state dots, a fog mark when not fully seen, the lead's path. */
@Composable
private fun AreaHero(areaId: String, v: DioAreaView, zone: ZoneId, back: () -> Unit, go: (String) -> Unit, onOpen: (DioSituation) -> Unit) {
    val c = DioFreezeTheme.colors
    val hue = c.area(areaId)
    val label = v.area?.label ?: areaId
    Column(Modifier.fillMaxWidth()) {
        DioHeroHeader(
            title = label, subtitle = DioAreaText.summary(v), onBack = back,
            leading = { Icon(dioAreaGlyph(areaId).vector, contentDescription = null, tint = hue, modifier = Modifier.size(28.dp)) },
            trailing = {
                if (v.needsMe.isNotEmpty()) { PrototypeMarker(); Spacer(Modifier.width(DioFreezeSpace.tight)) }
                DioIconButton(RiyoGlyphs.Search, "Search your digital world", { go(DioWorldRoutes.SEARCH) })
            },
        )
        DioStateDots(v.needsMe.size, v.happening.size, v.settled.size, Modifier.padding(top = DioFreezeSpace.gap))
        DioStateLegend(DioAreaText.LEGEND_NEEDS, DioAreaText.LEGEND_WAY, DioAreaText.LEGEND_SETTLED, Modifier.padding(top = DioFreezeSpace.tight))
        v.area?.coverage?.let(DioCoverageText::areaLine)?.let { line ->
            DioFogMark(line, DioAreaText.FOG_BODY, Modifier.padding(top = DioFreezeSpace.gap))
        }
        v.lead?.let { s ->
            GlassSurface(Modifier.fillMaxWidth().padding(top = DioFreezeSpace.gap), onClick = { onOpen(s) }, clickLabel = "Open ${s.title}") {
                Text(s.title, style = DioFreezeType.rowTitle, color = c.ink)
                Text(s.statusLine, style = DioFreezeType.body, color = c.tone(DioGrammarStyle.tone(s.grammar)).ink)
                Spacer(Modifier.height(DioFreezeSpace.tight))
                SituationLifecycle(s.stages, zone)
            }
        }
    }
}
