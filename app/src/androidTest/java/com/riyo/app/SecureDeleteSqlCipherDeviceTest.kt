package com.riyo.app

import androidx.room.Room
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
 * merely close()d, so on the REAL SQLCipher library the pragma never ran and secure_delete stayed at its default.
 * This reads the pragma back on the device DB and asserts it is 1 (ON). Own file only, never the app's riyo.db. EMULATOR ONLY.
 */
@RunWith(AndroidJUnit4::class)
class SecureDeleteSqlCipherDeviceTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val key = "synthetic-secure-delete-test-key".toByteArray()
    private val file get() = context.getDatabasePath(NAME)
    private fun files() = listOf("", "-wal", "-shm", "-journal").map { File(file.path + it) }

    @Before fun clean() { check(NAME != RiyoDatabase.NAME); System.loadLibrary("sqlcipher"); files().forEach { it.delete() } }
    @After fun tidy() = files().forEach { it.delete() }

    private fun open() = Room.databaseBuilder(context, RiyoDatabase::class.java, NAME)
        .openHelperFactory(net.zetetic.database.sqlcipher.SupportOpenHelperFactory(key))
        .addMigrations(*RiyoDatabase.ALL_MIGRATIONS).addCallback(RiyoDatabase.OPEN_CALLBACK).allowMainThreadQueries().build()

    @Test fun secureDeleteIsOnAfterOpenCallback_onRealSqlCipher() {
        val db = open()
        try {
            val w = db.openHelper.writableDatabase
            w.query("PRAGMA secure_delete").use {
                it.moveToFirst()
                assertEquals("secure_delete must be ON (Contract V4 Decision 5)", 1, it.getInt(0))
            }
        } finally { db.close() }
        assertFalse("still encrypted", DatabaseStorage.isPlaintextSqlite(file))
    }

    companion object { const val NAME = "riyo-secure-delete-device-test.db" }
}
