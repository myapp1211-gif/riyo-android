package com.riyo.app.domain.engine

import com.riyo.app.domain.model.RiyoNotification
import java.time.Instant
import java.time.ZoneId

/*
 * Phase 5A — THE LEDGER. Notifications are kept for a few days (retention); what they MEANT is kept
 * longer, content-free:
 * - LedgerEvent: one real-world event (a parcel, a ride, a trip, a payment, a meeting) with its
 *   latest stage, its app and its times. Never text, amounts, order numbers or names.
 * - SourceDay: for one source (a person, a chat or an app) on one day, how many notifications came
 *   and the explicit feedback on them (Contract v4 Decision 8: 👍/Pin and Not important/👎 only). Worth It reads these.
 * Pure merge logic; the repository stores the rows.
 */

data class LedgerEvent(
    val id: Long = 0,
    val kind: EventKind,
    val stage: EventStage,
    val packageName: String,
    val appName: String,
    val startedAt: Long,
    val updatedAt: Long,
    val updates: Int,
    val done: Boolean,
    /** Notification ids already counted (bounded), so the event is followed across syncs and retention. */
    val memberIds: Set<Long>,
)

data class SourceDay(
    val day: String,
    /** Stable source key (see [RelevanceModel.senderKey] / [RelevanceModel.appKey]). */
    val source: String,
    val packageName: String,
    val appName: String,
    /** What the user sees: a masked person or chat name, or the app name. */
    val label: String,
    val isPerson: Boolean,
    val received: Int,
    /** Explicit positives: 👍 or Pin. */
    val mattered: Int,
    /** Explicit negatives: Not important or 👎. */
    val notImportant: Int = 0,
)

object Ledger {
    private const val MAX_MEMBERS = 60

    /**
     * Merge the events Riyo can see now into the ledger. An event already in the ledger is found by
     * any shared notification id; its update count only grows (older notifications may have been
     * removed by retention). Returns the rows to write (new ones have id 0).
     */
    fun mergeEvents(existing: List<LedgerEvent>, items: List<RiyoNotification>): List<LedgerEvent> {
        val threads = EventThreads.link(items).values.distinctBy { it.key }
        return threads.mapNotNull { t ->
            val ids = t.items.map { it.id }.toSet()
            val old = existing.firstOrNull { e -> e.memberIds.any { it in ids } }
            val newIds = ids - (old?.memberIds ?: emptySet())
            if (old != null && newIds.isEmpty() && old.stage == t.stage) return@mapNotNull null    // nothing new
            LedgerEvent(
                id = old?.id ?: 0,
                kind = t.kind,
                stage = t.stage,
                packageName = t.latest.packageName,
                appName = t.latest.appName,
                startedAt = minOf(old?.startedAt ?: Long.MAX_VALUE, t.items.first().postedAt),
                updatedAt = maxOf(old?.updatedAt ?: 0L, t.latest.postedAt),
                updates = (old?.updates ?: 0) + newIds.size,
                done = t.isComplete,
                memberIds = ((old?.memberIds ?: emptySet()) + ids).sorted().takeLast(MAX_MEMBERS).toSet(),
            )
        }
    }

    /**
     * Contract v4 Decision 8: explicit evidence only. Positive = 👍 or Pin; negative = Not important or 👎.
     * Taps, swipes, clears, app visits, Handled and untouched items never count.
     */
    fun mattered(n: RiyoNotification): Boolean = n.feedback > 0 || n.isPinned
    fun notImportant(n: RiyoNotification): Boolean = n.feedback < 0

    /**
     * Per source per day. A day that retention has partly removed must never shrink what was recorded,
     * so counts only grow ([keep] merges with what is stored).
     */
    fun sourceDays(items: List<RiyoNotification>, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<SourceDay> =
        items.filter { !it.isDemo }.groupBy { Instant.ofEpochMilli(it.postedAt).atZone(zone).toLocalDate().toString() }
            .flatMap { (day, list) ->
                // Contract v4 Decision 5: a sender or chat is kept only as a device-local salted hash; apps by package.
                // Only a human or a human group is a per-person row; an app's title, a business or an unknown "who" counts
                // under its app (entity boundary, product decision 2026-10-04).
                list.groupBy { n -> RelevanceModel.senderKey(n)?.takeIf { Senders.kind(n).isPeople }?.let { k -> com.riyo.app.data.local.IdHash.of(k) } ?: RelevanceModel.appKey(n) }.map { (key, ns) ->
                    val lead = ns.maxBy { it.postedAt }
                    val person = com.riyo.app.data.local.IdHash.isHashed(key)
                    SourceDay(day, key, lead.packageName, lead.appName,
                        if (person) PrivacyPresentationPolicy.identity(lead, hide = false) else lead.appName, person,
                        ns.size, ns.count { mattered(it) }, ns.count { notImportant(it) })
                }
            }

    /**
     * [received] never shrinks (retention removing content must not erase that it came). Explicit feedback follows the
     * CURRENT state (Contract v4 Decision 8): a withdrawn 👍 or Not important stops counting. Only items retention has
     * already removed keep what they contributed, so a count is the fresh count plus at most one per removed item.
     */
    fun keep(stored: SourceDay?, fresh: SourceDay): SourceDay {
        if (stored == null) return fresh
        val removed = (stored.received - fresh.received).coerceAtLeast(0)
        return fresh.copy(
            received = maxOf(stored.received, fresh.received),
            mattered = minOf(stored.mattered, fresh.mattered + removed).coerceAtLeast(fresh.mattered),
            notImportant = minOf(stored.notImportant, fresh.notImportant + removed).coerceAtLeast(fresh.notImportant),
        )
    }
}
