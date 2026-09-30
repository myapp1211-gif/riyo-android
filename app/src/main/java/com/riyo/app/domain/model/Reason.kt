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
    SAFETY_FLOOR,

    // 2C V2: people, conversations and message meaning.
    /** A group chat whose name reads as work ("Sales Team"). */
    WORK_CONVERSATION,
    /** Only a greeting, thanks, "ok" or a media placeholder: nothing to act on. */
    SMALL_TALK,
    /** A routine notice (balance, statement ready) with no action in it. */
    ROUTINE_INFO,
    /** A ride was booked or finished. */
    RIDE_UPDATE,
    RIDE_ASSIGNED,
    RIDE_ARRIVING,
    /** The item's app, person or conversation is set to Quiet and nothing in it needed more. */
    RULE_QUIET,
    /** Set to Quiet, but this one carried a real event, so it was not held down. */
    THROUGH_QUIET,
    /** Which of your rules prioritized it (alongside RULE_PRIORITIZE). */
    PRIORITY_SENDER,
    PRIORITY_CONVERSATION,
    PRIORITY_APP,

    // Pre-Phase-3.
    /** Work item during work hours (Mon–Fri, 9–19). */
    WORK_HOURS,
    /** Routine work item outside work hours. */
    OFF_HOURS,
    /** The same kind of notification keeps repeating and you never act on it. */
    REPEATED_TEMPLATE,
    /** The sender is a saved contact (only with the optional contacts setting). */
    KNOWN_CONTACT;

    companion object {
        fun parse(stored: String?): Set<Reason> =
            stored.orEmpty().split(',').mapNotNull { s -> entries.firstOrNull { it.name == s.trim() } }.toSet()

        fun store(codes: Set<Reason>): String = codes.sortedBy { it.ordinal }.joinToString(",") { it.name }
    }
}
