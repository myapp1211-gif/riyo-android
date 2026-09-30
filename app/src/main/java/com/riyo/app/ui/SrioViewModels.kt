package com.riyo.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riyo.app.AppContainer
import com.riyo.app.data.prefs.BehaviourSettings
import com.riyo.app.domain.behaviour.AppEvidence
import com.riyo.app.domain.behaviour.AttentionCategory
import com.riyo.app.domain.behaviour.Baseline
import com.riyo.app.domain.behaviour.BaselineStatus
import com.riyo.app.domain.behaviour.BehaviourMetrics
import com.riyo.app.domain.behaviour.CheckingPattern
import com.riyo.app.domain.behaviour.DailyAggregator
import com.riyo.app.domain.behaviour.DayDetail
import com.riyo.app.domain.behaviour.DayType
import com.riyo.app.domain.behaviour.DayUsage
import com.riyo.app.domain.behaviour.PatternResult
import com.riyo.app.domain.behaviour.Patterns
import com.riyo.app.domain.behaviour.ProgressDay
import com.riyo.app.domain.behaviour.SrioBuilder
import com.riyo.app.domain.behaviour.SrioDayModel
import com.riyo.app.domain.behaviour.SrioText
import com.riyo.app.domain.behaviour.TodayVsUsual
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

enum class SrioTab(val label: String) { TODAY("Today"), PATTERNS("Patterns"), PROGRESS("Progress") }

/** What Srio shows. Only measured values; anything not measured is absent, never zero. */
data class SrioState(
    val loaded: Boolean = false,
    val settings: BehaviourSettings = BehaviourSettings(),
    val access: Boolean = false,
    /** Days that can be explored in detail (sessions kept), newest first. */
    val selectable: List<LocalDate> = emptyList(),
    val day: SrioDayModel? = null,
    val patterns: PatternResult? = null,
    /** The previous days (up to 7), newest first. */
    val progress: List<ProgressDay> = emptyList(),
    /** Up to 30 previous days, only once more than 7 are measured. */
    val longer: List<DayUsage> = emptyList(),
    val now: Long = System.currentTimeMillis(),
) {
    val ready: Boolean get() = settings.enabled && access
}

/**
 * Srio (Phase 3A V2): "What did you do with your attention?" Reads what the Behaviour pipeline stored
 * (never raw Android events, never notification content) and turns it into defined measurements.
 * A mirror, not a judge.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SrioViewModel(private val c: AppContainer) : ViewModel() {
    private val access = MutableStateFlow(c.behaviour.hasAccess())
    private val selected = MutableStateFlow<LocalDate?>(null)
    private val ticker = flow { while (true) { emit(System.currentTimeMillis()); delay(60_000) } }
    val tab = MutableStateFlow(SrioTab.TODAY)

    private data class Input(val s: BehaviourSettings, val days: List<DayUsage>, val sel: LocalDate?, val access: Boolean, val now: Long)

    val state: StateFlow<SrioState> = combine(
        c.settings.settings, c.behaviour.observeDays(60), selected, access, ticker,
    ) { prefs, days, sel, hasAccess, now -> Input(prefs.behaviour, days, sel, hasAccess, now) }
        .mapLatest { build(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SrioState())

    private suspend fun build(i: Input): SrioState {
        val base = SrioState(loaded = true, settings = i.s, access = i.access, now = i.now)
        if (!i.s.enabled || !i.access) return base
        val zone = ZoneId.systemDefault()
        val today = DailyAggregator.dayOf(i.now, zone)
        val keptFrom = c.behaviour.sessionsKeptFrom(today)
        val from = DailyAggregator.dayStart(keptFrom, zone)
        val sessions = c.behaviour.sessions(from, i.now)
        val (unlocks, screens) = c.behaviour.checks(from, i.now)
        val selectable = i.days.map { it.day }.filter { it >= keptFrom }
        val date = i.sel?.takeIf { it in selectable } ?: today
        val notes = c.repository.observeAll().first()

        val day = i.days.firstOrNull { it.day == date }?.let { usage ->
            var comparison: String? = null
            var forming: String? = null
            var available: Long? = null
            when (val status = Baseline.status(i.days, date)) {
                is BaselineStatus.Forming -> forming = SrioText.forming(status)
                is BaselineStatus.Ready -> if (date == today) {
                    val vs = Baseline.todayVsUsual(i.days, sessions, today, i.now, zone, usage.screenTimeMs, keptFrom)
                    if (vs != null) { comparison = SrioText.comparison(vs); available = BehaviourMetrics.available(vs) }
                    else forming = SrioText.forming(BaselineStatus.Forming(status.type, 0, Baseline.need(status.type)))
                } else if (usage.complete) {
                    val vs = TodayVsUsual(usage.screenTimeMs, status.usualMs, status.days, status.type)
                    comparison = SrioText.dayComparison(vs)
                    available = BehaviourMetrics.available(vs)
                }
            }
            val dayFrom = DailyAggregator.dayStart(date, zone)
            val dayTo = DailyAggregator.dayStart(date.plusDays(1), zone)
            SrioBuilder.day(
                usage = usage,
                apps = c.behaviour.observeApps(date).first(),
                sessions = sessions.filter { it.end > dayFrom && it.start < dayTo },
                unlocks = unlocks,
                screens = screens,
                notifications = if (i.s.notificationAnalysis) {
                    notes.filter { it.postedAt in dayFrom until dayTo }.map { it.packageName to it.postedAt }
                } else null,
                isToday = date == today,
                zone = zone,
                label = c.apps::label,
                declaredCategory = c.apps::declaredCategory,
                userCategories = i.s.appCategories,
                evidence = evidence(notes),
                ownPackage = c.apps.ownPackage,
                perApp = i.s.perAppDetail,
                comparison = comparison,
                forming = forming,
                availableMs = available,
            )
        }

        // Patterns: complete days before today whose sessions are still kept.
        val details = i.days.filter { it.complete && it.day < today && it.day >= keptFrom }.map { d ->
            val a = DailyAggregator.dayStart(d.day, zone)
            val b = DailyAggregator.dayStart(d.day.plusDays(1), zone)
            DayDetail(d.day, sessions.filter { it.start in a until b }, unlocks.filter { it in a until b })
        }
        val patterns = when (val r = Patterns.detect(details, DayType.of(today), zone)) {
            is PatternResult.Found -> r.copy(patterns = r.patterns.filter { (i.s.patternsHidden[it.key] ?: 0L) <= i.now })
            else -> r
        }
        val past = i.days.filter { it.day < today }
        return base.copy(
            selectable = selectable,
            day = day,
            patterns = patterns,
            progress = SrioBuilder.progress(past.take(7), sessions, unlocks, screens, keptFrom, zone, allDays = i.days),
            longer = if (past.size > 7) past.take(30) else emptyList(),
        )
    }

    private fun evidence(notes: List<RiyoNotification>): Map<String, AppEvidence> = SrioBuilder.evidence(notes.map { n ->
        val type = n.event?.type
        Triple(
            n.packageName,
            n.conversation != null && type?.isFinancial != true && type != EventType.OTP,
            when {
                type == EventType.DELIVERY -> "DELIVERY"
                type?.isFinancial == true && type != EventType.OTP -> "MONEY"
                else -> null
            },
        )
    })

    fun select(day: LocalDate?) { selected.value = day }

    /** On screen resume: re-check Usage access (it's granted in system Settings) and catch up. */
    fun refresh() = viewModelScope.launch {
        access.value = c.behaviour.hasAccess()
        if (access.value) c.behaviour.collect()
    }

    /** The last step of setup: the user chose to turn Behaviour measurement on. */
    fun enable() = viewModelScope.launch {
        c.settings.setBehaviourEnabled(true)
        refresh()
    }

    /** You say what an app is for (null = let Riyo decide again). */
    fun setCategory(pkg: String, category: AttentionCategory?) = viewModelScope.launch { c.settings.setAppCategory(pkg, category?.name) }

    /** "Not now" on a pattern: not offered again for a week. */
    fun notNow(p: CheckingPattern) = viewModelScope.launch { c.settings.hidePattern(p.key, System.currentTimeMillis() + 7 * 86_400_000L) }
}

