package com.riyo.app.domain.model

/**
 * Structured "why" behind a score: one code per scoring consideration that actually moved it.
 * Stored by name (comma-separated) next to each notification, so explanations are generated
 * from these codes and the event, never by parsing the developer-facing reason text.
 * Add new codes at the end; never rename one (stored names must keep parsing).
 */
enum class Reason {
    SECURITY_ALERT,
    URGENT_WORDING,
    MONEY_OUT,
    LARGE_AMOUNT,
    MONEY_IN,
    BILL_DUE,
    UPI_REQUEST,
    PAYMENT_FAILED,
    AUTOPAY,
    OVERDUE,
    DUE_SOON,
    TIME_SENSITIVE,
    PLANS_CHANGED,
    DELIVERY,
    WORK_REQUEST,
    DIRECT_MESSAGE,
    GROUP_CHAT,
    PROMOTIONAL,
    SOCIAL_ACTIVITY,
    BURST,
    LATE_NIGHT,
    LEARNED_UP,
    LEARNED_DOWN,
    OTP_CAP,
    RULE_MUTE,
    RULE_PRIORITIZE,
    SAFETY_FLOOR;

    companion object {
        fun parse(stored: String?): Set<Reason> =
            stored.orEmpty().split(',').mapNotNull { s -> entries.firstOrNull { it.name == s.trim() } }.toSet()

        fun store(codes: Set<Reason>): String = codes.sortedBy { it.ordinal }.joinToString(",") { it.name }
    }
}
