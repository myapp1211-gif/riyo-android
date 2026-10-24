package com.riyo.app.domain.engine

import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.SuggestedAction
import java.time.ZoneId

/**
 * "Why this is here", in the user's language.
 *
 * Built only from structured data: the extracted event (type, deadline, suggested action) and the
 * [Reason] codes the priority engine recorded. It never shows scores, points or factor names.
 * For items Riyo kept quiet, it says why they were kept quiet instead.
 */
data class Explanation(
    /** Short statement of what this is: "Payment due tomorrow", "Flight changed". */
    val title: String,
    /** True when Riyo judged it worth attention; false when Riyo kept it quiet. */
    val surfaced: Boolean,
    /** Two or three plain reasons, most important first. */
    val because: List<String>,
) {
    val heading: String get() = if (surfaced) "Why Riyo surfaced this" else "Why Riyo kept this quiet"
    /** One line for list cards: "Deadline approaching · Requires action". */
    val oneLine: String get() = because.take(2).joinToString(" · ")
}

object Explainer {
    const val MAX_REASONS = 4

    /**
     * @param thread the real-world event this item belongs to (when it has several updates): the
     *   explanation then starts from the event ("Active ride", "Driver assigned → Driver arriving").
     */
    fun explain(
        n: RiyoNotification, now: Long, zone: ZoneId = ZoneId.systemDefault(), thread: EventThread? = null,
        /**
         * DIO V1: an item can be in Now without a level change (a reach-out ask, a mention or a persistent thread from a
         * KNOWN sender, DD-1/DD-2). The caller that placed it says so; the default is the level alone.
         */
        surfaced: Boolean = n.needsAttention,
        /** DIO V1 (DD-1): the item's Communication Thread is PERSISTENT right now (derived, never stored). */
        persistent: Boolean = false,
    ): Explanation {
        // "Surfaced" = Riyo judged it attention-worthy, whatever its lifecycle state is now.
        val event = thread?.takeIf { it.updates > 1 }?.let { listOfNotNull(it.context, it.progress) }.orEmpty()
        val lines = event + if (surfaced) whyImportant(n, now, zone, persistent) else whyQuiet(n)
        return Explanation(title(n, now, zone), surfaced = surfaced, because = lines.distinct().take(MAX_REASONS))
    }

    /** What it is, in a few words, preferring Riyo's reading of the event. */
    fun title(n: RiyoNotification, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        // A20: never the notification's own title. A person who sent it, or the app, in Riyo's words.
        val e = n.event ?: return PrivacyPresentationPolicy.heading(n)
        val due = e.dueAt?.let { dayPhrase(it, now, zone) }
        return when (e.type) {
            EventType.CARD_DUE, EventType.BILL_DUE, EventType.EMI_DUE ->
                if (due != null) "Payment due $due" else "Payment due"
            EventType.AUTOPAY -> if (due != null) "Auto-debit $due" else "Auto-debit scheduled"
            EventType.TRAVEL_CHANGE -> "Travel plan changed"
            EventType.MEETING_CHANGE -> "Meeting changed"
            EventType.SUSPICIOUS -> "Possible unauthorised activity"
            EventType.PAYMENT_FAILED -> "Payment failed"
            EventType.UPI_REQUEST -> "Money requested" + (EventLabel.counterparty(n)?.let { " by $it" } ?: "")
            EventType.OTP -> "One-time code"
            else -> EventLabel.of(e, n.appName)
        }
    }

