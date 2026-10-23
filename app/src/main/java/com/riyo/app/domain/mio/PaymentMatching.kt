package com.riyo.app.domain.mio

/**
 * MIO M-A (owner Q2 A, 2026-10-23): when are two observations ONE payment. One rule for Dio's Event Threads and for Mio's
 * canonical events. **Amount, direction and time alone never merge anything.**
 *
 * Hierarchy, strongest first (a missing field is neutral; only a PRESENT value that differs is a conflict):
 *  1. Reference: the same transaction/reference id on both  -> SAME_REFERENCE (OBSERVED). A different reference id is a conflict.
 *  2. Conflicts -> DIFFERENT: direction, amount (to the paisa), currency, account last-4, issuer, merchant (normalised compare,
 *     original text kept), or more than [WINDOW_MS] apart.
 *  3. Identity agreements: the same account last-4, the same merchant (normalised), the same issuer.
 *
 * MINIMUM EVIDENCE to merge without a shared reference id (SAME_SUPPORTED, INFERRED, confidence capped at MEDIUM), across two
 * different sources, with no conflict:
 *  - last-4 AND merchant both agree; or
 *  - one of last-4 / merchant agrees AND (the issuer agrees OR the two were seen within [TIGHT_MS] of each other).
 * The issuer alone is never enough (millions of debits share an issuer). Time alone is never enough.
 *
 * Same source (same app): a repeat alert from one app is a second payment, not a duplicate, unless a shared reference id says
 * otherwise. The one exception is a later CONFIRMATION of an alert ("payment successful") from the same app: it joins only with
 * two identity agreements within [TIGHT_MS], and an app never contributes two alerts (or two confirmations) to one event.
 *
 * Anything that agrees on amount, direction, currency and time but has too little identity evidence is UNCERTAIN: both
 * observations are kept as two events, linked internally as "may be the same", and nothing is merged (K: a hidden wrong merge
 * is worse than a disclosed possible double count).
 */
object PaymentMatching {
    const val WINDOW_MS: Long = 30 * 60_000L
    const val TIGHT_MS: Long = 5 * 60_000L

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
        // Not comparable at all: an observation that is not a counted candidate never matches.
        if (amountA == null || amountB == null || a.direction == null || b.direction == null) return MatchKind.DIFFERENT
        if (a.currency != CurrencyReading.Inr || b.currency != CurrencyReading.Inr) return MatchKind.DIFFERENT
        if (a.direction != b.direction || kotlin.math.abs(amountA - amountB) > 0.005) return MatchKind.DIFFERENT
        val dt = kotlin.math.abs(a.observedAt - b.observedAt)
        if (dt > WINDOW_MS) return MatchKind.DIFFERENT

        // 1. Reference ids.
        if (a.reference != null && b.reference != null) return if (a.reference == b.reference) MatchKind.SAME_REFERENCE else MatchKind.DIFFERENT

        // 2. Conflicts on present values.
        if (a.accountLast4 != null && b.accountLast4 != null && a.accountLast4 != b.accountLast4) return MatchKind.DIFFERENT
        if (a.issuer != null && b.issuer != null && a.issuer != b.issuer) return MatchKind.DIFFERENT
        val ma = normaliseMerchant(a.counterparty)
        val mb = normaliseMerchant(b.counterparty)
        val merchantKnown = ma != null && mb != null
        val merchantEq = merchantKnown && sameMerchant(ma!!, mb!!)
        if (merchantKnown && !merchantEq) return MatchKind.DIFFERENT

        // 3. Agreements.
        val last4Eq = a.accountLast4 != null && a.accountLast4 == b.accountLast4
        val issuerEq = a.issuer != null && a.issuer == b.issuer
        val identity = (if (last4Eq) 1 else 0) + (if (merchantEq) 1 else 0)
        val tight = dt <= TIGHT_MS

        if (a.packageName == b.packageName) {
            // One app: a repeat is a second payment. Only an alert + its confirmation, with two identity agreements, close together.
            return if (a.stage != b.stage && identity >= 2 && tight) MatchKind.SAME_SUPPORTED else MatchKind.DIFFERENT
        }
        return when {
            identity >= 2 -> MatchKind.SAME_SUPPORTED
            identity == 1 && (issuerEq || tight) -> MatchKind.SAME_SUPPORTED
            else -> MatchKind.UNCERTAIN
        }
    }
}
