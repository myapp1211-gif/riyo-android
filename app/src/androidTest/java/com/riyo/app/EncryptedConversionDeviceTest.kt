package com.riyo.app

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.DatabaseStorage
import com.riyo.app.data.local.MemoryCipher
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.SqlCipherConverter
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
 * Contract v4 Decision 7 with the REAL SQLCipher library (it cannot load in JVM unit tests). Reproduces the state found
 * on the OnePlus 13R: an existing plaintext v16 database (0.30.0 / 0.31.0) with rows still in its WAL, and no
 * conversion file yet. Converts it with the app's own [DatabaseStorage] and [SqlCipherConverter], then opens the result
 * with the app's Room database and migrations exactly as the app does.
 *
 * Works only on its own files ([NAME], [KEY]); never the app's `riyo.db` or key. Runs under [StorageTestRunner], so the
 * app's own startup never runs.
 *
 * Run on an EMULATOR (or a phone without real Riyo data). `connectedDebugAndroidTest` UNINSTALLS the app afterwards,
 * which deletes the app's data: never run it on a phone whose Riyo data must be kept.
 */
@RunWith(AndroidJUnit4::class)
class EncryptedConversionDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    @get:Rule val helper = MigrationTestHelper(instrumentation, RiyoDatabase::class.java)

    private val db get() = context.getDatabasePath(NAME)
    private fun all() = listOf("", ".source", ".convert", ".previous").flatMap { b -> listOf("", "-wal", "-shm", "-journal").map { File(db.path + b + it) } }

    @Before fun clean() {
        check(NAME != RiyoDatabase.NAME && KEY != DatabaseStorage.KEY_FILE) { "this test must never touch the app's own files" }
        all().forEach { it.delete() }; File(context.filesDir, KEY).delete()
    }
    @After fun tidy() = clean()

    /** A plaintext v16 database like 0.30.0's, with its newest rows only in the WAL. Returns behavior / source_days rows. */
    private fun plaintextV16WithWal(): Pair<Long, Long> {
        helper.createDatabase(NAME, 16).use { d ->
            repeat(50) { i -> d.execSQL("INSERT INTO behavior (packageName, sender, appName, posted, opened, dismissed, useful, notUseful, updatedAt) VALUES ('com.synthetic.app$i', '', 'App $i', 3, 1, 0, 0, 0, 1)") }
            repeat(20) { i -> d.execSQL("INSERT INTO source_days (day, source, packageName, appName, label, isPerson, received, mattered, updatedAt) VALUES ('2026-10-0${i % 9 + 1}', 'a:p$i', 'p$i', 'App', 'App', 0, 2, 0, 1)") }
        }
        val live = SQLiteDatabase.openDatabase(db.path, null, SQLiteDatabase.OPEN_READWRITE)
        live.enableWriteAheadLogging()
        live.rawQuery("PRAGMA wal_autocheckpoint = 0", null).use { it.moveToFirst() }
        repeat(25) { i -> live.execSQL("INSERT INTO behavior (packageName, sender, appName, posted, opened, dismissed, useful, notUseful, updatedAt) VALUES ('com.synthetic.wal$i', '', 'W $i', 1, 0, 0, 0, 0, 1)") }
        // Keep the WAL as it is: copy the files while open, close, put the copy back (the close would checkpoint).
        val snap = File(db.path + ".snap")
        listOf("", "-wal", "-shm").forEach { s -> File(db.path + s).takeIf { it.exists() }?.copyTo(File(snap.path + s), overwrite = true) }
        live.close()
        listOf("", "-wal", "-shm").forEach { s -> File(db.path + s).delete(); File(snap.path + s).takeIf { it.exists() }?.renameTo(File(db.path + s)) }
        check(File(db.path + "-wal").length() > 0) { "the starting state must have rows in its WAL" }
        check(DatabaseStorage.isPlaintextSqlite(db) && !File(db.path + ".convert").exists())
        return 75L to 20L
    }

    @Test fun realSqlCipher_rootCause_attachNeedsCreate() {
        System.loadLibrary("sqlcipher")
        plaintextV16WithWal()
        val target = File(db.path + ".attach-probe").apply { delete() }
        net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(db.path, "", null, net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READWRITE, null, null).use { s ->
            try {
                s.execSQL("ATTACH DATABASE '${target.path}' AS target KEY 'abc123'")
                fail("without CREATE the encrypted target can't be created (the device failure)")
            } catch (e: Exception) {
                assertTrue(e.toString(), e.toString().contains("14") || e.toString().contains("unable to open", ignoreCase = true))
            }
        }
        net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(db.path, "", null, SqlCipherConverter.SOURCE_FLAGS, null, null).use { s ->
            s.execSQL("ATTACH DATABASE '${target.path}' AS target KEY 'abc123'")
            s.execSQL("DETACH DATABASE target")
        }
        assertTrue(target.exists()); target.delete()
    }

    @Test fun realSqlCipher_convertsTheV16PlaintextDatabase_andTheAppOpensIt() {
        val (behavior, days) = plaintextV16WithWal()
        val r = DatabaseStorage(context, MemoryCipher(), SqlCipherConverter, name = NAME, keyFileName = KEY).open()
        assertTrue("conversion must succeed: $r", r is DatabaseStorage.Opened.Ready)
        val pass = (r as DatabaseStorage.Opened.Ready).passphrase

        // On disk: encrypted, nothing plaintext left beside it, no working files.
        assertFalse("not plaintext", DatabaseStorage.isPlaintextSqlite(db))
        listOf("-wal", "-shm", ".source", ".convert", ".previous", ".previous-wal").forEach { assertFalse("left behind: $it", File(db.path + it).exists()) }

        // The encrypted file on its own: page check, integrity, every row (including the WAL's).
        val census = SqlCipherConverter.verify(db, String(pass))
        assertEquals(16, census.userVersion)
        assertEquals(behavior, census.rows["behavior"]); assertEquals(days, census.rows["source_days"])

        // A wrong key opens nothing.
        try { SqlCipherConverter.verify(db, "0".repeat(64)); fail("a wrong key must not open it") } catch (_: Exception) { }

        // As the app opens it: SQLCipher + Room + every migration (16 → 17 runs here).
        val room = Room.databaseBuilder(context, RiyoDatabase::class.java, NAME)
            .openHelperFactory(net.zetetic.database.sqlcipher.SupportOpenHelperFactory(pass))
            .addMigrations(*RiyoDatabase.ALL_MIGRATIONS).allowMainThreadQueries().build()
        try {
            val sql = room.openHelper.readableDatabase
            fun count(t: String) = sql.query("SELECT COUNT(*) FROM $t").use { it.moveToFirst(); it.getLong(0) }
            assertEquals(17, sql.version)
            assertEquals(behavior, count("behavior")); assertEquals(days, count("source_days"))
            assertEquals(0L, count("blind_periods"))                       // a v17 table exists
        } finally { room.close() }
        assertFalse("still encrypted after Room used it", DatabaseStorage.isPlaintextSqlite(db))

        // The next start does nothing more.
        val again = DatabaseStorage(context, MemoryCipher(), SqlCipherConverter, name = NAME, keyFileName = KEY).open()
        assertTrue(again is DatabaseStorage.Opened.Ready)
        assertTrue("the same key", pass.contentEquals((again as DatabaseStorage.Opened.Ready).passphrase))
    }

    companion object {
        const val NAME = "riyo-conversion-device-test.db"
        const val KEY = "riyo-conversion-device-test.key"
    }
}
