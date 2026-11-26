package com.riyo.app.ui.dio.freeze.screens.world

import com.riyo.app.ui.storageRead
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riyo.app.AppContainer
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.ZoneId

/*
 * DIO FREEZE, WORLD STREAM — one ViewModel per screen. Each collects ONE dioSourceFlow (the foundation's shared read),
 * the stored lastLooked, the stored Visibility periods and the current Visibility state (pushed by the screen, which
 * computes it with rememberDioCoverage) into a DioObservation, and runs DioWorldModel.of off the main thread.
 * Read-only, except the home's markLeft (DioLastLooked, the model's own operational key).
 */

/** What a world screen draws: the model's world plus what Riyo can see and keep. */
data class DioWorldUi(
    val loaded: Boolean = false,
    val world: DioWorld? = null,
    val now: Long = 0L,
    val zone: ZoneId = ZoneId.systemDefault(),
    /** null until the screen has pushed it (the model then treats coverage as PARTIAL, never COVERED). */
    val visibility: VisibilityState? = null,
    val paused: Boolean = false,
    val retentionDays: Int = 7,
)

private const val DAY = 86_400_000L

/** The shared pipeline. [lastLooked] maps the stored value to the one this screen compares with. */
internal fun dioWorldUiFlow(c: AppContainer, visibility: Flow<VisibilityState?>, lastLooked: (Long?) -> Long?): Flow<DioWorldUi> {
    val since = System.currentTimeMillis() - 31 * DAY                 // retention is at most 30 days
    return combine(dioSourceFlow(c), DioLastLooked.of(c.settings).value, c.visibility.observePeriods(since), visibility) { s, stored, periods, vis ->
        val ll = lastLooked(stored)
        DioWorldUi(
            loaded = true,
            world = DioWorldModel.of(s, s.now, s.zone, ll, DioObservation(vis, periods)),
            now = s.now, zone = s.zone, visibility = vis, paused = s.paused, retentionDays = s.prefs.retentionDays,
        )
    }.storageRead(c, "dioWorldUiFlow").flowOn(Dispatchers.Default)     // the Dio tab (dial), world home, away, area world: held() only ever gets this
}

abstract class DioWorldScreenViewModel : ViewModel() {
    /** The screen pushes Riyo's current Visibility state here (computed in Compose by rememberDioCoverage). */
    val visibility = MutableStateFlow<VisibilityState?>(null)
    abstract val ui: StateFlow<DioWorldUi>
    protected fun Flow<DioWorldUi>.held(): StateFlow<DioWorldUi> = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DioWorldUi())
}

/** dio/w: compares with the stored lastLooked; marks the user as having left (ON_STOP / dispose). */
class DioWorldHomeViewModel(private val c: AppContainer) : DioWorldScreenViewModel() {
    override val ui = dioWorldUiFlow(c, visibility) { it }.held()

    /** On the app scope, so leaving (which may clear this ViewModel) never cancels the write. */
    fun markLeft() { c.appScope.launch { DioLastLooked.of(c.settings).markLeft(System.currentTimeMillis()) } }

    companion object { val Factory = dioViewModelFactory { DioWorldHomeViewModel(it) } }
}

/** dio/w/away: compares with the lastLooked the home showed (route `since`, else [DioWorldAnchor], else stored). */
class DioAwayViewModel(c: AppContainer, since: DioWorldRoutes.Since?) : DioWorldScreenViewModel() {
    override val ui = dioWorldUiFlow(c, visibility) { stored ->
        when (since) {
            is DioWorldRoutes.Since.At -> since.at
            DioWorldRoutes.Since.None -> null
            null -> DioWorldAnchor.effective(stored)
        }
    }.held()

    companion object { fun factory(since: DioWorldRoutes.Since?) = dioViewModelFactory { DioAwayViewModel(it, since) } }
}

/** dio/w/area/{areaId}: the whole world (badge parity), filtered to one area by DioAreaText.view. */
class DioAreaWorldViewModel(c: AppContainer) : DioWorldScreenViewModel() {
    override val ui = dioWorldUiFlow(c, visibility) { DioWorldAnchor.effective(it) }.held()

    companion object { val Factory = dioViewModelFactory { DioAreaWorldViewModel(it) } }
}
