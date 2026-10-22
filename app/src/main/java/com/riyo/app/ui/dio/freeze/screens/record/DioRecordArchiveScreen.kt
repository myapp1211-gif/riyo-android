package com.riyo.app.ui.dio.freeze.screens.record

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.ui.Nav
import com.riyo.app.ui.dio.freeze.ArchiveItem
import com.riyo.app.ui.dio.freeze.DioFilter
import com.riyo.app.ui.dio.freeze.DioFogMark
import com.riyo.app.ui.dio.freeze.DioFreezeSectionHeader
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.dio.freeze.DioSmallCaps
import com.riyo.app.ui.dio.freeze.FilterChips
import com.riyo.app.ui.dio.freeze.rememberAppLabel
import com.riyo.app.ui.dio.rememberDioCoverage

/*
 * dio/w/archive — ARCHIVE (DAY DIAL language; TideArchive mockup). The model's SETTLED situations within the existing
 * retention window (no new storage, no ledger), newest first. All and Dates are one chronological list with a header per
 * period/day and a fog mark wherever Riyo couldn't see (a settled thing in those hours may be missing); Apps and Areas
 * group instead, with the gaps listed above. The retention line closes the page. Each row opens its situation
 * (dio/w/situation/{id}). The title stays the neutral "Archive" ("Washed ashore" is only the mockup's name).
 */
@Composable
fun DioRecordArchiveScreen(nav: Nav) {
    val vm: DioRecordArchiveViewModel = viewModel(factory = DioRecordArchiveViewModel.Factory)
    val w by vm.world.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val coverage = rememberDioCoverage(paused = w.paused, now = w.now.takeIf { it > 0 } ?: System.currentTimeMillis())
    LaunchedEffect(coverage) { vm.visibility.value = coverage }
    DioArchiveContent(w, filter, { vm.filter.value = it }, go = { nav.to(it) }, back = nav::back)
}

/** The Archive for a given state (the screen without its ViewModel and NavController: shown by tests). */
@Composable
internal fun DioArchiveContent(w: DioRecordWorld, filter: DioArchiveFilter, setFilter: (DioArchiveFilter) -> Unit, go: (String) -> Unit, back: () -> Unit) {
    val appLabel = rememberAppLabel()
    val world = w.world
    val view = remember(world, filter, w.now, w.state, w.gaps, w.retentionDays) {
        world?.let { DioRecordArchive.view(it, filter, w.now, w.zone, w.retentionDays, appLabel, w.state, w.gaps) }
    }

    RecordPage {
        recordHeader(back, DioRecordWords.ARCHIVE_TITLE, DioRecordWords.ARCHIVE_SUBTITLE)
        if (!w.loaded || view == null) { recordLoading(); return@RecordPage }

        item(key = "ribbon") { com.riyo.app.ui.dio.freeze.DioDayRibbon(w.gaps, w.now, w.zone, observing = w.state == com.riyo.app.domain.engine.VisibilityState.OBSERVING, observingSince = w.world?.observingSince) }
        item(key = "filter") {
            FilterChips(DioArchiveFilter.entries.map { DioFilter(it.name, it.label) }, filter.name, { setFilter(DioArchiveFilter.valueOf(it)) })
        }
        recordObservingNotice(w.state, go)
        val chronological = filter == DioArchiveFilter.ALL || filter == DioArchiveFilter.DATES
        // Chronological lists carry their fog inline; grouped lists list the gaps above.
        if (view.coverage != DioCoverage.COVERED && !chronological) recordGaps(view.gaps, w.now, w.zone, go)

        if (view.items.isEmpty() && (!chronological || view.gaps.isEmpty())) {
            item(key = "empty") { RecordEmpty(DioRecordArchive.emptyLine(view, w.state)) }
        } else if (chronological) {
            DioRecordArchive.timeline(view, w.now, w.zone).forEachIndexed { i, e ->
                when (e) {
                    is DioRecordArchive.Entry.Header -> item(key = "h:${e.key}:$i") { DioSmallCaps(e.label) }
                    is DioRecordArchive.Entry.Item -> item(key = "s:${e.situation.id}") {
                        ArchiveItem(e.situation, appLabel, w.zone, onOpen = { go(DioRecordRoutes.situation(it.id)) })
                    }
                    is DioRecordArchive.Entry.Fog -> item(key = "fog:${e.gap.first}") {
                        DioFogMark(e.title, e.body, Modifier.padding(vertical = DioFreezeSpace.tight))
                    }
                }
            }
        } else {
            view.groups.forEach { g ->
                item(key = "h:${g.key}") { DioFreezeSectionHeader(g.label, count = g.items.size) }
                g.items.forEach { s ->
                    item(key = "${g.key}|${s.id}") {
                        ArchiveItem(s, appLabel, w.zone, onOpen = { go(DioRecordRoutes.situation(it.id)) })
                    }
                }
            }
        }
        if (view.coverage != DioCoverage.COVERED && view.items.isNotEmpty()) {
            item(key = "partial") { RecordCaption(DioRecordWords.PARTIAL_NOTE, Modifier.padding(top = DioFreezeSpace.tight)) }
        }
        item(key = "retention") {
            RecordCaption(DioRecordArchive.retentionLine(w.retentionDays), Modifier.padding(top = DioFreezeSpace.section))
        }
    }
}
