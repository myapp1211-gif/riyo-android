package com.riyo.app.ui.dio.threads

import com.riyo.app.ui.storageRead
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.riyo.app.AppContainer
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.threads.DioThreadItem
import com.riyo.app.domain.engine.dio.threads.DioThreadKind
import com.riyo.app.domain.engine.dio.threads.DioThreads
import com.riyo.app.domain.engine.dio.threads.DioThreadsModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIconTile
import com.riyo.app.ui.dio.DioEmptyState
import com.riyo.app.ui.dio.DioIcons
import com.riyo.app.ui.dio.DioRoutes
import com.riyo.app.ui.dio.DioScaffold
import com.riyo.app.ui.dio.DioSectionHeader
import com.riyo.app.ui.dio.DioSpace
import com.riyo.app.ui.dio.DioSurface
import com.riyo.app.ui.dio.DioTheme
import com.riyo.app.ui.dio.DioType
import com.riyo.app.ui.dio.PrototypeMarker
import com.riyo.app.ui.dio.dioSourceFlow
import com.riyo.app.ui.dio.dioViewModelFactory
import com.riyo.app.ui.dio.rememberDioCoverage
import com.riyo.app.ui.dio.situations.DioCaption
import com.riyo.app.ui.dio.situations.DioShowMore
import com.riyo.app.ui.dio.situations.dioSituation
import com.riyo.app.ui.dio.situations.placeOf
import com.riyo.app.ui.dio.situations.stcaCoverage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/*
 * DIO PROTOTYPE — THREADS (stream stca). "Threads" is an owner-approved PROTOTYPE name (OWNER-DIO-PROTOTYPE-1015), still
 * PROPOSED (rev 2.6 :457-458; AM-7). Shows only the groupings Riyo really makes (DioThreads.kt). The owner's larger
 * thread (a trip holding a flight, a stay, a ride) does not exist in Riyo: automatic grouping across kinds or apps would
 * be new inference (OD-A2, #49), so it appears only as a marked concept with no data. Naming clash with Riyo's existing
 * Communication Thread / Event Thread: docs/prototype/conflicts/stca.md.
 */

fun NavGraphBuilder.dioThreadsRoutes(nav: Nav) {
    composable(DioRoutes.THREADS) { DioThreadsScreen(nav) }
}

data class DioThreadsState(val loaded: Boolean = false, val model: DioThreadsModel = DioThreadsModel(emptyList(), emptyList(), emptyList()),
                           val paused: Boolean = false, val now: Long = 0)

class DioThreadsViewModel(c: AppContainer) : ViewModel() {
    val state: StateFlow<DioThreadsState> = dioSourceFlow(c).map { s ->
        DioThreadsState(true, DioThreads.of(s.all, s.now, s.zone, s.inputs, s.placeOf()), s.paused, s.now)
    }.storageRead(c, "DioThreadsViewModel.state").flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DioThreadsState())

    companion object { val Factory = dioViewModelFactory { DioThreadsViewModel(it) } }
}

private const val FIRST = 6

