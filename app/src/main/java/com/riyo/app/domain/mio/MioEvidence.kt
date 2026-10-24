package com.riyo.app.domain.mio

import com.riyo.app.evidence.Confidence
import com.riyo.app.evidence.Provenance

/*
 * MIO M-A (owner lock OWNER-MIO-V1-DECISIONS-LOCKED-1023): the in-memory evidence model. Nothing here is stored, nothing
 * has a table, nothing is logged. Decisions are computed from the notification rows Riyo already keeps (and so die with
 * them under the existing retention contract). Reuses the evidence layer's Provenance (OBSERVED / INFERRED / CONFIRMED)
 * and Confidence (LOW / MEDIUM / HIGH): an INFERRED relation is never promoted to OBSERVED.
 */

/** Money out of the user's account or purse (OUT) or into it (IN). */
enum class FlowDirection { OUT, IN }

/**
 * Where an observation sits in a payment's life. INITIATED ("payment initiated", processing, pending) comes before the money
 * moved; ALERT is a debit/credit notice; CONFIRMATION is a "payment successful" message. These are LIFECYCLE words of one
 * payment, not a second purchase.
 */
enum class EvidenceStage { INITIATED, ALERT, CONFIRMATION }

/** An observation is one notification read as a possible financial fact (the smallest unit of evidence). */
typealias Observation = FinancialCandidate

/** How the observation reached Riyo. This is the one capture layer; Mio adds no listener. */
enum class ObservationChannel { BANK_APP, PAYMENT_APP, SMS_APP, MAIL_APP, OTHER_APP }

/**
 * One observation of a possible financial fact, as read from one notification (the output of the existing parser plus the
 * source). Fields that the text does not state are null and stay null: a missing amount is never 0, a missing currency is
 * never INR by default, a missing merchant is never invented. [counterparty] is the text as the alert wrote it.
 */
data class FinancialCandidate(
    val observationId: String,
    val packageName: String,
    val channel: ObservationChannel,
    val sourceClass: MoneySourceClass,
    val observedAt: Long,
    val direction: FlowDirection?,
    val amount: Double?,
    val currency: CurrencyReading,
    val counterparty: String?,
    val accountLast4: String?,
    val issuer: String?,
    val reference: String?,
    val stage: EvidenceStage,
    /** A notification the user's phone received is an OBSERVATION. */
    val provenance: Provenance = Provenance.OBSERVED,
) {
    /** How much the observation says about itself (not about any match): identity fields present. */
    val confidence: Confidence
        get() {
            val identity = listOfNotNull(counterparty, accountLast4, issuer, reference).size
            return if (reference != null || identity >= 2) Confidence.HIGH else Confidence.MEDIUM
        }
}

/** Why an observation cannot become a counted event. Kept internally; never shown as a figure. */
enum class InsufficientReason {
    /** No amount in the text ("Payment received."). Never 0. */
    NO_AMOUNT,
    /** The direction (money out or in) is not stated. */
    NO_DIRECTION,
    /** The amount is in a currency other than INR. Kept as "not counted". */
    NON_INR_CURRENCY,
    /** An amount without a stated currency: never assumed to be rupees. */
    NO_CURRENCY,
    /** A business-style sender or an unknown sender whose wording is not strong enough to call it a bank/biller report. */
    AMBIGUOUS_SOURCE,
    /** The amount is zero or not a finite positive number. */
    INVALID_AMOUNT,
    /** A conversational message, not a bank, card, payment or biller source. */
    NOT_MONEY_EVIDENCE,
}

/**
 * The RELATIONSHIP between two observations (not an observation, not an event). MAY_BE_THE_SAME is internal: both observations
 * are kept as separate events and nothing is merged.
 */
