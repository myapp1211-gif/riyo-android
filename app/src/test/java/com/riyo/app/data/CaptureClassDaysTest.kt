package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.DataInventory
import com.riyo.app.data.local.EvidenceTriggers
import com.riyo.app.data.local.IdentityTriggers
import com.riyo.app.data.local.RitualTriggers
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.service.EraseEverything
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * Capture S4 (owner rulings OWNER-CAPTURE-RULINGS-2 (6) and OWNER-CAPTURE-S1S4-ANSWERS): an additive, content-free
 * per-class diagnostics table, `capture_class_days`. One row per local day, integers only; V4 class B, 90 days like
 * `daily_stats` and pruned with it; cleared by Erase Everything and `resetEverything`. No package, key, title or text;
 * no column for Riyo's own notifications or for pause (by design); no "Don't collect" column; no triggers.
 *
 * Framework SQLite (Robolectric). The real-SQLCipher migration is `CaptureClassMigrationDeviceTest` (androidTest, emulator).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CaptureClassDaysTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)
    @get:Rule val tmp = TemporaryFolder()

    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db by lazy { Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build() }
    private val dao get() = db.captureClasses()

    @After fun close() { runCatching { db.close() } }

    private val classColumns = listOf("keepLive", "ongoingUnclassified", "groupSummary", "media", "progress", "serviceSystem", "empty")

    private fun count(d: androidx.sqlite.db.SupportSQLiteDatabase, table: String) =
        d.query("SELECT COUNT(*) FROM `$table`").use { it.moveToFirst(); it.getLong(0) }
    private fun count(table: String) = count(db.openHelper.readableDatabase, table)
    private fun days(table: String): List<String> =
        db.openHelper.readableDatabase.query("SELECT day FROM `$table` ORDER BY day").use { c -> generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList() }

    // ------------------------------------------------------------------ (a) migration 28 → 29

    @Test fun a_migration28to29_isAdditive_existingRowsKept_newTableEmpty() {
        helper.createDatabase("s4", 28).use { d ->
            d.execSQL("""INSERT INTO notifications (id, sbnKey, packageName, appName, title, text, isGroupConversation, appCategoryHint, postedAt,
                category, categoryConfidence, priorityScore, priorityLevel, scoreReasons, contentHash, recentFromSameApp, isRead, isArchived,
                isPinned, feedback, removedFromShade, isDemo) VALUES (7, 'k-7', 'com.synthetic.app', 'Synthetic', 'Synthetic title', 'synthetic text',
                0, -1, 1000, 'PERSONAL', 0.9, 50, 'MEDIUM', '', 42, 0, 0, 0, 0, 0, 0, 0)""".trimIndent())
            d.execSQL("INSERT INTO daily_stats (day, captured, ignoredByPolicy, filteredAtSource, grouped) VALUES ('2026-10-11', 12, 3, 40, 2)")
            d.execSQL("INSERT INTO daily_stats (day, captured) VALUES ('2026-10-10', 5)")
            d.execSQL("INSERT INTO people (id, name, source, privacy, createdAt, updatedAt, uid) VALUES (1, 'Synthetic person', 'MANUAL', 'NORMAL', 1, 1, 'p-1')")
            d.execSQL("""INSERT INTO evidence_items (id, version, schemaVersion, ruleVersion, domain, type, subjectRef, start, `end`, offsetMinutes,
                observedAt, confidence, provenance, basisRefs, consentScope, sensitivity, retention, summary, fingerprint, lifecycle, createdAt)
                VALUES ('ev:1', 1, 1, 1, 'DIO', 'NOTIFICATION_RECEIVED', 'notification:7', 1000, 1000, 330, 1000, 'HIGH', 'OBSERVED', '[]',
                'DIO', 'NORMAL', 'B', '{}', 'f-1', 'ACTIVE', 1000)""".trimIndent())
            d.execSQL("INSERT INTO relationship_suggestion_suppressions (personUid, intentionUid, kind, untilLocalDate, createdAt) VALUES ('p-1', 'i-1', 'NOT_NOW', '2026-10-19', 5)")
        }
        helper.runMigrationsAndValidate("s4", 29, true, RiyoDatabase.MIGRATION_28_29).use { d ->
            assertEquals(1L, count(d, "notifications")); assertEquals(2L, count(d, "daily_stats")); assertEquals(1L, count(d, "people"))
            assertEquals(1L, count(d, "evidence_items")); assertEquals(1L, count(d, "relationship_suggestion_suppressions"))
            d.query("SELECT sbnKey, title, text, contentHash FROM notifications WHERE id = 7").use { c ->
                c.moveToFirst(); assertEquals("k-7", c.getString(0)); assertEquals("Synthetic title", c.getString(1)); assertEquals("synthetic text", c.getString(2)); assertEquals(42L, c.getLong(3))
            }
            d.query("SELECT captured, ignoredByPolicy, filteredAtSource, grouped FROM daily_stats WHERE day = '2026-10-11'").use { c ->
                c.moveToFirst(); assertEquals(listOf(12, 3, 40, 2), (0..3).map { c.getInt(it) })
            }
            d.query("SELECT name, uid FROM people").use { c -> c.moveToFirst(); assertEquals("Synthetic person", c.getString(0)); assertEquals("p-1", c.getString(1)) }
            d.query("SELECT id, version, fingerprint FROM evidence_items").use { c -> c.moveToFirst(); assertEquals("ev:1", c.getString(0)); assertEquals(1, c.getInt(1)); assertEquals("f-1", c.getString(2)) }
            d.query("SELECT personUid, intentionUid, kind, untilLocalDate FROM relationship_suggestion_suppressions").use { c ->
                c.moveToFirst(); assertEquals(listOf("p-1", "i-1", "NOT_NOW", "2026-10-19"), (0..3).map { c.getString(it) })
            }
            assertEquals("the new table starts empty", 0L, count(d, "capture_class_days"))
        }
    }

    @Test fun a_migration28to29_onlyAddsTheTable_nothingExistingChanges() {
        fun master(d: androidx.sqlite.db.SupportSQLiteDatabase): Map<String, String?> =
            d.query("SELECT type || ':' || name, sql FROM sqlite_master WHERE name NOT IN ('room_master_table')").use { c ->
                generateSequence { if (c.moveToNext()) c.getString(0) to c.getString(1) else null }.toMap()
            }
        val before = helper.createDatabase("s4-master", 28).use { master(it) }
        val after = helper.runMigrationsAndValidate("s4-master", 29, true, RiyoDatabase.MIGRATION_28_29).use { master(it) }
        before.forEach { (k, v) -> assertEquals("unchanged: $k", v, after[k]) }
        val added = after.keys - before.keys
        assertTrue("only the new table (and SQLite's own PK index): $added",
            added == setOf("table:capture_class_days", "index:sqlite_autoindex_capture_class_days_1"))
        // Version-agnostic (was: "v29 is the newest migration"): the chain ends at the database version, whatever merge order made it.
        assertEquals("the migration chain ends at the database version", com.riyo.app.data.local.RIYO_DB_VERSION, RiyoDatabase.ALL_MIGRATIONS.last().endVersion)
        assertTrue(RiyoDatabase.ALL_MIGRATIONS.contains(RiyoDatabase.MIGRATION_28_29))
    }

    // ------------------------------------------------------------------ (b) shape: content-free, no triggers

    @Test fun b_tableInfo_isDayPlusIntegerCountersOnly_andNoTriggers() {
        // The table as Room creates it, after every trigger installer the app runs on open.
        val sql = db.openHelper.writableDatabase
        EvidenceTriggers.install(sql); IdentityTriggers.install(sql); RitualTriggers.install(sql)
        data class Col(val name: String, val type: String, val notNull: Boolean, val default: String?, val pk: Int)
        val cols = sql.query("PRAGMA table_info(`capture_class_days`)").use { c ->
            generateSequence { if (c.moveToNext()) Col(c.getString(1), c.getString(2), c.getInt(3) == 1, c.getString(4), c.getInt(5)) else null }.toList()
        }
        assertEquals(listOf("day") + classColumns, cols.map { it.name })
        val day = cols.first()
        assertEquals("TEXT", day.type); assertEquals(1, day.pk); assertTrue(day.notNull)
        cols.drop(1).forEach { col ->
            assertEquals(col.name, "INTEGER", col.type); assertTrue(col.name, col.notNull); assertEquals(col.name, "0", col.default); assertEquals(col.name, 0, col.pk)
        }
        // No content: no package, key, title, text or sender column; nothing for Riyo's own notifications, pause or "Don't collect".
        val forbidden = listOf("package", "pkg", "key", "title", "text", "sender", "app", "own", "pause", "ignored", "policy", "collect")
        cols.forEach { col -> forbidden.forEach { f -> assertFalse("${col.name} looks like $f", col.name.contains(f, ignoreCase = true)) } }
        val triggers = sql.query("SELECT name FROM sqlite_master WHERE type = 'trigger' AND (tbl_name = 'capture_class_days' OR sql LIKE '%capture_class_days%')")
            .use { c -> generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList() }
        assertEquals("no triggers on or into the table", emptyList<String>(), triggers)
    }

    @Test fun b_exportedSchema29_matchesAndIsContentFree() {
        val schemas = listOf(File("schemas"), File("app/schemas")).first { it.isDirectory }.resolve("com.riyo.app.data.local.RiyoDatabase")
        val json = org.json.JSONObject(schemas.resolve("29.json").readText()).getJSONObject("database")
        assertEquals(29, json.getInt("version"))
        val entities = json.getJSONArray("entities")
        val e = (0 until entities.length()).map { entities.getJSONObject(it) }.single { it.getString("tableName") == "capture_class_days" }
        val fields = e.getJSONArray("fields").let { f -> (0 until f.length()).map { f.getJSONObject(it) } }
        assertEquals(listOf("day") + classColumns, fields.map { it.getString("columnName") })
        assertEquals(listOf("TEXT") + classColumns.map { "INTEGER" }, fields.map { it.getString("affinity") })
        assertEquals(listOf("day"), e.getJSONObject("primaryKey").getJSONArray("columnNames").let { a -> (0 until a.length()).map { a.getString(it) } })
        // v28's tables are all still there with identical create statements (additive).
        val v28 = org.json.JSONObject(schemas.resolve("28.json").readText()).getJSONObject("database").getJSONArray("entities")
        val old = (0 until v28.length()).associate { v28.getJSONObject(it).let { o -> o.getString("tableName") to o.getString("createSql") } }
        val new = (0 until entities.length()).associate { entities.getJSONObject(it).let { o -> o.getString("tableName") to o.getString("createSql") } }
        assertEquals(old.keys + "capture_class_days", new.keys)
        old.forEach { (t, s) -> assertEquals(t, s, new[t]) }
    }

    // ------------------------------------------------------------------ (f) DAO: per day and per column

    @Test fun f_increments_arePerDay_andPerColumn() = runBlocking {
        val d1 = "2026-10-11"; val d2 = "2026-10-12"
        assertNull(dao.forDay(d1))
        dao.ensure(d1); dao.ensure(d1)                        // idempotent
        assertEquals(listOf(0, 0, 0, 0, 0, 0, 0), dao.forDay(d1)!!.counts())
        dao.incKeepLive(d1)
        repeat(2) { dao.incOngoingUnclassified(d1) }
        repeat(3) { dao.incGroupSummary(d1) }
        repeat(4) { dao.incMedia(d1) }
        repeat(5) { dao.incProgress(d1) }
        repeat(6) { dao.incServiceSystem(d1) }
        repeat(7) { dao.incEmpty(d1) }
        dao.ensure(d1)                                        // ensure never resets
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7), dao.forDay(d1)!!.counts())
        dao.ensure(d2); dao.incMedia(d2)
        assertEquals("another day is separate", listOf(0, 0, 0, 1, 0, 0, 0), dao.forDay(d2)!!.counts())
        assertEquals("the first day is untouched", listOf(1, 2, 3, 4, 5, 6, 7), dao.forDay(d1)!!.counts())
        // An increment without ensure writes nothing (same contract as daily_stats).
        dao.incEmpty("2026-10-13"); assertNull(dao.forDay("2026-10-13"))
        assertEquals(listOf(d1, d2), dao.between(d1, d2).map { it.day })
        assertEquals(listOf(d2), dao.between(d2, "2026-12-31").map { it.day })
        assertEquals(emptyList<String>(), dao.between("2026-01-01", "2026-10-10").map { it.day })
    }

    private fun com.riyo.app.data.local.CaptureClassDayEntity.counts() = listOf(keepLive, ongoingUnclassified, groupSummary, media, progress, serviceSystem, empty)

    // ------------------------------------------------------------------ (d) retention: 90 days with daily_stats

    @Test fun d_pruneOld_deletesOlderThan90Days_keepsNewer_sameCutoffAsDailyStats() = runBlocking {
        val today = LocalDate.now(ZoneId.systemDefault())
        val ages = listOf(0L, 10L, 89L, 90L, 91L, 120L, 400L)
        ages.forEach { a -> val day = today.minusDays(a).toString(); dao.ensure(day); dao.incMedia(day); db.stats().ensure(day) }
        NotificationRepository(db, settings = { RiyoSettings() }).pruneOld(7)
        val kept = days("capture_class_days")
        assertTrue("10 days old kept", today.minusDays(10).toString() in kept)
        assertTrue("today kept", today.toString() in kept)
        assertFalse("120 days old deleted", today.minusDays(120).toString() in kept)
        assertFalse("400 days old deleted", today.minusDays(400).toString() in kept)
        assertFalse("91 days old deleted", today.minusDays(91).toString() in kept)
        assertEquals("pruned with daily_stats, same cutoff", days("daily_stats"), kept)
    }

    // ------------------------------------------------------------------ (e) Erase Everything and resetEverything

    @Test fun e_resetEverything_leavesItEmpty() = runBlocking {
        dao.ensure("2026-10-11"); dao.incKeepLive("2026-10-11")
        assertEquals(1L, count("capture_class_days"))
        NotificationRepository(db, settings = { RiyoSettings() }).resetEverything()
        assertEquals(0L, count("capture_class_days"))
    }

    @Test fun e_eraseEverything_leavesItEmpty() = runBlocking {
        dao.ensure("2026-10-11"); dao.incServiceSystem("2026-10-11")
        assertEquals(1L, count("capture_class_days"))
        val store = PreferenceDataStoreFactory.create { File(tmp.root, "erase.preferences_pb") }
        val report = EraseEverything(context, db, SettingsRepository(context, store), relay = null, deleteDatabaseFiles = { emptyList() }).run()
        assertTrue("${report.remaining}", report.ok)
        assertEquals(0L, count("capture_class_days"))
        dao.deleteAll(); assertEquals(0L, count("capture_class_days"))
    }

    // ------------------------------------------------------------------ (c) inventory entry

    @Test fun c_inventoryEntry_matchesDailyStats() {
        val e = DataInventory.tables.single { it.name == "capture_class_days" }
        val stats = DataInventory.tables.single { it.name == "daily_stats" }
        assertEquals(DataInventory.Sensitivity.PERSONAL_DERIVED, e.sensitivity)
        assertEquals(DataInventory.RetentionRule.FIXED_DAYS, e.retention.rule); assertEquals(90, e.retention.days)
        assertEquals(DataInventory.Tier.T2_BEHAVIOURAL, e.tier)
        assertEquals(DataInventory.SyncCandidacy.DEVICE_ONLY, e.sync)
        assertEquals(DataInventory.Location.LOCAL_ONLY, e.location)
        assertFalse(e.userAuthored); assertFalse(DataInventory.mayLeaveDevice(e))
        assertEquals(stats.owner, e.owner); assertEquals(stats.sensitivity, e.sensitivity); assertEquals(stats.retention.days, e.retention.days)
        assertEquals(stats.tier, e.tier); assertEquals(stats.sync, e.sync)
        assertNotNull(e.note)
    }
}
