package com.riyo.app.ui.dio.changes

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
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.changes.DioChange
import com.riyo.app.domain.engine.dio.changes.DioChangeDay
import com.riyo.app.domain.engine.dio.changes.DioChangeType
import com.riyo.app.domain.engine.dio.changes.DioChanges
import com.riyo.app.domain.engine.dio.situations.DioSituations
import com.riyo.app.ui.Nav
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIconTile
import com.riyo.app.ui.design.RiyoSegmented
import com.riyo.app.ui.dio.DioEmptyState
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
import com.riyo.app.ui.dio.situations.DioTag
import com.riyo.app.ui.dio.situations.dioSituation
import com.riyo.app.ui.dio.situations.placeOf
import com.riyo.app.ui.dio.situations.stcaCoverage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/*
 * DIO PROTOTYPE — CHANGES (stream stca). "Changes" is an owner-approved PROTOTYPE name (OWNER-DIO-PROTOTYPE-1015), still
 * PROPOSED (rev 2.6 :123, :457; AM-6). What changed in the user's digital world, within retention, newest first and
 * grouped by day: event stage moves, changes to plans, updates replaced by newer ones, due dates and amounts updated in
 * place. No absence claim, no attention instance, no alert. Read model: domain/engine/dio/changes/DioChanges.kt.
 */

fun NavGraphBuilder.dioChangesRoutes(nav: Nav) {
    composable(DioRoutes.CHANGES) { DioChangesScreen(nav) }
}

data class DioChangesState(
    val loaded: Boolean = false,
    val period: SpioPeriod = SpioPeriod.TODAY,
    val days: List<DioChangeDay> = emptyList(),
    val paused: Boolean = false,
    val now: Long = 0,
)

class DioChangesViewModel(c: AppContainer) : ViewModel() {
    val period = MutableStateFlow(SpioPeriod.TODAY)
    val state: StateFlow<DioChangesState> = combine(dioSourceFlow(c), period) { s, p ->
        val changes = DioChanges.of(s.all, s.now, s.zone, p.days, s.inputs, s.placeOf())
        DioChangesState(true, p, DioChanges.byDay(changes, s.now, s.zone), s.paused, s.now)
    }.storageRead(c, "DioChangesViewModel.state").flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DioChangesState())

    companion object { val Factory = dioViewModelFactory { DioChangesViewModel(it) } }
}

@Composable
fun DioChangesScreen(nav: Nav) {
    val vm: DioChangesViewModel = viewModel(factory = DioChangesViewModel.Factory)
    val state by vm.state.collectAsStateWithLifecycle()
    val period by vm.period.collectAsStateWithLifecycle()
    val coverage = rememberDioCoverage(paused = state.paused, now = state.now.takeIf { it > 0 } ?: System.currentTimeMillis())
    val span = if (period == SpioPeriod.TODAY) "in the last 24 hours" else "in the last 7 days"

    DioScaffold(title = "Changes", nav = nav, subtitle = "Updates Riyo recorded to things already in progress.") {
        stcaCoverage(coverage, nav)
        item(key = "period") {
            RiyoSegmented(SpioPeriod.entries.map { it.label }, period.ordinal, onSelect = { vm.period.value = SpioPeriod.entries[it] },
                modifier = Modifier.padding(top = DioSpace.tight))
        }
        if (!state.loaded) {
            item(key = "loading") { DioEmptyState("Opening changes…", null, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            return@DioScaffold
        }
        if (state.days.isEmpty()) {
            item(key = "empty") {
                // Riyo's record only, and only while it can see; never "nothing changed" or "nothing happened".
                if (coverage == VisibilityState.OBSERVING) DioEmptyState("Riyo recorded no updates to things in progress $span.",
                    "When a parcel moves on, a flight changes or a due date is updated, it appears here.", glyph = DioIcons.Changes)
                else DioEmptyState("Changes appear here while Riyo can see your notifications.", null, glyph = DioIcons.Coverage)
            }
        }
        state.days.forEach { day ->
            item(key = "d-${day.label}") { DioSectionHeader(day.label) }
            day.changes.forEach { ch -> item(key = "c-${ch.key}") { ChangeCard(ch) { open(nav, ch) } } }
        }
        item(key = "reading") {
            Column(Modifier.padding(top = DioSpace.gap)) {
                DioCaption(DIO_READING_NOTE)
                DioCaption("Changes come from the notifications Riyo still keeps; older ones leave with them.")
            }
        }
    }
}

private fun open(nav: Nav, ch: DioChange) = if (ch.situationKey != null) nav.to(dioSituation(ch.situationKey)) else nav.notification(ch.notificationId)

private fun DioChange.glyph(): RiyoGlyph = when (type) {
    DioChangeType.DUE_DATE, DioChangeType.AMOUNT -> RiyoGlyphs.Money
    DioChangeType.REPLACED -> RiyoGlyphs.Notification
    else -> eventKind?.let(DioIcons::event) ?: DioIcons.Changes
}

@Composable
private fun ChangeCard(ch: DioChange, onOpen: () -> Unit) {
    val c = DioTheme.colors
    val tint = when (ch.type) {
        DioChangeType.PLAN_CHANGE -> c.orange
        DioChangeType.DUE_DATE, DioChangeType.AMOUNT -> c.orange
        DioChangeType.REPLACED -> c.inkSoft
        else -> c.green
    }
    DioSurface(onClick = onOpen, clickLabel = "Open ${ch.title}", modifier = Modifier.padding(bottom = DioSpace.tight)) {
        Row(verticalAlignment = Alignment.Top) {
            RiyoIconTile(ch.glyph(), tint, size = DioSpace.touch - DioSpace.tight)
            Spacer(Modifier.width(DioSpace.gap))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(DioSpace.hair)) {
                Text(ch.title, style = DioType.rowTitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(ch.line, style = DioType.body, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                DioTag(ch.type.tag)
                Text(listOfNotNull(DioSituations.clock(ch.at, java.time.ZoneId.systemDefault()), ch.appName, ch.place?.label).joinToString(" · "),
                    style = DioType.caption, color = c.inkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
