package com.riyo.app.rio.blabels

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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
import com.riyo.app.domain.rio.Boundaries
import com.riyo.app.domain.rio.RelationshipContext
import com.riyo.app.domain.rio.RelationshipIntention
import com.riyo.app.domain.rio.RelationshipLabels
import com.riyo.app.domain.rio.RelationshipSuggestions
import com.riyo.app.domain.rio.Season
import com.riyo.app.domain.rio.SuggestionSetting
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

/**
 * Signed RIO Amendment B, labels part (B_LABELS_FILLED_R4.md section 3, sha256 57587ad4...), the store and its rules, with the
 * owner's 26 Nov answers: G1-Q1 (labels go at D2 step (6), Rio's own row), G1-Q2 (S1: two columns), G1-Q4 (the late-write gap
 * carried and stated), G1-Q5 (the clear removes every label), G1-Q6 (legacy label untouched), MQ-3 (no duplicates, refused
 * quietly), MQ-4 (an edited label keeps its place), MQ-6 (the gap is pinned). Plan: PHASE0_PLAN.md tests T-01 to T-39.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RioBLabelsStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val db by lazy { Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build() }
    private val settings by lazy { SettingsRepository(ApplicationProvider.getApplicationContext(), PreferenceDataStoreFactory.create { tmp.newFile("p.preferences_pb") }) }
    private val people by lazy { PeopleRepository(db, settings, object : ContactDates { override fun permitted() = false; override fun events() = emptyList<ContactEvent>() }) }
    private val rio by lazy { RelationshipRepository(db) }
    private val t0 = 1_800_000_000_000L
    private val day = 24 * 60 * 60 * 1000L

    @After fun close() { runCatching { db.close() } }

    private suspend fun add(name: String): Person {
        val id = people.addPerson(Person(name = name), t0)
        people.addMoment(LifeMoment(personId = id, kind = MomentKind.BIRTHDAY, month = 5, day = 12), t0)
        return people.people().single { it.id == id }
    }
    private suspend fun labels(p: Person) = rio.get(p.uid)?.labels.orEmpty()
    private suspend fun three(p: Person) {
        assertTrue(rio.addRelationshipLabel(p.uid, "Mom", t0)); assertTrue(rio.addRelationshipLabel(p.uid, "Mentor", t0))
        assertTrue(rio.addRelationshipLabel(p.uid, "Best Friend", t0))
    }
    private fun rawRow(uid: String): List<String?> = db.openHelper.readableDatabase.query("SELECT label, label2, label3 FROM relationship_context WHERE personUid = ?", arrayOf(uid))
        .use { c -> if (c.moveToFirst()) listOf(c.getString(0), c.getString(1), c.getString(2)) else emptyList() }

    // ------------------------------------------------------------------ clause (1): up to 3, the name rule, the order added

    @Test fun t01_b1_upTo3Labels_aFourthIsRefusedAndChangesNothing() = runBlocking {
        val a = add("Amma")
        assertEquals(3, RelationshipLabels.MAX_LABELS)
        three(a)
        val before = rio.get(a.uid)
        assertFalse("a fourth label is refused", rio.addRelationshipLabel(a.uid, "Neighbor", t0 + 5))
        assertEquals("nothing changed, not even the time", before, rio.get(a.uid))
        assertEquals(listOf("Mom", "Mentor", "Best Friend"), labels(a))
        assertEquals(listOf("Mom", "Mentor", "Best Friend"), rawRow(a.uid))
    }

    @Test fun t02_eachLabel_takesTheNameRule_cutAt40AtAWholeCharacter_blankIsNone() = runBlocking {
        val a = add("Amma")
        val decomposed = "José"; val composed = "José"
        assertTrue(rio.addRelationshipLabel(a.uid, "  $decomposed  ", t0))
        assertTrue(rio.addRelationshipLabel(a.uid, "x".repeat(39) + "😀", t0))      // an emoji (2 units) at 40 does not fit whole
        assertTrue(rio.addRelationshipLabel(a.uid, "y".repeat(50), t0))
        assertEquals(listOf(composed, "x".repeat(39), "y".repeat(40)), labels(a))
        val b = add("Bina")
        assertFalse("blank is none", rio.addRelationshipLabel(b.uid, "   ", t0))
        assertFalse(rio.addRelationshipLabel(b.uid, null, t0))
        assertNull("no row for nothing", rio.get(b.uid))
    }

    @Test fun t03_b2b_labelsKeepTheOrderAdded_removingTheMiddleOneKeepsTheOthersInOrder() = runBlocking {
        val a = add("Amma")
        assertTrue(rio.addRelationshipLabel(a.uid, "Zeta", t0)); assertTrue(rio.addRelationshipLabel(a.uid, "Alpha", t0)); assertTrue(rio.addRelationshipLabel(a.uid, "Mid", t0))
        assertEquals("the order added, never alphabetical (TB-2 a)", listOf("Zeta", "Alpha", "Mid"), labels(a))
        assertTrue(rio.removeRelationshipLabel(a.uid, 1, "Alpha", t0))
        assertEquals(listOf("Zeta", "Mid"), labels(a))
        assertEquals("stored without a gap", listOf("Zeta", "Mid", null), rawRow(a.uid))
        assertTrue(rio.addRelationshipLabel(a.uid, "Alpha", t0))
        assertEquals("a label added again goes last", listOf("Zeta", "Mid", "Alpha"), labels(a))
    }

    @Test fun t04_mq4_editingALabelKeepsItsPlace_aBlankEditRemovesIt() = runBlocking {
        val a = add("Amma"); three(a)
        assertTrue(rio.editRelationshipLabel(a.uid, 1, "  Teacher ", t0))
        assertEquals(listOf("Mom", "Teacher", "Best Friend"), labels(a))
        assertTrue(rio.editRelationshipLabel(a.uid, 0, "", t0))
        assertEquals(listOf("Teacher", "Best Friend"), labels(a))
        assertFalse("no such position", rio.editRelationshipLabel(a.uid, 5, "x", t0))
        assertEquals(listOf("Teacher", "Best Friend"), labels(a))
    }

    @Test fun t39_mq3_aLabelThePersonAlreadyHas_isRefusedQuietly_onAddAndOnEdit() = runBlocking {
        val a = add("Amma")
        assertTrue(rio.addRelationshipLabel(a.uid, "José", t0)); assertTrue(rio.addRelationshipLabel(a.uid, "Friend", t0))
        val before = rio.get(a.uid)
        listOf("Friend", "friend", "  FRIEND ", "José", "JOSÉ").forEach { same ->
            assertFalse("'$same' is a label they already have", rio.addRelationshipLabel(a.uid, same, t0 + 9))
            assertEquals(before, rio.get(a.uid))
        }
        assertFalse("an edit that repeats another label is refused", rio.editRelationshipLabel(a.uid, 1, "josé", t0 + 9))
        assertTrue("an edit to the same label in another case is its own label", rio.editRelationshipLabel(a.uid, 1, "FRIEND", t0 + 9))
        assertEquals(listOf("José", "FRIEND"), labels(a))
        rio.setRelationshipLabel(a.uid, "friend", t0 + 10)
        assertEquals("label 1 set to a repeat is refused too", listOf("José", "FRIEND"), labels(a))
        assertTrue(RelationshipLabels.hasDuplicate(listOf("a", "A"))); assertFalse(RelationshipLabels.hasDuplicate(listOf("a", "b")))
        // Refused quietly: no word exists for it.
        com.riyo.app.ui.people.RioLabelWords.ALL.forEach { assertFalse(it, it.contains("already", ignoreCase = true)) }
    }

    @Test fun t05_labelsNeverOrderPeople_peopleStayAlphabetical() = runBlocking {
        val z = add("Zara"); val a = add("Asha"); val m = add("Mira")
        rio.addRelationshipLabel(z.uid, "Aaa first", t0); rio.addRelationshipLabel(m.uid, "Partner", t0)
        assertEquals(listOf("Asha", "Mira", "Zara"), PeopleList.visible(people.people()).map { it.name })
        assertEquals(a.uid, PeopleList.visible(people.people()).first().uid)
    }

    @Test fun t06_labelsTriggerNothing_suggestionsAndBoundariesAreTheSameWithAndWithoutLabels() {
        val mom = Person(id = 1, name = "Mom", uid = "p-mom")
        val intention = RelationshipIntention(1, "More Sunday calls.", false, setOf("p-mom"), 10, 10, "i-1")
        val today = LocalDate.of(2026, 10, 7)
        listOf(SuggestionSetting.ON, SuggestionSetting.OFF, SuggestionSetting.UNSET, SuggestionSetting.PAUSED).forEach { s ->
            val bare = RelationshipContext("p-mom", suggestions = s)
            val labelled = bare.copy(label = "Boss", label2 = "Partner", label3 = "Family")
            assertEquals(RelationshipSuggestions.pick(true, mom, bare, listOf(intention), emptyList(), today),
                RelationshipSuggestions.pick(true, mom, labelled, listOf(intention), emptyList(), today))
            assertEquals(Boundaries.effective(bare, today), Boundaries.effective(labelled, today))
        }
    }

    // ------------------------------------------------------------------ L-3: the row keeps every label through other saves

    @Test fun t08_aSeasonNoteOrSuggestionsSave_keepsLabels2And3() = runBlocking {
        val a = add("Amma"); three(a)
        rio.setSeason(a.uid, Season.CLOSE, t0); rio.setNote(a.uid, "Calls on Sundays", t0); rio.setSuggestions(a.uid, SuggestionSetting.ON, null, t0)
        rio.setSeason(a.uid, null, t0)
        assertEquals(listOf("Mom", "Mentor", "Best Friend"), labels(a))
        assertEquals("Calls on Sundays", rio.get(a.uid)!!.contextNote)
    }

    @Test fun t09_clearingLabel1_keepsTheRowAndMovesLabels2And3Up() = runBlocking {
        val a = add("Amma"); three(a)
        rio.setRelationshipLabel(a.uid, "   ", t0)
        assertEquals(listOf("Mentor", "Best Friend"), labels(a))
        assertEquals(listOf("Mentor", "Best Friend", null), rawRow(a.uid))
        assertTrue(rio.removeRelationshipLabel(a.uid, 0, "Mentor", t0))
        assertEquals(listOf("Best Friend", null, null), rawRow(a.uid))
    }

    @Test fun t10_aRowWithOnlyLabel2Or3IsNotEmpty_andClearingTheLastLabelKeepsNoEmptyRow() = runBlocking {
        assertFalse(RelationshipContext("u", label2 = "x").isEmpty); assertFalse(RelationshipContext("u", label3 = "x").isEmpty)
        assertTrue(RelationshipContext("u").isEmpty)
        assertEquals(listOf("b", "c"), RelationshipContext("u", label2 = "b", label3 = "c").labels)
        assertEquals(RelationshipContext("u", label = "b", label2 = "c"), RelationshipContext("u", label2 = "b", label3 = "c").let { it.withLabels(it.labels) })
        val a = add("Amma")
        rio.addRelationshipLabel(a.uid, "Mom", t0); rio.addRelationshipLabel(a.uid, "Mentor", t0)
        rio.removeRelationshipLabel(a.uid, 0, "Mom", t0); rio.removeRelationshipLabel(a.uid, 0, "Mentor", t0)
        assertNull("an empty context keeps no row", rio.get(a.uid))
        assertEquals(emptyList<String?>(), rawRow(a.uid))
    }

    // ------------------------------------------------------------------ clause (5) Remove relationship context

    @Test fun t11_b5_removeContext_deletesAllThreeLabelsAndTheNote_keepsThePersonAndDates() = runBlocking {
        val a = add("Amma"); three(a); rio.setNote(a.uid, "note", t0)
        assertTrue(rio.removeContext(a.uid))
        assertNull(rio.get(a.uid)); assertEquals(emptyList<String?>(), rawRow(a.uid))
        assertEquals(1, people.people().size); assertEquals(1, people.moments().size)
    }

    @Test fun t12_removeContext_forASealedPerson_changesNothing_threeLabelsKept() = runBlocking {
        val a = add("Amma"); three(a)
        people.deletePerson(a.id, t0)
        assertFalse(rio.removeContext(a.uid))
        assertEquals("Core's purge clears it, not the user", listOf("Mom", "Mentor", "Best Friend"), rawRow(a.uid))
    }

    // ------------------------------------------------------------------ clause (6) deletion

    @Test fun t13_b6_g1q1_purge_removesAllThreeLabels_atRiosOwnStep_andReferencesToIsZero() = runBlocking {
        val a = add("Amma"); three(a)
        people.deletePerson(a.id, t0)
        assertTrue("Core's check counts the row while it exists", db.people().referencesTo(a.id, a.uid) >= 1)
        val steps = mutableListOf<PersonPurge.Step>()
        val purge = PersonPurge(db, rio, beforeStep = { step, _ -> steps += step })
        assertEquals(PersonPurge.Result(1, 0), purge.run(t0 + PersonDeletion.PURGE_MS))
        assertEquals("Rio's own step, in the shipped order (the D2 hold keeps PersonPurge as it is)",
            listOf(PersonPurge.Step.MOMENT_LINKS, PersonPurge.Step.RELATIONSHIP, PersonPurge.Step.PERSON_DATES, PersonPurge.Step.PERSON, PersonPurge.Step.VERIFY), steps)
        assertEquals(0, db.people().referencesTo(a.id, a.uid))
        assertEquals(emptyList<String?>(), rawRow(a.uid))
    }

    @Test fun t14_b6_aFailingPurgeRollsBack_allThreeLabelsKept() = runBlocking {
        val a = add("Amma"); three(a)
        people.deletePerson(a.id, t0)
        val failing = PersonPurge(db, rio, beforeStep = { step, _ -> if (step == PersonPurge.Step.PERSON) error("disk") })
        assertEquals(PersonPurge.Result(0, 1), failing.run(t0 + 8 * day))
        assertEquals(listOf("Mom", "Mentor", "Best Friend"), rawRow(a.uid))
    }

    @Test fun t15_g1q5_clearPeopleAndMoments_removesEveryLabel_sealedRowsIncluded() = runBlocking {
        val a = add("Amma"); val b = add("Bina"); three(a); three(b)
        people.deletePerson(b.id, t0)
        people.clearAll()
        assertEquals(0, db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM relationship_context").use { it.moveToFirst(); it.getInt(0) })
    }

    @Test fun t16_b6_erase_leavesNoLabel() = runBlocking {
        val a = add("Amma"); three(a)
        db.clearAllTables()                     // what EraseEverything does to the database (service/EraseEverything.kt)
        assertEquals(emptyList<String?>(), rawRow(a.uid))
    }

    @Test fun t17_b6_theUserDeletesAnyOneLabel_onlyIfItIsStillThere() = runBlocking {
        for (pos in 0..2) {
            val p = add("P$pos"); three(p)
            val gone = labels(p)[pos]
            assertFalse("a stale position removes nothing", rio.removeRelationshipLabel(p.uid, pos, "$gone-old", t0))
            assertTrue(rio.removeRelationshipLabel(p.uid, pos, gone, t0))
            assertEquals(listOf("Mom", "Mentor", "Best Friend") - gone, labels(p))
        }
    }

    // ------------------------------------------------------------------ G1-Q6, Gate 7A, D-18

    @Test fun t31_g1q6_theLegacyPeopleLabelIsUntouched_neverConvertedOrShown() = runBlocking {
        val id = people.addPerson(Person(name = "Amma"), t0)
        db.openHelper.writableDatabase.execSQL("UPDATE people SET label = 'Legacy' WHERE id = $id")
        val a = people.people().single()
        three(a)
        assertEquals("Legacy", db.people().person(id)!!.label)
        assertEquals(listOf("Mom", "Mentor", "Best Friend"), labels(a))
        assertFalse("never brought in as a RIO label", labels(a).contains("Legacy"))
    }

    @Test fun t35_useNoteAsContext_keepsLabels2And3() = runBlocking {
        val id = people.addPerson(Person(name = "Amma"), t0)
        val a = people.people().single(); people.updatePerson(a.copy(note = "old words"))
        three(a)
        assertEquals(PeopleRepository.UseNoteResult.USED, people.useNoteAsContext(id, t0))
        assertEquals(listOf("Mom", "Mentor", "Best Friend"), labels(a))
        assertEquals("old words", rio.get(a.uid)!!.contextNote)
    }

    @Test fun t38_d18_noLabelIsGuessedFromAName() = runBlocking {
        people.remember(MomentParser.parse("Mom's birthday is November 14", LocalDate.of(2026, 10, 7)) as MomentParser.Parsed)
        val mom = people.people().single()
        assertNull("no label from the name 'Mom'", rio.get(mom.uid))
    }

    // ------------------------------------------------------------------ G1-Q4 / owner MQ-6: the carried gap, pinned on purpose

    /**
     * PINS A KNOWN GAP ON PURPOSE (owner's G1-Q4 "Carry it, stated" and MQ-6 "a test pins today's gap so the later late-write fix
     * must change it on purpose"). L1918 (2) approved "A write about a person who is sealed or purged changes nothing", but its
     * code change is held (RG-6 a; RD-6 a, FD-13; N3 b). Today a label write for a sealed person, or for a uid already purged,
     * still reaches the row, exactly as the single label did. When the owner's own line authorises the fix, this test is changed
     * by that build to assert the opposite.
     */
    @Test fun t36_g1q4_theCarriedLateWriteGap_isPinned_aLabelWriteForASealedOrPurgedPersonStillReachesTheRow() = runBlocking {
        val a = add("Amma")
        people.deletePerson(a.id, t0)
        assertTrue("CARRIED GAP: a sealed person's label write is not refused", rio.addRelationshipLabel(a.uid, "Late", t0))
        assertEquals(listOf("Late", null, null), rawRow(a.uid))
        PersonPurge(db, rio).run(t0 + PersonDeletion.PURGE_MS)
        assertEquals(emptyList<String?>(), rawRow(a.uid))
        assertTrue("CARRIED GAP: a purged uid's label write makes a new row", rio.addRelationshipLabel(a.uid, "Later", t0 + PersonDeletion.PURGE_MS))
        assertEquals(listOf("Later", null, null), rawRow(a.uid))
    }
}
