package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.PersonEntity
import com.riyo.app.data.local.RIYO_DB_VERSION
import com.riyo.app.data.local.RitualTriggers
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.ContactDates
import com.riyo.app.data.repository.PeopleRepository
import com.riyo.app.data.repository.RelationshipRepository
import com.riyo.app.domain.people.ContactEvent
import com.riyo.app.domain.people.LifeMoment
import com.riyo.app.domain.people.LifeMoments
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.MomentParser
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.people.PersonPrivacy
import com.riyo.app.domain.rio.Rhythm
import com.riyo.app.domain.rio.RitualRhythmChoice
import com.riyo.app.domain.rio.Rituals
import com.riyo.app.ui.people.HIDDEN_PERSON_STAND_IN
import com.riyo.app.ui.people.alsoNames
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

/**
 * Owner rulings Q2-Q5 on RIO (ledger OWNER-RIO-Q1-Q6-1029): Q2 a Ritual whose Lio date is deleted becomes NONE; Q3 "A person"
 * for hidden people when Hide names is on; Q4 name matching only with the user's confirming tap; Q5 no new Person.label.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RioQ2Q5Test {
    @get:Rule val tmp = TemporaryFolder()
    private val t0 = 1_800_000_000_000L
    private val today = LocalDate.of(2026, 10, 7)
    private var events = emptyList<ContactEvent>()
    private val contacts = object : ContactDates { override fun permitted() = true; override fun events() = events }

    private val db by lazy {
        Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build()
            .also { RitualTriggers.install(it.openHelper.writableDatabase) }
    }
    private val settings by lazy { SettingsRepository(ApplicationProvider.getApplicationContext(), PreferenceDataStoreFactory.create { tmp.newFile("p.preferences_pb") }) }
    private val people by lazy { PeopleRepository(db, settings, contacts) }
    private val rio by lazy { RelationshipRepository(db) }
    private val main get() = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }
    private fun src(path: String) = main.resolve(path).readText()

    @After fun close() { runCatching { db.close() } }

    private suspend fun person(name: String): Person = people.addPerson(Person(name = name), t0).let { id -> people.people().single { it.id == id } }
    private suspend fun rituals() = rio.observeRituals().first()

    // ------------------------------------------------------------------ Q2

    @Test fun q2_deletingTheLioDateChangesTheStoredRhythmToNone() = runBlocking {
        val amma = person("Amma")
        val dateId = people.addMoment(LifeMoment(personId = amma.id, kind = MomentKind.ANNIVERSARY, month = 6, day = 12), t0)
        val dateUid = people.moments().single { it.id == dateId }.uid
        val id = rio.addRitual("Our anniversary trip", setOf(amma.uid), RitualRhythmChoice.YearlyOn(dateUid), t0)!!
        assertEquals("YEARLY", db.relationships().anchor(id)!!.rhythm)
        people.deleteMoment(dateId)
        val stored = db.relationships().anchor(id)!!
        assertEquals("stored rhythm is NONE", "NONE", stored.rhythm)
        assertNull(stored.lifeMomentUid); assertNull(stored.month); assertNull(stored.day)
        val r = rituals().single()
        assertEquals(Rhythm.NONE, r.rhythm); assertEquals("the Ritual stays", "Our anniversary trip", r.text)
        assertEquals("Now and then", Rituals.rhythmWords(r)); assertNull(Rituals.next(r, today))
    }

    @Test fun q2_otherRitualsAreUntouched() = runBlocking {
        val amma = person("Amma")
        val d1 = people.addMoment(LifeMoment(personId = amma.id, kind = MomentKind.BIRTHDAY, month = 3, day = 4), t0)
        val d2 = people.addMoment(LifeMoment(personId = amma.id, kind = MomentKind.ANNIVERSARY, month = 6, day = 12), t0)
        val u2 = people.moments().single { it.id == d2 }.uid
        rio.addRitual("Anniversary", setOf(amma.uid), RitualRhythmChoice.YearlyOn(u2), t0)
        rio.addRitual("Own date", setOf(amma.uid), RitualRhythmChoice.Yearly(5, 5), t0)
        rio.addRitual("Sunday call", setOf(amma.uid), RitualRhythmChoice.Weekly(7), t0)
        people.deleteMoment(d1)            // an unrelated date
        assertEquals(listOf(Rhythm.YEARLY, Rhythm.YEARLY, Rhythm.WEEKLY), rituals().sortedBy { it.id }.map { it.rhythm })
        people.deleteMoment(d2)
        assertEquals(listOf(Rhythm.NONE, Rhythm.YEARLY, Rhythm.WEEKLY), rituals().sortedBy { it.id }.map { it.rhythm })
    }

    @Test fun q2_noneSurvivesClosingAndReopeningTheDatabase() = runBlocking {
        val file = tmp.newFile("q2.db")
        fun open() = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java, file.absolutePath)
            .allowMainThreadQueries().build().also { RitualTriggers.install(it.openHelper.writableDatabase) }
        val first = open()
        val repo = PeopleRepository(first, settings, contacts)
        val pid = repo.addPerson(Person(name = "Amma"), t0); val uid = repo.people().single().uid
        val dateId = repo.addMoment(LifeMoment(personId = pid, kind = MomentKind.ANNIVERSARY, month = 6, day = 12), t0)
        val dateUid = repo.moments().single().uid
        val id = RelationshipRepository(first).addRitual("Trip", setOf(uid), RitualRhythmChoice.YearlyOn(dateUid), t0)!!
        repo.deleteMoment(dateId)
        first.close()
        val second = open()
        try {
            assertEquals("NONE", second.relationships().anchor(id)!!.rhythm)
            assertEquals(Rhythm.NONE, RelationshipRepository(second).observeRituals().first().single().rhythm)
        } finally { second.close() }
    }

    @Test fun q2_aRitualOrphanedBeforeTheRuleIsBroughtIntoLine_atOpen_withoutAVersionChange() = runBlocking {
        val amma = person("Amma")
        val id = rio.addRitual("Old orphan", setOf(amma.uid), RitualRhythmChoice.Yearly(5, 5), t0)!!
        db.openHelper.writableDatabase.execSQL("UPDATE relationship_anchors SET month = NULL, day = NULL WHERE id = $id")   // the old outcome: YEARLY, no date
        val keep = rio.addRitual("Dated", setOf(amma.uid), RitualRhythmChoice.Yearly(8, 9), t0)!!
        assertEquals("YEARLY", db.relationships().anchor(id)!!.rhythm)
        RitualTriggers.install(db.openHelper.writableDatabase)
        assertEquals("NONE", db.relationships().anchor(id)!!.rhythm)
        assertEquals("YEARLY", db.relationships().anchor(keep)!!.rhythm)
        // Restated at equal strength in the B labels build (owner L2484 item 5, L2485 item 6): Q2 still changes no schema;
        // the only step after v30 is the B labels migration.
        // Restated at equal strength in the Lio Stage 1A build (owner's typed Stage 1A pins line, 27 Nov 2026, "because v32 adds a migration"): still a literal version
        // (Q2 changes no version); the steps after v30 are exactly B labels, then Lio Stage 1A.
        // Restated at equal strength in the circles build (circles phase 0 R4 section 5, under the owner's standing build delegation (Master's pins P-01 and P-02); v33 adds a migration): still a literal version (Q2 changes no version);
        // the steps after v30 are exactly B labels, then Lio Stage 1A, then circles. (P-01, P-02)
        assertEquals("Q2 changes no version; the database is circles' v33", 33, RIYO_DB_VERSION)
        assertEquals("the later steps are B labels, then Lio Stage 1A, then circles",
            listOf(RiyoDatabase.MIGRATION_RIO_LABELS, RiyoDatabase.MIGRATION_LIO_STAGE1A, RiyoDatabase.MIGRATION_RIO_CIRCLES), RiyoDatabase.ALL_MIGRATIONS.filter { it.startVersion >= 30 })
    }

    // ------------------------------------------------------------------ Q3

    private fun p(name: String, uid: String, hidden: Boolean) = Person(name = name, uid = uid, hidden = hidden)

    @Test fun q3_hiddenPersonIsAPersonWhenHideNamesIsOn_andTheNameNeverAppears() {
        val all = listOf(p("Amma", "a", false), p("Secretname", "s", true), p("Bina", "b", false))
        val shown = alsoNames(all, hideNames = true, shared = setOf("a", "s", "b"), selfUid = "a")
        assertEquals(listOf(HIDDEN_PERSON_STAND_IN, "Bina"), shown)
        assertEquals("A person", HIDDEN_PERSON_STAND_IN)
        assertFalse("no name leak", shown.joinToString(" ").contains("Secretname"))
    }

    @Test fun q3_withHideNamesOff_namesShowAsBefore_andOnlyHiddenPeopleAreChangedWhenOn() {
        val all = listOf(p("Amma", "a", false), p("Secretname", "s", true), p("Bina", "b", false))
        assertEquals(listOf("Secretname", "Bina"), alsoNames(all, hideNames = false, shared = setOf("a", "s", "b"), selfUid = "a"))
        assertEquals("a visible person keeps their name", listOf("Bina"), alsoNames(all, hideNames = true, shared = setOf("a", "b"), selfUid = "a"))
        assertTrue("nobody else on it, nothing to show", alsoNames(all, hideNames = true, shared = setOf("a"), selfUid = "a").isEmpty())
    }

    @Test fun q3_bothAlsoLinesGoThroughTheHelper_noRawNameListLeft() {
        listOf("ui/people/PeopleScreen.kt", "ui/people/RitualsUi.kt").forEach { f ->
            val s = src(f)
            assertTrue("$f uses alsoNames", s.contains("alsoNames(ui,"))
            assertFalse("$f does not list names from ui.people for the Also line", Regex("""ui\.people\.filter \{ it\.uid in \w+\.personUids""").containsMatchIn(s))
        }
        assertTrue(src("ui/people/AlsoAbout.kt").contains("PROPOSED wording, owner approval pending"))
    }

    // ------------------------------------------------------------------ Q4

    @Test fun q4_readingContactsAndMatchingNamesStoresNothing_andActsOnlyWhenRememberIsCalled() = runBlocking {
        val mom = person("Mom")
        events = listOf(ContactEvent("mom", MomentKind.BIRTHDAY, 11, 14, null), ContactEvent("Rahul", MomentKind.BIRTHDAY, 2, 3, 1990))
        val found = people.contactEvents()
        val cands = LifeMoments.candidates(found, people.people(), people.moments(), settings.current().noticedDeclined, people.salt(), today)
        assertEquals("name-matched candidate offered", mom.id, cands.first { it.name == "mom" }.personId)
        assertEquals("nothing attached or created without a tap", 1, people.people().size); assertTrue(people.moments().isEmpty())
        people.remember(cands.first { it.name == "mom" })      // the confirming tap
        assertEquals(1, people.moments().size); assertEquals(mom.id, people.moments().single().personId)
        assertEquals("the other candidate is still only an offer", 1, people.people().size)
    }

    @Test fun q4_notNowStoresOnlyASaltedKey_notTheNameOrADate() = runBlocking {
        events = listOf(ContactEvent("Rahul", MomentKind.BIRTHDAY, 2, 3, null))
        val c = LifeMoments.candidates(people.contactEvents(), people.people(), people.moments(), emptySet(), people.salt(), today).single()
        people.decline(c.key)
        assertTrue(people.people().isEmpty() && people.moments().isEmpty())
        assertFalse(settings.current().noticedDeclined.any { it.contains("Rahul", true) })
    }

    @Test fun q4_noPathSavesWithoutTheConfirmingTap() {
        val screen = src("ui/people/PeopleScreen.kt")
        assertFalse("the keyboard's Done key no longer saves Tell Riyo", screen.contains("onDone = { if (parsed != null) save() }"))
        assertEquals("save() is reached only from the Remember button", 1, Regex("""::save""").findAll(screen).count())
        assertEquals("and nowhere is it called directly", 0, Regex("""[^n] save\(\)""").findAll(screen).count())
        val vm = src("ui/PeopleViewModel.kt")
        listOf("init {", "fun refreshContacts").forEach { marker ->
            val body = vm.substringAfter(marker).substringBefore("\n    }\n")
            assertFalse("$marker must not remember anything", body.contains("people.remember("))
        }
        val callers = main.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { Regex("""people\.remember(Card)?\(""").containsMatchIn(it.readText()) }.map { it.name }.toSet()
        assertEquals(setOf("PeopleViewModel.kt", "BirthdayCardUi.kt"), callers)
        val card = src("ui/BirthdayCardUi.kt")
        assertTrue("rememberCard sits inside the Remember button's confirm", card.indexOf("rememberCard") > card.indexOf("confirmButton"))
        assertEquals(1, Regex("""rememberCard\(""").findAll(card).count())
    }

    // ------------------------------------------------------------------ Q5

    @Test fun q5_noNewValueIsWrittenToTheLegacyLabel() = runBlocking {
        val id = people.addPerson(Person(name = "Amma", label = "Mom"), t0)
        assertNull("a new person never gets a label", db.people().person(id)!!.label)
        val back = people.people().single { it.id == id }
        people.updatePerson(back.copy(label = "Grandmother", note = "x"))
        assertNull("an edit never writes a label", db.people().person(id)!!.label)
        assertEquals("other edits still work", "x", db.people().person(id)!!.note)
        people.remember(MomentParser.parse("Dad's birthday 3 May", today) as MomentParser.Parsed)
        assertTrue(db.people().people().all { it.label == null })
    }

    @Test fun q5_aLegacyLabelIsStillReadAndKeptAsStored() = runBlocking {
        val id = db.people().insertPerson(PersonEntity(name = "Amma", label = "Mom", note = null, source = "USER", privacy = "NORMAL", createdAt = 1, updatedAt = 1))
        val p = people.people().single { it.id == id }
        assertEquals("still read", "Mom", p.label)
        people.updatePerson(p.copy(label = "Changed", privacy = PersonPrivacy.DISCREET))
        val after = db.people().person(id)!!
        assertEquals("kept as stored, not erased and not replaced", "Mom", after.label)
        assertEquals("DISCREET", after.privacy)
        assertEquals("Mom", people.observePeople().first().single().label)
    }
}
