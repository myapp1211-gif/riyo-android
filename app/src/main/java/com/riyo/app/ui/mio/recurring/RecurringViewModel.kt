package com.riyo.app.ui.mio.recurring

import com.riyo.app.ui.storageRead
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riyo.app.AppContainer
import com.riyo.app.data.repository.RecurringWrite
import com.riyo.app.domain.mio.MioEvidenceGate
import com.riyo.app.domain.mio.ShowAmounts
import com.riyo.app.domain.mio.recurring.AutopayEvidence
import com.riyo.app.domain.mio.recurring.AutopayNotice
import com.riyo.app.domain.mio.recurring.AutopayState
import com.riyo.app.domain.mio.recurring.AutopayStatus
import com.riyo.app.domain.mio.recurring.DetailState
import com.riyo.app.domain.mio.recurring.OwnerAnswer
import com.riyo.app.domain.mio.recurring.RecurringConfig
import com.riyo.app.domain.mio.recurring.RecurringRecord
import com.riyo.app.domain.mio.recurring.RecurringViews
import com.riyo.app.domain.mio.recurring.RegisterState
import com.riyo.app.domain.mio.recurring.SuggestionRow
import com.riyo.app.domain.mio.recurring.Suggestions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * A22 R1: state for the Subscriptions, AutoPay and Detail screens. NOT reachable on this branch (no route; the Mio tab is locked).
 *
 *  - Suggestions are computed from the rows Riyo still holds and kept in memory only; nothing is stored until the owner says "Keep this".
 *  - "Show amounts" is a value in this object and in no store: hidden by default, hidden again when the surface is left ([leave]).
 *  - Coverage: no trustworthy per-day coverage source exists, so none is wired and every missing-payment judgement reads NOT_WATCHED
 *    (addendum C1: the question "Did you cancel...?" will rarely be asked until a source exists).
 *  - Mio never alerts, never changes an AutoPay, never touches a bank or a payment app.
 */
class RecurringViewModel(private val c: AppContainer) : ViewModel() {
    private val config = RecurringConfig.INITIAL
    private val zone = java.time.ZoneId.systemDefault()

    val records: StateFlow<List<RecurringRecord>> = c.mioRecurring.observeAll().storageRead(c, "RecurringViewModel.records").stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _show = MutableStateFlow(ShowAmounts.DEFAULT)
    val show: StateFlow<ShowAmounts> = _show
    fun toggleShow() { _show.value = _show.value.toggle() }
    /** Leaving the surface hides amounts again. */
    fun leave() { _show.value = _show.value.leave() }

    private val _suggestions = MutableStateFlow(Suggestions(emptyList(), emptyList(), emptyList()))
    val suggestions: StateFlow<Suggestions> = _suggestions
    private var notices: List<AutopayNotice> = emptyList()

    private fun today(): LocalDate = LocalDate.now(zone)

    /** Opening a section: recompute the suggestions (memory) and repair a missed hook (idempotent). Failures show the normal content. */
    fun refresh() {
        viewModelScope.launch {
            runCatching {
                val rows = c.repository.rowsBetween(0, Long.MAX_VALUE)
                val events = MioEvidenceGate.resolveRows(rows).events
                notices = AutopayEvidence.notices(rows, zone)
                c.mioRecurringIngest.reconcileRetained(0, Long.MAX_VALUE)
                _suggestions.value = c.mioRecurring.suggestions(events, notices, today())
            }
        }
    }

    fun register(list: List<RecurringRecord>, sug: Suggestions, s: ShowAmounts): RegisterState =
        RecurringViews.register(list, sug.subscriptions.size, today(), notices, s)
    fun suggestionRows(sug: Suggestions, s: ShowAmounts): List<SuggestionRow> = RecurringViews.suggestionRows(sug, s)
    fun autopayRows(sug: Suggestions, s: ShowAmounts): List<SuggestionRow> = RecurringViews.autopaySuggestionRows(sug, s)
    fun autopay(list: List<RecurringRecord>, sug: Suggestions, s: ShowAmounts): AutopayState = RecurringViews.autopay(list, sug.autopay.size, today(), notices, s)
    fun detail(r: RecurringRecord, list: List<RecurringRecord>, s: ShowAmounts): DetailState =
        RecurringViews.detail(r, list.indexOfFirst { it.id == r.id } + 1, list.size, today(), null, config, notices, emptyList(), s)

    // ---- the owner's choices; every one is a single, explicit tap
    fun keep(ref: Int) = viewModelScope.launch { _suggestions.value.subscriptions.getOrNull(ref)?.let { c.mioRecurring.confirmSuggestion(it, null, today()) }; refresh() }
    fun notASubscription(ref: Int) = viewModelScope.launch { _suggestions.value.subscriptions.getOrNull(ref)?.let { c.mioRecurring.dismiss(it.merchantKey, today()) }; refresh() }
    fun keepAutopay(ref: Int, amountMinor: Long, status: AutopayStatus) = viewModelScope.launch {
        _suggestions.value.autopay.getOrNull(ref)?.let { c.mioRecurring.confirmAutopay(it, amountMinor, status, today()) }; refresh()
    }
    fun notAnAutopay(ref: Int) = viewModelScope.launch { _suggestions.value.autopay.getOrNull(ref)?.let { c.mioRecurring.dismiss(it.merchantKey, today()) }; refresh() }
    /** The one open question of today (at most one, earliest expected first), marked as asked only when it is shown. No coverage source: none is ever open. */
    fun surfaceQuestion(list: List<RecurringRecord>) = viewModelScope.launch {
        com.riyo.app.domain.mio.recurring.OwnerQuestions.surfacedToday(com.riyo.app.domain.mio.recurring.OwnerQuestions.open(list, today(), null, config), config)
            .forEach { c.mioRecurring.markQuestionShown(it.recordId, it.cycleDay, today()) }
    }
    fun answer(id: String, a: OwnerAnswer) = viewModelScope.launch { c.mioRecurring.applyOwnerAnswer(id, a, today()) }
    fun removeCancelled(id: String) = viewModelScope.launch { c.mioRecurring.removeCancelled(id, today()); refresh() }
    fun remove(id: String) = viewModelScope.launch { c.mioRecurring.removeRecord(id); refresh() }
    fun removeAll() = viewModelScope.launch { c.mioRecurring.removeAll(); refresh() }
    fun addPayment(id: String, day: LocalDate, amountMinor: Long) = viewModelScope.launch { c.mioRecurring.addPaymentByHand(id, day, amountMinor, today()) }
    fun setAutopay(id: String, status: AutopayStatus) = viewModelScope.launch { c.mioRecurring.setAutopayStatus(id, status, today()) }
    fun capReached(list: List<RecurringRecord>) = list.size >= config.maxRecords
    fun wasRefused(w: RecurringWrite<*>) = w is RecurringWrite.CapReached
}
