package com.riyo.app.ui.dio.situations

import com.riyo.app.ui.storageRead
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.riyo.app.AppContainer
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.situations.DioSituation
import com.riyo.app.domain.engine.dio.situations.DioSituationGroup
import com.riyo.app.domain.engine.dio.situations.DioSituationKind
import com.riyo.app.domain.engine.dio.situations.DioSituations
import com.riyo.app.ui.Nav
import com.riyo.app.ui.FlowObject
import com.riyo.app.ui.dio.home.CalmHome
import com.riyo.app.ui.dio.home.CalmHomeInDio
import com.riyo.app.ui.dio.home.CalmTarget
import com.riyo.app.ui.dio.home.rememberCalmHomeInDio
import androidx.compose.foundation.lazy.LazyListScope
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoSegmented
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/*
 * DIO PROTOTYPE — SITUATIONS (stream stca). "Situations" is an owner-approved PROTOTYPE name (OWNER-DIO-PROTOTYPE-1015),
 * still PROPOSED for production (rev 2.6 :457-458; AM-2, AM-3). A calm, uncapped view of what Riyo understood is in
 * progress: events (deliveries, rides, trips, refunds, applications), conversations that were surfaced or reached out,
 * and dated payments and appointments. Never "needs you", never NOW, never a count as a goal. Read-only: it writes
 * nothing, and opening it creates no attention instance. Read model: domain/engine/dio/situations/DioSituations.kt.
 */

/** Detail route: any situation key (open or closed) from Situations, Threads, Changes or Archive. */
const val DIO_SITUATION_ROUTE = "dio/situations/{key}"
fun dioSituation(key: String) = "dio/situations/" + android.net.Uri.encode(key)

fun NavGraphBuilder.dioSituationsRoutes(nav: Nav) {
    composable(DioRoutes.SITUATIONS) { DioSituationsScreen(nav) }
    composable(DIO_SITUATION_ROUTE, arguments = listOf(navArgument("key") { type = NavType.StringType })) { entry ->
        DioSituationDetailScreen(nav, entry.arguments?.getString("key").orEmpty())
    }
}

data class DioSituationsState(
    val loaded: Boolean = false,
    val situations: List<DioSituation> = emptyList(),
    val paused: Boolean = false,
    val now: Long = 0,
)

/** One collection of dioSourceFlow, mapped off the main thread. */
class DioSituationsViewModel(c: AppContainer) : ViewModel() {
    val state: StateFlow<DioSituationsState> = dioSourceFlow(c).map { s ->
        DioSituationsState(true, DioSituations.of(s.all, s.now, s.zone, s.inputs, s.placeOf()), s.paused, s.now)
    }.storageRead(c, "DioSituationsViewModel.state").flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DioSituationsState())

    companion object { val Factory = dioViewModelFactory { DioSituationsViewModel(it) } }
}

