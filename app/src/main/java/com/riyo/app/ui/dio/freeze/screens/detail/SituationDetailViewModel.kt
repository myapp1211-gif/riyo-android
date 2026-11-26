package com.riyo.app.ui.dio.freeze.screens.detail

import com.riyo.app.ui.storageRead
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riyo.app.AppContainer
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.world.DioLastLooked
import com.riyo.app.domain.engine.dio.world.DioObservation
import com.riyo.app.domain.engine.dio.world.DioWorldModel
import com.riyo.app.ui.dio.dioSourceFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * One ViewModel for `dio/w/situation/{id}`: ONE collection of dioSourceFlow + lastLooked + stored Visibility periods +
 * the live Visibility state (set by the screen from rememberDioCoverage), mapped off the main thread with
 * DioWorldModel.of → SituationDetailMapper.state. Writes only through the item detail's own repository calls.
 */
class SituationDetailViewModel(private val c: AppContainer, val situationId: String) : ViewModel() {
    /** Set by the screen (rememberDioCoverage is Compose state). Null = not known yet → the model says PARTIAL, never COVERED. */
    val visibility = MutableStateFlow<VisibilityState?>(null)

    private val since = System.currentTimeMillis() - 31L * DAY

    val state: StateFlow<SituationDetailState> = combine(
        dioSourceFlow(c), DioLastLooked.of(c.settings).value, c.visibility.observePeriods(since), visibility,
    ) { s, lastLooked, periods, vis ->
        val world = DioWorldModel.of(s, s.now, s.zone, lastLooked, DioObservation(vis, periods))
        SituationDetailMapper.state(situationId, world, s, s.paused)
    }.storageRead(c, "SituationDetailViewModel.state").flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SituationDetailState.Loading)

    /** NotificationDetailViewModel.setHandled(true) → c.repository.markHandled(id) (ui/ViewModels.kt:881-883). */
    fun handled(id: Long) = viewModelScope.launch { c.repository.markHandled(id) }

    /** NotificationDetailViewModel.notImportant() → c.repository.markNotImportant(id) (ui/ViewModels.kt:880). */
    fun notImportant(id: Long) = viewModelScope.launch { c.repository.markNotImportant(id) }

    private companion object { const val DAY = 86_400_000L }
}