    private fun whyImportant(n: RiyoNotification, now: Long, zone: ZoneId, persistent: Boolean = false): List<String> = buildList {
        val e = n.event
        val codes = n.reasonCodes

        // 0. Where it came from, when that is what makes it matter.
        if (Reason.WORK_CONVERSATION in codes) add("Work conversation")
        // DIO V1 (DD-1, DD-2): what the conversation is doing. Policy reasons, never "Riyo thinks".
        if (Reason.REACH_OUT_ASK in codes) add("They're trying to reach you")
        if (Reason.MENTIONED_YOU in codes) add("You were mentioned")
        if (persistent) add("Several messages from them in a short time")

        // 1. What kind of thing it is (the event first, then the strongest signal).
        when (e?.type) {
            EventType.RIDE -> add(
                when {
                    Reason.RIDE_ARRIVING in codes -> "Your driver is arriving"
                    Reason.RIDE_ASSIGNED in codes -> "Your driver has been assigned"
                    else -> "Update on your ride"
                }
            )
            EventType.SUSPICIOUS -> add("Possible security problem with your money")
            EventType.PAYMENT_FAILED -> add("A payment didn't go through")
            EventType.UPI_REQUEST -> add("Someone is asking you for money")
            EventType.DEBIT -> add(if (Reason.LARGE_AMOUNT in codes) "Large amount left your account" else "Money left your account")
            EventType.CARD_DUE, EventType.BILL_DUE, EventType.EMI_DUE, EventType.AUTOPAY -> add("Financial event")
            EventType.CREDIT, EventType.REFUND -> add("Money came in")
            EventType.TRAVEL_CHANGE -> add("Travel plan changed")
            EventType.MEETING_CHANGE -> add("Meeting time or plan changed")
            EventType.WORK_REQUEST -> add("Someone at work needs something from you")
            EventType.MESSAGE -> add("Direct message from ${EventLabel.counterparty(n) ?: "a person"}")
            EventType.APPOINTMENT -> add("Upcoming event on your calendar")
            EventType.DELIVERY -> add("Update on something you're expecting")
            else -> when {
                Reason.SECURITY_ALERT in codes -> add("Possible security or account alert")
                Reason.PLANS_CHANGED in codes -> add("Plans changed")
                Reason.WORK_REQUEST in codes -> add("Someone at work needs something from you")
                Reason.DIRECT_MESSAGE in codes -> add("Direct message from a person")
                Reason.MONEY_OUT in codes -> add("Money left your account")
                Reason.BILL_DUE in codes -> add("Financial event")
                else -> Unit
            }
        }

        // Shown despite the user's mute or learning: say so right away, it must never be cut off.
        if (Reason.SAFETY_FLOOR in codes) add("Kept visible because it may affect your money or account")
        // The user's own say comes early too: it is usually the main reason, and must not be cut off.
        if (Reason.RULE_PRIORITIZE in codes) add(ruleLine(codes))
        if (Reason.THROUGH_QUIET in codes) add("Came through your Quiet setting because it needs you")

        // 2. When it matters.
        val due = e?.dueAt
        when {
            due != null && due < now -> add("Deadline has passed")
            due != null && due - now <= 6 * HOUR -> add("Due within hours")
            due != null && RelativeDay.daysBetween(now, due, zone) <= 1 -> add("Deadline approaching")
            e?.type == EventType.TRAVEL_CHANGE && due != null -> add("Affects ${dayPhrase(due, now, zone)}")
            Reason.OVERDUE in codes -> add("Deadline has passed")
            Reason.DUE_SOON in codes || Reason.TIME_SENSITIVE in codes -> add("Time-sensitive")
            Reason.URGENT_WORDING in codes -> add("Marked urgent")
        }

        // 3. Whether the user needs to do something.
        // A business or automated account is not waiting for a reply (product decision 2026-10-04, brand chats).
        e?.action?.takeIf { it != SuggestedAction.NONE && !(it == SuggestedAction.REPLY && Senders.isBusiness(n)) }?.let { add(actionPhrase(it)) }

        // 4. The user's own say, when it is what put it here.
        if (n.isPinned) add("You kept this in Attention")
        if (Reason.KNOWN_CONTACT in codes) add("From a saved contact")
        if (Reason.LEARNED_UP in codes) add("You usually act on these (inferred)")

        if (isEmpty()) add("Riyo rated this as important")
    }

    private fun ruleLine(codes: Set<Reason>): String = when {
        Reason.PRIORITY_CONVERSATION in codes -> "You prioritize this conversation"
        Reason.PRIORITY_SENDER in codes -> "You asked Riyo to prioritize this person"
        Reason.PRIORITY_APP in codes -> "You prioritize this app"
        else -> "You asked Riyo to always surface this"
    }

    private fun whyQuiet(n: RiyoNotification): List<String> = buildList {
        val codes = n.reasonCodes
        if (n.event?.type == EventType.OTP || Reason.OTP_CAP in codes) add("One-time codes are only useful for a few minutes")
        if (Reason.RULE_MUTE in codes) add("You muted this")
        if (Reason.RULE_QUIET in codes) add("You set this to Quiet, and nothing here needs you")
        if (Reason.SMALL_TALK in codes) add("Just a greeting or a quick reply; nothing to act on")
        if (Reason.ROUTINE_INFO in codes) add("A routine update; nothing to act on")
        if (Reason.RULE_PRIORITIZE in codes) add("${ruleLine(codes)}, but this message doesn't need you")
        if (Reason.REPEATED_TEMPLATE in codes) add("It keeps repeating and you haven't acted on it in the last 2 weeks")
        if (Reason.OFF_HOURS in codes) add("Routine work, outside work hours")
        if (Reason.PROMOTIONAL in codes) add("Looks like a promotion")
        if (Reason.SOCIAL_ACTIVITY in codes) add("Social activity, not a message to you")
        if (Reason.LEARNED_DOWN in codes) add("You often mark these not important (inferred)")
        if (Reason.BURST in codes) add("This app is sending a lot right now")
        if (Reason.GROUP_CHAT in codes) add("Group chat")
        if (Reason.LATE_NIGHT in codes) add("Low-value and late at night")
        // DIO V1 (DD-3): the signal was seen; the policy, not a judgement, kept it in the count.
        if (Reason.REACH_OUT_ASK in codes) add("They're trying to reach you. Riyo alerts for this only from saved contacts or people you set a rule for")
        if (Reason.MENTIONED_YOU in codes) add("You were mentioned. Riyo alerts for mentions only from saved contacts or people you set a rule for")
        if (isEmpty()) add("Nothing here needs you to act")
    }

    private fun actionPhrase(a: SuggestedAction): String = when (a) {
        SuggestedAction.PAY -> "Requires action: pay in your bank or UPI app"
        SuggestedAction.VERIFY -> "Requires action: check it was you"
        SuggestedAction.REVIEW -> "Requires action: review it"
        SuggestedAction.CHECK_PLANS -> "Check the new details"
        SuggestedAction.REPLY -> "Waiting for your reply"
        SuggestedAction.PREPARE -> "Worth planning for"
        SuggestedAction.TRACK -> "You can track it"
        SuggestedAction.NONE -> ""
    }

    private const val HOUR = 3_600_000L

    private fun dayPhrase(ts: Long, now: Long, zone: ZoneId): String = RelativeDay.phrase(ts, now, zone)
}
