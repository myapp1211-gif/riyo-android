package com.riyo.app.domain.mio.recurring

import com.riyo.app.domain.mio.CanonicalFinancialEvent
import com.riyo.app.domain.mio.CurrencyReading
import com.riyo.app.domain.mio.FlowDirection
import com.riyo.app.domain.mio.MoneySourceClass
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * The ONE A22 shop key (signed M5 R6 RK-1, the signed Q-I key, L1913 and L1930): letter case ignored (a locale-free lowercase) and
 * whitespace trimmed and collapsed, where whitespace is every character Kotlin's `Char.isWhitespace()` counts (the owner's MB-1
 * reading OQ-2 a, so a non-breaking space too). Nothing else is cleaned: punctuation and company suffixes are part of the key.
 * Floor 2: a key shorter than two characters is none (L1930 "P7 = floor 2 on the Q-I key"). Only a payment handle gives no key:
 * text with an "@" and three or more digits anywhere before the first "@" (RK-5 b; L1930 "handle rule 3+ digits anywhere before
 * the first @"; OQ-3 a). Other "@" text is kept in the key; a record NAME with "@" is still refused by the repository's validName.
 * Every A22 use (grouping, record exclusion, AutoPay notices, payment attachment and the "Not a subscription" codes) calls this one
 * function. Dio's own payment threads and the A21 aggregate keep the old normalised rule, unchanged (RK-1).
 */
fun merchantKeyOf(counterparty: String?): String? {
    val t = counterparty?.lowercase()?.let(QiKey::collapseWhitespace) ?: return null
    if ('@' in t && t.substringBefore('@').count { it.isDigit() } >= 3) return null
    return t.takeIf { it.length >= 2 }
}

/** The whitespace step of the Q-I key, on its own so its tests can name it. */
internal object QiKey {
    fun collapseWhitespace(s: String): String {
        val out = StringBuilder(s.length)
        var pendingSpace = false
        for (ch in s) {
            if (ch.isWhitespace()) { pendingSpace = out.isNotEmpty(); continue }
            if (pendingSpace) { out.append(' '); pendingSpace = false }
            out.append(ch)
        }
        return out.toString()
    }
}

/** An M-A canonical event as one payment day and amount in paise, or null when it cannot be one. */
data class PaymentFact(val merchantKey: String, val day: LocalDate, val amountMinor: Long, val uncertain: Boolean)

object PaymentFacts {
    /**
     * A22-16: only a settled INR payment (money out) from a bank, card, payment or biller source can be a payment fact. A chat, a
     * refund or credit, an initiated-only payment, another currency, or an event with no merchant never is.
     */
    fun of(e: CanonicalFinancialEvent, zone: ZoneId): PaymentFact? {
        if (e.direction != FlowDirection.OUT || e.pendingOnly) return null
        if (e.observations.any { it.currency is CurrencyReading.Unsupported }) return null
        if (e.observations.none { it.sourceClass.countsAsMoneyEvidence && it.sourceClass != MoneySourceClass.CONVERSATIONAL }) return null
        val key = merchantKeyOf(e.counterparty) ?: return null
        val day = java.time.Instant.ofEpochMilli(e.firstObservedAt).atZone(zone).toLocalDate()
        return PaymentFact(key, day, (e.amount * 100).roundToLong(), e.mayIncludeDuplicate)
    }
}

/** What an incoming payment does to the owner's records. */
sealed interface PaymentMatch {
    /** One record fits: the payment is its cycle payment ([role] CYCLE), or an EXTRA one in an already matched period. */
    data class Attach(val record: RecurringRecord, val role: PaymentRole, val afterCancelled: Boolean) : PaymentMatch
    /** More than one record fits equally: it attaches to none and says so; it is not asked about repeatedly. */
    data object Ambiguous : PaymentMatch
    /** No record of this merchant, or none whose cycle window and amount fit. */
    data object None : PaymentMatch
}

object PaymentToRecord {
    /**
     * A22-16. One payment is one entity: a payment attaches to AT MOST ONE record, matched by the exact Q-I key ([merchantKeyOf])
     * (a shop spelled differently in two alerts, its punctuation or company suffix included, therefore does not attach by itself:
     * the owner attaches it by hand, or the suggestion shows two lines), by a cycle window and by amount.
     * A late payment inside the open window attaches to the SAME record. A second payment in a period that is already matched is EXTRA.
     * Never creates a record, never changes an obligation.
     *
     * MB-2 (plan R5; the owner's MR-1 answers of 28 Nov 2026, "Fix the code in MB-2"):
     *  - point 1: the amount must be within the configured match band ([RecurringConfig.amountMatchBand]; draft amendment A22-MR1 (1)).
     *  - point 2 (E-5): when two or more records pass key, window and band, the payment attaches to the ONE record whose usual amount
     *    it is within the change band of ([RecurringConfig.amountChangeRelative]); two or more, or none, is [PaymentMatch.Ambiguous]
     *    (Q-4 a: never a guess between two records).
     *  - point 3 (E-6, Q-1 (c)): only the window of the cycle open on the payment's own day ([ExpectedPayment.openCycle]) attaches a
     *    CYCLE payment; the "this cycle and the next three" loop and its anchor slip are gone. Q-2 (a): the created-day rule is gone
     *    with nothing in its place, so a record with no kept cycle payment gains no payment from alerts until the owner adds one.
     *  - point 4 (E-7): EXTRA only on or after the last cycle payment AND inside the window of that payment's own cycle.
     */
    fun match(p: PaymentFact, records: List<RecurringRecord>, config: RecurringConfig): PaymentMatch {
        val fits = fitting(p, records, config)
        if (fits.isEmpty()) return PaymentMatch.None
        val r = if (fits.size == 1) fits.single() else fits.filter { withinChangeBand(it, p, config) }.singleOrNull() ?: return PaymentMatch.Ambiguous
        return PaymentMatch.Attach(r, windowRole(r, p.day, config)!!, r.lifecycle == RecurringLifecycle.USER_CONFIRMED_CANCELLED)
    }

    /**
     * W-88 (OQ-5 a): the ids of the records a payment fits equally (the [PaymentMatch.Ambiguous] case of [match]), so each of their
     * Details can say "{day}: This payment fits more than one of your subscriptions." Empty when it attaches to one or to none.
     * In memory only: nothing is stored.
     */
    fun fitsMoreThanOne(p: PaymentFact, records: List<RecurringRecord>, config: RecurringConfig): List<String> {
        val fits = fitting(p, records, config)
        if (fits.size < 2) return emptyList()
        return if (fits.count { withinChangeBand(it, p, config) } == 1) emptyList() else fits.map { it.id }
    }

    private fun fitting(p: PaymentFact, records: List<RecurringRecord>, config: RecurringConfig): List<RecurringRecord> =
        records.filter { r -> r.merchantKey == p.merchantKey && amountFits(r, p, config) && windowRole(r, p.day, config) != null }

    /** MR-1 point 2: the change band measured against the record's usual amount (the median of its kept payments). */
    private fun withinChangeBand(r: RecurringRecord, p: PaymentFact, config: RecurringConfig): Boolean {
        val typical = r.typicalAmountMinor.toDouble()
        return typical > 0 && abs(p.amountMinor - typical) <= typical * config.amountChangeRelative
    }

    /** A different amount in the same cycle is an amount change, not a different subscription: a wide band ([RecurringConfig.amountMatchBand]) but not another price tier. */
    private fun amountFits(r: RecurringRecord, p: PaymentFact, config: RecurringConfig): Boolean {
        val typical = r.typicalAmountMinor.toDouble()
        return typical > 0 && abs(p.amountMinor - typical) <= typical * config.amountMatchBand
    }

    private fun windowRole(r: RecurringRecord, day: LocalDate, config: RecurringConfig): PaymentRole? {
        // The cycle open on the payment's own day: for an alert read as it arrives, that is today; the read-time reconcile uses the same day.
        val open = ExpectedPayment.openCycle(r, day, config) ?: return null
        if (day in ExpectedPayment.window(open, r.interval, config)) return PaymentRole.CYCLE
        // Inside the window of the cycle its last payment already matched: an extra payment, it moves nothing.
        val last = r.lastCyclePayment ?: return null
        val anchor = ExpectedPayment.anchorDay(r.payments.filter { it.role == PaymentRole.CYCLE }.map { it.day }) ?: return null
        val lastCycle = ExpectedPayment.cycleDayOf(last.day, r.interval, anchor, config)
        if (!day.isBefore(last.day) && day in ExpectedPayment.window(lastCycle, r.interval, config)) return PaymentRole.EXTRA
        // Between two windows, or a record with no kept cycle payment (Q-2 a): nothing.
        return null
    }
}
