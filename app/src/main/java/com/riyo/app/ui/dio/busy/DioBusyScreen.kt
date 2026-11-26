package com.riyo.app.ui.dio.busy

import com.riyo.app.ui.storageRead
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.riyo.app.AppContainer
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.busy.DioBusyApp
import com.riyo.app.domain.engine.dio.busy.DioBusyApps
import com.riyo.app.domain.engine.dio.busy.DioBusyWords
import com.riyo.app.ui.Nav
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.dio.DioEmptyState
import com.riyo.app.ui.dio.DioIcons
import com.riyo.app.ui.dio.DioScaffold
import com.riyo.app.ui.dio.DioSectionHeader
import com.riyo.app.ui.dio.DioSpace
import com.riyo.app.ui.dio.DioTheme
import com.riyo.app.ui.dio.area.DioAreaLoading
import com.riyo.app.ui.dio.area.DioAreaModel
import com.riyo.app.ui.dio.area.DioAreaRowView
import com.riyo.app.ui.dio.area.DioAreaRoutes
import com.riyo.app.ui.dio.area.DioAreaTextLines
import com.riyo.app.ui.dio.area.DioPeriodSwitch
import com.riyo.app.ui.dio.area.dioAreaCoverage
import com.riyo.app.ui.dio.dioSourceFlow
import com.riyo.app.ui.dio.dioViewModelFactory
import com.riyo.app.ui.dio.rememberDioCoverage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/*
 * DIO PROTOTYPE — the thread "Apps that send the most" (OWNER-DIO-REDESIGN-1015; busiest-apps stream). The default
 * screen the three concept directions may restyle: apps ordered by how many notifications Riyo kept from each, with
 * Riyo's own kinds and the part of the day, each opening the areas stream's app item view
 * (`dio/area/{id}/item/app:<pkg>`), which opens the existing item detail. Counts only; never screen time.
 */
object DioBusyRoutes {
    const val BUSY = "dio/busy"
}

/**
 * Registers `dio/busy`. NOT YET CALLED: DioNavGraph.kt is foundation-frozen; the one-line foundation change requested
 * from Master is `dioBusyRoutes(nav)` inside `dioPrototypeGraph` (plus the import).
 */
fun NavGraphBuilder.dioBusyRoutes(nav: Nav) {
    composable(DioBusyRoutes.BUSY) { DioBusyScreen(nav) }
}

data class DioBusy(
    val loaded: Boolean = false,
    val period: SpioPeriod = SpioPeriod.TODAY,
    val apps: List<DioBusyApp> = emptyList(),
    val paused: Boolean = false,
    val retentionDays: Int = 7,
    val now: Long = 0,
)

/** One [dioSourceFlow] collection, mapped off the main thread by the pure [DioBusyApps]. Writes nothing. */
class DioBusyViewModel(c: AppContainer) : ViewModel() {
    val period = MutableStateFlow(SpioPeriod.TODAY)
    val state: StateFlow<DioBusy> = combine(dioSourceFlow(c), period) { s, p ->
        DioBusy(true, p, DioBusyApps.of(s, p, s.now, s.zone), s.paused, s.prefs.retentionDays, s.now)
    }.storageRead(c, "DioBusyViewModel.state").flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DioBusy())

    companion object { val Factory: ViewModelProvider.Factory = dioViewModelFactory { DioBusyViewModel(it) } }
}

@Composable
fun DioBusyScreen(nav: Nav) {
    val vm: DioBusyViewModel = viewModel(factory = DioBusyViewModel.Factory)
    val st by vm.state.collectAsStateWithLifecycle()
    val coverage = rememberDioCoverage(paused = st.paused, now = st.now.takeIf { it > 0 } ?: System.currentTimeMillis())
    val observing = coverage == VisibilityState.OBSERVING
    val c = DioTheme.colors

    DioScaffold(title = DioBusyWords.TITLE, nav = nav, subtitle = DioBusyWords.subtitle(st.period)) {
        dioAreaCoverage(coverage, nav)
        item(key = "period") { DioPeriodSwitch(st.period) { vm.period.value = it } }
        if (!st.loaded) { item(key = "loading") { DioAreaLoading() }; return@DioScaffold }
        if (st.apps.isEmpty()) {
            item(key = "empty") {
                DioEmptyState(DioBusyWords.emptyTitle(st.period, observing), DioBusyWords.EMPTY_BODY,
                    glyph = DioIcons.Explore, modifier = Modifier.padding(top = DioSpace.gap))
            }
        } else {
            DioBusyWords.summary(st.apps, st.period)?.let { line ->
                item(key = "summary") { DioAreaTextLines(listOf(line), Modifier.padding(top = DioSpace.gap)) }
            }
            item(key = "apps-h") { DioSectionHeader("By notifications Riyo kept", prototype = true) }
            st.apps.forEach { a ->
                item(key = "app:${a.pkg}") {
                    DioAreaRowView(DioIcons.Explore, c.teal, a.label, DioBusyWords.counts(a) + "\n" + DioBusyWords.detail(a),
                        onOpen = { nav.to(DioAreaRoutes.item(a.areaId, DioAreaModel.appKey(a.pkg))) },
                        leading = { Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { AppIcon(a.pkg, a.label, 36.dp) } })
                }
            }
        }
        item(key = "scope") {
            DioAreaTextLines(listOf(DioBusyWords.SCOPE, DioBusyWords.NOT_COLLECTED, DioBusyWords.retention(st.retentionDays)),
                Modifier.padding(top = DioSpace.section))
        }
    }
}
