package com.riyo.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riyo.app.AppContainer
import com.riyo.app.data.repository.MirrorRepository
import com.riyo.app.domain.lio.LioMemory
import com.riyo.app.domain.mirror.MirrorTemplate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Phase 2C-1 Life Mirror (docs/PHASE2C1_PLAN.md). Loads only when the Mirror screen asks ([load]): opening anything else
 * never generates a week. Moments are passed through for display only (B1: the Mirror may show your text; nothing reads it).
 */
class MirrorViewModel(private val c: AppContainer) : ViewModel() {
    data class Ui(val loading: Boolean = true, val opened: MirrorRepository.Opened? = null, val moments: List<LioMemory> = emptyList())

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui.asStateFlow()

    /** Learned: templates switched off by "Not true". */
    val switchedOff: StateFlow<List<MirrorTemplate>> = c.mirror.observeSwitchedOff().storageRead(c, "MirrorViewModel.switchedOff").stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun load(monday: LocalDate? = null) = viewModelScope.launch {
        if (c.storageProblem != null) { _ui.value = Ui(loading = false); return@launch }
        // A storage failure is the explicit state, never "Your first week appears after it ends"; any other failure as before (null).
        val opened = runCatching { c.reads.read("MirrorViewModel.load", { return@launch }) { c.mirror.open(monday) } }.getOrNull()
        val moments = (opened as? MirrorRepository.Opened.Week)?.view?.week?.let { w ->
            runCatching { c.lio.observeMemories().first() }.getOrDefault(emptyList()).filter { it.start >= w.start && it.start < w.end }.sortedBy { it.start }
        }.orEmpty()
        _ui.value = Ui(loading = false, opened = opened, moments = moments)
    }

    fun notTrue(statementId: String) = viewModelScope.launch {
        c.mirror.notTrue(statementId)
        (ui.value.opened as? MirrorRepository.Opened.Week)?.let { load(it.view.week.monday) }
    }

    fun setNote(monday: LocalDate, text: String?) = viewModelScope.launch { c.mirror.setNote(monday, text); load(monday) }

    fun reEnable(t: MirrorTemplate) = viewModelScope.launch { c.mirror.reEnable(t) }
}
