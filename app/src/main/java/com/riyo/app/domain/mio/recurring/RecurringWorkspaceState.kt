package com.riyo.app.domain.mio.recurring

import com.riyo.app.domain.mio.ShowAmounts
import com.riyo.app.evidence.Provenance
import java.time.LocalDate

/*
 * P5, P6, P8: the Register, the Detail and the AutoPay section of the MIO Workspace as PURE STATE MODELS. No Compose, no navigation,
 * no storage. Names and amounts pass through [ShowAmounts] only: hidden, a row reads "Subscription n of N" ("AutoPay n of N" on the
 * AutoPay list, Q6-5) and the amount is a digit-free mask; dates, interval words and status words stay visible. Never a total, a
 * monthly cost or a ranking. MB-2 (plan R5): the Route B words (RouteBWords), one numbering per list, the moving open cycle and the
 * status cycle (E-6), and signed A22-21's expected line for an AutoPay-only record with an UNKNOWN interval (E-15, on its AutoPay row
 * only; its Detail shows W-21 and no expected line, spec S-03 l.483).
 */

fun intervalWord(i: RecurringInterval): String = when (i) {
    RecurringInterval.WEEKLY -> "weekly"; RecurringInterval.FORTNIGHTLY -> "fortnightly"; RecurringInterval.MONTHLY -> "monthly"
    RecurringInterval.QUARTERLY -> "quarterly"; RecurringInterval.ANNUAL -> "yearly"; RecurringInterval.UNKNOWN -> "unknown"
}

/** E-9 (IN-1): the gap noun for "about a {noun} apart", so it reads "about a month apart", never "about a monthly apart". */
fun intervalNoun(i: RecurringInterval): String = when (i) {
    RecurringInterval.WEEKLY -> RouteBWords.t("IN-1", "weekly"); RecurringInterval.FORTNIGHTLY -> RouteBWords.t("IN-1", "fortnightly")
    RecurringInterval.MONTHLY -> RouteBWords.t("IN-1", "monthly"); RecurringInterval.QUARTERLY -> RouteBWords.t("IN-1", "quarterly")
    RecurringInterval.ANNUAL -> RouteBWords.t("IN-1", "yearly"); RecurringInterval.UNKNOWN -> RouteBWords.t("IN-1", "monthly")
}

/** Formats paise as rupees for a shown amount. The only place a figure is turned into text in this package. */
fun rupees(minor: Long): String {
    val whole = minor / 100; val paise = (minor % 100).toInt()
    return "₹" + String.format(java.util.Locale.US, "%,d", whole) + if (paise > 0) String.format(java.util.Locale.US, ".%02d", paise) else ""
}

/** [cantMatch]: the record's own name gives no Q-I key (RK-2, S-02g); the row is listed under W-36, not with the kept rows. */
data class RegisterRow(
    val recordId: String, val name: String, val amount: String, val interval: String, val statusWord: String,
    val expectedLine: String, val autopayLabel: String, val youAddedThis: Boolean, val group: Int, val cantMatch: Boolean = false,
)

/**
 * [cancelledCollapsed]: the Cancelled section is collapsed by default (A22 R3); rows with group 2 belong to it. [capLine]: W-46 with
 * the configured number while the records are at the cap, so the section says it as it opens (spec S-02c, re-check M-5).
 */
data class RegisterState(
    val rows: List<RegisterRow>, val possibleCount: Int, val addByHand: Boolean = true, val removeAllVisible: Boolean, val cancelledCollapsed: Boolean = true,
    val capLine: String? = null,
)

/** [seenInAlert]: W-89 on an observed entry (OQ-3 a). */
data class HistoryLine(val day: String, val amount: String, val mayIncludeDuplicate: Boolean, val extra: Boolean, val youAddedThis: Boolean, val seenInAlert: Boolean = false)

