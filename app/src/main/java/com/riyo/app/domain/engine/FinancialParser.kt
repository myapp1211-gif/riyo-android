package com.riyo.app.domain.engine

import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.ExtractedEvent
import com.riyo.app.domain.model.SuggestedAction
import java.time.ZoneId

/**
 * Banking intelligence for Indian financial notifications (SMS alerts, bank apps, UPI apps).
 *
 * Deliberately NOT a per-bank template list: it combines the text shape of the message
 * (verbs like debited/credited/requested/due, amounts, masked accounts, dates) with the
 * signals the classifier already found. New banks work as long as they write like banks.
 * Order matters: security and failures outrank ordinary transaction verbs.
 */
object FinancialParser {
    private val opts = setOf(RegexOption.IGNORE_CASE)

    private val UPI_REQUEST = Regex("""\b(has requested|requested (money|payment|₹|rs|inr)|requesting (₹|rs|inr)|collect request|payment request|money request|request(ed)? for (₹|rs|inr))""", opts)
    // Includes Hinglish: "payment fail ho gaya". Within one sentence (a dot before a digit, "Rs.1,999.00", stays inside it), up
    // to 60 characters apart: "Payment of Rs 1,999 on your HDFC card at NETFLIX failed" (MC-5 rehearsal D2).
    private val FAILED = Regex("""\b(transaction|payment|txn|transfer|upi)\b(?:[^.]|\.(?=\d)){0,60}\b(failed|declined|unsuccessful|reversed|fail ho (gaya|gayi|gya|gyi)|fail hua|fail hui)\b|\b(failed|declined)\b[^.]{0,30}\b(transaction|payment|txn)\b""", opts)
    private val AUTOPAY = Regex("""\b(auto[- ]?debit|autopay|auto[- ]?pay|e-?mandate|mandate|standing instruction|si for|will be debited|scheduled (debit|payment))\b""", opts)
    private val EMI = Regex("""\bemi\b""", opts)
    private val CARD = Regex("""\b(credit card|card ending|card no|cc bill|card xx|total amount due|minimum amount due|min(imum)? due)\b""", opts)
    private val DUE = Regex("""\b(due|overdue|pay by|payable|last date|bill (is )?(generated|ready)|outstanding|minimum amount)\b""", opts)
    private val REFUND = Regex("""\brefund(ed)?\b""", opts)
    private val DEBIT = Regex("""\b(debited|spent|withdrawn|deducted|paid|sent (to|rs|₹|inr)|purchase of|txn of|transaction of|used for)\b""", opts)
    private val CREDIT = Regex("""\b(credited|received|deposited)\b""", opts)
    private val STATEMENT = Regex("""\b(e-?statement|statement)\b""", opts)
    private val BILL_KIND = Regex("""\b(electricity|power|water|gas|broadband|internet|wifi|mobile|postpaid|dth|insurance|premium|rent|maintenance|school fee|fees)\b""", opts)

    private val ACCOUNT = Regex("""\b(?:a/?c|acct|account|card)(?:\s*no\.?)?(?:\s*ending(?:\s*with)?)?\s*[:#]?\s*[x*]*\s*(\d{3,4})\b""", opts)
    private val TO = Regex("""\b(?:to|at|towards)\s+(?:vpa\s+)?([A-Za-z0-9@._&'\-]+(?:\s+[A-Za-z0-9@._&'\-]+){0,3}?)(?=\s+(?:on|via|ref|for|using|upi|avl|avbl|from|is|-)\b|[.,;:]|\s*$)""", opts)
    private val FROM = Regex("""\bfrom\s+(?:vpa\s+)?([A-Za-z0-9@._&'\-]+(?:\s+[A-Za-z0-9@._&'\-]+){0,3}?)(?=\s+(?:on|via|ref|for|using|upi|to|avl|avbl|-)\b|[.,;:]|\s*$)""", opts)
    private val REQUESTER = Regex("""^\s*([A-Za-z][A-Za-z0-9 .@_'\-]{1,30}?)\s+(?:has\s+)?(?:requested|is requesting|sent you a (?:payment|collect) request)""", opts)

    private val NOT_A_NAME = setOf("your", "you", "a", "the", "account", "a/c", "card", "bank", "upi")

