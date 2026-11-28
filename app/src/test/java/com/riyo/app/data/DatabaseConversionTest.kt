package com.riyo.app.data

import android.database.sqlite.SQLiteCantOpenDatabaseException
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.DatabaseCensus
import com.riyo.app.data.local.DatabaseConverter
import com.riyo.app.data.local.DatabaseStorage
import com.riyo.app.data.local.MemoryCipher
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.service.EraseEverything
import androidx.room.Room
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The plaintext → encrypted conversion (Contract v4 Decision 7), as found failing on a OnePlus 13R, Android 16:
 * `ATTACH … riyo.db.convert` → SQLITE_CANTOPEN (14).
 *
 * SQLCipher's native library is built for Android only and cannot load in this JVM, so:
 * - the ROOT CAUSE is reproduced in [SqliteAttachFlagsTest] (real SQLite, its own JVM);
 * - the crash-safe swap is tested with a converter that behaves like SQLCipher at the file level.
 * The real library is exercised only by the on-device test `EncryptedConversionDeviceTest` (androidTest).
 * Passing these tests is NOT device validation of the fix.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DatabaseConversionTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val name = "conversion-test.db"
    private val db get() = context.getDatabasePath(name)
    private fun f(suffix: String) = File(db.path + suffix)
    private val allFiles get() = listOf("", ".source", ".convert", ".previous").flatMap { b -> listOf("", "-wal", "-shm", "-journal").map { f(b + it) } }

    @Before fun clean() { allFiles.forEach { it.delete() }; File(context.filesDir, "conversion-test.key").delete() }
    @After fun tidy() = clean()

    // ------------------------------------------------------------ crash-safe swap (converter with SQLCipher's file behaviour)

    /** A real plaintext database with rows still in its WAL, like the 0.30.0 one on the phone. */
    private fun plaintextWithWal(rows: Int = 20): Map<String, Long> {
        db.parentFile?.mkdirs()
        val live = SQLiteDatabase.openOrCreateDatabase(db, null)
        live.enableWriteAheadLogging()
        live.rawQuery("PRAGMA wal_autocheckpoint = 0", null).use { it.moveToFirst() }
        live.execSQL("CREATE TABLE notifications (id INTEGER PRIMARY KEY, title TEXT)")
        live.execSQL("CREATE TABLE rules (id INTEGER PRIMARY KEY)")
        repeat(rows) { live.execSQL("INSERT INTO notifications (title) VALUES ('synthetic $it')") }
        repeat(3) { live.execSQL("INSERT INTO rules DEFAULT VALUES") }
        live.execSQL("PRAGMA user_version = 16")
        // Copy the files while the connection is open, so the copy's newest rows live only in its WAL.
        val snap = File(db.path + ".snap").also { it.delete() }
        listOf("", "-wal", "-shm").forEach { s -> File(db.path + s).takeIf { it.exists() }?.copyTo(File(snap.path + s), overwrite = true) }
        live.close()
        listOf("", "-wal", "-shm").forEach { s -> File(db.path + s).delete(); File(snap.path + s).takeIf { it.exists() }?.renameTo(File(db.path + s)) }
        return mapOf("notifications" to rows.toLong(), "rules" to 3L)
    }

    /** Writes an "encrypted" target (random-looking header, census inside), like sqlcipher_export does at the file level. */
    private open inner class FakeSqlCipher : DatabaseConverter {
        var exports = 0
        override fun export(source: File, target: File, passphrase: String): DatabaseCensus {
            exports++
            check(!target.exists()) { "target exists" }
            val census = SQLiteDatabase.openDatabase(source.path, null, SQLiteDatabase.OPEN_READONLY).use { d ->
                val v = d.rawQuery("PRAGMA user_version", null).use { c -> c.moveToFirst(); c.getInt(0) }
                DatabaseCensus(v, listOf("notifications", "rules").associateWith { t -> d.rawQuery("SELECT COUNT(*) FROM $t", null).use { c -> c.moveToFirst(); c.getLong(0) } })
            }
            target.writeText("ENCRYPTED-FAKE::$passphrase::${census.userVersion}::" + census.rows.entries.joinToString(",") { "${it.key}=${it.value}" })
            return census
        }
        override fun verify(target: File, passphrase: String): DatabaseCensus {
            val parts = target.readText().split("::")
            check(parts[0] == "ENCRYPTED-FAKE" && parts[1] == passphrase) { "wrong key or not encrypted" }
            return DatabaseCensus(parts[2].toInt(), parts[3].split(",").associate { e -> e.substringBefore("=") to e.substringAfter("=").toLong() })
        }
    }

    private fun storage(c: DatabaseConverter) = DatabaseStorage(context, MemoryCipher(), c, name = name, keyFileName = "conversion-test.key")
    private fun snapshot() = listOf("", "-wal", "-shm").associateWith { s -> f(s).takeIf { it.exists() }?.readBytes() }
    private fun assertOriginalUntouched(before: Map<String, ByteArray?>) = before.forEach { (s, bytes) ->
        if (bytes == null) assertFalse("riyo$s appeared", f(s).exists()) else assertArrayEquals("riyo$s changed", bytes, f(s).readBytes())
    }

    @Test fun success_encryptedInPlace_plaintextAndItsWalRetired_rowsInTheWalIncluded() {
        val expected = plaintextWithWal()
        assertTrue("the starting state has rows in its WAL", f("-wal").length() > 0)
        val conv = FakeSqlCipher()
        val r = storage(conv).open()
        assertTrue(r is DatabaseStorage.Opened.Ready)
        assertFalse("no plaintext database in place", DatabaseStorage.isPlaintextSqlite(db))
        assertEquals("the WAL's rows were converted too", expected, conv.verify(db, String((r as DatabaseStorage.Opened.Ready).passphrase)).rows)
        listOf("-wal", "-shm", ".convert", ".previous", ".previous-wal", ".previous-shm").forEach { assertFalse("left behind: $it", f(it).exists()) }
        // Next start: nothing to convert again.
        assertTrue(storage(conv).open() is DatabaseStorage.Opened.Ready); assertEquals(1, conv.exports)
    }

    @Test fun conversionFailure_leavesTheOriginalByteIdentical_andNeverOpensPlaintext() {
        plaintextWithWal()
        val before = snapshot()
        val failing = object : FakeSqlCipher() {
            override fun export(source: File, target: File, passphrase: String): DatabaseCensus {
                target.writeText("partial")                                // a half-written copy, then the failure
                throw android.database.sqlite.SQLiteCantOpenDatabaseException("unable to open database (code 14)")
            }
        }
        val r = storage(failing).open()
        assertTrue("explicit error state, no plaintext fallback", r is DatabaseStorage.Opened.Failed)
        assertOriginalUntouched(before)
        assertFalse("no partial copy left to be mistaken for a database", f(".convert").exists())
        assertFalse("no plaintext working copy left", f(".source").exists())
    }

    @Test fun aCopyThatFailsItsCheck_isNeverUsed() {
        plaintextWithWal()
        val before = snapshot()
        val short = object : FakeSqlCipher() {
            override fun verify(target: File, passphrase: String) = super.verify(target, passphrase).let { it.copy(rows = it.rows + ("notifications" to 1L)) }
        }
        assertTrue(storage(short).open() is DatabaseStorage.Opened.Failed)
        assertOriginalUntouched(before)
        assertFalse(f(".convert").exists())
    }

    // ------------------------------------------------------------ interrupted conversions

    @Test fun killedAfterSettingTheOriginalAside_withACheckedCopy_finishes() {
        val expected = plaintextWithWal()
        val conv = FakeSqlCipher()
        conv.export(db, f(".convert"), "x")                                     // a checked copy under a different key: unusable
        listOf("", "-wal", "-shm").forEach { s -> f(s).renameTo(f(".previous$s")) }
        // The copy was made with another key, so it fails its check: the original must come back and be converted again.
        val r = storage(conv).open()
        assertTrue(r is DatabaseStorage.Opened.Ready)
        assertEquals(expected, conv.verify(db, String((r as DatabaseStorage.Opened.Ready).passphrase)).rows)
        assertFalse(f(".previous").exists()); assertFalse(f(".convert").exists())
    }

    @Test fun killedAfterSettingTheOriginalAside_withoutACopy_restoresTheOriginal() {
        plaintextWithWal()
        listOf("", "-wal", "-shm").forEach { s -> f(s).renameTo(f(".previous$s")) }
        val failing = object : FakeSqlCipher() { override fun export(source: File, target: File, passphrase: String): DatabaseCensus = error("still failing") }
        val r = storage(failing).open()
        assertTrue(r is DatabaseStorage.Opened.Failed)
        assertTrue("the original is back in place with its WAL", DatabaseStorage.isPlaintextSqlite(db) && f("-wal").exists())
        assertFalse(f(".previous").exists())
    }

    @Test fun killedAfterTheSwap_removesTheSetAsidePlaintext() {
        plaintextWithWal()
        val conv = FakeSqlCipher()
        val first = storage(conv)
        val pass = String((first.open() as DatabaseStorage.Opened.Ready).passphrase)
        // Recreate "swap done, original not yet deleted".
        f(".previous").writeBytes("SQLite format 3\u0000plaintext".toByteArray())
        assertTrue(storage(conv).open() is DatabaseStorage.Opened.Ready)
        assertFalse("the plaintext copy is gone", f(".previous").exists())
        conv.verify(db, pass)
    }

    @Test fun ambiguousState_keepsEveryFile_andStops() {
        plaintextWithWal()
        val plain = f("").readBytes()
        f(".previous").writeBytes(plain)                                        // a plaintext db AND a set-aside one
        val r = storage(FakeSqlCipher()).open()
        assertTrue("stops; never guesses which data to keep", r is DatabaseStorage.Opened.Failed)
        assertTrue(f("").exists() && f(".previous").exists())
    }

    @Test fun aStrayWorkingCopy_isNeverPromoted() {
        plaintextWithWal()
        f(".convert").writeText("ENCRYPTED-FAKE::whatever::16::notifications=0,rules=0")
        val conv = FakeSqlCipher()
        val r = storage(conv).open()
        assertTrue(r is DatabaseStorage.Opened.Ready)
        assertEquals("converted from the real original, not the stray copy", 20L,
            conv.verify(db, String((r as DatabaseStorage.Opened.Ready).passphrase)).rows["notifications"])
    }

    @Test fun eraseCoversEveryConversionFile() {
        val names = storage(FakeSqlCipher()).files().map { it.name }.toSet()
        listOf("", "-wal", "-shm", ".source", ".source-wal", ".convert", ".convert-wal", ".previous", ".previous-wal", ".previous-shm").forEach { assertTrue(it, "$name$it" in names) }
    }

    // ------------------------------------------------------------ WAL-KEEP (phase 0 plan R7 sections 5.1 and 4.7b): additions only
    //
    // Built under the owner's Continuous Development Directive, as Master chose (CHOICE_LOG, the WAL-KEEP rows). The real-WAL
    // variants ("r"): 10 rows checkpointed and 15 only in the WAL, so a conversion that keeps the WAL counts 25 and one that loses
    // it counts 10 (the negative control: red at 180a4dcd, 10).

    private val keyFile get() = File(context.filesDir, "conversion-test.key")

    /** A real plaintext v16 database: 10 notifications checkpointed into the main file, 15 more only in its WAL. */
    private fun plaintext10Plus15() {
        db.parentFile?.mkdirs()
        val live = SQLiteDatabase.openOrCreateDatabase(db, null)
        live.enableWriteAheadLogging()
        live.rawQuery("PRAGMA wal_autocheckpoint = 0", null).use { it.moveToFirst() }
        live.execSQL("CREATE TABLE notifications (id INTEGER PRIMARY KEY, title TEXT)")
        live.execSQL("CREATE TABLE rules (id INTEGER PRIMARY KEY)")
        repeat(10) { live.execSQL("INSERT INTO notifications (title) VALUES ('synthetic $it')") }
        repeat(3) { live.execSQL("INSERT INTO rules DEFAULT VALUES") }
        live.execSQL("PRAGMA user_version = 16")
        live.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
        repeat(15) { live.execSQL("INSERT INTO notifications (title) VALUES ('in the WAL only $it')") }
        // Copy the files while the connection is open, so the copy's newest rows live only in its WAL.
        val snap = File(db.path + ".snap").also { it.delete() }
        listOf("", "-wal", "-shm").forEach { s -> File(db.path + s).takeIf { it.exists() }?.copyTo(File(snap.path + s), overwrite = true) }
        live.close()
        listOf("", "-wal", "-shm").forEach { s -> File(db.path + s).delete(); File(snap.path + s).takeIf { it.exists() }?.renameTo(File(db.path + s)) }
        check(f("-wal").length() > 0) { "the starting state must have rows in its WAL" }
    }

    private fun lostKey() { keyFile.writeBytes(ByteArray(10) { 1 }) }
    private fun okKey() { keyFile.writeBytes(MemoryCipher().seal("a".repeat(64).toByteArray())) }
    private fun census(conv: FakeSqlCipher, r: DatabaseStorage.Opened) = conv.verify(db, String((r as DatabaseStorage.Opened.Ready).passphrase)).rows["notifications"]

    /** T-1r: f7 + Lost with a real WAL: census 25. Negative control: red at 180a4dcd (10; :297 deletes the stray WAL). */
    @Test fun walKeep_T1r_f7_keyLost_realWal_census25() {
        plaintext10Plus15()
        f("").renameTo(f(".previous"))                                         // M1 killed after the main rename: f7
        f(".convert").writeText("ENCRYPTED-FAKE::${"b".repeat(64)}::16::notifications=25,rules=3")
        lostKey()
        val conv = FakeSqlCipher()
        val r = storage(conv).open()
        assertTrue("$r", r is DatabaseStorage.Opened.Ready)
        assertEquals(25L, census(conv, r))
    }

    /** T-2r: M4 + OK with a real WAL: census 25. Negative control: red at 180a4dcd (10). */
    @Test fun walKeep_T2r_m4_keyOk_realWal_census25() {
        plaintext10Plus15()
        f("-wal").renameTo(f(".previous-wal")); f("-shm").takeIf { it.exists() }?.renameTo(f(".previous-shm"))
        okKey()
        val conv = FakeSqlCipher()
        val r = storage(conv).open()
        assertTrue("$r", r is DatabaseStorage.Opened.Ready)
        assertEquals(25L, census(conv, r))
    }

    /** T-3r: M3 + Lost with a real WAL: census 25. Negative control: red at 180a4dcd (10; :265 deletes the stray WAL). */
    @Test fun walKeep_T3r_m3_keyLost_realWal_census25() {
        plaintext10Plus15()
        f("-wal").renameTo(f(".previous-wal")); f("-shm").takeIf { it.exists() }?.renameTo(f(".previous-shm"))
        f(".convert").writeText("ENCRYPTED-FAKE::${"b".repeat(64)}::16::notifications=25,rules=3")
        lostKey()
        val conv = FakeSqlCipher()
        val r = storage(conv).open()
        assertTrue("$r", r is DatabaseStorage.Opened.Ready)
        assertEquals(25L, census(conv, r))
    }

    /**
     * T-12 (R3, F-8): files() lists kept files, and both of the user's erase actions remove them: discardAndStartFresh and
     * EraseEverything.defaultDelete. Negative control: a files() without the kept pattern leaves them, and this test sees it.
     */
    @Test fun walKeep_T12_eraseCoversKeptFiles() {
        val kept = listOf("-shm.kept-1764331200000", ".kept-1764331200001", ".convert-wal.kept-1764331200002").map { f(it) }
        val appKept = File(context.getDatabasePath(RiyoDatabase.NAME).path + "-shm" + DatabaseStorage.KEPT + "1764331200003")
        try {
            kept.forEach { it.parentFile?.mkdirs(); it.writeBytes(ByteArray(4) { 5 }) }
            val s = storage(FakeSqlCipher())
            assertTrue("files() lists them before the erase", s.files().map { it.name }.containsAll(kept.map { it.name }))
            // The control: the mutant files() (without the kept pattern) leaves every kept file behind.
            s.files().filterNot { it.name.contains(DatabaseStorage.KEPT) }.forEach { it.delete() }
            assertTrue("the mutant would leave them", kept.all { it.exists() })
            s.discardAndStartFresh()
            assertTrue("discardAndStartFresh removed every kept file", kept.none { it.exists() })
            appKept.parentFile?.mkdirs(); appKept.writeBytes(ByteArray(4) { 6 })
            val room = Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build()
            val left = EraseEverything.defaultDelete(context, room)
            assertFalse("Erase everything removed the kept file", appKept.exists())
            assertTrue("nothing left: $left", left.none { it.contains(appKept.name) })
        } finally { kept.forEach { it.delete() }; appKept.delete() }
    }
}
