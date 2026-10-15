package com.riyo.app.domain.engine.dio.archive

import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.EventPhase
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.engine.History
import com.riyo.app.domain.engine.HistoryFilter
import com.riyo.app.domain.engine.LedgerEvent
import com.riyo.app.domain.engine.dio.situations.DioPlace
import com.riyo.app.domain.engine.dio.situations.DioSituations
import com.riyo.app.domain.model.RiyoNotification
import java.time.ZoneId

/*
 * DIO PROTOTYPE — ARCHIVE read-model (stream stca; OWNER-DIO-PROTOTYPE-1015 "Archive = settled situations and threads
 * within the existing retention"; PROPOSED; AM-5).
 *
 * Read-only, no new storage, no retention change. Three real sources:
 *   1. event threads that reached their last stage (EventThreads.link over stored notifications, within retention);
 *   2. earlier real-world events from the content-free event ledger (kind, stage, app, dates; 90 days), done only,
 *      and only those not already shown from (1);
 *   3. the History filters (Handled / Not important / Expired / Kept quiet) as counts, with History as the place to look.
 * "Handled" is only what the user marked (stored state, History.matches); passive dispositions are never called handled
 * (V4:78). A finish is Riyo's reading of the notification (D6), shown as the stage, never "Finished" (W-49 BLOCKED).
 */

data class DioArchived(
    val key: String,
    /** Riyo's label for the kind ("Package delivery"). */
    val title: String,
    /** The stage it ended at, as read ("Delivered", "Cancelled"). */
    val stage: String,
    val appName: String,
    val place: DioPlace?,
    /** When its last update was recorded. */
    val at: Long,
    val whenLine: String,
    val updates: Int,
    val eventKind: EventKind,
    /** Detail route key when its notifications are still kept; null for a ledger-only event. */
    val situationKey: String?,
    val leadId: Long?,
    val cancelled: Boolean,
)

data class DioArchiveCount(val filter: HistoryFilter, val count: Int)

data class DioArchiveModel(
    /** Ended event threads whose notifications Riyo still keeps, newest first. */
    val settled: List<DioArchived>,
    /** Earlier ended events from the event ledger (no notifications kept any more), newest first. */
    val earlier: List<DioArchived>,
    val counts: List<DioArchiveCount>,
    val retentionDays: Int,
)

object DioArchive {
    /** How long the content-free event ledger is kept (Retention.kt; V4 retention table). */
    const val LEDGER_DAYS = 90

    fun of(
        all: List<RiyoNotification>,
        ledger: List<LedgerEvent>,
        now: Long,
        zone: ZoneId,
        retentionDays: Int,
        place: (RiyoNotification) -> DioPlace?,
    ): DioArchiveModel {
        val threads = EventThreads.link(all).values.distinctBy { it.key }
            .filter { it.kind != EventKind.TRANSACTION && it.isComplete && it.latest.postedAt <= now }
        val settled = threads.map { t ->
            DioArchived(DioSituations.eventKey(t), t.kind.label, t.stage.label, t.latest.appName, place(t.latest), t.latest.postedAt,
                ended(t.latest.postedAt, now, zone), t.updates, t.kind, DioSituations.eventKey(t), t.latest.id,
                cancelled = t.stage.phase != EventPhase.COMPLETED)
        }.sortedByDescending { it.at }

        val kept = all.map { it.id }.toSet()
        val earlier = ledger.asSequence()
            .filter { it.done && it.kind != EventKind.TRANSACTION }
            .filter { now - it.updatedAt in 0..LEDGER_DAYS * DAY }
            .filter { e -> e.memberIds.none { it in kept } }                 // not already shown from stored notifications
            .sortedByDescending { it.updatedAt }
            .map { e ->
                DioArchived("l:${e.id}", e.kind.label, e.stage.label, e.appName, null, e.updatedAt, ended(e.updatedAt, now, zone), e.updates,
                    e.kind, null, null, cancelled = e.stage.phase != EventPhase.COMPLETED)
            }.toList()

        val counts = listOf(HistoryFilter.HANDLED, HistoryFilter.NOT_IMPORTANT, HistoryFilter.EXPIRED, HistoryFilter.KEPT_QUIET)
            .map { f -> DioArchiveCount(f, all.count { History.matches(it, f, now) }) }
        return DioArchiveModel(settled, earlier, counts, retentionDays)
    }

    /** "Last update 2:41 PM" / "Last update yesterday" / "Last update on 3 Oct". */
    private fun ended(at: Long, now: Long, zone: ZoneId): String = DioSituations.lastUpdate(at, now, zone)

    /**
     * The retention window in Riyo's existing words (SignalUi.kt:154 "Riyo keeps notifications for {n} days";
     * PrivacyCenterScreen.kt:66 "then deleted automatically"; Ledger.kt / Retention.kt: event ledger 90 days, content-free).
     */
    fun retentionLine(retentionDays: Int): String {
        val d = retentionDays.coerceIn(1, 30)
        return "Riyo keeps notifications for $d day${if (d == 1) "" else "s"}, then deletes them automatically. " +
            "Real-world events are kept for $LEDGER_DAYS days as a record without content: kind, stage, app and dates."
    }

    fun strings(a: DioArchived): List<String> = listOfNotNull(a.title, a.stage, a.appName, a.place?.label, a.whenLine)

    private const val DAY = 86_400_000L
}
