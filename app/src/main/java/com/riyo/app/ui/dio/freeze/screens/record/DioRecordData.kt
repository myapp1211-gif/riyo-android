package com.riyo.app.ui.dio.freeze.screens.record

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.riyo.app.AppContainer
import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.world.DioLastLooked
import com.riyo.app.domain.engine.dio.world.DioObservation
import com.riyo.app.domain.engine.dio.world.DioWorld
import com.riyo.app.domain.engine.dio.world.DioWorldModel
import com.riyo.app.ui.dio.dioSourceFlow
import com.riyo.app.ui.dio.dioViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.ZoneId

/*
 * DIO FREEZE wave 2 — RECORD stream data. One read per screen: dioSourceFlow (stored notifications, areas, minute clock,
 * rules, settings, reminders) + DioLastLooked (memory + one DataStore value, written only by the landing) + the stored
 * unobserved intervals (visibility.observePeriods) + the current visibility state (set by the screen from
 * rememberDioCoverage) → DioWorldModel.of(...) on Dispatchers.Default. Writes nothing.
 */

/** What every record screen reads. [gaps] == null when Riyo couldn't read its unobserved intervals (never "no gap"). */
data class DioRecordWorld(
    val loaded: Boolean = false,
    val world: DioWorld? = null,
    /** The real moment the user last left the Dio landing (null = never); the model is asked with it. */
    val lastLooked: Long? = null,
    val now: Long = 0L,
    val zone: ZoneId = ZoneId.systemDefault(),
    val retentionDays: Int = 7,
    val paused: Boolean = false,
    val state: VisibilityState? = null,
    val gaps: List<LongRange>? = null,
)

private const val DAY = 86_400_000L

/**
 * The shared read. The model is asked once with the real lastLooked; `DioWorld.changes` holds every retained change and
 * the screens filter it (DioRecordChanges.window) by [DioRecordWorld.lastLooked] or a period.
 */
fun dioRecordWorldFlow(c: AppContainer, visibility: Flow<VisibilityState?>): Flow<DioRecordWorld> {
    val periods: Flow<List<BlindPeriod>?> = c.visibility.observePeriods(System.currentTimeMillis() - 31 * DAY)
        .map<List<BlindPeriod>, List<BlindPeriod>?> { it }
        .catch { emit(null) }
    return combine(dioSourceFlow(c), DioLastLooked.of(c.settings).value, periods, visibility) { s, stored, ps, state ->
        // What the Digital World home SHOWED in this process (it stores "left" on ON_STOP, i.e. as the user steps in
        // here), else the stored moment: otherwise "since you last looked" would always be empty from the home.
        val lastLooked = com.riyo.app.ui.dio.freeze.screens.world.DioWorldAnchor.effective(stored)
        val world = DioWorldModel.of(s, s.now, s.zone, lastLooked, DioObservation(state, ps))
        DioRecordWorld(true, world, lastLooked, s.now, s.zone, s.prefs.retentionDays, s.paused, state, if (ps == null) null else world.coverageGaps)
    }.flowOn(Dispatchers.Default)
}

/** Base for the three record ViewModels: the screen pushes the visibility state in; the world comes out. */
abstract class DioRecordViewModel(c: AppContainer) : ViewModel() {
    val visibility = MutableStateFlow<VisibilityState?>(null)
    val world: StateFlow<DioRecordWorld> = dioRecordWorldFlow(c, visibility)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DioRecordWorld())
}

class DioRecordChangesViewModel(c: AppContainer) : DioRecordViewModel(c) {
    /** null = the default scope (since last looked when known, else Today). In memory only. */
    val scope = MutableStateFlow<DioChangeScope?>(null)
    val filter = MutableStateFlow(DioChangeFilter.ALL)
    companion object { val Factory: ViewModelProvider.Factory = dioViewModelFactory { DioRecordChangesViewModel(it) } }
}

class DioRecordArchiveViewModel(c: AppContainer) : DioRecordViewModel(c) {
    val filter = MutableStateFlow(DioArchiveFilter.ALL)
    companion object { val Factory: ViewModelProvider.Factory = dioViewModelFactory { DioRecordArchiveViewModel(it) } }
}

/** The query lives in this ViewModel's memory only: never saved, never listed ("Recent searches" is not built, FU-6). */
class DioRecordSearchViewModel(c: AppContainer) : DioRecordViewModel(c) {
    val query = MutableStateFlow("")
    val chip = MutableStateFlow(DioSearchChip.ALL)
    val focus = MutableStateFlow<DioSearchFocus?>(null)
    /** Whether the "What Riyo couldn't see" ask is open. In memory only. */
    val fog = MutableStateFlow(false)
    companion object { val Factory: ViewModelProvider.Factory = dioViewModelFactory { DioRecordSearchViewModel(it) } }
}
