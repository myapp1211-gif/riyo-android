package com.riyo.app.domain.mio

import com.riyo.app.evidence.Confidence
import com.riyo.app.evidence.Provenance
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/*
 * MIO M-A (owner lock OWNER-MIO-V1-DECISIONS-LOCKED-1023, items 7 and 9): NON-PERSISTENT pure foundations for the later Mio
 * Workspace. No storage, no table, no screen, no navigation, no permission, no logging. The Mio tab stays locked. Nothing here
 * is called by the running app in M-A; it exists so that M-B can be built on tested arithmetic and honest state types.
 *
 * Common rules: a missing value is "unavailable", never 0; amounts in different currencies are never added; an INFERRED result
 * is never shown as observed.
 */

// ---------------------------------------------------------------- currency-safe totals

/** One amount with the currency it was stated in. A null amount is "not stated" and is never counted as 0. */
data class MoneyItem(val amount: Double?, val currency: String?)

/** A total that is honest about what it could not count. */
sealed interface MoneyTotal {
    /** Nothing was observed (no items). Not zero: "no activity observed". */
    data object NoEvidence : MoneyTotal
    /** One currency, [counted] items summed; [notCounted] items had no amount, an invalid amount, or another currency. */
    data class Sum(val amount: Double, val currency: String, val counted: Int, val notCounted: Int) : MoneyTotal
    /** More than one currency among the countable items: there is no combined total, only [currencies]. */
    data class NotSummable(val currencies: Set<String>, val notCounted: Int) : MoneyTotal
    /** Items exist but none can be counted (every amount missing/invalid or its currency unstated). */
    data class NothingCountable(val notCounted: Int) : MoneyTotal
}

object MioTotals {
    private fun countable(i: MoneyItem) = i.amount != null && i.amount.isFinite() && i.amount >= 0.0 && !i.currency.isNullOrBlank()

    /** Sum [items] without ever mixing currencies or inventing a zero. */
    fun sum(items: List<MoneyItem>): MoneyTotal {
        if (items.isEmpty()) return MoneyTotal.NoEvidence
        val ok = items.filter(::countable)
        val bad = items.size - ok.size
        if (ok.isEmpty()) return MoneyTotal.NothingCountable(bad)
        val currencies = ok.map { it.currency!!.uppercase() }.toSet()
        if (currencies.size > 1) return MoneyTotal.NotSummable(currencies, bad)
        return MoneyTotal.Sum(ok.sumOf { it.amount!! }, currencies.single(), ok.size, bad)
    }

    /**
     * Observed spending (money OUT) over canonical events. Alerts the gate could not count (another currency, no amount) are
     * passed as [notCounted] so that "1 payment in another currency not counted" survives; they never add to the total.
     */
    fun spending(events: List<CanonicalFinancialEvent>, notCounted: Int = 0): MoneyTotal {
        // An event with only "initiated" words has not been reported as done: it is not counted as spending yet.
        val out = events.filter { it.direction == FlowDirection.OUT && !it.pendingOnly }
        return when (val t = sum(out.map { MoneyItem(it.amount, it.currency.code) })) {
            is MoneyTotal.NoEvidence -> if (notCounted > 0) MoneyTotal.NothingCountable(notCounted) else t
            is MoneyTotal.Sum -> t.copy(notCounted = t.notCounted + notCounted)
            is MoneyTotal.NotSummable -> t.copy(notCounted = t.notCounted + notCounted)
            is MoneyTotal.NothingCountable -> t.copy(notCounted = t.notCounted + notCounted)
        }
    }
}

// ---------------------------------------------------------------- budget

/** A budget the user typed (M-B stores it; in M-A it only exists as an argument). Never created automatically. */
data class MioBudget(val amount: Double, val currency: MioCurrency)

enum class BudgetState {
    /** Within the pace of the period. */
    ON_TRACK,
    /** Spent a clearly larger share of the budget than the share of the period that has passed. */
    AHEAD_OF_SPEND,
    /** Spent 95% to 100% of the budget. */
    AT_LIMIT,
    /** Spent more than the budget. */
    OVER_BUDGET,
    /** The share of the period passed is not known, so on-track and ahead cannot be claimed. */
    UNDETERMINED,
}

