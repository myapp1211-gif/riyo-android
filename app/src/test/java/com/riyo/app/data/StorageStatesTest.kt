package com.riyo.app.data

import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.DatabaseCensus
import com.riyo.app.data.local.DatabaseConverter
import com.riyo.app.data.local.DatabaseStorage
import com.riyo.app.data.local.IdHash
import com.riyo.app.data.local.KeyAliasMissing
import com.riyo.app.data.local.KeystoreCipher
import com.riyo.app.data.local.MemoryCipher
import com.riyo.app.data.local.SecretBox
import com.riyo.app.data.local.SecretCipher
import com.riyo.app.data.local.MainKind
import com.riyo.app.data.local.SideKind
import com.riyo.app.data.local.StorageFailure
import com.riyo.app.data.local.StrayPlan
import com.riyo.app.data.local.StrayPlanner
import com.riyo.app.data.local.StrayView
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Phase 1 gate P0 F1/F2 and the storage states (Contract v4 Decision 7). Every branch of key handling and conversion,
 * with a converter that behaves like SQLCipher at the file level (SQLCipher can't load in this JVM; the real library is
 * exercised by androidTest `EncryptedConversionDeviceTest`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StorageStatesTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val name = "states-test.db"
    private val keyName = "states-test.key"
    private val db get() = context.getDatabasePath(name)
    private val keyFile get() = File(context.filesDir, keyName)
    private fun f(suffix: String) = File(db.path + suffix)
    private val prefs get() = context.getSharedPreferences(DatabaseStorage.PREFS, 0)

    @Before fun clean() {
        listOf("", ".source", ".convert", ".previous").forEach { b -> listOf("", "-wal", "-shm", "-journal").forEach { f(b + it).delete() } }
        keyFile.delete(); File(keyFile.path + ".tmp").delete(); prefs.edit().clear().commit()
    }
    @After fun tidy() = clean()

    // A SQLCipher stand-in at the file level: "encrypted" files carry the key and the census; probe/verify need the key.
    private open inner class Fake : DatabaseConverter {
        var verifiedWith = mutableListOf<Pair<String, String>>()
        override fun export(source: File, target: File, passphrase: String): DatabaseCensus {
            val n = SQLiteDatabase.openDatabase(source.path, null, SQLiteDatabase.OPEN_READONLY).use { d -> d.rawQuery("SELECT COUNT(*) FROM t", null).use { it.moveToFirst(); it.getLong(0) } }
            target.writeText("ENC::$passphrase::$n")
            return DatabaseCensus(16, mapOf("t" to n))
        }
        override fun verify(target: File, passphrase: String): DatabaseCensus {
            verifiedWith += target.name to passphrase
            val p = target.readText().split("::")
            check(p[0] == "ENC" && p[1] == passphrase) { "wrong key" }
            return DatabaseCensus(16, mapOf("t" to p[2].toLong()))
        }
    }

    private fun storage(c: DatabaseConverter = Fake(), cipher: SecretCipher = MemoryCipher(), free: Long = Long.MAX_VALUE,
                        deleteFile: (File) -> Boolean = { it.delete() }) =
        DatabaseStorage(context, cipher, c, name = name, keyFileName = keyName, freeSpace = { free }, deleteFile = deleteFile)

    private fun plaintext(rows: Int = 5) {
        db.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(db, null).use { d -> d.execSQL("CREATE TABLE t (x INTEGER)"); repeat(rows) { d.execSQL("INSERT INTO t VALUES ($it)") } }
    }
    private fun encrypted(pass: String = "a".repeat(64)) { db.parentFile?.mkdirs(); db.writeText("ENC::$pass::5") }
    private fun sealKeyWith(c: SecretCipher, pass: String = "b".repeat(64)) = keyFile.apply { parentFile?.mkdirs(); writeBytes(c.seal(pass.toByteArray())) }
    private fun failed(r: DatabaseStorage.Opened) = (r as DatabaseStorage.Opened.Failed).kind
    private val keystoreDown = object : SecretCipher {
        override fun seal(plain: ByteArray): ByteArray = throw java.security.KeyStoreException("keystore busy")
        override fun open(sealed: ByteArray): ByteArray = throw java.security.KeyStoreException("keystore busy")
    }

    // ------------------------------------------------------------ F1: key loss never deletes plaintext

    @Test fun f1_truncatedKey_plaintextDb_isKeptAndConverted() {
        plaintext()
        keyFile.apply { parentFile?.mkdirs(); writeBytes(ByteArray(10) { 1 }) }          // a torn write
        val r = storage().open()
        assertTrue("converted with a new key", r is DatabaseStorage.Opened.Ready)
        assertEquals("the data came through", "5", db.readText().split("::")[2])
        assertEquals("no data was lost, so none is reported", 0L, prefs.getLong("data_lost_at", 0L))
    }

    @Test fun f1_keySealedByAnotherKeystoreKey_plaintextDb_isKept() {
        plaintext()
        sealKeyWith(MemoryCipher(ByteArray(32) { 9 }))                                     // bad tag with this cipher
        assertTrue(storage().open() is DatabaseStorage.Opened.Ready)
        assertEquals("5", db.readText().split("::")[2]); assertEquals(0L, prefs.getLong("data_lost_at", 0L))
    }

    // SD-6 (2026-10-04): permanent key loss stops and asks; Riyo never deletes data on its own diagnosis.
    @Test fun f1_truncatedKey_encryptedDb_isKeyLost_stopsAndAsks_nothingDeleted() {
        encrypted()
        keyFile.apply { parentFile?.mkdirs(); writeBytes(ByteArray(10) { 1 }) }
        val before = db.readBytes(); val keyBefore = keyFile.readBytes()
        val r = storage().open()
        assertEquals(StorageFailure.KEY_LOST, failed(r))
        assertArrayEquals("the encrypted data is kept", before, db.readBytes())
        assertArrayEquals("the key file is kept (Try again can see it)", keyBefore, keyFile.readBytes())
        assertEquals("no loss claimed", 0L, prefs.getLong("data_lost_at", 0L))
    }

    @Test fun f1_missingKey_encryptedDb_isKeyLost_neverOpenedWithANewKey_nothingDeleted() {
        encrypted()
        val conv = Fake()
        val before = db.readBytes()
        val r = storage(conv).open()
        assertEquals(StorageFailure.KEY_LOST, failed(r))
        assertArrayEquals(before, db.readBytes())
        assertFalse("no new key was made over the old data", keyFile.exists())
        assertTrue("the old file was never probed with a new key", conv.verifiedWith.isEmpty())
    }

    @Test fun sd6_startFresh_isTheOnlyDeletion_andThenRiyoStartsClean() {
        encrypted()
        storage().open()
        assertTrue(db.exists())
        storage().discardAndStartFresh()
        assertFalse(db.exists())
        assertTrue(storage().open() is DatabaseStorage.Opened.Ready)
    }

    // SD-1 (2026-10-04): the 7-day clock starts at the first failure that leaves unencrypted data, survives restarts,
    // never deletes anything, and stops when encryption succeeds.
    @Test fun sd1_stuckClock_startsOnce_survives_neverDeletes_clearsOnSuccess() {
        plaintext(); val before = db.readBytes()
        val first = storage(cipher = keystoreDown)
        assertEquals(StorageFailure.CONVERSION_PENDING, failed(first.open()))
        val since = first.stuckSince!!
        Thread.sleep(5)
        assertEquals(StorageFailure.CONVERSION_PENDING, failed(storage(cipher = keystoreDown).open()))
        assertEquals("the clock does not restart", since, storage(cipher = keystoreDown).stuckSince)
        assertArrayEquals("nothing changed by the clock", before, db.readBytes())
        assertTrue(storage().open() is DatabaseStorage.Opened.Ready)
        assertNull("cleared once encrypted", storage().stuckSince)
    }

    @Test fun sd1_encryptedOnlyProblems_neverStartTheClock() {
        encrypted(); sealKeyWith(MemoryCipher())
        assertEquals(StorageFailure.ENCRYPTED_UNAVAILABLE, failed(storage(cipher = keystoreDown).open()))
        assertNull("nothing unencrypted is waiting", storage().stuckSince)
    }

    @Test fun f1_transientKeystore_encryptedDb_nothingDeleted() {
        encrypted(); sealKeyWith(MemoryCipher())
        val before = db.readBytes(); val keyBefore = keyFile.readBytes()
        val r = storage(cipher = keystoreDown).open()
        assertEquals(StorageFailure.ENCRYPTED_UNAVAILABLE, failed(r))
        assertArrayEquals(before, db.readBytes()); assertArrayEquals("the key file is untouched", keyBefore, keyFile.readBytes())
        assertEquals(0L, prefs.getLong("data_lost_at", 0L))
    }

    @Test fun f1_transientKeystore_plaintextDb_isConversionPending_nothingDeleted() {
        plaintext(); val before = db.readBytes()
        val r = storage(cipher = keystoreDown).open()
        assertEquals(StorageFailure.CONVERSION_PENDING, failed(r))
        assertArrayEquals(before, db.readBytes())
    }

    @Test fun f1_encryptedDb_wrongKey_isUnavailable_neverDeletedOrRecreated() {
        encrypted("c".repeat(64)); sealKeyWith(MemoryCipher(), "d".repeat(64))            // the key opens, but not this database
        val before = db.readBytes()
        val r = storage().open()
        assertEquals(StorageFailure.ENCRYPTED_UNAVAILABLE, failed(r))
        assertArrayEquals(before, db.readBytes())
    }

    @Test fun f1_interruptedSwap_keyLost_plaintextOriginalIsRestored() {
        plaintext()
        listOf("", "-wal", "-shm").forEach { s -> f(s).takeIf { it.exists() }?.renameTo(f(".previous$s")) }
        encrypted("e".repeat(64))                                                          // the encrypted copy in place
        keyFile.apply { parentFile?.mkdirs(); writeBytes(ByteArray(10) { 1 }) }
        val r = storage().open()
        assertTrue(r is DatabaseStorage.Opened.Ready)
        assertEquals("converted again from the original", "5", db.readText().split("::")[2])
        assertFalse(f(".previous").exists()); assertEquals(0L, prefs.getLong("data_lost_at", 0L))
    }

    // ------------------------------------------------------------ F2: durable key, read back before plaintext goes

    @Test fun f2_newKeyIsDurable_noTempLeft_leftoverTempIgnored() {
        File(keyFile.path + ".tmp").apply { parentFile?.mkdirs(); writeText("half") }
        assertTrue(storage().open() is DatabaseStorage.Opened.Ready)
        assertTrue(keyFile.exists()); assertFalse("no temp file is left", File(keyFile.path + ".tmp").exists())
    }

    @Test fun f2_plaintextDeletedOnlyAfterThePersistedKeyVerifiesInPlace() {
        plaintext()
        val conv = Fake()
        val r = storage(conv).open() as DatabaseStorage.Opened.Ready
        val onDisk = String(MemoryCipher().open(keyFile.readBytes()))
        assertEquals(String(r.passphrase), onDisk)
        assertEquals("the last check is the database in place, with the key read back from disk", name to onDisk, conv.verifiedWith.last())
        assertFalse(f(".previous").exists())
    }

    @Test fun f2_ifTheKeyOnDiskIsGoneBeforeTheSwapFinishes_theOriginalIsRestored() {
        plaintext(); val before = db.readBytes()
        val keyVanishes = object : Fake() {
            override fun export(source: File, target: File, passphrase: String) = super.export(source, target, passphrase).also { keyFile.delete() }
        }
        val r = storage(keyVanishes).open()
        assertEquals(StorageFailure.CONVERSION_FAILED, failed(r))
        assertArrayEquals("the plaintext original is back, unchanged", before, db.readBytes())
        assertFalse(f(".previous").exists()); assertFalse(f(".convert").exists())
    }

    // ------------------------------------------------------------ the other storage states

    @Test fun insufficientStorage_beforeAnythingIsCopied() {
        plaintext(); val before = db.readBytes()
        val r = storage(free = 1024).open()
        assertEquals(StorageFailure.INSUFFICIENT_STORAGE, failed(r))
        assertArrayEquals(before, db.readBytes()); assertFalse(f(".source").exists()); assertFalse(f(".convert").exists())
    }

    @Test fun conversionFailed_isItsOwnState() {
        plaintext()
        val r = storage(object : Fake() { override fun export(source: File, target: File, passphrase: String): DatabaseCensus = error("boom") }).open()
        assertEquals(StorageFailure.CONVERSION_FAILED, failed(r))
    }

    @Test fun ambiguousState_isConversionInterrupted_everyFileKept() {
        plaintext(); f(".previous").writeBytes(db.readBytes())
        sealKeyWith(MemoryCipher(), "f".repeat(64))
        val r = storage().open()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(r))
        assertTrue(db.exists() && f(".previous").exists())
    }

    // ------------------------------------------------------------ F7 / F8: sidecars and the only copy

    @Test fun f7_strayWalLeftAtTheMainName_isMovedWithTheOriginal_neverBesideTheEncryptedDb() {
        plaintext()
        f("").renameTo(f(".previous")); f("-wal").writeText("plaintext wal frames")      // killed between the renames
        Fake().export(f(".previous"), f(".convert"), "9".repeat(64).also { sealKeyWith(MemoryCipher(), it) })
        assertTrue(storage().open() is DatabaseStorage.Opened.Ready)
        assertFalse("no plaintext WAL beside the encrypted database", f("-wal").exists() && f("-wal").readText() == "plaintext wal frames")
    }

    @Test fun f8_aCheckedCopyThatIsTheOnlyDatabase_isUsed_notDeleted() {
        val pass = "8".repeat(64); sealKeyWith(MemoryCipher(), pass)
        db.parentFile?.mkdirs(); f(".convert").writeText("ENC::$pass::7")
        assertTrue(storage().open() is DatabaseStorage.Opened.Ready)
        assertEquals("7", db.readText().split("::")[2])
    }

    // ------------------------------------------------------------ F2 for the salt

    @Test fun salt_truncated_isReplacedAndRecorded_transient_isNeverOverwritten() {
        val saltFile = File(context.filesDir, IdHash.SALT_FILE)
        val saved = SecretBox.cipher
        try {
            SecretBox.cipher = MemoryCipher()
            saltFile.writeText("e1:AAAA")                                                  // torn
            assertTrue(IdHash.loadOrCreate(context)?.size == 32)
            assertTrue("recorded, never silent", prefs.getLong(IdHash.SALT_RESET, 0L) > 0)
            assertFalse(File(saltFile.path + ".tmp").exists())
            val good = saltFile.readBytes()
            SecretBox.cipher = keystoreDown
            assertNull("unavailable now", IdHash.loadOrCreate(context))
            assertArrayEquals("not overwritten", good, saltFile.readBytes())
        } finally { SecretBox.cipher = saved; saltFile.delete() }
    }

    // ------------------------------------------------------------ salt and key fix (SALT_AND_KEY_CHECK_2026-11-25 section 4): S1-S9

    /**
     * Open throws [onOpen] for the first [times] calls (default: always), then opens with [inner]; seal works with [inner] (the
     * dangerous timing: the Keystore recovers before the seal) unless [sealFails]. [made]: what the first [ensureKey] says.
     */
    private class Flaky(private val onOpen: () -> Throwable, private val times: Int = Int.MAX_VALUE, private val made: Boolean = false,
                        private val sealFails: Boolean = false, private val inner: SecretCipher = MemoryCipher()) : SecretCipher {
        var opens = 0; var ensures = 0
        override fun seal(plain: ByteArray): ByteArray = if (sealFails) throw java.security.KeyStoreException("busy") else inner.seal(plain)
        override fun open(sealed: ByteArray): ByteArray = if (opens++ < times) throw onOpen() else inner.open(sealed)
        override fun ensureKey(): Boolean { ensures++; return made && ensures == 1 }
    }
    private val transientAtLoad = { KeystoreCodes.atLoad(KeystoreCodes.SYSTEM_ERROR) }
    private val saltFile get() = File(context.filesDir, IdHash.SALT_FILE)
    private fun count(event: String) = prefs.getInt("${event}_count", 0)

    /** A salt sealed by [mem] on disk (a first run), with the storage-health records cleared. */
    private fun existingSalt(mem: SecretCipher): ByteArray {
        SecretBox.cipher = mem
        assertEquals(32, IdHash.loadOrCreate(context)?.size)
        prefs.edit().clear().commit()
        return saltFile.readBytes()
    }

    private fun withSalt(block: () -> Unit) {
        val saved = SecretBox.cipher
        try { block() } finally { SecretBox.cipher = saved; saltFile.delete(); File(saltFile.path + ".tmp").delete() }
    }

    @Test fun s1_salt_transientAtLoad_isUnavailable_neverReplaced_notRecorded() = withSalt {
        val mem = MemoryCipher()
        val before = existingSalt(mem)
        SecretBox.cipher = Flaky(transientAtLoad, inner = mem)
        assertNull("unavailable right now", IdHash.loadOrCreate(context))
        assertArrayEquals("never replaced", before, saltFile.readBytes())
        assertEquals("no salt_reset_at", 0L, prefs.getLong(IdHash.SALT_RESET, 0L)); assertEquals(0, count("salt_reset"))
    }

    @Test fun s2_salt_keyCorrupted_isReplaced_recordedAfterTheWrite() = withSalt {
        val mem = MemoryCipher()
        val before = existingSalt(mem)
        SecretBox.cipher = Flaky({ KeystoreCodes.atLoad(KeystoreCodes.VALUE_CORRUPTED) }, times = 1, inner = mem)
        assertEquals(32, IdHash.loadOrCreate(context)?.size)
        assertFalse("replaced", before.contentEquals(saltFile.readBytes()))
        assertTrue(prefs.getLong(IdHash.SALT_RESET, 0L) > 0); assertEquals(1, count("salt_reset"))
        assertEquals("no key was made", 0, count("prefs_key_made"))
    }

    @Test fun s3_salt_lostButSealFails_recordsNothing_fileKept() = withSalt {
        val mem = MemoryCipher()
        val before = existingSalt(mem)
        SecretBox.cipher = Flaky({ javax.crypto.AEADBadTagException("tag") }, sealFails = true, inner = mem)
        assertNull(IdHash.loadOrCreate(context))
        assertArrayEquals("kept", before, saltFile.readBytes())
        assertEquals("no false record", 0L, prefs.getLong(IdHash.SALT_RESET, 0L)); assertEquals(0, count("salt_reset"))
    }

    @Test fun s4_salt_aliasGone_isReplaced_keyMadeAndRecorded() = withSalt {
        val mem = MemoryCipher()
        val before = existingSalt(mem)
        val flaky = Flaky({ KeyAliasMissing("riyo_prefs_key") }, times = 1, made = true, inner = mem)
        SecretBox.cipher = flaky
        assertEquals(32, IdHash.loadOrCreate(context)?.size)
        assertFalse("replaced", before.contentEquals(saltFile.readBytes()))
        assertEquals(1, count("salt_reset")); assertTrue(prefs.getLong(IdHash.SALT_RESET, 0L) > 0)
        assertEquals("the key made is recorded", 1, count("prefs_key_made")); assertTrue(prefs.getLong("prefs_key_made_at", 0L) > 0)
        assertEquals(1, flaky.ensures)
    }

    @Test fun s5_dbKey_transientAtLoad_encryptedOnly_isUnavailable_notKeyLost() {
        encrypted(); sealKeyWith(MemoryCipher())
        val before = db.readBytes(); val keyBefore = keyFile.readBytes()
        val r = storage(cipher = Flaky(transientAtLoad)).open()
        assertEquals("not KEY_LOST (no Start fresh offered on a hiccup)", StorageFailure.ENCRYPTED_UNAVAILABLE, failed(r))
        assertArrayEquals(before, db.readBytes()); assertArrayEquals("the key file bytes are unchanged", keyBefore, keyFile.readBytes())
        assertEquals(0, count("db_key_file_discarded"))
    }

    @Test fun s6_dbKey_transientAtLoad_withPlaintext_isConversionPending_keyFileKept() {
        plaintext(); sealKeyWith(MemoryCipher())
        val before = db.readBytes(); val keyBefore = keyFile.readBytes()
        val r = storage(cipher = Flaky(transientAtLoad)).open()
        assertEquals(StorageFailure.CONVERSION_PENDING, failed(r))
        assertArrayEquals(before, db.readBytes()); assertArrayEquals("keyLost never ran: the key file is kept", keyBefore, keyFile.readBytes())
        assertEquals(0, count("db_key_file_discarded"))
    }

    @Test fun s7_dbKey_aliasGone_isKeyLost_SD6_nothingDeleted() {
        encrypted(); sealKeyWith(MemoryCipher())
        val before = db.readBytes(); val keyBefore = keyFile.readBytes()
        val flaky = Flaky({ KeyAliasMissing("riyo_db_key") })
        assertEquals(StorageFailure.KEY_LOST, failed(storage(cipher = flaky).open()))
        assertArrayEquals(before, db.readBytes()); assertArrayEquals(keyBefore, keyFile.readBytes())
        assertEquals(0, count("db_key_file_discarded")); assertEquals("no key made on a read", 0, flaky.ensures)
    }

    @Test fun s8_dbKey_firstRun_makesTheKeyOnlyThroughEnsureKey_recordedOnce() {
        var stored: javax.crypto.SecretKey? = null
        var creates = 0
        fun cipher() = KeystoreCipher("riyo_db_key", createKey = { creates++; javax.crypto.spec.SecretKeySpec(ByteArray(32) { 5 }, "AES").also { stored = it } }, pause = { }) { stored }
        try { cipher().open(ByteArray(40)); fail("a read never makes the key") } catch (e: KeyAliasMissing) { }
        assertEquals(0, creates)
        assertTrue(storage(cipher = cipher()).open() is DatabaseStorage.Opened.Ready)
        assertEquals(1, creates); assertEquals(1, count("db_key_made")); assertTrue(prefs.getLong("db_key_made_at", 0L) > 0)
        assertTrue(storage(cipher = cipher()).open() is DatabaseStorage.Opened.Ready)
        assertEquals("an existing key is never made again", 1, creates); assertEquals(1, count("db_key_made"))
    }

    @Test fun s9_realKeystoreCipher_transientLoad_throughIdHash_isUnavailable_withOnePause() = withSalt {
        val before = existingSalt(MemoryCipher())
        val pauses = mutableListOf<Long>()
        var loads = 0
        SecretBox.cipher = KeystoreCipher("riyo_prefs_key", createKey = { error("never made on a read") }, pause = { pauses += it }) {
            loads++; throw KeystoreCodes.atLoad(KeystoreCodes.SYSTEM_ERROR)
        }
        assertNull(IdHash.loadOrCreate(context))
        assertEquals("the load and its one retry", 2, loads)
        assertEquals("one pause", 1, pauses.size); assertTrue("50-150 ms: ${pauses[0]}", pauses[0] in 50L..150L)
        assertArrayEquals(before, saltFile.readBytes())
        assertEquals(0L, prefs.getLong(IdHash.SALT_RESET, 0L)); assertEquals(0, count("salt_reset"))
    }

    // ------------------------------------------------------------ X4 (KEY_SIDE_FINDINGS_X1_X4_2026-11-25 section 5)

    /** A real SQLite file at [file], without touching the main database file. */
    private fun plaintextAt(file: File, rows: Int = 5) {
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { d -> d.execSQL("CREATE TABLE t (x INTEGER)"); repeat(rows) { d.execSQL("INSERT INTO t VALUES ($it)") } }
    }
    private val inUse get() = prefs.getLong("encrypted_db_in_use_since", 0L)
    /** An encrypted database with its matching key, opened once in place (so it is "in use"). */
    private fun usedEncryptedDb() {
        val pass = "a".repeat(64)
        encrypted(pass); sealKeyWith(MemoryCipher(), pass)
        assertTrue(storage().open() is DatabaseStorage.Opened.Ready)
        assertTrue("the in-use mark is written", inUse > 0)
    }

    @Test fun x4_1_staleOriginal_afterTheEncryptedDbWasUsed_keyLost_isKeyLost_everyFileKept() {
        usedEncryptedDb()
        plaintextAt(f(".previous"))
        keyFile.writeBytes(ByteArray(10) { 1 })                                           // a torn key file: Lost
        val main = db.readBytes(); val prev = f(".previous").readBytes(); val key = keyFile.readBytes()
        assertEquals(StorageFailure.KEY_LOST, failed(storage().open()))
        assertArrayEquals("the encrypted database with the newer writes is kept", main, db.readBytes())
        assertArrayEquals("the older copy is not put back", prev, f(".previous").readBytes())
        assertArrayEquals(key, keyFile.readBytes())
    }

    @Test fun x4_2_staleOriginal_missingKeyFile_isKeyLost_nothingDeleted() {
        usedEncryptedDb()
        plaintextAt(f(".previous"))
        keyFile.delete()
        val main = db.readBytes(); val prev = f(".previous").readBytes()
        assertEquals(StorageFailure.KEY_LOST, failed(storage().open()))
        assertArrayEquals(main, db.readBytes()); assertArrayEquals(prev, f(".previous").readBytes())
        assertFalse("no new key was made over the old data", keyFile.exists())
    }

    @Test fun x4_3_failedDeleteOfTheOriginal_isRecorded_andRetriedAtTheNextStart() {
        plaintext()
        val refusing = storage(deleteFile = { file -> if (file.name.startsWith("$name.previous")) false else file.delete() })
        assertTrue(refusing.open() is DatabaseStorage.Opened.Ready)
        assertTrue("the copy Android didn't let Riyo remove", f(".previous").exists())
        assertEquals("recorded, never silent", 1, count("plaintext_copy_left")); assertTrue(prefs.getLong("plaintext_copy_left_at", 0L) > 0)
        assertTrue(storage().open() is DatabaseStorage.Opened.Ready)
        assertFalse("removed at the next start", f(".previous").exists())
        assertEquals(1, count("plaintext_copy_left"))
    }

    @Test fun x4_4_inUseMark_isWrittenOnce() {
        usedEncryptedDb()
        val first = inUse
        Thread.sleep(5)
        assertTrue(storage().open() is DatabaseStorage.Opened.Ready)
        assertEquals(first, inUse)
    }

    /** X4-5 = Y4-1 (Y1_Y5_CHECK_2026-11-25 section 5.4). */
    @Test fun x4_5_y4_1_staleOriginal_keystoreDown_isEncryptedUnavailable_noStuckClock() {
        usedEncryptedDb()
        plaintextAt(f(".previous"))
        val s = storage(cipher = keystoreDown)
        assertEquals("X4b: not 'your data hasn't been encrypted'", StorageFailure.ENCRYPTED_UNAVAILABLE, failed(s.open()))
        assertNull("X4b: the SD-1 clock does not start", s.stuckSince)
        assertTrue("an older copy is there, but nothing is waiting to be encrypted", s.hasPlaintext() && s.encryptedInUse() && !s.plaintextWaiting())
    }

    // ------------------------------------------------------------ Y4 (Y1_Y5_CHECK_2026-11-25 section 5)

    /** A converter whose start-up probe is light (never the full check) and which counts both. [probeFails]: the database won't open now. */
    private open inner class Counting(var probeFails: Boolean = false) : Fake() {
        var probes = 0; var verifies = 0
        override fun verify(target: File, passphrase: String): DatabaseCensus { verifies++; return super.verify(target, passphrase) }
        override fun probe(target: File, passphrase: String) {
            probes++
            check(!probeFails) { "can't open right now" }
            val p = target.readText().split("::"); check(p[0] == "ENC" && p[1] == passphrase) { "wrong key" }
        }
        override fun userVersion(target: File, passphrase: String): Int = 16
    }

    @Test fun y4_2_staleOriginal_inUse_isNotWaiting_andNoteStuckWritesNothing() {
        usedEncryptedDb()
        plaintextAt(f(".previous"))
        val s = storage()
        assertFalse(s.plaintextWaiting())
        s.noteStuck()                                                                       // the salt-unavailable path (RiyoApplication)
        assertNull(s.stuckSince); assertEquals(0L, prefs.getLong("migration_stuck_since", 0L))
    }

    @Test fun y4_3_staleOriginal_inUse_retiredAfterTheLightCheck_noFullCheck() {
        usedEncryptedDb()
        plaintextAt(f(".previous"))
        val conv = Counting()
        assertTrue(storage(conv).open() is DatabaseStorage.Opened.Ready)
        assertFalse("the older copy is gone", f(".previous").exists())
        assertEquals("no full check of the database", 0, conv.verifies)
        assertTrue(conv.probes >= 1)
        assertNull(storage().stuckSince)
    }

    @Test fun y4_4_staleOriginal_inUse_probeFails_isEncryptedUnavailable_everyFileKept_noClock() {
        usedEncryptedDb()
        plaintextAt(f(".previous"))
        val main = db.readBytes(); val prev = f(".previous").readBytes(); val key = keyFile.readBytes()
        val r = storage(Counting(probeFails = true)).open()
        assertEquals("not CONVERSION_INTERRUPTED", StorageFailure.ENCRYPTED_UNAVAILABLE, failed(r))
        assertArrayEquals(main, db.readBytes()); assertArrayEquals(prev, f(".previous").readBytes()); assertArrayEquals(key, keyFile.readBytes())
        assertEquals("no SD-1 clock", 0L, prefs.getLong("migration_stuck_since", 0L))
    }

    // ------------------------------------------------------------ notices build (0.61.2/119): X2 b and Y5 a (owner, L2483 item 4, L2484 item 2)

    @Test fun x2_1_startFresh_fromKeyLost_isRecorded_forTheNotice_once() {
        encrypted()
        keyFile.apply { parentFile?.mkdirs(); writeBytes(ByteArray(10) { 1 }) }                  // truncated: KEY_LOST (SD-6)
        assertEquals(StorageFailure.KEY_LOST, failed(storage().open()))
        assertEquals("asking is not a loss", 0L, storage().dataLostAt)
        val before = System.currentTimeMillis()
        storage().discardAndStartFresh(afterKeyLoss = true)
        assertFalse("the confirmed Start fresh deleted the history", db.exists())
        assertTrue("recorded, the time only", storage().dataLostAt >= before)
        assertEquals(storage().dataLostAt, prefs.getLong("data_lost_at", 0L))
        storage().acknowledgeLoss()
        assertEquals("told once: the record goes", 0L, storage().dataLostAt)
        assertFalse(prefs.contains("data_lost_at"))
    }

    @Test fun x2_2_otherStartFresh_recordsNoLoss() {
        encrypted(); storage().open()
        storage().discardAndStartFresh()                                                          // SD-1 Erase / NEWER_DATA Erase: the data could be opened
        assertEquals(0L, storage().dataLostAt); assertFalse(prefs.contains("data_lost_at"))
        storage().discardAndStartFresh(afterKeyLoss = false)
        assertEquals(0L, storage().dataLostAt)
    }

    @Test fun x2_3_opening_neverClaimsALoss() {
        encrypted()
        assertEquals(StorageFailure.KEY_LOST, failed(storage().open()))                           // no key: stops and asks
        assertEquals(0L, prefs.getLong("data_lost_at", 0L))
        clean(); plaintext()
        assertEquals(StorageFailure.CONVERSION_PENDING, failed(storage(cipher = keystoreDown).open()))
        assertEquals(0L, prefs.getLong("data_lost_at", 0L))
        assertTrue(storage().open() is DatabaseStorage.Opened.Ready)                              // converted and opened
        assertTrue(storage().open() is DatabaseStorage.Opened.Ready)                              // a normal start
        assertEquals("no open, failed or not, writes the record", 0L, prefs.getLong("data_lost_at", 0L))
    }

    @Test fun y5_2_replacementRecordedWithACount_showsOnce_andAgainAfterANewReplacement() = withSalt {
        val mem = MemoryCipher()
        existingSalt(mem)
        assertNull("no replacement, no notice", storage().saltReplacedUnseen)
        SecretBox.cipher = Flaky({ KeystoreCodes.atLoad(KeystoreCodes.VALUE_CORRUPTED) }, times = 1, inner = mem)
        assertEquals(32, IdHash.loadOrCreate(context)?.size)                                       // S2's definite loss: replaced and recorded
        val at = prefs.getLong(IdHash.SALT_RESET, 0L)
        assertTrue(at > 0); assertEquals(1, count("salt_reset"))
        assertEquals("the replacement time", at, storage().saltReplacedUnseen)
        storage().acknowledgeSaltReplaced()
        assertNull("told once", storage().saltReplacedUnseen)
        assertEquals("a count only", 1, prefs.getInt("salt_reset_seen_count", -1))
        assertNull("still told after a restart", storage().saltReplacedUnseen)
        SecretBox.cipher = Flaky({ KeystoreCodes.atLoad(KeystoreCodes.VALUE_CORRUPTED) }, times = 1, inner = mem)
        assertEquals(32, IdHash.loadOrCreate(context)?.size)                                       // a second replacement
        assertEquals(2, count("salt_reset"))
        assertEquals("a new replacement is told again", prefs.getLong(IdHash.SALT_RESET, 0L), storage().saltReplacedUnseen)
    }

    @Test fun y5_3_oldRecordWithoutCount_isNeverShown_andNoneAfterATransientOrFailedReplacement() = withSalt {
        prefs.edit().putLong(IdHash.SALT_RESET, 1_700_000_000_000L).commit()                     // written before F4: no count
        assertNull(storage().saltReplacedUnseen)
        prefs.edit().clear().commit()
        val mem = MemoryCipher()
        existingSalt(mem)
        SecretBox.cipher = Flaky(transientAtLoad, inner = mem)
        assertNull(IdHash.loadOrCreate(context))
        assertNull("a busy Keystore replaces nothing, so nothing is told", storage().saltReplacedUnseen)
        SecretBox.cipher = Flaky({ javax.crypto.AEADBadTagException("tag") }, sealFails = true, inner = mem)
        assertNull(IdHash.loadOrCreate(context))
        assertNull("a replacement that failed is not told", storage().saltReplacedUnseen)
        SecretBox.cipher = mem
        saltFile.delete()
        assertEquals(32, IdHash.loadOrCreate(context)?.size)                                       // a first-run salt (as after Erase) is no replacement
        assertNull(storage().saltReplacedUnseen)
    }

    // ------------------------------------------------------------ WAL-KEEP (phase 0 plan R7 section 5.1): additions only
    //
    // Built under the owner's Continuous Development Directive, as Master chose (CHOICE_LOG, the WAL-KEEP rows): Riyo deletes no
    // WAL data on its own diagnosis. Every test names its negative control: red at 180a4dcd (recorded by the builder), or a mutant
    // the assertions reject. The existing tests and clean() above are unchanged; new tests remove their own kept files.

    private val walNow = 1_764_331_200_000L
    private val walPass = "9".repeat(64)
    private val strayWal = "committed frames left at the main name".toByteArray()
    private val ownWal = "the set-aside original's own committed frames".toByteArray()
    private val convertWal = "the encrypted copy's own frames, written by export".toByteArray()
    private val shmBytes = ByteArray(32) { 3 }
    private val noBytes = ByteArray(0)

    /** A converter that never opens SQLite: it records the snapshot's WAL inside export, and can write .convert-wal and -shm. */
    private open inner class WalFake(val writeWal: ByteArray? = null, val writeShm: ByteArray? = null) : Fake() {
        var sourceWal: ByteArray? = null
        var exports = 0
        override fun export(source: File, target: File, passphrase: String): DatabaseCensus {
            exports++
            sourceWal = File(source.path + "-wal").takeIf { it.exists() }?.readBytes()
            target.writeText("ENC::$passphrase::5")
            writeWal?.let { File(target.path + "-wal").writeBytes(it) }
            writeShm?.let { File(target.path + "-shm").writeBytes(it) }
            return DatabaseCensus(16, mapOf("t" to 5L))
        }
    }

    /** S-f's fault: the key file vanishes after the first export (so the check in place at :373 fails once). */
    private inner class KeyVanishes(writeWal: ByteArray? = null, writeShm: ByteArray? = null) : WalFake(writeWal, writeShm) {
        override fun export(source: File, target: File, passphrase: String): DatabaseCensus =
            super.export(source, target, passphrase).also { if (exports == 1) keyFile.delete() }
    }

    private fun walStorage(c: DatabaseConverter = WalFake(), deleteFile: (File) -> Boolean = { it.delete() },
                           renameFile: (File, File) -> Boolean = { a, b -> a.renameTo(b) }, now: () -> Long = { walNow }) =
        DatabaseStorage(context, MemoryCipher(), c, name = name, keyFileName = keyName, freeSpace = { Long.MAX_VALUE },
            deleteFile = deleteFile, renameFile = renameFile, now = now)

    /** A plaintext main only (5 rows), with no side file. */
    private fun plaintextOnly() { plaintext(); listOf("-wal", "-shm", "-journal").forEach { f(it).delete() } }
    private fun lostKey() { keyFile.apply { parentFile?.mkdirs(); writeBytes(ByteArray(10) { 1 }) } }
    private fun keptAt(suffix: String, t: Long = walNow) = File(db.path + suffix + DatabaseStorage.KEPT + t)
    private fun keptFiles() = db.parentFile?.listFiles()?.filter { it.name.startsWith(name) && it.name.contains(DatabaseStorage.KEPT) }.orEmpty()
    /** A kept file exists and is zero-length (File.length() is also 0 for a file that does not exist, so both are checked). */
    private fun assertKeptEmpty(suffix: String) { assertTrue("kept file ${keptAt(suffix).name} exists", keptAt(suffix).exists()); assertEquals(0L, keptAt(suffix).length()) }
    /** The new tests' own cleanup of kept files (plan R7 section 5.1); the existing clean() stays as it is. */
    private fun walKeep(block: () -> Unit) { try { block() } finally { keptFiles().forEach { it.delete() } } }
    /** Every file of this test database (its four sets, its kept files) and the key file, by name, with its bytes. */
    private fun allBytes(): Map<String, List<Byte>> =
        (listOf("", ".source", ".convert", ".previous").flatMap { b -> listOf("", "-wal", "-shm", "-journal").map { f(b + it) } } + keptFiles() + keyFile)
            .filter { it.exists() }.associate { it.name to it.readBytes().toList() }
    private fun holds(bytes: ByteArray) = (listOf("", ".convert", ".previous").flatMap { b -> listOf("", "-wal", "-shm", "-journal").map { f(b + it) } })
        .any { it.exists() && it.readBytes().contentEquals(bytes) }
    private fun orphan() = listOf("-wal", "-shm", "-journal").any { f(".convert$it").exists() } && !f(".convert").exists()
    private fun ready(r: DatabaseStorage.Opened) = r is DatabaseStorage.Opened.Ready

    /** f7: M1 killed after the main rename: a plaintext .previous, stray <db>-wal (CONTENT) and -shm, an encrypted .convert, no <db>. */
    private fun f7(withConvert: Boolean = true, convertPass: String = walPass) {
        plaintextOnly(); f("").renameTo(f(".previous")); f("-wal").writeBytes(strayWal); f("-shm").writeBytes(shmBytes)
        if (withConvert) f(".convert").writeText("ENC::$convertPass::5")
    }
    /** M4: a plaintext <db>, its WAL left as stray .previous-wal and -shm, no .convert. */
    private fun m4() { plaintextOnly(); f(".previous-wal").writeBytes(strayWal); f(".previous-shm").writeBytes(shmBytes) }
    private fun m3() { m4(); f(".convert").writeText("ENC::$walPass::5") }
    /** A delete seam that throws [Killed] right after it deletes [target] the first time; after that the process is dead. */
    private fun killAfterDeleting(target: File): (File) -> Boolean {
        var dead = false
        return { x -> if (dead) throw Killed(); val r = x.delete(); if (x.path == target.path) { dead = true; throw Killed() }; r }
    }
    /** A rename seam that throws [Killed] right after it renames [from] onto [to] the first time; after that the process is dead. */
    private fun killAfterRenaming(from: File, to: File): (File, File) -> Boolean {
        var dead = false
        return { a, b -> if (dead) throw Killed(); val r = a.renameTo(b); if (a.path == from.path && b.path == to.path) { dead = true; throw Killed() }; r }
    }
    /** A predicate that is true once for each of the listed renames (a forced rename failure). */
    private fun once(vararg pairs: Pair<File, File>): (File, File) -> Boolean {
        val left = pairs.map { it.first.path to it.second.path }.toMutableList()
        return { a, b -> left.remove(a.path to b.path) }
    }
    /** A rename seam that fails (once each) the listed renames. */
    private fun failing(vararg pairs: Pair<File, File>): (File, File) -> Boolean {
        val left = pairs.map { it.first.path to it.second.path }.toMutableList()
        return { a, b -> val hit = left.firstOrNull { it == a.path to b.path }; if (hit != null) { left.remove(hit); false } else a.renameTo(b) }
    }
    private fun killed(block: () -> Unit) { try { block(); fail("the kill must escape open()") } catch (k: Killed) { } }

    // ------------------------------------------------------------ T-1 to T-3: paths 1 and 2, and P-3

    /** T-1 (path 1): f7 + Lost. Negative control: red at 180a4dcd (:269 -> :297 deletes the stray, so export sees no WAL). */
    @Test fun walKeep_T1_f7_keyLost_theStrayFramesReachTheConversion() = walKeep {
        f7(); lostKey(); val conv = WalFake()
        assertTrue(ready(storage(conv).open()))
        assertArrayEquals("the .source-wal bytes inside export are the stray's", strayWal, conv.sourceWal)
    }

    /** T-1m: f7 + Missing. Negative control: red at 180a4dcd (:297). */
    @Test fun walKeep_T1m_f7_keyMissing_theStrayFramesReachTheConversion() = walKeep {
        f7(); val conv = WalFake()
        assertTrue(ready(storage(conv).open()))
        assertArrayEquals(strayWal, conv.sourceWal)
    }

    /** T-1u (L-12): f7 while the Keystore is down: CONVERSION_PENDING and nothing is touched. Control: the mutant "keyLost on Unavailable". */
    @Test fun walKeep_T1u_f7_keystoreDown_isPending_everyFileByteIdentical() = walKeep {
        f7(); sealKeyWith(MemoryCipher(), walPass)
        val before = allBytes()
        assertEquals(StorageFailure.CONVERSION_PENDING, failed(storage(cipher = keystoreDown).open()))
        assertEquals("nothing renamed, nothing deleted", before, allBytes())
        // The control: what keyLost would do in this state (the same state with the key Lost) changes the files, so the
        // byte-identity check above rejects a mutant that calls keyLost on Unavailable.
        lostKey(); val lostBefore = allBytes(); storage().open()
        assertTrue("keyLost changes the files", lostBefore != allBytes())
    }

    /** T-2 (path 2): M4 + OK. Negative control: red at 180a4dcd (:335 snapshots without the stray; :357 -> :297 deletes it). */
    @Test fun walKeep_T2_m4_keyOk_theStrayFramesReachTheConversion() = walKeep {
        m4(); sealKeyWith(MemoryCipher(), walPass); val conv = WalFake()
        assertTrue(ready(storage(conv).open()))
        assertArrayEquals(strayWal, conv.sourceWal)
    }

    /** T-2m: M4 + Missing. Negative control: red at 180a4dcd. */
    @Test fun walKeep_T2m_m4_keyMissing_theStrayFramesReachTheConversion() = walKeep {
        m4(); val conv = WalFake()
        assertTrue(ready(storage(conv).open()))
        assertArrayEquals(strayWal, conv.sourceWal)
    }

    /** T-3 (P-3, the DP-2 R2 re-check's LOW-6): M3 + Lost. Negative control: red at 180a4dcd (:265 -> :281). */
    @Test fun walKeep_T3_m3_keyLost_theStrayFramesReachTheConversion() = walKeep {
        m3(); lostKey(); val conv = WalFake()
        assertTrue(ready(storage(conv).open()))
        assertArrayEquals(strayWal, conv.sourceWal)
    }

    /** T-3b: M4 + Lost. Negative control: red at 180a4dcd (:265). */
    @Test fun walKeep_T3b_m4_keyLost_theStrayFramesReachTheConversion() = walKeep {
        m4(); lostKey(); val conv = WalFake()
        assertTrue(ready(storage(conv).open()))
        assertArrayEquals(strayWal, conv.sourceWal)
    }

    /** T-3m: M3 + Missing (:203-206; M3 leaves an encrypted .convert). Negative control: red at 180a4dcd (:265). */
    @Test fun walKeep_T3m_m3_keyMissing_theStrayFramesReachTheConversion() = walKeep {
        m3(); val conv = WalFake()
        assertTrue(ready(storage(conv).open()))
        assertArrayEquals(strayWal, conv.sourceWal)
    }

    // ------------------------------------------------------------ T-4, T-5: conflicts and zero-length mains refuse, keeping every file

    /** T-4a: a case-A CONTENT conflict, key OK. Negative control: red at 180a4dcd (:417 skips, then :421-423 pair and delete). */
    @Test fun walKeep_T4a_caseAConflict_keyOk_isInterrupted_everyFileKept() = walKeep {
        f7(); f(".previous-wal").writeBytes(ownWal); sealKeyWith(MemoryCipher(), walPass)
        val before = allBytes()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(walStorage().open()))
        assertEquals(before, allBytes())
    }

    /** T-4b: the same, key Lost: the key file is kept too. Negative control: red at 180a4dcd (:262 and :297). */
    @Test fun walKeep_T4b_caseAConflict_keyLost_isInterrupted_theKeyFileIsKept() = walKeep {
        f7(); f(".previous-wal").writeBytes(ownWal); lostKey()
        val before = allBytes()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(walStorage().open()))
        assertEquals(before, allBytes())
    }

    /** T-4c: a case-B CONTENT conflict. Negative control: red at 180a4dcd (:297). */
    @Test fun walKeep_T4c_caseBConflict_isInterrupted_everyFileKept() = walKeep {
        plaintextOnly(); f("-wal").writeBytes(ownWal); f(".previous-wal").writeBytes(strayWal); sealKeyWith(MemoryCipher(), walPass)
        val before = allBytes()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(walStorage().open()))
        assertEquals(before, allBytes())
    }

    private fun zeroByteDbWithFrames() { plaintextOnly(); f("").renameTo(f(".previous")); f("").writeBytes(noBytes); f("-wal").writeBytes(strayWal) }

    /** T-5 (case F): a 0-byte <db> with a CONTENT <db>-wal beside a plaintext .previous, key OK. Negative control: red (:419 -> :425 -> :297). */
    @Test fun walKeep_T5_zeroByteDbWithFrames_keyOk_isInterrupted_allKept() = walKeep {
        zeroByteDbWithFrames(); sealKeyWith(MemoryCipher(), walPass)
        val before = allBytes()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(walStorage().open()))
        assertEquals(before, allBytes())
    }

    /** T-5b: the same, key Lost. Negative control: red at 180a4dcd (:268). */
    @Test fun walKeep_T5b_zeroByteDbWithFrames_keyLost_isInterrupted_allKept() = walKeep {
        zeroByteDbWithFrames(); lostKey()
        val before = allBytes()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(walStorage().open()))
        assertEquals(before, allBytes())
    }

    /** T-5d: T-5 plus a verifying .convert: nothing moves. Negative control: red at 180a4dcd (:421-423 pair, then delete .previous). */
    @Test fun walKeep_T5d_zeroByteDbWithFrames_andAVerifyingConvert_isInterrupted_convertNotMoved() = walKeep {
        zeroByteDbWithFrames(); f(".convert").writeText("ENC::$walPass::5"); sealKeyWith(MemoryCipher(), walPass)
        val before = allBytes()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(walStorage().open()))
        assertEquals(before, allBytes())
    }

    /**
     * T-5c (R3): a 0-byte <db> with no side file is set aside as `<db>.kept-<t>` (0 bytes), then :425 restores and converts.
     * Negative controls: red at 180a4dcd (:419 deletes it, so no kept file); the mutant "refuse on any 0-byte main" fails Ready.
     */
    @Test fun walKeep_T5c_zeroByteDb_noSideFiles_isSetAside_thenReady() = walKeep {
        plaintextOnly(); f("").renameTo(f(".previous")); f("").writeBytes(noBytes); sealKeyWith(MemoryCipher(), walPass)
        assertTrue(ready(walStorage().open()))
        assertTrue("set aside, never deleted", keptAt("").exists()); assertKeptEmpty("")
        assertEquals("5", db.readText().split("::")[2])
    }

    // ------------------------------------------------------------ T-6, T-7: case C; case A needs an encrypted .convert (M-3)

    /** T-6: case C (an encrypted <db>, a .previous-* residue): Ready, the residue unchanged. Control: the mutant "fold C" moves it. */
    @Test fun walKeep_T6_caseC_isReady_theResidueIsLeftAlone() = walKeep {
        encrypted(walPass); sealKeyWith(MemoryCipher(), walPass); f(".previous-wal").writeBytes(strayWal)
        assertTrue(ready(walStorage().open()))
        assertArrayEquals("unchanged and not renamed", strayWal, f(".previous-wal").readBytes())
        assertFalse(f("-wal").exists()); assertTrue(keptFiles().isEmpty())
        assertEquals("the planner agrees: never fold into an encrypted main", StrayPlan.None,
            StrayPlanner.plan(StrayView(MainKind.ENCRYPTED, MainKind.ABSENT, MainKind.ABSENT, sides(), sides(SideKind.CONTENT), sides(), false, false)))
    }

    private fun sides(wal: SideKind = SideKind.ABSENT, shm: SideKind = SideKind.ABSENT, journal: SideKind = SideKind.ABSENT) = listOf(wal, shm, journal)

    /**
     * T-7 (M-3): f7 without .convert, a CONTENT <db>-wal, key OK: CONVERSION_INTERRUPTED, every file kept, the clock runs.
     * Negative controls: red at 180a4dcd (:415 folds, then :425 converts); the R1 rule (fold without .convert) plans a fold.
     */
    @Test fun walKeep_T7_f7WithoutConvert_contentStray_isInterrupted_theClockRuns() = walKeep {
        f7(withConvert = false); sealKeyWith(MemoryCipher(), walPass)
        val before = allBytes()
        val s = walStorage()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(s.open()))
        assertEquals(before, allBytes())
        assertNotNull("SD-1: a plaintext main is kept, so the clock runs", s.stuckSince)
        assertTrue("the R1 rule would fold here", StrayPlanner.plan(StrayView(MainKind.ABSENT, MainKind.PLAINTEXT, MainKind.ENCRYPTED,
            sides(SideKind.CONTENT, SideKind.CONTENT), sides(), sides(), false, false)) is StrayPlan.Moves)
    }

    /**
     * T-7s (R4, MED-2): f7 without .convert, only a -shm and an EMPTY -wal: both set aside, :425 restores, Ready. Negative
     * controls: red at 180a4dcd (no kept file: :415-418 fold them into .previous-*); the R3 rule (refuse without .convert) fails Ready.
     */
    @Test fun walKeep_T7s_f7WithoutConvert_onlyShmAndEmptyWal_areSetAside_thenReady() = walKeep {
        plaintextOnly(); f("").renameTo(f(".previous")); f("-shm").writeBytes(shmBytes); f("-wal").writeBytes(noBytes); sealKeyWith(MemoryCipher(), walPass)
        assertTrue(ready(walStorage().open()))
        assertArrayEquals(shmBytes, keptAt("-shm").readBytes()); assertKeptEmpty("-wal")
    }

    /** T-7e (M-3, source ii): an interrupted user Erase beside a Y4 .previous: the foreign frames are never paired. Negative control: red at 180a4dcd (folds them). */
    @Test fun walKeep_T7e_anInterruptedErase_besideAY4Previous_isInterrupted_neverPaired() = walKeep {
        plaintextOnly(); f("").renameTo(f(".previous")); f("-wal").writeBytes("frames Room wrote".toByteArray()); sealKeyWith(MemoryCipher(), walPass)
        val before = allBytes()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(walStorage().open()))
        assertEquals(before, allBytes()); assertFalse("never paired with .previous", f(".previous-wal").exists())
    }

    // ------------------------------------------------------------ T-8: .convert moves with its side files (F-7, L-1)

    /** T-8: export writes .convert-wal; a normal conversion: <db>-wal holds those bytes. Negative control: red at 180a4dcd (:362 -> :368). */
    @Test fun walKeep_T8_aNormalConversion_movesTheConvertWalWithItsMain() = walKeep {
        plaintextOnly(); sealKeyWith(MemoryCipher(), walPass)
        assertTrue(ready(walStorage(WalFake(writeWal = convertWal)).open()))
        assertArrayEquals(convertWal, f("-wal").readBytes()); assertFalse(f(".convert-wal").exists())
    }

    /** T-8b: f7 + key OK with .convert-wal: after :422 <db>-wal holds its bytes. Negative control: red at 180a4dcd (:423). */
    @Test fun walKeep_T8b_f7_keyOk_theConvertWalMovesAtLine422() = walKeep {
        f7(); f(".convert-wal").writeBytes(convertWal); sealKeyWith(MemoryCipher(), walPass)
        assertTrue(ready(walStorage().open()))
        assertArrayEquals(convertWal, f("-wal").readBytes()); assertFalse(f(".previous").exists())
    }

    // ------------------------------------------------------------ T-9: files with no committed frame are set aside (L-6, R3)

    /** T-9 (a): a -shm conflict: both -shm set aside byte-identical, the -wal folded, Ready. Control: the mutant "refuse on any conflict" fails Ready. */
    @Test fun walKeep_T9a_aShmConflict_bothShmSetAside_theWalFolded_ready() = walKeep {
        val prevShm = ByteArray(32) { 4 }
        f7(); f(".previous-shm").writeBytes(prevShm); sealKeyWith(MemoryCipher(), walPass)
        assertTrue(ready(walStorage().open()))
        assertArrayEquals(shmBytes, keptAt("-shm").readBytes()); assertArrayEquals(prevShm, keptAt(".previous-shm").readBytes())
        assertEquals("only the two -shm files", 2, keptFiles().size)
    }

    /** T-9 (b): a 0-byte <db> with a 0-byte -journal beside a plaintext .previous: both set aside, Ready. Control: "delete instead of set aside" leaves no kept file. */
    @Test fun walKeep_T9b_zeroByteDbAndJournal_areSetAside_ready() = walKeep {
        plaintextOnly(); f("").renameTo(f(".previous")); f("").writeBytes(noBytes); f("-journal").writeBytes(noBytes); sealKeyWith(MemoryCipher(), walPass)
        assertTrue(ready(walStorage().open()))
        assertTrue(keptAt("").exists() && keptAt("-journal").exists()); assertEquals(0L, keptAt("").length() + keptAt("-journal").length())
    }

    /** T-9 (c): a zero-length .previous-wal target and a CONTENT <db>-wal stray: the empty target set aside, the frames folded, Ready. */
    @Test fun walKeep_T9c_anEmptyTarget_isSetAside_theFramesFold_ready() = walKeep {
        val conv = WalFake()
        f7(convertPass = "8".repeat(64)); f("-shm").delete(); f(".previous-wal").writeBytes(noBytes); sealKeyWith(MemoryCipher(), walPass)
        assertTrue(ready(walStorage(conv).open()))
        assertKeptEmpty(".previous-wal")
        assertArrayEquals("the folded frames were converted with the original", strayWal, conv.sourceWal)
    }

    /** T-9 (d): as (a) with a kept name already present: R1's refusal, every file byte-identical. Control: an overwrite of the kept name changes it. */
    @Test fun walKeep_T9d_aKeptNameAlreadyPresent_refuses_everyFileByteIdentical() = walKeep {
        f7(); f(".previous-shm").writeBytes(ByteArray(32) { 4 }); keptAt("-shm").writeBytes("an older kept file".toByteArray()); sealKeyWith(MemoryCipher(), walPass)
        val before = allBytes()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(walStorage().open()))
        assertEquals(before, allBytes())
    }

    // ------------------------------------------------------------ T-10: N-1 to N-4 (no plaintext main: no clock, M-4 c)

    /** N-1: <db> absent, an ENCRYPTED .previous, CONTENT <db>-* strays. Negative control: red at 180a4dcd (:297 deletes the strays). */
    @Test fun walKeep_T10_n1_encryptedPrevious_contentStrays_isInterrupted_noClock() = walKeep {
        f(".previous").apply { parentFile?.mkdirs(); writeBytes(ByteArray(64) { (it * 7 + 3).toByte() }) }; f("-wal").writeBytes(strayWal); sealKeyWith(MemoryCipher(), walPass)
        val before = allBytes(); val s = walStorage()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(s.open()))
        assertEquals(before, allBytes()); assertNull("no plaintext main, so no clock", s.stuckSince)
    }

    /** N-2: a 0-byte <db> with CONTENT side files, an ENCRYPTED .previous. Negative control: red at 180a4dcd (:419, then :425 -> :297). */
    @Test fun walKeep_T10_n2_zeroByteDbWithFrames_encryptedPrevious_isInterrupted_noClock() = walKeep {
        f("").apply { parentFile?.mkdirs(); writeBytes(noBytes) }; f("-wal").writeBytes(strayWal); f(".previous").writeBytes(ByteArray(64) { (it * 5 + 1).toByte() })
        sealKeyWith(MemoryCipher(), walPass)
        val before = allBytes(); val s = walStorage()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(s.open()))
        assertEquals(before, allBytes()); assertNull(s.stuckSince)
    }

    private fun n3(strays: Boolean) {
        f(".previous").apply { parentFile?.mkdirs(); writeBytes(ByteArray(64) { (it * 7 + 3).toByte() }) }; f(".previous-wal").writeBytes(ownWal)
        f(".convert").writeText("ENC::$walPass::5"); sealKeyWith(MemoryCipher(), walPass)
        if (strays) { f("-shm").writeBytes(shmBytes); f("-journal").writeBytes(noBytes) }
    }

    /** N-3 (i) (R5, MED-3): a verifying .convert, <db> absent, an ENCRYPTED .previous with a CONTENT WAL, no strays: nothing moves. Control: R4's :423 deletes .previous. */
    @Test fun walKeep_T10_n3i_aVerifyingConvert_besideAnEncryptedPrevious_nothingMoves() = walKeep {
        n3(strays = false)
        val before = allBytes(); val s = walStorage()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(s.open()))
        assertEquals(".convert not moved; .previous's set byte-identical", before, allBytes()); assertNull(s.stuckSince)
    }

    /** N-3 (ii): the same with only -shm and empty strays: they are set aside (A-prime), and nothing else moves. */
    @Test fun walKeep_T10_n3ii_withShmAndEmptyStrays_theyAreSetAside_nothingElseMoves() = walKeep {
        n3(strays = true)
        val prev = f(".previous").readBytes(); val prevWal = f(".previous-wal").readBytes(); val convert = f(".convert").readBytes()
        val s = walStorage()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(s.open()))
        assertArrayEquals(prev, f(".previous").readBytes()); assertArrayEquals(prevWal, f(".previous-wal").readBytes()); assertArrayEquals(convert, f(".convert").readBytes())
        assertArrayEquals(shmBytes, keptAt("-shm").readBytes()); assertKeptEmpty("-journal"); assertNull(s.stuckSince)
    }

    /** N-4: only .convert exists and one of its own side names collides with a stray <db>-s. Negative control: red at 180a4dcd (:408-409). */
    @Test fun walKeep_T10_n4_onlyConvert_itsOwnSideNameCollides_isInterrupted_noClock() = walKeep {
        f(".convert").apply { parentFile?.mkdirs(); writeText("ENC::$walPass::5") }; f(".convert-wal").writeBytes(convertWal); f("-wal").writeBytes(strayWal)
        sealKeyWith(MemoryCipher(), walPass)
        val before = allBytes(); val s = walStorage()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(s.open()))
        assertEquals(before, allBytes()); assertNull(s.stuckSince)
    }

    // ------------------------------------------------------------ T-11: nothing is deleted on these paths (R4 scope, MED-3)

    private val wrapper = setOf("strayPlanHolds", "applyMoves", "setAside", "setAsideOtherMain", "refuseStrays")
    /** T-11 (1): no delete call is made by the strayPlan wrapper, the set-aside helpers, or F-3's and F-5's OTHER-main branches. */
    private fun scopedDeletes(ops: List<WalKeepLedger.Op>) = ops.filter { it.delete && it.frames.any { f -> f in wrapper } }

    private fun t11(setup: () -> Unit, expectReady: Boolean?) {
        clean(); keptFiles().forEach { it.delete() }; setup()
        val ledger = WalKeepLedger(db, keyFile)
        val r = walStorage(deleteFile = { ledger.delete(it) }, renameFile = { a, b -> ledger.rename(a, b) }).open()
        if (expectReady != null) assertEquals("$r", expectReady, ready(r))
        assertEquals("T-11 (1)", emptyList<String>(), scopedDeletes(ledger.ops).map { it.file.name })
        assertEquals("T-11 (2): every recorded delete is on I-4's approved list", emptyList<String>(), ledger.violations)
        keptFiles().forEach { it.delete() }
    }

    @Test fun walKeep_T11_nothingIsDeletedOnTheWalKeepPaths() = walKeep {
        t11({ f7(); f(".previous-shm").writeBytes(ByteArray(32) { 4 }); sealKeyWith(MemoryCipher(), walPass) }, true)                // T-9 (a)
        t11({ plaintextOnly(); f("").renameTo(f(".previous")); f("").writeBytes(noBytes); f("-journal").writeBytes(noBytes); sealKeyWith(MemoryCipher(), walPass) }, true) // T-9 (b)
        t11({ f7(convertPass = "8".repeat(64)); f("-shm").delete(); f(".previous-wal").writeBytes(noBytes); sealKeyWith(MemoryCipher(), walPass) }, true) // T-9 (c)
        t11({ f7(); f(".previous-shm").writeBytes(ByteArray(32) { 4 }); keptAt("-shm").writeBytes("older".toByteArray()); sealKeyWith(MemoryCipher(), walPass) }, false) // T-9 (d)
        t11({ plaintextOnly(); f("").renameTo(f(".previous")); f("").writeBytes(noBytes); sealKeyWith(MemoryCipher(), walPass) }, true) // T-5c
        t11({ plaintextOnly(); f("").renameTo(f(".previous")); f("-shm").writeBytes(shmBytes); f("-wal").writeBytes(noBytes); sealKeyWith(MemoryCipher(), walPass) }, true) // T-7s
        t11({ plaintextOnly(); f(".previous").writeBytes(ByteArray(64) { (it * 7 + 3).toByte() }); f(".previous-wal").writeBytes(ownWal); lostKey() }, false) // T-13
        t11({ encrypted(walPass); sealKeyWith(MemoryCipher(), walPass); plaintextAt(f(".previous")); f(".convert-wal").writeBytes(convertWal) }, true) // T-15's healing open
        t11({ plaintextOnly(); f(".previous").writeBytes("short".toByteArray()); f(".previous-shm").writeBytes(shmBytes); lostKey() }, true) // F-3: an OTHER .previous
        t11({ plaintextOnly(); f("").renameTo(f(".previous")); f("").writeBytes("short".toByteArray()); f("-shm").writeBytes(shmBytes); lostKey() }, true) // F-3: an OTHER <db>
        // Controls: a planted deleteFile(shm) in the wrapper trips (1); a delete off the list trips (2).
        val planted = WalKeepLedger.Op(1, 1, true, f("-shm"), null, listOf("applyMoves", "strayPlanHolds"), "applyMoves", true, "pre")
        assertTrue("(1) trips", scopedDeletes(listOf(planted)).isNotEmpty())
        val ledger = WalKeepLedger(db, keyFile)
        f("-shm").writeBytes(shmBytes); ledger.delete(f("-shm"), siteOverride = "strayPlanHolds")
        assertTrue("(2) trips", ledger.violations.isNotEmpty())
    }

    // ------------------------------------------------------------ T-13: keyLost never deletes an ENCRYPTED .previous (MED-4)

    /** T-13: a plaintext <db>, an ENCRYPTED .previous with a CONTENT WAL, key Lost. Negative control: red at 180a4dcd (:265 and :262 delete). */
    @Test fun walKeep_T13_encryptedPrevious_keyLost_isInterrupted_everyFileAndTheKeyKept() = walKeep {
        plaintextOnly(); f(".previous").writeBytes(ByteArray(64) { (it * 7 + 3).toByte() }); f(".previous-wal").writeBytes(ownWal); lostKey()
        val before = allBytes(); val s = walStorage()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(s.open()))
        assertEquals(before, allBytes()); assertNotNull(s.stuckSince)
    }

    /** T-13m (R5, LOW-7): the same with no key file (Missing, :203-206). Negative control: red at 180a4dcd (:265). */
    @Test fun walKeep_T13m_encryptedPrevious_keyMissing_isInterrupted_stillNoKeyFile() = walKeep {
        plaintextOnly(); f(".previous").writeBytes(ByteArray(64) { (it * 7 + 3).toByte() }); f(".previous-wal").writeBytes(ownWal)
        val before = allBytes(); val s = walStorage()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(s.open()))
        assertEquals(before, allBytes()); assertFalse(keyFile.exists()); assertNotNull(s.stuckSince)
    }

    // ------------------------------------------------------------ T-14: shapes 1 and 2 (MED-2)

    /** T-14 (a) shape 1: the check in place fails (the S-f fault), a kill inside :375 after the main: CONVERSION_INTERRUPTED. Control: fold without .convert gives Ready. */
    @Test fun walKeep_T14a_shape1_contentWal_isInterrupted_everyFileKept() = walKeep {
        plaintextOnly(); sealKeyWith(MemoryCipher(), walPass)
        killed { walStorage(KeyVanishes(writeWal = convertWal), deleteFile = killAfterDeleting(db)).open() }
        assertTrue("shape 1", !db.exists() && f("-wal").readBytes().contentEquals(convertWal) && DatabaseStorage.isPlaintextDb(f(".previous")))
        val before = allBytes()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(walStorage().open()))
        assertEquals(before - keyName, allBytes() - keyName)                              // the next start made a new key (Missing)
    }

    /** T-14 (b): the same with an EMPTY -wal and a -shm: set aside, :425 restores and converts, Ready. Control: "refuse on empty" fails Ready. */
    @Test fun walKeep_T14b_shape1_emptyWalAndShm_areSetAside_thenReady() = walKeep {
        plaintextOnly(); sealKeyWith(MemoryCipher(), walPass)
        killed { walStorage(KeyVanishes(writeWal = noBytes, writeShm = shmBytes), deleteFile = killAfterDeleting(db)).open() }
        assertTrue(ready(walStorage().open()))
        assertKeptEmpty("-wal"); assertArrayEquals(shmBytes, keptAt("-shm").readBytes())
    }

    private fun interruptedSwapWithStrays(wal: ByteArray) {
        plaintextOnly(); f("").renameTo(f(".previous")); encrypted("e".repeat(64)); f("-wal").writeBytes(wal); f("-shm").writeBytes(shmBytes); lostKey()
    }

    /** T-14k (a) shape 2: a kill inside :268 after the main: CONVERSION_INTERRUPTED; a new key file exists (the next start is Missing). */
    @Test fun walKeep_T14ka_shape2_contentWal_isInterrupted_theOriginalAndStraysKept() = walKeep {
        interruptedSwapWithStrays("the encrypted copy's frames".toByteArray())
        killed { walStorage(deleteFile = killAfterDeleting(db)).open() }
        val prev = f(".previous").readBytes(); val wal = f("-wal").readBytes()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(walStorage().open()))
        assertArrayEquals(prev, f(".previous").readBytes()); assertArrayEquals(wal, f("-wal").readBytes())
        assertTrue("a new key file: createKey ran before recovery", keyFile.exists())
    }

    /** T-14k (b): the same with an EMPTY -wal and a -shm: set aside, Ready. */
    @Test fun walKeep_T14kb_shape2_emptyWalAndShm_areSetAside_thenReady() = walKeep {
        interruptedSwapWithStrays(noBytes)
        killed { walStorage(deleteFile = killAfterDeleting(db)).open() }
        assertTrue(ready(walStorage().open()))
        assertKeptEmpty("-wal")
    }

    // ------------------------------------------------------------ T-15: a kill or failed rollback inside F-7 (MED-1)

    /** T-15 (a): a kill at :362 after .convert -> <db>: case H folds .convert-wal back; Ready; <db>-wal holds its bytes. Control: red at 180a4dcd (:426 deletes the orphan). */
    @Test fun walKeep_T15a_aKillInsideF7_at362_caseHFoldsItBack() = walKeep {
        plaintextOnly(); sealKeyWith(MemoryCipher(), walPass)
        killed { walStorage(WalFake(writeWal = convertWal), renameFile = killAfterRenaming(f(".convert"), db)).open() }
        assertTrue("an orphan beside an encrypted <db> not in use", orphan() && DatabaseStorage.isEncryptedDb(db))
        assertTrue(ready(walStorage().open()))
        assertArrayEquals(convertWal, f("-wal").readBytes()); assertFalse(orphan())
    }

    /** T-15 (b): the same at :422 (the f7 route). */
    @Test fun walKeep_T15b_aKillInsideF7_at422_caseHFoldsItBack() = walKeep {
        f7(); f(".convert-wal").writeBytes(convertWal); sealKeyWith(MemoryCipher(), walPass)
        killed { walStorage(renameFile = killAfterRenaming(f(".convert"), db)).open() }
        assertTrue(orphan())
        assertTrue(ready(walStorage().open()))
        assertArrayEquals(convertWal, f("-wal").readBytes())
    }

    /** T-15 (c): a failed rollback (.convert-wal -> <db>-wal fails, then the main's rollback fails): CONVERSION_FAILED, then H, Ready. */
    @Test fun walKeep_T15c_aFailedRollback_isFailedThenReady_theBytesKept() = walKeep {
        plaintextOnly(); sealKeyWith(MemoryCipher(), walPass)
        val r = walStorage(WalFake(writeWal = convertWal), renameFile = failing(f(".convert-wal") to f("-wal"), db to f(".convert"))).open()
        assertEquals(StorageFailure.CONVERSION_FAILED, failed(r))
        assertTrue("the guarded :365 deleted nothing", f(".convert-wal").readBytes().contentEquals(convertWal))
        assertTrue(ready(walStorage().open()))
        assertArrayEquals(convertWal, f("-wal").readBytes())
        // The mutant "a P-9 delete without the main-present guard" is StorageKillHarnessTest control (v): it trips I-5 here.
    }

    // ------------------------------------------------------------ T-16, T-17

    /** T-16 (a): F-3's OTHER-.previous set-aside with the main's own kept name present: nothing renamed. Control: a check that skips the main renames the -shm. */
    @Test fun walKeep_T16a_otherPreviousSetAside_itsKeptNameTaken_refuses_nothingRenamed() = walKeep {
        plaintextOnly(); f(".previous").writeBytes("short".toByteArray()); f(".previous-shm").writeBytes(shmBytes); lostKey()
        keptAt(".previous").writeBytes("older".toByteArray())
        val before = allBytes()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(walStorage().open()))
        assertEquals(before, allBytes())
        assertFalse("the -shm was not renamed first", keptAt(".previous-shm").exists())
    }

    /** T-16 (b): F-5's 0-byte-main set-aside with its kept name present: nothing renamed. */
    @Test fun walKeep_T16b_zeroByteMainSetAside_itsKeptNameTaken_refuses_nothingRenamed() = walKeep {
        plaintextOnly(); f("").renameTo(f(".previous")); f("").writeBytes(noBytes); f("-shm").writeBytes(shmBytes); sealKeyWith(MemoryCipher(), walPass)
        keptAt("").writeBytes("older".toByteArray())
        val before = allBytes()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(walStorage().open()))
        assertEquals(before, allBytes())
    }

    private fun usedEncrypted() { encrypted(walPass); sealKeyWith(MemoryCipher(), walPass); prefs.edit().putLong("encrypted_db_in_use_since", 1L).commit() }

    /** T-17 (a) (N-5): an ENCRYPTED <db> in use with an orphaned CONTENT .convert-wal: CONVERSION_INTERRUPTED, no clock, all kept. Control: red at 180a4dcd (:411). */
    @Test fun walKeep_T17a_aContentOrphanBesideADbInUse_isInterrupted_noClock() = walKeep {
        usedEncrypted(); f(".convert-wal").writeBytes(convertWal)
        val before = allBytes(); val s = walStorage()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(s.open()))
        assertEquals(before, allBytes()); assertNull(s.stuckSince)
    }

    /** T-17 (b): only an orphaned .convert-shm: set aside, Ready. Control: the mutant "H folds into a <db> in use" would put it at <db>-shm. */
    @Test fun walKeep_T17b_anOrphanShmBesideADbInUse_isSetAside_ready() = walKeep {
        usedEncrypted(); f(".convert-shm").writeBytes(shmBytes)
        assertTrue(ready(walStorage().open()))
        assertArrayEquals(shmBytes, keptAt(".convert-shm").readBytes()); assertFalse(f("-shm").exists())
    }

    // ------------------------------------------------------------ T-18, T-18d: shape 3 and the double faults (main first stays)

    /** T-18 (a): a kill inside :425's main-first P-9 delete with a CONTENT .convert-wal: CONVERSION_INTERRUPTED, kept, the clock runs. */
    @Test fun walKeep_T18a_shape3_at425_content_isInterrupted() = walKeep {
        f7(convertPass = "8".repeat(64)); f(".convert-wal").writeBytes(convertWal); sealKeyWith(MemoryCipher(), walPass)
        killed { walStorage(deleteFile = killAfterDeleting(f(".convert"))).open() }
        val before = allBytes(); val s = walStorage()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(s.open()))
        assertEquals(before, allBytes()); assertNotNull(s.stuckSince)
        assertTrue("never a kept CONTENT file (the mutant 'H sets CONTENT aside')", keptFiles().none { it.readBytes().contentEquals(convertWal) })
    }

    /** T-18 (a), EMPTY: the orphan is set aside, then Ready. */
    @Test fun walKeep_T18a_shape3_at425_empty_isSetAside_thenReady() = walKeep {
        f7(convertPass = "8".repeat(64)); f(".convert-wal").writeBytes(noBytes); f(".convert-shm").writeBytes(shmBytes); sealKeyWith(MemoryCipher(), walPass)
        killed { walStorage(deleteFile = killAfterDeleting(f(".convert"))).open() }
        assertTrue(ready(walStorage().open()))
        assertKeptEmpty(".convert-wal"); assertArrayEquals(shmBytes, keptAt(".convert-shm").readBytes())
    }

    /** T-18 (b) fixture (R7, LOW-2): the original has its main and an EMPTY -shm; M1's -shm rename and the main's rollback fail. */
    private fun t18b(wal: ByteArray, shm: ByteArray?) {
        plaintextOnly(); f("-shm").writeBytes(noBytes); sealKeyWith(MemoryCipher(), walPass)
        killed { walStorage(WalFake(writeWal = wal, writeShm = shm), renameFile = failing(f("-shm") to f(".previous-shm"), f(".previous") to db),
            deleteFile = killAfterDeleting(f(".convert"))).open() }
        assertTrue("the double fault: no <db>, a plaintext .previous, an EMPTY <db>-shm stray", !db.exists() && DatabaseStorage.isPlaintextDb(f(".previous")))
    }

    /** T-18 (b): :359 after :357 fails and its rollback fails (<db> absent): main first; a CONTENT orphan refuses. Control: the mutants (no rename seam at 180a4dcd). */
    @Test fun walKeep_T18b_theM1DoubleFault_at359_content_isInterrupted() = walKeep {
        t18b(convertWal, null)
        val before = allBytes(); val s = walStorage()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(s.open()))
        assertEquals(before, allBytes()); assertNotNull(s.stuckSince)
    }

    @Test fun walKeep_T18b_theM1DoubleFault_at359_empty_isSetAside_thenReady() = walKeep {
        t18b(noBytes, shmBytes)
        assertTrue(ready(walStorage().open()))
        assertKeptEmpty(".convert-wal"); assertKeptEmpty("-shm")
    }

    private fun t18c(wal: ByteArray, shm: ByteArray?) {
        plaintextOnly(); sealKeyWith(MemoryCipher(), walPass)
        killed { walStorage(WalFake(writeWal = wal, writeShm = shm), renameFile = failing(f(".convert") to db, f(".previous") to db),
            deleteFile = killAfterDeleting(f(".convert"))).open() }
        assertTrue(!db.exists() && DatabaseStorage.isPlaintextDb(f(".previous")))
    }

    /** T-18 (c): :365 after :362 fails and :364's restore fails (<db> absent): main first; a CONTENT orphan refuses. */
    @Test fun walKeep_T18c_theF7DoubleFault_at365_content_isInterrupted() = walKeep {
        t18c(convertWal, null)
        val before = allBytes(); val s = walStorage()
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(s.open()))
        assertEquals(before, allBytes()); assertNotNull(s.stuckSince)
    }

    @Test fun walKeep_T18c_theF7DoubleFault_at365_empty_isSetAside_thenReady() = walKeep {
        t18c(noBytes, shmBytes)
        assertTrue(ready(walStorage().open()))
        assertKeptEmpty(".convert-wal")
    }

    /**
     * T-18d (R5, MED-1): why main first stays at :425. With the sides-first mutant, a kill after .convert-wal and before the main
     * leaves a stripped .convert; if verified(tmp) then passes, it is adopted at :421-422, :423 retires the plaintext, and the
     * .convert-wal bytes are lost (I-1a). Correct code (main first) reaches T-18 (a) instead and keeps them.
     */
    @Test fun walKeep_T18d_sidesFirstAt425_wouldLoseTheBytes_mainFirstKeepsThem() = walKeep {
        // The mutant's run: the folded f7 state with a CONTENT .convert-wal; its sides-first delete at :425 removes the journal, the
        // -shm and the -wal, then the kill lands before the main. The stripped .convert verifies on the next open.
        f7(); f("-wal").renameTo(f(".previous-wal")); f("-shm").renameTo(f(".previous-shm")); sealKeyWith(MemoryCipher(), walPass)
        f(".convert-wal").writeBytes(convertWal); f(".convert-wal").delete()
        assertTrue(ready(walStorage().open()))
        assertFalse("on the mutant the .convert-wal bytes exist nowhere: it must fail", holds(convertWal))
        // Correct code: :421's check fails once (a passing fault), :425 deletes main first, the kill leaves the bytes for case H.
        clean(); keptFiles().forEach { it.delete() }
        f7(); f(".convert-wal").writeBytes(convertWal); sealKeyWith(MemoryCipher(), walPass)
        val failsOnce = object : Fake() { var n = 0; override fun verify(target: File, passphrase: String): DatabaseCensus { if (target.name == "$name.convert" && n++ == 0) error("a passing fault"); return super.verify(target, passphrase) } }
        killed { walStorage(failsOnce, deleteFile = killAfterDeleting(f(".convert"))).open() }
        assertEquals(StorageFailure.CONVERSION_INTERRUPTED, failed(walStorage().open()))
        assertTrue("main first: the bytes are kept", holds(convertWal))
    }

    // ------------------------------------------------------------ T-19: a kill at every operation inside each side-files-first site

    private class Site(val name: String, val site: String, val setup: () -> Unit, val converter: () -> DatabaseConverter,
                       val failRename: () -> ((File, File) -> Boolean)?, val failDelete: ((WalKeepLedger, File) -> Boolean)? = null)

    private fun sites(): List<Site> = listOf(
        Site(":264", "keyLost", { f7(); f(".convert-wal").writeBytes(convertWal); lostKey() }, { WalFake() }, { null }),
        // R6 (LOW-5), R7 (LOW-3): all four .convert* deletes at :411 fail first, so :327 meets a .convert with its CONTENT WAL.
        Site(":327", "encryptExisting", { plaintextOnly(); f(".convert").writeText("ENC::${"8".repeat(64)}::5"); f(".convert-wal").writeBytes(convertWal); sealKeyWith(MemoryCipher(), walPass) },
            { WalFake() }, { null }, { l, x -> x.name.startsWith("$name.convert") && "recoverInterruptedConversion" in l.frames() }),
        Site(":340", "encryptExisting", { plaintextOnly(); sealKeyWith(MemoryCipher(), walPass) }, {
            object : WalFake(writeWal = convertWal) {
                override fun export(source: File, target: File, passphrase: String): DatabaseCensus {
                    super.export(source, target, passphrase); if (exports == 1) throw java.io.IOException("write failed: ENOSPC (No space left on device)"); return DatabaseCensus(16, mapOf("t" to 5L))
                }
            }
        }, { null }),
        Site(":402", "recoverInterruptedConversion", { usedEncrypted(); plaintextAt(f(".previous")); f(".convert").writeText("ENC::$walPass::5"); f(".convert-wal").writeBytes(convertWal) }, { WalFake() }, { null }),
        Site(":426", "recoverInterruptedConversion", { encrypted(walPass); sealKeyWith(MemoryCipher(), walPass); plaintextAt(f(".previous")); f(".convert").writeText("ENC::$walPass::5"); f(".convert-wal").writeBytes(convertWal) }, { WalFake() }, { null }),
        Site(":411 with <db>", "recoverInterruptedConversion", { plaintextOnly(); f(".convert").writeText("ENC::$walPass::5"); f(".convert-wal").writeBytes(convertWal); sealKeyWith(MemoryCipher(), walPass) }, { WalFake() }, { null }),
        // R6: :359 with <db> (the :357 set-aside fails and rolls back) and :365 with <db> (:362 fails and :364 restores).
        Site(":359 with <db>", "promote", { plaintextOnly(); sealKeyWith(MemoryCipher(), walPass) }, { WalFake(writeWal = convertWal) }, { once(db to f(".previous")) }),
        Site(":365 with <db>", "promote", { plaintextOnly(); sealKeyWith(MemoryCipher(), walPass) }, { WalFake(writeWal = convertWal) }, { once(f(".convert") to db) }),
    )

    /** The 1-based operation numbers of the site's side-files-first block (journal, -shm, -wal, then the main). */
    private fun blockOf(s: Site, ledger: WalKeepLedger): List<Int> {
        val ops = ledger.ops
        val i = ops.indices.firstOrNull { j -> j + 3 < ops.size && (0..3).all { d -> ops[j + d].delete && ops[j + d].site == s.site && ledger.kindOf(ops[j + d].file) == WalKeepLedger.Kind.CONVERT } &&
            ops[j].file.name.endsWith("-journal") && ops[j + 3].file.name == "$name.convert" }
        checkNotNull(i) { "${s.name}: no side-files-first block in ${ops.map { it.site + ":" + it.file.name }}" }
        return (i until i + 4).map { ops[it].index }
    }

    private fun runSite(s: Site, killAt: Int): WalKeepLedger {
        clean(); keptFiles().forEach { it.delete() }; s.setup()
        val ledger = WalKeepLedger(db, keyFile)
        ledger.killAt = killAt
        s.failDelete?.let { fd -> ledger.failDelete = { x -> fd(ledger, x) } }
        s.failRename()?.let { ledger.failRename = it }
        try {
            walStorage(s.converter(), deleteFile = { ledger.delete(it) }, renameFile = { a, b -> ledger.rename(a, b) }).open()
        } catch (k: Killed) { }
        return ledger
    }

    /** T-19 (R5, MED-1 (c); widened in R6): after every kill no .convert-* exists without its main, and the next open never refuses on H. */
    @Test fun walKeep_T19_aKillAtEveryOperationInsideEachSidesFirstSite_leavesNoOrphan() = walKeep {
        for (s in sites()) {
            val dry = runSite(s, Int.MAX_VALUE)
            val block = blockOf(s, dry)
            for (k in block) {
                val l = runSite(s, k)
                assertTrue("${s.name} k=$k: the kill must land", l.ops.size == k)
                assertFalse("${s.name} k=$k: no .convert-* without its main", orphan())
                val next = walStorage().open()
                assertEquals("${s.name} k=$k: the next open reaches the shipped outcome", "READY", if (next is DatabaseStorage.Opened.Ready) "READY" else failed(next).name)
                keptFiles().forEach { it.delete() }
            }
        }
        // Control: a per-site main-first mutant, killed after the main delete, leaves an orphan that the assertion detects.
        clean(); f(".convert").apply { parentFile?.mkdirs(); writeText("ENC::$walPass::5") }; f(".convert-wal").writeBytes(convertWal)
        f(".convert").delete()
        assertTrue("main first leaves an orphan", orphan())
    }
}
