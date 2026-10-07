package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.ContactDates
import com.riyo.app.data.repository.PeopleRepository
import com.riyo.app.data.repository.PersonPurge
import com.riyo.app.data.repository.RelationshipRepository
import com.riyo.app.domain.people.ContactEvent
import com.riyo.app.domain.people.LifeMoment
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.MomentParser
import com.riyo.app.domain.people.PeopleList
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.people.PersonDeletion
import com.riyo.app.domain.people.Relationship
import com.riyo.app.domain.rio.Boundaries
import com.riyo.app.domain.rio.Season
import com.riyo.app.domain.rio.SuggestionSetting
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

/**
 * Gate 3 (docs/GATE3_RIO_REWORK_DESIGN.md): the Riyo Core People Directory (hidden, sealed deletion, 7-day purge), RIO
 * relationship context (user-authored only), and D-18 (no relationship guessed from a name).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RioGate3Test {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)
    @get:Rule val tmp = TemporaryFolder()

    private val db by lazy { Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build() }
    private val settings by lazy { SettingsRepository(ApplicationProvider.getApplicationContext(), PreferenceDataStoreFactory.create { tmp.newFile("p.preferences_pb") }) }
    private val people by lazy { PeopleRepository(db, settings, object : ContactDates { override fun permitted() = false; override fun events() = emptyList<ContactEvent>() }) }
    private val rio by lazy { RelationshipRepository(db) }
    private val t0 = 1_800_000_000_000L
    private val day = 24 * 60 * 60 * 1000L

    @After fun close() { runCatching { db.close() } }

    private suspend fun add(name: String): Person {
        val id = people.addPerson(Person(name = name, relationship = Relationship.OTHER), t0)
        people.addMoment(LifeMoment(personId = id, kind = MomentKind.BIRTHDAY, month = 5, day = 12), t0)
        return people.people().single { it.id == id }
    }

    // ------------------------------------------------------------------ migration

    @Test fun migration23to24_isAdditive_everyoneStaysActiveAndVisible_andNothingIsConverted() {
        helper.createDatabase("g3", 23).use { d ->
            d.execSQL("INSERT INTO people (id, name, relationship, label, important, note, source, confidence, privacy, createdAt, updatedAt, uid) VALUES " +
                "(7, 'Amma', 'FAMILY', 'Mom', 1, 'likes jasmine', 'USER', 'HIGH', 'DISCREET', 1, 2, '11111111-1111-4111-8111-111111111111')")
            d.execSQL("INSERT INTO life_moments (id, personId, kind, title, month, day, year, recurring, source, confidence, confirmedAt, remind, createdAt, updatedAt, uid) " +
                "VALUES (4, 7, 'BIRTHDAY', NULL, 5, 12, NULL, 1, 'USER', 'HIGH', 1, 1, 1, 1, '33333333-3333-4333-8333-333333333333')")
        }
        helper.runMigrationsAndValidate("g3", 24, true, RiyoDatabase.MIGRATION_23_24).use { d ->
            d.query("SELECT name, relationship, label, important, note, privacy, uid, hidden, lifecycle, deletedAt, purgeAt, purgeAttempts FROM people").use { c ->
                c.moveToFirst()
                assertEquals(listOf("Amma", "FAMILY", "Mom", "1", "likes jasmine", "DISCREET", "11111111-1111-4111-8111-111111111111", "0", "ACTIVE", null, null, "0"),
                    (0 until 12).map { c.getString(it) })
            }
            d.query("SELECT COUNT(*) FROM relationship_context").use { c -> c.moveToFirst(); assertEquals("nothing converted into RIO (F4)", 0, c.getInt(0)) }
            d.query("SELECT COUNT(*) FROM life_moments WHERE personId = 7").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
        }
    }

    // ------------------------------------------------------------------ Core: sealed deletion and purge

    @Test fun deletingSealsAtOnce_noUndo_andAStaleEditCantBringThemBack() = runBlocking {
        val amma = add("Amma"); val ravi = add("Ravi")
        assertEquals(1, people.deletePerson(amma.id, t0))
        assertEquals("gone from People at once", listOf("Ravi"), people.people().map { it.name })
        assertTrue("their dates leave Home and alerts at once", people.moments().none { it.personId == amma.id })
        assertEquals(1, people.moments().count { it.personId == ravi.id })
        people.updatePerson(amma.copy(name = "Amma again"))
        assertEquals(listOf("Ravi"), people.people().map { it.name })
        assertEquals("can't seal twice", 0, people.deletePerson(amma.id, t0))
        assertFalse("no undo or restore exists", PeopleRepository::class.java.declaredMethods.any { it.name.startsWith("restore") && it.parameterTypes.any { p -> p == Person::class.java } })
    }

    @Test fun purgeWaitsSevenDays_thenRemovesDatesContextAndPerson_andLeavesNoReference() = runBlocking {
        val amma = add("Amma")
        rio.setSeason(amma.uid, Season.CLOSE, t0); rio.setRelationshipLabel(amma.uid, "Mom", t0)
        people.deletePerson(amma.id, t0)
        val purge = PersonPurge(db, rio)
        assertEquals(PersonPurge.Result(0, 0), purge.run(t0 + PersonDeletion.PURGE_MS - 1))
        assertNotNull("sealed, still there for the purge", db.people().sealedUid(amma.id))
        assertEquals(PersonPurge.Result(1, 0), purge.run(t0 + PersonDeletion.PURGE_MS))
        assertNull(db.people().sealedUid(amma.id))
        assertEquals(0, db.people().referencesTo(amma.id, amma.uid))
        assertNull(rio.get(amma.uid))
        assertEquals("idempotent", PersonPurge.Result(0, 0), purge.run(t0 + 8 * day))
    }

    @Test fun aFailingPurgeRollsBack_staysSealed_isBounded_andRetrySucceeds() = runBlocking {
        val amma = add("Amma")
        rio.setRelationshipLabel(amma.uid, "Mom", t0)
        people.deletePerson(amma.id, t0)
        var calls = 0
        val failing = PersonPurge(db, rio, beforeStep = { step, _ -> if (step == PersonPurge.Step.PERSON) { calls++; error("disk") } })
        assertEquals(PersonPurge.Result(0, 1), failing.run(t0 + 8 * day))
        assertEquals("bounded per start", PersonDeletion.MAX_ATTEMPTS_PER_START, calls)
        assertNotNull("rolled back: still sealed", db.people().sealedUid(amma.id))
        assertEquals("rolled back: context still there", "Mom", rio.get(amma.uid)?.label)
        assertEquals("Settings sees it as stuck", 1 to 1, people.observeRemovalNow())
        assertEquals(PersonPurge.Result(1, 0), PersonPurge(db, rio).run(t0 + 8 * day))
        assertEquals(0 to 0, people.observeRemovalNow())
    }

    private suspend fun PeopleRepository.observeRemovalNow() = observeRemoval().first()

    @Test fun hiddenPeopleLeaveTheListButKeepTheirDatesAndContext() = runBlocking {
        val amma = add("Amma"); add("Ravi")
        rio.setRelationshipLabel(amma.uid, "Mom", t0)
        people.setHidden(amma.id, true, t0)
        val all = people.people()
        assertEquals(listOf("Ravi"), PeopleList.visible(all).map { it.name })
        assertEquals(listOf("Amma"), PeopleList.hidden(all).map { it.name })
        assertEquals("their dates stay your reminders", 1, people.moments().count { it.personId == amma.id })
        assertEquals("Mom", rio.get(amma.uid)?.label)
        people.setHidden(amma.id, false, t0)
        assertEquals(listOf("Amma", "Ravi"), PeopleList.visible(people.people()).map { it.name })
    }

    @Test fun forgetAllPeopleAlsoClearsRelationshipContext() = runBlocking {
        val amma = add("Amma"); rio.setSeason(amma.uid, Season.QUIET, t0)
        people.clearAll()
        assertTrue(people.people().isEmpty()); assertNull(rio.get(amma.uid))
    }

    // ------------------------------------------------------------------ RIO

    @Test fun relationshipContextIsOnlyWhatYouWrite_andRemovingItKeepsThePerson() = runBlocking {
        val amma = add("Amma")
        assertNull("starts absent: nothing is converted or inferred", rio.get(amma.uid))
        rio.setRelationshipLabel(amma.uid, "  Mom  ", t0)
        rio.setSeason(amma.uid, Season.DISTANT_NOT_BROKEN, t0 + 5)
        rio.setNote(amma.uid, "x".repeat(2_000), t0)
        rio.setSuggestions(amma.uid, SuggestionSetting.PAUSED, LocalDate.of(2026, 11, 1), t0)
        val c = rio.get(amma.uid)!!
        assertEquals("Mom", c.label); assertEquals(Season.DISTANT_NOT_BROKEN, c.season); assertEquals(t0 + 5, c.seasonSetAt)
        assertEquals(1_000, c.contextNote!!.length)
        assertEquals(SuggestionSetting.PAUSED, Boundaries.effective(c, LocalDate.of(2026, 10, 31)))
        assertEquals("paused until a date, then on", SuggestionSetting.ON, Boundaries.effective(c, LocalDate.of(2026, 11, 1)))
        rio.setSeason(amma.uid, null, t0)
        assertNull("clearing keeps no history", rio.get(amma.uid)!!.seasonSetAt)
        rio.removeContext(amma.uid)
        assertNull(rio.get(amma.uid))
        assertEquals("UNSET behaves as OFF", SuggestionSetting.OFF, Boundaries.effective(null, LocalDate.of(2026, 10, 1)))
        assertEquals("the person and their dates stay", 1, people.people().size); assertEquals(1, people.moments().size)
    }

    @Test fun anEmptyContextKeepsNoRow() = runBlocking {
        val amma = add("Amma")
        rio.setRelationshipLabel(amma.uid, "Mom", t0); rio.setRelationshipLabel(amma.uid, "   ", t0)
        assertNull(rio.get(amma.uid))
    }

    @Test fun seasonsAreTheLockedFive() {
        assertEquals(listOf("Close", "Becoming closer", "Quiet", "Distant but not broken", "Reconnecting"), Season.entries.map { it.label })
    }

    // ------------------------------------------------------------------ D-18 and the contract's static rules

    @Test fun d18_noRelationshipIsGuessedFromAName() = runBlocking {
        val main = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }
        main.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { f ->
            assertFalse("${f.name} guesses a relationship", f.readText().contains("suggestRelationship"))
        }
        val parsed = MomentParser.parse("Mom's birthday is November 14", LocalDate.of(2026, 10, 7)) as MomentParser.Parsed
        people.remember(parsed, Relationship.OTHER)
        assertEquals(Relationship.OTHER, people.people().single().relationship)
    }

    @Test fun rioWritesOnlyComeFromUserActions_andRioReadsNoOtherDomain() {
        val main = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }
        val writers = main.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { f -> Regex("""relationships\.(setRelationshipLabel|setNote|setSeason|setSuggestions|removeContext)""").containsMatchIn(f.readText()) }.map { it.name }.toSet()
        assertEquals(setOf("PeopleViewModel.kt"), writers)
        val rioCode = main.resolve("domain/rio").walkTopDown().filter { it.isFile }.map { it.readText() }.joinToString() + main.resolve("data/repository/RelationshipRepository.kt").readText()
        listOf("SourceDay", "NotificationEntity", "LioMemory", "UsageSession", "LedgerDao", "CalendarSource", "lifeLat").forEach { assertFalse("RIO reads $it", rioCode.contains(it)) }
    }
}
