package com.riyo.app.domain.location

import com.riyo.app.evidence.Confidence
import com.riyo.app.evidence.Provenance

/**
 * A23-10: a payment is SUPPORTING evidence for an episode that already exists, never the beginning of an experience. This
 * type carries only the 15-minute bucket of the payment: no amount, no merchant, no account, no text. Nothing in this file
 * can build, start, move, lengthen or end a [PlaceEpisode]; the episode that comes out is the one that went in.
 */
class PaymentSupport private constructor(val bucket: TimeBucket) {
    companion object {
        fun at(epochMillis: Long) = PaymentSupport(TimeBucket.of(epochMillis))
    }
}

enum class SupportRole {
    /** The payment falls inside the stay (arrival through last observation). */
    SUPPORTING,

    /** The payment falls just after the last observation: it supports where the stay ended; the stay is not lengthened. */
    END_EVIDENCE,
}

enum class NotAttachedReason { BEFORE_ARRIVAL, AFTER_WINDOW }

class AttachedPayment(val bucket: TimeBucket, val role: SupportRole)

/**
 * An episode with the payments that support it. Joining location with another source is an inference: INFERRED, confidence
 * MEDIUM at most (Freeze section 12; "location is not lunch"), and it must name what it rests on.
 */
class SupportedEpisode(val episode: PlaceEpisode, val supports: List<AttachedPayment>) {
    val joinProvenance: Provenance get() = Provenance.INFERRED
    val maxConfidence: Confidence get() = Confidence.MEDIUM
}

sealed interface AttachResult {
    class Attached(val attached: AttachedPayment) : AttachResult
    class NotAttached(val reason: NotAttachedReason) : AttachResult
}

object PaymentSupportAttacher {
    const val END_SLACK_MINUTES = 30

    /** A payment before the arrival can never start a stay: it is simply not attached. */
    fun classify(episode: PlaceEpisode, payment: PaymentSupport, endSlackMinutes: Int = END_SLACK_MINUTES): AttachResult {
        val end = episode.departedBucket ?: episode.lastSeenBucket
        val b = payment.bucket
        return when {
            b < episode.arrivedBucket -> AttachResult.NotAttached(NotAttachedReason.BEFORE_ARRIVAL)
            b <= end -> AttachResult.Attached(AttachedPayment(b, SupportRole.SUPPORTING))
            end.minutesUntil(b) <= endSlackMinutes -> AttachResult.Attached(AttachedPayment(b, SupportRole.END_EVIDENCE))
            else -> AttachResult.NotAttached(NotAttachedReason.AFTER_WINDOW)
        }
    }

    fun attach(episode: PlaceEpisode, payments: List<PaymentSupport>, endSlackMinutes: Int = END_SLACK_MINUTES): SupportedEpisode =
        SupportedEpisode(
            episode,
            payments.mapNotNull { (classify(episode, it, endSlackMinutes) as? AttachResult.Attached)?.attached }.sortedBy { it.bucket },
        )
}