sealed interface BudgetRemaining {
    /** No budget exists: "No budget set". Never 0 and never an assumed figure. */
    data object Unavailable : BudgetRemaining
    /** The budget (or the spend) is negative, zero, NaN or infinite. */
    data class Invalid(val reason: String) : BudgetRemaining
    /** Spending is in more than one currency, or in a currency other than the budget's: no remaining is computed. */
    data object MixedCurrency : BudgetRemaining
    /** No spending evidence to subtract (nothing observed, or nothing countable). */
    data object InsufficientEvidence : BudgetRemaining
    /** [remaining] may be negative (over budget). [utilisation] is used / budget, 1.0 = the whole budget. */
    data class Ok(val remaining: Double, val used: Double, val utilisation: Double, val notCounted: Int) : BudgetRemaining
}

object MioBudgets {
    /**
     * Thresholds (engineering placeholders for the arithmetic, stated here so they can be reviewed; the owner may change them):
     *  - OVER_BUDGET: utilisation > 1.0
     *  - AT_LIMIT: utilisation >= [AT_LIMIT_FROM] (0.95) and <= 1.0
     *  - AHEAD_OF_SPEND: utilisation exceeds the share of the period elapsed by more than [AHEAD_MARGIN] (0.10 = ten points)
     *  - ON_TRACK: otherwise, but only when the elapsed share is known; unknown -> UNDETERMINED
     */
    const val AT_LIMIT_FROM = 0.95
    const val AHEAD_MARGIN = 0.10

    /** remaining = budget - observed spending, with every unsafe input answered by a named result and never a number. */
    fun remaining(budget: MioBudget?, spent: MoneyTotal): BudgetRemaining {
        if (budget == null) return BudgetRemaining.Unavailable
        if (!budget.amount.isFinite() || budget.amount <= 0.0) return BudgetRemaining.Invalid("budget must be a positive number")
        return when (spent) {
            is MoneyTotal.NoEvidence, is MoneyTotal.NothingCountable -> BudgetRemaining.InsufficientEvidence
            is MoneyTotal.NotSummable -> BudgetRemaining.MixedCurrency
            is MoneyTotal.Sum -> when {
                spent.currency != budget.currency.code -> BudgetRemaining.MixedCurrency
                !spent.amount.isFinite() || spent.amount < 0.0 -> BudgetRemaining.Invalid("spending must not be negative")
                else -> BudgetRemaining.Ok(budget.amount - spent.amount, spent.amount, spent.amount / budget.amount, spent.notCounted)
            }
        }
    }

    /** [elapsed] = the share of the period that has passed, 0.0..1.0, or null when it is not known. */
    fun state(ok: BudgetRemaining.Ok, elapsed: Double?): BudgetState = when {
        ok.utilisation > 1.0 -> BudgetState.OVER_BUDGET
        ok.utilisation >= AT_LIMIT_FROM -> BudgetState.AT_LIMIT
        elapsed == null || !elapsed.isFinite() -> BudgetState.UNDETERMINED
        ok.utilisation > elapsed + AHEAD_MARGIN -> BudgetState.AHEAD_OF_SPEND
        else -> BudgetState.ON_TRACK
    }
}

// ---------------------------------------------------------------- recurring

/** One occurrence of a payment to the same counterparty (from canonical events, so a duplicated alert is one occurrence). */
data class RecurringObservation(val at: Long, val amount: Double, val currency: String)

