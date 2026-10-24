package com.riyo.app.domain.mio.recurring

import com.riyo.app.domain.mio.CanonicalFinancialEvent
import com.riyo.app.domain.mio.CurrencyReading
import com.riyo.app.domain.mio.FlowDirection
import com.riyo.app.domain.mio.MoneySourceClass
import com.riyo.app.domain.mio.PaymentMatching
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToLong

/** The merchant key of a record: the M-A normalised merchant (a UPI handle with digits has none). */
fun merchantKeyOf(counterparty: String?): String? = PaymentMatching.normaliseMerchant(counterparty)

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
     * A22-16. One payment is one entity: a payment attaches to AT MOST ONE record, matched by the exact normalised merchant key
     * (an unlisted merchant spelled differently in two alerts therefore does not attach by itself: the owner attaches it by hand,
     * or the suggestion shows two lines; the shipped tidy-name list of A21 M-B widens this), by a cycle window and by amount.
     * A late payment inside the open window attaches to the SAME record. A second payment in a period that is already matched is EXTRA.
     * Never creates a record, never changes an obligation.
     */
    fun match(p: PaymentFact, records: List<RecurringRecord>, config: RecurringConfig): PaymentMatch {
        val fits = records.filter { r -> r.merchantKey == p.merchantKey && amountFits(r, p, config) && windowRole(r, p.day, config) != null }
        if (fits.isEmpty()) return PaymentMatch.None
        if (fits.size > 1) return PaymentMatch.Ambiguous
        val r = fits.single()
        return PaymentMatch.Attach(r, windowRole(r, p.day, config)!!, r.lifecycle == RecurringLifecycle.USER_CONFIRMED_CANCELLED)
    }

    /** A different amount in the same cycle is an amount change, not a different subscription: a wide band ([RecurringConfig.amountMatchBand]) but not another price tier. */
    private fun amountFits(r: RecurringRecord, p: PaymentFact, config: RecurringConfig): Boolean {
        val typical = r.typicalAmountMinor.toDouble()
        return typical > 0 && abs(p.amountMinor - typical) <= typical * config.amountMatchBand
    }

    private fun windowRole(r: RecurringRecord, day: LocalDate, config: RecurringConfig): PaymentRole? {
        val last = r.lastCyclePayment
        val expected = ExpectedPayment.nextExpected(r)
        if (expected != null) {
            // This cycle and, if it was skipped, the next three: a payment after a silent cycle still belongs to the same record.
            for (k in 0L..3L) {
                if (day in ExpectedPayment.window(advanceFrom(expected, r.interval, k), r.interval, config)) return PaymentRole.CYCLE
            }
        }
        // Inside the period that its last payment already matched: an extra payment, it moves nothing.
        if (last != null && !day.isBefore(last.day) && expected != null && day.isBefore(ExpectedPayment.window(expected, r.interval, config).start)) return PaymentRole.EXTRA
        // A record with no kept cycle payment yet: nothing to be late against; a payment around its created day is the first.
        if (last == null && !day.isBefore(r.createdDay.minusDays(config.leadDaysMax.toLong()))) return PaymentRole.CYCLE
        return null
    }

    private fun advanceFrom(expected: LocalDate, interval: RecurringInterval, steps: Long): LocalDate =
        (1..steps).fold(expected) { d, _ -> ExpectedPayment.after(d, interval, expected.dayOfMonth) ?: d }
}
