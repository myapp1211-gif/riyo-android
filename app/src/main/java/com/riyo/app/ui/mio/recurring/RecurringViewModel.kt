package com.riyo.app.ui.mio.recurring

import com.riyo.app.ui.storageRead
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riyo.app.AppContainer
import com.riyo.app.data.repository.RecurringWrite
import com.riyo.app.domain.mio.CanonicalFinancialEvent
import com.riyo.app.domain.mio.MioEvidenceGate
import com.riyo.app.domain.mio.ShowAmounts
import com.riyo.app.domain.mio.recurring.AutopayEvidence
import com.riyo.app.domain.mio.recurring.AutopayState
import com.riyo.app.domain.mio.recurring.AutopayStatus
import com.riyo.app.domain.mio.recurring.DetailState
import com.riyo.app.domain.mio.recurring.OwnerAnswer
import com.riyo.app.domain.mio.recurring.PaymentFacts
import com.riyo.app.domain.mio.recurring.PaymentToRecord
import com.riyo.app.domain.mio.recurring.RecurringConfig
import com.riyo.app.domain.mio.recurring.RecurringInterval
import com.riyo.app.domain.mio.recurring.RecurringRecord
import com.riyo.app.domain.mio.recurring.RecurringViews
import com.riyo.app.domain.mio.recurring.RegisterState
import com.riyo.app.domain.mio.recurring.RouteBWords
import com.riyo.app.domain.mio.recurring.SuggestionRow
import com.riyo.app.domain.mio.recurring.Suggestions
import com.riyo.app.domain.model.RiyoNotification
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * What an owner write gave, for the sheet or form that asked (MB-2 S-02c, S-03a, S-03c, S-05a, S-10 to S-12). Words only, never
 * an exception's text: [Refused.words] is W-73 to W-76 or W-46, [Failed] is W-84 (a save) or W-94 (a remove).
 */
sealed interface WriteOutcome {
    data object Done : WriteOutcome
    /** [cap]: the refusal is the record cap (W-46), which also shows near the top of the section (S-02c, S-04c). */
    data class Refused(val words: String, val cap: Boolean = false) : WriteOutcome
    /** The record is gone (S-03a: W-67). */
    data object Gone : WriteOutcome
    data class Failed(val words: String) : WriteOutcome
}

/**
 * The 09d1018b re-check's N-1: a failed "Not a ..." (W-84) is remembered with the suggestion it failed on, and found again by that
 * suggestion's in-memory shop key (never shown), not by its place in the list, which is renumbered after every Not now, Keep or
 * answer. It is said on that suggestion's card only, on no card that moves into its place, and not at all once that suggestion has
 * left the list. It lives here, not in a screen file, because the screens never read a shop key (RouteBGuardsTest g11).
 */
internal fun failureOn(rows: List<SuggestionRow>, failed: Pair<SuggestionRow, String>?): Pair<Int, String>? =
    failed?.let { (row, words) -> rows.firstOrNull { it.merchantKey == row.merchantKey }?.let { it.ref to words } }

/**
 * A22 R1, MB-2 Route B: state for MIO Home, the Subscriptions and AutoPay sections, the Detail, the sheets and the forms.
 *
 *  - The records come from MioRecurringRepository.observeAfterRekey (E-1 (c)): null while loading (S-01a, S-02a, S-04a), never an
 *    empty list in place of a failed read (a storage failure is the app-wide state, S-01b, S-02d).
 *  - The section read (rows, gate, notices, reconcile, retention setting) runs only when a section opens (DM-4 (a)); MIO Home and
 *    the Detail never read a Dio row. Its result is the visit's (MioVisit), so the Detail shows the facts of the list it came from.
 *    A failure is never swallowed (E-12): a storage failure is recorded as the app-wide state, any other fault is W-65.
 *  - Show amounts and "Not now" are the visit's (MioVisit), in memory only and never saved.
 *  - Coverage: no trustworthy per-day coverage source exists, so none is wired and every missing-payment judgement reads NOT_WATCHED
 *    (Q6-1; the question "Did you cancel...?" is never asked on Route B, so [surfaceQuestion] has no caller).
 *  - Mio never alerts, never changes an AutoPay, never touches a bank or a payment app.
 *
 * [rowReader] reads the retained rows; it is injectable only so a test can count the reads (S-01 acceptance (4)).
 */
