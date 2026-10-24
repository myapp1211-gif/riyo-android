package com.riyo.app.domain.mio.recurring

import com.riyo.app.domain.mio.MioCurrency
import com.riyo.app.evidence.Provenance
import com.riyo.app.evidence.SourceKind
import java.time.LocalDate

/*
 * The three kinds of data are kept apart (owner, A22-2):
 *  - EVIDENCE-DERIVED: observations, canonical events, suggestions. Computed at read time from retained rows, never stored here.
 *  - USER-OWNED: a [RecurringRecord] the owner kept, its [RecurringPayment]s, the owner's answers and AutoPay status.
 *  - DERIVED INTELLIGENCE: expected day, cycle status, situations. Computed from the two above, never stored.
 * In R0 a record is only a value passed to pure functions; nothing here is persisted.
 */

enum class RecurringInterval { WEEKLY, FORTNIGHTLY, MONTHLY, QUARTERLY, ANNUAL, UNKNOWN }

/** AutoPay status. Only the owner sets ACTIVE or INACTIVE; it is NEVER inferred from recurrence. */
enum class AutopayStatus { ACTIVE, INACTIVE, UNKNOWN }

/** The stored part of a record's lifecycle. The cycle states (upcoming, pending, not observed) are derived, see [CycleStatus]. */
enum class RecurringLifecycle { ACTIVE, USER_CONFIRMED_ACTIVE, USER_CONFIRMED_CANCELLED, UNKNOWN }

/** The owner's combined lifecycle view: the stored lifecycle plus the derived cycle state. */
enum class SubscriptionLifecycle { ACTIVE, UPCOMING, PAYMENT_PENDING, PAYMENT_NOT_OBSERVED, USER_CONFIRMED_ACTIVE, USER_CONFIRMED_CANCELLED, UNKNOWN }

enum class PaymentRole { CYCLE, EXTRA }

/** Whether Riyo saw the payment or the owner typed it in. A hand-added payment is labelled "you added this" and NEVER counts toward the 3-observation rule. */
enum class EntrySource { OBSERVED, HAND_ADDED }

/** One kept payment: a day (no time of day), an amount in paise, and nothing about its source text. */
data class RecurringPayment(
    val day: LocalDate,
    val amountMinor: Long,
    val role: PaymentRole = PaymentRole.CYCLE,
    /** The M-A gate said it MAY be the same as another payment ("may include a duplicate"). */
    val uncertain: Boolean = false,
    val entrySource: EntrySource = EntrySource.OBSERVED,
    /** One-way key of the source alert, used only to avoid adding the same payment twice. Null once its alert has expired. */
    val evidenceKey: String? = null,
)

/** The A22 field list and nothing else: no text, sender, app, account digits or references. */
data class RecurringRecord(
    val id: String,
    val displayName: String,
    val merchantKey: String,
    val inSubscriptions: Boolean,
    val autopayStatus: AutopayStatus,
    val autopayConfirmedDay: LocalDate?,
    val lastAutopayNoticeDay: LocalDate?,
    val typicalAmountMinor: Long,
    val interval: RecurringInterval,
    /** INFERRED (worked out from kept payments) or CONFIRMED (the owner said it). Null only while [interval] is UNKNOWN. */
    val intervalProvenance: Provenance?,
    val lifecycle: RecurringLifecycle,
    val lifecycleDay: LocalDate,
    /** The cycle (its expected day) for which "Do you still have this subscription?" was last asked. */
    val askedForCycleDay: LocalDate?,
    val provenance: Provenance,
    val sourceKind: SourceKind?,
    val createdDay: LocalDate,
    val updatedDay: LocalDate,
    /** Newest last. Never more than the config's cap in a stored record. */
    val payments: List<RecurringPayment>,
    /** The owner made this record by hand: it says "You added this", never "detected". */
    val youAddedThis: Boolean = false,
    val currency: MioCurrency = MioCurrency.INR,
) {
    /** Payments Riyo saw. Only these count toward inferring an interval. */
    val observedPayments: List<RecurringPayment> get() = payments.filter { it.entrySource == EntrySource.OBSERVED }
    val lastCyclePayment: RecurringPayment? get() = payments.filter { it.role == PaymentRole.CYCLE }.maxByOrNull { it.day }
}

/** The owner's three answers to "Did you cancel your <name> subscription?": "Yes, I cancelled it", "No, still subscribed", "Not sure". */
enum class OwnerAnswer { STILL_SUBSCRIBED, CANCELLED, NOT_SURE }
