package com.riyo.app.ui.dio.explore

import com.riyo.app.ui.storageRead
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.riyo.app.AppContainer
import com.riyo.app.data.repository.NotificationRepository.Companion.DAY
import com.riyo.app.domain.engine.AreaNode
import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.engine.Dashboard
import com.riyo.app.domain.engine.GapLevel
import com.riyo.app.domain.engine.LiveEvents
import com.riyo.app.domain.engine.NotificationSignal
import com.riyo.app.domain.engine.SignalCounts
import com.riyo.app.domain.engine.SpaceLenses
import com.riyo.app.domain.engine.SpioMap
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.explore.DioExploreRhythm
import com.riyo.app.domain.engine.dio.explore.DioRhythm
import com.riyo.app.ui.dio.DioMoving
import com.riyo.app.ui.dio.DioSource
import com.riyo.app.ui.dio.dioSourceFlow
import com.riyo.app.ui.dio.dioViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/*
 * DIO PROTOTYPE — the dashboard inside DIO ("Explore your digital world"), read-model. Dashboard stream
 * (docs/prototype/FILES.md, OWNER-DIO-PROTOTYPE-1015). READ-ONLY: one collection of [dioSourceFlow] (one read of the
 * stored notifications) plus the content-free unobserved intervals (`visibility.observeHoldBackPeriods`, the selection Home's
 * hold-back reads: started, still open or ended in the window; MD-2/L-A, owner, 26 Nov 2026). Every number comes from an existing pure engine (NotificationSignal, Dashboard /
 * SpaceLenses / SpioMap, LiveEvents, ComingUp). Nothing here is written, logged, stored or invented.
 *
 * Deliberately NOT used: the area lens headline (`SpaceLens.lens`), which can carry W-16 "Busier/Quieter" and W-17
 * "waiting on you" (REVISE), and `SpioMap.summary` (W-04 REVISE).
 */

/** One area, as the dashboard shows it: its real record in the period. */
data class DioExploreArea(
    val node: AreaNode,
    /** Notifications Riyo kept in the area in the period. */
    val kept: Int,
    /** Of those, held quietly (the same rule as Your signal and the rev 2.6 Dio tab). */
    val heldQuietly: Int,
    /** Live events and coming-up items whose lead notification is in this area (now, not period-bound). */
    val inProgress: Int,
    /** The area's own activity numbers ("3 transactions · 1 alert"), from SpaceStats; null when none. */
    val stats: String?,
) {
    val id: String get() = node.id
    val label: String get() = node.label
}

data class DioExplore(
    val loaded: Boolean = false,
    val period: SpioPeriod = SpioPeriod.TODAY,
    val now: Long = 0,
    val paused: Boolean = false,
    /** Riyo's own counts for the period (received = kept, surfaced, held quietly, not important). */
    val signal: SignalCounts? = null,
    val rhythm: DioRhythm? = null,
    /** Everything in progress now, uncapped: live events first (LiveEvents rules), then coming up (Home's inputs). */
    val inProgress: List<DioMoving> = emptyList(),
    /** Every area in the areas' stable order. */
    val areas: List<DioExploreArea> = emptyList(),
    /** Recovered unobserved intervals of 30 min or more that touch the period, newest first (the Centre's rule). */
    val gaps: List<BlindPeriod> = emptyList(),
    /** L-A (owner, 26 Nov 2026): the gap that holds back the calm line, by Home's rule ([Visibility.holdBack]: open always; closed of 10 min or more for 24 h), or null. */
    val holdBack: BlindPeriod? = null,
    /** How long Riyo keeps notifications (days), for honest scope lines. */
    val retentionDays: Int = 7,
) {
    val areasInProgress: Int get() = inProgress.mapNotNull { it.areaId }.distinct().size
}