/**
 * The Detail. MB-2 adds, each null or empty when it does not apply: [noticeLine] (W-14 as a separate fact line, OQ-7 b),
 * [amountChangeLine] (W-12), [afterCancelledLine] (W-13), [cancelledAutopayLine] (W-60), [fitsMoreThanOne] (W-88, dated) and
 * [hasPayments] (History and W-24 are hidden on a record with no payment, V-30).
 */
data class DetailState(
    val recordId: String, val name: String, val statusWord: String, val autopayLine: String, val amount: String, val intervalLine: String,
    val lastPaymentLine: String?, val expectedLine: String?, val cycleLine: String?, val history: List<HistoryLine>,
    val canAnswer: Boolean, val question: String?, val keptBecause: String, val disclosures: List<String>,
    val noticeLine: String? = null, val amountChangeLine: String? = null, val afterCancelledLine: String? = null,
    val cancelledAutopayLine: String? = null, val fitsMoreThanOne: List<String> = emptyList(), val hasPayments: Boolean = true,
    /** W-23 "You added this" after the status word, for a record the owner made by hand (V-25; re-check H-2). */
    val youAddedThis: Boolean = false,
)

data class AutopayRow(val recordId: String, val name: String, val amount: String, val expectedLine: String?, val statusWord: String, val lastNoticeLine: String?)
/** [removeAllVisible]: Remove all is offered whenever any A22 record exists (A22-32), even one only in Subscriptions. [capLine]: as on the Register (S-04c). */
data class AutopayState(
    val rows: List<AutopayRow>, val possibleCount: Int, val cannotActLine: String, val infoLines: List<String>, val removeAllVisible: Boolean = false,
    val capLine: String? = null,
)

object RecurringViews {
    private fun name(r: RecurringRecord, ordinal: Int, total: Int, s: ShowAmounts, autopayList: Boolean = false) =
        if (s.visible) r.displayName else if (autopayList) RecurringStrings.hiddenAutopay(ordinal, total) else RecurringStrings.hiddenSubscription(ordinal, total)
    private fun amount(minor: Long, s: ShowAmounts) = s.display(rupees(minor))

    private fun statusWord(r: RecurringRecord): String = when (r.lifecycle) {
        RecurringLifecycle.ACTIVE -> "Active"; RecurringLifecycle.USER_CONFIRMED_ACTIVE -> "You said it's active"
        RecurringLifecycle.UNKNOWN -> "Not sure"; RecurringLifecycle.USER_CONFIRMED_CANCELLED -> "Cancelled"
    }

    private fun expectedLine(r: RecurringRecord, today: LocalDate, notices: List<AutopayNotice>, ctx: LineContext): String? {
        if (r.lifecycle == RecurringLifecycle.USER_CONFIRMED_CANCELLED) return null
        val e = expectedDay(r, today, ctx) ?: return noExpectedDayLine(r, notices, ctx)
        // One representation of a due date: an alert announcing it inside this cycle replaces the prediction (A22-16(e)).
        val announced = notices.filter { it.merchantKey == r.merchantKey && !it.day.isBefore(e.minusDays(7)) }.minByOrNull { it.day }
        return announced?.let { RecurringStrings.announced(it.day) } ?: RecurringStrings.expected(e, basedOnOwner = r.intervalProvenance == Provenance.CONFIRMED)
    }

    /** Where an expected line is shown, and what the views know about the visit's notice read ([windowStart] null: not read or failed). */
    private data class LineContext(val surface: Surface, val config: RecurringConfig, val windowStart: LocalDate?, val status: CycleStatus? = null)
    private enum class Surface { SUBSCRIPTIONS, DETAIL, AUTOPAY }

    /**
     * E-6 (Q-11 (a)): the day the expected line names. The status cycle while the status is UPCOMING or PAYMENT_PENDING (so W-07
     * and W-09 name one day), and the open cycle otherwise. Where no status is passed (the lists, which pass no seen payment), that
     * is the status cycle until its grace has passed.
     */
    private fun expectedDay(r: RecurringRecord, today: LocalDate, ctx: LineContext): LocalDate? {
        val sc = ExpectedPayment.statusCycle(r, today, ctx.config) ?: return null
        val waiting = ctx.status?.let { it == CycleStatus.UPCOMING || it == CycleStatus.PAYMENT_PENDING }
            ?: !today.isAfter(sc.plusDays(ctx.config.graceDays.toLong()))
        return if (waiting) sc else ExpectedPayment.openCycle(r, today, ctx.config)
    }

