package com.riyo.app.data.local

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * M1 (docs/M1_CLOUD_READY_SEMANTICS.md): every future-syncable record gets a random, content-free global ID (UUID v4) that
 * never changes. The app gives it at creation (UUID.randomUUID, default on the entity); the database fills any blank one on
 * insert, and keeps it on update, so a
 * full-row update from code that does not know the ID cannot wipe it. Evidence and link IDs are untouched (G-01–G-04).
 */
object IdentityTriggers {
    /** The M1 set: exactly the tables migration 21 → 22 gave an ID. Never change it (that migration loops over it). */
    val TABLES = listOf("lio_memories", "user_labels", "people", "life_moments", "behaviour_goals", "behaviour_experiments", "rules", "reminders")

    /** Tables created later with their own ID from the start (Gate 4: Relationship Intentions; Gate 5: Rituals). */
    val LATER = listOf("relationship_intentions", "relationship_anchors")

    private fun exists(db: SupportSQLiteDatabase, t: String) =
        db.query("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?", arrayOf(t)).use { it.moveToFirst() }

    /** A random UUID v4 in SQL (lower-case hex, version 4, variant 8–b). */
    const val UUID_V4 = "lower(hex(randomblob(4))) || '-' || lower(hex(randomblob(2))) || '-4' || substr(lower(hex(randomblob(2))), 2) || '-' || " +
        "substr('89ab', 1 + (abs(random()) % 4), 1) || substr(lower(hex(randomblob(2))), 2) || '-' || lower(hex(randomblob(6)))"

    private fun statements(t: String) = listOf(
        "CREATE TRIGGER IF NOT EXISTS uid_${t}_ai AFTER INSERT ON `$t` WHEN NEW.uid = '' BEGIN UPDATE `$t` SET uid = $UUID_V4 WHERE rowid = NEW.rowid; END",
        "CREATE TRIGGER IF NOT EXISTS uid_${t}_keep AFTER UPDATE OF uid ON `$t` WHEN OLD.uid != '' AND NEW.uid != OLD.uid BEGIN UPDATE `$t` SET uid = OLD.uid WHERE rowid = NEW.rowid; END",
    )

    /** Idempotent: run on every open (fresh installs, upgrades, tests). Dropped first, so a changed definition always applies. */
    fun install(db: SupportSQLiteDatabase) {
        (TABLES + LATER).filter { exists(db, it) }.forEach { t ->
            db.execSQL("DROP TRIGGER IF EXISTS uid_${t}_ai"); db.execSQL("DROP TRIGGER IF EXISTS uid_${t}_keep")
            statements(t).forEach(db::execSQL)
        }
    }
}
