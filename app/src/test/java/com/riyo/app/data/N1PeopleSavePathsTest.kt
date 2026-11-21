package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.PersonEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.ContactDates
import com.riyo.app.data.repository.PeopleRepository
import com.riyo.app.data.repository.RelationshipRepository
import com.riyo.app.domain.people.ContactEvent
import com.riyo.app.domain.people.LifeMoments
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.MomentParser
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.people.PersonPrivacy
import com.riyo.app.domain.profile.BirthdayCode
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.text.Normalizer
import java.time.LocalDate

/**
 * N1 (owner answers A, B, C and E): each People save path and the RIO relationship label take the shared name rule on a
 * new save; an edit that leaves the name alone keeps the stored bytes; "Use as context" writes the stored name back as it
 * is; the duplicate checks find a stored name in the other Unicode form. No stored row is rewritten by N1 itself.
 *
 * W1 Tell Riyo (addPerson), W2 a Contacts candidate the user remembers, W3 a birthday card, W4 updatePerson, W5 "Use as
 * context" (unchanged), W6 RelationshipRepository's label. Every name is synthetic; characters whose form matters are built
 * from their code points (named beside each).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class N1PeopleSavePathsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val t0 = 1_800_000_000_000L
    private val today = LocalDate.of(2026, 10, 7)
    private var events = emptyList<ContactEvent>()
    private val contacts = object : ContactDates { override fun permitted() = true; override fun events() = events }

    private val db by lazy { Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build() }
    private val settings by lazy { SettingsRepository(ApplicationProvider.getApplicationContext(), PreferenceDataStoreFactory.create { tmp.newFile("p.preferences_pb") }) }
    private val people by lazy { PeopleRepository(db, settings, contacts) }
    private val rio by lazy { RelationshipRepository(db) }
    private val main get() = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }
    private fun src(path: String) = main.resolve(path).readText()

    @After fun close() { runCatching { db.close() } }

    private fun cp(vararg c: Int) = buildString { c.forEach { appendCodePoint(it) } }
    private fun isNfc(s: String) = Normalizer.isNormalized(s, Normalizer.Form.NFC)
    private val composedJose = "Jos" + cp(0x00E9)                    // e with acute as one character (U+00E9)
    private val decomposedJose = "Jose" + cp(0x0301)                 // e, then the combining acute (U+0301)
    private val upperComposedJose = "JOS" + cp(0x00C9)               // E with acute as one character (U+00C9)
    private val a39 = "a".repeat(39)
    private val markAtTheEdge = a39 + cp(0x0915, 0x093E)             // 41 units: KA, then its VOWEL SIGN AA as the 41st
    private val pairAtTheEdge = a39 + cp(0x1F600)                    // 41 units: one surrogate pair across the 40 line

    /** A row as an earlier build may have stored it (not through N1's rule). */
    private suspend fun storedRaw(name: String, note: String? = null): Long =
        db.people().insertPerson(PersonEntity(name = name, label = null, note = note, source = "USER", privacy = "NORMAL", createdAt = 1, updatedAt = 1))
    private suspend fun nameOf(id: Long) = db.people().person(id)!!.name

    // ------------------------------------------------------------------ W1 Tell Riyo (addPerson)

    @Test fun w1_tellRiyo_savesTheNameInNfc() = runBlocking {
        val (pid, _, created) = people.remember(MomentParser.parse("$decomposedJose's birthday 3 March", today) as MomentParser.Parsed)
        assertTrue(created)
        assertEquals(composedJose, nameOf(pid!!))
    }

    @Test fun w1_addPerson_cleansEveryNewName() = runBlocking {
        assertEquals(composedJose, nameOf(people.addPerson(Person(name = "  $decomposedJose  "), t0)))
        assertEquals("never separates a letter from its mark", a39, nameOf(people.addPerson(Person(name = markAtTheEdge), t0)))
        assertEquals("never splits a surrogate pair", a39, nameOf(people.addPerson(Person(name = pairAtTheEdge), t0)))
        assertEquals("a plain name as before", "Asha", nameOf(people.addPerson(Person(name = " Asha "), t0)))
    }

    @Test fun w1_c_aComposedTellRiyoName_findsADecomposedStoredPerson() = runBlocking {
        val stored = storedRaw("JOSE" + cp(0x0301))                  // upper case, decomposed
        val (pid, _, created) = people.remember(MomentParser.parse("$composedJose's birthday 3 March", today) as MomentParser.Parsed)
        assertFalse("no second person", created)
        assertEquals(stored, pid)
        assertEquals(1, people.people().size)
        assertEquals("the stored row is not rewritten (answer A)", "JOSE" + cp(0x0301), nameOf(stored))
    }

    // ------------------------------------------------------------------ W2 a Contacts candidate

    @Test fun w2_aContactName_isSavedInNfc_andCutAtAWholeCharacter() = runBlocking {
        events = listOf(ContactEvent(decomposedJose, MomentKind.BIRTHDAY, 11, 14, null), ContactEvent(markAtTheEdge, MomentKind.BIRTHDAY, 2, 3, null))
        val cands = LifeMoments.candidates(people.contactEvents(), people.people(), people.moments(), emptySet(), people.salt(), today)
        val (jose, _, _) = people.remember(cands.single { it.name == decomposedJose })
        val (long, _, _) = people.remember(cands.single { it.name == markAtTheEdge })
        assertEquals(composedJose, nameOf(jose)); assertTrue(isNfc(nameOf(jose)))
        assertEquals(a39, nameOf(long))
    }

    @Test fun w2_c_aDecomposedContact_matchesAComposedStoredPerson() = runBlocking {
        val id = people.addPerson(Person(name = composedJose), t0)
        events = listOf(ContactEvent(decomposedJose.lowercase(), MomentKind.BIRTHDAY, 11, 14, null))
        val c = LifeMoments.candidates(people.contactEvents(), people.people(), people.moments(), emptySet(), people.salt(), today).single()
        assertEquals(id, c.personId)
        people.remember(c)
        assertEquals("no second person", 1, people.people().size)
        assertEquals(id, people.moments().single().personId)
    }

    // ------------------------------------------------------------------ W3 a birthday card

    @Test fun w3_aCardName_isSavedInNfc_andTheOtherFormIsAlreadyKnown() = runBlocking {
        assertEquals(PeopleRepository.CardResult.REMEMBERED, people.rememberCard(BirthdayCode.Shared(decomposedJose, 19, 11)))
        assertEquals(composedJose, people.people().single().name)
        assertEquals(PeopleRepository.CardResult.ALREADY_KNOWN, people.rememberCard(BirthdayCode.Shared(upperComposedJose, 19, 11)))
        assertEquals(1, people.people().size); assertEquals(1, people.moments().size)
    }

    @Test fun w3_c_aCard_findsADecomposedStoredPerson_andTheCutHolds() = runBlocking {
        val stored = storedRaw(decomposedJose)
        assertEquals(PeopleRepository.CardResult.REMEMBERED, people.rememberCard(BirthdayCode.Shared(composedJose, 3, 3)))
        assertEquals("no second person", 1, people.people().size)
        assertEquals(stored, people.moments().single().personId)
        assertEquals("the stored row is not rewritten (answer A)", decomposedJose, nameOf(stored))
        people.rememberCard(BirthdayCode.Shared(pairAtTheEdge, 1, 1))
        assertTrue("never splits a surrogate pair", people.people().any { it.name == a39 })
    }

    // ------------------------------------------------------------------ W4 updatePerson (answer B)

    @Test fun w4_b_anEditThatLeavesTheNameAlone_keepsTheStoredBytes_evenWhenNotNfc() = runBlocking {
        val odd = listOf(decomposedJose, " Asha ", markAtTheEdge)       // not NFC; untrimmed; longer than the cut
        odd.forEach { name ->
            val id = storedRaw(name)
            val p = people.people().single { it.id == id }
            people.updatePerson(p.copy(privacy = PersonPrivacy.DISCREET))  // the "Discreet on Home" toggle
            assertEquals("byte for byte: $name", name, nameOf(id))
            assertEquals("DISCREET", db.people().person(id)!!.privacy)
        }
        assertFalse(isNfc(decomposedJose))
    }

    @Test fun w4_aNameThatChanged_takesTheRule_andBlankFallsBackAsBefore() = runBlocking {
        val id = people.addPerson(Person(name = "Rahul"), t0)
        val p = people.people().single()
        people.updatePerson(p.copy(name = "  Zoe" + cp(0x0308) + "  "))      // e, then the combining diaeresis (U+0308)
        assertEquals("Zo" + cp(0x00EB), nameOf(id))                          // composed e with diaeresis (U+00EB)
        people.updatePerson(people.people().single().copy(name = markAtTheEdge))
        assertEquals(a39, nameOf(id))
        people.updatePerson(people.people().single().copy(name = "   "))
        assertEquals("the existing ifBlank fall-back keeps what was passed", "   ", nameOf(id))
    }

    // ------------------------------------------------------------------ W5 "Use as context" (unchanged)

    @Test fun w5_useAsContext_writesTheStoredNameBackUnchanged() = runBlocking {
        val id = storedRaw(decomposedJose, note = "old words")
        assertEquals(PeopleRepository.UseNoteResult.USED, people.useNoteAsContext(id, t0))
        assertEquals(decomposedJose, nameOf(id))
    }

    // ------------------------------------------------------------------ W6 the RIO relationship label

    @Test fun w6_theRelationshipLabel_isSavedInNfc_andCutAtAWholeCharacter() = runBlocking {
        people.addPerson(Person(name = "Amma"), t0)
        val uid = people.people().single().uid
        rio.setRelationshipLabel(uid, "  $decomposedJose  ", t0)
        assertEquals(composedJose, rio.get(uid)!!.label)
        rio.setRelationshipLabel(uid, markAtTheEdge, t0)
        assertEquals(a39, rio.get(uid)!!.label)
        rio.setRelationshipLabel(uid, "Mom", t0)
        assertEquals("a preset as before", "Mom", rio.get(uid)!!.label)
    }

    // ------------------------------------------------------------------ where the rule is used

    @Test fun theDuplicateChecksUseTheSharedRule_andTheNotNowKeyDoesNot() {
        val repo = src("data/repository/PeopleRepository.kt")
        assertEquals(2, Regex("""PersonNames\.same\(""").findAll(repo).count())
        assertFalse("no raw name comparison is left", Regex("""\.name\.equals\(""").containsMatchIn(repo))
        assertFalse("no raw cut is left", repo.contains("take(40)"))
        val life = src("domain/people/LifeMoments.kt")
        assertEquals(1, Regex("""PersonNames\.same\(""").findAll(life).count())
        assertTrue("the decline key is as before", life.contains("""key(salt, e.name.trim().lowercase(), e.kind.name)"""))
        val card = src("ui/BirthdayCardUi.kt")
        assertTrue("the own-card check", card.contains("PersonNames.same(it.name, shared.name)"))
        val rule = src("domain/people/PersonNames.kt")
        listOf("dao", "Room", "DataStore", "settings").forEach { assertFalse("the rule stores nothing ($it)", rule.contains(it)) }
    }

    @Test fun round2_theLabelFieldCutsWithTheSharedCut_andTheSaveStillCleans() {
        val screen = src("ui/people/PeopleScreen.kt")
        assertTrue("the field uses the shared cut", screen.contains("label = com.riyo.app.domain.people.PersonNames.cut(it, com.riyo.app.domain.rio.RelationshipLabels.MAX)"))
        assertFalse("no raw take(MAX) on the label field", screen.contains("label = it.take(com.riyo.app.domain.rio.RelationshipLabels.MAX)"))
        assertTrue("the stored label still goes through the rule",
            src("data/repository/RelationshipRepository.kt").contains("it.copy(label = RelationshipLabels.clean(label))"))
    }
}
