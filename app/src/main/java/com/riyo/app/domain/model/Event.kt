package com.riyo.app.domain.model

/**
 * Notification → **Event** → Action.
 *
 * A notification is what an app posted. An event is what Riyo believes it *means*:
 * "Electricity bill · ₹4,820 · due 3 Oct · suggested: Pay". Extraction is rule-based in
 * v0.2 and can be wrong, so the UI always labels it as Riyo's reading, never as fact.
 */
enum class EventType(val label: String, val isFinancial: Boolean) {
    // Money
    DEBIT("Money debited", true),
    CREDIT("Money credited", true),
    REFUND("Refund", true),
    UPI_REQUEST("Payment request", true),
    BILL_DUE("Bill due", true),
    CARD_DUE("Card payment due", true),
    EMI_DUE("EMI due", true),
    AUTOPAY("Scheduled auto-debit", true),
    PAYMENT_FAILED("Payment failed", true),
    SUSPICIOUS("Security alert", true),
    OTP("One-time code", true),
    STATEMENT("Statement ready", true),

    // Life
    DELIVERY("Delivery update", false),
    RIDE("Ride update", false),
    TRAVEL_CHANGE("Travel change", false),
    MEETING_CHANGE("Meeting changed", false),
    APPOINTMENT("Upcoming event", false),
    WORK_REQUEST("Work request", false),
    MESSAGE("Message", false);

    /** Events with a deadline the user may need to act on. */
    val isDue: Boolean get() = this == BILL_DUE || this == CARD_DUE || this == EMI_DUE || this == AUTOPAY

    companion object {
        fun fromName(name: String?): EventType? = entries.firstOrNull { it.name == name }
    }
}

/**
 * What the user might do next. v0.2 only *suggests*; Riyo cannot pay bills or reply
 * (Android gives a notification listener no such power), it can only open the source app.
 */
enum class SuggestedAction(val label: String) {
    PAY("Pay"),
    VERIFY("Check it was you"),
    REVIEW("Review"),
    TRACK("Track"),
    CHECK_PLANS("Check new details"),
    REPLY("Reply"),
    PREPARE("Plan for it"),
    NONE("");

    companion object {
        fun fromName(name: String?): SuggestedAction = entries.firstOrNull { it.name == name } ?: NONE
    }
}

data class ExtractedEvent(
    val type: EventType,
    /** Short human title: "Electricity bill", "₹45,000 debited", "Flight rescheduled". */
    val title: String,
    /** Rupee amount if one was found. */
    val amount: Double? = null,
    /** Deadline or start time (epoch millis, end of day when only a date is known). */
    val dueAt: Long? = null,
    /** Merchant, payee, requester or sender, when the text names one. */
    val counterparty: String? = null,
    val action: SuggestedAction = SuggestedAction.NONE,
)
