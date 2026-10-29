package com.riyo.app.domain.mio.recurring

import com.riyo.app.domain.mio.ShowAmounts
import com.riyo.app.evidence.Provenance
import java.time.LocalDate

/*
 * P5, P6, P8: the Register, the Detail and the AutoPay section of the MIO Workspace as PURE STATE MODELS. No Compose, no navigation,
 * no storage; the Mio tab stays locked. Names and amounts pass through [ShowAmounts] only: hidden, a row reads "Subscription n of N"
 * and the amount is a digit-free mask; dates, interval words and status words stay visible. Never a total, a monthly cost or a ranking.
 */

fun intervalWord(i: RecurringInterval): String = when (i) {
    RecurringInterval.WEEKLY -> "weekly"; RecurringInterval.FORTNIGHTLY -> "fortnightly"; RecurringInterval.MONTHLY -> "monthly"
    RecurringInterval.QUARTERLY -> "quarterly"; RecurringInterval.ANNUAL -> "yearly"; RecurringInterval.UNKNOWN -> "unknown"
}

/** Formats paise as rupees for a shown amount. The only place a figure is turned into text in this package. */
fun rupees(minor: Long): String {
    val whole = minor / 100; val paise = (minor % 100).toInt()
    return "₹" + String.format(java.util.Locale.US, "%,d", whole) + if (paise > 0) String.format(java.util.Locale.US, ".%02d", paise) else ""
}

data class RegisterRow(
    val recordId: String, val name: String, val amount: String, val interval: String, val statusWord: String,
    val expectedLine: String, val autopayLabel: String, val youAddedThis: Boolean, val group: Int,
)

/** [cancelledCollapsed]: the Cancelled section is collapsed by default (A22 R3); rows with group 2 belong to it. */
data class RegisterState(val rows: List<RegisterRow>, val possibleCount: Int, val addByHand: Boolean = true, val removeAllVisible: Boolean, val cancelledCollapsed: Boolean = true)

data class HistoryLine(val day: String, val amount: String, val mayIncludeDuplicate: Boolean, val extra: Boolean, val youAddedThis: Boolean)

data class DetailState(
    val recordId: String, val name: String, val statusWord: String, val autopayLine: String, val amount: String, val intervalLine: String,
    val lastPaymentLine: String?, val expectedLine: String?, val cycleLine: String?, val history: List<HistoryLine>,
    val canAnswer: Boolean, val question: String?, val keptBecause: String, val disclosures: List<String>,
)

data class AutopayRow(val recordId: String, val name: String, val amount: String, val expectedLine: String?, val statusWord: String, val lastNoticeLine: String?)
data class AutopayState(val rows: List<AutopayRow>, val possibleCount: Int, val cannotActLine: String, val infoLines: List<String>)

object RecurringViews {
    private fun name(r: RecurringRecord, ordinal: Int, total: Int, s: ShowAmounts) = if (s.visible) r.displayName else "Subscription $ordinal of $total"
    private fun amount(minor: Long, s: ShowAmounts) = s.display(rupees(minor))

    private fun statusWord(r: RecurringRecord): String = when (r.lifecycle) {
        RecurringLifecycle.ACTIVE -> "Active"; RecurringLifecycle.USER_CONFIRMED_ACTIVE -> "You said it's active"
        RecurringLifecycle.UNKNOWN -> "Not sure"; RecurringLifecycle.USER_CONFIRMED_CANCELLED -> "Cancelled"
    }

    private fun expectedLine(r: RecurringRecord, today: LocalDate, notices: List<AutopayNotice>): String? {
        if (r.lifecycle == RecurringLifecycle.USER_CONFIRMED_CANCELLED) return null
        val e = ExpectedPayment.nextExpected(r) ?: return RecurringStrings.NOT_ENOUGH_HISTORY.takeIf { r.interval == RecurringInterval.UNKNOWN }
        // One representation of a due date: an alert announcing it inside this cycle replaces the prediction (A22-16(e)).
        val announced = notices.filter { it.merchantKey == r.merchantKey && !it.day.isBefore(e.minusDays(7)) }.minByOrNull { it.day }
        return announced?.let { RecurringStrings.announced(it.day) } ?: RecurringStrings.expected(e, basedOnOwner = r.intervalProvenance == Provenance.CONFIRMED)
    }

    fun register(records: List<RecurringRecord>, possibleCount: Int, today: LocalDate, notices: List<AutopayNotice>, s: ShowAmounts): RegisterState {
        val list = records.filter { it.inSubscriptions }
        val ordered = list.sortedWith(compareBy<RecurringRecord>({ group(it) }, { ExpectedPayment.nextExpected(it) ?: LocalDate.MAX }, { it.id }))
        val rows = ordered.mapIndexed { i, r ->
            RegisterRow(r.id, name(r, i + 1, ordered.size, s), amount(r.typicalAmountMinor, s), intervalWord(r.interval), statusWord(r),
                expectedLine(r, today, notices).orEmpty(), RecurringStrings.autopayStatus(r.autopayStatus, r.autopayConfirmedDay), r.youAddedThis, group(r))
        }
        return RegisterState(rows, possibleCount, removeAllVisible = records.isNotEmpty())
    }

    /** Active first, then "Not sure", then Cancelled. */
    private fun group(r: RecurringRecord) = when (r.lifecycle) {
        RecurringLifecycle.ACTIVE, RecurringLifecycle.USER_CONFIRMED_ACTIVE -> 0
        RecurringLifecycle.UNKNOWN -> 1
        RecurringLifecycle.USER_CONFIRMED_CANCELLED -> 2
    }

