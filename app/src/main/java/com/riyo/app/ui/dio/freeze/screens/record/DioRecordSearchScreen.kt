package com.riyo.app.ui.dio.freeze.screens.record

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.dio.freeze.CardAction
import com.riyo.app.ui.dio.freeze.DioFilter
import com.riyo.app.ui.dio.freeze.DioFreezeSectionHeader
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.dio.freeze.DioFreezeTheme
import com.riyo.app.ui.dio.freeze.DioFreezeType
import com.riyo.app.ui.dio.freeze.DioGrammarStyle
import com.riyo.app.ui.dio.freeze.FilterChips
import com.riyo.app.ui.dio.freeze.GlassSurface
import com.riyo.app.ui.dio.freeze.SearchSurface
import com.riyo.app.ui.dio.freeze.SituationCard
import com.riyo.app.ui.dio.freeze.rememberAppLabel
import com.riyo.app.ui.dio.freeze.tone
import com.riyo.app.ui.dio.rememberDioCoverage

/*
 * dio/w/search — SEARCH (P1; mockup 10). "Search your digital world…": deterministic word-prefix matching over situation
 * titles, status lines and source app labels only (never message text), semantic chips over DioSituationType groups,
 * intent rows (two fixed phrases + DioSearchIntents.suggest). No AI, no ranking model, no stored query, no recent searches.
 */
@Composable
fun DioRecordSearchScreen(nav: Nav) {
    val vm: DioRecordSearchViewModel = viewModel(factory = DioRecordSearchViewModel.Factory)
    val w by vm.world.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val chip by vm.chip.collectAsStateWithLifecycle()
    val focus by vm.focus.collectAsStateWithLifecycle()
    val coverage = rememberDioCoverage(paused = w.paused, now = w.now.takeIf { it > 0 } ?: System.currentTimeMillis())
    LaunchedEffect(coverage) { vm.visibility.value = coverage }
    val appLabel = rememberAppLabel()

    val world = w.world
    val view = remember(world, query, chip, focus) { world?.let { DioRecordSearch.view(it, query, chip, focus, appLabel) } }

    RecordPage {
        recordHeader(nav, DioRecordWords.SEARCH_TITLE, DioRecordWords.SEARCH_SUBTITLE)
        if (!w.loaded || view == null || world == null) { recordLoading(); return@RecordPage }

        item(key = "search") {
            SearchSurface(query, { vm.query.value = it }, view.intents, onIntent = { i ->
                when {
                    DioRecordSearch.narrows(i) -> { vm.focus.value = DioSearchFocus(i.label, i.target); vm.query.value = "" }
                    i.target.startsWith("area:") -> nav.to(DioRecordRoutes.area(i.target.removePrefix("area:")))
                    i.target.startsWith("situation:") -> nav.to(DioRecordRoutes.situation(i.target.removePrefix("situation:")))
                    else -> Unit
                }
            })
        }
        item(key = "chips") {
            FilterChips(DioSearchChip.entries.map { c -> DioFilter(c.name, c.label, world.situations.count(c::accepts)) }, chip.name,
                { vm.chip.value = DioSearchChip.valueOf(it) })
        }
        focus?.let { f ->
            item(key = "focus") {
                val c = DioFreezeTheme.colors
                GlassSurface(Modifier.fillMaxWidth(), padding = DioFreezeSpace.tight) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${DioRecordWords.SHOWING}: ${f.label}", style = DioFreezeType.rowTitle, color = c.ink,
                            modifier = Modifier.weight(1f).padding(start = DioFreezeSpace.tight))
                        CardAction(DioRecordWords.CLEAR, { vm.focus.value = null }, c.energyInk)
                    }
                }
            }
        }
        recordObservingNotice(w.state, nav)

        if (view.searching && view.count == 0) {
            item(key = "empty") { RecordEmpty(DioRecordSearch.emptyLine(query, focus)) }
        }
        view.groups.forEach { (g, list) ->
            item(key = "h:${g.name}") {
                DioFreezeSectionHeader(DioRecordSearch.groupTitle(g), count = list.size, prototype = DioGrammarStyle.prototypeMarked(g),
                    accent = DioFreezeTheme.colors.tone(DioGrammarStyle.tone(g)).accent,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            list.forEach { s ->
                item(key = "s:${g.name}:${s.id}") {
                    SituationCard(s, appLabel, w.now, w.zone, onOpen = { nav.to(DioRecordRoutes.situation(it.id)) })
                }
            }
        }
        item(key = "scope") { RecordCaption(DioRecordWords.SEARCH_SCOPE, Modifier.padding(top = DioFreezeSpace.gap)) }
    }
}
