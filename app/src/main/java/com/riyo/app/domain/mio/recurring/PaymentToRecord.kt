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
