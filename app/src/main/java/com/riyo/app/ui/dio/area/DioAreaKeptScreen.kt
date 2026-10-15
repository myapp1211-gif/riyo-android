package com.riyo.app.ui.dio.area

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.model.SpaceIds
import com.riyo.app.ui.Nav
import com.riyo.app.ui.dio.DioEmptyState
import com.riyo.app.ui.dio.DioIcons
import com.riyo.app.ui.dio.DioScaffold
import com.riyo.app.ui.dio.DioSectionHeader
import com.riyo.app.ui.dio.DioSpace
import com.riyo.app.ui.dio.DioTheme
import com.riyo.app.ui.dio.rememberDioCoverage

/*
 * DIO PROTOTYPE — "Everything Riyo kept here": the deeper view of one area (areas + detail stream). The area page's own
 * grouping (SpaceThreads: a conversation, an event, or an app's notifications), newest first, never ordered or labelled
 * by attention (N-21 / AM-9). No message text: conversations open the existing ThreadScreen; events and apps open this
 * stream's item view, which opens the existing item detail.
 */
@Composable
fun DioAreaKeptScreen(nav: Nav, areaId: String, start: SpioPeriod) {
    val vm: DioAreaKeptViewModel = viewModel(key = "dio-area-kept-$areaId", factory = DioAreaKeptViewModel.factory(areaId, start))
    val kept by vm.kept.collectAsStateWithLifecycle()
    val period by vm.period.collectAsStateWithLifecycle()
    val coverage = rememberDioCoverage(paused = kept.paused, now = kept.now.takeIf { it > 0 } ?: System.currentTimeMillis())
    val observing = coverage == VisibilityState.OBSERVING
    val c = DioTheme.colors
    val label = kept.label.ifBlank { SpaceIds.defaultOf(areaId)?.label ?: "Your area" }
    val span = DioAreaWords.span(period)

    DioScaffold(title = "Everything Riyo kept here", nav = nav, subtitle = "$label, $span") {
        dioAreaCoverage(coverage, nav)
        item(key = "period") { DioPeriodSwitch(period) { vm.period.value = it } }
        if (!kept.loaded) { item(key = "loading") { DioAreaLoading() }; return@DioScaffold }
        if (!kept.exists) {
            item(key = "gone") { DioEmptyState("This area is no longer in Riyo.", "Notifications Riyo kept here before are still in History.", modifier = Modifier.padding(top = DioSpace.gap)) }
            return@DioScaffold
        }
        if (kept.kept == 0) {
            item(key = "none") {
                DioEmptyState(DioAreaWords.state(label, 0, period, observing), "What Riyo keeps in $label appears here, grouped as conversations, events and apps.",
                    modifier = Modifier.padding(top = DioSpace.gap))
            }
            return@DioScaffold
        }
        item(key = "summary") { DioAreaTextLines(listOf(DioAreaWords.state(label, kept.kept, period, observing)), Modifier.padding(top = DioSpace.gap)) }

        if (kept.conversations.isNotEmpty()) {
            item(key = "conv-h") { DioSectionHeader("Conversations", prototype = true) }
            kept.conversations.forEach { r ->
                item(key = r.key) { DioAreaRowView(DioIcons.Threads, c.teal, r.title, "${r.body} · ${r.appName} · ${whenText(r.at)}", { nav.thread(r.ref) }) }
            }
        }
        if (kept.events.isNotEmpty()) {
            item(key = "ev-h") { DioSectionHeader("Events", prototype = true) }
            kept.events.forEach { r ->
                item(key = r.key) {
                    DioAreaRowView(r.eventKind?.let(DioIcons::event) ?: DioIcons.Situations, c.orange, r.title,
                        "${r.body} · ${r.appName} · ${whenText(r.at)}", { nav.to(DioAreaRoutes.item(areaId, r.ref)) })
                }
            }
        }
        if (kept.fromApps.isNotEmpty()) {
            item(key = "apps-h") { DioSectionHeader("From apps", prototype = true) }
            kept.fromApps.forEach { r ->
                item(key = r.key) {
                    DioAreaAppRow(DioAreaApp(r.packageName, r.appName, 0, r.at), period, label = "${r.body} · latest: ${whenText(r.at)}") {
                        nav.to(DioAreaRoutes.item(areaId, r.ref))
                    }
                }
            }
        }
    }
}
