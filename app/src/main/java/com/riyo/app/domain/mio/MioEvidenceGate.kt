package com.riyo.app.domain.mio

import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.engine.FinancialParser
import com.riyo.app.domain.engine.Obligations
import com.riyo.app.domain.engine.RuleBasedClassifier
import com.riyo.app.domain.engine.TextSignals
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.ExtractedEvent
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.evidence.Confidence
import com.riyo.app.evidence.Provenance

/**
 * MIO M-A (owner lock OWNER-MIO-V1-DECISIONS-LOCKED-1023): the EVIDENCE DECISION GATE, the one ingestion boundary between what
 * Dio already captured and a canonical financial event.
 *
 *   existing capture (the one listener) -> Dio's parser output (the notification row) -> [FinancialCandidates] (candidate)
 *     -> [MioEvidenceGate.validate] (evidence validation) -> [PaymentMatching] (payment matching)
 *     -> [MioEvidenceGate.decide] (deduplication) -> [CanonicalFinancialEvent] with every observation kept.
 *
 * Outcomes: NEW, DUPLICATE, INSUFFICIENT, UNCERTAIN. Pure and deterministic: no clock, no storage, no logging, no new
 * listener, no table. Computed at read time from the rows Riyo already keeps, so every decision dies with its source row under
 * the existing retention contract. Mio never alerts and never ranks (attention stays with Riyo Core).
 */
object MioEvidenceGate {
    /** Evidence validation. Null = the candidate can become an event. A missing amount is never 0, a missing currency is never invented. */
    fun validate(c: FinancialCandidate): InsufficientReason? {
        if (c.sourceClass == MoneySourceClass.AMBIGUOUS) return InsufficientReason.AMBIGUOUS_SOURCE
        if (!c.sourceClass.countsAsMoneyEvidence) return InsufficientReason.NOT_MONEY_EVIDENCE
        if (c.currency is CurrencyReading.Unsupported) return InsufficientReason.NON_INR_CURRENCY
        val amount = c.amount ?: return InsufficientReason.NO_AMOUNT
        if (!amount.isFinite() || amount <= 0.0) return InsufficientReason.INVALID_AMOUNT
        if (c.currency != CurrencyReading.Inr) return InsufficientReason.NO_CURRENCY
        if (c.direction == null) return InsufficientReason.NO_DIRECTION
        return null
    }

    private fun newEvent(c: FinancialCandidate, uncertainWith: Set<String> = emptySet()) = CanonicalFinancialEvent(
        id = c.observationId, direction = c.direction!!, amount = c.amount!!, currency = MioCurrency.INR,
        observations = listOf(c), relations = emptyList(), uncertainWith = uncertainWith,
    )

    private class Best(val event: CanonicalFinancialEvent, val through: FinancialCandidate?, val kind: MatchKind, val gapMs: Long)

    /** Decide one candidate against the events known so far. Pure: [known] is never changed. */
    fun decide(c: FinancialCandidate, known: List<CanonicalFinancialEvent>): EvidenceDecision {
        validate(c)?.let { return EvidenceDecision.Insufficient(c.observationId, it) }

        val same = ArrayList<Best>()
        val maybe = ArrayList<Best>()
        for (e in known) {
            val r = PaymentMatching.eventRelation(e.observations, c)
            val gap = r.through?.let { kotlin.math.abs(it.observedAt - c.observedAt) } ?: Long.MAX_VALUE
            when (r.kind) {
                MatchKind.DISTINCT -> Unit                                           // any conflict keeps them apart
                MatchKind.MAY_BE_THE_SAME -> maybe += Best(e, r.through, r.kind, gap)
                else -> same += Best(e, r.through, r.kind, gap)
            }
        }
        // Exactly one event is the same fact: join it as one more observation of it.
        if (same.size == 1) {
            val b = same.single()
            val observed = b.kind == MatchKind.SAME_REFERENCE
            return EvidenceDecision.Duplicate(
                c.observationId, b.event.id,
                ObservationRelation(
                    b.through!!.observationId, c.observationId, b.kind,
                    if (observed) Provenance.OBSERVED else Provenance.INFERRED, if (observed) Confidence.HIGH else Confidence.MEDIUM,
                ),
            )
        }
        // Two events both look like the same fact, or the evidence stops short of saying so: nothing is merged. Both stay,
        // linked internally as MAY_BE_THE_SAME.
        val unsure = (same + maybe).sortedBy { it.gapMs }
        if (unsure.isNotEmpty()) {
            val first = unsure.first()
            val rel = ObservationRelation(first.through?.observationId ?: first.event.id, c.observationId, MatchKind.MAY_BE_THE_SAME, Provenance.INFERRED, Confidence.LOW)
            return EvidenceDecision.Uncertain(c.observationId, newEvent(c, unsure.map { it.event.id }.toSet()), first.event.id, rel)
        }
        return EvidenceDecision.New(c.observationId, newEvent(c))
    }