    /**
     * No expected day of its own. An AutoPay-only record with an UNKNOWN interval (E-15 (3)): on its AutoPay row, signed A22-21's
     * day as W-08 while an alert gives one, else no line (spec S-04 l.542, "else none"); on its Detail, no expected line (l.483);
     * never W-21 and never `lastAutopayNoticeDay` as a stand-in, and no line while the notices are not read or failed. Any other
     * record with an UNKNOWN interval: W-21, as before.
     */
    private fun noExpectedDayLine(r: RecurringRecord, notices: List<AutopayNotice>, ctx: LineContext): String? = when {
        AutopayEvidence.takesAnnouncedDay(r) ->
            if (ctx.surface == Surface.AUTOPAY) ctx.windowStart?.let { AutopayEvidence.announcedExpectedDay(r, notices, it) }?.let { RecurringStrings.announced(it) } else null
        else -> RecurringStrings.NOT_ENOUGH_HISTORY.takeIf { r.interval == RecurringInterval.UNKNOWN }
    }

    /** A22-21's day for a record that takes it (E-15 (1)), from the notices read this visit; null otherwise or while not read. */
    fun announcedDayFor(r: RecurringRecord, notices: List<AutopayNotice>, windowStart: LocalDate?): LocalDate? =
        if (windowStart != null && AutopayEvidence.takesAnnouncedDay(r)) AutopayEvidence.announcedExpectedDay(r, notices, windowStart) else null

    fun register(
        records: List<RecurringRecord>, possibleCount: Int, today: LocalDate, notices: List<AutopayNotice>, s: ShowAmounts,
        windowStart: LocalDate? = null, config: RecurringConfig = RecurringConfig.INITIAL,
    ): RegisterState {
        val ordered = subscriptionsOrder(records, today, config)
        val ctx = LineContext(Surface.SUBSCRIPTIONS, config, windowStart)
        val rows = ordered.mapIndexed { i, r ->
            RegisterRow(r.id, name(r, i + 1, ordered.size, s), amount(r.typicalAmountMinor, s), intervalWord(r.interval), statusWord(r),
                expectedLine(r, today, notices, ctx).orEmpty(), RecurringStrings.autopayStatus(r.autopayStatus, r.autopayConfirmedDay), r.youAddedThis, group(r),
                cantMatch = merchantKeyOf(r.displayName) == null)
        }
        return RegisterState(rows, possibleCount, removeAllVisible = records.isNotEmpty(), capLine = capLine(records, config))
    }

    /**
     * W-46 while every record slot is used (the write's own rule, RecurringCaps.canAddRecord over all records, and its configured
     * number, never a literal; A22-R2-9 (a)); null below the cap. Spec S-02c / S-04c: it shows near the top of the section.
     */
    fun capLine(records: List<RecurringRecord>, config: RecurringConfig = RecurringConfig.INITIAL): String? =
        if (RecurringCaps.canAddRecord(records.size, config)) null else RouteBWords.fill("W-46", "n" to "${config.maxRecords}")

    /** The Subscriptions list's one ordering (and so its one numbering, S-17 (a)): group, then the open cycle's day, then id. */
    fun subscriptionsOrder(records: List<RecurringRecord>, today: LocalDate, config: RecurringConfig = RecurringConfig.INITIAL): List<RecurringRecord> =
        records.filter { it.inSubscriptions }.sortedWith(compareBy<RecurringRecord>({ group(it) }, { ExpectedPayment.openCycle(it, today, config) ?: LocalDate.MAX }, { it.id }))

