package com.riyo.app.ui.dio.area

import com.riyo.app.ui.storageRead
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.riyo.app.AppContainer
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.ui.dio.dioSourceFlow
import com.riyo.app.ui.dio.dioViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/*
 * DIO PROTOTYPE — areas stream ViewModels. Each collects [dioSourceFlow] ONCE (one read of what Riyo keeps) and maps it
 * with a pure function from DioAreaModel.kt on Dispatchers.Default. Read-only: no ViewModel here writes anything.
 */

/** Routes owned by the areas stream, all under `dio/area/{id}` (DioRoutes.AREA is the foundation's). */
object DioAreaRoutes {
    /** The deeper view: everything Riyo kept in the area in a period. */
    const val KEPT = "dio/area/{id}/kept/{period}"
    fun kept(id: String, period: SpioPeriod) = "dio/area/" + android.net.Uri.encode(id) + "/kept/" + period.name
    /** One item in the area: an event ("event:…") or one app's notifications ("app:<package>"). */
    const val ITEM = "dio/area/{id}/item/{key}"
    fun item(id: String, key: String) = "dio/area/" + android.net.Uri.encode(id) + "/item/" + android.net.Uri.encode(key)
}

class DioAreaViewModel(c: AppContainer, private val areaId: String) : ViewModel() {
    val period = MutableStateFlow(SpioPeriod.TODAY)
    val page: StateFlow<DioAreaPage> = combine(dioSourceFlow(c), period) { s, p -> DioAreaModel.of(s, areaId, p) }
        .storageRead(c, "DioAreaViewModel.page").flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DioAreaPage())

    companion object { fun factory(id: String): ViewModelProvider.Factory = dioViewModelFactory { DioAreaViewModel(it, id) } }
}

class DioAreaKeptViewModel(c: AppContainer, private val areaId: String, start: SpioPeriod) : ViewModel() {
    val period = MutableStateFlow(start)
    val kept: StateFlow<DioAreaKept> = combine(dioSourceFlow(c), period) { s, p -> DioAreaModel.kept(s, areaId, p) }
        .storageRead(c, "DioAreaKeptViewModel.kept").flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DioAreaKept(period = start))

    companion object {
        fun factory(id: String, start: SpioPeriod): ViewModelProvider.Factory = dioViewModelFactory { DioAreaKeptViewModel(it, id, start) }
    }
}

class DioAreaItemViewModel(c: AppContainer, private val areaId: String, private val key: String) : ViewModel() {
    val item: StateFlow<DioAreaItem> = dioSourceFlow(c).map { s -> DioAreaModel.item(s, areaId, key) }
        .storageRead(c, "DioAreaItemViewModel.item").flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DioAreaItem())

    companion object {
        fun factory(id: String, key: String): ViewModelProvider.Factory = dioViewModelFactory { DioAreaItemViewModel(it, id, key) }
    }
}
