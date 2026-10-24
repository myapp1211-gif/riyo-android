package com.riyo.app.domain.mio.recurring

/*
 * A22 (owner signed R1 and R2, 2026-10-23): subscription and AutoPay records, stage R0 = pure domain code. Nothing in this package
 * stores, logs, reads a clock on its own, or imports Android: days are passed in (LocalDate from an injected zone). Mio never alerts,
 * never acts on a bank or a payment app, and never changes an AutoPay.
 */

/** What happens when the 200-entry "Not a subscription" list is full (A22 R2, owner choice: roll off the oldest). */
enum class DismissalStrategy { ROLL_OFF_OLDEST, REFUSE }

/**
 * The one place the recurring numbers live (A22-7, A22-17, A22-19; A21-20(b) wants ONE configuration object for thresholds: when
 * the A21 object exists this class is nested in it unchanged; a scan test keeps these literals out of every other file).
 * [INITIAL] holds the values the owner signed. A null value means "not set" and nothing is invented for it.
 */
data class RecurringConfig(
    /** Days after an expected day that Riyo only waits (no question, no situation). The owner's "5 days", conservative and configurable. */
    val graceDays: Int,
    /** Payments kept per record (a count, not an age). */
    val paymentsKept: Int,
    val maxRecords: Int,
    val maxDismissals: Int,
    val dismissalDays: Int,
    val dismissalStrategy: DismissalStrategy,
    /** A matched payment this far from the last one (as a share) is reported as a changed amount. */
    val amountChangeRelative: Double,
    /** At least this many OBSERVED payments before an interval is inferred. Hand-added payments never count. */
    val minObservationsToInfer: Int,
    val intervalTolerance: Double,
    val amountTolerance: Double,
    /** A payment within this share of a record's typical amount may be that record's (a price change); beyond it, it is another subscription. */
    val amountMatchBand: Double,
    /** How many days before an expected day its cycle window opens, at most. */
    val leadDaysMax: Int,
    /** At most this many "Do you still have this subscription?" questions are open on Mio Home per day (A22 R2). */
    val dailyQuestionCap: Int,
    /** The wider daily question budget (#49). NOT SET: null, no number invented. */
    val dailyQuestionBudget: Int?,
    /** Maximum age of a kept payment in days. Null = no ceiling (A22 R2: none; the hook exists, nothing uses it). */
    val maxPaymentAgeDays: Int?,
) {
    companion object {
        val INITIAL = RecurringConfig(
            graceDays = 5, paymentsKept = 6, maxRecords = 50, maxDismissals = 200, dismissalDays = 180,
            dismissalStrategy = DismissalStrategy.ROLL_OFF_OLDEST, amountChangeRelative = 0.05, minObservationsToInfer = 3,
            intervalTolerance = 0.25, amountTolerance = 0.10, amountMatchBand = 0.5, leadDaysMax = 7, dailyQuestionCap = 1, dailyQuestionBudget = null,
            maxPaymentAgeDays = null,
        )

        /** TEST VALUES ONLY (different numbers, so a test proves the engine reads the config and not a literal). */
        fun forTests() = INITIAL.copy(graceDays = 2, paymentsKept = 4, amountChangeRelative = 0.2, leadDaysMax = 3)
    }
}
