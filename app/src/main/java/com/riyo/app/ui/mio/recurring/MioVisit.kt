package com.riyo.app.ui.mio.recurring

import com.riyo.app.domain.mio.ShowAmounts
import com.riyo.app.domain.mio.recurring.AutopayNotice
import com.riyo.app.domain.mio.recurring.Suggestions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

/**
 * What a section's read of the retained rows gave (MB-2 E-12, E-15 (4); spec S-02a, S-02e, S-04a, S-04e). In memory only.
 *  - Loading: the read has not ended. No "no suggestions" line, no W-57 and no A22-21 line (W-64 shows).
 *  - Ready: the suggestions, the AutoPay notices, the first day still in the notification window, and the days of the payments
 *    that fit more than one record (W-88), by record id.
 *  - Fault: the read failed (the rows, the gate, the notice step, the reconcile or the retention setting). W-65 says so; nothing
 *    from a partial read is shown. A storage failure is also the app-wide storage state (S-02d, S-04d).
 */
sealed interface SuggestionRead {
    data object Loading : SuggestionRead
    data class Ready(
        val suggestions: Suggestions, val notices: List<AutopayNotice>, val windowStart: LocalDate, val fitsMoreThanOne: Map<String, List<LocalDate>>,
    ) : SuggestionRead
    data object Fault : SuggestionRead
}

/**
 * One Mio visit (MB-2 S-17; spec G-1, G-2; V1S-3 (k), D-05 a): one Show amounts shared by MIO Home, both sections, the Detail and
 * the sheets; the visit's "Not now" set; the notes shown in a dismissed suggestion's place; the last section read, so a Detail shows
 * the same alert facts as the list it came from; and a visit number. The container holds ONE per process, in memory only: nothing
 * here is saved (no saved state, no settings, no file). [leave] ends the visit: on leaving the Mio routes, on going to the
 * background or the screen locking (the activity stops), and a new process starts with a new holder.
 */
class MioVisit {
    private val _show = MutableStateFlow(ShowAmounts.DEFAULT)
    val show: StateFlow<ShowAmounts> = _show.asStateFlow()
    fun toggleShow() { _show.value = _show.value.toggle() }

    /** Suggestions the owner put aside for this visit ("Not now", or "It's turned off", which stores nothing, Q6-2), by shop key. */
    private val _notNow = MutableStateFlow<Set<String>>(emptySet())
    val notNow: StateFlow<Set<String>> = _notNow.asStateFlow()
    fun putAside(key: String) { _notNow.value = _notNow.value + key }

    /** Shops answered "Not a subscription" or "Not an AutoPay" this visit: W-31's note shows in the suggestion's place (S-13). */
    private val _answered = MutableStateFlow<Set<String>>(emptySet())
    val answered: StateFlow<Set<String>> = _answered.asStateFlow()
    fun answeredNot(key: String) { _answered.value = _answered.value + key }

    private val _read = MutableStateFlow<SuggestionRead>(SuggestionRead.Loading)
    val read: StateFlow<SuggestionRead> = _read.asStateFlow()
    fun setRead(r: SuggestionRead) { _read.value = r }

    private val _number = MutableStateFlow(0)
    val number: StateFlow<Int> = _number.asStateFlow()

    /** The visit ends: hidden again, the put-aside set and notes cleared, the read forgotten. Never saved. */
    fun leave() {
        _show.value = _show.value.leave()
        _notNow.value = emptySet()
        _answered.value = emptySet()
        _read.value = SuggestionRead.Loading
        _number.value = _number.value + 1
    }
}