    /** The AutoPay list's one ordering: the open cycle's day, then id. Records with AutoPay Unknown that are in Subscriptions are not on it. */
    fun autopayOrder(records: List<RecurringRecord>, today: LocalDate, config: RecurringConfig = RecurringConfig.INITIAL): List<RecurringRecord> =
        records.filter { it.autopayStatus != AutopayStatus.UNKNOWN || !it.inSubscriptions }
            .sortedWith(compareBy<RecurringRecord>({ ExpectedPayment.openCycle(it, today, config) ?: LocalDate.MAX }, { it.id }))

    /** Active first, then "Not sure", then Cancelled. */
    private fun group(r: RecurringRecord) = when (r.lifecycle) {
        RecurringLifecycle.ACTIVE, RecurringLifecycle.USER_CONFIRMED_ACTIVE -> 0
        RecurringLifecycle.UNKNOWN -> 1
        RecurringLifecycle.USER_CONFIRMED_CANCELLED -> 2
    }

    /**
     * The Detail. [ordinal] and [total] are the record's number on the list it was opened from, and [fromAutopay] says which list,
     * so the hidden name is the list's own ("Subscription n of N" or "AutoPay n of N"; S-17 (a), Q6-5). [fitsMoreThanOneDays]: the
     * days of payments in the rows read this visit that fit this record and another one equally (W-88, in memory only).
     */
    fun detail(
        r: RecurringRecord, ordinal: Int, total: Int, today: LocalDate, coverage: DayCoverage?, config: RecurringConfig,
        notices: List<AutopayNotice>, paymentsSeen: List<LocalDate>, s: ShowAmounts,
        windowStart: LocalDate? = null, fromAutopay: Boolean = false, fitsMoreThanOneDays: List<LocalDate> = emptyList(),
    ): DetailState {
        val own = notices.filter { it.merchantKey == r.merchantKey }
        val announcedDay = announcedDayFor(r, notices, windowStart)
        val status = CycleStatuses.of(r, today, coverage, config, own.map { it.day }, paymentsSeen, announcedDay)
        val shownName = name(r, ordinal, total, s, fromAutopay)
        val intervalLine = when {
            r.interval == RecurringInterval.UNKNOWN -> RecurringStrings.NOT_ENOUGH_HISTORY
            r.intervalProvenance == Provenance.CONFIRMED -> RecurringStrings.youSaid(intervalWord(r.interval))
            else -> RecurringStrings.looks(intervalWord(r.interval))
        }
        val expectedLine = expectedLine(r, today, notices, LineContext(Surface.DETAIL, config, windowStart, status))
        // E-15 (8), A22-16 (e): while the expected line is the announced line (W-08), no W-09 is shown beside it for the same cycle.
        val announcedShown = expectedLine?.let { RecurringStrings.isAnnounced(it) } == true
        val statusCycle = ExpectedPayment.statusCycle(r, today, config)
        val cycleLine = when (status) {
            // On A22-21's path (no status cycle) nothing is shown while UPCOMING or PAYMENT_PENDING: the Detail shows no expected day.
            CycleStatus.PAYMENT_PENDING -> if (announcedShown) null else statusCycle?.let { RecurringStrings.pending(it, config.graceDays) }
            CycleStatus.PAYMENT_NOT_OBSERVED -> RecurringStrings.notObserved(shownName)
            CycleStatus.NOTICE_SEEN -> own.maxByOrNull { it.day }?.let { RecurringStrings.noticeSeen(it.day) }
            CycleStatus.NOT_WATCHED -> RecurringStrings.NOT_WATCHING
            else -> null
        }
        // OQ-7 b: an AutoPay alert in the status cycle's window is stated as a separate fact beside W-22; the status is unchanged.
        val noticeLine = if (status == CycleStatus.NOT_WATCHED && statusCycle != null) {
            val w = ExpectedPayment.window(statusCycle, r.interval, config)
            own.filter { it.day in w }.maxByOrNull { it.day }?.let { RecurringStrings.noticeSeen(it.day) }
        } else null
        val cycles = r.payments.filter { it.role == PaymentRole.CYCLE }.sortedBy { it.day }
        // W-12 (A22-19): the newest cycle payment against the one before it, at or beyond the configured band; both figures, no cause.
        val amountChangeLine = cycles.takeLast(2).takeIf { it.size == 2 }?.let { (prev, last) ->
            val band = prev.amountMinor * config.amountChangeRelative
            if (prev.amountMinor > 0 && kotlin.math.abs(last.amountMinor - prev.amountMinor) >= band - 1e-9)
                RecurringStrings.amountChanged(shownName, amount(prev.amountMinor, s), amount(last.amountMinor, s)) else null
        }
        val cancelled = r.lifecycle == RecurringLifecycle.USER_CONFIRMED_CANCELLED
        // W-13 (A22-18): a payment after the owner marked it cancelled; the lifecycle does not change.
        val afterCancelledLine = if (cancelled) r.payments.filter { it.day.isAfter(r.lifecycleDay) }.maxByOrNull { it.day }?.let { RecurringStrings.afterCancelled(shownName, it.day) } else null
        val cancelledAutopayLine = if (cancelled && r.autopayStatus == AutopayStatus.ACTIVE) RecurringStrings.CANCELLED_BUT_AUTOPAY_ACTIVE else null
        val disclosures = buildList {
            add(RecurringStrings.noHolidayCalendar(config.graceDays))
            r.payments.minByOrNull { it.day }?.let { add(RecurringStrings.keptBackTo(it.day, today)) }       // D7: any interval, the year when not this year
            add(RecurringStrings.UNLISTED_MERCHANT_NOTE)                                                      // D8 (no well-known-name list exists)
        }
        val canAnswer = status == CycleStatus.PAYMENT_NOT_OBSERVED
        return DetailState(
            r.id, shownName, statusWord(r), RecurringStrings.autopayStatus(r.autopayStatus, r.autopayConfirmedDay),
            amount(r.typicalAmountMinor, s), intervalLine,
            r.lastCyclePayment?.let { RecurringStrings.lastPayment(it.day) },
            expectedLine, cycleLine,
            r.payments.sortedByDescending { it.day }.take(config.paymentsKept).map {
                HistoryLine(RecurringStrings.day(it.day), amount(it.amountMinor, s), it.uncertain, it.role == PaymentRole.EXTRA, it.entrySource == EntrySource.HAND_ADDED,
                    seenInAlert = it.entrySource == EntrySource.OBSERVED)
            },
            canAnswer, (if (s.visible) RecurringStrings.question(r.displayName) else RecurringStrings.QUESTION_HIDDEN).takeIf { canAnswer },
            RecurringStrings.KEPT_BECAUSE, disclosures,
            noticeLine = noticeLine?.takeIf { it != cycleLine }, amountChangeLine = amountChangeLine, afterCancelledLine = afterCancelledLine,
            cancelledAutopayLine = cancelledAutopayLine,
            fitsMoreThanOne = fitsMoreThanOneDays.distinct().sortedBy { it.toEpochDay() }.map { RecurringStrings.fitsMoreThanOneOn(it) },
            hasPayments = r.payments.isNotEmpty(),
            youAddedThis = r.youAddedThis,
        )
    }

