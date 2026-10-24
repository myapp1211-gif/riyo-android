package com.riyo.app.domain.mio.recurring

import com.riyo.app.evidence.Provenance
import java.time.LocalDate
import kotlin.math.abs

/** An observed change of amount: the two figures and nothing about why. */
data class AmountChange(val fromMinor: Long, val toMinor: Long, val day: LocalDate)

object AmountChanges {
    /**
     * A22-19: a matched CYCLE payment whose amount differs from the previous cycle payment by more than the configured band is an
     * observation "changed from A to B". Never a cause (a price rise, a new plan): Riyo does not know it. The band is
     * [RecurringConfig.amountChangeRelative]; A21's change thresholds (and its rupee floor) are not used here.
     */
    fun detect(r: RecurringRecord, p: PaymentFact, config: RecurringConfig): AmountChange? {
        val prev = r.lastCyclePayment ?: return null
        if (prev.amountMinor <= 0) return null
        val rel = abs(p.amountMinor - prev.amountMinor).toDouble() / prev.amountMinor
        return if (rel > config.amountChangeRelative) AmountChange(prev.amountMinor, p.amountMinor, p.day) else null
    }
}

/** Pure edits of a record. The caller (stage R1) stores the result; nothing here stores. */
object RecordUpdates {
    private fun median(v: List<Long>): Long = v.sorted().let { if (it.isEmpty()) 0L else it[it.size / 2] }

    /** The kept payments after adding one: newest [RecurringConfig.paymentsKept]; the oldest rolls off. An optional age ceiling (null = none). */
    private fun keep(payments: List<RecurringPayment>, today: LocalDate, config: RecurringConfig): List<RecurringPayment> {
        val aged = config.maxPaymentAgeDays?.let { max -> payments.filter { !it.day.isBefore(today.minusDays(max.toLong())) } } ?: payments
        return aged.sortedBy { it.day }.takeLast(config.paymentsKept)
    }

    /**
     * Attach an observed payment. The same payment seen twice (same [evidenceKey]) is NOT added twice. An uncertain pair adds one
     * entry marked uncertain. The typical amount follows the median of the kept payments. If the owner has not stated the interval
     * and at least 3 OBSERVED payments support one, it is inferred (INFERRED); a CONFIRMED interval is never overwritten.
     * An AUTOPAY-typed notice is never a payment and never reaches this function.
     */
    fun attach(r: RecurringRecord, p: PaymentFact, role: PaymentRole, evidenceKey: String?, today: LocalDate, config: RecurringConfig): RecurringRecord {
        if (evidenceKey != null && r.payments.any { it.evidenceKey == evidenceKey }) return r
        val entry = RecurringPayment(p.day, p.amountMinor, role, p.uncertain, EntrySource.OBSERVED, evidenceKey)
        return rebuild(r, r.payments + entry, today, config).let { if (role == PaymentRole.CYCLE) OwnerAnswers.afterPayment(it, today) else it }
    }

    /**
     * The owner types a payment in. Labelled "you added this" (HAND_ADDED), stored with its own entry source, and it NEVER counts toward
     * the 3-observation rule. A hand-made payment is the owner's fact: it does not change a CONFIRMED interval.
     */
    fun addByHand(r: RecurringRecord, day: LocalDate, amountMinor: Long, today: LocalDate, config: RecurringConfig): RecurringRecord {
        require(amountMinor > 0) { "amount must be positive" }
        val entry = RecurringPayment(day, amountMinor, PaymentRole.CYCLE, uncertain = false, entrySource = EntrySource.HAND_ADDED, evidenceKey = null)
        return rebuild(r, r.payments + entry, today, config)
    }

    private fun rebuild(r: RecurringRecord, all: List<RecurringPayment>, today: LocalDate, config: RecurringConfig): RecurringRecord {
        val kept = keep(all, today, config)
        var out = r.copy(payments = kept, typicalAmountMinor = median(kept.map { it.amountMinor }).takeIf { it > 0 } ?: r.typicalAmountMinor, updatedDay = today)
        if (out.intervalProvenance != Provenance.CONFIRMED) {
            val observed = kept.filter { it.entrySource == EntrySource.OBSERVED && it.role == PaymentRole.CYCLE }
            when (val inf = RecurrenceInference.infer(observed.map { it.day }, observed.map { it.amountMinor }, config)) {
                is Inference.Known -> out = out.copy(interval = inf.interval, intervalProvenance = Provenance.INFERRED)
                is Inference.Unknown -> Unit            // keep what there was; never invent
            }
        }
        return out
    }

    /** The owner states the interval: CONFIRMED immediately, never overwritten by an inferred one. */
    fun confirmInterval(r: RecurringRecord, interval: RecurringInterval, today: LocalDate): RecurringRecord =
        r.copy(interval = interval, intervalProvenance = if (interval == RecurringInterval.UNKNOWN) null else Provenance.CONFIRMED, updatedDay = today)
}
