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
        all().forEach { it.delete() }; File(context.filesDir, KEY).delete(); File(context.filesDir, "$KEY.tmp").delete()
        context.getSharedPreferences(DatabaseStorage.PREFS, 0).edit().clear().commit()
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

        // As the app opens it: SQLCipher + Room + every migration (16 → the current version runs here).
        val room = Room.databaseBuilder(context, RiyoDatabase::class.java, NAME)
            .openHelperFactory(net.zetetic.database.sqlcipher.SupportOpenHelperFactory(pass))
            .addMigrations(*RiyoDatabase.ALL_MIGRATIONS).allowMainThreadQueries().build()
        try {
            val sql = room.openHelper.readableDatabase
            fun count(t: String) = sql.query("SELECT COUNT(*) FROM $t").use { it.moveToFirst(); it.getLong(0) }
            // The current schema version (the last migration's end), not a hard-coded one that goes stale with each new version.
            assertEquals(RiyoDatabase.ALL_MIGRATIONS.last().endVersion, sql.version)
            assertEquals(behavior, count("behavior")); assertEquals(days, count("source_days"))
            assertEquals(0L, count("blind_periods"))                       // a v17 table exists
        } finally { room.close() }
        assertFalse("still encrypted after Room used it", DatabaseStorage.isPlaintextSqlite(db))

        // The next start does nothing more.
        val again = DatabaseStorage(context, MemoryCipher(), SqlCipherConverter, name = NAME, keyFileName = KEY).open()
        assertTrue(again is DatabaseStorage.Opened.Ready)
        assertTrue("the same key", pass.contentEquals((again as DatabaseStorage.Opened.Ready).passphrase))
    }

    // ------------------------------------------------------------ Phase 1 gate A: failure branches with REAL SQLCipher

    private fun storage() = DatabaseStorage(context, MemoryCipher(), SqlCipherConverter, name = NAME, keyFileName = KEY)
    private val keyFile get() = File(context.filesDir, KEY)
    private val prefs get() = context.getSharedPreferences(DatabaseStorage.PREFS, 0)

    /** A real encrypted database (converted by the app's own path), returning its passphrase. */
    private fun convertedOnce(): String {
        plaintextV16WithWal()
        return String((storage().open() as DatabaseStorage.Opened.Ready).passphrase)
    }

    @Test fun gateA2_sqliteSequenceIsPreserved() {
        System.loadLibrary("sqlcipher")
        helper.createDatabase(NAME, 16).use { d ->
            d.execSQL("CREATE TABLE seq_probe (id INTEGER PRIMARY KEY AUTOINCREMENT, x TEXT)")
            repeat(5) { d.execSQL("INSERT INTO seq_probe (x) VALUES ('a')") }
            d.execSQL("DELETE FROM seq_probe")                                  // rows gone, the counter stays at 5
        }
        val pass = String((storage().open() as DatabaseStorage.Opened.Ready).passphrase)
        val census = SqlCipherConverter.verify(db, pass)
        assertEquals(5L, census.sequences["seq_probe"])
    }

    @Test fun gateA3_truncatedKey_plaintextDb_isKeptAndConverted() {
        val (behavior, _) = plaintextV16WithWal()
        keyFile.writeBytes(ByteArray(10) { 1 })
        val r = storage().open()
        assertTrue("$r", r is DatabaseStorage.Opened.Ready)
        assertEquals(behavior, SqlCipherConverter.verify(db, String((r as DatabaseStorage.Opened.Ready).passphrase)).rows["behavior"])
        assertEquals("no loss reported", 0L, prefs.getLong("data_lost_at", 0L))
    }

    // SD-6 (2026-10-04): permanent key loss stops and asks; the real encrypted file is never deleted by Riyo's diagnosis.
    @Test fun gateA4_truncatedKey_encryptedDb_stopsAndAsks_nothingDeleted_noCrash() {
        convertedOnce()
        keyFile.writeBytes(ByteArray(10) { 1 })
        val before = db.readBytes()
        val r = storage().open()
        assertEquals(com.riyo.app.data.local.StorageFailure.KEY_LOST, (r as DatabaseStorage.Opened.Failed).kind)
        assertTrue("the encrypted database is untouched", before.contentEquals(db.readBytes()))
        assertEquals("no loss claimed", 0L, prefs.getLong("data_lost_at", 0L))
        storage().discardAndStartFresh()                                    // the user's explicit Start fresh
        assertTrue(storage().open() is DatabaseStorage.Opened.Ready)
        prefs.edit().clear().commit()
    }

    @Test fun gateA5_missingKey_encryptedDb_neverOpenedWithANewKey_nothingDeleted() {
        convertedOnce()
        keyFile.delete()
        val before = db.readBytes()
        val r = storage().open()
        assertEquals(com.riyo.app.data.local.StorageFailure.KEY_LOST, (r as DatabaseStorage.Opened.Failed).kind)
        assertTrue("the encrypted database is untouched", before.contentEquals(db.readBytes()))
        assertFalse("no new key over the old data", keyFile.exists())
        prefs.edit().clear().commit()
    }

    /** Wrong key with the REAL library: an explicit state, the file untouched (SQLCipher's handler must not delete it). */
    @Test fun gateA6_wrongKey_isUnavailable_andNothingIsDeleted() {
        convertedOnce()
        val before = db.readBytes()
        keyFile.writeBytes(MemoryCipher().seal("0".repeat(64).toByteArray()))  // a valid key that is not this database's
        val r = storage().open()
        assertTrue("$r", r is DatabaseStorage.Opened.Failed && r.kind == com.riyo.app.data.local.StorageFailure.ENCRYPTED_UNAVAILABLE)
        assertTrue("the encrypted database is untouched", before.contentEquals(db.readBytes()))
    }

    @Test fun gateA7_interruptedDuringExport_leftoversDiscarded_retryConverts() {
        val (behavior, _) = plaintextV16WithWal()
        File(db.path + ".source").writeText("partial snapshot"); File(db.path + ".convert").writeBytes(ByteArray(4096) { 7 })
        val r = storage().open()
        assertTrue("$r", r is DatabaseStorage.Opened.Ready)
        assertEquals(behavior, SqlCipherConverter.verify(db, String((r as DatabaseStorage.Opened.Ready).passphrase)).rows["behavior"])
        listOf(".source", ".convert").forEach { assertFalse(it, File(db.path + it).exists()) }
    }

    @Test fun gateA8_interruptedDuringSwap_isFinishedOrUndone_deterministically() {
        val (behavior, _) = plaintextV16WithWal()
        // Build the state "original set aside, checked encrypted copy written, not yet moved in" with the real library.
        val pass = String((storage().open() as DatabaseStorage.Opened.Ready).passphrase)
        File(db.path).renameTo(File(db.path + ".convert"))                 // the encrypted DB back to its working name
        helper.createDatabase("$NAME.previous", 16).close()                  // a plaintext original set aside
        assertTrue(DatabaseStorage.isPlaintextSqlite(File(db.path + ".previous")))
        val r = storage().open()
        assertTrue("$r", r is DatabaseStorage.Opened.Ready)
        assertFalse(File(db.path + ".previous").exists()); assertFalse(File(db.path + ".convert").exists())
        assertEquals("the checked copy was moved in", behavior, SqlCipherConverter.verify(db, pass).rows["behavior"])
    }

    companion object {
        const val NAME = "riyo-conversion-device-test.db"
        const val KEY = "riyo-conversion-device-test.key"
    }
}
