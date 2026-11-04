package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.ContactDates
import com.riyo.app.data.repository.LioRepository
import com.riyo.app.data.repository.PeopleRepository
import com.riyo.app.data.repository.PersonPurge
import com.riyo.app.data.repository.RelationshipRepository
import com.riyo.app.domain.lio.MomentMeaning
import com.riyo.app.domain.people.ContactEvent
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.people.PersonDeletion
import com.riyo.app.domain.rio.RitualRhythmChoice
import com.riyo.app.domain.rio.Season
import com.riyo.app.ui.people.RioBoundary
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

/**
 * RIO slices A-D (owner rulings of 4 Nov 2026: OWNER-RIO-SLICES-A-F-1104, CC-2, CC-3, CC-5, 2A). Repository-level checks:
 * the Moment-link path for sealed people, linkPerson admission, shared records when a participant is sealed, and
 * removeContext never succeeding silently. Immediate suppression is tested apart from eventual deletion (CC-5).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RioLifecyclePrivacyTest {
    @get:Rule val tmp = TemporaryFolder()

    private val db by lazy { Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build() }
    private val settings by lazy { SettingsRepository(ApplicationProvider.getApplicationContext(), PreferenceDataStoreFactory.create { tmp.newFile("p.preferences_pb") }) }
    private val people by lazy { PeopleRepository(db, settings, object : ContactDates { override fun permitted() = false; override fun events() = emptyList<ContactEvent>() }) }
    private val rio by lazy { RelationshipRepository(db) }
    private val lio by lazy { LioRepository(db, settings, { emptyList() }, { _, _ -> emptyList() }) }
    private val t0 = 1_800_000_000_000L

    @After fun close() { runCatching { db.close() } }

    private suspend fun person(name: String): Person =
        people.addPerson(Person(name = name), t0).let { id -> people.people().single { it.id == id } }
    private fun rawCount(sql: String): Int = db.query(sql, null).use { it.moveToFirst(); it.getInt(0) }

    // ------------------------------------------------------------------ A: the Moment path

    @Test fun a1_aSealedPersonsMomentLinks_areUnreadable_yetKeptPhysicallyUntilThePurge() = runBlocking {
        val amma = person("Amma"); val ravi = person("Ravi")
        val m = lio.log(MomentMeaning.CONNECTION, "Dinner with the family"); lio.linkPerson(m, amma.uid); lio.linkPerson(m, ravi.uid)
        people.deletePerson(amma.id, t0)                                           // sealed now
        assertEquals("immediate suppression: peopleOf", listOf(ravi.uid), lio.peopleOf(m))
        assertEquals("immediate suppression: observePeopleLinks", setOf(ravi.uid), lio.observePeopleLinks().first()[m])
        assertEquals("the reference itself is only removed by the ordered purge", 2, rawCount("SELECT COUNT(*) FROM moment_people"))
        assertEquals(PersonPurge.Result(1, 0), PersonPurge(db, rio).run(t0 + PersonDeletion.PURGE_MS))
        assertEquals("eventual deletion", 1, rawCount("SELECT COUNT(*) FROM moment_people"))
        assertEquals(0, db.people().referencesTo(amma.id, amma.uid))
    }

    @Test fun a2_aMomentLinkedOnlyToASealedPerson_hasNoReadableLinks_andItsWordsAreNeverTouched() = runBlocking {
        val amma = person("Amma")
        val m = lio.log(MomentMeaning.CONNECTION, "Tea with Amma"); lio.linkPerson(m, amma.uid)
        people.deletePerson(amma.id, t0)
        assertTrue(lio.peopleOf(m).isEmpty())
        assertFalse("no key for a Moment whose only link is sealed", lio.observePeopleLinks().first().containsKey(m))
        assertEquals("sealing never rewrites Moment text (CC-5)", "Tea with Amma", lio.memories().single().notes)
    }

    @Test fun a3_aHiddenPersonsLinksStayReadable_chipsAreHiddenByLioNotByDeletingTheLink() = runBlocking {
        val amma = person("Amma")
        val m = lio.log(MomentMeaning.CONNECTION, null); lio.linkPerson(m, amma.uid)
        people.setHidden(amma.id, true, t0)
        assertEquals(listOf(amma.uid), lio.peopleOf(m))
        assertEquals(setOf(amma.uid), lio.observePeopleLinks().first()[m])
    }

    @Test fun a4_linkPersonRefusesASealedAnUnknownAndAPurgedPerson() = runBlocking {
        val amma = person("Amma"); val ravi = person("Ravi")
        val m = lio.log(MomentMeaning.CONNECTION, null)
        people.deletePerson(amma.id, t0)
        lio.linkPerson(m, amma.uid)                               // sealed
        lio.linkPerson(m, "11111111-1111-4111-8111-111111111111") // unknown
        assertEquals("nothing was written", 0, rawCount("SELECT COUNT(*) FROM moment_people"))
        people.deletePerson(ravi.id, t0 + 1)
        PersonPurge(db, rio).run(t0 + PersonDeletion.PURGE_MS + 1)
        lio.linkPerson(m, ravi.uid)                               // purged
        assertEquals(0, rawCount("SELECT COUNT(*) FROM moment_people"))
        val bina = person("Bina"); lio.linkPerson(m, bina.uid)
        assertEquals("an ACTIVE person can still be linked", listOf(bina.uid), lio.peopleOf(m))
    }

    @Test fun a5_whatRioReadsOfTheMomentPath_isOnlyWhoHasAMoment_noIdsNoText() = runBlocking {
        val amma = person("Amma"); val ravi = person("Ravi")
        val m = lio.log(MomentMeaning.CONNECTION, "Private words"); lio.linkPerson(m, amma.uid); lio.linkPerson(m, ravi.uid)
        people.deletePerson(ravi.id, t0)
        val active = people.people().map { it.uid }.toSet()
        assertEquals(setOf(amma.uid), RioBoundary.peopleWithMoments(lio.observePeopleLinks().first(), active))
    }

    // ------------------------------------------------------------------ B: a shared record when a participant is sealed

    @Test fun b1_aSharedIntentionAndRitualSurviveForTheSurvivor_theSealedParticipantIsAbsent() = runBlocking {
        val amma = person("Amma"); val ravi = person("Ravi")
        val own = rio.addIntention("Only Ravi", setOf(ravi.uid), t0)!!
        val sharedI = rio.addIntention("A trip together", setOf(amma.uid, ravi.uid), t0)!!
        val sharedR = rio.addRitual("Sunday call", setOf(amma.uid, ravi.uid), RitualRhythmChoice.Weekly(7), t0)!!
        val onlyRaviR = rio.addRitual("Ravi's walk", setOf(ravi.uid), RitualRhythmChoice.Weekly(3), t0)!!
        rio.setRelationshipLabel(ravi.uid, "Brother", t0)
        val raviContext = rio.get(ravi.uid)!!
        people.deletePerson(ravi.id, t0)
        val active = people.people().map { it.uid }.toSet()
        val read = RioBoundary.forActivePeople(active, mapOf(ravi.uid to raviContext), rio.observeIntentions().first(), rio.observeRituals().first(), emptyList())
        assertEquals("the shared Intention is kept for Amma", listOf(sharedI), read.intentions.map { it.id })
        assertEquals(setOf(amma.uid), read.intentions.single().personUids)
        assertEquals("the shared Ritual is kept for Amma", listOf(sharedR), read.rituals.map { it.id })
        assertEquals(setOf(amma.uid), read.rituals.single().personUids)
        assertFalse(read.intentions.any { it.id == own } || read.rituals.any { it.id == onlyRaviR })
        assertTrue("a sealed person's own context is unreadable", read.context.isEmpty())
    }

    @Test fun b2_sealingNeverFreezesOrRemovesTheSurvivorsRecord_atTheRepository() = runBlocking {
        val amma = person("Amma"); val ravi = person("Ravi")
        val sharedI = rio.addIntention("A trip together", setOf(amma.uid, ravi.uid), t0)!!
        people.deletePerson(ravi.id, t0)
        rio.editIntention(sharedI, "A trip together, in spring", t0 + 1)
        rio.setArchived(sharedI, true, t0 + 2)
        val i = rio.observeIntentions().first().single { it.id == sharedI }
        assertEquals("A trip together, in spring", i.text); assertTrue(i.archived)
        PersonPurge(db, rio).run(t0 + PersonDeletion.PURGE_MS)
        assertEquals(setOf(amma.uid), rio.observeIntentions().first().single { it.id == sharedI }.personUids)
        assertEquals(0, db.people().referencesTo(ravi.id, ravi.uid))
    }

    // ------------------------------------------------------------------ C: removeContext is never a silent no-op

    @Test fun c1_removeContext_succeedsOnlyWhenSomethingWasRemoved_andSaysSo() = runBlocking {
        val amma = person("Amma"); val ravi = person("Ravi")
        rio.setRelationshipLabel(amma.uid, "Mom", t0); rio.setSeason(amma.uid, Season.CLOSE, t0)
        val shared = rio.addIntention("Plan the reunion", setOf(amma.uid, ravi.uid), t0)!!
        assertEquals(true, rio.removeContext(amma.uid))
        assertNull(rio.get(amma.uid))
        assertEquals("shared records lose only the link (A9)", setOf(ravi.uid), rio.observeIntentions().first().single { it.id == shared }.personUids)
    }

    @Test fun c2_removeContext_whenThereIsNothingToRemove_isNotReportedAsSuccess() = runBlocking {
        val amma = person("Amma")
        assertEquals(false, rio.removeContext(amma.uid))
        assertEquals(false, rio.removeContext(""))
    }

    @Test fun c3_removeContext_forASealedPerson_changesNothing_andSaysSo() = runBlocking {
        val amma = person("Amma")
        rio.setRelationshipLabel(amma.uid, "Mom", t0)
        rio.addIntention("Call on Sundays", setOf(amma.uid), t0)
        people.deletePerson(amma.id, t0)
        assertEquals(false, rio.removeContext(amma.uid))
        assertEquals("nothing was changed", "Mom", db.relationships().get(amma.uid)?.label)
        assertEquals(1, rawCount("SELECT COUNT(*) FROM intention_people"))
    }

    @Test fun c4_removeContext_thatFailsHalfWay_rollsBackEverything_andReportsFailure() = runBlocking {
        val amma = person("Amma")
        rio.setRelationshipLabel(amma.uid, "Mom", t0)
        val own = rio.addIntention("Call on Sundays", setOf(amma.uid), t0)!!
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER block_context_delete BEFORE DELETE ON relationship_context BEGIN SELECT RAISE(ABORT, 'disk'); END")
        assertEquals(false, rio.removeContext(amma.uid))
        assertEquals("Mom", rio.get(amma.uid)?.label)
        assertNotNull("the Intention is still there: nothing was changed", rio.observeIntentions().first().firstOrNull { it.id == own })
    }

    // ------------------------------------------------------------------ purge behaviour is unchanged

    @Test fun purge_stillRemovesEveryReference_andIsIdempotent() = runBlocking {
        val amma = person("Amma")
        val m = lio.log(MomentMeaning.CONNECTION, null); lio.linkPerson(m, amma.uid)
        rio.setRelationshipLabel(amma.uid, "Mom", t0); rio.addIntention("x", setOf(amma.uid), t0); rio.addRitual("y", setOf(amma.uid), RitualRhythmChoice.NowAndThen, t0)
        people.deletePerson(amma.id, t0)
        assertEquals(PersonPurge.Result(1, 0), PersonPurge(db, rio).run(t0 + PersonDeletion.PURGE_MS))
        assertEquals(0, db.people().referencesTo(amma.id, amma.uid))
        assertEquals(PersonPurge.Result(0, 0), PersonPurge(db, rio).run(t0 + PersonDeletion.PURGE_MS + 1))
    }
}
