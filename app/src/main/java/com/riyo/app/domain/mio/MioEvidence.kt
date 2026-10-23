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

/** An ordinary debit/credit alert, or a later "payment successful" confirmation of one. */
enum class EvidenceStage { ALERT, CONFIRMATION }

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
    /** The amount is zero or not a finite positive number. */
    INVALID_AMOUNT,
    /** A conversational message, not a bank, card, payment or biller source. */
    NOT_MONEY_EVIDENCE,
}

/** How two observations relate. UNCERTAIN is an internal relation: both are kept, nothing is merged. */
enum class MatchKind {
    /** The same transaction/reference id on both. OBSERVED. */
    SAME_REFERENCE,
    /** No shared id, but enough agreeing identity evidence and no conflict. INFERRED, at most MEDIUM. */
    SAME_SUPPORTED,
    /** Amount, direction, currency and time agree, nothing else does or conflicts: do not merge. */
    UNCERTAIN,
    /** A present value on both sides differs (or the time window is exceeded): two facts. */
    DIFFERENT,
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
    data class Uncertain(override val observationId: String, val event: CanonicalFinancialEvent, val mayBeSameAs: String) : EvidenceDecision
}
