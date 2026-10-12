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

/**
 * Why an item is IGNORE: Riyo's own notification or capture paused (counted nowhere), or a "Don't collect" app
 * (counted only as "Ignored by policy", never in the per-class table or "Skipped by the listener").
 */
enum class CaptureIgnoreReason { OWN, PAUSED, EXCLUDED }

/**
 * What the existing extractor said about a live-card candidate, content-free: the event type and, for rides and
 * deliveries, the extractor's own fixed stage label ("Driver arriving", "Trip started", "Delivery on the way",
 * "Delivered"...). Null stage for every other type (a travel change's title is the notification's own words).
 */
data class CaptureEvent(val type: EventType, val stage: String?)

data class CaptureVerdict(
    val disposition: CaptureDisposition,
    /** Set for COUNT_ONLY and KEEP_LIVE; null for KEEP and IGNORE. */
    val captureClass: CaptureClass? = null,
    /** Set for IGNORE only. */
    val ignoreReason: CaptureIgnoreReason? = null,
    /** For KEEP_LIVE and ONGOING_UNCLASSIFIED: what the extractor recognised (null: nothing). Used for distinct posts. */
    val event: CaptureEvent? = null,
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
 * First match wins (OWNER-CAPTURE-RULINGS-2; S1-A and S1-B of OWNER-S1-APPROVAL-1012):
 *  1. Riyo's own notification → IGNORE (OWN);  2. capture paused → IGNORE (PAUSED);
 *  3. "Don't collect" app → IGNORE (EXCLUDED; decided by package, before any content is read);
 *  4. group summary → GROUP_SUMMARY;  5. transport (media) → MEDIA;
 *  6. a live-card candidate (ongoing, or marked foreground-service, or category progress) that the existing extractor,
 *     on the system Space, recognises as a delivery, ride or travel change → KEEP_LIVE;
 *  7. progress → PROGRESS;  8. foreground service, or the service/system category → SERVICE_SYSTEM;
 *  9. any other ongoing → ONGOING_UNCLASSIFIED;  10. no title and no text → EMPTY;  11. KEEP.
 * KEEP is exactly what the listener captures today (CaptureEquivalenceTest): the order only changes labels among
 * skipped items. A non-ongoing item with only the service/system category is not a candidate (the ruling names the
 * foreground-service and progress markings). User rules and Space overrides are not read.
 */
class CaptureClassifier(
    private val processor: NotificationProcessor = NotificationProcessor(),
    private val classifier: NotificationClassifier = RuleBasedClassifier(),
) {
    fun classify(input: CaptureInput, ownPackage: String, paused: Boolean, excluded: Boolean = false): CaptureVerdict {
        gate(input.packageName, ownPackage, paused, excluded)?.let { return it }
        val f = input.flags
        val fgs = f and CaptureInput.FLAG_FOREGROUND_SERVICE != 0
        val progress = input.category == CaptureInput.CATEGORY_PROGRESS
        if (f and CaptureInput.FLAG_GROUP_SUMMARY != 0) return CaptureVerdict.count(CaptureClass.GROUP_SUMMARY)
        if (input.category == CaptureInput.CATEGORY_TRANSPORT) return CaptureVerdict.count(CaptureClass.MEDIA)
        val event = if (input.isOngoing || fgs || progress) recognise(input) else null
        return when {
            event != null && event.type in LIVE_TYPES -> CaptureVerdict(CaptureDisposition.KEEP_LIVE, CaptureClass.KEEP_LIVE, event = event)
            progress -> CaptureVerdict.count(CaptureClass.PROGRESS)
            fgs || input.category == CaptureInput.CATEGORY_SERVICE || input.category == CaptureInput.CATEGORY_SYSTEM ->
                CaptureVerdict.count(CaptureClass.SERVICE_SYSTEM)
            input.isOngoing -> CaptureVerdict(CaptureDisposition.COUNT_ONLY, CaptureClass.ONGOING_UNCLASSIFIED, event = event)
            input.title.isBlank() && input.text.isBlank() -> CaptureVerdict.count(CaptureClass.EMPTY)
            else -> CaptureVerdict.KEEP
        }
    }

    /** The existing extractor on the system Space (never the user's). Hidden content is never recognised (extractor rule). */
    private fun recognise(input: CaptureInput): CaptureEvent? {
        if (input.title.isBlank() && input.text.isBlank()) return null
        val raw = RawNotification(
            key = "", packageName = input.packageName, appName = input.appName, title = input.title, text = input.text,
            sender = input.sender, isGroupConversation = input.isGroupConversation, androidCategory = input.category,
            appCategoryHint = input.appCategoryHint, postedAt = input.postedAt,
        )
        val space = classifier.classify(raw, TextSignals.extract(raw.title, raw.text)).category
        val e = processor.extractEvent(raw, space) ?: return null
        return CaptureEvent(e.type, e.title.takeIf { e.type == EventType.RIDE || e.type == EventType.DELIVERY })
    }

    companion object {
        /** There is no ORDER or TRIP type: an order is a DELIVERY, a trip a RIDE or TRAVEL_CHANGE. */
        val LIVE_TYPES = setOf(EventType.DELIVERY, EventType.RIDE, EventType.TRAVEL_CHANGE)

        /** The effective pause, as at ingest: capture runs only when processing is on and capture is not locked. */
        fun isPaused(processingEnabled: Boolean, captureLocked: Boolean): Boolean = !processingEnabled || captureLocked

        /** Rules 1-3: needs only the package (no title or text is read). Null: classify the content next. */
        fun gate(packageName: String, ownPackage: String, paused: Boolean, excluded: Boolean): CaptureVerdict? = when {
            packageName == ownPackage -> CaptureVerdict.ignore(CaptureIgnoreReason.OWN)
            paused -> CaptureVerdict.ignore(CaptureIgnoreReason.PAUSED)
            excluded -> CaptureVerdict.ignore(CaptureIgnoreReason.EXCLUDED)
            else -> null
        }
    }
}

/**
 * Distinct posts for the per-class table (owner ruling OWNER-S1-DISTINCT-POSTS-1012, refining O3 "every post").
 *
 * DEFINITION. A post is one live callback for a notification the listener skips, identified by its notification key.
 * Its fingerprint is content-free: for KEEP_LIVE and ONGOING_UNCLASSIFIED, (class, event type, event stage) as the
 * existing extractor reports them (stage only for rides and deliveries, from the extractor's fixed labels); for
 * GROUP_SUMMARY, MEDIA, PROGRESS, SERVICE_SYSTEM and EMPTY, the class alone. Titles and texts are not part of it: a
 * countdown ("4 min" to "3 min") or a percentage is not meaningful unless it changes the class or the extracted event.
 *  - A distinct post is a callback for a key with no entry here (new, removed since, or dropped), or one whose extracted
 *    event (type, stage) is present and differs from the one last counted for that key.
 *  - An update is any other callback for a known key.
 * RULES. (1) A distinct post adds one to its class, on the day it was posted. (2) An identical re-delivery adds nothing.
 * (3) A timer-only or progress-only update (same class, same event) adds nothing. (4) A meaningful live-card update (a
 * new extracted event or stage, e.g. "Driver arriving" to "Trip started", "Delivery on the way" to "Delivered") is a
 * distinct post. (5) A class change with no new event (an ongoing item becomes a foreground service; a card loses
 * recognition because its content is hidden, or regains it) moves the count: one off the old class, one on the new, on
 * the day of the original count, never below zero. If the original count was on an earlier day, the new class is
 * counted on the new day and the earlier day is left as it was.
 * "Skipped by the listener" (daily_stats.filteredAtSource) still counts every live callback, so per day the class sum
 * is at most that counter, equal when nothing was re-delivered.
 * LIMITATIONS (for review). In memory only: a process restart forgets every key, so the first live callback after it
 * counts as new. The reconnect backfill is never counted and does not fill this cache. Bounded to [maxEntries] keys,
 * least recently used dropped first: a dropped key's next callback counts as new (overcount). An app that reuses one key
 * for genuinely different notifications with the same fingerprint is undercounted; so is an ongoing item whose words
 * change with no change of class or event (a new message in an ongoing chat; a second reschedule on the same travel
 * card, since travel changes carry no stage). A key the listener captures (KEEP) is not tracked here.
 *
 * REPROCESSING. Each entry also keeps a 64-bit hash of the classified fields (package, flags, category, title, text,
 * sender, group flag, app name, app category); an update with the same hash reuses the verdict without running the
 * extractor. Entries hold hashes, classes and event types only, never title or text; nothing here is persisted or logged.
 */
class CaptureVerdictCache(private val classifier: CaptureClassifier, private val maxEntries: Int = 256) {
    sealed interface TallyChange {
        data object None : TallyChange
        data class Add(val captureClass: CaptureClass) : TallyChange
        data class Move(val from: CaptureClass, val to: CaptureClass, val day: String) : TallyChange
    }
    data class Outcome(val verdict: CaptureVerdict, val reused: Boolean, val change: TallyChange)

    private class Entry(var fieldsHash: Long, var verdict: CaptureVerdict, var countedClass: CaptureClass?, var countedEvent: CaptureEvent?, var countedDay: String?)

    private val entries = object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?): Boolean = size > maxEntries
    }

    val size: Int get() = synchronized(entries) { entries.size }

    /** Android removed the notification: a later post under [key] is a new post. */
    fun forget(key: String) { synchronized(entries) { entries.remove(key) } }

    /** Classify one skipped live post (after the package-only gate) and say what it changes in the tally for [day]. */
    fun classify(key: String, input: CaptureInput, ownPackage: String, day: String): Outcome {
        val hash = fieldsHash(input)
        // N3: reuse and the count decision are one step under one lock. Same fields as the entry: reuse and decide now.
        synchronized(entries) { entries[key]?.takeIf { it.fieldsHash == hash }?.let { return commit(key, hash, it.verdict, true, day) } }
        // Otherwise run the extractor outside the lock, then commit with a re-check: if another callback classified the
        // same fields meanwhile, its verdict is reused (identical by determinism) and the decision sees its count.
        val computed = classifier.classify(input, ownPackage, paused = false)
        synchronized(entries) {
            val again = entries[key]?.takeIf { it.fieldsHash == hash }?.verdict
            return commit(key, hash, again ?: computed, again != null, day)
        }
    }

    /** Called with the lock held: record [verdict] for [key] and decide Add / Move / None. */
    private fun commit(key: String, hash: Long, verdict: CaptureVerdict, reused: Boolean, day: String): Outcome {
        run {
            val e = entries[key]
            val cls = verdict.captureClass
            if (cls == null) {
                // Not a counted class (does not happen for a post the listener skips): remember the verdict only.
                if (e == null) entries[key] = Entry(hash, verdict, null, null, null) else { e.fieldsHash = hash; e.verdict = verdict }
                return Outcome(verdict, reused, TallyChange.None)
            }
            val event = verdict.event
            if (e == null || e.countedClass == null) {
                entries[key] = Entry(hash, verdict, cls, event, day)
                return Outcome(verdict, reused, TallyChange.Add(cls))
            }
            e.fieldsHash = hash
            e.verdict = verdict
            val counted = e.countedClass!!
            val change = when {
                event != null && event != e.countedEvent -> {                         // rule 4: a new event or stage
                    e.countedClass = cls; e.countedEvent = event; e.countedDay = day
                    TallyChange.Add(cls)
                }
                cls != counted -> {                                                    // rule 5: reclassified, same event
                    e.countedClass = cls
                    if (e.countedDay == day) TallyChange.Move(counted, cls, day) else { e.countedDay = day; TallyChange.Add(cls) }
                }
                else -> TallyChange.None                                               // rules 2 and 3
            }
            return Outcome(verdict, reused, change)
        }
    }

    private fun fieldsHash(i: CaptureInput): Long {
        var h = -0x340d631b7bdddcdbL                                                   // FNV-1a, 64 bit
        fun mix(s: String?) {
            if (s == null) h = (h xor 0x01L) * 0x100000001b3L else for (ch in s) h = (h xor ch.code.toLong()) * 0x100000001b3L
            h = (h xor 0x1FL) * 0x100000001b3L                                         // field separator
        }
        mix(i.packageName); mix(i.flags.toString()); mix(i.category); mix(i.title); mix(i.text); mix(i.sender)
        mix(if (i.isGroupConversation) "g" else "-"); mix(i.appName); mix(i.appCategoryHint.toString())
        return h
    }
}
