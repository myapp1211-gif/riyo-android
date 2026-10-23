package com.riyo.app.domain.mio.recurring

import java.time.LocalDate

/**
 * A22-28 (P9): the situations subscriptions and AutoPay can state. DATA ONLY: a situation never becomes a notification here (Mio
 * never alerts; Riyo Core decides attention and alerts). Each carries the evidence behind "Why am I seeing this?" and a stable reference.
 * Exactly these three kinds; with no evidence there is no situation and no placeholder line.
 */
enum class RecurringSituationKind { SUBSCRIPTION_PAYMENT_NOT_OBSERVED, SUBSCRIPTION_AMOUNT_CHANGED, AUTOPAY_PAYMENT_EXPECTED }

data class RecurringSituation(
    val kind: RecurringSituationKind,
    /** In-memory reference: "{kind}:{recordId}:{cycleDay}". Not persisted. */
    val ref: String,
    val recordId: String,
    val day: LocalDate,
    /** For AMOUNT_CHANGED: the two figures (paise). Nothing about a cause. */
    val fromMinor: Long? = null,
    val toMinor: Long? = null,
)

object RecurringSituations {
    /**
     * PAYMENT_NOT_OBSERVED only for the status PAYMENT_NOT_OBSERVED (never NOT_WATCHED, NOTICE_SEEN, pending or cancelled);
     * AUTOPAY_PAYMENT_EXPECTED only for an AutoPay the owner confirmed ACTIVE with an expected day in the next
     * [RecurringConfig.leadDaysMax] days (informational: "Expected around ..."); AMOUNT_CHANGED from [changes] (an observation).
     */
    fun compute(
        records: List<RecurringRecord>, today: LocalDate, coverage: DayCoverage?, config: RecurringConfig,
        notices: (RecurringRecord) -> List<LocalDate> = { emptyList() }, paymentsSeen: (RecurringRecord) -> List<LocalDate> = { emptyList() },
        changes: Map<String, AmountChange> = emptyMap(),
    ): List<RecurringSituation> {
        val out = ArrayList<RecurringSituation>()
        for (r in records) {
            if (r.lifecycle == RecurringLifecycle.USER_CONFIRMED_CANCELLED) continue
            val expected = ExpectedPayment.nextExpected(r)
            val status = CycleStatuses.of(r, today, coverage, config, notices(r), paymentsSeen(r))
            if (status == CycleStatus.PAYMENT_NOT_OBSERVED && expected != null) {
                out += RecurringSituation(RecurringSituationKind.SUBSCRIPTION_PAYMENT_NOT_OBSERVED, "SUBSCRIPTION_PAYMENT_NOT_OBSERVED:${r.id}:$expected", r.id, expected)
            }
            if (r.autopayStatus == AutopayStatus.ACTIVE && expected != null && status == CycleStatus.UPCOMING) {
                val days = ExpectedPayment.daysBetween(today, expected)
                if (days in 0..config.leadDaysMax.toLong()) out += RecurringSituation(RecurringSituationKind.AUTOPAY_PAYMENT_EXPECTED, "AUTOPAY_PAYMENT_EXPECTED:${r.id}:$expected", r.id, expected)
            }
            changes[r.id]?.let { c -> out += RecurringSituation(RecurringSituationKind.SUBSCRIPTION_AMOUNT_CHANGED, "SUBSCRIPTION_AMOUNT_CHANGED:${r.id}:${c.day}", r.id, c.day, c.fromMinor, c.toMinor) }
        }
        return out
    }
}

/** The content-free value Mio could hand to Riyo Core: a kind, a reference and a day. No merchant, no amount, by construction. */
data class MioAttentionSignal(val kind: RecurringSituationKind, val ref: String, val day: LocalDate)

/**
 * The Core signal is BUILT but OFF and UNWIRED (A22 R2): a Mio-side type with no connection to Core code (no import of the attention
 * pipeline). Turning it on needs an A21-3 amendment and a #48 routing change, neither of which exists. While [ENABLED] is false nothing
 * is produced for delivery, and there is no delivery function at all.
 */
object CoreSignal {
    const val ENABLED = false

    fun toSignal(s: RecurringSituation) = MioAttentionSignal(s.kind, "${s.kind}:${s.recordId}", s.day)

    /** What would be handed over. Empty while the signal is off. */
    fun outbound(situations: List<RecurringSituation>): List<MioAttentionSignal> = if (!ENABLED) emptyList() else situations.map(::toSignal)
}
