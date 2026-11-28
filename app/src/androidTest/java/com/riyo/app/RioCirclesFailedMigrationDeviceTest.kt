package com.riyo.app

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.DatabaseStorage
import com.riyo.app.data.local.FirstOpen
import com.riyo.app.data.local.MemoryCipher
import com.riyo.app.data.local.RIO_CIRCLES_FROM
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.SqlCipherConverter
import com.riyo.app.data.local.StorageFailure
import com.riyo.app.data.local.guardedFirstOpen
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

/**
 * Circles phase 0 R4, section 3.5, T-M5b (the test of record for the bytes; R2, M-7): a v32 database the circles migration cannot
 * apply is kept byte for byte through the app's REAL open path: [DatabaseStorage.open] (the real key check and the newer-data
 * refusal, which 32 passes) and then exactly the app's second step, `guardedFirstOpen { RiyoDatabase.create(...) }`, with the real
 * SQLCipher open helper the app's own builder makes. The result is MIGRATION_FAILED, the main file's SHA-256 is unchanged, the
 * `-wal` holds no committed frame, and a second start fails the same way.
 *
 * Works only on its own files ([TEST_NAME], [TEST_KEY]); never the app's `riyo.db` or key. `open()` writes IN_USE_SINCE into the
 * app's storage settings ([DatabaseStorage.PREFS]) whatever name it is given, so they are cleared before and after (as
 * EncryptedConversionDeviceTest). Runs under [StorageTestRunner], so the app's own startup never runs. SCRATCH EMULATOR ONLY
 * (dp2_scenario, under GATE.lock, offline): `connectedDebugAndroidTest` uninstalls the app afterwards. Never on a phone.
 */
