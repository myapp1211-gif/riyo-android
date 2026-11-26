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
import com.riyo.app.data.local.StorageFailure
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