object DioExploreModel {
    /** Pure: the dashboard from one [DioSource] snapshot and the stored unobserved intervals. */
    fun of(s: DioSource, period: SpioPeriod, periods: List<BlindPeriod> = emptyList()): DioExplore {
        val from = s.now - DAY * period.days
        val live = s.within(period)
        val signal = NotificationSignal.of(s.all, from, s.now) { n -> s.areaLabel(s.spaceOf(n)) }

        val summaries = Dashboard.summarizeSpaces(live, s.now, s.zone, catalog = s.catalog)
        val lenses = SpaceLenses.build(summaries, s.all, s.rules, s.now, s.zone, declined = s.prefs.noticedDeclined,
            isActive = s.catalog::isActive, inputs = s.inputs)
        val nodes = SpioMap.nodes(lenses, live, period, s.now, s.zone, isActive = s.catalog::isActive)

        val inProgress = inProgress(s)
        val progressByArea = inProgress.groupingBy { it.areaId }.eachCount()
        val heldByArea = live.filter { !it.needsAttention && it.level.isFiltered }.groupingBy { s.spaceOf(it) }.eachCount()
        val areas = nodes.map { n ->
            DioExploreArea(
                node = n, kept = n.count, heldQuietly = heldByArea[n.id] ?: 0, inProgress = progressByArea[n.id] ?: 0,
                stats = n.lens.summary.stats.filter { it.count > 0 }.take(2).joinToString(" · ") { it.text }.ifBlank { null },
            )
        }

        val times = live.map { it.postedAt }
        val rhythm = if (period == SpioPeriod.TODAY) DioExploreRhythm.hours(times, s.now, s.zone) else DioExploreRhythm.days(times, s.now, s.zone)

        return DioExplore(
            loaded = true, period = period, now = s.now, paused = s.paused, signal = signal, rhythm = rhythm,
            inProgress = inProgress, areas = areas, gaps = gaps(periods, from, s.now), holdBack = Visibility.holdBack(periods, s.now),
            retentionDays = s.prefs.retentionDays,
        )
    }

    /**
     * L-A (owner, 26 Nov 2026): whether the screen may use its calm wording ("No live updates in Riyo right now."). Home's rule
     * ([Visibility.allClear] over [DioExplore.holdBack]): observing now, and no open gap and no closed gap of 10 minutes or more
     * that ended in the last 24 hours.
     */
    fun calmAllowed(coverage: VisibilityState, e: DioExplore): Boolean = Visibility.allClear(coverage, e.holdBack)

    /**
     * Everything in progress now, uncapped. Same rules as the landing (LiveEvents: settled/stale/"Not important" left
     * out; ComingUp with Home's snoozes and bill links), only without the landing's caps. LiveEvents.of is called, not
     * changed.
     */
    fun inProgress(s: DioSource): List<DioMoving> {
        val byId = s.all.associateBy { it.id }
        fun areaOf(leadId: Long): String? = byId[leadId]?.let { s.spaceOf(it) }
        val events = LiveEvents.of(s.all, s.now, max = Int.MAX_VALUE).map { e ->
            val a = areaOf(e.leadId)
            DioMoving("live:${e.key}", e.title, e.stage.label, e.appName, a, a?.let(s::areaLabel), e.leadId, e.updatedAt, DioMoving.Kind.LIVE, e.kind)
        }
        val coming = s.inputs.comingUp(s.all, s.now, s.zone, max = Int.MAX_VALUE).map { u ->
            val a = areaOf(u.leadId)
            DioMoving("up:${u.key}", u.label, u.whenLine, u.appName, a, a?.let(s::areaLabel), u.leadId, u.dueAt, DioMoving.Kind.COMING_UP)
        }
        return events + coming
    }

    /** The Centre's gap rule (recovered, 30 min or more), limited to intervals that touch [from]..[now]. */
    fun gaps(periods: List<BlindPeriod>, from: Long, now: Long): List<BlindPeriod> = periods
        .filter { p -> p.end != null && Visibility.level(p.duration(p.end)) == GapLevel.NOTICE_AND_NOTIFY && p.end >= from && p.start <= now }
        .sortedByDescending { it.end }

