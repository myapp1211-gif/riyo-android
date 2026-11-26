package com.riyo.app.ui.dio.archive

import com.riyo.app.ui.storageRead
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.riyo.app.AppContainer
import com.riyo.app.domain.engine.HistoryFilter
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.archive.DioArchive
import com.riyo.app.domain.engine.dio.archive.DioArchiveCount
import com.riyo.app.domain.engine.dio.archive.DioArchiveModel
import com.riyo.app.domain.engine.dio.archive.DioArchived
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIconTile
import com.riyo.app.ui.dio.DioEmptyState
import com.riyo.app.ui.dio.DioEntryRow
import com.riyo.app.ui.dio.DioIcons
import com.riyo.app.ui.dio.DioRoutes
import com.riyo.app.ui.dio.DioScaffold
import com.riyo.app.ui.dio.DioSectionHeader
import com.riyo.app.ui.dio.DioSpace
import com.riyo.app.ui.dio.DioSurface
import com.riyo.app.ui.dio.DioTheme
import com.riyo.app.ui.dio.DioType
import com.riyo.app.ui.dio.dioSourceFlow
import com.riyo.app.ui.dio.dioViewModelFactory
import com.riyo.app.ui.dio.rememberDioCoverage
import com.riyo.app.ui.dio.situations.DIO_READING_NOTE
import com.riyo.app.ui.dio.situations.DioCaption
import com.riyo.app.ui.dio.situations.DioShowMore
import com.riyo.app.ui.dio.situations.DioTag
import com.riyo.app.ui.dio.situations.dioSituation
import com.riyo.app.ui.dio.situations.placeOf
import com.riyo.app.ui.dio.situations.stcaCoverage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/*
 * DIO PROTOTYPE — ARCHIVE (stream stca). "Archive" is an owner-approved PROTOTYPE name (OWNER-DIO-PROTOTYPE-1015), with
 * no signed basis yet (rev 2.6 :379, :673; AM-5). Owner meaning: finished/settled situations and threads within the
 * EXISTING retention. Read-only over stored notifications (retention 1–30 days) and the content-free event ledger
 * (90 days); no new storage, no retention change, no action. Read model: domain/engine/dio/archive/DioArchive.kt.
 */

fun NavGraphBuilder.dioArchiveRoutes(nav: Nav) {
    composable(DioRoutes.ARCHIVE) { DioArchiveScreen(nav) }
}

data class DioArchiveState(val loaded: Boolean = false, val model: DioArchiveModel? = null, val paused: Boolean = false, val now: Long = 0)

/** One collection of dioSourceFlow (stored notifications) plus the event ledger (a different table, 90 days). */
class DioArchiveViewModel(c: AppContainer) : ViewModel() {
    val state: StateFlow<DioArchiveState> = combine(dioSourceFlow(c), c.ledger.observeEvents(DioArchive.LEDGER_DAYS)) { s, ledger ->
        DioArchiveState(true, DioArchive.of(s.all, ledger, s.now, s.zone, s.prefs.retentionDays, s.placeOf()), s.paused, s.now)
    }.storageRead(c, "DioArchiveViewModel.state").flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DioArchiveState())

    companion object { val Factory = dioViewModelFactory { DioArchiveViewModel(it) } }
}

private const val FIRST = 8

