package com.riyo.app.domain.mio

import com.riyo.app.evidence.Confidence
import com.riyo.app.evidence.Provenance

/*
 * MIO (OWNER-MIO-PHASE2-PROMPT-1023, item 5): change detection between two equivalent periods, with EXPLICIT thresholds.
 *
 * Existing mechanisms inspected first: Riyo keeps its thresholds in explicit data classes passed to the engines
 * (domain/behaviour/Rollup.kt BehaviourThresholds: "every threshold in one place, adjustable"), and its comparisons use named
 * minimum-evidence constants (Experiments.MIN_BASELINE_DAYS, Baseline's "about the same" band). Those are phone-usage rules owned
 * by Fio; Mio does not import them (Fio and Mio stay separate), it follows the same pattern. No governed threshold for money
 * exists in the Freeze, the Master Plan or the decision ledger: the owner's Q14 figures (10%, Rs 500) were examples, "suggestions
 * only", and are NOT product rules. So [ChangeThresholds] has NO default values: whoever calls the engine must pass the numbers
 * the owner sets. Tests use [ChangeThresholds.forTests], clearly named.
 */

/** The numbers that decide "meaningful". No defaults on purpose. */
data class ChangeThresholds(
    /** The change must be at least this share of the earlier period (0.0..): e.g. 0.2 = 20%. */
    val minRelativeChange: Double,
    /** AND at least this many units of the currency (e.g. rupees). */
    val minAbsoluteChange: Double,
    /** Each period needs at least this many counted observations. */
    val minObservationsPerPeriod: Int,
    /** The two periods may differ in length by at most this many days to be "equivalent". */
    val lengthToleranceDays: Int,
) {
    companion object {
        /** TEST VALUES ONLY. They are not a product decision and nothing in the app uses them. */
        fun forTests() = ChangeThresholds(minRelativeChange = 0.2, minAbsoluteChange = 100.0, minObservationsPerPeriod = 2, lengthToleranceDays = 3)
    }
}

/** What one period contributed: a currency-safe total, how many observations it rests on, and how long the period was. */
data class PeriodTotal(val total: MoneyTotal, val observations: Int, val lengthDays: Int)

enum class ChangeVerdict { INSIGNIFICANT, MEANINGFUL, INSUFFICIENT_HISTORY }
enum class ChangeDirection { INCREASED, DECREASED, UNCHANGED }

sealed interface ChangeAssessment {
    val verdict: ChangeVerdict

    /** Compared. [relative] is null only when the earlier total is zero, which is never compared (that is INSUFFICIENT_HISTORY). */
    data class Compared(
        override val verdict: ChangeVerdict, val direction: ChangeDirection, val absolute: Double, val relative: Double,
        val currency: String, val provenance: Provenance = Provenance.INFERRED, val confidence: Confidence = Confidence.MEDIUM,
    ) : ChangeAssessment

    enum class Why { MISSING_PERIOD, NOT_EQUIVALENT_PERIODS, MIXED_CURRENCY, DIFFERENT_CURRENCY, TOO_FEW_OBSERVATIONS, ZERO_BASELINE, INVALID }

    data class Insufficient(val why: Why) : ChangeAssessment {
        override val verdict: ChangeVerdict get() = ChangeVerdict.INSUFFICIENT_HISTORY
    }
}

object MioChanges {
    /**
     * Compare [current] with [previous]. A change is reported only against an equivalent previous period, with enough observations
     * on both sides, in one currency, and only when it clears BOTH thresholds. Everything else is named, never a number.
     * A comparison is a derived result: INFERRED, at most MEDIUM confidence (Freeze section 9).
     */
    fun compare(previous: PeriodTotal?, current: PeriodTotal?, t: ChangeThresholds): ChangeAssessment {
        if (previous == null || current == null) return ChangeAssessment.Insufficient(ChangeAssessment.Why.MISSING_PERIOD)
        if (t.minRelativeChange < 0 || !t.minRelativeChange.isFinite() || t.minAbsoluteChange < 0 || !t.minAbsoluteChange.isFinite() || t.minObservationsPerPeriod < 1) {
            return ChangeAssessment.Insufficient(ChangeAssessment.Why.INVALID)
        }
        if (previous.lengthDays <= 0 || current.lengthDays <= 0 || kotlin.math.abs(previous.lengthDays - current.lengthDays) > t.lengthToleranceDays) {
            return ChangeAssessment.Insufficient(ChangeAssessment.Why.NOT_EQUIVALENT_PERIODS)
        }
        if (previous.total is MoneyTotal.NotSummable || current.total is MoneyTotal.NotSummable) return ChangeAssessment.Insufficient(ChangeAssessment.Why.MIXED_CURRENCY)
        val p = previous.total as? MoneyTotal.Sum ?: return ChangeAssessment.Insufficient(ChangeAssessment.Why.TOO_FEW_OBSERVATIONS)
        val c = current.total as? MoneyTotal.Sum ?: return ChangeAssessment.Insufficient(ChangeAssessment.Why.TOO_FEW_OBSERVATIONS)
        if (p.currency != c.currency) return ChangeAssessment.Insufficient(ChangeAssessment.Why.DIFFERENT_CURRENCY)
        if (previous.observations < t.minObservationsPerPeriod || current.observations < t.minObservationsPerPeriod) {
            return ChangeAssessment.Insufficient(ChangeAssessment.Why.TOO_FEW_OBSERVATIONS)
        }
        if (!p.amount.isFinite() || !c.amount.isFinite() || p.amount < 0 || c.amount < 0) return ChangeAssessment.Insufficient(ChangeAssessment.Why.INVALID)
        if (p.amount == 0.0) return ChangeAssessment.Insufficient(ChangeAssessment.Why.ZERO_BASELINE)       // no zero denominators

        val abs = c.amount - p.amount
        val rel = abs / p.amount
        val direction = when { abs > 0 -> ChangeDirection.INCREASED; abs < 0 -> ChangeDirection.DECREASED; else -> ChangeDirection.UNCHANGED }
        val meaningful = kotlin.math.abs(rel) >= t.minRelativeChange && kotlin.math.abs(abs) >= t.minAbsoluteChange
        return ChangeAssessment.Compared(if (meaningful) ChangeVerdict.MEANINGFUL else ChangeVerdict.INSIGNIFICANT, direction, abs, rel, c.currency)
    }
}
