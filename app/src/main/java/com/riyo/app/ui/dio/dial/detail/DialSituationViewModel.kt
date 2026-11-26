package com.riyo.app.ui.dio.dial.detail

import com.riyo.app.ui.storageRead
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riyo.app.AppContainer
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.dial.DialModel
import com.riyo.app.domain.engine.dio.dial.DialSpec
import com.riyo.app.domain.engine.dio.world.DioLastLooked
import com.riyo.app.domain.engine.dio.world.DioObservation
import com.riyo.app.domain.engine.dio.world.DioWorldModel
import com.riyo.app.ui.dio.dioSourceFlow
import com.riyo.app.ui.dio.freeze.screens.detail.SituationDetailMapper
import com.riyo.app.ui.dio.freeze.screens.detail.SituationDetailState
import com.riyo.app.ui.dio.freeze.screens.world.DioWorldAnchor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The situation's story (the existing detail state) and the day projected from the same world, so both agree. */
data class DialSituationUi(val state: SituationDetailState = SituationDetailState.Loading, val spec: DialSpec = DialSpec.EMPTY)

/**
 * Same pipeline as SituationDetailViewModel (one dioSourceFlow, stored lastLooked, Visibility periods and state, then
 * DioWorldModel.of -> SituationDetailMapper.state) plus DialModel.project over the same world. The actions write through the
 * same repository calls the freeze detail uses; nothing new is stored. lastLooked is the one the dial home showed
 * (DioWorldAnchor), so the wedge matches what the user just saw.
 */
class DialSituationViewModel(private val c: AppContainer, val situationId: String) : ViewModel() {
    val visibility = MutableStateFlow<VisibilityState?>(null)
    private val since = System.currentTimeMillis() - 31L * DAY

    val ui: StateFlow<DialSituationUi> = combine(
        dioSourceFlow(c), DioLastLooked.of(c.settings).value, c.visibility.observePeriods(since), visibility,
    ) { s, stored, periods, vis ->
        val world = DioWorldModel.of(s, s.now, s.zone, DioWorldAnchor.effective(stored), DioObservation(vis, periods))
        DialSituationUi(SituationDetailMapper.state(situationId, world, s, s.paused), DialModel.project(world, s.now, s.zone))
    }.storageRead(c, "DialSituationViewModel.ui").flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DialSituationUi())

    fun handled(id: Long) = viewModelScope.launch { c.repository.markHandled(id) }
    fun notImportant(id: Long) = viewModelScope.launch { c.repository.markNotImportant(id) }

    private companion object { const val DAY = 86_400_000L }
}
