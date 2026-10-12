package com.riyo.app

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.DatabaseStorage
import com.riyo.app.data.local.RiyoDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Capture S4 (owner rulings OWNER-CAPTURE-RULINGS-2 (6), OWNER-CAPTURE-S1S4-ANSWERS G1): the v28 → v29 migration that adds
 * the content-free `capture_class_days` table, on the REAL SQLCipher library (the JVM test `CaptureClassDaysTest` covers
 * framework SQLite only). An encrypted v28 database with synthetic rows in existing tables is migrated with
 * [RiyoDatabase.MIGRATION_28_29]; every row must be kept, the new table must exist and be empty, the file must stay
 * encrypted, a wrong key must open nothing, and the app's Room database with [RiyoDatabase.ALL_MIGRATIONS] must open it.
 *
 * Works only on its own file ([NAME]); never the app's `riyo.db` or key. Runs under [StorageTestRunner], so the app's own
 * startup never runs. EMULATOR ONLY: `connectedDebugAndroidTest` uninstalls the app afterwards, which deletes its data.
 */
@RunWith(AndroidJUnit4::class)
class CaptureClassMigrationDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val key = "synthetic-s4-test-key".toByteArray()

    @get:Rule val helper = MigrationTestHelper(
        instrumentation, RiyoDatabase::class.java, emptyList(), net.zetetic.database.sqlcipher.SupportOpenHelperFactory(key),
    )

    private val db get() = context.getDatabasePath(NAME)
    private fun files() = listOf("", "-wal", "-shm", "-journal").map { File(db.path + it) }

    @Before fun clean() {
        check(NAME != RiyoDatabase.NAME) { "this test must never touch the app's own database" }
        System.loadLibrary("sqlcipher")
        files().forEach { it.delete() }
    }
    @After fun tidy() = files().forEach { it.delete() }

    private fun count(d: SupportSQLiteDatabase, table: String) = d.query("SELECT COUNT(*) FROM `$table`").use { it.moveToFirst(); it.getLong(0) }

    private val seeded = mapOf("notifications" to 3L, "daily_stats" to 2L, "people" to 2L, "evidence_items" to 2L, "relationship_suggestion_suppressions" to 1L)

    private fun seedV28(d: SupportSQLiteDatabase) {
        repeat(3) { i ->
            d.execSQL("""INSERT INTO notifications (id, sbnKey, packageName, appName, title, text, isGroupConversation, appCategoryHint, postedAt,
                category, categoryConfidence, priorityScore, priorityLevel, scoreReasons, contentHash, recentFromSameApp, isRead, isArchived,
                isPinned, feedback, removedFromShade, isDemo) VALUES (${i + 1}, 'k-$i', 'com.synthetic.app', 'Synthetic', 'Synthetic title $i',
                'synthetic text $i', 0, -1, ${1000 + i}, 'PERSONAL', 0.9, 50, 'MEDIUM', '', ${40 + i}, 0, 0, 0, 0, 0, 0, 0)""".trimIndent())
        }
        d.execSQL("INSERT INTO daily_stats (day, captured, ignoredByPolicy, filteredAtSource, grouped) VALUES ('2026-10-11', 12, 3, 40, 2)")
        d.execSQL("INSERT INTO daily_stats (day, captured) VALUES ('2026-10-10', 5)")
        d.execSQL("INSERT INTO people (id, name, source, privacy, createdAt, updatedAt, uid) VALUES (1, 'Synthetic one', 'MANUAL', 'NORMAL', 1, 1, 'p-1')")
        d.execSQL("INSERT INTO people (id, name, source, privacy, createdAt, updatedAt, uid) VALUES (2, 'Synthetic two', 'MANUAL', 'NORMAL', 1, 1, 'p-2')")
        repeat(2) { i ->
            d.execSQL("""INSERT INTO evidence_items (id, version, schemaVersion, ruleVersion, domain, type, subjectRef, start, `end`, offsetMinutes,
                observedAt, confidence, provenance, basisRefs, consentScope, sensitivity, retention, summary, fingerprint, lifecycle, createdAt)
                VALUES ('ev:$i', 1, 1, 1, 'DIO', 'NOTIFICATION_RECEIVED', 'notification:${i + 1}', 1000, 1000, 330, 1000, 'HIGH', 'OBSERVED', '[]',
                'DIO', 'NORMAL', 'B', '{}', 'f-$i', 'ACTIVE', 1000)""".trimIndent())
        }
        d.execSQL("INSERT INTO relationship_suggestion_suppressions (personUid, intentionUid, kind, untilLocalDate, createdAt) VALUES ('p-1', 'i-1', 'NOT_NOW', '2026-10-19', 5)")
    }

    private fun assertPreserved(d: SupportSQLiteDatabase) {
        seeded.forEach { (t, n) -> assertEquals("$t rows kept", n, count(d, t)) }
        d.query("SELECT title, text, contentHash FROM notifications WHERE id = 2").use { c ->
            c.moveToFirst(); assertEquals("Synthetic title 1", c.getString(0)); assertEquals("synthetic text 1", c.getString(1)); assertEquals(41L, c.getLong(2))
        }
        d.query("SELECT captured, ignoredByPolicy, filteredAtSource, grouped FROM daily_stats WHERE day = '2026-10-11'").use { c ->
            c.moveToFirst(); assertEquals(listOf(12, 3, 40, 2), (0..3).map { c.getInt(it) })
        }
        d.query("SELECT uid FROM people ORDER BY id").use { c -> assertEquals(listOf("p-1", "p-2"), generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList()) }
        d.query("SELECT fingerprint FROM evidence_items ORDER BY id").use { c -> assertEquals(listOf("f-0", "f-1"), generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList()) }
        d.query("SELECT kind, untilLocalDate FROM relationship_suggestion_suppressions").use { c -> c.moveToFirst(); assertEquals("NOT_NOW", c.getString(0)); assertEquals("2026-10-19", c.getString(1)) }
        assertEquals("the new table exists and is empty", 0L, count(d, "capture_class_days"))
    }

    @Test fun realSqlCipher_migration28to29_keepsEveryRow_addsAnEmptyTable_staysEncrypted() {
        helper.createDatabase(NAME, 28).use { seedV28(it) }
        assertFalse("the v28 file is encrypted", DatabaseStorage.isPlaintextSqlite(db))
        assertFalse("header is not plaintext", db.readBytes().copyOf(16).decodeToString().startsWith("SQLite format 3"))

        helper.runMigrationsAndValidate(NAME, 29, true, RiyoDatabase.MIGRATION_28_29).use { d ->
            assertEquals(29, d.version)
            assertPreserved(d)
        }
        assertFalse("still encrypted after the migration", DatabaseStorage.isPlaintextSqlite(db))
        assertFalse("header is not plaintext", db.readBytes().copyOf(16).decodeToString().startsWith("SQLite format 3"))

        // A wrong key opens nothing.
        try {
            net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(db.path, "0".repeat(64), null, net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READONLY, null, null)
                .use { s -> s.rawQuery("SELECT COUNT(*) FROM sqlite_master", null).use { it.moveToFirst() } }
            fail("a wrong key must not open the migrated database")
        } catch (_: Exception) { }

        // As the app opens it: SQLCipher + Room + every migration, at the current version.
        val room = Room.databaseBuilder(context, RiyoDatabase::class.java, NAME)
            .openHelperFactory(net.zetetic.database.sqlcipher.SupportOpenHelperFactory(key))
            .addMigrations(*RiyoDatabase.ALL_MIGRATIONS).allowMainThreadQueries().build()
        try {
            val sql = room.openHelper.readableDatabase
            assertEquals(RiyoDatabase.ALL_MIGRATIONS.last().endVersion, sql.version)
            assertEquals(29, sql.version)
            assertPreserved(sql)
        } finally { room.close() }
        assertFalse("still encrypted after Room used it", DatabaseStorage.isPlaintextSqlite(db))
    }

    companion object {
        const val NAME = "riyo-capture-class-device-test.db"
    }
}