    // ------------------------------------------------------------------------------------------- lines (PROTOTYPE copy)

    fun span(period: SpioPeriod): String = if (period == SpioPeriod.TODAY) "today" else "in the last 7 days"

    /**
     * The signal in one sentence: Riyo's own record. A zero is said as a record ("Riyo kept no notifications"); when
     * Riyo is not observing it says so in the same breath, so a zero never reads as an empty world.
     */
    fun signalLine(sig: SignalCounts, period: SpioPeriod, observing: Boolean): String {
        val span = span(period)
        val base = when (sig.received) {
            0 -> "Riyo kept no notifications $span."
            1 -> "Riyo kept 1 notification $span."
            else -> "Riyo kept ${sig.received} notifications $span."
        }
        val split = if (sig.received == 0) "" else
            " It surfaced ${sig.surfaced} and held ${sig.heldQuietly} quietly."
        return base + split
    }

    fun inProgressLine(e: DioExplore): String? = when {
        e.inProgress.isEmpty() -> null
        e.areasInProgress <= 1 -> if (e.inProgress.size == 1) "1 thing in progress that Riyo understands." else "${e.inProgress.size} things in progress that Riyo understands."
        else -> "${e.inProgress.size} things in progress across ${e.areasInProgress} areas."
    }

    /** One line for an area tile: its real record, or a plain zero ("No notifications kept today."), never "quiet". */
    fun areaLine(a: DioExploreArea, period: SpioPeriod): String {
        val parts = buildList {
            if (a.kept > 0) add("${a.kept} kept")
            if (a.heldQuietly > 0) add("${a.heldQuietly} held quietly")
            if (a.inProgress > 0) add("${a.inProgress} in progress")
        }
        return if (parts.isEmpty()) "No notifications kept ${span(period)}." else parts.joinToString(" · ")
    }

    /** W-06 (KEEP) as shipped for a count; W-05's Phase 3 candidate ("Riyo held nothing quietly {span}.") for zero. */
    fun heldLine(sig: SignalCounts, period: SpioPeriod): String =
        if (sig.heldQuietly == 0) "Riyo held nothing quietly ${span(period)}."
        else "${sig.heldQuietly} kept quietly ${span(period)}. Riyo kept them out of your attention."

    fun notImportantLine(sig: SignalCounts): String? = when (sig.notImportant) {
        0 -> null
        1 -> "You marked 1 as not important."
        else -> "You marked ${sig.notImportant} as not important."
    }

    fun retentionLine(days: Int): String = "Riyo keeps notifications for $days day${if (days == 1) "" else "s"}. Nothing older is counted here."

    /** The Situations tile's one real line: the count of what is in progress now (this screen's own list), else the landing's line. */
    fun situationsLine(inProgress: Int): String = when (inProgress) {
        0 -> "What is in progress across your areas."
        1 -> "1 in progress now."
        else -> "$inProgress in progress now."
    }
}

/** The dashboard's ViewModel: one [dioSourceFlow] collection plus the stored unobserved intervals, mapped off the main thread. */
class DioExploreViewModel(c: AppContainer) : ViewModel() {
    val period = MutableStateFlow(SpioPeriod.TODAY)
    // Never "no gaps" on a failed storage read (that would read as fully watched): the explicit state; any other failure as before.
    // L-A (owner, 26 Nov 2026): Home's hold-back selection, so a gap that began before the window and is still open or ended in it counts.
    private val periods = c.visibility.observeHoldBackPeriods(System.currentTimeMillis() - 8 * DAY).storageRead(c, "DioExploreViewModel.periods").catch { emit(emptyList()) }

    val state: StateFlow<DioExplore> = combine(dioSourceFlow(c), period, periods) { s, p, ps -> DioExploreModel.of(s, p, ps) }
        .storageRead(c, "DioExploreViewModel.state").flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DioExplore())

    companion object { val Factory: ViewModelProvider.Factory = dioViewModelFactory { DioExploreViewModel(it) } }
}
