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

    /**
     * Tables created later with their own ID from the start (Gate 4: Relationship Intentions; Gate 5: Rituals; Lio Stage 1A:
     * collections; signed RIO Amendment A: circles). For `rio_circles` the uid is the stable key its memberships point at, not a
     * sync step: circles are class A, device only and never a sync candidate (the owner's C-Q11), as `collection` is.
     */
    val LATER = listOf("relationship_intentions", "relationship_anchors", "collection", "rio_circles")

    private fun exists(db: SupportSQLiteDatabase, t: String) =
        db.query("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?", arrayOf(t)).use { it.moveToFirst() }

    /** A random UUID v4 in SQL (lower-case hex, version 4, variant 8–b). */
    const val UUID_V4 = "lower(hex(randomblob(4))) || '-' || lower(hex(randomblob(2))) || '-4' || substr(lower(hex(randomblob(2))), 2) || '-' || " +
        "substr('89ab', 1 + (abs(random()) % 4), 1) || substr(lower(hex(randomblob(2))), 2) || '-' || lower(hex(randomblob(6)))"

    private fun columns(db: SupportSQLiteDatabase, t: String): List<String> =
        db.query("PRAGMA table_info(`$t`)").use { c -> generateSequence { if (c.moveToNext()) c.getString(c.getColumnIndexOrThrow("name")) else null }.toList() }

    /**
     * The keep-trigger must be safe whatever PRAGMA recursive_triggers says (0.56.0: with it ON, as in the phone's SQLCipher, the old
     * "restore the uid with an UPDATE of uid" trigger re-fired itself until "too many levels of trigger recursion"). So it is BEFORE
     * the update, and when the uid would change it applies the same update to every OTHER column (an UPDATE that does not set uid
     * cannot fire an UPDATE OF uid trigger) and then RAISE(IGNORE) drops the original row update. Result: the other columns change
     * as the caller asked, the uid never does, and there is no recursion in either pragma setting.
     */
    private fun statements(db: SupportSQLiteDatabase, t: String): List<String> {
        val others = columns(db, t).filter { it != "uid" }
        val set = others.joinToString(", ") { "`$it` = NEW.`$it`" }
        val keepBody = if (set.isEmpty()) "SELECT RAISE(IGNORE);" else "UPDATE `$t` SET $set WHERE rowid = OLD.rowid; SELECT RAISE(IGNORE);"
        return listOf(
            "CREATE TRIGGER IF NOT EXISTS uid_${t}_ai AFTER INSERT ON `$t` WHEN NEW.uid = '' BEGIN UPDATE `$t` SET uid = $UUID_V4 WHERE rowid = NEW.rowid; END",
            "CREATE TRIGGER IF NOT EXISTS uid_${t}_keep BEFORE UPDATE OF uid ON `$t` WHEN OLD.uid != '' AND NEW.uid != OLD.uid BEGIN $keepBody END",
        )
    }

    /** Idempotent: run on every open (fresh installs, upgrades, tests). Dropped first, so a changed definition always applies. */
    fun install(db: SupportSQLiteDatabase) {
        (TABLES + LATER).filter { exists(db, it) }.forEach { t ->
            db.execSQL("DROP TRIGGER IF EXISTS uid_${t}_ai"); db.execSQL("DROP TRIGGER IF EXISTS uid_${t}_keep")
            statements(db, t).forEach(db::execSQL)
        }
    }
}
