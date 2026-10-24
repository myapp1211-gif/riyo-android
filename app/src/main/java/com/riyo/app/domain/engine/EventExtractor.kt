package com.riyo.app.domain.engine

import com.riyo.app.domain.mio.MioIngestion
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.ExtractedEvent
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.SuggestedAction
import com.riyo.app.domain.model.conversation
import java.time.ZoneId

/**
 * Notification → Event. Seam for Phase 2 (on-device model / opt-in LLM extraction).
 * Returning null is always acceptable: most notifications are not events.
 */
interface EventExtractor {
    fun extract(notification: RawNotification, space: Category, signals: TextSignals): ExtractedEvent?
}

class RuleBasedEventExtractor(private val zone: ZoneId = ZoneId.systemDefault()) : EventExtractor {

    override fun extract(notification: RawNotification, space: Category, signals: TextSignals): ExtractedEvent? {
        val title = notification.title
        val text = notification.text
        val all = "$title $text"

        // Android or the app hid the content: never infer an event from a placeholder.
        if (signals.contentHidden) return null

        // Money first: bank alerts show up in the SMS app, bank apps, UPI apps and email.
        if (space == Category.FINANCE || (signals.hasMoney && (signals.bankMentioned || signals.isDebit || signals.isCredit))) {
            // MIO M-A: the evidence gate at the one ingestion point. A conversational message is not money evidence
            // ("I received Rs 500 from Ravi."): the parse result is admitted only from a bank, card, payment or biller source.
            FinancialParser.parse(title, text, signals, notification.postedAt, zone)
                ?.takeIf { MioIngestion.admits(it, notification) }
                ?.let { return it }
        }
        // One-time codes from any sender (Google, delivery apps, logins), not only banks.
        if (signals.isOtp && !signals.securityAlert) {
            return ExtractedEvent(EventType.OTP, "One-time code", counterparty = title.takeIf { it.isNotBlank() })
        }
        if (signals.isPromotional) return null

        return when {
            signals.scheduleChange && TRAVEL.containsMatchIn(all) -> ExtractedEvent(
                EventType.TRAVEL_CHANGE, clip(title.ifBlank { "Travel change" }), dueAt = DateReader.find(text, notification.postedAt, zone),
                counterparty = notification.appName, action = SuggestedAction.CHECK_PLANS,
            )
            signals.scheduleChange && MEETING.containsMatchIn(all) -> ExtractedEvent(
                EventType.MEETING_CHANGE, clip(title.ifBlank { "Meeting changed" }), dueAt = DateReader.find(text, notification.postedAt, zone),
                counterparty = notification.sender, action = SuggestedAction.CHECK_PLANS,
            )
            space == Category.TRAVEL_DELIVERY && signals.rideStage != RideStage.NONE -> ExtractedEvent(
                EventType.RIDE,
                when (signals.rideStage) {
                    RideStage.BOOKED -> "Ride booked"
                    RideStage.ASSIGNED -> "Driver assigned"
                    RideStage.ARRIVING -> "Driver arriving"
                    RideStage.STARTED -> "Trip started"
                    else -> "Ride completed"
                },
                amount = if (signals.rideStage == RideStage.COMPLETED) signals.amountValue else null,
                counterparty = notification.appName,
                action = if (signals.rideStage == RideStage.COMPLETED) SuggestedAction.NONE else SuggestedAction.TRACK,
            )
            signals.deliveryUpdate && RIDE.containsMatchIn(all) && space == Category.TRAVEL_DELIVERY && !FOOD.containsMatchIn(all) -> ExtractedEvent(
                EventType.RIDE, "Ride update", counterparty = notification.appName, action = SuggestedAction.TRACK,
            )
            signals.deliveryUpdate -> ExtractedEvent(
                EventType.DELIVERY, if (DELIVERED.containsMatchIn(all)) "Delivered" else "Delivery on the way",
                counterparty = notification.appName, action = if (DELIVERED.containsMatchIn(all)) SuggestedAction.NONE else SuggestedAction.TRACK,
            )
            space == Category.CALENDAR -> ExtractedEvent(
                EventType.APPOINTMENT, clip(title.ifBlank { "Upcoming event" }),
                dueAt = DateReader.find(text.ifBlank { title }, notification.postedAt, zone), action = SuggestedAction.PREPARE,
            )
            (space == Category.WORK || notification.conversation?.isWork == true) && signals.workAction -> ExtractedEvent(
                EventType.WORK_REQUEST, clip(title.ifBlank { "Work request" }), counterparty = notification.sender ?: title.takeIf { it.isNotBlank() },
                dueAt = if (signals.deadlineSoon) DateReader.find(text, notification.postedAt, zone) else null,
                action = SuggestedAction.REPLY,
            )
            space == Category.PERSONAL && notification.sender != null && !notification.isGroupConversation -> ExtractedEvent(
                EventType.MESSAGE, "Message from ${notification.sender}", counterparty = notification.sender, action = SuggestedAction.REPLY,
            )
            else -> null
        }
    }

    private fun clip(s: String) = if (s.length <= 60) s else s.take(59).trimEnd() + "…"

    companion object {
        /** Bump when extraction improves; stored rows with an older version are re-extracted. */
        /** 2: OTPs from any sender; nothing extracted from hidden (redacted) content. */
        /** 3: ride stages; work requests in work group chats. */
        /** 4: ride "trip started"; Hinglish money phrases ("payment fail ho gaya"). */
        const val VERSION = 5   // 5: delivery needs real order evidence (promotional "delivered" no longer counts)

        private val opts = setOf(RegexOption.IGNORE_CASE)
        private val TRAVEL = Regex("""\b(flight|train|bus|pnr|boarding|gate|platform|departure|arrival|check-?in|trip|booking)\b""", opts)
        private val MEETING = Regex("""\b(meeting|call|sync|standup|interview|appointment|session|review)\b""", opts)
        private val RIDE = Regex("""\b(ride|cab|driver|captain|pickup|pick-up|auto)\b""", opts)
        private val FOOD = Regex("""\b(order|food|restaurant|rider)\b""", opts)
        private val DELIVERED = Regex("""\bdelivered\b""", opts)
    }
}
