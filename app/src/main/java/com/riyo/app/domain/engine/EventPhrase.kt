package com.riyo.app.domain.engine

import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import java.time.ZoneId

/**
 * A few words saying what happened: "₹12,500 debited", "Card payment due tomorrow",
 * "₹1,299 refund", "Amazon: delivered". Used by Space summaries and the Digest.
 * Returns null for things that aren't worth a line (one-time codes, plain notifications).
 */
object EventPhrase {
    fun of(n: RiyoNotification, now: Long, zone: ZoneId = ZoneId.systemDefault()): String? {
        val e = n.event ?: return null
        val amt = e.amount?.let { Money.format(it) }
        val due = e.dueAt?.let { RelativeDay.phrase(it, now, zone) }
        val who = e.counterparty?.takeIf { it.isNotBlank() }
        return when (e.type) {
            EventType.DEBIT -> (amt?.let { "$it debited" } ?: "Money debited") + (who?.let { " to $it" } ?: "")
            EventType.CREDIT -> (amt?.let { "$it credited" } ?: "Money credited") + (who?.let { " from $it" } ?: "")
            EventType.REFUND -> amt?.let { "$it refund" } ?: "Refund received"
            EventType.UPI_REQUEST -> (amt?.let { "$it requested" } ?: "Money requested") + (who?.let { " by $it" } ?: "")
            EventType.CARD_DUE -> "Card payment due" + (due?.let { " $it" } ?: "")
            EventType.EMI_DUE -> "EMI due" + (due?.let { " $it" } ?: "")
            EventType.BILL_DUE -> e.title.replaceFirstChar { it.uppercase() } + " due" + (due?.let { " $it" } ?: "")
            EventType.AUTOPAY -> "Auto-debit" + (amt?.let { " of $it" } ?: "") + (due?.let { " $it" } ?: "")
            EventType.PAYMENT_FAILED -> "Payment failed" + (amt?.let { " ($it)" } ?: "")
            EventType.SUSPICIOUS -> "Security alert from ${n.appName.takeUnless { it == "Messages" } ?: n.title}"
            EventType.STATEMENT -> "Statement ready"
            EventType.OTP -> null
            EventType.DELIVERY -> "${e.counterparty ?: n.appName}: ${e.title.lowercase()}"
            EventType.RIDE -> "${n.appName}: ride update"
            EventType.TRAVEL_CHANGE -> "Travel plan changed" + (who?.let { " ($it)" } ?: "")
            EventType.MEETING_CHANGE -> "Meeting changed"
            EventType.APPOINTMENT -> e.title + (due?.let { ", $it" } ?: "")
            EventType.WORK_REQUEST -> "Request" + (who?.let { " from $it" } ?: "")
            EventType.MESSAGE -> "Message from ${who ?: "someone"}"
        }
    }
}
