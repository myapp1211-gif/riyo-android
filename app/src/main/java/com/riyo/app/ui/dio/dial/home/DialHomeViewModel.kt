package com.riyo.app.ui.dio.dial.home

import androidx.lifecycle.viewModelScope
import com.riyo.app.AppContainer
import com.riyo.app.domain.engine.dio.dial.DialModel
import com.riyo.app.domain.engine.dio.dial.DialSpec
import com.riyo.app.domain.engine.dio.world.DioLastLooked
import com.riyo.app.ui.dio.dioViewModelFactory
import com.riyo.app.ui.dio.freeze.screens.world.DioWorldScreenViewModel
import com.riyo.app.ui.dio.freeze.screens.world.DioWorldUi
import com.riyo.app.ui.dio.freeze.screens.world.dioWorldUiFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the dial home draws: the existing world pipeline's output and the dial projected from it. */
data class DialHomeUi(val world: DioWorldUi = DioWorldUi(), val spec: DialSpec = DialSpec.EMPTY) {
    val loaded: Boolean get() = world.loaded

    /** Gaps that earn a banner (DioWorldModel.bannerGaps: still open, or 10 minutes or more). Shorter ones are fog only. */
    val bannerGaps: List<LongRange> get() = world.world?.let { com.riyo.app.domain.engine.dio.world.DioWorldModel.bannerGaps(it.coverageGaps, world.now) }.orEmpty()
}

/**
 * The Dio tab. Reuses the freeze world pipeline as is (dioWorldUiFlow: the shared source, stored lastLooked, Visibility
 * periods and state) and adds one pure step, DialModel.project. Read-only except markLeft (DioLastLooked, as the world home).
 */
class DialHomeViewModel(private val c: AppContainer) : DioWorldScreenViewModel() {
    override val ui = dioWorldUiFlow(c, visibility) { it }.held()

    val dial: StateFlow<DialHomeUi> = ui
        .map { u -> DialHomeUi(u, u.world?.let { DialModel.project(it, u.now, u.zone) } ?: DialSpec.EMPTY) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DialHomeUi())

    /** On the app scope, so leaving (which may clear this ViewModel) never cancels the write. */
    fun markLeft() { c.appScope.launch { DioLastLooked.of(c.settings).markLeft(System.currentTimeMillis()) } }

    companion object { val Factory = dioViewModelFactory { DialHomeViewModel(it) } }
}
