package com.riyo.app.rio.circles

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.FirstOpen
import com.riyo.app.data.local.IdentityTriggers
import com.riyo.app.data.local.LIO_STAGE1A_TO
import com.riyo.app.data.local.RIO_CIRCLES_FROM
import com.riyo.app.data.local.RIO_CIRCLES_TO
import com.riyo.app.data.local.RIYO_DB_VERSION
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.StorageFailure
import com.riyo.app.data.local.guardedFirstOpen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

/**
 * Signed RIO Amendment A (circles) with the owner's D2 Option 3 line (L2498 item 3) and Q-R4 "Not now": the v32 to v33 migration
 * adds exactly the two circle tables and their three indexes, `CREATE TABLE IF NOT EXISTS` only, and touches no existing row
 * (circles phase 0 R4, sections 3.1 to 3.6, tests T-M1 to T-M4, T-M5a and T-M6; signed A section 9 test 11). Every number comes
 * from the constants. Framework SQLite under Robolectric; the real SQLCipher path is RioCirclesFailedMigrationDeviceTest (T-M5b).
 * Made-up rows only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RioCirclesMigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val two = setOf("rio_circles", "rio_circle_members")
    private val amma = "44444444-4444-4444-8444-444444444444"
    private val hidden = "55555555-5555-4555-8555-555555555555"
    private val sealed = "66666666-6666-4666-8666-666666666666"
    private val memory = "22222222-2222-4222-8222-222222222222"

    private fun tables(d: androidx.sqlite.db.SupportSQLiteDatabase) =
        d.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name NOT IN ('room_master_table', 'android_metadata') ORDER BY name")
            .use { c -> generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList() }
    private fun rows(d: androidx.sqlite.db.SupportSQLiteDatabase, t: String): List<String> = d.query("SELECT * FROM `$t`").use { c ->
        generateSequence { if (c.moveToNext()) (0 until c.columnCount).joinToString("|") { runCatching { c.getString(it) }.getOrNull().toString() } else null }.toList().sorted()
    }

    /** v32 sample data: people (one hidden, one sealed), relationship context with three labels, an Intention, a Ritual, a remembered date, Stage 1A rows and a Lio memory. */
    private fun seed(d: androidx.sqlite.db.SupportSQLiteDatabase) {
        d.execSQL("INSERT INTO people (id, name, label, note, source, privacy, createdAt, updatedAt, uid) VALUES (7, 'Amma', NULL, NULL, 'USER', 'NORMAL', 1, 2, '$amma')")
        d.execSQL("INSERT INTO people (id, name, label, note, source, privacy, createdAt, updatedAt, uid, hidden) VALUES (8, 'Gale', NULL, NULL, 'USER', 'NORMAL', 1, 2, '$hidden', 1)")
        d.execSQL("INSERT INTO people (id, name, label, note, source, privacy, createdAt, updatedAt, uid, lifecycle, deletedAt, purgeAt) " +
            "VALUES (9, 'Sealed', NULL, NULL, 'USER', 'NORMAL', 1, 2, '$sealed', 'PENDING_DELETION', 3, 99999999999)")
        d.execSQL("INSERT INTO relationship_context (personUid, label, contextNote, season, seasonSetAt, suggestions, pausedUntilDay, updatedAt, label2, label3) " +
            "VALUES ('$amma', 'Mom', 'Calls on Sundays', 'CLOSE', 5, 'PAUSED', '2026-12-01', 5, 'Mentor', 'Friend')")
        d.execSQL("INSERT INTO relationship_intentions (id, text, status, createdAt, editedAt, uid) VALUES (1, 'More Sunday calls', 'ACTIVE', 1, 1, '77777777-7777-4777-8777-777777777777')")
        d.execSQL("INSERT INTO intention_people (intentionId, personUid) VALUES (1, '$amma')")
        d.execSQL("INSERT INTO relationship_anchors (id, text, rhythm, weekday, createdAt, editedAt, uid) VALUES (1, 'Sunday call', 'WEEKLY', 7, 1, 1, '88888888-8888-4888-8888-888888888888')")
        d.execSQL("INSERT INTO anchor_people (anchorId, personUid) VALUES (1, '$amma')")
        d.execSQL("INSERT INTO life_moments (id, personId, kind, title, month, day, year, recurring, source, confidence, confirmedAt, remind, createdAt, updatedAt, uid) " +
            "VALUES (4, 7, 'BIRTHDAY', NULL, 5, 12, NULL, 1, 'USER', 'HIGH', 1, 1, 1, 1, '33333333-3333-4333-8333-333333333333')")
        d.execSQL("INSERT INTO lio_memories (id, start, `end`, placeKey, placeLabel, experienceType, category, valueTags, rating, repeatIntent, notes, evidenceSummary, " +
            "confirmationSource, phoneActiveMin, unlocks, createdAt, updatedAt, meaning, title, occurredOffsetMinutes, timeSource, uid) VALUES (5, 1000, 1000, NULL, NULL, 'OTHER', NULL, '', " +
            "NULL, NULL, 'synthetic words', '', 'MANUAL', NULL, NULL, 1000, 1000, 'JOY', 'Synthetic title', 330, 'RECORDED_NOW', '$memory')")
        d.execSQL("INSERT INTO memory_star (memoryUid) VALUES ('$memory')")
        d.execSQL("INSERT INTO book_exclusion (bookKey, memoryUid) VALUES ('2026-11', '$memory')")
        d.execSQL("INSERT INTO `collection` (id, uid, name, position, createdAt) VALUES (1, '99999999-9999-4999-8999-999999999999', 'Synthetic', 0, 1)")
        d.execSQL("INSERT INTO collection_member (collectionId, memoryUid) VALUES (1, '$memory')")
    }

    // ------------------------------------------------------------------ T-M1

    @Test fun migration32to33_addsOnlyTheTwoCircleTables_everyRowKept() {
        var before: List<String> = emptyList(); val content = HashMap<String, List<String>>()
        helper.createDatabase("circles", RIO_CIRCLES_FROM).use { d -> seed(d); before = tables(d); before.forEach { content[it] = rows(d, it) } }
        assertTrue("sanity: the seed reached every kind of row", listOf("people", "relationship_context", "intention_people", "anchor_people", "life_moments",
            "lio_memories", "memory_star", "collection_member").all { content[it].orEmpty().isNotEmpty() })
        helper.runMigrationsAndValidate("circles", RIO_CIRCLES_TO, true, RiyoDatabase.MIGRATION_RIO_CIRCLES).use { d ->
            assertEquals("exactly two tables added, none dropped", (before + two).sorted(), tables(d))
            before.forEach { assertEquals("$it: every row exactly as it was", content[it], rows(d, it)) }
            two.forEach { assertEquals("$it starts empty", emptyList<String>(), rows(d, it)) }
            d.query("SELECT label, label2, label3 FROM relationship_context WHERE personUid = '$amma'").use { c ->
                assertTrue(c.moveToFirst()); assertEquals(listOf("Mom", "Mentor", "Friend"), (0..2).map { c.getString(it) })
            }
        }
    }

    // ------------------------------------------------------------------ T-M2

    @Test fun theConstantsAndTheChain() {
        assertEquals(32, LIO_STAGE1A_TO); assertEquals(LIO_STAGE1A_TO, RIO_CIRCLES_FROM)
        assertEquals(33, RIYO_DB_VERSION); assertEquals(RIYO_DB_VERSION, RIO_CIRCLES_TO)
        assertEquals("one version step", RIO_CIRCLES_FROM + 1, RIO_CIRCLES_TO)
        assertEquals(RIO_CIRCLES_FROM, RiyoDatabase.MIGRATION_RIO_CIRCLES.startVersion); assertEquals(RIO_CIRCLES_TO, RiyoDatabase.MIGRATION_RIO_CIRCLES.endVersion)
        assertTrue("circles runs last", RiyoDatabase.ALL_MIGRATIONS.last() === RiyoDatabase.MIGRATION_RIO_CIRCLES)
        RiyoDatabase.ALL_MIGRATIONS.toList().zipWithNext().forEach { (a, b) -> assertEquals("consecutive", a.endVersion, b.startVersion) }
    }

    // ------------------------------------------------------------------ T-M3

    @Test fun exportedSchema33_differsFrom32OnlyByTheTwoTables() {
        val dir = listOf(File("schemas"), File("app/schemas")).first { it.isDirectory }.resolve("com.riyo.app.data.local.RiyoDatabase")
        fun entities(n: Int): Map<String, String> {
            val text = dir.resolve("$n.json").readText()
            assertTrue("$n.json is version $n", Regex("\"version\":\\s*$n,").containsMatchIn(text))
            return Regex("\"tableName\": \"([^\"]+)\",\\s*\"createSql\": \"([^\"]*)\"").findAll(text).associate { it.groupValues[1] to it.groupValues[2] }
        }
        val v32 = entities(RIO_CIRCLES_FROM); val v33 = entities(RIO_CIRCLES_TO)
        assertTrue(v32.size > 40)
        assertEquals(v32.keys + two, v33.keys)
        assertEquals("every other table identical", v32, v33 - two)
        assertEquals("CREATE TABLE IF NOT EXISTS `\${TABLE_NAME}` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `uid` TEXT NOT NULL DEFAULT '', `name` TEXT NOT NULL, " +
            "`place` INTEGER, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)", v33["rio_circles"])
        assertEquals("CREATE TABLE IF NOT EXISTS `\${TABLE_NAME}` (`circleUid` TEXT NOT NULL, `personUid` TEXT NOT NULL, PRIMARY KEY(`circleUid`, `personUid`))", v33["rio_circle_members"])
        val text = dir.resolve("$RIO_CIRCLES_TO.json").readText()
        listOf("CREATE UNIQUE INDEX IF NOT EXISTS `index_rio_circles_uid` ON `\${TABLE_NAME}` (`uid`)",
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_rio_circles_place` ON `\${TABLE_NAME}` (`place`)",
            "CREATE INDEX IF NOT EXISTS `index_rio_circle_members_personUid` ON `\${TABLE_NAME}` (`personUid`)").forEach { assertTrue(it, text.contains(it)) }
        assertNotEquals("the identity hash moved", Regex("\"identityHash\": \"([^\"]+)\"").find(dir.resolve("$RIO_CIRCLES_FROM.json").readText())!!.groupValues[1],
            Regex("\"identityHash\": \"([^\"]+)\"").find(text)!!.groupValues[1])
        assertFalse("no schema after v33", dir.resolve("${RIO_CIRCLES_TO + 1}.json").exists())
    }

    // ------------------------------------------------------------------ T-M4

    @Test fun aV32DatabaseOpensWithAllMigrations_andRioCirclesGetsItsIdentityTriggers() {
        helper.createDatabase("circles-open", RIO_CIRCLES_FROM).use { seed(it) }
        val room = Room.databaseBuilder(context, RiyoDatabase::class.java, "circles-open").addMigrations(*RiyoDatabase.ALL_MIGRATIONS)
            .addCallback(RiyoDatabase.OPEN_CALLBACK).allowMainThreadQueries().build()
        try {
            val w = room.openHelper.writableDatabase
            w.execSQL("INSERT INTO `rio_circles` (name, place, createdAt, updatedAt) VALUES ('Family', NULL, 1, 1)")
            val given = w.query("SELECT uid FROM `rio_circles`").use { it.moveToFirst(); it.getString(0) }
            assertTrue("a blank uid is filled on insert (M1, LATER)", given.matches(Regex("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")))
            w.execSQL("UPDATE `rio_circles` SET uid = 'changed', name = 'Relatives'")
            w.query("SELECT uid, name FROM `rio_circles`").use { it.moveToFirst(); assertEquals("the uid never changes", given, it.getString(0)); assertEquals("a rename still applies", "Relatives", it.getString(1)) }
            assertEquals(3, w.query("SELECT COUNT(*) FROM people").use { it.moveToFirst(); it.getInt(0) })
        } finally { room.close() }
        assertTrue("rio_circles is in LATER", "rio_circles" in IdentityTriggers.LATER)
        assertFalse("its memberships carry no uid of their own", "rio_circle_members" in IdentityTriggers.LATER)
        assertEquals("TABLES never changes", listOf("lio_memories", "user_labels", "people", "life_moments", "behaviour_goals", "behaviour_experiments", "rules", "reminders"), IdentityTriggers.TABLES)
    }

    // ------------------------------------------------------------------ T-M5a (section 3.5; T-M5b is the device test of record)

    private val testName = "circles-failed.db"
    private fun file(suffix: String = "") = File(context.getDatabasePath(testName).path + suffix)
    @Before fun clean() {
        check(testName != RiyoDatabase.NAME) { "this test must never touch the app's own database" }
        listOf("", "-wal", "-shm", "-journal", ".previous", ".convert", ".source").forEach { file(it).delete() }
    }
    @After fun tidy() = clean()

    private fun sha256(f: File): String = MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }

    /** No frame in `-wal` whose salts match the header's has a non-zero "database size after commit" (a committed frame). */
    private fun walHasACommittedFrame(wal: File): Boolean {
        if (!wal.exists() || wal.length() < 32) return false
        RandomAccessFile(wal, "r").use { r ->
            val header = ByteArray(32).also { r.readFully(it) }
            fun int(b: ByteArray, at: Int) = ((b[at].toInt() and 0xff) shl 24) or ((b[at + 1].toInt() and 0xff) shl 16) or ((b[at + 2].toInt() and 0xff) shl 8) or (b[at + 3].toInt() and 0xff)
            val pageSize = int(header, 8).let { if (it == 1) 65536 else it }
            val salt1 = int(header, 16); val salt2 = int(header, 20)
            var at = 32L
            val frame = ByteArray(24)
            while (at + 24 + pageSize <= r.length()) {
                r.seek(at); r.readFully(frame)
                if (int(frame, 8) == salt1 && int(frame, 12) == salt2 && int(frame, 4) != 0) return true
                at += 24 + pageSize
            }
        }
        return false
    }

    private fun census(): Triple<Int, List<String>, Map<String, List<String>>> {
        val d = SQLiteDatabase.openDatabase(file().path, null, SQLiteDatabase.OPEN_READONLY)
        try {
            val version = d.rawQuery("PRAGMA user_version", null).use { it.moveToFirst(); it.getInt(0) }
            val names = d.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ORDER BY name", null)
                .use { c -> generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList() }
            val rows = names.associateWith { t ->
                d.rawQuery("SELECT * FROM `$t`", null).use { c ->
                    generateSequence { if (c.moveToNext()) (0 until c.columnCount).joinToString("|") { runCatching { c.getString(it) }.getOrNull().toString() } else null }.toList().sorted()
                }
            }
            return Triple(version, names, rows)
        } finally { d.close() }
    }

    @Test fun aFailedMigration_keepsTheFileByteForByte_andIsMigrationFailed() {
        // 1. Seed v32 in WAL mode (the mode Room wants), so the open finds the file already in it. 2. Poison it: a rio_circles of the
        // wrong shape, so the migration's uid index throws inside migrate(). 3. Checkpoint, then close.
        var mode = ""
        helper.createDatabase(testName, RIO_CIRCLES_FROM).use { d ->
            mode = d.query("PRAGMA journal_mode=WAL").use { it.moveToFirst(); it.getString(0) }.lowercase()
            seed(d)
            d.execSQL("CREATE TABLE rio_circles (x INTEGER)")
            d.query("PRAGMA wal_checkpoint(TRUNCATE)").use { c ->
                assertTrue(c.moveToFirst()); assertEquals("checkpoint not busy", 0, c.getInt(0)); assertEquals("every frame checkpointed", c.getInt(1), c.getInt(2))
            }
        }
        assertTrue("no -wal, or an empty one", !file("-wal").exists() || file("-wal").length() == 0L)
        assertFalse("no -journal", file("-journal").exists())
        // 4. Record.
        val before = sha256(file())
        val (v0, t0, c0) = census()
        assertEquals(RIO_CIRCLES_FROM, v0)
        val beforeAgain = sha256(file())
        // 5. The app's second step, through the same builder with the framework helper (passphrase null).
        fun openOnce(): FirstOpen<RiyoDatabase> {
            var room: RiyoDatabase? = null
            val r = guardedFirstOpen { RiyoDatabase.create(context, null, name = testName).also { room = it; it.openHelper.writableDatabase } }
            runCatching { room?.close() }
            return r
        }
        val first = openOnce()
        assertTrue("expected MIGRATION_FAILED, got $first", first is FirstOpen.Failed && first.kind == StorageFailure.MIGRATION_FAILED)
        assertTrue("the Room exception is kept as the cause", (first as FirstOpen.Failed).cause.toString().isNotBlank())
        // 6. After the failure.
        val after = sha256(file())
        assertFalse("no committed -wal frame", walHasACommittedFrame(file("-wal")))
        val (v1, t1, c1) = census()
        assertEquals("user_version still 32", RIO_CIRCLES_FROM, v1)
        assertEquals("the same tables", t0, t1)
        assertEquals("every row the same", c0, c1)
        listOf(".previous", ".convert", ".source").forEach { assertFalse("no $it file was made", file(it).exists()) }
        // A second start reports the same failure: no crash loop (as GuardedFirstOpenTest).
        val second = openOnce()
        assertTrue(second is FirstOpen.Failed && second.kind == StorageFailure.MIGRATION_FAILED)
        if (mode == "wal") {
            // The stop rule (section 3.5 item 7): if the bytes differ, this fails with both hashes; it is never weakened to a census.
            assertEquals("the main file is byte for byte the same (recorded $before, re-read $beforeAgain)", before, after)
        } else {
            // R3 fallback: this JVM's SQLite gave '$mode', not WAL. The bytes are reported as information only; T-M5b on the device
            // (WAL required) is the proof of the bytes.
            println("RioCirclesMigrationTest T-M5a: journal_mode '$mode' (not wal); main file sha256 before $before, after $after (information only)")
        }
    }

    // ------------------------------------------------------------------ T-M6

    @Test fun noDestructiveFallback_scan() {
        val main = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }
        val hits = main.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
            .filter { f -> listOf("fallbackToDestructiveMigration", "fallbackToDestructiveMigrationOnDowngrade", "fallbackToDestructiveMigrationFrom").any { f.readText().contains(it) } }
            .map { it.name }.toList()
        assertEquals("no destructive fallback anywhere in src/main", emptyList<String>(), hits)
        val db = File(main, "java/com/riyo/app/data/local/RiyoDatabase.kt").readText()
        assertTrue("the DP-2 comment stays", db.contains("// DP-2 (D-S2): upgrades must migrate and a downgrade must NOT recreate the database."))
        assertTrue(db.contains("Riyo never erases its own database"))
    }
}
