package com.riyo.app.ui.dio.centre

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riyo.app.AppContainer
import com.riyo.app.data.repository.NotificationRepository.Companion.DAY
import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.engine.CentreData
import com.riyo.app.domain.engine.CentreModel
import com.riyo.app.domain.engine.GapLevel
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.ui.UiClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/*
 * RIYO CENTRE VIEW MODEL (stream R1). The screens (stream R2) build against this surface; see CentreModel.kt for what every
 * field means. Reuses the existing pipeline only: NotificationRepository.observeAll(), SettingsRepository (retentionDays,
 * hideNames), the visibility repository's blind periods (Decision 9), and CentreActions (markOpened / markAllSeen /
 * reactedToRelay). No new store, no second pipeline.
 */

/** What a "Clear" acts on. Clear = mark SEEN in Riyo (never deletes, never touches Android's shade). */
sealed interface CentreClearScope {
    /** One notification. */
    data class One(val id: Long) : CentreClearScope
    /** One app, optionally only its notifications of one category (when reached through a category). */
    data class App(val pkg: String, val category: Category? = null) : CentreClearScope
    /** Every notification of one category. */
    data class CategoryScope(val category: Category) : CentreClearScope
    /** Exactly these notifications (the filtered view: "Mark these seen"). Only unseen ones are marked. */
    data class Ids(val ids: List<Long>) : CentreClearScope
    /** Everything in the Centre. */
    data object All : CentreClearScope
}

data class CentreState(
    val loaded: Boolean = false,
    val data: CentreData = CentreData.EMPTY,
    val now: Long = 0L,
    /** Decision 10: show the app instead of a person. */
    val hideNames: Boolean = false,
)

class RiyoCentreViewModel(private val c: AppContainer) : ViewModel() {
    private val whileSubscribed = SharingStarted.WhileSubscribed(5_000)
    private val actions = CentreActions(c.repository)

    val state: StateFlow<CentreState> = combine(
        c.repository.observeAll(),
        c.settings.settings.map { it.retentionDays }.distinctUntilChanged(),
        c.settings.settings.map { it.hideNames }.distinctUntilChanged(),
        UiClock.ticks(),
    ) { all, retention, hide, now ->
        CentreState(loaded = true, data = CentreModel.of(all, now, retention), now = now, hideNames = hide)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, whileSubscribed, CentreState())

    val query = MutableStateFlow("")

    /** Search inside the Centre window, newest first (same matching as History.select). */
    val results: StateFlow<List<RiyoNotification>> = combine(state, query) { s, q -> CentreModel.search(s.data, q, s.now) }
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, whileSubscribed, emptyList())

    /** Decision 9: gaps of 30 minutes or more in the last 30 days (interval only), logged in the Centre (shown under More). */
    val gaps: StateFlow<List<BlindPeriod>> = c.visibility.observePeriods(System.currentTimeMillis() - 30 * DAY)
        .map { ps -> ps.filter { it.end != null && Visibility.level(it.duration(it.end)) == GapLevel.NOTICE_AND_NOTIFY } }
        .catch { emit(emptyList()) }.stateIn(viewModelScope, whileSubscribed, emptyList())

    /** D-8: when Riyo first began watching (read-only; null = not recorded). The gap log claims nothing before it. */
    val observingSince: StateFlow<Long?> = c.settings.settings.map { it.observingSince.takeIf { t -> t > 0L } }
        .distinctUntilChanged().stateIn(viewModelScope, whileSubscribed, null)

    /** Marks the scope's notifications seen. No deletion, no learning, Android's shade untouched. */
    fun clear(scope: CentreClearScope) {
        val s = state.value
        if (!s.loaded) return
        viewModelScope.launch { actions.clear(scope, s.data, s.now) }
    }

    /** The user opened one notification's detail: mark it seen (existing markOpened). */
    fun opened(n: RiyoNotification) {
        val now = state.value.now.takeIf { it > 0 } ?: System.currentTimeMillis()
        viewModelScope.launch { actions.opened(n, now) }
    }
}
