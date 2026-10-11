package com.riyo.app.domain.engine

import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RawNotification

/**
 * What happens to one posted notification at the listener (OWNER-CAPTURE-RULINGS-2, S1). Pure and deterministic.
 * Only KEEP is handed to ingest; nothing here changes what is stored (KEEP_LIVE is counted only until S2).
 */
enum class CaptureDisposition { KEEP, KEEP_LIVE, COUNT_ONLY, IGNORE }

/** Content-free class of a counted item (COUNT_ONLY, and KEEP_LIVE). No package, title or text. */
enum class CaptureClass { KEEP_LIVE, ONGOING_UNCLASSIFIED, GROUP_SUMMARY, MEDIA, PROGRESS, SERVICE_SYSTEM, EMPTY }

/** Why an item is IGNORE (counted nowhere): Riyo's own notification, or capture is paused. */
enum class CaptureIgnoreReason { OWN, PAUSED }

data class CaptureVerdict(
    val disposition: CaptureDisposition,
    /** Set for COUNT_ONLY and KEEP_LIVE; null for KEEP and IGNORE. */
    val captureClass: CaptureClass? = null,
    /** Set for IGNORE only. */
    val ignoreReason: CaptureIgnoreReason? = null,
) {
    companion object {
        val KEEP = CaptureVerdict(CaptureDisposition.KEEP)
        fun count(c: CaptureClass) = CaptureVerdict(CaptureDisposition.COUNT_ONLY, c)
        fun ignore(r: CaptureIgnoreReason) = CaptureVerdict(CaptureDisposition.IGNORE, ignoreReason = r)
    }
}

/**
 * The fields of a StatusBarNotification the classifier reads, as plain values (testable without Android). [title] and
 * [text] are what the listener reads for a notification (big text over text, the latest chat message), trimmed. They
 * are read in memory only; nothing here is stored.
 */
data class CaptureInput(
    val packageName: String,
    val isOngoing: Boolean,
    val flags: Int,
    val category: String?,
    val title: String,
    val text: String,
    val appName: String = packageName,
    val sender: String? = null,
    val isGroupConversation: Boolean = false,
    val appCategoryHint: Int = -1,
    val postedAt: Long = 0L,
) {
    companion object {
        // android.app.Notification values (the equivalence test checks they match), so this file needs no Android.
        const val FLAG_ONGOING_EVENT = 0x00000002
        const val FLAG_NO_CLEAR = 0x00000020
        const val FLAG_FOREGROUND_SERVICE = 0x00000040
        const val FLAG_GROUP_SUMMARY = 0x00000200
        const val CATEGORY_TRANSPORT = "transport"
        const val CATEGORY_PROGRESS = "progress"
        const val CATEGORY_SERVICE = "service"
        const val CATEGORY_SYSTEM = "sys"
    }
}

/**
 * First match wins:
 *  1. Riyo's own notification → IGNORE (OWN);  2. capture paused → IGNORE (PAUSED);
 *  3. group summary → GROUP_SUMMARY;  4. transport (media) → MEDIA;  5. progress → PROGRESS;
 *  6. foreground service, or the service/system category → SERVICE_SYSTEM;
 *  7. ongoing, and the event extractor (on the system Space) recognises a delivery, ride or travel change → KEEP_LIVE;
 *  8. any other ongoing → ONGOING_UNCLASSIFIED;  9. no title and no text → EMPTY;  10. KEEP.
 * KEEP is exactly what the listener captures today (CaptureEquivalenceTest). User rules and Space overrides are not
 * read, so the verdict does not depend on them; "Don't collect" stays where it is, at ingest.
 */
class CaptureClassifier(
    private val processor: NotificationProcessor = NotificationProcessor(),
    private val classifier: NotificationClassifier = RuleBasedClassifier(),
) {
    fun classify(input: CaptureInput, ownPackage: String, paused: Boolean): CaptureVerdict {
        val f = input.flags
        return when {
            input.packageName == ownPackage -> CaptureVerdict.ignore(CaptureIgnoreReason.OWN)
            paused -> CaptureVerdict.ignore(CaptureIgnoreReason.PAUSED)
            f and CaptureInput.FLAG_GROUP_SUMMARY != 0 -> CaptureVerdict.count(CaptureClass.GROUP_SUMMARY)
            input.category == CaptureInput.CATEGORY_TRANSPORT -> CaptureVerdict.count(CaptureClass.MEDIA)
            input.category == CaptureInput.CATEGORY_PROGRESS -> CaptureVerdict.count(CaptureClass.PROGRESS)
            f and CaptureInput.FLAG_FOREGROUND_SERVICE != 0 || input.category == CaptureInput.CATEGORY_SERVICE ||
                input.category == CaptureInput.CATEGORY_SYSTEM -> CaptureVerdict.count(CaptureClass.SERVICE_SYSTEM)
            input.isOngoing -> if (isLiveEvent(input)) CaptureVerdict(CaptureDisposition.KEEP_LIVE, CaptureClass.KEEP_LIVE)
                else CaptureVerdict.count(CaptureClass.ONGOING_UNCLASSIFIED)
            input.title.isBlank() && input.text.isBlank() -> CaptureVerdict.count(CaptureClass.EMPTY)
            else -> CaptureVerdict.KEEP
        }
    }

    /** The existing extractor on the system Space (never the user's): an order/delivery, a trip or ride, a travel change. */
    private fun isLiveEvent(input: CaptureInput): Boolean {
        if (input.title.isBlank() && input.text.isBlank()) return false
        val raw = RawNotification(
            key = "", packageName = input.packageName, appName = input.appName, title = input.title, text = input.text,
            sender = input.sender, isGroupConversation = input.isGroupConversation, androidCategory = input.category,
            appCategoryHint = input.appCategoryHint, postedAt = input.postedAt,
        )
        val space = classifier.classify(raw, TextSignals.extract(raw.title, raw.text)).category
        return processor.extractEvent(raw, space)?.type in LIVE_TYPES
    }

    companion object {
        /** There is no ORDER or TRIP type: an order is a DELIVERY, a trip a RIDE or TRAVEL_CHANGE. */
        val LIVE_TYPES = setOf(EventType.DELIVERY, EventType.RIDE, EventType.TRAVEL_CHANGE)

        /** The effective pause, as at ingest: capture runs only when processing is on and capture is not locked. */
        fun isPaused(processingEnabled: Boolean, captureLocked: Boolean): Boolean = !processingEnabled || captureLocked
    }
}
