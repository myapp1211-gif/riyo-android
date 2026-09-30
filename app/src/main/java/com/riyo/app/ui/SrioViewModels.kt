package com.riyo.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riyo.app.AppContainer
import com.riyo.app.data.prefs.BehaviourSettings
import com.riyo.app.data.repository.BehaviourRepository
import com.riyo.app.domain.behaviour.AppUsage
import com.riyo.app.domain.behaviour.Baseline
import com.riyo.app.domain.behaviour.BaselineStatus
import com.riyo.app.domain.behaviour.DailyAggregator
import com.riyo.app.domain.behaviour.DayUsage
import com.riyo.app.domain.behaviour.SrioText
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.ZoneId

/** What Srio shows. Only measured values; anything not measured is absent, never zero. */
data class SrioState(
    val loaded: Boolean = false,
    val settings: BehaviourSettings = BehaviourSettings(),
    val access: Boolean = false,
    val today: DayUsage? = null,
    val apps: List<AppUsage> = emptyList(),
    /** The last 7 days before today that were measured (newest first). */
    val week: List<DayUsage> = emptyList(),
    /** "36m above your usual weekday by this time", when there is a baseline. */
    val comparison: String? = null,
    /** "Your picture is still forming: 2 of 5 …", until there is. */
    val forming: String? = null,
    val now: Long = System.currentTimeMillis(),
) {
    val ready: Boolean get() = settings.enabled && access
}

/**
 * Srio (Phase 3A): measured phone use, as a mirror. It reads what the Behaviour pipeline stored; it
 * never reads raw Android events and never interprets them.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SrioViewModel(private val c: AppContainer) : ViewModel() {
    private val access = MutableStateFlow(c.behaviour.hasAccess())
    private val ticker = flow { while (true) { emit(System.currentTimeMillis()); delay(60_000) } }
    private val zone get() = ZoneId.systemDefault()

    private val todayApps = ticker.map { DailyAggregator.dayOf(it, zone) }
        .flatMapLatest { c.behaviour.observeApps(it) }

    val state: StateFlow<SrioState> = combine(
        c.settings.settings, c.behaviour.observeDays(30), todayApps, access, ticker,
    ) { prefs, days, apps, hasAccess, now ->
        val todayDate = DailyAggregator.dayOf(now, zone)
        val today = days.firstOrNull { it.day == todayDate }
        var comparison: String? = null
        var forming: String? = null
        if (today != null) {
            when (val status = Baseline.status(days, todayDate)) {
                is BaselineStatus.Forming -> forming = SrioText.forming(status)
                is BaselineStatus.Ready -> {
                    val keptFrom = todayDate.minusDays(BehaviourRepository.SESSIONS_KEPT_DAYS - 1)
                    val sessions = c.behaviour.sessions(DailyAggregator.dayStart(keptFrom, zone), now)
                    val vs = Baseline.todayVsUsual(days, sessions, todayDate, now, zone, today.screenTimeMs, keptFrom)
                    if (vs != null) comparison = SrioText.comparison(vs)
                    else forming = SrioText.forming(BaselineStatus.Forming(status.type, 0, Baseline.need(status.type)))
                }
            }
        }
        SrioState(
            loaded = true, settings = prefs.behaviour, access = hasAccess, today = today, apps = apps,
            week = days.filter { it.day < todayDate }.take(7), comparison = comparison, forming = forming, now = now,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SrioState())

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
        val items: List<com.riyo.app.domain.model.RiyoNotification> = emptyList(),
        /** Still open (not handled, dismissed or expired). */
        val active: List<com.riyo.app.domain.model.RiyoNotification> = emptyList(),
    ) {
        val lead get() = active.minWithOrNull(compareBy<com.riyo.app.domain.model.RiyoNotification> { it.level.ordinal }.thenByDescending { it.postedAt })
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
