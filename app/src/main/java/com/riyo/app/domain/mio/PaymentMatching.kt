package com.riyo.app.domain.mio

/**
 * MIO (owner Q2 A and OWNER-MIO-PHASE2-PROMPT-1023): when are two OBSERVATIONS one payment. One rule for Dio's Event Threads and
 * for Mio's canonical events. **Amount, direction and time alone never establish the same payment.**
 *
 * Three things are kept apart: an OBSERVATION (one notification read as a possible fact, [FinancialCandidate]), a CANONICAL
 * FINANCIAL EVENT (the fact, with every observation that supports it) and the RELATIONSHIP between two observations
 * ([MatchKind]: SAME_REFERENCE, SAME_LIFECYCLE, SAME_SUPPORTED, MAY_BE_THE_SAME, DISTINCT). A relationship that is not proven
 * stays MAY_BE_THE_SAME: both observations are kept and nothing is merged silently.
 *
 * A missing field is neutral; only a PRESENT value that differs is a conflict. Order of the rules:
 *  1. Not comparable (no amount/direction, not INR) or amount, direction, currency differ, or more than [WINDOW_MS] apart: DISTINCT.
 *  2. Conflicts on present values: account last-4, issuer, merchant (normalised compare, original text kept): DISTINCT.
 *     (Case C: Amazon and Flipkart are always two. Case E: a shared reference id does not survive a conflicting account.)
 *  3. The same reference id on both: SAME_REFERENCE (Case E). A different reference id: DISTINCT.
 *  4. SAME SOURCE (the same app):
 *     - different lifecycle stages (INITIATED / ALERT / CONFIRMATION), the same merchant, within [LIFECYCLE_MS]: SAME_LIFECYCLE
 *       (Case A: "Payment initiated 2,500" then "Payment successful 2,500"). With no merchant the lifecycle needs the same
 *       account last-4 instead; with neither it is MAY_BE_THE_SAME.
 *     - the same stage again: within [TIGHT_MS] it is MAY_BE_THE_SAME (Case D: same merchant, same amount, close, no reliable
 *       reference); later it is DISTINCT (Case B: two purchases). A repeat is never merged without a reference id.
 *  5. DIFFERENT SOURCES, no shared id, no conflict: identity agreements are the same last-4, the same merchant, the same issuer.
 *     SAME_SUPPORTED when last-4 AND merchant agree, or one of them agrees AND (the issuer agrees OR within [TIGHT_MS]).
 *     The issuer alone is never enough, and time alone is never enough. Otherwise MAY_BE_THE_SAME.
 *
 * At event level ([eventRelation]) a lifecycle or supported join is refused when the event already holds an observation of the
 * same source and the same stage: a source's second "alert" is a second payment or a repeat, not another lifecycle step.
 */
object PaymentMatching {
    const val WINDOW_MS: Long = 30 * 60_000L
    const val TIGHT_MS: Long = 5 * 60_000L
    /** How long a payment may take between its own lifecycle words ("initiated" to "successful"). */
    const val LIFECYCLE_MS: Long = 10 * 60_000L

    private val SUFFIX_WORDS = Regex("""\b(pvt|private|ltd|limited|llp|india|inc|payments?|upi|online|stores?|retail|services?)\b""")

    /** A raw UPI handle with digits ("q123456@ybl") names no merchant: it neither agrees nor conflicts. */
    private fun opaqueHandle(raw: String): Boolean = '@' in raw && raw.substringBefore('@').count { it.isDigit() } >= 3