class RecurringViewModel(
    private val c: AppContainer,
    private val rowReader: suspend () -> List<RiyoNotification> = { c.repository.rowsBetween(0, Long.MAX_VALUE) },
) : ViewModel() {
    private val config = RecurringConfig.INITIAL
    private val zone = java.time.ZoneId.systemDefault()
    private val visit get() = c.mioVisit

    val records: StateFlow<List<RecurringRecord>?> = c.mioRecurring.observeAfterRekey().storageRead(c, "RecurringViewModel.records").stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val show: StateFlow<ShowAmounts> get() = visit.show
    fun toggleShow() = visit.toggleShow()
    /** The visit's section read: Loading, Ready or Fault. */
    val suggestions: StateFlow<SuggestionRead> get() = visit.read
    val notNow: StateFlow<Set<String>> get() = visit.notNow
    val answered: StateFlow<Set<String>> get() = visit.answered

    private fun today(): LocalDate = LocalDate.now(zone)

    /** Opening a section (the DM-4 (a) moment): recompute the suggestions and the notices (memory) and repair a missed hook. */
    fun refresh() {
        visit.setRead(SuggestionRead.Loading)
        viewModelScope.launch { visit.setRead(read()) }
    }

    private suspend fun read(): SuggestionRead = try {
        val rows = rowReader()
        val events = MioEvidenceGate.resolveRows(rows).events
        val notices = AutopayEvidence.notices(rows, zone)
        c.mioRecurringIngest.reconcileRetained(0, Long.MAX_VALUE)
        val retentionDays = c.settings.current().retentionDays
        val today = today()
        val sug = c.mioRecurring.suggestions(events, notices, today)            // awaits the re-key try (E-1 (c))
        SuggestionRead.Ready(sug, notices, AutopayEvidence.windowStart(today, retentionDays), fitsMoreThanOne(events, c.mioRecurring.records()))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // A storage failure is the app-wide explicit state (S-02d, S-04d); any other fault is W-65 in the section (S-02e, S-04e).
        c.reads.record("RecurringViewModel.suggestions", e)
        SuggestionRead.Fault
    }

    /** W-88, in memory only: for each record, the days of the payments read that fit it and another record equally. */
    private fun fitsMoreThanOne(events: List<CanonicalFinancialEvent>, records: List<RecurringRecord>): Map<String, List<LocalDate>> {
        val out = HashMap<String, MutableList<LocalDate>>()
        events.mapNotNull { PaymentFacts.of(it, zone) }.forEach { p ->
            PaymentToRecord.fitsMoreThanOne(p, records, config).forEach { id -> out.getOrPut(id) { ArrayList() } += p.day }
        }
        return out
    }

    // ---------------------------------------------------------------- state models (the visit's read; nothing stored)

    private fun ready(read: SuggestionRead) = read as? SuggestionRead.Ready
    /** The suggestions with the visit's put-aside and answered shops left out. */
    private fun visible(read: SuggestionRead, out: Set<String>): Suggestions? = ready(read)?.suggestions?.let { s ->
        Suggestions(s.subscriptions.filter { it.merchantKey !in out }, s.insufficient.filter { it.merchantKey !in out }, s.autopay.filter { it.merchantKey !in out })
    }

    fun register(list: List<RecurringRecord>, read: SuggestionRead, s: ShowAmounts): RegisterState =
        RecurringViews.register(list, 0, today(), ready(read)?.notices.orEmpty(), s, ready(read)?.windowStart, config)
    fun suggestionRows(read: SuggestionRead, out: Set<String>, s: ShowAmounts): List<SuggestionRow> = visible(read, out)?.let { RecurringViews.suggestionRows(it, s) }.orEmpty()
    fun twoPaymentLines(read: SuggestionRead, out: Set<String>, s: ShowAmounts): List<String> = visible(read, out)?.let { RecurringViews.twoPaymentLines(it, s) }.orEmpty()
    fun autopayRows(read: SuggestionRead, out: Set<String>, s: ShowAmounts): List<SuggestionRow> = visible(read, out)?.let { RecurringViews.autopaySuggestionRows(it, s) }.orEmpty()
    fun autopay(list: List<RecurringRecord>, read: SuggestionRead, s: ShowAmounts): AutopayState =
        RecurringViews.autopay(list, 0, today(), ready(read)?.notices.orEmpty(), s, ready(read)?.windowStart, config)

    /** The Detail, numbered as on the list it came from (S-17 (a)); the alert facts from the visit's read (none while not Ready). */
    fun detail(r: RecurringRecord, list: List<RecurringRecord>, fromAutopay: Boolean, read: SuggestionRead, s: ShowAmounts): DetailState {
        fun order(autopay: Boolean) = if (autopay) RecurringViews.autopayOrder(list, today(), config) else RecurringViews.subscriptionsOrder(list, today(), config)
        // The list it came from; a record that is not on that list (an AutoPay-only record opened by its id) takes the other list's number.
        val asked = order(fromAutopay)
        val onAutopay = if (asked.any { it.id == r.id }) fromAutopay else !fromAutopay
        val used = order(onAutopay)
        val at = used.indexOfFirst { it.id == r.id }
        val ok = ready(read)
        return RecurringViews.detail(r, if (at < 0) 1 else at + 1, if (at < 0) 1 else used.size, today(), null, config,
            ok?.notices.orEmpty(), emptyList(), s, ok?.windowStart, onAutopay, ok?.fitsMoreThanOne?.get(r.id).orEmpty())
    }

    /** S-09: the Edit form's starting values while Show amounts is on; null while hidden (the form shows W-03 and DR-01 instead). */
    fun editStart(r: RecurringRecord, s: ShowAmounts): Pair<String, String>? {
        if (!s.visible) return null
        val paise = r.typicalAmountMinor % 100
        return r.displayName to ((r.typicalAmountMinor / 100).toString() + if (paise > 0) "." + paise.toString().padStart(2, '0') else "")
    }

    // ---------------------------------------------------------------- the owner's choices; every one is a single, explicit tap

    private fun refusal(w: RecurringWrite<*>, name: String?): WriteOutcome = outcomeOf(w, name)

    companion object {
        /**
         * A write's result as the screen says it (S-05a, S-02c): the cap from the write's own number (never a literal), the refused
         * name's own words (W-73 "@", W-74 blank, W-75 any other refused name), W-76 for the amount, W-67 when the record is gone.
         */
        internal fun outcomeOf(w: RecurringWrite<*>, name: String?): WriteOutcome = when (w) {
            is RecurringWrite.Ok<*> -> WriteOutcome.Done
            is RecurringWrite.CapReached -> WriteOutcome.Refused(RouteBWords.fill("W-46", "n" to "${w.max}"), cap = true)
            is RecurringWrite.NotFound -> WriteOutcome.Gone
            is RecurringWrite.Invalid -> when (w.why) {
                "name", "merchant" -> WriteOutcome.Refused(
                    when {
                        name.isNullOrBlank() -> RouteBWords.t("W-74")
                        '@' in name -> RouteBWords.t("W-73")
                        else -> RouteBWords.t("W-75")
                    })
                "amount" -> WriteOutcome.Refused(RouteBWords.t("W-76"))
                else -> WriteOutcome.Failed(RouteBWords.t("W-84"))
            }
        }
    }

    private fun write(failure: String, done: (WriteOutcome) -> Unit, block: suspend () -> WriteOutcome) {
        viewModelScope.launch {
            val out = try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { WriteOutcome.Failed(failure) }
            done(out)
            if (out == WriteOutcome.Done) refreshIfRead()
        }
    }
    private val saveFailed get() = RouteBWords.t("W-84")

    /** After a write, the open section's suggestions are read again (a kept shop leaves them). Not after MIO Home or a Detail alone. */
    private suspend fun refreshIfRead() { if (visit.read.value is SuggestionRead.Ready) visit.setRead(read()) }

    private fun putAsideOrAnswered() = visit.notNow.value + visit.answered.value

    /** S-05: "Keep this" on a suggestion, with the interval the owner chose (passed as stated only when changed). */
    fun keep(ref: Int, chosen: RecurringInterval?, done: (WriteOutcome) -> Unit) = write(saveFailed, done) {
        val s = visible(visit.read.value, putAsideOrAnswered())?.subscriptions?.getOrNull(ref) ?: return@write WriteOutcome.Failed(saveFailed)
        refusal(c.mioRecurring.confirmSuggestion(s, chosen?.takeIf { it != s.interval }, today()), s.name)
    }

    /** S-06: "Keep this" on the AutoPay consent sheet: ACTIVE only (the owner's "Yes"), with the amount the owner typed. */
    fun keepAutopay(ref: Int, amountMinor: Long?, done: (WriteOutcome) -> Unit) = write(saveFailed, done) {
        if (amountMinor == null || amountMinor <= 0) return@write WriteOutcome.Refused(RouteBWords.t("W-76"))
        val s = visible(visit.read.value, putAsideOrAnswered())?.autopay?.getOrNull(ref) ?: return@write WriteOutcome.Failed(saveFailed)
        refusal(c.mioRecurring.confirmAutopay(s, amountMinor, AutopayStatus.ACTIVE, today()), s.name)
    }

    /**
     * The real name and last amount of a suggestion, for its consent sheet only (the A22-25 exception: shown whatever Show amounts
     * says, and opening the sheet does not change it). The AutoPay sheet gets no amount: its field starts empty (V-15).
     */
    fun consentText(ref: Int, autopay: Boolean): Pair<String, String>? {
        val v = visible(visit.read.value, putAsideOrAnswered()) ?: return null
        return if (autopay) v.autopay.getOrNull(ref)?.let { it.name to "" }
        else v.subscriptions.getOrNull(ref)?.let { s -> s.name to (s.amountsMinor.lastOrNull()?.let { com.riyo.app.domain.mio.recurring.rupees(it) } ?: "") }
    }
    /** The interval Riyo inferred for a suggestion (the Keep sheet's starting choice). */
    fun inferredInterval(ref: Int): RecurringInterval? = visible(visit.read.value, putAsideOrAnswered())?.subscriptions?.getOrNull(ref)?.interval

    /** "Not now" and "It's turned off" (Q6-2): nothing is stored; the suggestion leaves the list for this visit only. */
    fun putAside(row: SuggestionRow) = visit.putAside(row.merchantKey)

    /** S-13: "Not a subscription" / "Not an AutoPay": one code row written or touched; W-31's note shows in its place for the visit. */
    fun notThis(row: SuggestionRow, done: (WriteOutcome) -> Unit) = write(saveFailed, done) {
        c.mioRecurring.dismiss(row.merchantKey, today())
        visit.answeredNot(row.merchantKey)
        WriteOutcome.Done
    }

    /** S-07. */
    fun createByHand(name: String, amountMinor: Long?, interval: RecurringInterval, inSubscriptions: Boolean, autopay: AutopayStatus, done: (WriteOutcome) -> Unit) =
        write(saveFailed, done) {
            if (amountMinor == null || amountMinor <= 0) return@write WriteOutcome.Refused(RouteBWords.t("W-76"))
            refusal(c.mioRecurring.createByHand(name, amountMinor, interval, inSubscriptions, autopay, today()), name)
        }

    /** S-08. A day, no time of day; not after today. */
    fun addPayment(id: String, day: LocalDate, amountMinor: Long?, done: (WriteOutcome) -> Unit) = write(saveFailed, done) {
        if (amountMinor == null || amountMinor <= 0) return@write WriteOutcome.Refused(RouteBWords.t("W-76"))
        refusal(c.mioRecurring.addPaymentByHand(id, if (day.isAfter(today())) today() else day, amountMinor, today()), null)
    }

    /**
     * S-09. [newName] and [newAmountMinor] are null while Show amounts is off (the fields are masked and the stored name and amount
     * are written unchanged); How often can still be changed (Q-9 (a) as drawn).
     */
    fun edit(r: RecurringRecord, newName: String?, newAmountMinor: Long?, interval: RecurringInterval?, done: (WriteOutcome) -> Unit) = write(saveFailed, done) {
        if (newName != null || newAmountMinor != null) {
            val w = c.mioRecurring.edit(r.id, newName, newAmountMinor, today())
            if (w !is RecurringWrite.Ok) return@write refusal(w, newName)
        }
        if (interval != null && interval != r.interval) {
            val w = c.mioRecurring.confirmInterval(r.id, interval, today())
            if (w !is RecurringWrite.Ok) return@write refusal(w, null)
        }
        WriteOutcome.Done
    }

    /** The "Change AutoPay status" sheet (V-33): only the owner sets it. */
    fun setAutopay(id: String, status: AutopayStatus, done: (WriteOutcome) -> Unit) = write(saveFailed, done) { refusal(c.mioRecurring.setAutopayStatus(id, status, today()), null) }

    /** The day's question, answered (its future open form; not reachable on Route B). */
    fun answer(id: String, a: OwnerAnswer, done: (WriteOutcome) -> Unit) = write(saveFailed, done) { refusal(c.mioRecurring.applyOwnerAnswer(id, a, today()), null) }

    /** S-10 (OQ-4 a): the record and its entries go, in one transaction; no code is kept. */
    fun remove(id: String, done: (WriteOutcome) -> Unit) = write(RouteBWords.t("W-94", "one"), done) {
        if (c.mioRecurring.removeRecord(id)) WriteOutcome.Done else WriteOutcome.Gone
    }

    /** S-11 (unreachable on Route B): hard delete plus one code. */
    fun removeCancelled(id: String, done: (WriteOutcome) -> Unit) = write(RouteBWords.t("W-94", "one"), done) {
        if (c.mioRecurring.removeCancelled(id, today())) WriteOutcome.Done else WriteOutcome.Gone
    }

    /** S-12: every record and entry, one transaction; the codes stay. */
    fun removeAll(done: (WriteOutcome) -> Unit) = write(RouteBWords.t("W-94", "all"), done) { c.mioRecurring.removeAll(); WriteOutcome.Done }

    /** The one open question of today (at most one, earliest expected first), marked as asked only when it is shown. No coverage source: none is ever open, and Route B never calls this. */
    fun surfaceQuestion(list: List<RecurringRecord>) = viewModelScope.launch {
        com.riyo.app.domain.mio.recurring.OwnerQuestions.surfacedToday(com.riyo.app.domain.mio.recurring.OwnerQuestions.open(list, today(), null, config), config)
            .forEach { c.mioRecurring.markQuestionShown(it.recordId, it.cycleDay, today()) }
    }
}
