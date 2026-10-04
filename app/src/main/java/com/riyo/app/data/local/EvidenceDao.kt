package com.riyo.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert

/** Phase 2A storage access. Every delete is physical (secure_delete is on). */
@Dao
interface EvidenceDao {
    // ------------------------------------------------------------------ evidence (append-only, versioned)
    @Query("SELECT * FROM evidence_items WHERE id = :id ORDER BY version DESC LIMIT 1")
    suspend fun latest(id: String): EvidenceItemEntity?

    @Query("SELECT * FROM evidence_items WHERE lifecycle = 'ACTIVE' ORDER BY start, id")
    suspend fun active(): List<EvidenceItemEntity>

    @Query("SELECT * FROM evidence_items WHERE lifecycle = 'ACTIVE' AND domain = :domain ORDER BY start, id")
    suspend fun activeIn(domain: String): List<EvidenceItemEntity>

    @Query("SELECT * FROM evidence_items WHERE lifecycle = 'ACTIVE' AND type = :type AND start < :to AND `end` > :from ORDER BY start, id")
    suspend fun activeOfTypeBetween(type: String, from: Long, to: Long): List<EvidenceItemEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItem(item: EvidenceItemEntity)

    @Query("UPDATE evidence_items SET lifecycle = 'SUPERSEDED' WHERE id = :id AND version = :version AND lifecycle = 'ACTIVE'")
    suspend fun supersede(id: String, version: Int): Int

    @Query("UPDATE evidence_items SET lifecycle = 'TOMBSTONED', tombstoneReason = :reason, tombstonedAt = :at WHERE id = :id AND lifecycle = 'ACTIVE'")
    suspend fun tombstone(id: String, reason: String, at: Long): Int

    @Query("DELETE FROM evidence_items WHERE expiresAt IS NOT NULL AND expiresAt <= :now")
    suspend fun deleteExpired(now: Long): Int

    @Query("DELETE FROM evidence_items WHERE retention = :retention AND start < :before")
    suspend fun deleteRetainedBefore(retention: String, before: Long): Int

    @Query("DELETE FROM evidence_items WHERE lifecycle != 'ACTIVE' AND createdAt < :before")
    suspend fun deleteHistoryBefore(before: Long): Int

    @Query("DELETE FROM evidence_items WHERE consentScope = :scope")
    suspend fun deleteScope(scope: String): Int

    /** Every version of one record (a deleted Moment leaves nothing behind). */
    @Query("DELETE FROM evidence_items WHERE id = :id")
    suspend fun deleteItem(id: String)

    @Query("DELETE FROM evidence_items")
    suspend fun deleteAllItems()

    @Query("DELETE FROM coverage_intervals")
    suspend fun deleteAllCoverage()

    @Query("DELETE FROM coverage_transitions WHERE id = :id")
    suspend fun deleteTransition(id: Long)

    @Query("SELECT id FROM evidence_items WHERE lifecycle = 'ACTIVE'")
    suspend fun activeIds(): List<String>

    @Query("SELECT DISTINCT id FROM evidence_items")
    suspend fun allIds(): List<String>

    @Query("SELECT COUNT(*) FROM evidence_items WHERE lifecycle = 'ACTIVE' AND type = :type")
    suspend fun countActive(type: String): Int

    // ------------------------------------------------------------------ coverage
    @Query("SELECT * FROM coverage_intervals WHERE domain = :domain ORDER BY start")
    suspend fun coverage(domain: String): List<CoverageIntervalEntity>

    @Query("DELETE FROM coverage_intervals WHERE domain = :domain AND source = :source")
    suspend fun clearCoverage(domain: String, source: String)

    @Insert
    suspend fun insertCoverage(rows: List<CoverageIntervalEntity>)

    @Query("DELETE FROM coverage_intervals WHERE expiresAt IS NOT NULL AND expiresAt <= :now")
    suspend fun deleteExpiredCoverage(now: Long): Int

    @Query("DELETE FROM coverage_intervals WHERE retention = :retention AND `end` < :before")
    suspend fun deleteCoverageBefore(retention: String, before: Long): Int

    @Query("SELECT * FROM coverage_transitions WHERE domain = :domain AND source = :source ORDER BY at")
    suspend fun transitions(domain: String, source: String): List<CoverageTransitionEntity>

    @Query("SELECT * FROM coverage_transitions WHERE domain = :domain AND source = :source ORDER BY at DESC LIMIT 1")
    suspend fun lastTransition(domain: String, source: String): CoverageTransitionEntity?

    @Insert
    suspend fun insertTransition(row: CoverageTransitionEntity)

    @Query("DELETE FROM coverage_transitions WHERE retention = :retention AND at < :before")
    suspend fun deleteTransitionsBefore(retention: String, before: Long): Int