    /** Everything the gate decided over a set of candidates. */
    data class Resolution(
        val events: List<CanonicalFinancialEvent>,
        val decisions: List<EvidenceDecision>,
    ) {
        /** Every relationship the gate recorded between two observations: joins, and the "may be the same" links it refused to merge. */
        val relationships: List<ObservationRelation>
            get() = decisions.mapNotNull { (it as? EvidenceDecision.Duplicate)?.relation ?: (it as? EvidenceDecision.Uncertain)?.relation }
        val insufficient: List<EvidenceDecision.Insufficient> get() = decisions.filterIsInstance<EvidenceDecision.Insufficient>()
        /** Observations that were seen but cannot be counted (any reason), e.g. an alert in another currency. */
        val notCounted: Int get() = insufficient.size
    }

    /** Fold candidates, oldest first (ties by id), into canonical events. Deterministic. */
    fun resolve(candidates: List<FinancialCandidate>): Resolution {
        val events = LinkedHashMap<String, CanonicalFinancialEvent>()
        val decisions = ArrayList<EvidenceDecision>()
        for (c in candidates.sortedWith(compareBy<FinancialCandidate> { it.observedAt }.thenBy { it.observationId })) {
            val d = decide(c, events.values.toList())
            decisions += d
            when (d) {
                is EvidenceDecision.Insufficient -> Unit
                is EvidenceDecision.New -> events[d.event.id] = d.event
                is EvidenceDecision.Duplicate -> events.getValue(d.ofEventId).let {
                    events[it.id] = it.copy(observations = it.observations + c, relations = it.relations + d.relation)
                }
                is EvidenceDecision.Uncertain -> {
                    events[d.event.id] = d.event
                    d.event.uncertainWith.forEach { other ->
                        events[other]?.let { events[other] = it.copy(uncertainWith = it.uncertainWith + d.event.id) }
                    }
                }
            }
        }
        return Resolution(events.values.toList(), decisions)
    }

    /**
     * Candidates from retained rows, then the decision. Mio's own entry to the gate. Signed M3 DM-3: a row from a chat app, a group
     * conversation or a personal (non-SMS, non-mail) app is set aside on its app and conversation flag alone, BEFORE any of its words
     * is read ([MoneySources.isConversationBeforeWords]), so it never reaches [FinancialCandidates.from] on Mio's path. That shared
     * function, which Dio's own payment threads also call, is unchanged.
     *
     * N-2 (the owner's Route B Q8 answer "remove 2, name 2"; Mio MB-2 E-10; signed M3 section 1 "a use you may name later"): two
     * reads of an alert's words on this path are named, not removed, and no code line of [FinancialCandidates.from] or
     * [MoneySources.classify] changes (both also serve Dio):
     *  (1) skipping a content-hidden placeholder ([FinancialCandidates.from]: `if (s.contentHidden || ...) return null`), only so that
     *      a hidden notification is never read as a payment;
     *  (2) telling whether an unknown app is a biller ([MoneySources.classify]: `FinancialSemantics.isStrong(e.title, e.text) && ...`),
     *      only to classify the source of a money alert.
     * The owner names both by the N-2 line drafted as DL-A in the MB-2 plan, which is in the owner's batch (not yet typed).
     */
    fun resolveRows(rows: List<RiyoNotification>): Resolution =
        resolve(rows.filterNot { MoneySources.isConversationBeforeWords(it.packageName, it.isGroupConversation) }.mapNotNull { FinancialCandidates.from(it) })
}

/**
 * The ingestion check the one event extractor applies to the parser's output: money events come only from a bank, card,
 * payment or biller source, never from a conversation ("I received Rs 500 from Ravi."). Security events (suspicious activity,
 * one-time codes) are not money evidence and are unaffected.
 */
object MioIngestion {
    private val MONEY_TYPES = setOf(
        EventType.DEBIT, EventType.CREDIT, EventType.REFUND, EventType.UPI_REQUEST, EventType.BILL_DUE, EventType.CARD_DUE,
        EventType.EMI_DUE, EventType.AUTOPAY, EventType.PAYMENT_FAILED, EventType.STATEMENT,
    )

    fun sourceOf(raw: RawNotification) = SourceEvidence(raw.packageName, raw.title, raw.sender, raw.isGroupConversation, raw.androidCategory, raw.text)

