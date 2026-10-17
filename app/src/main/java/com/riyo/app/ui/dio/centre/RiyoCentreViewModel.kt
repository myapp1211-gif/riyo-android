package com.riyo.app.ui.dio.centre

import androidx.lifecycle.ViewModel
import com.riyo.app.AppContainer
import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.engine.CentreData
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.RiyoNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/*
 * RIYO CENTRE VIEW MODEL: STREAM R1 OWNS THIS FILE (stub on the base branch). The screens (Stream R2) build against this
 * surface; see CentreModel.kt for what every field means. Reuse the existing pipeline only: NotificationRepository.observeAll(),
 * SettingsRepository (retentionDays, hideNames), the visibility repository's blind periods (Decision 9), markOpened /
 * markAllSeen / reactedToRelay. No new store, no second pipeline.
 */

/** What a "Clear" acts on. Clear = mark SEEN in Riyo (never deletes, never touches Android's shade). */
sealed interface CentreClearScope {
    /** One notification. */
    data class One(val id: Long) : CentreClearScope
    /** One app, optionally only its notifications of one category (when reached through a category). */
    data class App(val pkg: String, val category: Category? = null) : CentreClearScope
    /** Every notification of one category. */
    data class CategoryScope(val category: Category) : CentreClearScope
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
    private val _state = MutableStateFlow(CentreState())
    val state: StateFlow<CentreState> = _state.asStateFlow()

    val query = MutableStateFlow("")
    private val _results = MutableStateFlow<List<RiyoNotification>>(emptyList())
    /** Search results inside the Centre window, newest first. */
    val results: StateFlow<List<RiyoNotification>> = _results.asStateFlow()

    private val _gaps = MutableStateFlow<List<BlindPeriod>>(emptyList())
    /** Decision 9: gaps of 30 minutes or more in the last 30 days (interval only), logged in the Centre (shown under More). */
    val gaps: StateFlow<List<BlindPeriod>> = _gaps.asStateFlow()

    /** Marks the scope's notifications seen. No deletion. */
    fun clear(scope: CentreClearScope) { /* stub: R1 implements */ }

    /** The user opened one notification's detail: mark it seen (existing markOpened). */
    fun opened(n: RiyoNotification) { /* stub: R1 implements */ }
}
