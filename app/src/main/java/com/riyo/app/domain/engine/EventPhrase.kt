package com.riyo.app.domain.engine

import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import java.time.ZoneId

/**
 * A few words saying what happened: "₹12,500 debited", "Card payment due tomorrow",
 * "₹1,299 refund", "Amazon: delivered". Used by Space summaries.
 * Returns null for things that aren't worth a line (one-time codes, plain notifications).
 */
object EventPhrase {
    fun of(n: RiyoNotification, now: Long, zone: ZoneId = ZoneId.systemDefault()): String? {
        val e = n.event ?: return null
        val amt = e.amount?.let { Money.format(it) }
        val due = e.dueAt?.let { RelativeDay.phrase(it, now, zone) }
        // A20: a counterparty is shown only as a derived fact under Hide names, and never when it is a copy of the title.
        val who = EventLabel.counterparty(n)
        return when (e.type) {
            EventType.DEBIT -> (amt?.let { "$it debited" } ?: "Money debited") + (who?.let { " to $it" } ?: "")
            EventType.CREDIT -> (amt?.let { "$it credited" } ?: "Money credited") + (who?.let { " from $it" } ?: "")
            EventType.REFUND -> amt?.let { "$it refund" } ?: "Refund received"
            EventType.UPI_REQUEST -> (amt?.let { "$it requested" } ?: "Money requested") + (who?.let { " by $it" } ?: "")
            EventType.CARD_DUE -> "Card payment due" + (due?.let { " $it" } ?: "")
            EventType.EMI_DUE -> "EMI due" + (due?.let { " $it" } ?: "")
            EventType.BILL_DUE -> EventLabel.of(e, n.appName).replaceFirstChar { it.uppercase() }.let { if (it.endsWith(" due")) it else "$it due" } + (due?.let { " $it" } ?: "")
            EventType.AUTOPAY -> "Auto-debit" + (amt?.let { " of $it" } ?: "") + (due?.let { " $it" } ?: "")
            EventType.PAYMENT_FAILED -> "Payment failed" + (amt?.let { " ($it)" } ?: "")
            // owner-approved wording 24 Oct ("Security alert"). A20: never the notification's own title (the SMS app's title is the sender header or the message subject).
            EventType.SUSPICIOUS -> "Security alert" + (n.appName.takeUnless { it == "Messages" }?.let { " from $it" } ?: "")
            EventType.STATEMENT -> "Statement ready"
            EventType.OTP -> null
            EventType.DELIVERY -> "${e.counterparty ?: n.appName}: ${EventLabel.of(e, n.appName).lowercase()}"
            EventType.RIDE -> "${n.appName}: ride update"
            EventType.TRAVEL_CHANGE -> EventLabel.of(e, n.appName) + (who?.let { " ($it)" } ?: "")
            EventType.MEETING_CHANGE -> EventLabel.of(e, n.appName)
            EventType.APPOINTMENT -> EventLabel.of(e, n.appName) + (due?.let { ", $it" } ?: "")
            EventType.WORK_REQUEST -> if (who != null) "Request from $who" else EventLabel.of(e, n.appName)
            EventType.MESSAGE -> "Message from ${who ?: "someone"}"
        }
    }
}
