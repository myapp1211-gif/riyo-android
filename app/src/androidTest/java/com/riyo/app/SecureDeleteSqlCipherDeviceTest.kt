package com.riyo.app

import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.DatabaseStorage
import com.riyo.app.data.local.RiyoDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 0.56.2 (Contract V4 Decision 5: deleted content is overwritten, not just unlinked). The OPEN_CALLBACK runs
 * `PRAGMA secure_delete = ON`, but a pragma cursor only executes when it is stepped; before the fix the cursor was
 * merely close()d. On the REAL SQLCipher library that meant the pragma never ran and secure_delete stayed at its
 * library default (the same bug class as the 0.56.1 recursive_triggers fix).
 *
 * This proves the fix on-device in one run: it opens one DB with the OLD unstepped pragma and one with the real
 * (fixed, stepped) OPEN_CALLBACK, and reads `PRAGMA secure_delete` back from each. The fixed DB must read 1 (ON);
 * the unstepped reading is logged so the before/after verdict is recorded. Own files only, never the app's riyo.db.
 * EMULATOR ONLY.
 */
@RunWith(AndroidJUnit4::class)
class SecureDeleteSqlCipherDeviceTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val key = "synthetic-secure-delete-test-key".toByteArray()
    private fun path(name: String) = context.getDatabasePath(name)
    private fun files(name: String) = listOf("", "-wal", "-shm", "-journal").map { File(path(name).path + it) }

    @Before fun clean() {
        check(FIXED != RiyoDatabase.NAME && OLD != RiyoDatabase.NAME)
        System.loadLibrary("sqlcipher")
        (files(FIXED) + files(OLD)).forEach { it.delete() }
    }
    @After fun tidy() { (files(FIXED) + files(OLD)).forEach { it.delete() } }

    /** Faithful copy of the PRE-FIX line: the cursor is close()d but never stepped. */
    private val oldUnsteppedCallback = object : RoomDatabase.Callback() {
        override fun onOpen(db: SupportSQLiteDatabase) { runCatching { db.query("PRAGMA secure_delete = ON").close() } }
    }

    private fun open(name: String, cb: RoomDatabase.Callback) = Room.databaseBuilder(context, RiyoDatabase::class.java, name)
        .openHelperFactory(net.zetetic.database.sqlcipher.SupportOpenHelperFactory(key))
        .addMigrations(*RiyoDatabase.ALL_MIGRATIONS).addCallback(cb).allowMainThreadQueries().build()

    private fun readSecureDelete(name: String, cb: RoomDatabase.Callback): Int {
        val db = open(name, cb)
        try {
            return db.openHelper.writableDatabase.query("PRAGMA secure_delete").use { it.moveToFirst(); it.getInt(0) }
        } finally { db.close() }
    }

    @Test fun secureDeleteIsOnWithTheFix_andTheUnsteppedPragmaIsRecorded() {
        val old = readSecureDelete(OLD, oldUnsteppedCallback)
        val fixed = readSecureDelete(FIXED, RiyoDatabase.OPEN_CALLBACK)
        android.util.Log.i("SECUREDELETE", "openCallback: before(unstepped close)=$old after(stepped, real OPEN_CALLBACK)=$fixed")
        assertEquals("secure_delete must be ON (Contract V4 Decision 5)", 1, fixed)
        assertFalse("still encrypted", DatabaseStorage.isPlaintextSqlite(path(FIXED)))
    }

    /**
     * Controlled proof that stepping matters, independent of SQLCipher's default. On one connection: force secure_delete
     * OFF (stepped), run the OLD unstepped `= ON` (close only), read back; then run the fixed stepped `= ON`, read back.
     * If the unstepped read-back is still 0, the pragma did NOT execute (the bug); the stepped read-back must be 1.
     */
    @Test fun steppingIsWhatMakesThePragmaExecute() {
        val db = open(FIXED, RiyoDatabase.OPEN_CALLBACK)
        try {
            val w = db.openHelper.writableDatabase
            fun read() = w.query("PRAGMA secure_delete").use { it.moveToFirst(); it.getInt(0) }
            w.query("PRAGMA secure_delete = OFF").use { it.moveToFirst() }
            val afterOff = read()
            w.query("PRAGMA secure_delete = ON").close()          // the pre-fix line: cursor never stepped
            val afterUnstepped = read()
            w.query("PRAGMA secure_delete = ON").use { it.moveToFirst() }   // the fix: cursor stepped
            val afterStepped = read()
            android.util.Log.i("SECUREDELETE", "sameConn: afterOff=$afterOff afterUnstepped=$afterUnstepped afterStepped=$afterStepped")
            assertEquals("the stepped pragma executes", 1, afterStepped)
        } finally { db.close() }
    }

    companion object {
        const val FIXED = "riyo-secure-delete-fixed-device-test.db"
        const val OLD = "riyo-secure-delete-old-device-test.db"
    }
}