/** Settings → Behaviour & privacy. */
class BehaviourSettingsViewModel(private val c: AppContainer) : ViewModel() {
    val settings: StateFlow<BehaviourSettings> = c.settings.settings.map { it.behaviour }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BehaviourSettings())
    val access = MutableStateFlow(c.behaviour.hasAccess())

    fun refreshAccess() { access.value = c.behaviour.hasAccess() }
    fun setEnabled(v: Boolean) = viewModelScope.launch { c.settings.setBehaviourEnabled(v); if (v) c.behaviour.collect() }
    fun setPerApp(v: Boolean) = viewModelScope.launch { c.settings.setBehaviourPerApp(v); c.behaviour.collect() }
    fun setHistory(v: Boolean) = viewModelScope.launch { c.settings.setBehaviourHistory(v); c.behaviour.collect() }
    fun setNotifications(v: Boolean) = viewModelScope.launch { c.settings.setBehaviourNotifications(v) }
    fun clearHistory(onDone: () -> Unit) = viewModelScope.launch { c.behaviour.clearHistory(); onDone() }
}

/**
 * One thread (a person or a conversation in one app): every stored notification in it, newest first.
 * The screen shows times and counts first; message text only after the user chooses to show it.
 */
class ThreadViewModel(private val c: AppContainer, handle: androidx.lifecycle.SavedStateHandle) : ViewModel() {
    val threadId: String = handle.get<String>("tid").orEmpty()

    data class State(
        val loaded: Boolean = false,
        val items: List<RiyoNotification> = emptyList(),
        /** Still open (not handled, dismissed or expired). */
        val active: List<RiyoNotification> = emptyList(),
    ) {
        val lead get() = active.minWithOrNull(compareBy<RiyoNotification> { it.level.ordinal }.thenByDescending { it.postedAt })
    }

    val state: StateFlow<State> = c.repository.observeAll().map { all ->
        val now = System.currentTimeMillis()
        val items = all.filter { com.riyo.app.domain.engine.ThreadResolver.threadId(it) == threadId }.sortedByDescending { it.postedAt }
        State(true, items, items.filter {
            com.riyo.app.domain.engine.AttentionLifecycle.effectiveState(it, now) == com.riyo.app.domain.model.AttentionState.OPEN
        })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), State())

    fun handled() = viewModelScope.launch { c.repository.markThreadHandled(state.value.active.map { it.id }) }
    fun notImportant() = viewModelScope.launch {
        val s = state.value
        s.lead?.let { c.repository.markThreadNotImportant(it.id, s.active.map { a -> a.id }) }
    }
}
