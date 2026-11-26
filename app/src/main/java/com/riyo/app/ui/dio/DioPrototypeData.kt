package com.riyo.app.ui.dio

import com.riyo.app.ui.storageRead
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.riyo.app.AppContainer
import com.riyo.app.RiyoApplication
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.repository.NotificationRepository.Companion.DAY
import com.riyo.app.domain.engine.AreaNode
import com.riyo.app.domain.engine.AttentionInputs
import com.riyo.app.domain.engine.Dashboard
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.LiveEvents
import com.riyo.app.domain.engine.SpaceLenses
import com.riyo.app.domain.engine.SpioMap
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.model.Reminder
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.service.RiyoNotificationListener
import com.riyo.app.ui.UiClock
import com.riyo.app.ui.catalogOf
import com.riyo.app.ui.components.rememberNotificationAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.ZoneId

/*
 * DIO PROTOTYPE DATA — a thin, READ-ONLY adapter from Riyo's existing flows and engines to the prototype's UI models.
 * It writes nothing, adds no table, no column, no log and no new engine: every number and label below comes from the
 * same pure functions the rev 2.6 Dio tab and Home already use (SpaceLenses, SpioMap, LiveEvents, ComingUp).
 *
 * FOUNDATION FOR THE PARALLEL STREAMS. Each prototype screen collects [dioSourceFlow] ONCE (one read of the stored
 * notifications, catalog, rules, settings and reminders) and maps it with its own pure function, in its own file. Do
 * not edit this file from another stream; add a new adapter file next to your screen (docs/prototype/FILES.md).
 */

/** One consistent snapshot of what Riyo keeps, for every Dio prototype screen. */
data class DioSource(
    val all: List<RiyoNotification>,
    val catalog: SpaceCatalog,
    val now: Long,
    val rules: List<Rule>,
    val prefs: RiyoSettings,
    val reminders: Map<Long, Reminder>,
    val zone: ZoneId = ZoneId.systemDefault(),
) {
    /** Home's inputs (snoozes, "Same bill?" answers, KNOWN), so Dio's "coming up" is Home's (DUETODAY parity). */
    val inputs: AttentionInputs get() = AttentionInputs(reminders, AttentionInputs.billLinks(prefs), AttentionInputs.known(rules))
    /** The user paused Riyo, or capture waits for onboarding: Riyo is not reading new notifications. */
    val paused: Boolean get() = !prefs.processingEnabled || prefs.captureLocked
    fun spaceOf(n: RiyoNotification): String = SpaceLenses.spaceOf(n, catalog::isActive)
    fun areaLabel(id: String?): String = catalog.label(id)
    /** What is still kept within [period] (Today = the last 24 hours, the same window as Home and the rev 2.6 Dio tab). */
    fun within(period: SpioPeriod): List<RiyoNotification> = all.filter { now - it.postedAt in 0..DAY * period.days }
}

/** The single read every Dio prototype screen shares: stored notifications, areas, a minute clock, rules, settings, reminders. */
fun dioSourceFlow(c: AppContainer): Flow<DioSource> = combine(
    c.repository.observeAll(), catalogOf(c), UiClock.ticks(), c.repository.observeRules(),
    combine(c.settings.settings, c.repository.observeReminders()) { p, r -> p to r },
) { all, catalog, now, rules, (prefs, reminders) -> DioSource(all, catalog, now, rules, prefs, reminders) }

/** A ViewModel factory for a Dio prototype ViewModel, without touching the app's shared factory (ui/ViewModels.kt). */
inline fun <reified VM : ViewModel> dioViewModelFactory(crossinline create: (AppContainer) -> VM): ViewModelProvider.Factory =
    viewModelFactory { initializer { create((this[APPLICATION_KEY] as RiyoApplication).container) } }

// ------------------------------------------------------------------------------------------------ the landing's model

/** Something in progress in the digital world right now: a live event or something coming up. Riyo's own words only. */
data class DioMoving(
    val key: String,
    /** Riyo's label for the kind ("Package delivery", "Card payment"); never message text, amounts or names. */
    val title: String,
    /** Its stage or when ("Out for delivery", "Due Thu"). */
    val detail: String,
    val appName: String,
    val areaId: String?,
    val areaLabel: String?,
    /** The notification to open (the existing item detail, rev 2.6's "Situation Detail" mapping). */
    val leadId: Long,
    val at: Long,
    val kind: Kind,
    val eventKind: EventKind? = null,
) {
    enum class Kind { LIVE, COMING_UP }
}

/** The landing's state line: Riyo's own record, never a claim about the world. */
data class DioLine(val text: String)