    // ------------------------------------------------------------------ links
    @Upsert
    suspend fun upsertLink(link: EvidenceLinkEntity)

    @Query("SELECT * FROM evidence_links WHERE state = 'LIVE'")
    suspend fun liveLinks(): List<EvidenceLinkEntity>

    @Query("SELECT * FROM evidence_links WHERE id = :id")
    suspend fun link(id: String): EvidenceLinkEntity?

    @Query("SELECT state, COUNT(*) AS n FROM evidence_links GROUP BY state")
    suspend fun linkStates(): List<StateCount>

    @Query("UPDATE evidence_links SET state = 'UNAVAILABLE', updatedAt = :at WHERE id = :id")
    suspend fun markLinkUnavailable(id: String, at: Long)

    // ------------------------------------------------------------------ outbox
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun enqueue(work: EvidenceOutboxEntity): Long

    @Query("SELECT * FROM evidence_outbox WHERE nextAttemptAt <= :now ORDER BY enqueuedAt, workKey LIMIT :limit")
    suspend fun due(now: Long, limit: Int): List<EvidenceOutboxEntity>

    @Query("DELETE FROM evidence_outbox WHERE workKey = :key")
    suspend fun done(key: String)

    @Query("UPDATE evidence_outbox SET attempts = attempts + 1, nextAttemptAt = :next, lastError = :error WHERE workKey = :key")
    suspend fun retryLater(key: String, next: Long, error: String)

    /** Not a failure: attempts are unchanged. */
    @Query("UPDATE evidence_outbox SET nextAttemptAt = :at WHERE workKey = :key")
    suspend fun deferUntil(key: String, at: Long)

    @Query("SELECT kind, COUNT(*) AS n, MAX(attempts) AS maxAttempts, MAX(lastError) AS lastError FROM evidence_outbox GROUP BY kind")
    suspend fun queueByKind(): List<QueueRow>

    @Query("DELETE FROM evidence_outbox WHERE attempts >= :maxAttempts OR enqueuedAt < :before")
    suspend fun dropStale(maxAttempts: Int, before: Long): Int

    @Query("SELECT COUNT(*) FROM evidence_outbox")
    suspend fun pending(): Int

    // ------------------------------------------------------------------ consent
    @Query("SELECT * FROM consent_registry")
    suspend fun consents(): List<ConsentEntity>

    @Upsert
    suspend fun upsertConsent(row: ConsentEntity)

    // ------------------------------------------------------------------ read-only projections of Phase 1 sources
    // Content-free columns only: no title, text, sender, amount, counterparty, place or note is ever selected.

    @Query("SELECT packageName, postedAt, priorityLevel FROM notifications WHERE isDemo = 0 AND postedAt >= :from AND postedAt < :to")
    suspend fun notificationFacts(from: Long, to: Long): List<NotificationFactRow>

    @Query("SELECT id, kind, stage, packageName, startedAt, updatedAt, updates, done FROM event_ledger")
    suspend fun ledgerFacts(): List<LedgerFactRow>

    @Query("SELECT start, `end`, kind FROM usage_sessions WHERE `end` >= :from AND start < :to")
    suspend fun usageFacts(from: Long, to: Long): List<UsageFactRow>

    @Query("SELECT day, measuredFrom, complete, updatedAt FROM usage_days")
    suspend fun usageDayFacts(): List<UsageDayFactRow>

    @Query("SELECT id, start, `end`, confirmationSource, evidenceSummary FROM lio_memories")
    suspend fun momentFacts(): List<MomentFactRow>

    @Query("SELECT id, start, `end`, confirmationSource, evidenceSummary FROM lio_memories WHERE id = :id")
    suspend fun momentFact(id: Long): MomentFactRow?

    @Query("SELECT start, `end`, reason FROM blind_periods")
    suspend fun blindFacts(): List<BlindFactRow>
}

data class StateCount(val state: String, val n: Int)
/** [lastError] is an exception class name only. */
data class QueueRow(val kind: String, val n: Int, val maxAttempts: Int, val lastError: String?)
data class NotificationFactRow(val packageName: String, val postedAt: Long, val priorityLevel: String)
data class LedgerFactRow(val id: Long, val kind: String, val stage: String, val packageName: String, val startedAt: Long, val updatedAt: Long, val updates: Int, val done: Boolean)
data class UsageFactRow(val start: Long, val end: Long, val kind: String)
data class UsageDayFactRow(val day: String, val measuredFrom: Long, val complete: Boolean, val updatedAt: Long)
/** [evidenceSummary] is the list of signal *labels* a prompt rested on (e.g. "time at a place"), never the moment's text. */
data class MomentFactRow(val id: Long, val start: Long, val end: Long, val confirmationSource: String, val evidenceSummary: String)
data class BlindFactRow(val start: Long, val end: Long?, val reason: String)
