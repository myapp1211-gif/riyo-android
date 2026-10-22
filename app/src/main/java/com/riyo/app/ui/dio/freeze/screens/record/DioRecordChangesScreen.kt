package com.riyo.app.ui.dio.freeze.screens.record

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.dio.freeze.ChangeCard
import com.riyo.app.ui.dio.freeze.DioFilter
import com.riyo.app.ui.dio.freeze.DioFreezeSectionHeader
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.dio.freeze.DioTime
import com.riyo.app.ui.dio.freeze.FilterChips
import com.riyo.app.ui.dio.freeze.GlassSurface
import com.riyo.app.ui.dio.rememberDioCoverage

/*
 * dio/w/changes — CHANGES (P0; mockup 6). "What's different since you last looked": the model's changes since the real
 * lastLooked, or a period (Today = the last 24 hours, 7 days), filtered by change type and grouped by day. Each change
 * opens its situation (dio/w/situation/{id}). Honest empty: "Nothing changed …" only when the window was fully observed.
 */
@Composable
fun DioRecordChangesScreen(nav: Nav) {
    val vm: DioRecordChangesViewModel = viewModel(factory = DioRecordChangesViewModel.Factory)
    val w by vm.world.collectAsStateWithLifecycle()
    val scopeChoice by vm.scope.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val coverage = rememberDioCoverage(paused = w.paused, now = w.now.takeIf { it > 0 } ?: System.currentTimeMillis())
    LaunchedEffect(coverage) { vm.visibility.value = coverage }
    DioChangesContent(w, scopeChoice, filter, { vm.scope.value = it }, { vm.filter.value = it }, go = { nav.to(it) }, back = nav::back)
}

/** The Changes page for a given state (the screen without its ViewModel and NavController: shown by tests). */
@Composable
internal fun DioChangesContent(
    w: DioRecordWorld, scopeChoice: DioChangeScope?, filter: DioChangeFilter,
    setScope: (DioChangeScope) -> Unit, setFilter: (DioChangeFilter) -> Unit, go: (String) -> Unit, back: () -> Unit,
) {
    val world = w.world
    val scope = scopeChoice ?: DioRecordChanges.defaultScope(w.lastLooked)
    val view = remember(world, scope, filter, w.lastLooked, w.now, w.state, w.gaps, w.retentionDays) {
        world?.let { DioRecordChanges.view(it.changes, scope, filter, w.lastLooked, w.now, w.zone, w.state, w.gaps, w.retentionDays) }
    }

    RecordPage {
        recordHeader(back, DioRecordWords.CHANGES_TITLE, DioRecordWords.CHANGES_SUBTITLE)
        if (!w.loaded || view == null) { recordLoading(); return@RecordPage }

        item(key = "ribbon") { com.riyo.app.ui.dio.freeze.DioDayRibbon(w.gaps, w.now, w.zone, observing = w.state == com.riyo.app.domain.engine.VisibilityState.OBSERVING, observingSince = w.world?.observingSince) }
        item(key = "scope") {
            val scopes = DioChangeScope.entries.filter { it != DioChangeScope.SINCE || w.lastLooked != null }
            FilterChips(scopes.map { DioFilter(it.name, it.label) }, view.scope.name, { setScope(DioChangeScope.valueOf(it)) })
        }
        item(key = "filter") {
            FilterChips(DioChangeFilter.entries.map { DioFilter(it.name, it.label, view.count(it)) }, filter.name,
                { setFilter(DioChangeFilter.valueOf(it)) })
        }
        item(key = "window") {
            val line = when {
                w.lastLooked == null -> DioRecordWords.NO_LAST_LOOKED
                view.scope == DioChangeScope.SINCE -> "Since ${DioTime.point(w.lastLooked!!, w.now, w.zone)}"
                else -> null
            }
            Column(Modifier.fillMaxWidth()) {
                if (line != null) RecordCaption(line)
                if (view.limitedByRetention) RecordCaption(DioRecordWords.RETENTION_WEEK)
            }
        }
        recordObservingNotice(w.state, go)
        recordGaps(view.gaps, w.now, w.zone, go)

        if (view.isEmpty) {
            item(key = "empty") { RecordEmpty(DioRecordChanges.emptyLine(view, w.state)) }
        } else {
            view.groups.forEach { g ->
                item(key = "h:${g.key}") { DioFreezeSectionHeader(g.label, count = g.changes.size) }
                g.changes.forEach { ch ->
                    item(key = "c:${ch.situationId}:${ch.type}:${ch.at}") {
                        ChangeCard(ch, w.now, w.zone, onOpen = { go(DioRecordRoutes.situation(it.situationId)) })
                    }
                }
            }
        }
        if (!view.isEmpty && view.coverage != com.riyo.app.domain.engine.dio.world.DioCoverage.COVERED) {
            item(key = "partial") { RecordCaption(DioRecordWords.PARTIAL_NOTE, Modifier.padding(top = DioFreezeSpace.tight)) }
        }
        item(key = "source") { RecordCaption(DioRecordWords.CHANGES_SOURCE, Modifier.padding(top = DioFreezeSpace.gap)) }
    }
}