@Composable
fun DioThreadsScreen(nav: Nav) {
    val vm: DioThreadsViewModel = viewModel(factory = DioThreadsViewModel.Factory)
    val state by vm.state.collectAsStateWithLifecycle()
    val coverage = rememberDioCoverage(paused = state.paused, now = state.now.takeIf { it > 0 } ?: System.currentTimeMillis())
    var allEvents by rememberSaveable { mutableStateOf(false) }
    var allConversations by rememberSaveable { mutableStateOf(false) }
    val m = state.model

    DioScaffold(title = "Threads", nav = nav, subtitle = "Updates and conversations that belong together, as Riyo kept them.") {
        stcaCoverage(coverage, nav)
        if (!state.loaded) {
            item(key = "loading") { DioEmptyState("Opening threads…", null, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            return@DioScaffold
        }

        // 1. What Riyo really groups today.
        if (m.isEmpty) {
            item(key = "empty") {
                if (coverage == VisibilityState.OBSERVING) DioEmptyState("Riyo kept no updates that belong together yet.",
                    "When several notifications are about one parcel, trip or conversation, they appear here together.", glyph = DioIcons.Threads)
                else DioEmptyState("Threads appear here while Riyo can see your notifications.", null, glyph = DioIcons.Coverage)
            }
        }
        if (m.events.isNotEmpty()) {
            item(key = "ev-h") { DioSectionHeader("One thing, several updates") }
            val shown = if (allEvents) m.events else m.events.take(FIRST)
            shown.forEach { t -> item(key = "ev-${t.key}") { ThreadCard(t) { open(nav, t) } } }
            if (m.events.size > FIRST) item(key = "ev-more") { DioShowMore(allEvents, m.events.size) { allEvents = !allEvents } }
        }
        if (m.conversations.isNotEmpty()) {
            item(key = "cv-h") { DioSectionHeader("One conversation over time") }
            val shown = if (allConversations) m.conversations else m.conversations.take(FIRST)
            shown.forEach { t -> item(key = "cv-${t.key}") { ThreadCard(t) { open(nav, t) } } }
            if (m.conversations.size > FIRST) item(key = "cv-more") { DioShowMore(allConversations, m.conversations.size) { allConversations = !allConversations } }
        }
        if (m.acrossApps.isNotEmpty()) {
            item(key = "ap-h") { DioSectionHeader("Reported by several apps") }
            m.acrossApps.forEach { t -> item(key = "ap-${t.key}") { ThreadCard(t) { open(nav, t) } } }
        }
        if (!m.isEmpty) item(key = "how") {
            DioCaption("Riyo puts notifications together only when they share an app and a kind of event, a reference like an order or booking number, or a conversation. It never shows the reference itself.")
        }

        // 2. The owner's larger thread: PROPOSED, no data.
        item(key = "concept-h") { DioSectionHeader("Threads across situations", prototype = true) }
        item(key = "concept") { AcrossSituationsConcept() }
    }
}

private fun open(nav: Nav, t: DioThreadItem) = when {
    t.conversationId != null -> nav.thread(t.conversationId)
    t.situationKey != null -> nav.to(dioSituation(t.situationKey))
    else -> nav.notification(t.leadId)
}

private fun DioThreadItem.glyph(): RiyoGlyph = when (kind) {
    DioThreadKind.EVENT -> eventKind?.let(DioIcons::event) ?: DioIcons.Threads
    DioThreadKind.CONVERSATION -> RiyoGlyphs.Thread
    DioThreadKind.SAME_BILL, DioThreadKind.SAME_PAYMENT -> RiyoGlyphs.Money
}

@Composable
private fun ThreadCard(t: DioThreadItem, onOpen: () -> Unit) {
    val c = DioTheme.colors
    val tint = when (t.kind) {
        DioThreadKind.EVENT -> c.teal
        DioThreadKind.CONVERSATION -> c.aqua
        else -> c.orange
    }
    DioSurface(onClick = onOpen, clickLabel = "Open ${t.title}", modifier = Modifier.padding(bottom = DioSpace.tight)) {
        Row(verticalAlignment = Alignment.Top) {
            RiyoIconTile(t.glyph(), tint, size = DioSpace.touch - DioSpace.tight)
            Spacer(Modifier.width(DioSpace.gap))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(DioSpace.hair)) {
                Text(t.title, style = DioType.rowTitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.line, style = DioType.body, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(t.whenLine, t.appNames.joinToString(", "), t.place?.label).joinToString(" · "),
                    style = DioType.caption, color = c.inkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * The owner's concept of a larger thread, drawn as an outline with generic labels only. Contains NO user data, is
 * marked "Concept · not your data", and says plainly that this is a proposal awaiting a decision (AM-7).
 */
@Composable
private fun AcrossSituationsConcept() {
    val c = DioTheme.colors
    DioSurface {
        Row(verticalAlignment = Alignment.CenterVertically) { PrototypeMarker(label = "Concept · not your data") }
        Column(
            Modifier.fillMaxWidth().padding(vertical = DioSpace.gap)
                .drawBehind {
                    val w = DioSpace.hair.toPx() / 2
                    val dash = DioSpace.tight.toPx()
                    drawRoundRect(c.inkFaint, cornerRadius = CornerRadius(DioSpace.inset.toPx()),
                        style = Stroke(width = w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash / 2))))
                }
                .padding(DioSpace.inset)
                .clearAndSetSemantics { contentDescription = "Concept illustration, not your data: one larger thread holding a flight, a stay and a ride." },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(DioSpace.tight),
        ) {
            Text("one larger thread", style = DioType.caption, color = c.inkSoft, textAlign = TextAlign.Center)
            Row(horizontalArrangement = Arrangement.spacedBy(DioSpace.gap), verticalAlignment = Alignment.CenterVertically) {
                ConceptPart(RiyoGlyphs.Travel, "flight")
                Text("·", style = DioType.body, color = c.inkFaint)
                ConceptPart(RiyoGlyphs.Home, "stay")
                Text("·", style = DioType.body, color = c.inkFaint)
                ConceptPart(RiyoGlyphs.Ride, "ride")
            }
        }
        Text("Riyo doesn't put different situations together today, such as a flight, a stay and a ride on one trip.",
            style = DioType.body, color = c.ink)
        Text("Threads like this are a proposal waiting for a decision. Riyo would never group them by guessing; one way would be for you to put them together yourself.",
            style = DioType.body, color = c.inkSoft, modifier = Modifier.padding(top = DioSpace.hair))
    }
}

@Composable
private fun ConceptPart(glyph: RiyoGlyph, label: String) {
    val c = DioTheme.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(DioSpace.hair),
        modifier = Modifier.padding(DioSpace.hair)) {
        RiyoIconTile(glyph, c.inkFaint, size = DioSpace.touch - DioSpace.gap)
        Text(label, style = DioType.caption, color = c.inkSoft)
    }
}