@RunWith(AndroidJUnit4::class)
class RioCirclesFailedMigrationDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    /** 64 lowercase hexadecimal characters: DatabaseStorage.readKey accepts nothing else (R3, R2-L3 b). */
    private val testPass = "0123456789abcdef".repeat(4)
    private val key = testPass.toByteArray(Charsets.US_ASCII)

    @get:Rule val helper = MigrationTestHelper(
        instrumentation, RiyoDatabase::class.java, emptyList(), net.zetetic.database.sqlcipher.SupportOpenHelperFactory(key),
    )

    private val db get() = context.getDatabasePath(TEST_NAME)
    private fun f(suffix: String) = File(db.path + suffix)
    private val keyFile get() = File(context.filesDir, TEST_KEY)
    private fun all() = listOf("", ".source", ".convert", ".previous").flatMap { b -> listOf("", "-wal", "-shm", "-journal").map { f(b + it) } }

    @Before fun clean() {
        check(TEST_NAME != RiyoDatabase.NAME && TEST_KEY != DatabaseStorage.KEY_FILE) { "this test must never touch the app's own files" }
        System.loadLibrary("sqlcipher")
        all().forEach { it.delete() }; keyFile.delete(); File(keyFile.path + ".tmp").delete()
        context.getSharedPreferences(DatabaseStorage.PREFS, 0).edit().clear().commit()
    }
    @After fun tidy() = clean()

    private fun sha256(file: File): String = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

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

    /** user_version, the table list and a full-row census, read with the real library and the test key, writing nothing. */
    private fun census(): Triple<Int, List<String>, Map<String, List<String>>> {
        val d = net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(db.path, testPass, null,
            net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READONLY, null, null)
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

    private fun seed(d: SupportSQLiteDatabase) {
        d.execSQL("INSERT INTO people (id, name, label, note, source, privacy, createdAt, updatedAt, uid) VALUES (7, 'Amma', NULL, NULL, 'USER', 'NORMAL', 1, 2, '44444444-4444-4444-8444-444444444444')")
        d.execSQL("INSERT INTO relationship_context (personUid, label, contextNote, season, seasonSetAt, suggestions, pausedUntilDay, updatedAt, label2, label3) " +
            "VALUES ('44444444-4444-4444-8444-444444444444', 'Mom', 'Calls on Sundays', 'CLOSE', 5, 'PAUSED', '2026-12-01', 5, 'Mentor', 'Friend')")
        d.execSQL("INSERT INTO daily_stats (day, captured) VALUES ('2026-10-10', 5)")
    }

    private fun openThroughTheRealPath(): FirstOpen<RiyoDatabase> {
        val ready = DatabaseStorage(context, MemoryCipher(), SqlCipherConverter, name = TEST_NAME, keyFileName = TEST_KEY).open()
        assertTrue("32 is not newer than 33: the real refusal check passes and touches nothing ($ready)", ready is DatabaseStorage.Opened.Ready)
        val pass = (ready as DatabaseStorage.Opened.Ready).passphrase
        assertArrayEquals("the bytes DatabaseStorage hands on are the bytes that seeded the file", key, pass)
        var room: RiyoDatabase? = null
        val r = guardedFirstOpen { RiyoDatabase.create(context, pass, name = TEST_NAME).also { room = it; it.openHelper.writableDatabase } }
        runCatching { room?.close() }
        return r
    }

    @Test fun aFailedCirclesMigration_keepsTheEncryptedFileByteForByte_throughTheRealPath() {
        // 1. Seed v32 (SQLCipher, the test key) in WAL mode, asserted. 2. Poison: a rio_circles of the wrong shape. 3. Checkpoint, close.
        helper.createDatabase(TEST_NAME, RIO_CIRCLES_FROM).use { d ->
            assertEquals("the seed runs in WAL mode", "wal", d.query("PRAGMA journal_mode=WAL").use { it.moveToFirst(); it.getString(0) }.lowercase())
            seed(d)
            d.execSQL("CREATE TABLE rio_circles (x INTEGER)")
            d.query("PRAGMA wal_checkpoint(TRUNCATE)").use { c ->
                assertTrue(c.moveToFirst()); assertEquals("checkpoint not busy", 0, c.getInt(0)); assertEquals("every frame checkpointed", c.getInt(1), c.getInt(2))
            }
        }
        assertTrue("no -wal, or an empty one", !f("-wal").exists() || f("-wal").length() == 0L)
        assertFalse("no -journal", f("-journal").exists())
        // 4. Record. The key is sealed exactly as the app seals one.
        keyFile.apply { parentFile?.mkdirs(); writeBytes(MemoryCipher().seal(key)) }
        val keyBefore = keyFile.readBytes()
        val before = sha256(db)
        val walBefore = f("-wal").takeIf { it.exists() }?.let { it.length() to sha256(it) }
        val shmBefore = f("-shm").takeIf { it.exists() }?.let { it.length() to sha256(it) }
        val (v0, t0, c0) = census()
        assertEquals(RIO_CIRCLES_FROM, v0)
        assertEquals("reading the census changed nothing", before, sha256(db))
        // 5. The real path.
        val first = openThroughTheRealPath()
        assertTrue("expected MIGRATION_FAILED, got $first", first is FirstOpen.Failed && first.kind == StorageFailure.MIGRATION_FAILED)
        // 6. After the failure. The stop rule (section 3.5 item 7): differing bytes fail here with both hashes, never weakened to a census.
        assertEquals("the main file is byte for byte the same", before, sha256(db))
        assertFalse("no committed -wal frame", walHasACommittedFrame(f("-wal")))
        val (v1, t1, c1) = census()
        assertEquals("user_version still 32", RIO_CIRCLES_FROM, v1)
        assertEquals("the same tables", t0, t1)
        assertEquals("every row the same", c0, c1)
        listOf(".previous", ".convert", ".source").forEach { assertFalse("no $it file was made", f(it).exists()) }
        assertArrayEquals("the key file is byte for byte the same", keyBefore, keyFile.readBytes())
        println("RioCirclesFailedMigrationDeviceTest: main $before; -wal before $walBefore; -shm before $shmBefore")
        // A second start reports the same failure, with no crash loop.
        val second = openThroughTheRealPath()
        assertTrue(second is FirstOpen.Failed && second.kind == StorageFailure.MIGRATION_FAILED)
        assertEquals(before, sha256(db))
    }

    companion object {
        const val TEST_NAME = "riyo-circles-failed-migration-device-test.db"
        const val TEST_KEY = "riyo-circles-failed-migration-device-test.key"
    }
}
