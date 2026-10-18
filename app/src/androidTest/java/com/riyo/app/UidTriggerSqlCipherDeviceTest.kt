package com.riyo.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.DatabaseStorage
import com.riyo.app.data.local.LioMemoryEntity
import com.riyo.app.data.local.RiyoDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 0.56.0 crash ("too many levels of trigger recursion" from LioDao.updateMemory) on the REAL SQLCipher library: a full-row update that
 * carries a fresh random uid, and a raw uid change, with PRAGMA recursive_triggers both OFF (as the app pins it) and ON. The stored
 * uid must survive, the other columns must change, and nothing may throw. Own file only, never the app's riyo.db. EMULATOR ONLY.
 */
@RunWith(AndroidJUnit4::class)
class UidTriggerSqlCipherDeviceTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val key = "synthetic-uid-test-key".toByteArray()
    private val file get() = context.getDatabasePath(NAME)
    private fun files() = listOf("", "-wal", "-shm", "-journal").map { File(file.path + it) }

    @Before fun clean() { check(NAME != RiyoDatabase.NAME); System.loadLibrary("sqlcipher"); files().forEach { it.delete() } }
    @After fun tidy() = files().forEach { it.delete() }

    private fun memory(notes: String) = LioMemoryEntity(start = 1, end = 2, placeKey = null, placeLabel = null, experienceType = "OTHER", category = null,
        valueTags = "", rating = null, repeatIntent = null, notes = notes, evidenceSummary = "", confirmationSource = "MANUAL", phoneActiveMin = null,
        unlocks = null, createdAt = 1, updatedAt = 1)

    private fun open() = Room.databaseBuilder(context, RiyoDatabase::class.java, NAME)
        .openHelperFactory(net.zetetic.database.sqlcipher.SupportOpenHelperFactory(key))
        .addMigrations(*RiyoDatabase.ALL_MIGRATIONS).addCallback(RiyoDatabase.OPEN_CALLBACK).allowMainThreadQueries().build()

    @Test fun updateWithAFreshUid_keepsTheStoredUid_withRecursiveTriggersOffAndOn() = runBlocking {
        val db = open()
        try {
            val dao = db.lio()
            val w = db.openHelper.writableDatabase
            w.query("PRAGMA recursive_triggers").use { it.moveToFirst(); assertEquals("the app pins it OFF on open", 0, it.getInt(0)) }
            w.query("PRAGMA secure_delete").use { it.moveToFirst(); android.util.Log.i("UIDTEST", "secure_delete=" + it.getInt(0)) }
            val id = dao.insertMemory(memory("first"))
            val stored = dao.memory(id)!!.uid
            for ((label, mode) in listOf("OFF" to 0, "ON" to 1)) {
                w.query("PRAGMA recursive_triggers = ${if (mode == 1) "ON" else "OFF"}").close()
                val fresh = memory("edited $label").copy(id = id)            // a fresh random uid: the 0.56.0 bug
                dao.updateMemory(fresh)
                val now = dao.memory(id)!!
                assertEquals("uid survives ($label)", stored, now.uid)
                assertEquals("edit applied ($label)", "edited $label", now.notes)
                w.execSQL("UPDATE lio_memories SET uid = 'raw-different-uid', notes = 'raw $label' WHERE id = $id")
                assertEquals(stored, dao.memory(id)!!.uid); assertEquals("raw $label", dao.memory(id)!!.notes)
            }
        } finally { db.close() }
        assertFalse("still encrypted", DatabaseStorage.isPlaintextSqlite(file))
    }

    companion object { const val NAME = "riyo-uid-trigger-device-test.db" }
}
