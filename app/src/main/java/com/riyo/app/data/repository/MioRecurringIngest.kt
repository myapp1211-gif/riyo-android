package com.riyo.app.data.repository

import com.riyo.app.domain.mio.MioEvidenceGate
import com.riyo.app.domain.model.RiyoNotification
import java.time.LocalDate

/**
 * A22 (spec 5.2, addendum 6): the ONLY write path from evidence to the owner's records. A function the existing ingestion calls after
 * a notification row is stored (not a listener, not a startup step), always on the application scope inside runCatching, so an
 * exception leaves the records unchanged and never delays or fails ingestion.
 *
 *  - It first checks one cheap query: with no records it does nothing at all (no read, no match).
 *  - It resolves the payment through the M-A gate (one canonical event for the same payment seen several ways) and asks the repository
 *    to attach it. An AUTOPAY-typed alert is never a payment and never reaches the gate as one; a chat, a refund, another currency, an
 *    initiated-only payment never attach.
 *  - It writes no log line and keeps nothing of the alert but a one-way key (see MioRecurringRepository.attachObserved).
 */
class MioRecurringIngest(
    private val recurring: MioRecurringRepository,
    private val rowsBetween: suspend (from: Long, to: Long) -> List<RiyoNotification>,
    private val today: () -> LocalDate,
) {
    /** [rowId] and [postedAt] of the row just stored. */
    suspend fun onStored(rowId: Long, postedAt: Long) {
        if (recurring.recordCount() == 0) return
        val rows = rowsBetween(postedAt - WINDOW_MS, postedAt + WINDOW_MS)
        val me = rowId.toString()
        MioEvidenceGate.resolveRows(rows).events.filter { e -> e.observations.any { it.observationId == me } }.forEach { recurring.attachObserved(it, today()) }
    }

    /** Opening the Subscriptions or AutoPay section: repair a missed hook within the retained rows. Idempotent. */
    suspend fun reconcileRetained(from: Long, to: Long) {
        if (recurring.recordCount() == 0) return
        recurring.reconcile(rowsBetween(from, to), today())
    }

    private companion object { const val WINDOW_MS = 30 * 60_000L }
}