    fun detail(
        r: RecurringRecord, ordinal: Int, total: Int, today: LocalDate, coverage: DayCoverage?, config: RecurringConfig,
        notices: List<AutopayNotice>, paymentsSeen: List<LocalDate>, s: ShowAmounts,
    ): DetailState {
        val status = CycleStatuses.of(r, today, coverage, config, notices.filter { it.merchantKey == r.merchantKey }.map { it.day }, paymentsSeen)
        val observed = r.observedPayments.size
        val intervalLine = when {
            r.interval == RecurringInterval.UNKNOWN -> RecurringStrings.NOT_ENOUGH_HISTORY
            r.intervalProvenance == Provenance.CONFIRMED -> "You said ${intervalWord(r.interval)}"
            else -> "Looks ${intervalWord(r.interval)}, worked out from $observed payments you've kept"
        }
        val cycleLine = when (status) {
            CycleStatus.PAYMENT_PENDING -> ExpectedPayment.nextExpected(r)?.let { RecurringStrings.pending(it, config.graceDays) }
            CycleStatus.PAYMENT_NOT_OBSERVED -> RecurringStrings.notObserved(name(r, ordinal, total, s))
            CycleStatus.NOTICE_SEEN -> notices.filter { it.merchantKey == r.merchantKey }.maxByOrNull { it.day }?.let { RecurringStrings.noticeSeen(it.day) }
            CycleStatus.NOT_WATCHED -> RecurringStrings.NOT_WATCHING
            else -> null
        }
        val disclosures = buildList {
            add(RecurringStrings.noHolidayCalendar(config.graceDays))
            r.payments.minByOrNull { it.day }?.let { add(RecurringStrings.keptBackTo(it.day, today)) }       // D7: any interval, the year when not this year
            add(RecurringStrings.UNLISTED_MERCHANT_NOTE)                                                      // D8 (no well-known-name list exists)
        }
        val canAnswer = status == CycleStatus.PAYMENT_NOT_OBSERVED
        return DetailState(
            r.id, name(r, ordinal, total, s), statusWord(r), RecurringStrings.autopayStatus(r.autopayStatus, r.autopayConfirmedDay),
            amount(r.typicalAmountMinor, s), intervalLine,
            r.lastCyclePayment?.let { RecurringStrings.lastPayment(it.day) },
            expectedLine(r, today, notices), cycleLine,
            r.payments.sortedByDescending { it.day }.take(config.paymentsKept).map {
                HistoryLine(RecurringStrings.day(it.day), amount(it.amountMinor, s), it.uncertain, it.role == PaymentRole.EXTRA, it.entrySource == EntrySource.HAND_ADDED)
            },
            canAnswer, RecurringStrings.question(name(r, ordinal, total, s)).takeIf { canAnswer }, RecurringStrings.KEPT_BECAUSE, disclosures,
        )
    }

    fun autopay(records: List<RecurringRecord>, possibleCount: Int, today: LocalDate, notices: List<AutopayNotice>, s: ShowAmounts): AutopayState {
        val list = records.filter { it.autopayStatus != AutopayStatus.UNKNOWN || !it.inSubscriptions }
        val ordered = list.sortedWith(compareBy<RecurringRecord>({ ExpectedPayment.nextExpected(it) ?: LocalDate.MAX }, { it.id }))
        val rows = ordered.mapIndexed { i, r ->
            AutopayRow(r.id, name(r, i + 1, ordered.size, s), amount(r.typicalAmountMinor, s), expectedLine(r, today, notices),
                RecurringStrings.autopayStatus(r.autopayStatus, r.autopayConfirmedDay), r.lastAutopayNoticeDay?.let { "Last AutoPay alert seen ${RecurringStrings.day(it)}" })
        }
        // "You have an active AutoPay for X": informational, only for an AutoPay the owner confirmed, and only behind Show amounts for the name.
        val info = ordered.filter { it.autopayStatus == AutopayStatus.ACTIVE }.mapIndexed { i, r -> RecurringStrings.autopayActive(name(r, i + 1, ordered.size, s)) }
        return AutopayState(rows, possibleCount, RecurringStrings.CANNOT_ACT, info)
    }

    /** A possible subscription as a row: the sentence and its evidence (days stay visible; amounts only behind Show amounts). In memory only. */
    fun suggestionRows(sug: Suggestions, s: ShowAmounts): List<SuggestionRow> =
        sug.subscriptions.mapIndexed { i, x ->
            val name = if (s.visible) x.name else "Possible subscription ${i + 1} of ${sug.subscriptions.size}"
            SuggestionRow(i, if (s.visible) RecurringStrings.suggestion(x.days.size, name, intervalWord(x.interval)) else name,
                x.days.joinToString(", ") { RecurringStrings.day(it) } + "  " + s.display(rupees(x.amountsMinor.last())))
        }

    fun autopaySuggestionRows(sug: Suggestions, s: ShowAmounts): List<SuggestionRow> =
        sug.autopay.mapIndexed { i, x ->
            val name = if (s.visible) x.name else "Possible AutoPay ${i + 1} of ${sug.autopay.size}"
            SuggestionRow(i, if (s.visible) RecurringStrings.autopaySuggestion(name, x.day) else name, RecurringStrings.day(x.day))
        }
}

data class SuggestionRow(val ref: Int, val line: String, val evidence: String)
