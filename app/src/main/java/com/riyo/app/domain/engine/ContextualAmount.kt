package com.riyo.app.domain.engine

/**
 * MIO M-A (owner Q2/Q10 lock, 2026-10-23): which rupee amount in an alert is the transaction amount.
 *
 * The old reading took the first rupee amount in the text, so "Avl Bal Rs 50,000 ... Rs 500 debited" became Rs 50,000.
 * This reads every amount with the words around it (in the same sentence only):
 *  - an amount named as a balance ("avl bal", "available balance", "closing balance", "bal:") is NOT a transaction amount;
 *  - an amount named as a limit ("credit limit", "avl limit") is NOT a transaction amount;
 *  - among the rest, transaction language (debited, credited, paid, received, payment of, ...) before or after the amount
 *    ranks first, then due language (due, EMI, outstanding, minimum), then plain position (earliest wins).
 * When every amount is a balance or a limit the result has no transaction amount at all (never a guess, never zero).
 * Pure text rules: no state, nothing stored, nothing logged.
 */
internal object ContextualAmount {
    /** [transaction] = the amount of the money movement or due; [other] = the first balance/limit amount, kept only so the text still counts as money talk. */
    data class Reading(val transaction: String?, val other: String?, val transactionIsMinimum: Boolean = false)

    private val opts = setOf(RegexOption.IGNORE_CASE)
    private val AMOUNT = Regex("""(?:₹|\bRs\.?|\bINR)\s?([0-9](?:[0-9,]*[0-9])?(?:\.[0-9]{1,2})?)""", opts)  // never swallows a trailing comma: "Rs 750, due 25 Oct"

    private const val SEP = """[\s:.\-=()]*"""

    // Balance named before the amount: "Available balance Rs 50,000", "Avl Bal: Rs.5,000", "Bal after txn Rs 900", "balance is Rs 10".
    private val BALANCE_BEFORE = Regex("""\bbal(?:ance)?\b(?:\s+(?:after|post)\s+(?:this\s+)?(?:txn|transaction|debit|credit))?$SEP(?:is|of|as\s+on\s+\S+|left|now)?$SEP$""", opts)
    // Balance named after the amount: "Rs 50,000 is your available balance".
    private val BALANCE_AFTER = Regex("""^\s*(?:is|as|are)?\s*(?:your\s+|the\s+)?(?:available\s+|avl\.?\s+|avbl\.?\s+|current\s+|closing\s+|ledger\s+|minimum\s+|min\s+)?bal(?:ance)?\b""", opts)

    // A limit is a ceiling, not an amount that moved or is owed.
    private val LIMIT_BEFORE = Regex("""\b(?:limit|lmt)\b(?:\s+(?:is|of|available|left|remaining))*$SEP$""", opts)
    private val LIMIT_AFTER = Regex("""^\s*(?:is\s+)?(?:your\s+)?(?:available\s+|avl\.?\s+|credit\s+)?(?:limit|lmt)\b""", opts)

    private const val MOVED = """debited|credited|spent|paid|received|withdrawn|deducted|sent|transferred|deposited|charged|refund(?:ed)?"""
    private val MOVED_BEFORE = Regex("""\b(?:$MOVED|payment|purchase|txn|transaction)\b(?:\s+(?:of|for|by|with|worth|amount|amt|total|an|a|the))*$SEP$""", opts)
    private val MOVED_AFTER = Regex("""^\s*(?:has\s+been\s+|have\s+been\s+|is\s+|was\s+|were\s+|got\s+|successfully\s+)?(?:$MOVED)\b""", opts)
    private val DUE_BEFORE = Regex("""\b(?:due|dues|emi|premium|bill|outstanding|payable|minimum|min|instal?lment)\b(?:\s+(?:of|amount|amt|is))*$SEP$""", opts)
    // A MINIMUM due ("Min Amt Due", "Minimum due", "MAD") is never preferred over a total: it understates what is payable.
    private val MINIMUM_BEFORE = Regex("""\b(?:min(?:imum)?|mad)\b(?:\s+(?:amt|amount|due|payment|pymt))*(?:\s+(?:of|is))?$SEP$""", opts)
    private val MINIMUM_AFTER = Regex("""^\s*is\s+(?:the\s+)?(?:min(?:imum)?|mad)\b(?!\s+bal)""", opts)
    private val DUE_AFTER = Regex("""^\s*(?:is\s+)?(?:due|overdue|payable|outstanding)\b""", opts)

    /** The text before [index] in the same sentence/line, at most [max] characters. */
    private fun before(text: String, index: Int, max: Int = 48): String {
        val raw = text.substring(maxOf(0, index - max), index)
        val cut = maxOf(raw.lastIndexOf('\n'), Regex("""[.!?]\s""").findAll(raw).lastOrNull()?.range?.last ?: -1)
        return if (cut >= 0) raw.substring(cut + 1) else raw
    }

    /** The text after [index] in the same sentence/line, at most [max] characters. */
    private fun after(text: String, index: Int, max: Int = 40): String {
        val raw = text.substring(index, minOf(text.length, index + max))
        val cut = listOf(raw.indexOf('\n'), Regex("""[.!?]\s""").find(raw)?.range?.first ?: -1).filter { it >= 0 }.minOrNull()
        return if (cut != null) raw.substring(0, cut) else raw
    }

    /** "Bal." / "Avl. Bal." / "Avail Bal." / "Min." : the dot after an abbreviation is not a sentence end. Same length, so offsets still match. */
    private val ABBREVIATION_DOT = Regex("""\b(?:bal|avl|avail|av|amt|min|no)\.(?=\s)""", opts)
    private fun flattenAbbreviations(text: String) = ABBREVIATION_DOT.replace(text) { it.value.dropLast(1) + " " }

    fun read(text: String): Reading {
        var best: String? = null
        var bestScore = -1
        var other: String? = null
        var minimum: String? = null
        val flat = flattenAbbreviations(text)
        for (m in AMOUNT.findAll(text)) {
            val value = m.groupValues[1]
            val pre = before(flat, m.range.first)
            val post = after(flat, m.range.last + 1)
            if (BALANCE_BEFORE.containsMatchIn(pre) || BALANCE_AFTER.containsMatchIn(post) ||
                LIMIT_BEFORE.containsMatchIn(pre) || LIMIT_AFTER.containsMatchIn(post)
            ) {
                if (other == null) other = value
                continue
            }
            if (MINIMUM_BEFORE.containsMatchIn(pre) || MINIMUM_AFTER.containsMatchIn(post)) {
                if (minimum == null) minimum = value
                continue
            }
            var score = 1
            if (MOVED_BEFORE.containsMatchIn(pre)) score += 3
            if (MOVED_AFTER.containsMatchIn(post)) score += 3
            if (DUE_BEFORE.containsMatchIn(pre)) score += 2
            if (DUE_AFTER.containsMatchIn(post)) score += 2
            if (score > bestScore) { best = value; bestScore = score }   // strictly greater: ties keep the earliest
        }
        // Only a minimum was named: use it, labelled as the minimum. When a total (or any other amount) is there, the minimum goes aside.
        if (best == null && minimum != null) return Reading(minimum, other, transactionIsMinimum = true)
        return Reading(best, other ?: minimum)
    }
}
