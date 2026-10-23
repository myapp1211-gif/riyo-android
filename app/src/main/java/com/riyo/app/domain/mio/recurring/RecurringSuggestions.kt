package com.riyo.app.domain.mio.recurring

import com.riyo.app.domain.mio.CanonicalFinancialEvent
import com.riyo.app.evidence.Confidence
import com.riyo.app.evidence.Provenance
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** A possible subscription seen in the retained evidence. In memory only: nothing is stored until the owner says "Keep this". */
data class SubscriptionSuggestion(
    val merchantKey: String, val name: String, val interval: RecurringInterval, val days: List<LocalDate>, val amountsMinor: List<Long>,
    val provenance: Provenance, val confidence: Confidence,
)

/** Two payments about a month apart: stated, never promoted to a suggestion and never called "not a subscription". */
data class InsufficientMerchant(val merchantKey: String, val name: String, val days: List<LocalDate>)

data class AutopaySuggestion(val merchantKey: String, val name: String, val day: LocalDate, val turnedOffWording: Boolean)

data class Suggestions(val subscriptions: List<SubscriptionSuggestion>, val insufficient: List<InsufficientMerchant>, val autopay: List<AutopaySuggestion>)

object RecurringSuggestions {
    /**
     * A22-10 to A22-12. Reads M-A canonical events (settled, OUT, INR, financial source, merchant that is not a handle).
     *  - A merchant with at least [RecurringConfig.minObservationsToInfer] payments on distinct days at a regular interval, with no
     *    record and no live dismissal, is a suggestion. Never one payment, never the amount alone, never the merchant alone.
     *  - Two payments about a month apart are "not enough history kept to tell" (monthly is NEVER assumed from two).
     *  - Same merchant in two records stays two only if the owner made them: suggestions never split or merge one.
     *  - Netflix and Amazon Prime at the same price are two merchants and two suggestions, never one.
     *  - An AUTOPAY notice (not a payment) with a usable merchant becomes an AutoPay suggestion: "detected, you confirm".
     * Sorted by recency, never by amount or likelihood.
     */
    fun compute(
        events: List<CanonicalFinancialEvent>, notices: List<AutopayNotice>, records: List<RecurringRecord>,
        isDismissed: (String) -> Boolean, config: RecurringConfig, zone: ZoneId,
    ): Suggestions {
        val recordKeys = records.map { it.merchantKey }.toSet()
        val facts = events.mapNotNull { PaymentFacts.of(it, zone) }
        val names = events.associate { (merchantKeyOf(it.counterparty) ?: "") to (it.counterparty ?: "") }
        val subs = ArrayList<SubscriptionSuggestion>(); val thin = ArrayList<InsufficientMerchant>()
        for ((key, group) in facts.groupBy { it.merchantKey }) {
            if (key in recordKeys || isDismissed(key)) continue
            val distinct = group.distinctBy { it.day }.sortedBy { it.day }
            val days = distinct.map { it.day }
            when (val inf = RecurrenceInference.infer(days, distinct.map { it.amountMinor }, config)) {
                is Inference.Known -> subs += SubscriptionSuggestion(key, names[key].orEmpty(), inf.interval, inf.days, distinct.map { it.amountMinor }, inf.provenance, inf.confidence)
                is Inference.Unknown ->
                    if (days.size == 2 && ChronoUnit.DAYS.between(days[0], days[1]) in 25L..35L) thin += InsufficientMerchant(key, names[key].orEmpty(), days)
            }
        }
        val auto = notices.filter { it.merchantKey !in recordKeys && !isDismissed(it.merchantKey) }
            .groupBy { it.merchantKey }.map { (_, v) -> v.maxByOrNull { it.day }!! }
            .map { AutopaySuggestion(it.merchantKey, it.name, it.day, it.turnedOffWording) }
        return Suggestions(
            subs.sortedByDescending { it.days.last() }, thin.sortedByDescending { it.days.last() }, auto.sortedByDescending { it.day },
        )
    }
}