    /** Merchant text compared as people read it: case, spacing, punctuation, legal suffixes and a UPI handle's domain ignored. */
    fun normaliseMerchant(raw: String?): String? {
        val t = raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && !opaqueHandle(it) } ?: return null
        val base = t.substringBefore('@').replace(SUFFIX_WORDS, " ").filter { it.isLetterOrDigit() }
        return base.takeIf { it.length >= 2 }
    }

    /** The same merchant: equal after normalising, or one is the other's leading part ("amazon" / "amazon pay"), at least 4 letters. */
    fun sameMerchant(a: String, b: String): Boolean {
        if (a == b) return true
        val (s, l) = if (a.length <= b.length) a to b else b to a
        return s.length >= 4 && l.startsWith(s)
    }

    fun relate(a: FinancialCandidate, b: FinancialCandidate): MatchKind {
        val amountA = a.amount
        val amountB = b.amount
        // 1. Not comparable, or the basic facts differ.
        if (amountA == null || amountB == null || a.direction == null || b.direction == null) return MatchKind.DISTINCT
        if (a.currency != CurrencyReading.Inr || b.currency != CurrencyReading.Inr) return MatchKind.DISTINCT
        if (a.direction != b.direction || kotlin.math.abs(amountA - amountB) > 0.005) return MatchKind.DISTINCT
        val dt = kotlin.math.abs(a.observedAt - b.observedAt)
        if (dt > WINDOW_MS) return MatchKind.DISTINCT

        // 2. Conflicts on present values.
        if (a.accountLast4 != null && b.accountLast4 != null && a.accountLast4 != b.accountLast4) return MatchKind.DISTINCT
        if (a.issuer != null && b.issuer != null && a.issuer != b.issuer) return MatchKind.DISTINCT
        val ma = normaliseMerchant(a.counterparty)
        val mb = normaliseMerchant(b.counterparty)
        val merchantKnown = ma != null && mb != null
        val merchantEq = merchantKnown && sameMerchant(ma!!, mb!!)
        if (merchantKnown && !merchantEq) return MatchKind.DISTINCT

        // 3. Reference ids.
        if (a.reference != null && b.reference != null) return if (a.reference == b.reference) MatchKind.SAME_REFERENCE else MatchKind.DISTINCT

        val last4Eq = a.accountLast4 != null && a.accountLast4 == b.accountLast4
        val issuerEq = a.issuer != null && a.issuer == b.issuer
        val identity = (if (last4Eq) 1 else 0) + (if (merchantEq) 1 else 0)
        val tight = dt <= TIGHT_MS

        // 4. One source.
        if (a.packageName == b.packageName) {
            if (a.stage != b.stage) {
                val sameFact = merchantEq || (!merchantKnown && last4Eq)
                return if (sameFact && dt <= LIFECYCLE_MS) MatchKind.SAME_LIFECYCLE else MatchKind.MAY_BE_THE_SAME
            }
            return if (tight) MatchKind.MAY_BE_THE_SAME else MatchKind.DISTINCT
        }
        // 5. Different sources.
        return when {
            identity >= 2 -> MatchKind.SAME_SUPPORTED
            identity == 1 && (issuerEq || tight) -> MatchKind.SAME_SUPPORTED
            else -> MatchKind.MAY_BE_THE_SAME
        }
    }

    /** How a new observation relates to an event that already holds [existing] observations, with the observation it relates through. */
    class EventRelation(val kind: MatchKind, val through: FinancialCandidate?)

    /**
     * The relationship of [c] to the whole event. Any conflict with one observation keeps them apart. A join needs the best pairwise
     * relationship to be SAME_*; and it is refused (MAY_BE_THE_SAME) when the event already holds the same source's same stage,
     * unless a reference id says it is the same.
     */
    fun eventRelation(existing: List<FinancialCandidate>, c: FinancialCandidate): EventRelation {
        val rel = existing.map { it to relate(it, c) }
        if (rel.any { it.second == MatchKind.DISTINCT }) return EventRelation(MatchKind.DISTINCT, null)
        rel.firstOrNull { it.second == MatchKind.SAME_REFERENCE }?.let { return EventRelation(MatchKind.SAME_REFERENCE, it.first) }
        val same = rel.firstOrNull { it.second == MatchKind.SAME_LIFECYCLE } ?: rel.firstOrNull { it.second == MatchKind.SAME_SUPPORTED }
        if (same != null) {
            val repeat = existing.firstOrNull { it.packageName == c.packageName && it.stage == c.stage }
            return if (repeat != null) EventRelation(MatchKind.MAY_BE_THE_SAME, repeat) else EventRelation(same.second, same.first)
        }
        return EventRelation(MatchKind.MAY_BE_THE_SAME, rel.firstOrNull()?.first)
    }

    /** A PRESENT value on both sides that differs: another merchant, another account, another reference id. */
    fun conflict(a: FinancialCandidates.PaymentFacts, b: FinancialCandidates.PaymentFacts): Boolean {
        if (a.reference != null && b.reference != null && a.reference != b.reference) return true
        if (a.last4 != null && b.last4 != null && a.last4 != b.last4) return true
        val ma = normaliseMerchant(a.merchant); val mb = normaliseMerchant(b.merchant)
        return ma != null && mb != null && !sameMerchant(ma, mb)
    }

    /**
     * Whether a "processing" payment and a later "successful" one from the SAME app are clearly one lifecycle: nothing conflicts
     * (see [conflict]) AND (a shared reference id, OR the same merchant named on both sides, OR within [LIFECYCLE_MS] when a
     * merchant is missing on either side). The same merchant keeps the long pending window of the Dio PAYMENT thread (a bank may
     * take hours to settle); a missing merchant cannot vouch for a long gap, so it gets only the 10 minute lifecycle window.
     */
    fun paymentLifecycleClear(a: FinancialCandidates.PaymentFacts, b: FinancialCandidates.PaymentFacts, gapMs: Long): Boolean {
        if (conflict(a, b)) return false
        if (a.reference != null && a.reference == b.reference) return true
        val ma = normaliseMerchant(a.merchant); val mb = normaliseMerchant(b.merchant)
        if (ma != null && mb != null) return true                                  // known on both and not in conflict = the same
        return gapMs <= LIFECYCLE_MS
    }
}
