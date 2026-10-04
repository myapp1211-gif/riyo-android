package com.riyo.app.data.local

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Freeze §28.2: "a fact and its intent to publish become durable together, or not at all."
 *
 * Each trigger adds an outbox entry in the same SQLite transaction as the Phase 1 write that changed an evidence source,
 * so a crash can never keep the fact and lose the work (or the reverse). No Phase 1 code path changes. Entries are keys
 * only (one pending entry per unit), never content.
 *
 * Never `INSERT OR IGNORE` here: SQLite lets the outer statement's conflict policy override a trigger's, and Room writes
 * with `INSERT OR ABORT`, so a unit already queued would abort the Phase 1 write itself. `WHERE NOT EXISTS` never conflicts.
 *
 * Erase Everything clears tables in entity order; the outbox is declared after every Phase 1 table, so entries these
 * triggers add while Phase 1 tables are being cleared are cleared with it (EvidenceRepositoryTest).
 */
object EvidenceTriggers {
    private const val NOW_MS = "CAST(strftime('%s','now') AS INTEGER) * 1000"

    /**
     * Queues the unit, or wakes it if it is already queued but only waiting for an unfinished window to end (attempts = 0):
     * a new fact for a finished window must not wait for that. A unit backing off after a failure (attempts > 0) keeps its
     * backoff.
     */
    private fun enqueue(key: String, kind: String) =
        "INSERT INTO evidence_outbox(workKey, kind, enqueuedAt, attempts, nextAttemptAt, lastError) SELECT $key, '$kind', $NOW_MS, 0, 0, NULL " +
            "WHERE NOT EXISTS (SELECT 1 FROM evidence_outbox WHERE workKey = $key); " +
            "UPDATE evidence_outbox SET nextAttemptAt = 0 WHERE workKey = $key AND attempts = 0 AND nextAttemptAt > 0;"

    /** UTC-hour unit of a notification; the processor maps it onto the local-hour windows it overlaps. */
    private fun notifUnit(row: String) = "'dio:notif:' || ($row.postedAt / 3600000)"

    val STATEMENTS: List<String> = listOf(
        "CREATE TRIGGER IF NOT EXISTS ev_notifications_ai AFTER INSERT ON notifications WHEN NEW.isDemo = 0 BEGIN ${enqueue(notifUnit("NEW"), "DIO_NOTIF")} END",
        "CREATE TRIGGER IF NOT EXISTS ev_notifications_au AFTER UPDATE OF priorityLevel ON notifications WHEN NEW.isDemo = 0 BEGIN ${enqueue(notifUnit("NEW"), "DIO_NOTIF")} END",
        "CREATE TRIGGER IF NOT EXISTS ev_notifications_ad AFTER DELETE ON notifications WHEN OLD.isDemo = 0 BEGIN ${enqueue(notifUnit("OLD"), "DIO_NOTIF")} END",
        "CREATE TRIGGER IF NOT EXISTS ev_event_ledger_ai AFTER INSERT ON event_ledger BEGIN ${enqueue("'dio:ledger'", "DIO_LEDGER")} END",
        "CREATE TRIGGER IF NOT EXISTS ev_event_ledger_au AFTER UPDATE ON event_ledger BEGIN ${enqueue("'dio:ledger'", "DIO_LEDGER")} END",
        "CREATE TRIGGER IF NOT EXISTS ev_event_ledger_ad AFTER DELETE ON event_ledger BEGIN ${enqueue("'dio:ledger'", "DIO_LEDGER")} END",
        "CREATE TRIGGER IF NOT EXISTS ev_usage_sessions_ai AFTER INSERT ON usage_sessions BEGIN ${enqueue("'fio:usage'", "FIO_USAGE")} END",
        "CREATE TRIGGER IF NOT EXISTS ev_usage_sessions_ad AFTER DELETE ON usage_sessions BEGIN ${enqueue("'fio:usage'", "FIO_USAGE")} END",
        "CREATE TRIGGER IF NOT EXISTS ev_usage_days_ai AFTER INSERT ON usage_days BEGIN ${enqueue("'fio:usage'", "FIO_USAGE")} END",
        "CREATE TRIGGER IF NOT EXISTS ev_usage_days_au AFTER UPDATE ON usage_days BEGIN ${enqueue("'fio:usage'", "FIO_USAGE")} END",
        "CREATE TRIGGER IF NOT EXISTS ev_lio_memories_ai AFTER INSERT ON lio_memories BEGIN ${enqueue("'lio:moment:' || NEW.id", "LIO_MOMENT")} END",
        "CREATE TRIGGER IF NOT EXISTS ev_lio_memories_au AFTER UPDATE ON lio_memories BEGIN ${enqueue("'lio:moment:' || NEW.id", "LIO_MOMENT")} END",
        "CREATE TRIGGER IF NOT EXISTS ev_lio_memories_ad AFTER DELETE ON lio_memories BEGIN ${enqueue("'lio:moment:' || OLD.id", "LIO_MOMENT")} END",
        "CREATE TRIGGER IF NOT EXISTS ev_blind_periods_ai AFTER INSERT ON blind_periods BEGIN ${enqueue("'coverage:dio'", "COVERAGE")} END",
        "CREATE TRIGGER IF NOT EXISTS ev_blind_periods_au AFTER UPDATE ON blind_periods BEGIN ${enqueue("'coverage:dio'", "COVERAGE")} END",
        "CREATE TRIGGER IF NOT EXISTS ev_blind_periods_ad AFTER DELETE ON blind_periods BEGIN ${enqueue("'coverage:dio'", "COVERAGE")} END",
    )

    private val NAMES = STATEMENTS.map { it.removePrefix("CREATE TRIGGER IF NOT EXISTS ").substringBefore(' ') }

    /** Idempotent: run on every open (fresh installs, upgrades, tests). Dropped first, so a changed definition always applies. */
    fun install(db: SupportSQLiteDatabase) {
        NAMES.forEach { db.execSQL("DROP TRIGGER IF EXISTS $it") }
        STATEMENTS.forEach(db::execSQL)
    }
}
