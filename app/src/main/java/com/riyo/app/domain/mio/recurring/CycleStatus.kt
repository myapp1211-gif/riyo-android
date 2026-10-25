package com.riyo.app.domain.mio.recurring

import com.riyo.app.evidence.CoverageState
import java.time.LocalDate

/**
 * A22-17: where a record's open cycle stands TODAY. Derived, never stored, never a claim about the bank.
 *
 *  - UPCOMING: before the expected day.
 *  - PAYMENT_PENDING: the expected day and each of the next [RecurringConfig.graceDays] days with no payment. Riyo only waits: no
 *    situation, no question. (Day 5 is pending, day 6 is not observed: the boundary is inclusive of the grace days.)
 *  - NOTICE_SEEN: past the grace, an AutoPay alert for this merchant was seen but not the payment itself. No question.
 *  - PAYMENT_NOT_OBSERVED: past the grace, Riyo was watching the whole time, saw nothing. This alone raises the situation and the question.
 *  - NOT_WATCHED: coverage was not COVERED for any part of expected..expected+grace (or is unknown): Riyo cannot tell, so it says so.
 *  - MATCHED: a payment of this cycle was seen (a late one included).
 *  - NOT_APPLICABLE: cancelled by the owner, or no expected day (UNKNOWN interval, no payments).
 * A missing payment NEVER cancels, hides or changes a record.
 */
enum class CycleStatus { UPCOMING, PAYMENT_PENDING, NOTICE_SEEN, PAYMENT_NOT_OBSERVED, NOT_WATCHED, MATCHED, NOT_APPLICABLE }

/** What Riyo was watching on a local day. Unknown is answered as "not covered", never as "covered". */
fun interface DayCoverage { fun on(day: LocalDate): CoverageState }

object CycleStatuses {
    /** Coverage that was fully observed. FOR TESTS: production passes real coverage, or null (which fails closed to NOT_WATCHED). */
    val ALWAYS_COVERED = DayCoverage { CoverageState.COVERED }

    /**
     * [paymentDaysSeen]: days of settled payments to this merchant in the rows Riyo still holds (not yet attached to the record, or
     * attached: both are fine). [noticeSeenOn]: days of AutoPay-typed alerts for this merchant. Both are read-time evidence.
     */
    fun of(
        r: RecurringRecord, today: LocalDate, coverage: DayCoverage?, config: RecurringConfig,
        noticeSeenOn: List<LocalDate> = emptyList(), paymentDaysSeen: List<LocalDate> = emptyList(),
    ): CycleStatus {
        if (r.lifecycle == RecurringLifecycle.USER_CONFIRMED_CANCELLED) return CycleStatus.NOT_APPLICABLE
        val expected = ExpectedPayment.nextExpected(r) ?: return CycleStatus.NOT_APPLICABLE
        val window = ExpectedPayment.window(expected, r.interval, config)
        // A payment seen inside this cycle's window (a late one too) matches the cycle, on whatever day it appears.
        if (paymentDaysSeen.any { it in window && !it.isAfter(today) }) return CycleStatus.MATCHED
        if (today.isBefore(expected)) return CycleStatus.UPCOMING
        val graceEnd = expected.plusDays(config.graceDays.toLong())
        if (!today.isAfter(graceEnd)) return CycleStatus.PAYMENT_PENDING
        // Past the grace: coverage first, then AutoPay notices, then "not observed".
        var d = expected
        // Coverage FAILS CLOSED: no coverage information at all is "not watched", never "covered".
        if (coverage == null) return CycleStatus.NOT_WATCHED
        // Only an explicit COVERED counts. A source that throws, answers for another day, or has no row is "not covered" (never a default of covered).
        while (!d.isAfter(graceEnd)) {
            val answer = try { coverage.on(d) } catch (e: Exception) { return CycleStatus.NOT_WATCHED }
            if (answer != CoverageState.COVERED) return CycleStatus.NOT_WATCHED
            d = d.plusDays(1)
        }
        // An AutoPay alert often announces the debit the day before: the notice window opens with the cycle window.
        if (noticeSeenOn.any { it in DayWindow(window.start, window.end) }) return CycleStatus.NOTICE_SEEN
        return CycleStatus.PAYMENT_NOT_OBSERVED
    }

    /** The owner's combined lifecycle word for a record (the stored lifecycle plus the derived cycle). */
    fun lifecycleView(r: RecurringRecord, status: CycleStatus): SubscriptionLifecycle = when (r.lifecycle) {
        RecurringLifecycle.USER_CONFIRMED_CANCELLED -> SubscriptionLifecycle.USER_CONFIRMED_CANCELLED
        RecurringLifecycle.UNKNOWN -> SubscriptionLifecycle.UNKNOWN
        RecurringLifecycle.USER_CONFIRMED_ACTIVE ->
            if (status == CycleStatus.PAYMENT_NOT_OBSERVED) SubscriptionLifecycle.PAYMENT_NOT_OBSERVED else SubscriptionLifecycle.USER_CONFIRMED_ACTIVE
        RecurringLifecycle.ACTIVE -> when (status) {
            CycleStatus.UPCOMING -> SubscriptionLifecycle.UPCOMING
            CycleStatus.PAYMENT_PENDING -> SubscriptionLifecycle.PAYMENT_PENDING
            CycleStatus.PAYMENT_NOT_OBSERVED -> SubscriptionLifecycle.PAYMENT_NOT_OBSERVED
            else -> SubscriptionLifecycle.ACTIVE
        }
    }
}

