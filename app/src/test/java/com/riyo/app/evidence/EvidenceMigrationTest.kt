package com.riyo.app.evidence

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.EvidenceTriggers
import com.riyo.app.data.local.RiyoDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Phase 2A: v17 → v18 adds only the evidence tables, keeps every Phase 1 row, and never reads location. Synthetic rows. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EvidenceMigrationTest {
    private val dbName = "evidence-migration.db"
    private val tables = listOf("evidence_items", "coverage_intervals", "coverage_transitions", "evidence_links", "evidence_outbox", "consent_registry")

    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)

    @Test fun v17ToV18_addsEmptyEvidenceTables_keepsPhase1Rows_andTriggersNeverBreakAWrite() {
        helper.createDatabase(dbName, 17).use { it.execSQL(blind(1, 1_000)) }
        helper.runMigrationsAndValidate(dbName, 18, true, RiyoDatabase.MIGRATION_17_18).use { db ->
            assertEquals(1, db.count("blind_periods"))
            tables.forEach { assertEquals(it, 0, db.count(it)) }
            EvidenceTriggers.install(db)
            EvidenceTriggers.install(db)                                         // idempotent on every open
            // Room writes with INSERT OR ABORT; a second write to an already queued unit must still succeed.
            db.execSQL(blind(2, 2_000).replace("INSERT INTO", "INSERT OR ABORT INTO"))
            db.execSQL(blind(3, 3_000).replace("INSERT INTO", "INSERT OR ABORT INTO"))
            assertEquals(3, db.count("blind_periods"))
            assertEquals(1, db.count("evidence_outbox"))
        }
    }

    /** Owner D1: Phase 2 code reads no location (the Phase 1 location behaviour is untouched and out of scope here). */
    @Test fun phase2Sources_referenceNoLocationApi() {
        val root = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }
        val phase2 = root.resolve("evidence").listFiles()!!.toList() + listOf(
            "data/local/EvidenceEntities.kt", "data/local/EvidenceDao.kt", "data/local/EvidenceTriggers.kt", "data/repository/EvidenceRepository.kt",
        ).map { root.resolve(it) }
        assertTrue(phase2.size >= 9 && phase2.all { it.isFile })
        val banned = listOf("android.location", "LocationManager", "FusedLocation", "ACCESS_COARSE_LOCATION", "ACCESS_FINE_LOCATION", "PlaceStore", "LocationSource", "placeKey", "placeLabel", "lio_candidates")
        phase2.forEach { f -> val text = f.readText(); banned.forEach { b -> assertTrue("${f.name} references $b", !text.contains(b)) } }
    }

    private fun blind(id: Int, start: Long) =
        "INSERT INTO blind_periods (id, start, `end`, reason, notified, noticeSeen, noticeDismissed, suppressed) VALUES ($id, $start, ${start + 500}, 'UNEXPLAINED', 0, 0, 0, 0)"

    private fun SupportSQLiteDatabase.count(table: String): Int = query("SELECT COUNT(*) FROM $table").use { it.moveToFirst(); it.getInt(0) }
}