    fun autopay(
        records: List<RecurringRecord>, possibleCount: Int, today: LocalDate, notices: List<AutopayNotice>, s: ShowAmounts,
        windowStart: LocalDate? = null, config: RecurringConfig = RecurringConfig.INITIAL,
    ): AutopayState {
        val ordered = autopayOrder(records, today, config)
        val ctx = LineContext(Surface.AUTOPAY, config, windowStart)
        val rows = ordered.mapIndexed { i, r ->
            // W-57 comes from the notices read this visit (with the stored day of the alert the record was kept from); none before
            // the notices are read or after a fault (S-04a, S-04e).
            val lastSeen = if (windowStart == null) null else (notices.filter { it.merchantKey == r.merchantKey }.map { it.day } + listOfNotNull(r.lastAutopayNoticeDay))
                .maxByOrNull { it.toEpochDay() }?.let { RecurringStrings.lastAlertSeen(it) }
            AutopayRow(r.id, name(r, i + 1, ordered.size, s, autopayList = true), amount(r.typicalAmountMinor, s), expectedLine(r, today, notices, ctx),
                RecurringStrings.autopayStatus(r.autopayStatus, r.autopayConfirmedDay), lastSeen)
        }
        // "You have an active AutoPay for X": informational, only for an AutoPay the owner confirmed, and only behind Show amounts for the name.
        val info = ordered.mapIndexedNotNull { i, r -> if (r.autopayStatus == AutopayStatus.ACTIVE) RecurringStrings.autopayActive(name(r, i + 1, ordered.size, s, autopayList = true)) else null }
        return AutopayState(rows, possibleCount, RecurringStrings.CANNOT_ACT, info, removeAllVisible = records.isNotEmpty(), capLine = capLine(records, config))
    }