enum class MatchKind {
    /** The same reliable transaction/reference id on both and nothing contradicts it. OBSERVED. */
    SAME_REFERENCE,
    /** One source's own lifecycle words for one payment ("initiated" then "successful", same merchant, close in time). INFERRED. */
    SAME_LIFECYCLE,
    /** Two different sources with no shared id but enough agreeing identity evidence and no conflict. INFERRED, at most MEDIUM. */
    SAME_SUPPORTED,
    /** Could be one payment but the evidence does not say so (amount/time/merchant only, a repeat from one source): do not merge. */
    MAY_BE_THE_SAME,
    /** A present value on both sides differs (or the window is exceeded): two facts. */
    DISTINCT,
}

data class ObservationRelation(val a: String, val b: String, val kind: MatchKind, val provenance: Provenance, val confidence: Confidence)

/**
 * One financial fact with every observation that supports it. The amount, direction and currency are what the
 * observations state (OBSERVED); that several observations are ONE fact is the relation (OBSERVED for a shared reference id,
 * otherwise INFERRED and capped at MEDIUM).
 */
data class CanonicalFinancialEvent(
    val id: String,
    val direction: FlowDirection,
    val amount: Double,
    val currency: MioCurrency,
    val observations: List<FinancialCandidate>,
    val relations: List<ObservationRelation>,
    /** Other events this one MAY be the same as. Both are kept and both are counted, with "may include a duplicate". */
    val uncertainWith: Set<String> = emptySet(),
) {
    val firstObservedAt: Long get() = observations.minOf { it.observedAt }
    val lastObservedAt: Long get() = observations.maxOf { it.observedAt }

    /** Merchant/counterparty as the first observation that named one wrote it; null when none did (never fabricated). */
    val counterparty: String? get() = observations.firstNotNullOfOrNull { it.counterparty }
    val accountLast4: String? get() = observations.firstNotNullOfOrNull { it.accountLast4 }
    val issuer: String? get() = observations.firstNotNullOfOrNull { it.issuer }
    val reference: String? get() = observations.firstNotNullOfOrNull { it.reference }

    /** OBSERVED unless the event rests on an inferred merge; the amount itself is always what an alert said. */
    val provenance: Provenance get() = Provenance.OBSERVED

    /** HIGH only for a single clear observation or a merge on a shared reference id; any inferred merge is capped at MEDIUM. */
    val confidence: Confidence
        get() {
            val inferredMerge = relations.any { it.provenance == Provenance.INFERRED }
            val base = observations.minOf { it.confidence }
            return if (inferredMerge || uncertainWith.isNotEmpty()) minOf(base, Confidence.MEDIUM) else base
        }

    val mayIncludeDuplicate: Boolean get() = uncertainWith.isNotEmpty()

    /** Lifecycle words seen across the observations, oldest first. */
    val lifecycle: List<EvidenceStage> get() = observations.sortedBy { it.observedAt }.map { it.stage }

    /** Only "initiated" words so far: the money may not have moved, so it is not counted as spending yet. */
    val pendingOnly: Boolean get() = observations.all { it.stage == EvidenceStage.INITIATED }
}

/** The four outcomes of the evidence decision gate. */
sealed interface EvidenceDecision {
    val observationId: String

    /** A new canonical event. */
    data class New(override val observationId: String, val event: CanonicalFinancialEvent) : EvidenceDecision

    /** The same fact as an existing event: the observation joined it, nothing new counts. */
    data class Duplicate(override val observationId: String, val ofEventId: String, val relation: ObservationRelation) : EvidenceDecision

    /** Not enough to be an event. Kept as an observation only; contributes nothing to any total. */
    data class Insufficient(override val observationId: String, val reason: InsufficientReason) : EvidenceDecision

    /** Could be the same fact as [mayBeSameAs] but the evidence does not suffice: it stays its own event, flagged. */
    data class Uncertain(
        override val observationId: String, val event: CanonicalFinancialEvent, val mayBeSameAs: String, val relation: ObservationRelation,
    ) : EvidenceDecision
}
