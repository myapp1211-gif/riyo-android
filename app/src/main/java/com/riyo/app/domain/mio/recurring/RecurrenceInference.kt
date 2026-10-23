package com.riyo.app.domain.mio.recurring

import com.riyo.app.evidence.Confidence
import com.riyo.app.evidence.Provenance
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * A22-14: the interval of a payment series, worked out from DATES ONLY, never assumed. At least [RecurringConfig.minObservationsToInfer]
 * days; two payments about 30 days apart are UNKNOWN, never monthly. Amounts do not decide the interval (a changed price is not a
 * different rhythm) but they lower confidence. Insufficient evidence is a named result, never a guess.
 */
sealed interface Inference {
    data class Known(
        val interval: RecurringInterval, val days: List<LocalDate>, val provenance: Provenance, val confidence: Confidence,
    ) : Inference

    enum class Why { TOO_FEW, SAME_DAY, IRREGULAR }
    data class Unknown(val why: Why, val observations: Int) : Inference
}

object RecurrenceInference {
    /** Day tolerances beyond the weekly and fortnightly ratio (engineering choices, stated here; the owner may change them). */
    private const val MONTHLY_DAYS = 3L
    private const val QUARTERLY_DAYS = 5L
    private const val ANNUAL_DAYS = 7L

    fun infer(days: List<LocalDate>, amountsMinor: List<Long> = emptyList(), config: RecurringConfig): Inference {
        val sorted = days.sorted()
        val n = sorted.size
        if (n < config.minObservationsToInfer) return Inference.Unknown(Inference.Why.TOO_FEW, n)
        val pairs = sorted.zipWithNext()
        if (pairs.any { (a, b) -> ChronoUnit.DAYS.between(a, b) < 1 }) return Inference.Unknown(Inference.Why.SAME_DAY, n)

        fun every(f: (LocalDate, LocalDate) -> Boolean) = pairs.all { (a, b) -> f(a, b) }
        fun near(a: LocalDate, b: LocalDate, days: Long) = abs(ChronoUnit.DAYS.between(a, b)) <= days
        val weekly = 7.0; val fortnight = 14.0
        val kind = when {
            every { a, b -> abs(ChronoUnit.DAYS.between(a, b) - weekly) <= weekly * config.intervalTolerance } -> RecurringInterval.WEEKLY
            every { a, b -> abs(ChronoUnit.DAYS.between(a, b) - fortnight) <= fortnight * config.intervalTolerance } -> RecurringInterval.FORTNIGHTLY
            every { a, b -> near(a.plusMonths(1), b, MONTHLY_DAYS) } -> RecurringInterval.MONTHLY
            every { a, b -> near(a.plusMonths(3), b, QUARTERLY_DAYS) } -> RecurringInterval.QUARTERLY
            every { a, b -> near(a.plusYears(1), b, ANNUAL_DAYS) } -> RecurringInterval.ANNUAL
            else -> return Inference.Unknown(Inference.Why.IRREGULAR, n)
        }
        // A comparison over dates is INFERRED and never above MEDIUM (Freeze section 9); amounts that move lower it.
        val steady = amountsMinor.size < 2 || run {
            val sortedAmounts = amountsMinor.sorted()
            val median = sortedAmounts[sortedAmounts.size / 2].toDouble()
            median > 0 && amountsMinor.all { abs(it - median) <= median * config.amountTolerance }
        }
        return Inference.Known(kind, sorted, Provenance.INFERRED, if (steady) Confidence.MEDIUM else Confidence.LOW)
    }
}
