package com.riyo.app.data.local

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Gate 5 (docs/RIO_RITUALS_CONTRACT.md §4): a Ritual may point at a Lio remembered date but never copies it. When that
 * date is deleted, by any path (one date, a person's purge, Forget all People, Erase), the reference is cleared and the
 * Ritual stays, with no date ("now and then"). Done in the database so no deletion path can forget it.
 */
object RitualTriggers {
    private const val NAME = "rio_anchor_date_gone"

    private fun ready(db: SupportSQLiteDatabase) = listOf("relationship_anchors", "life_moments").all { t ->
        db.query("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?", arrayOf(t)).use { it.moveToFirst() }
    }

    /** Idempotent: run on every open and by the v26 migration. */
    fun install(db: SupportSQLiteDatabase) {
        if (!ready(db)) return
        db.execSQL("DROP TRIGGER IF EXISTS $NAME")
        db.execSQL("CREATE TRIGGER IF NOT EXISTS $NAME AFTER DELETE ON life_moments BEGIN " +
            "UPDATE relationship_anchors SET lifeMomentUid = NULL WHERE lifeMomentUid = OLD.uid; END")
    }
}
