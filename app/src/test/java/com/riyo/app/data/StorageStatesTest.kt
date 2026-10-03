package com.riyo.app.data

import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.DatabaseCensus
import com.riyo.app.data.local.DatabaseConverter
import com.riyo.app.data.local.DatabaseStorage
import com.riyo.app.data.local.IdHash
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

    private fun storage(c: DatabaseConverter = Fake(), cipher: SecretCipher = MemoryCipher(), free: Long = Long.MAX_VALUE) =
        DatabaseStorage(context, cipher, c, name = name, keyFileName = keyName, freeSpace = { free })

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
}