/** An open "Do you still have this subscription?" for one record and one cycle. */
data class OpenQuestion(val recordId: String, val cycleDay: LocalDate)

object OwnerQuestions {
    /**
     * Every question that is open today: a record in PAYMENT_NOT_OBSERVED whose cycle has not been asked about. Asking is once per
     * cycle (A22-18): "Not sure" and "Yes" both mark the cycle as asked, so nothing nags. A cancelled record never asks.
     */
    fun open(records: List<RecurringRecord>, today: LocalDate, coverage: DayCoverage?, config: RecurringConfig, notices: (RecurringRecord) -> List<LocalDate> = { emptyList() }, paymentsSeen: (RecurringRecord) -> List<LocalDate> = { emptyList() }): List<OpenQuestion> =
        records.mapNotNull { r ->
            if (r.lifecycle == RecurringLifecycle.USER_CONFIRMED_CANCELLED) return@mapNotNull null
            if (CycleStatuses.of(r, today, coverage, config, notices(r), paymentsSeen(r)) != CycleStatus.PAYMENT_NOT_OBSERVED) return@mapNotNull null
            val cycle = ExpectedPayment.nextExpected(r) ?: return@mapNotNull null
            if (r.askedForCycleDay == cycle) null else Triple(r, cycle, OpenQuestion(r.id, cycle))
        }.sortedWith(compareBy({ it.second }, { it.first.createdDay }, { it.first.id })).map { it.third }

    /**
     * What Mio Home may surface today: at most [RecurringConfig.dailyQuestionCap] (one) open question, and no more than the wider daily
     * budget when the owner has set one (null = not set, no number invented). Pure selection: nothing is delivered or notified.
     */
    fun surfacedToday(open: List<OpenQuestion>, config: RecurringConfig, budgetAvailable: () -> Boolean = { true }): List<OpenQuestion> {
        val cap = minOf(config.dailyQuestionCap, config.dailyQuestionBudget ?: Int.MAX_VALUE).coerceAtLeast(0)
        // The wider daily question budget (#49) is a mechanism only: no implementation ships and no number exists. A budget that says
        // "used up" blocks the question; none wired means only the one-per-day cap applies.
        return if (budgetAvailable()) open.take(cap) else emptyList()
    }
}

/** The owner's answers as pure transitions. A rejection is typed, never an exception. */
sealed interface AnswerResult {
    data class Applied(val record: RecurringRecord) : AnswerResult
    data class Rejected(val why: String) : AnswerResult
}

object OwnerAnswers {
    fun apply(r: RecurringRecord, answer: OwnerAnswer, today: LocalDate): AnswerResult {
        val cycle = ExpectedPayment.nextExpected(r)
        return AnswerResult.Applied(when (answer) {
            // Stays active, the cycle is reset (see ExpectedPayment.nextExpected), no payment and no transaction is written.
            OwnerAnswer.STILL_SUBSCRIBED -> r.copy(lifecycle = RecurringLifecycle.USER_CONFIRMED_ACTIVE, lifecycleDay = today, askedForCycleDay = cycle, updatedDay = today)
            // Cancelled: reminders and expected lines stop; the record and its payments stay until the owner removes them.
            OwnerAnswer.CANCELLED -> r.copy(lifecycle = RecurringLifecycle.USER_CONFIRMED_CANCELLED, lifecycleDay = today, askedForCycleDay = cycle, updatedDay = today)
            // Not sure: unknown, and the cycle counts as asked so it does not nag.
            OwnerAnswer.NOT_SURE -> r.copy(lifecycle = RecurringLifecycle.UNKNOWN, lifecycleDay = today, askedForCycleDay = cycle, updatedDay = today)
        })
    }

    /** A payment after any answer: ACTIVE again, except after the owner's own cancellation (Riyo never changes that state). */
    fun afterPayment(r: RecurringRecord, today: LocalDate): RecurringRecord =
        if (r.lifecycle == RecurringLifecycle.USER_CONFIRMED_CANCELLED) r.copy(updatedDay = today)
        else r.copy(lifecycle = RecurringLifecycle.ACTIVE, lifecycleDay = today, updatedDay = today)

    /** A22 R3: after "Yes, I cancelled it" Riyo asks ONCE "Remove <name> from your list now?" with [Remove] and [Keep as cancelled]. */
    fun removeNowQuestion(r: RecurringRecord): String? =
        if (r.lifecycle == RecurringLifecycle.USER_CONFIRMED_CANCELLED) RecurringStrings.removeNow(r.displayName) else null

    /** The outcome of [Remove]: the record and its payments are gone, and only a one-way merchant key is remembered. */
    data class Removal(val records: List<RecurringRecord>, val dismissals: CapResult<List<Dismissal>>)

    /**
     * A22 R3 "Remove": a HARD delete of the record and every payment it held, plus ONLY a salted one-way hash of the merchant key for
     * 180 days (the same list and the same 200-cap rule as "Not a subscription"), so the suggestion does not come back. [hashKey] is the
     * stage-R1 salted hash; it is passed in, so this stays pure. "Keep as cancelled" is simply "do nothing": the record stays, listed
     * in the collapsed Cancelled section until the owner removes it.
     */
    fun remove(records: List<RecurringRecord>, id: String, dismissals: List<Dismissal>, today: LocalDate, config: RecurringConfig, hashKey: (String) -> String): Removal {
        val gone = records.firstOrNull { it.id == id } ?: return Removal(records, CapResult.Ok(dismissals))
        return Removal(records.filter { it.id != id }, RecurringCaps.addDismissal(dismissals, hashKey(gone.merchantKey), today, config))
    }
}