@Composable
fun DioSituationsScreen(nav: Nav) {
    val vm: DioSituationsViewModel = viewModel(factory = DioSituationsViewModel.Factory)
    val state by vm.state.collectAsStateWithLifecycle()
    val coverage = rememberDioCoverage(paused = state.paused, now = state.now.takeIf { it > 0 } ?: System.currentTimeMillis())
    var byArea by rememberSaveable { mutableIntStateOf(0) }
    // R-H3: what the calm Home sends to Dio, minus anything already listed as a situation.
    val fromHome = rememberCalmHomeInDio()
    val moved = fromHome?.let { list ->
        CalmHomeInDio.notInSituations(list, state.situations.map { it.key }.toSet(), state.situations.map { it.leadId }.toSet(),
            state.situations.mapNotNull { it.conversationId }.toSet())
    }.orEmpty()

    DioScaffold(title = "Situations", nav = nav, subtitle = "What Riyo understood is in progress, from your notifications.") {
        stcaCoverage(coverage, nav)
        if (!state.loaded) {
            item(key = "loading") { DioEmptyState("Opening situations…", null, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            return@DioScaffold
        }
        if (state.situations.isEmpty()) {
            item(key = "empty") {
                // Absence of Riyo's record is said only while Riyo can see (V4 Inv 1, Decision 9); never "nothing is happening".
                if (coverage == VisibilityState.OBSERVING) DioEmptyState("Riyo isn't following anything in progress right now.",
                    "Deliveries, rides, trips, refunds, conversations and due dates Riyo understands appear here.", glyph = DioIcons.Situations)
                else DioEmptyState("Situations appear here while Riyo can see your notifications.", null, glyph = DioIcons.Coverage)
            }
            movedFromHome(moved, nav)
            item(key = "links") { SituationLinks(nav) }
            return@DioScaffold
        }
        item(key = "mode") {
            RiyoSegmented(listOf("By time", "By area"), byArea, onSelect = { byArea = it }, modifier = Modifier.padding(top = DioSpace.tight))
        }
        if (byArea == 0) {
            state.situations.groupBy { it.group }.toSortedMap().forEach { (group, list) ->
                item(key = "h-${group.name}") { DioSectionHeader(group.label) }
                if (group == DioSituationGroup.NO_RECENT_UPDATE) item(key = "h-${group.name}-note") {
                    DioCaption("Riyo has had no new notification about these for a while. The last stage it read is shown; it may have moved on.")
                }
                list.forEach { s -> item(key = "s-${s.key}") { DioSituationCard(s) { nav.to(dioSituation(s.key)) } } }
            }
        } else {
            state.situations.groupBy { it.place?.label ?: "Other" }.toSortedMap().forEach { (area, list) ->
                item(key = "a-$area") { DioSectionHeader(area) }
                list.forEach { s -> item(key = "as-${s.key}") { DioSituationCard(s, showPlace = false) { nav.to(dioSituation(s.key)) } } }
            }
        }
        movedFromHome(moved, nav)
        item(key = "reading") { DioCaption(DIO_READING_NOTE, Modifier.padding(top = DioSpace.gap)) }
        item(key = "links") { SituationLinks(nav) }
    }
}

/** R-H3: the calm Home's NEXT/LATER objects, listed in Dio in Home's own words. Never "needs you" (V4:340). */
private fun LazyListScope.movedFromHome(moved: List<FlowObject>, nav: Nav) {
    if (moved.isEmpty()) return
    item(key = "home-h") { DioSectionHeader(CalmHomeInDio.HEADER, prototype = true) }
    item(key = "home-note") { DioCaption(CalmHomeInDio.NOTE) }
    moved.forEach { o ->
        item(key = "home-${o.key}") {
            val c = DioTheme.colors
            DioEntryRow(o.event?.kind?.let(DioIcons::event) ?: DioIcons.Situations, c.orange, o.title, CalmHomeInDio.line(o)) {
                when (val t = CalmHome.target(o)) {
                    is CalmTarget.Thread -> nav.thread(t.id)
                    is CalmTarget.Item -> nav.notification(t.id)
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun SituationLinks(nav: Nav) {
    val c = DioTheme.colors
    Column(Modifier.fillMaxWidth()) {
        DioSectionHeader("Around situations")
        DioEntryRow(DioIcons.Threads, c.teal, "Threads", "Updates and conversations that belong together.") { nav.to(DioRoutes.THREADS) }
        DioEntryRow(DioIcons.Changes, c.green, "Changes", "Updates Riyo recorded to things already in progress.") { nav.to(DioRoutes.CHANGES) }
        DioEntryRow(DioIcons.Archive, c.inkSoft, "Archive", "What reached its end, within what Riyo keeps.") { nav.to(DioRoutes.ARCHIVE) }
    }
}

// ------------------------------------------------------------------------------------------------ detail

data class DioSituationDetailState(val loaded: Boolean = false, val situation: DioSituation? = null, val now: Long = 0)

class DioSituationDetailViewModel(c: AppContainer, key: String) : ViewModel() {
    val state: StateFlow<DioSituationDetailState> = dioSourceFlow(c).map { s ->
        DioSituationDetailState(true, DioSituations.find(key, s.all, s.now, s.zone, s.inputs, s.placeOf()), s.now)
    }.storageRead(c, "DioSituationDetailViewModel.state").flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DioSituationDetailState())
}

/**
 * One situation: where it stands, its usual path (events), and every recorded step in Riyo's words, each opening the
 * existing item detail (rev 2.6 "Situation Detail" mapping, SPEC:456). Message text stays where Riyo already shows it:
 * in the item detail and the conversation, behind their own reveal (AD-13). No text is shown here.
 */
@Composable
fun DioSituationDetailScreen(nav: Nav, key: String) {
    val vm: DioSituationDetailViewModel = viewModel(key = "dio-situation-$key", factory = dioViewModelFactory { DioSituationDetailViewModel(it, key) })
    val state by vm.state.collectAsStateWithLifecycle()
    val s = state.situation
    val c = DioTheme.colors
    val subtitle = when (s?.kind) {
        DioSituationKind.EVENT -> "A real-world event Riyo followed through your notifications."
        DioSituationKind.CONVERSATION -> "A conversation, as Riyo kept it."
        DioSituationKind.DATED -> "A date Riyo read from your notifications."
        null -> null
    }
    DioScaffold(title = s?.title ?: "Situation", nav = nav, subtitle = subtitle) {
        if (!state.loaded) {
            item(key = "loading") { DioEmptyState("Opening…", null) }
            return@DioScaffold
        }
        if (s == null) {
            item(key = "gone") {
                DioEmptyState("Riyo no longer keeps this.", "Its notifications have passed the time Riyo keeps them, or were deleted.", glyph = DioIcons.Archive)
            }
            return@DioScaffold
        }
        item(key = "summary") {
            DioSurface(raised = true, modifier = Modifier.padding(top = DioSpace.tight)) {
                Text(s.stage, style = DioType.worldLine, color = c.ink)
                if (s.planChange) Row(Modifier.padding(top = DioSpace.hair)) { DioTag("Change to plans") }
                s.note?.let { Text(it, style = DioType.body, color = c.inkSoft, modifier = Modifier.padding(top = DioSpace.hair)) }
                val meta = listOfNotNull(s.whenLine.takeIf { it != s.stage }, s.appName, s.place?.label,
                    if (!s.open) "Reached its last stage" else null)
                Text(meta.joinToString(" · "), style = DioType.body, color = c.inkSoft, modifier = Modifier.padding(top = DioSpace.hair))
            }
        }
        if (s.path.isNotEmpty()) {
            item(key = "path-h") { DioSectionHeader("Its usual path") }
            item(key = "path") { PathList(s.path, s.pathIndex, s.stage, s.steps.map { it.label }.toSet()) }
        }
        item(key = "steps-h") { DioSectionHeader("What Riyo recorded") }
        s.steps.asReversed().take(MAX_STEPS).forEach { st ->
            item(key = "st-${st.notificationId}") {
                StepRow(st.label, listOfNotNull(DioSituations.clockOrDay(st.at, state.now), st.appName, st.identity).joinToString(" · ")) {
                    nav.notification(st.notificationId)
                }
            }
        }
        if (s.steps.size > MAX_STEPS) item(key = "more") {
            DioCaption("Showing the latest $MAX_STEPS of ${s.steps.size}." + if (s.conversationId != null) " The whole conversation is in the thread." else "")
        }
        if (s.kind != DioSituationKind.CONVERSATION) item(key = "reading") { DioCaption(DIO_READING_NOTE, Modifier.padding(top = DioSpace.tight)) }
        item(key = "open-h") { DioSectionHeader("Open") }
        s.conversationId?.let { tid ->
            item(key = "open-thread") {
                DioEntryRow(RiyoGlyphs.Thread, c.aqua, "Open the conversation", "Every message Riyo kept from it; text only when you choose to show it.") {
                    nav.thread(tid)
                }
            }
        }
        item(key = "open-lead") {
            DioEntryRow(DioIcons.History, c.teal, "Open the latest notification", "Riyo's detail view: what it is, why it was kept, what you can do.") {
                nav.notification(s.leadId)
            }
        }
    }
}

private const val MAX_STEPS = 30

@Composable
private fun PathList(path: List<String>, index: Int?, stage: String, recorded: Set<String>) {
    val c = DioTheme.colors
    DioSurface {
        path.forEachIndexed { i, label ->
            val current = i == index
            // Integration fix (emulator pass): a stage before the current one is "Passed" only when Riyo recorded it.
            // An unrecorded stage (e.g. "In transit" when no such notification came) is drawn hollow, with no word.
            val passed = label in recorded && !current && (index == null || i < index)
            val word = when { current -> "Current"; passed -> "Passed"; else -> null }
            Row(Modifier.fillMaxWidth().padding(vertical = DioSpace.hair).semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically) {
                DioDot(current || passed)
                Spacer(Modifier.width(DioSpace.gap))
                Text(label, style = if (current) DioType.rowTitle.copy(fontWeight = FontWeight.Bold) else DioType.body,
                    color = if (current) c.ink else c.inkSoft, modifier = Modifier.weight(1f))
                if (word != null) Text(word, style = DioType.caption, color = c.inkSoft)
            }
        }
        if (index == null) Text("Now at “$stage”, which is off this usual path.", style = DioType.caption, color = c.inkSoft,
            modifier = Modifier.padding(top = DioSpace.hair))
    }
}

@Composable
internal fun StepRow(label: String, meta: String, onOpen: () -> Unit) {
    val c = DioTheme.colors
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = DioSpace.touch)
            .clickable(role = Role.Button, onClickLabel = "Open this notification", onClick = onOpen)
            .padding(horizontal = DioSpace.hair, vertical = DioSpace.tight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DioSpace.gap),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = DioType.rowTitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(meta, style = DioType.caption, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(RiyoGlyphs.ChevronRight.vector, contentDescription = null, tint = c.inkFaint)
    }
}

/**
 * Integration join: an "In progress" row (landing, Explore, an area) opens its situation, so every way in reaches the
 * same detail. A live event "live:<event key>" is situation "e:<event key>" (LiveEvent.key == EventThread.key); a
 * coming-up date is "d:<lead id>". The situation detail itself links on to the latest notification.
 */
fun dioSituationFor(m: com.riyo.app.ui.dio.DioMoving): String = when (m.kind) {
    com.riyo.app.ui.dio.DioMoving.Kind.LIVE -> dioSituation("e:" + m.key.removePrefix("live:"))
    com.riyo.app.ui.dio.DioMoving.Kind.COMING_UP -> dioSituation("d:" + m.leadId)
}