@Composable
fun DioArchiveScreen(nav: Nav) {
    val vm: DioArchiveViewModel = viewModel(factory = DioArchiveViewModel.Factory)
    val state by vm.state.collectAsStateWithLifecycle()
    val coverage = rememberDioCoverage(paused = state.paused, now = state.now.takeIf { it > 0 } ?: System.currentTimeMillis())
    var allSettled by rememberSaveable { mutableStateOf(false) }
    val c = DioTheme.colors

    DioScaffold(title = "Archive", nav = nav, subtitle = "What reached its end, within what Riyo keeps.") {
        stcaCoverage(coverage, nav)
        val m = state.model
        if (!state.loaded || m == null) {
            item(key = "loading") { DioEmptyState("Opening the archive…", null, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            return@DioScaffold
        }
        // The retention window, honestly, first.
        item(key = "retention") {
            DioSurface(modifier = Modifier.padding(top = DioSpace.tight)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RiyoIconTile(RiyoGlyphs.Data, c.inkSoft, size = DioSpace.touch - DioSpace.gap)
                    Spacer(Modifier.width(DioSpace.gap))
                    Text(DioArchive.retentionLine(m.retentionDays), style = DioType.body, color = c.ink, modifier = Modifier.weight(1f))
                }
            }
        }

        // 1. Events that reached their last stage, still with their notifications.
        item(key = "settled-h") { DioSectionHeader("Reached their end") }
        if (m.settled.isEmpty()) {
            item(key = "settled-empty") {
                if (coverage == VisibilityState.OBSERVING) DioEmptyState("No event in what Riyo keeps has reached its last stage.",
                    "A delivered parcel, a completed ride or a refund appears here once its notifications say so.")
                else DioEmptyState("Ended events appear here while Riyo can see your notifications.", null)
            }
        } else {
            val shown = if (allSettled) m.settled else m.settled.take(FIRST)
            shown.forEach { a -> item(key = "s-${a.key}") { ArchivedCard(a) { a.situationKey?.let { nav.to(dioSituation(it)) } ?: a.leadId?.let(nav::notification) } } }
            if (m.settled.size > FIRST) item(key = "s-more") { DioShowMore(allSettled, m.settled.size) { allSettled = !allSettled } }
        }

        // 2. Earlier: the content-free event ledger (notifications already gone).
        item(key = "earlier-h") { DioSectionHeader("Earlier, without notifications") }
        if (m.earlier.isEmpty()) {
            item(key = "earlier-empty") { DioCaption("Earlier ended events appear here for $LEDGER after their notifications are gone.") }
        } else {
            item(key = "earlier-note") { DioCaption("Riyo no longer keeps the notifications for these; only the kind, last stage, app and dates.") }
            m.earlier.take(FIRST).forEach { a -> item(key = "l-${a.key}") { ArchivedCard(a, onOpen = null) } }
        }
        item(key = "ledger") {
            DioEntryRow(DioIcons.Ledger, c.green, "Life ledger", "Every real-world event Riyo followed, month by month.") { nav.to(Routes.LEDGER) }
        }

        // 3. Attention that ended, as History counts it.
        item(key = "ended-h") { DioSectionHeader("Attention that ended") }
        m.counts.forEach { k -> item(key = "k-${k.filter.name}") { CountRow(k) { nav.to(Routes.HISTORY) } } }
        item(key = "ended-note") {
            DioCaption("Handled means you marked it. Riyo never calls something handled because it left your notification shade.")
        }
        item(key = "reading") { DioCaption(DIO_READING_NOTE, Modifier.padding(top = DioSpace.tight)) }
    }
}

private const val LEDGER = "${DioArchive.LEDGER_DAYS} days"

@Composable
private fun ArchivedCard(a: DioArchived, onOpen: (() -> Unit)?) {
    val c = DioTheme.colors
    DioSurface(onClick = onOpen, clickLabel = onOpen?.let { "Open ${a.title}" }, modifier = Modifier.padding(bottom = DioSpace.tight)) {
        Row(verticalAlignment = Alignment.Top) {
            RiyoIconTile(DioIcons.event(a.eventKind), c.inkSoft, size = DioSpace.touch - DioSpace.tight)
            Spacer(Modifier.width(DioSpace.gap))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(DioSpace.hair)) {
                Text(a.title, style = DioType.rowTitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(a.stage + if (a.updates > 1) " · ${a.updates} updates" else "", style = DioType.body, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (a.cancelled) DioTag("Did not complete")
                Text(listOfNotNull(a.whenLine, a.appName, a.place?.label).joinToString(" · "), style = DioType.caption, color = c.inkSoft,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun HistoryFilter.glyph(): RiyoGlyph = when (this) {
    HistoryFilter.HANDLED -> RiyoGlyphs.Handled
    HistoryFilter.NOT_IMPORTANT -> RiyoGlyphs.NotImportant
    HistoryFilter.EXPIRED -> RiyoGlyphs.Later
    HistoryFilter.KEPT_QUIET -> DioIcons.HeldQuietly
    HistoryFilter.ALL -> RiyoGlyphs.History
}

/** One History filter as a row: its shipped label, what it means, how many Riyo keeps. Opens History. */
@Composable
private fun CountRow(k: DioArchiveCount, onOpen: () -> Unit) {
    val c = DioTheme.colors
    val what = when (k.filter) {
        HistoryFilter.HANDLED -> "you marked handled"
        HistoryFilter.NOT_IMPORTANT -> "you marked not important"
        HistoryFilter.EXPIRED -> "whose time passed, or that a newer update replaced"
        HistoryFilter.KEPT_QUIET -> "Riyo kept out of your attention when they came"
        HistoryFilter.ALL -> ""
    }
    val body = if (k.count == 1) "1 notification $what" else "${k.count} notifications $what"
    DioEntryRow(k.filter.glyph(), c.inkSoft, k.filter.label, body, onClick = onOpen)
}