sealed interface RecurringAssessment {
    enum class Why { SINGLE_OBSERVATION, TOO_FEW, IRREGULAR_INTERVAL, AMOUNTS_DIFFER, MIXED_CURRENCY, SAME_DAY }
    /** Not recurring (or not provably so). One observation alone is never recurring. */
    data class NotRecurring(val why: Why, val observations: Int) : RecurringAssessment
    /**
     * "Looks recurring": at least [RecurringRules.minObservations] observations at a regular interval with comparable amounts.
     * INFERRED, capped at MEDIUM. Never a commitment unless the user confirms one (M-B/M-C).
     */
    data class LooksRecurring(
        val observations: Int, val intervalDays: Double, val averageAmount: Double, val currency: String,
        val firstAt: Long, val latestAt: Long, val nextExpectedAt: Long,
        val provenance: Provenance = Provenance.INFERRED, val confidence: Confidence = Confidence.MEDIUM,
    ) : RecurringAssessment
}

/**
 * What "recurring" means, passed in explicitly (nothing is decided silently inside the helper). [OWNER_Q14] is the owner's
 * stated default: at least three observations at a reasonably regular interval. The two tolerances are engineering choices for
 * "reasonably regular" and "comparable amount", named here so they can be reviewed and changed.
 */
data class RecurringRules(
    val minObservations: Int,
    /** The intervals may differ from their median by up to this share (or [intervalSlackDays], whichever is larger). */
    val intervalTolerance: Double,
    val intervalSlackDays: Double,
    /** Every amount must be within this share of the median amount. */
    val amountTolerance: Double,
) {
    companion object {
        val OWNER_Q14 = RecurringRules(minObservations = 3, intervalTolerance = 0.25, intervalSlackDays = 3.0, amountTolerance = 0.10)
    }
}

object MioRecurring {
    private const val DAY_MS = 86_400_000.0

    fun assess(observations: List<RecurringObservation>, rules: RecurringRules = RecurringRules.OWNER_Q14): RecurringAssessment {
        val n = observations.size
        if (n <= 1) return RecurringAssessment.NotRecurring(RecurringAssessment.Why.SINGLE_OBSERVATION, n)
        if (n < rules.minObservations) return RecurringAssessment.NotRecurring(RecurringAssessment.Why.TOO_FEW, n)
        val currencies = observations.map { it.currency.uppercase() }.toSet()
        if (currencies.size > 1) return RecurringAssessment.NotRecurring(RecurringAssessment.Why.MIXED_CURRENCY, n)
        val sorted = observations.sortedBy { it.at }
        val gaps = sorted.zipWithNext { a, b -> (b.at - a.at) / DAY_MS }
        if (gaps.any { it < 1.0 }) return RecurringAssessment.NotRecurring(RecurringAssessment.Why.SAME_DAY, n)
        val medianGap = gaps.sorted().let { if (it.size % 2 == 1) it[it.size / 2] else (it[it.size / 2 - 1] + it[it.size / 2]) / 2 }
        val allowed = maxOf(medianGap * rules.intervalTolerance, rules.intervalSlackDays)
        if (gaps.any { kotlin.math.abs(it - medianGap) > allowed }) return RecurringAssessment.NotRecurring(RecurringAssessment.Why.IRREGULAR_INTERVAL, n)
        val amounts = sorted.map { it.amount }
        if (amounts.any { !it.isFinite() || it <= 0.0 }) return RecurringAssessment.NotRecurring(RecurringAssessment.Why.AMOUNTS_DIFFER, n)
        val medianAmount = amounts.sorted().let { if (it.size % 2 == 1) it[it.size / 2] else (it[it.size / 2 - 1] + it[it.size / 2]) / 2 }
        if (amounts.any { kotlin.math.abs(it - medianAmount) > medianAmount * rules.amountTolerance }) {
            return RecurringAssessment.NotRecurring(RecurringAssessment.Why.AMOUNTS_DIFFER, n)
        }
        val latest = sorted.last().at
        return RecurringAssessment.LooksRecurring(
            observations = n, intervalDays = medianGap, averageAmount = amounts.average(), currency = currencies.single(),
            firstAt = sorted.first().at, latestAt = latest, nextExpectedAt = latest + (medianGap * DAY_MS).toLong(),
        )
    }

