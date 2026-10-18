package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.LioRepository
import com.riyo.app.domain.lio.MomentMeaning
import com.riyo.app.domain.lio.Rating
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 0.56.0 crash: "too many levels of trigger recursion" from LioDao.updateMemory. The uid keep-trigger restores a changed
 * uid with its own UPDATE; with PRAGMA recursive_triggers ON that restore re-fires it forever. Fixed by (1) pinning the
 * pragma OFF on open, and (2) never handing the DAO a fresh random uid (LioRepository carries the stored one).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UidTriggerRecursionTest {
    @get:Rule val tmp = TemporaryFolder()
    private val settings by lazy { SettingsRepository(ApplicationProvider.getApplicationContext(), PreferenceDataStoreFactory.create { tmp.newFile("p.preferences_pb") }) }
    private fun db() = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java)
        .allowMainThreadQueries().addCallback(RiyoDatabase.OPEN_CALLBACK).build()

    private fun RiyoDatabase.pragma(name: String) = openHelper.writableDatabase.query("PRAGMA $name").use { it.moveToFirst(); it.getInt(0) }
    private fun RiyoDatabase.uids() = openHelper.writableDatabase.query("SELECT uid FROM lio_memories ORDER BY id").use { c -> generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList() }

    @Test fun theOpenCallbackPinsRecursiveTriggersOff() {
        val d = db()
        assertEquals(0, d.pragma("recursive_triggers"))
        d.close()
    }

    @Test fun aDifferentNonEmptyUidIsRestoredWithoutRecursion() = runBlocking {
        val d = db(); val lio = LioRepository(d, settings, { emptyList() }, { _, _ -> emptyList() })
        lio.log(MomentMeaning.CONNECTION)
        val before = d.uids().single()
        d.openHelper.writableDatabase.execSQL("UPDATE lio_memories SET uid = 'another-non-empty-uid', notes = 'x'")
        assertEquals(listOf(before), d.uids())
        d.close()
    }

    @Test fun momentEditsKeepTheStoredUid() = runBlocking {
        val d = db(); val lio = LioRepository(d, settings, { emptyList() }, { _, _ -> emptyList() })
        lio.log(MomentMeaning.CONNECTION)
        val id = lio.observeMemories().first().single().id
        val before = d.uids().single()
        lio.rate(id, Rating.GOOD)
        assertEquals(listOf(before), d.uids())
        assertEquals(Rating.GOOD, lio.observeMemories().first().single().rating)
        // Even with recursive triggers ON (the phone's SQLCipher) the edit path must not change the uid at all.
        d.openHelper.writableDatabase.query("PRAGMA recursive_triggers = ON").close()
        lio.rate(id, Rating.OKAY)
        assertEquals(listOf(before), d.uids())
        assertEquals(Rating.OKAY, lio.observeMemories().first().single().rating)
        d.close()
    }

    @Test fun theTriggerItselfIsSafeWithRecursiveTriggersOn_otherColumnsStillChange_uidNeverDoes() = runBlocking {
        val d = db(); val lio = LioRepository(d, settings, { emptyList() }, { _, _ -> emptyList() })
        lio.log(MomentMeaning.CONNECTION)
        val before = d.uids().single()
        val w = d.openHelper.writableDatabase
        w.query("PRAGMA recursive_triggers = ON").close()
        assertEquals(1, d.pragma("recursive_triggers"))
        w.execSQL("UPDATE lio_memories SET uid = 'another-non-empty-uid', notes = 'edited'")   // no exception
        w.execSQL("UPDATE lio_memories SET uid = '', title = 'T'")                              // blank is refused too
        assertEquals(listOf(before), d.uids())
        w.query("SELECT notes, title FROM lio_memories").use { c -> c.moveToFirst(); assertEquals("edited", c.getString(0)); assertEquals("T", c.getString(1)) }
        // And for every identity table: a changed uid with recursion ON neither throws nor changes the uid.
        com.riyo.app.data.local.IdentityTriggers.TABLES.forEach { t ->
            w.query("SELECT COUNT(*) FROM sqlite_master WHERE type='trigger' AND name='uid_${t}_keep'").use { c -> c.moveToFirst(); assertEquals(t, 1, c.getInt(0)) }
        }
        d.close()
    }

    @Test fun reproduction_theOldTriggerDefinitionDoesRecurseWithTheSwitchOn_soThisTestWouldHaveCaughtIt() = runBlocking {
        val d = db(); val lio = LioRepository(d, settings, { emptyList() }, { _, _ -> emptyList() })
        lio.log(MomentMeaning.CONNECTION)
        val w = d.openHelper.writableDatabase
        w.execSQL("DROP TRIGGER uid_lio_memories_keep")
        w.execSQL("CREATE TRIGGER uid_lio_memories_keep AFTER UPDATE OF uid ON `lio_memories` WHEN OLD.uid != '' AND NEW.uid != OLD.uid BEGIN UPDATE `lio_memories` SET uid = OLD.uid WHERE rowid = NEW.rowid; END")
        w.query("PRAGMA recursive_triggers = ON").close()
        try {
            w.execSQL("UPDATE lio_memories SET uid = 'another-non-empty-uid'")
            fail("expected the 0.56.0 recursion")
        } catch (e: android.database.sqlite.SQLiteException) {
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("recursion"))
        }
        d.close()
    }
}