    fun parse(title: String, text: String, signals: TextSignals, postedAt: Long, zone: ZoneId = ZoneId.systemDefault()): ExtractedEvent? {
        val all = "$title\n$text"
        val amount = signals.amountValue
        val money = amount?.let { Money.format(it) }
        val account = ACCOUNT.find(all)?.groupValues?.get(1)?.let { "XX$it" }
        val financial = signals.hasMoney || signals.bankMentioned || STATEMENT.containsMatchIn(all) || signals.isOtp
        if (!financial) return null

        // Promotions mention money constantly ("Flat ₹500 cashback"); only real transaction verbs pass.
        val hasTxnVerb = DEBIT.containsMatchIn(all) || CREDIT.containsMatchIn(all) || UPI_REQUEST.containsMatchIn(all) ||
            DUE.containsMatchIn(all) || REFUND.containsMatchIn(all)
        if (signals.isPromotional && !hasTxnVerb && !signals.securityAlert) return null

        fun due() = DateReader.find(text.ifBlank { title }, postedAt, zone)

        return when {
            signals.securityAlert && !signals.isOtp -> ExtractedEvent(
                EventType.SUSPICIOUS, "Unusual activity" + (account?.let { " on $it" } ?: ""), amount,
                action = SuggestedAction.VERIFY,
            )
            signals.isOtp -> ExtractedEvent(EventType.OTP, "One-time code", amount)
            FAILED.containsMatchIn(all) -> ExtractedEvent(
                EventType.PAYMENT_FAILED, "Payment failed" + (money?.let { " · $it" } ?: ""), amount,
                counterparty = name(TO, all), action = SuggestedAction.REVIEW,
            )
            UPI_REQUEST.containsMatchIn(all) -> {
                val who = REQUESTER.find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.lowercase() !in NOT_A_NAME }
                    ?: name(FROM, all)
                ExtractedEvent(
                    EventType.UPI_REQUEST, "Payment request" + (who?.let { " from $it" } ?: ""), amount,
                    counterparty = who, action = SuggestedAction.REVIEW,
                )
            }
            AUTOPAY.containsMatchIn(all) -> ExtractedEvent(
                EventType.AUTOPAY, "Auto-debit" + (money?.let { " of $it" } ?: ""), amount, dueAt = due(),
                counterparty = name(TO, all) ?: name(FROM, all), action = SuggestedAction.REVIEW,
            )
            EMI.containsMatchIn(all) && (DUE.containsMatchIn(all) || signals.deadlineSoon) -> ExtractedEvent(
                EventType.EMI_DUE, "EMI payment", amount, dueAt = due(), action = SuggestedAction.PAY,
            )
            CARD.containsMatchIn(all) && DUE.containsMatchIn(all) -> ExtractedEvent(
                EventType.CARD_DUE, "Credit card payment", amount, dueAt = due(), action = SuggestedAction.PAY,
            )
            DUE.containsMatchIn(all) && !DEBIT.containsMatchIn(all) && !CREDIT.containsMatchIn(all) -> {
                val kind = BILL_KIND.find(all)?.value?.replaceFirstChar { it.uppercase() }
                ExtractedEvent(
                    EventType.BILL_DUE, kind?.let { "$it bill" } ?: "Bill payment", amount, dueAt = due(),
                    action = SuggestedAction.PAY,
                )
            }
            REFUND.containsMatchIn(all) -> ExtractedEvent(
                EventType.REFUND, "Refund" + (money?.let { " of $it" } ?: ""), amount,
                counterparty = name(FROM, all),
            )
            DEBIT.containsMatchIn(all) && amount != null -> ExtractedEvent(
                EventType.DEBIT, "$money debited" + (account?.let { " from $it" } ?: ""), amount,
                counterparty = name(TO, all), action = if (amount >= RuleBasedPriorityEngine.LARGE_AMOUNT || signals.disputePrompt) SuggestedAction.VERIFY else SuggestedAction.NONE,
            )
            CREDIT.containsMatchIn(all) && amount != null -> ExtractedEvent(
                EventType.CREDIT, "$money credited" + (account?.let { " to $it" } ?: ""), amount,
                counterparty = name(FROM, all),
            )
            STATEMENT.containsMatchIn(all) -> ExtractedEvent(EventType.STATEMENT, "Statement ready", amount)
            else -> null
        }
    }

    /** The payee (outgoing) or payer (incoming) the text names, as written, or null. Shared with MIO's candidate reader. */
    internal fun counterpartyOf(text: String, outgoing: Boolean): String? = name(if (outgoing) TO else FROM, text)

    private fun name(re: Regex, text: String): String? =
        re.find(text)?.groupValues?.get(1)?.trim()
            ?.takeIf { it.length in 2..40 && it.lowercase() !in NOT_A_NAME && !it.first().isDigit() }
}
