package com.riyo.app.data

import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.MigrationTest.Companion.count
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.ContactDates
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.data.repository.PeopleRepository
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.domain.people.ContactEvent
import com.riyo.app.domain.people.LifeMoments
import com.riyo.app.domain.people.MemorySource
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.MomentParser
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.people.Relationship
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Life 4A storage: confirmation creates memories, corrections stick, deletion is real, v12 → v13 keeps everything. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PeopleRepositoryTest {
    private val today = LocalDate.of(2026, 10, 1)
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build()
    @After fun tearDown() = db.close()
    @get:Rule val tmp = TemporaryFolder()
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)

    /** A contacts source under test control: permission on/off, synthetic dates only. */
    private class FakeContacts(var allowed: Boolean, val list: List<ContactEvent>) : ContactDates {
        var reads = 0
        override fun permitted() = allowed
        override fun events(): List<ContactEvent> { reads++; return if (allowed) list else emptyList() }
        override fun phone(contactKey: String) = if (allowed) "+910000000000" else null
        override fun resolvePicked(uri: Uri): Pair<String, String>? = null
    }

    private val contacts = FakeContacts(true, listOf(ContactEvent("lk1", "Mom", MomentKind.BIRTHDAY, 11, 14, 1962), ContactEvent("lk2", "Rahul", MomentKind.BIRTHDAY, 3, 3, null)))
    private val settings by lazy { SettingsRepository(ApplicationProvider.getApplicationContext(), PreferenceDataStoreFactory.create { tmp.newFile("p.preferences_pb") }) }
    private val repo by lazy { PeopleRepository(db, settings, contacts) }

    @Test fun tellingRiyoCreatesThePersonOnceAndTheMoment() = runBlocking {
        val p = MomentParser.parse("Mom's birthday is November 14", today) as MomentParser.Parsed
        val (pid, _, created) = repo.remember(p, Relationship.FAMILY)
        assertTrue(created)
        // A second moment for the same person reuses them (by name), never a duplicate.
        val (pid2, _, created2) = repo.remember(MomentParser.parse("mom's anniversary 3 May 1990", today) as MomentParser.Parsed, Relationship.OTHER)
        assertEquals(pid, pid2); assertFalse(created2)
        assertEquals(1, repo.people().size); assertEquals(2, repo.moments().size)
        assertEquals(Relationship.FAMILY, repo.people().single().relationship)
        assertEquals(MemorySource.USER, repo.moments().first().source)
    }

    @Test fun discoveryNeedsPermissionAndNothingIsStoredUntilConfirmed() = runBlocking {
        contacts.allowed = false
        assertTrue(repo.contactEvents().isEmpty())
        contacts.allowed = true
        val events = repo.contactEvents()
        assertEquals(2, events.size)
        assertTrue("reading contacts stores nothing", repo.people().isEmpty() && repo.moments().isEmpty())
        val salt = repo.salt()
        val cands = LifeMoments.candidates(events, repo.people(), repo.moments(), settings.current().noticedDeclined, salt, today)
        // Remember Mom (with the relationship the user chose); decline Rahul.
        repo.remember(cands.first { it.name == "Mom" }, Relationship.FAMILY)
        repo.decline(cands.first { it.name == "Rahul" }.key)
        val again = LifeMoments.candidates(repo.contactEvents(), repo.people(), repo.moments(), settings.current().noticedDeclined, salt, today)
        assertTrue("remembered and declined are not proposed again", again.isEmpty())
        val mom = repo.people().single()
        assertEquals("lk1", mom.contactKey); assertEquals(MemorySource.CONTACTS, mom.source)
        assertEquals(1962, repo.moments().single().year)
        // The decline is a hash: the contact's name is not in the settings.
        assertFalse(settings.current().noticedDeclined.any { it.contains("Rahul", ignoreCase = true) })
    }

    @Test fun correctionsStick() = runBlocking {
        val id = repo.addPerson(Person(name = "Rahul", relationship = Relationship.FRIEND))
        val p = repo.people().single { it.id == id }
        repo.updatePerson(p.copy(relationship = Relationship.CLOSE_FRIEND, important = true, note = "  likes tea  "))
        val q = repo.people().single()
        assertEquals(Relationship.CLOSE_FRIEND, q.relationship); assertTrue(q.important); assertEquals("likes tea", q.note)
    }

    @Test fun removingAPersonRemovesTheirMomentsAndUndoRestoresThem() = runBlocking {
        val (pid, _, _) = repo.remember(MomentParser.parse("Dad's birthday 3 March", today) as MomentParser.Parsed, Relationship.FAMILY)
        repo.remember(MomentParser.parse("our anniversary 12 June 2014", today) as MomentParser.Parsed, Relationship.OTHER)
        val dad = repo.people().single()
        val his = repo.moments().filter { it.personId == pid }
        repo.deletePerson(pid!!)
        assertTrue(repo.people().isEmpty()); assertEquals(1, repo.moments().size)
        repo.restore(dad, his)
        assertEquals(1, repo.people().size); assertEquals(2, repo.moments().size)
    }

    @Test fun handledAndLaterAreRemembered() = runBlocking {
        val (_, mid, _) = repo.remember(MomentParser.parse("Mom's birthday 1 October", today) as MomentParser.Parsed, Relationship.FAMILY)
        repo.markHandled(mid, today.toString())
        assertEquals(today.toString(), repo.moments().single().handledFor)
        repo.unhandle(mid)
        assertNull(repo.moments().single().handledFor)
        repo.snooze(mid, 123L)
        assertEquals(123L, repo.moments().single().snoozedUntil)
    }

    @Test fun clearingAndErasingEverythingRemovePeople() = runBlocking {
        repo.remember(MomentParser.parse("Mom's birthday 1 October", today) as MomentParser.Parsed, Relationship.FAMILY)
        repo.clearAll()
        assertTrue(repo.people().isEmpty() && repo.moments().isEmpty())
        repo.remember(MomentParser.parse("Mom's birthday 1 October", today) as MomentParser.Parsed, Relationship.FAMILY)
        NotificationRepository(db, settings = { RiyoSettings() }).resetEverything()
        assertTrue(repo.people().isEmpty() && repo.moments().isEmpty())
    }

    @Test fun v12ToV13AddsPeopleAndKeepsEverything() {
        val name = "v13-migration.db"
        helper.createDatabase(name, 12).use { d ->
            d.execSQL("INSERT INTO usage_days (day, screenTimeMs, sessions, unlocks, measuredFrom, complete, updatedAt) VALUES ('2026-09-29', 1000, 2, 3, 0, 1, 5)")
            d.execSQL("INSERT INTO step_hours (hour, steps) VALUES (1, 120)")
        }
        helper.runMigrationsAndValidate(name, 13, true, RiyoDatabase.MIGRATION_12_13).use { d ->
            assertEquals(1, d.count("usage_days")); assertEquals(1, d.count("step_hours"))
            assertEquals(0, d.count("people")); assertEquals(0, d.count("life_moments"))
        }
    }
}