    fun admits(event: ExtractedEvent, raw: RawNotification): Boolean =
        event.type !in MONEY_TYPES || MoneySources.classify(sourceOf(raw)).countsAsMoneyEvidence
}

/** Words of a later "payment successful" message, which confirms an alert but is not itself a debit/credit alert. */
object PaymentConfirmation {
    private val opts = setOf(RegexOption.IGNORE_CASE)
    private val PAY = Regex("""\b(payment|transaction|txn|transfer|paid)\b""", opts)
    private val SUCCESS = Regex("""\b(successful|successfully|success|completed)\b""", opts)
    private val NEGATIVE = Regex("""\b(failed|declined|unsuccessful|pending|processing|refund(?:ed)?|reversed|reversal|will be|due)\b""", opts)
    /** The debit/credit alert verbs: a text that has one is an ALERT, whatever else it says. */
    private val ALERT_VERBS = Regex("""\b(debited|credited|spent|withdrawn|deducted|received|deposited)\b""", opts)
    private val IN_WORDS = Regex("""\b(received|credited|deposited)\b""", opts)
    private val OUT_WORDS = Regex("""\b(paid|sent|payment (of|to)|you paid|transfer(red)? (of|to))\b""", opts)

    private val INITIATED = Regex("""\b(initiated|processing|pending|in process|being processed|awaiting)\b""", opts)
    private val FAILED = Regex("""\b(failed|declined|unsuccessful|reversed|cancel(?:l)?ed)\b""", opts)

    /** "Payment initiated" / processing / pending: the payment has started and is not yet reported as done. */
    fun isInitiated(all: String): Boolean =
        PAY.containsMatchIn(all) && INITIATED.containsMatchIn(all) && !SUCCESS.containsMatchIn(all) && !FAILED.containsMatchIn(all) && !ALERT_VERBS.containsMatchIn(all)

    /** The direction an "initiated" message states (a payment to someone), or null when it does not say. */
    fun initiatedDirection(all: String): FlowDirection? = when {
        !isInitiated(all) -> null
        IN_WORDS.containsMatchIn(all) -> FlowDirection.IN
        OUT_WORDS.containsMatchIn(all) || Regex("""\b(to|towards)\s+\S""", opts).containsMatchIn(all) -> FlowDirection.OUT
        else -> null
    }

    /** True only for a success message with no debit/credit verb ("Payment of Rs 2,500 to Amazon successful."). */
    fun isConfirmation(all: String): Boolean =
        PAY.containsMatchIn(all) && SUCCESS.containsMatchIn(all) && !NEGATIVE.containsMatchIn(all) && !ALERT_VERBS.containsMatchIn(all)

    /** The direction a confirmation states, or null when it does not say (then it is not usable evidence). */
    fun direction(all: String): FlowDirection? = when {
        !isConfirmation(all) -> null
        IN_WORDS.containsMatchIn(all) -> FlowDirection.IN
        OUT_WORDS.containsMatchIn(all) -> FlowDirection.OUT
        else -> null
    }
}

/** Reads a retained notification (the existing parser's output plus the source) as a [FinancialCandidate]. */
object FinancialCandidates {
    private val CONFIRM_TAIL = Regex("""\s+(successful(ly)?|success|completed|done|confirmed|initiated|pending|processing)[ .,;:]*$""", RegexOption.IGNORE_CASE)
    private val TOKEN = Regex("""[A-Za-z0-9]+""")
    private val PAYMENT_TYPES = setOf(EventType.DEBIT, EventType.CREDIT, EventType.REFUND)

    private val SENDER_CODE_ISSUER = mapOf(
        "icicib" to "icici", "icicit" to "icici", "hdfcbk" to "hdfc", "hdfcbn" to "hdfc", "sbiinb" to "sbi", "sbibnk" to "sbi",
        "sbicrd" to "sbi", "atmsbi" to "sbi", "cbssbi" to "sbi", "axisbk" to "axis", "axisbn" to "axis", "kotakb" to "kotak",
        "kotakm" to "kotak", "idfcfb" to "idfc", "yesbnk" to "yes bank", "pnbsms" to "pnb", "canbnk" to "canara",
        "boiind" to "bank of india", "unionb" to "union bank", "rblbnk" to "rbl", "citibk" to "citi", "hsbcin" to "hsbc",
        "amexin" to "amex", "bobtxn" to "bank of baroda", "barodab" to "bank of baroda",
    )

