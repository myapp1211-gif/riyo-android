package com.riyo.app.data

import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.DatabaseCensus
import com.riyo.app.data.local.DatabaseConverter
import com.riyo.app.data.local.DatabaseStorage
import com.riyo.app.data.local.MemoryCipher
import com.riyo.app.data.local.RIYO_DB_VERSION
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.StorageFailure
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
 * DP-2 (D-S2), Option A: Riyo never erases its database on a version comparison. A stored database newer than this build is
 * refused (NEWER_DATA) and every file is kept; a database that is the same or older opens as before. The Room fallback that
 * silently recreated the database on a downgrade is gone. SQLCipher can't load in this JVM, so the converter is a file-level
 * stand-in (as in StorageStatesTest); Room's own downgrade behaviour is tested here with the framework SQLite.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StorageNewerDataTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val name = "newer-test.db"
    private val keyName = "newer-test.key"
    private val db get() = context.getDatabasePath(name)
    private val keyFile get() = File(context.filesDir, keyName)
    private fun f(suffix: String) = File(db.path + suffix)
    private val prefs get() = context.getSharedPreferences(DatabaseStorage.PREFS, 0)
    private val cipher = MemoryCipher()
    private val pass = "c".repeat(64)

    @Before fun clean() {
        listOf("", ".source", ".convert", ".previous").forEach { b -> listOf("", "-wal", "-shm", "-journal").forEach { f(b + it).delete() } }
        keyFile.delete(); File(keyFile.path + ".tmp").delete(); prefs.edit().clear().commit()
        context.getDatabasePath(RiyoDatabase.NAME).let { p -> listOf("", "-wal", "-shm", "-journal").forEach { File(p.path + it).delete() } }
    }
    @After fun tidy() = clean()

    /** A file-level SQLCipher stand-in that reports a chosen schema version. */
    private class Reader(val version: Int) : DatabaseConverter {
        var exported = 0
        override fun export(source: File, target: File, passphrase: String): DatabaseCensus { exported++; error("export must not be called") }
        override fun verify(target: File, passphrase: String): DatabaseCensus {
            val p = target.readText().split("::")
            check(p[0] == "ENC" && p[1] == passphrase) { "wrong key" }
            return DatabaseCensus(version, mapOf("t" to p[2].toLong()))
        }
    }

    private fun storage(c: DatabaseConverter) = DatabaseStorage(context, cipher, c, name = name, keyFileName = keyName, freeSpace = { Long.MAX_VALUE })
    private fun encryptedWithKey() {
        db.parentFile?.mkdirs(); db.writeText("ENC::$pass::5")
        keyFile.apply { parentFile?.mkdirs(); writeBytes(cipher.seal(pass.toByteArray())) }
    }

    @Test fun aDatabaseFromANewerVersionIsRefused_andNothingIsDeleted() {
        encryptedWithKey()
        val dbBefore = db.readBytes(); val keyBefore = keyFile.readBytes()
        val reader = Reader(RIYO_DB_VERSION + 1)
        val r = storage(reader).open()
        assertTrue("expected a refusal, got $r", r is DatabaseStorage.Opened.Failed)
        assertEquals(StorageFailure.NEWER_DATA, (r as DatabaseStorage.Opened.Failed).kind)
        assertArrayEquals("the database file is untouched", dbBefore, db.readBytes())
        assertArrayEquals("the key file is untouched", keyBefore, keyFile.readBytes())
        listOf(".source", ".convert", ".previous").forEach { assertFalse("no $it file was made", f(it).exists()) }
        assertEquals("nothing was exported or rewritten", 0, reader.exported)
    }

    @Test fun aMuchNewerVersionIsRefusedToo() {
        encryptedWithKey()
        val r = storage(Reader(99)).open()
        assertEquals(StorageFailure.NEWER_DATA, (r as DatabaseStorage.Opened.Failed).kind)
    }

    @Test fun refusingTwiceStillDeletesNothing() {
        encryptedWithKey()
        val before = db.readBytes()
        repeat(2) { assertEquals(StorageFailure.NEWER_DATA, (storage(Reader(RIYO_DB_VERSION + 1)).open() as DatabaseStorage.Opened.Failed).kind) }
        assertArrayEquals(before, db.readBytes())
    }

    @Test fun theSameVersionOpensNormally() {
        encryptedWithKey()
        assertTrue(storage(Reader(RIYO_DB_VERSION)).open() is DatabaseStorage.Opened.Ready)
    }

    @Test fun anOlderVersionOpensNormally_roomMigratesItForward() {
        encryptedWithKey()
        assertTrue(storage(Reader(RIYO_DB_VERSION - 1)).open() is DatabaseStorage.Opened.Ready)
    }

    @Test fun aDowngradeIsRefusedByRoom_andTheDatabaseIsNotWiped() {
        val file = context.getDatabasePath(RiyoDatabase.NAME)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { d ->
            d.execSQL("CREATE TABLE keepme (x INTEGER)"); d.execSQL("INSERT INTO keepme VALUES (1)"); d.version = RIYO_DB_VERSION + 5
        }
        val room = RiyoDatabase.create(context)
        val threw = try { room.openHelper.writableDatabase; false } catch (t: Throwable) { true }
        runCatching { room.close() }
        assertTrue("opening a database newer than this build must throw, not recreate it", threw)
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { d ->
            assertEquals("the stored rows are still there", 1L, d.rawQuery("SELECT COUNT(*) FROM keepme", null).use { it.moveToFirst(); it.getLong(0) })
        }
    }
}
