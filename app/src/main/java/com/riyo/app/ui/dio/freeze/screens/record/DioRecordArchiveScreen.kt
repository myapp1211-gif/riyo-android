package com.riyo.app.ui.dio.freeze.screens.record

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.ui.Nav
import com.riyo.app.ui.dio.freeze.ArchiveItem
import com.riyo.app.ui.dio.freeze.DioFilter
import com.riyo.app.ui.dio.freeze.DioFreezeSectionHeader
import com.riyo.app.ui.dio.freeze.DioFreezeTheme
import com.riyo.app.ui.dio.freeze.DioFreezeType
import com.riyo.app.ui.dio.freeze.FilterChips
import com.riyo.app.ui.dio.freeze.GlassSurface
import com.riyo.app.ui.dio.freeze.rememberAppLabel
import com.riyo.app.ui.dio.rememberDioCoverage

/*
 * dio/w/archive — ARCHIVE (P1; mockup 9). The model's SETTLED situations within the existing retention window (no new
 * storage, no ledger), newest first, grouped by period (All), source app (Apps), area (Areas) or day (Dates). Each opens
 * its situation (dio/w/situation/{id}).
 */
@Composable
fun DioRecordArchiveScreen(nav: Nav) {
    val vm: DioRecordArchiveViewModel = viewModel(factory = DioRecordArchiveViewModel.Factory)
    val w by vm.world.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val coverage = rememberDioCoverage(paused = w.paused, now = w.now.takeIf { it > 0 } ?: System.currentTimeMillis())
    LaunchedEffect(coverage) { vm.visibility.value = coverage }
    val appLabel = rememberAppLabel()

    val world = w.world
    val view = remember(world, filter, w.now, w.state, w.gaps, w.retentionDays) {
        world?.let { DioRecordArchive.view(it, filter, w.now, w.zone, w.retentionDays, appLabel, w.state, w.gaps) }
    }

    RecordPage {
        recordHeader(nav, DioRecordWords.ARCHIVE_TITLE, DioRecordWords.ARCHIVE_SUBTITLE)
        if (!w.loaded || view == null) { recordLoading(); return@RecordPage }

        item(key = "retention") {
            val c = DioFreezeTheme.colors
            GlassSurface(Modifier.fillMaxWidth()) {
                Text(DioRecordArchive.retentionLine(w.retentionDays), style = DioFreezeType.body, color = c.inkSoft)
            }
        }
        item(key = "filter") {
            FilterChips(DioArchiveFilter.entries.map { DioFilter(it.name, it.label) }, filter.name, { vm.filter.value = DioArchiveFilter.valueOf(it) })
        }
        recordObservingNotice(w.state, nav)
        if (view.coverage != DioCoverage.COVERED) recordGaps(view.gaps, w.now, w.zone, nav)

        if (view.items.isEmpty()) {
            item(key = "empty") { RecordEmpty(DioRecordArchive.emptyLine(view, w.state)) }
        } else {
            view.groups.forEach { g ->
                item(key = "h:${g.key}") { DioFreezeSectionHeader(g.label, count = g.items.size) }
                g.items.forEach { s ->
                    item(key = "${g.key}|${s.id}") {
                        GlassSurface(Modifier.fillMaxWidth(), padding = 4.dp) {
                            ArchiveItem(s, appLabel, w.zone, onOpen = { nav.to(DioRecordRoutes.situation(it.id)) })
                        }
                    }
                }
            }
        }
        if (view.coverage != DioCoverage.COVERED && view.items.isNotEmpty()) {
            item(key = "partial") { RecordCaption(DioRecordWords.PARTIAL_NOTE, Modifier.padding(top = 8.dp)) }
        }
    }
}