data class DioWorld(
    val loaded: Boolean = false,
    val period: SpioPeriod = SpioPeriod.TODAY,
    /** Every area, in the areas' own stable order (the world keeps its geography day to day). */
    val areas: List<AreaNode> = emptyList(),
    /** Notifications Riyo kept in the period (secondary; never the hero). */
    val kept: Int = 0,
    val areasWithItems: Int = 0,
    val heldQuietly: Int = 0,
    val moving: List<DioMoving> = emptyList(),
    val line: DioLine? = null,
    val paused: Boolean = false,
    val now: Long = 0,
)

object DioWorldModel {
    /** Pure: the landing's world from one [DioSource]. */
    fun of(s: DioSource, period: SpioPeriod): DioWorld {
        val live = s.within(period)
        val summaries = Dashboard.summarizeSpaces(live, s.now, catalog = s.catalog)
        val lenses = SpaceLenses.build(summaries, s.all, s.rules, s.now, s.zone, declined = s.prefs.noticedDeclined,
            isActive = s.catalog::isActive, inputs = s.inputs)
        val nodes = SpioMap.nodes(lenses, live, period, s.now, s.zone, isActive = s.catalog::isActive)
        val byId = s.all.associateBy { it.id }
        fun areaOf(leadId: Long): String? = byId[leadId]?.let { s.spaceOf(it) }
        val events = LiveEvents.of(s.all, s.now, max = 4).map { e ->
            val a = areaOf(e.leadId)
            DioMoving("live:${e.key}", e.title, e.stage.label, e.appName, a, a?.let(s::areaLabel), e.leadId, e.updatedAt, DioMoving.Kind.LIVE, e.kind)
        }
        val coming = s.inputs.comingUp(s.all, s.now, s.zone, max = 3).map { u ->
            val a = areaOf(u.leadId)
            DioMoving("up:${u.key}", u.label, u.whenLine, u.appName, a, a?.let(s::areaLabel), u.leadId, u.dueAt, DioMoving.Kind.COMING_UP)
        }
        val kept = nodes.sumOf { it.count }
        return DioWorld(
            loaded = true, period = period, areas = nodes, kept = kept, areasWithItems = nodes.count { it.count > 0 },
            heldQuietly = live.count { !it.needsAttention && it.level.isFiltered },
            moving = (events + coming).take(5), line = line(nodes, period), paused = s.paused, now = s.now,
        )
    }

    /**
     * The one line under the world. PROTOTYPE wording: the Phase 3 wording review's contract-determined candidates for
     * W-04 (WR §A: "Riyo kept no notifications today." / "Most notifications Riyo kept today are in {X}."), not yet
     * approved (M-b closed; owner O-2). Riyo's own record only: no "quiet", "busy", "activity" or "digital activity".
     */
    fun line(nodes: List<AreaNode>, period: SpioPeriod): DioLine {
        val span = if (period == SpioPeriod.TODAY) "today" else "in the last 7 days"
        val busy = nodes.filter { it.count > 0 }.sortedByDescending { it.count }
        val total = busy.sumOf { it.count }
        if (busy.isEmpty()) return DioLine("Riyo kept no notifications $span.")
        val top = busy[0]
        val second = busy.getOrNull(1)
        return DioLine(when {
            busy.size == 1 -> "All notifications Riyo kept $span are in ${top.label}."
            top.count * 2 >= total -> "Most notifications Riyo kept $span are in ${top.label}."
            second != null && (top.count + second.count) * 10 >= total * 6 -> "Most notifications Riyo kept $span are in ${top.label} and ${second.label}."
            else -> "Riyo kept notifications in ${busy.size} areas $span; ${top.label} has the most."
        })
    }
}

/** The landing's ViewModel: one collection of [dioSourceFlow], mapped off the main thread. */
class DioWorldViewModel(c: AppContainer) : ViewModel() {
    val period = MutableStateFlow(SpioPeriod.TODAY)
    val world: StateFlow<DioWorld> = combine(dioSourceFlow(c), period) { s, p -> DioWorldModel.of(s, p) }
        .storageRead(c, "DioWorldViewModel.world").flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DioWorld())

    companion object { val Factory: ViewModelProvider.Factory = dioViewModelFactory { DioWorldViewModel(it) } }
}

// ------------------------------------------------------------------------------------------------ coverage

/**
 * What Riyo can see right now (Contract v4 Decision 9; the same rule as Home): OBSERVING, PAUSED, NO_ACCESS,
 * DISCONNECTED or UNKNOWN. Unknown is never healthy, and silence is never blindness. Any absence line on a Dio surface
 * must be gated on [VisibilityState.OBSERVING].
 */
@Composable
fun rememberDioCoverage(paused: Boolean, now: Long): VisibilityState {
    val granted = rememberNotificationAccess()
    val reconciling by RiyoNotificationListener.reconciling.collectAsStateWithLifecycle()
    return Visibility.state(paused = paused, accessGranted = granted, connected = RiyoNotificationListener.connected,
        lastAliveAt = RiyoNotificationListener.lastAliveAt, now = now, reconciling = reconciling)
}
