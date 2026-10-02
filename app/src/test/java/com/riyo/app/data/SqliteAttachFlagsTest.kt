package com.riyo.app.data

import android.database.sqlite.SQLiteCantOpenDatabaseException
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.SqlCipherConverter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The root cause of the device failure (OnePlus 13R, Android 16): `ATTACH … riyo.db.convert` → SQLITE_CANTOPEN (14),
 * because SQLite gives an ATTACHed database the main connection's open flags and the source was opened without CREATE.
 *
 * Robolectric's default (legacy) SQLite ignores open flags, so it can never show this; the native mode is real SQLite.
 * The native runtime crashes the JVM when mixed with the legacy-mode suite on Windows, so this class runs on its own
 * (Gradle task `testDebugNativeSqlite`, run automatically after `testDebugUnitTest`). SQLCipher itself is exercised
 * only on a device: androidTest `EncryptedConversionDeviceTest`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@org.robolectric.annotation.SQLiteMode(org.robolectric.annotation.SQLiteMode.Mode.NATIVE)
class SqliteAttachFlagsTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()


    /** The exact failure class: a connection without CREATE can't ATTACH a file that doesn't exist yet. */
    @Test fun rootCause_attachingANewFileNeedsTheCreateFlag() {
        val dir = context.getDatabasePath("x").parentFile!!.apply { mkdirs() }
        val source = File(dir, "attach-source.db").apply { delete() }
        SQLiteDatabase.openOrCreateDatabase(source, null).use { it.execSQL("CREATE TABLE t (x INTEGER)"); it.execSQL("INSERT INTO t VALUES (1)") }

        val target1 = File(dir, "attach-target-1.db").apply { delete() }
        SQLiteDatabase.openDatabase(source.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            try {
                db.execSQL("ATTACH DATABASE '${target1.path}' AS target")
                fail("ATTACH of a new file must fail without CREATE (this is the device failure)")
            } catch (e: SQLiteCantOpenDatabaseException) {
                assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("14") || e.message.orEmpty().contains("unable to open", ignoreCase = true))
            }
        }
        assertFalse("nothing was created", target1.exists())

        val target2 = File(dir, "attach-target-2.db").apply { delete() }
        SQLiteDatabase.openDatabase(source.path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY).use { db ->
            db.execSQL("ATTACH DATABASE '${target2.path}' AS target")
            db.execSQL("CREATE TABLE target.t AS SELECT * FROM main.t")
            db.execSQL("DETACH DATABASE target")
        }
        assertTrue("with CREATE the attached file is created", target2.exists())
        listOf(source, target1, target2).forEach { it.delete() }
    }

    /** The fix: SQLCipher's source connection carries CREATE (SQLCipher's flag values are SQLite's, the same as above). */
    @Test fun theConverterOpensItsSourceWithCreate() {
        assertEquals(SQLiteDatabase.CREATE_IF_NECESSARY, net.zetetic.database.sqlcipher.SQLiteDatabase.CREATE_IF_NECESSARY)
        assertEquals(SQLiteDatabase.OPEN_READWRITE, net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READWRITE)
        val flags = SqlCipherConverter.SOURCE_FLAGS
        assertTrue("create-if-necessary", flags and SQLiteDatabase.CREATE_IF_NECESSARY != 0)
        assertTrue("read-write (not read-only)", flags and SQLiteDatabase.OPEN_READONLY == 0)
    }

}