    private fun issuer(all: String, title: String, pkg: String): String? {
        Obligations.issuerOf(all)?.let { return it }
        TOKEN.findAll(title).map { it.value.lowercase() }.firstNotNullOfOrNull { SENDER_CODE_ISSUER[it] }?.let { return it }
        return when {
            pkg.startsWith("com.sbi") -> "sbi"
            pkg.contains("hdfc") -> "hdfc"
            pkg.contains("icici") -> "icici"
            pkg.startsWith("com.axis") -> "axis"
            else -> null
        }
    }

    /** What one notification says about WHICH payment it is: merchant, account last-4, reference id (each null when it does not say). */
    class PaymentFacts(val merchant: String?, val last4: String?, val reference: String?)

    fun factsOf(n: RiyoNotification): PaymentFacts {
        val all = "${n.title}\n${n.text}"
        val merchant = (n.event?.counterparty ?: FinancialParser.counterpartyOf(all, outgoing = true))
            ?.replace(CONFIRM_TAIL, "")?.trim()?.trimEnd('.', ',', ';', ':')?.takeIf { it.isNotEmpty() }
        return PaymentFacts(merchant, Obligations.digitsOf(all), EventThreads.referenceOf(all))
    }

    private fun channel(pkg: String, cls: MoneySourceClass): ObservationChannel = when {
        pkg in RuleBasedClassifier.EMAIL_PACKAGES -> ObservationChannel.MAIL_APP
        pkg in RuleBasedClassifier.CONTEXTUAL_PACKAGES || pkg in RuleBasedClassifier.TEST_PACKAGES -> ObservationChannel.SMS_APP
        cls == MoneySourceClass.BANK_CARD -> ObservationChannel.BANK_APP
        cls == MoneySourceClass.FINANCIAL_SYSTEM -> ObservationChannel.PAYMENT_APP
        else -> ObservationChannel.OTHER_APP
    }

    /**
     * Null when the notification says nothing about a payment at all (most notifications). Otherwise a candidate, even an
     * insufficient one: "Payment received." from a bank is a candidate with no amount, kept so the gate can say INSUFFICIENT.
     * [androidCategory] is only known at capture time; from a retained row it is null (the other source evidence still applies).
     */
    fun from(n: RiyoNotification, androidCategory: String? = null): FinancialCandidate? {
        val all = "${n.title}\n${n.text}"
        val s = TextSignals.extract(n.title, n.text)
        if (s.contentHidden || s.isOtp || s.isPromotional) return null
        val e = n.event
        if (e != null && e.type !in PAYMENT_TYPES) return null

        val source = MoneySources.classify(SourceEvidence(n.packageName, n.title, n.sender, n.isGroupConversation, androidCategory, n.text))
        val foreign = CurrencyDetector.foreign(all)
        val confirmation = PaymentConfirmation.isConfirmation(all)
        val initiated = !confirmation && PaymentConfirmation.isInitiated(all)

        val direction = when (e?.type) {
            EventType.DEBIT -> FlowDirection.OUT
            EventType.CREDIT, EventType.REFUND -> FlowDirection.IN
            else -> PaymentConfirmation.direction(all) ?: PaymentConfirmation.initiatedDirection(all) ?: when {
                s.isDebit && !s.isCredit -> FlowDirection.OUT
                s.isCredit && !s.isDebit -> FlowDirection.IN
                else -> null
            }
        }
        val talksMoney = s.mentionsMoney || foreign != null
        val saysPayment = e != null || confirmation || initiated || s.isDebit || s.isCredit
        // A text with no payment language is not a candidate; neither is a payment word in a conversation that names no money.
        if (!saysPayment || (!talksMoney && !source.countsAsMoneyEvidence)) return null

        val inr = e?.amount ?: s.amountValue
        val currency: CurrencyReading = when {
            inr != null -> CurrencyReading.Inr
            foreign != null -> foreign
            else -> CurrencyReading.NotStated
        }
        val amount = inr ?: foreign?.amount
        val counterparty = (e?.counterparty ?: FinancialParser.counterpartyOf(all, outgoing = direction != FlowDirection.IN))
            ?.replace(CONFIRM_TAIL, "")?.trim()?.trimEnd('.', ',', ';', ':')?.takeIf { it.isNotEmpty() }

        return FinancialCandidate(
            observationId = n.id.toString(), packageName = n.packageName, channel = channel(n.packageName, source), sourceClass = source,
            observedAt = n.postedAt, direction = direction, amount = amount, currency = currency, counterparty = counterparty,
            accountLast4 = Obligations.digitsOf(all), issuer = issuer(all, n.title, n.packageName),
            reference = EventThreads.referenceOf(all),
            stage = when { confirmation -> EvidenceStage.CONFIRMATION; initiated -> EvidenceStage.INITIATED; else -> EvidenceStage.ALERT },
        )
    }
}