    /**
     * Group canonical OUT events by merchant and assess each group. An event with no merchant is never grouped: a missing
     * merchant is not fabricated, so it cannot be "the same merchant".
     */
    fun byMerchant(events: List<CanonicalFinancialEvent>, rules: RecurringRules = RecurringRules.OWNER_Q14): Map<String, RecurringAssessment> =
        events.filter { it.direction == FlowDirection.OUT }
            .mapNotNull { e -> PaymentMatching.normaliseMerchant(e.counterparty)?.let { it to RecurringObservation(e.firstObservedAt, e.amount, e.currency.code) } }
            .groupBy({ it.first }, { it.second })
            .mapValues { assess(it.value, rules) }
}

// ---------------------------------------------------------------- periods and section states (Workspace foundations)

/** The period a Workspace screen reads (owner prompt s14). Resolved with an injected zone; no clock is read here. */
sealed interface MioPeriod {
    data object CurrentMonth : MioPeriod
    data object PreviousMonth : MioPeriod
    data class Custom(val startInclusive: LocalDate, val endExclusive: LocalDate) : MioPeriod

    /** [startMs, endMs) in epoch millis, or null for a custom period whose end is not after its start. */
    fun bounds(todayMs: Long, zone: ZoneId): LongRange? {
        val today = Instant.ofEpochMilli(todayMs).atZone(zone).toLocalDate()
        val (from, to) = when (this) {
            CurrentMonth -> YearMonth.from(today).let { it.atDay(1) to it.plusMonths(1).atDay(1) }
            PreviousMonth -> YearMonth.from(today).minusMonths(1).let { it.atDay(1) to it.plusMonths(1).atDay(1) }
            is Custom -> startInclusive to endExclusive
        }
        if (!to.isAfter(from)) return null
        return from.atStartOfDay(zone).toInstant().toEpochMilli()..(to.atStartOfDay(zone).toInstant().toEpochMilli() - 1)
    }

    /** The share of the period that has passed at [todayMs], 0.0..1.0, or null for an empty custom period. */
    fun elapsed(todayMs: Long, zone: ZoneId): Double? {
        val b = bounds(todayMs, zone) ?: return null
        val total = (b.last - b.first + 1).toDouble()
        return ((todayMs - b.first) / total).coerceIn(0.0, 1.0)
    }
}

/** Every Workspace section is in exactly one of these. A figure is shown only in [Ready]. */
sealed interface MioSectionState<out T> {
    /** "Understanding your financial activity…" */
    data object Loading : MioSectionState<Nothing>
    /** "No financial activity observed yet." Nothing seen: not zero. */
    data object Empty : MioSectionState<Nothing>
    /** "Not enough information to calculate this yet." */
    data class Insufficient(val why: String) : MioSectionState<Nothing>
    /** The source does not give it (no connected source exists: the words, when a screen exists, are "Balance unavailable. Riyo only sees a balance when an alert states one."). */
    data class Unavailable(val why: String) : MioSectionState<Nothing>
    /** "Couldn't load this information." */
    data object Error : MioSectionState<Nothing>
    data class Ready<T>(val value: T) : MioSectionState<T>
}

/** An account balance is never computed from partial history. In M-A it is always unavailable; observed balances are M-C. */
sealed interface BalanceState {
    data object Unavailable : BalanceState
}

/** What can be said about one account (issuer plus last 4) from the events seen. Activity only; the balance stays unavailable. */
data class MioAccountActivity(
    val issuer: String?, val last4: String?, val moneyOut: MoneyTotal, val moneyIn: MoneyTotal, val events: Int,
    val balance: BalanceState = BalanceState.Unavailable,
)

object MioAccounts {
    /** Activity per account. Events that name no account are grouped under (null, null), never attached to a guessed account. */
    fun activity(events: List<CanonicalFinancialEvent>): List<MioAccountActivity> =
        events.groupBy { it.issuer to it.accountLast4 }.map { (key, list) ->
            MioAccountActivity(
                issuer = key.first, last4 = key.second, events = list.size,
                moneyOut = MioTotals.spending(list), moneyIn = MioTotals.sum(list.filter { it.direction == FlowDirection.IN }.map { MoneyItem(it.amount, it.currency.code) }),
            )
        }
}
