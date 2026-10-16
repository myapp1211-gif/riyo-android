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
    PushVisibility(vm, ui)
    var filter by rememberSaveable(areaId) { mutableStateOf(AreaFilter.OVERVIEW) }
    val appLabel = rememberAppLabel()
    val ctx = LocalContext.current
    val c = DioFreezeTheme.colors

    WorldPage(Modifier.worldEnter()) {
        item(key = "top") {
            WorldTopBar(nav::back) {
                DioIconButton(RiyoGlyphs.Search, "Search your digital world", { nav.to(DioWorldRoutes.SEARCH) })
            }
        }
        val world = ui.world
        if (!ui.loaded || world == null) {
            item(key = "loading") { Text(DioWorldHomeText.LOADING, style = DioFreezeType.body, color = c.inkSoft, modifier = Modifier.padding(top = DioFreezeSpace.section)) }
            return@WorldPage
        }
        val v = DioAreaText.view(world, areaId)
        if (v.area == null && v.open.isEmpty() && v.settled.isEmpty()) {
            item(key = "missing") { Text(DioAreaText.NOT_FOUND, style = DioFreezeType.title, color = c.ink, modifier = Modifier.padding(top = DioFreezeSpace.section)) }
            return@WorldPage
        }
        val open: (DioSituation) -> Unit = { nav.to(DioWorldRoutes.situation(it.id)) }
        item(key = "hero") { AreaHero(areaId, v, ui.zone, open) }
        item(key = "filters") {
            FilterChips(AreaFilter.entries.map { DioFilter(it.name, it.label, v.count(it)) }, filter.name, { filter = AreaFilter.valueOf(it) },
                Modifier.padding(top = DioFreezeSpace.gap))
        }
        when (filter) {
            AreaFilter.OVERVIEW -> overview(v, ui, appLabel, open, nav, ctx) { filter = it }
            AreaFilter.SITUATIONS -> situations(v, ui, appLabel, open, ctx)
            AreaFilter.CHANGES -> {
                if (v.changes.isEmpty()) item(key = "ch-empty") { Empty(DioAreaText.changesEmpty(world.lastLooked, v.area?.coverage)) }
                else {
                    item(key = "ch-h") { DioFreezeSectionHeader("Since you last looked", count = v.changes.size) }
                    v.changes.forEach { ch -> item(key = "ch-${ch.situationId}-${ch.type}-${ch.at}") { ChangeCard(ch, ui.now, ui.zone, onOpen = { nav.to(DioWorldRoutes.situation(it.situationId)) }) } }
                }
                if (v.earlier.isNotEmpty()) {
                    item(key = "ch-e-h") { DioFreezeSectionHeader(DioAreaText.EARLIER, count = v.earlier.size) }
                    v.earlier.take(DioAreaText.EARLIER_LIMIT).forEach { ch -> item(key = "ch-e-${ch.situationId}-${ch.type}-${ch.at}") { ChangeCard(ch, ui.now, ui.zone, onOpen = { nav.to(DioWorldRoutes.situation(it.situationId)) }) } }
                }
                item(key = "ch-all") { ViewAllButton("All changes", { nav.to(DioWorldRoutes.CHANGES) }, Modifier.padding(top = DioFreezeSpace.gap)) }
            }
            AreaFilter.ARCHIVE -> {
                if (v.settled.isEmpty()) item(key = "ar-empty") { Empty(DioAreaText.EMPTY_ARCHIVE) }
                else {
                    item(key = "ar-h") { DioFreezeSectionHeader(DioGrammarStyle.title(DioGrammar.SETTLED), count = v.settled.size) }
                    v.settled.forEach { s -> item(key = "ar-${s.id}") { ArchiveItem(s, appLabel, ui.zone, open) } }
                }
                item(key = "ar-all") { ViewAllButton("Open the Archive", { nav.to(DioWorldRoutes.ARCHIVE) }, Modifier.padding(top = DioFreezeSpace.gap)) }
            }
            AreaFilter.APPS -> {
                if (v.apps.isEmpty()) item(key = "ap-empty") { Empty(DioAreaText.EMPTY_APPS) }
                else {
                    item(key = "ap-h") { DioFreezeSectionHeader("Where Riyo saw it", count = v.apps.size) }
                    v.apps.forEach { a -> item(key = "ap-${a.source}") { AppProvenanceRow(a, appText(a, appLabel), onOpen = { nav.to(DioWorldRoutes.app(a.pkg)) }) } }
                }
                item(key = "ap-all") { ViewAllButton("All apps", { nav.to(DioWorldRoutes.APPS) }, Modifier.padding(top = DioFreezeSpace.gap)) }
            }
        }
    }
}

private fun LazyListScope.overview(
    v: DioAreaView, ui: DioWorldUi, appLabel: (String) -> String, open: (DioSituation) -> Unit, nav: Nav,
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
                            .clickable(role = Role.Button, onClickLabel = "Open ${appText(a, appLabel)}") { nav.to(DioWorldRoutes.app(a.pkg)) },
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

/** Area colour, sign, title and real-count summary; the dominant type's scene; the leading situation's lifecycle. */
@Composable
private fun AreaHero(areaId: String, v: DioAreaView, zone: ZoneId, onOpen: (DioSituation) -> Unit) {
    val c = DioFreezeTheme.colors
    val hue = c.area(areaId)
    val label = v.area?.label ?: areaId
    Column(Modifier.fillMaxWidth().padding(top = DioFreezeSpace.tight)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(DioFreezeShape.pill).background(hue.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                Icon(dioAreaGlyph(areaId).vector, contentDescription = null, tint = hue, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(DioFreezeSpace.gap))
            Column(Modifier.weight(1f)) {
                Text(label, style = DioFreezeType.headline, color = c.ink, modifier = Modifier.semantics { heading() })
                Text(DioAreaText.summary(v), style = DioFreezeType.body, color = c.inkSoft)
            }
            if (v.needsMe.isNotEmpty()) PrototypeMarker()
        }
        v.area?.coverage?.let(DioCoverageText::areaLine)?.let { Text(it, style = DioFreezeType.meta, color = c.coverageInk, modifier = Modifier.padding(top = DioFreezeSpace.hair)) }
        Spacer(Modifier.height(DioFreezeSpace.gap))
        Box(Modifier.fillMaxWidth().height(168.dp).clip(DioFreezeShape.hero).clearAndSetSemantics { }) {
            SituationScene(v.dominantType ?: DioSituationType.OTHER, Modifier.fillMaxSize())
            Box(Modifier.align(Alignment.BottomStart).padding(DioFreezeSpace.inset).size(width = 36.dp, height = 4.dp).clip(DioFreezeShape.pill).background(hue))
        }
        v.lead?.let { s ->
            GlassSurface(Modifier.fillMaxWidth().padding(top = DioFreezeSpace.tight), onClick = { onOpen(s) }, clickLabel = "Open ${s.title}") {
                Text(s.title, style = DioFreezeType.rowTitle, color = c.ink)
                Text(s.statusLine, style = DioFreezeType.body, color = c.tone(DioGrammarStyle.tone(s.grammar)).ink)
                Spacer(Modifier.height(DioFreezeSpace.tight))
                SituationLifecycle(s.stages, zone)
            }
        }
    }
}
