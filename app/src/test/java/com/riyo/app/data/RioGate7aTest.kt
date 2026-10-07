package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.PersonEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.ContactDates
import com.riyo.app.data.repository.PeopleRepository
import com.riyo.app.data.repository.PeopleRepository.UseNoteResult
import com.riyo.app.data.repository.RelationshipRepository
import com.riyo.app.domain.people.ContactEvent
import com.riyo.app.domain.people.LifeMoment
import com.riyo.app.domain.people.LifeMoments
import com.riyo.app.domain.people.MemorySource
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.people.PersonPrivacy
import com.riyo.app.domain.rio.RitualRhythmChoice
import com.riyo.app.domain.rio.Season
import kotlinx.coroutines.flow.first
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
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * Gate 7A (Gate 6 decisions): Core People cleanup. Numbers in brackets map to the Gate 7A brief's tests 1–23.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RioGate7aTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)
    @get:Rule val tmp = TemporaryFolder()

    private val db by lazy { Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build() }
    private val settings by lazy { SettingsRepository(ApplicationProvider.getApplicationContext(), PreferenceDataStoreFactory.create { tmp.newFile("p.preferences_pb") }) }
    private val people by lazy { PeopleRepository(db, settings, object : ContactDates { override fun permitted() = false; override fun events() = emptyList<ContactEvent>() }) }
    private val rio by lazy { RelationshipRepository(db) }
    private val t0 = 1_800_000_000_000L
    private val main get() = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }
    private val today = LocalDate.of(2026, 10, 1)
    private fun at(h: Int) = today.atTime(h, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @After fun close() { runCatching { db.close() } }

    // ------------------------------------------------------------------ [1, 2, 3, 8, 9] the upgrade keeps everything

    @Test fun migration26to27_dropsOnlyTheThreeLegacyFields_andKeepsPeopleUidsHiddenContextRitualsDatesAndLinks() {
        helper.createDatabase("g7a", 26).use { d ->
            d.execSQL("INSERT INTO people (id, name, relationship, label, important, note, source, confidence, privacy, createdAt, updatedAt, uid, hidden, lifecycle, purgeAttempts) VALUES " +
                "(7, 'Amma', 'FAMILY', 'Mom', 1, 'likes jasmine', 'SEEN', 'MEDIUM', 'DISCREET', 1, 2, '11111111-1111-4111-8111-111111111111', 1, 'ACTIVE', 0)")
            d.execSQL("UPDATE sqlite_sequence SET seq = 12 WHERE name = 'people'")
            d.execSQL("INSERT INTO life_moments (id, personId, kind, title, month, day, year, recurring, source, confidence, confirmedAt, remind, createdAt, updatedAt, uid) " +
                "VALUES (4, 7, 'BIRTHDAY', NULL, 5, 12, NULL, 1, 'USER', 'HIGH', 1, 1, 1, 1, '33333333-3333-4333-8333-333333333333')")
            d.execSQL("INSERT INTO relationship_context (personUid, label, contextNote, season, seasonSetAt, suggestions, pausedUntilDay, updatedAt) " +
                "VALUES ('11111111-1111-4111-8111-111111111111', 'Mom', NULL, 'CLOSE', 5, NULL, NULL, 5)")
            d.execSQL("INSERT INTO relationship_anchors (id, text, rhythm, weekday, createdAt, editedAt, uid) VALUES (2, 'Sunday call', 'WEEKLY', 7, 1, 1, '44444444-4444-4444-8444-444444444444')")
            d.execSQL("INSERT INTO anchor_people (anchorId, personUid) VALUES (2, '11111111-1111-4111-8111-111111111111')")
            d.execSQL("INSERT INTO moment_people (memoryId, personUid) VALUES (9, '11111111-1111-4111-8111-111111111111')")
        }
        helper.runMigrationsAndValidate("g7a", 27, true, RiyoDatabase.MIGRATION_26_27).use { d ->
            val cols = d.query("PRAGMA table_info(people)").use { c -> generateSequence { if (c.moveToNext()) c.getString(1) else null }.toList() }
            listOf("relationship", "important", "confidence").forEach { assertFalse("$it is dropped", it in cols) }
            listOf("label", "note", "source", "privacy", "hidden", "uid").forEach { assertTrue("$it is kept", it in cols) }
            d.query("SELECT id, name, label, note, source, privacy, uid, hidden FROM people").use { c -> c.moveToFirst()
                assertEquals(listOf("7", "Amma", "Mom", "likes jasmine", "SEEN", "DISCREET", "11111111-1111-4111-8111-111111111111", "1"), (0 until 8).map { c.getString(it) }) }
            listOf("life_moments" to "uid = '33333333-3333-4333-8333-333333333333'", "relationship_context" to "season = 'CLOSE'",
                "relationship_anchors" to "uid = '44444444-4444-4444-8444-444444444444'", "anchor_people" to "anchorId = 2", "moment_people" to "memoryId = 9").forEach { (t, w) ->
                d.query("SELECT COUNT(*) FROM $t WHERE $w").use { c -> c.moveToFirst(); assertEquals(t, 1, c.getInt(0)) }
            }
            d.execSQL("INSERT INTO people (name, source, privacy, createdAt, updatedAt) VALUES ('Bina', 'USER', 'NORMAL', 1, 1)")
            d.query("SELECT id FROM people WHERE name = 'Bina'").use { c -> c.moveToFirst(); assertEquals("ids are never reused", 13L, c.getLong(0)) }
        }
    }

    // ------------------------------------------------------------------ [4, 5] Home privacy

    @Test fun hiddenOrDiscreetPeopleNeverShowTheirNameOnHome_onlyTheKindOfDay() {
        val bday = LifeMoment(id = 1, personId = 1, kind = MomentKind.BIRTHDAY, month = 10, day = 1)
        listOf(Person(id = 1, name = "Amma", label = "Mom", hidden = true), Person(id = 1, name = "Amma", label = "Mom", privacy = PersonPrivacy.DISCREET)).forEach { p ->
            val v = LifeMoments.forHome(listOf(p), listOf(bday), today, at(10))!!
            assertEquals("A birthday today", v.title)
            val all = listOfNotNull(v.kicker, v.title, v.what, v.prompt, LifeMoments.alert(v).title, LifeMoments.alert(v).text).joinToString(" | ")
            listOf("Amma", "Mom", "Someone", "someone", "A person", "A friend", "Someone you know").forEach { assertFalse(all, all.contains(it)) }
        }
        // Opened on purpose (People), the name is there.
        assertEquals("Amma", LifeMoments.upcoming(listOf(Person(id = 1, name = "Amma", hidden = true)), listOf(bday), today).single().title)
    }

    // ------------------------------------------------------------------ [6, 7] hidden people's detail path

    @Test fun hiddenPeopleOpenFromSettings_withoutBeingUnhidden_andShowAgainStillWorks() = runBlocking {
        val privacy = main.resolve("ui/screens/PrivacyCenterScreen.kt").readText()
        assertTrue("Settings → Hidden people opens the person", privacy.contains("nav.to(Routes.person(p.id))"))
        val app = main.resolve("ui/RiyoApp.kt").readText()
        assertTrue(app.contains("PeopleScreen(nav, openPerson = "))
        val screen = main.resolve("ui/people/PeopleScreen.kt").readText()
        assertTrue(screen.contains("var open by remember { mutableStateOf(openPerson) }"))
        assertFalse("opening never unhides", Regex("openPerson[^\\n]*setHidden").containsMatchIn(screen))
        val id = people.addPerson(Person(name = "Amma"), t0)
        people.setHidden(id, true, t0)
        assertTrue("still hidden", people.people().single().hidden)
        people.setHidden(id, false, t0)
        assertFalse("Show again unhides", people.people().single().hidden)
    }

    // ------------------------------------------------------------------ [10, 11, 15, 16] wording and Core fields

    @Test fun provenanceWordingIsNeutral_andPrivacyAndSourceStayInCore() {
        val screen = main.resolve("ui/people/PeopleScreen.kt").readText()
        assertTrue(screen.contains("MemorySource.SEEN -> \"You confirmed them in People.\""))
        main.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { f ->
            assertFalse("${f.name} still says 'you hear from'", Regex("\"[^\"]*(?i:you hear from)[^\"]*\"").containsMatchIn(f.readText()))
        }
        val fields = PersonEntity::class.java.declaredFields.map { it.name }
        assertTrue("privacy" in fields && "source" in fields)
        assertFalse(main.resolve("domain/rio").walkTopDown().filter { it.isFile }.any { it.readText().contains("PersonPrivacy") || it.readText().contains("MemorySource") })
    }

    // ------------------------------------------------------------------ [12, 13, 14] no legacy semantics

    @Test fun importantConfidenceAndTheFixedRelationshipTypeAreGone() {
        listOf(PersonEntity::class.java, Person::class.java).forEach { k ->
            val f = k.declaredFields.map { it.name }
            listOf("relationship", "important", "confidence").forEach { assertFalse("${k.simpleName}.$it", it in f) }
        }
        val people = main.resolve("domain/people").walkTopDown().filter { it.isFile }.map { it.readText() }.joinToString()
        listOf("enum class Relationship", "enum class Circle", "homeName").forEach { assertFalse(it, people.contains(it)) }
    }

    // ------------------------------------------------------------------ [17, 18, 19] the earlier note

    @Test fun theOldNoteIsNeverConvertedOnItsOwn_andUseAsContextMovesItWordForWord() = runBlocking {
        val id = people.addPerson(Person(name = "Amma"), t0)
        val p = people.people().single()
        people.updatePerson(p.copy(note = "Likes jasmine tea; calls on Sundays."))
        assertNull("not converted on its own", rio.get(p.uid))
        assertEquals("Likes jasmine tea; calls on Sundays.", people.people().single().note)
        assertEquals(UseNoteResult.USED, people.useNoteAsContext(id, t0))
        assertEquals("word for word", "Likes jasmine tea; calls on Sundays.", rio.get(p.uid)!!.contextNote)
        assertNull("lives in one place", people.people().single().note)
        assertEquals(UseNoteResult.NO_NOTE, people.useNoteAsContext(id, t0))
        // Existing context is never overwritten.
        val id2 = people.addPerson(Person(name = "Bina"), t0)
        val b = people.people().single { it.id == id2 }
        people.updatePerson(b.copy(note = "old words"))
        rio.setNote(b.uid, "my own context", t0)
        assertEquals(UseNoteResult.CONTEXT_EXISTS, people.useNoteAsContext(id2, t0))
        assertEquals("my own context", rio.get(b.uid)!!.contextNote); assertEquals("old words", people.people().single { it.id == id2 }.note)
        // Only a user tap reaches it: one caller, the view model.
        val callers = main.walkTopDown().filter { it.isFile && it.extension == "kt" && it.readText().contains("useNoteAsContext(") }.map { it.name }.toSet()
        assertEquals(setOf("PeopleRepository.kt", "PeopleViewModel.kt", "PeopleScreen.kt"), callers)
    }

    // ------------------------------------------------------------------ [20, 21, 22, 23] boundaries hold

    @Test fun noPersonDataInTioOrEvidence_noSenderSuggestions_andRitualsUnchanged() = runBlocking {
        val tio = (main.resolve("domain/life").walkTopDown() + main.resolve("domain/mirror").walkTopDown() + main.resolve("evidence").walkTopDown())
            .filter { it.isFile && it.extension == "kt" }.map { it.readText() }.joinToString()
        listOf("domain.people", "domain.rio", "PeopleRepository", "RelationshipRepository", "useNoteAsContext").forEach { assertFalse(it, tio.contains(it)) }
        val peopleCode = main.resolve("domain/people").walkTopDown().filter { it.isFile }.map { it.readText() }.joinToString()
        listOf("SourceDay", "heardFrom", "PersonCandidate", "suggestRelationship").forEach { assertFalse(it, peopleCode.contains(it)) }
        // Rituals still behave as Gate 5 defined (a hidden person's Ritual is kept; deletion takes their own).
        val id = people.addPerson(Person(name = "Amma"), t0); val p = people.people().single()
        rio.addRitual("Sunday call", setOf(p.uid), RitualRhythmChoice.Weekly(7), t0)
        rio.setSeason(p.uid, Season.CLOSE, t0)
        people.setHidden(id, true, t0)
        assertEquals(1, rio.observeRituals().first().size); assertEquals(Season.CLOSE, rio.get(p.uid)!!.season)
        assertEquals(MemorySource.USER, people.people().single().source)
    }
}