    /** A possible subscription as a row: the sentence and its evidence (days stay visible; amounts only behind Show amounts). In memory only. */
    fun suggestionRows(sug: Suggestions, s: ShowAmounts): List<SuggestionRow> =
        sug.subscriptions.mapIndexed { i, x ->
            val noun = intervalNoun(x.interval)
            SuggestionRow(
                ref = i,
                line = if (s.visible) RecurringStrings.suggestion(x.name, noun) else RecurringStrings.suggestionHidden(noun),
                evidence = x.days.joinToString(", ") { RecurringStrings.day(it) },
                amount = s.display(rupees(x.amountsMinor.last())),
                label = if (s.visible) null else RecurringStrings.hiddenPossibleSubscription(i + 1, sug.subscriptions.size),
                why = RecurringStrings.whyPayments(x.days, noun),
                whyAmounts = x.amountsMinor.map { s.display(rupees(it)) },
                merchantKey = x.merchantKey,
                whyDays = x.days.map { RecurringStrings.day(it) },
            )
        }

    fun autopaySuggestionRows(sug: Suggestions, s: ShowAmounts): List<SuggestionRow> =
        sug.autopay.mapIndexed { i, x ->
            SuggestionRow(
                ref = i,
                line = if (s.visible) RecurringStrings.autopaySuggestion(x.name, x.day) else RecurringStrings.autopaySuggestionHidden(x.day),
                evidence = RecurringStrings.day(x.day),
                label = if (s.visible) null else RecurringStrings.hiddenPossibleAutopay(i + 1, sug.autopay.size),
                why = RecurringStrings.whyAlert(x.day),
                merchantKey = x.merchantKey,
            )
        }

    /** S-02f (W-85): each shop with two payments about a month apart, which Riyo may not suggest; hidden "Another shop {n}". */
    fun twoPaymentLines(sug: Suggestions, s: ShowAmounts): List<String> =
        sug.insufficient.mapIndexed { i, x -> if (s.visible) RecurringStrings.twoPayments(x.name) else RecurringStrings.twoPaymentsHidden(i + 1) }
}

/**
 * A suggestion as shown. [evidence]: the days; [amount]: the last amount, masked while hidden; [label]: W-58 while hidden (null when
 * shown, because the sentence carries the name); [why]: W-78's evidence sentence; [whyAmounts]: each payment's amount, masked while
 * hidden; [merchantKey] is kept in memory only, so "Not now" can leave this suggestion out for the visit, and is never shown.
 * [whyDays]: each payment's day, paired with [whyAmounts] row by row on the "Why am I seeing this?" sheet (S-14; re-check M-16).
 */
data class SuggestionRow(
    val ref: Int, val line: String, val evidence: String, val amount: String = "", val label: String? = null, val why: String = "",
    val whyAmounts: List<String> = emptyList(), val merchantKey: String = "", val whyDays: List<String> = emptyList(),
)
