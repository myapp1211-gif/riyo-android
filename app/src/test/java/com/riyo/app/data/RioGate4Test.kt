package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.RelationshipIntentionEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.ContactDates
import com.riyo.app.data.repository.LioRepository
import com.riyo.app.data.repository.PeopleRepository
import com.riyo.app.data.repository.PersonPurge
import com.riyo.app.data.repository.RelationshipRepository
import com.riyo.app.domain.lio.LioMemory
import com.riyo.app.domain.lio.MomentMeaning
import com.riyo.app.domain.people.ContactEvent
import com.riyo.app.domain.people.PersonDeletion
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.people.Relationship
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

/**
 * Gate 4 (docs/GATE4_MOMENT_PEOPLE_INTENTIONS.md): Moments linked to People by your choice only (Lio), Relationship
 * Intentions in your words (RIO), and Core deletion covering both. No person data reaches evidence, Tio or the Mirror.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RioGate4Test {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)
    @get:Rule val tmp = TemporaryFolder()

    private val db by lazy { Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build() }
    private val settings by lazy { SettingsRepository(ApplicationProvider.getApplicationContext(), PreferenceDataStoreFactory.create { tmp.newFile("p.preferences_pb") }) }
    private val people by lazy { PeopleRepository(db, settings, object : ContactDates { override fun permitted() = false; override fun events() = emptyList<ContactEvent>() }) }
    private val rio by lazy { RelationshipRepository(db) }
    private val lio by lazy { LioRepository(db, settings, { emptyList() }, { _, _ -> emptyList() }) }
    private val t0 = 1_800_000_000_000L

    @After fun close() { runCatching { db.close() } }

    private suspend fun person(name: String): Person =
        people.addPerson(Person(name = name, relationship = Relationship.OTHER), t0).let { id -> people.people().single { it.id == id } }

    private val main get() = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }

    @Test fun migration24to25_addsThreeEmptyTables_andIntentionsGetAnIdentity() {
        helper.createDatabase("g4", 24).close()
        helper.runMigrationsAndValidate("g4", 25, true, RiyoDatabase.MIGRATION_24_25).use { d ->
            listOf("moment_people", "relationship_intentions", "intention_people").forEach { t ->
                d.query("SELECT COUNT(*) FROM $t").use { c -> c.moveToFirst(); assertEquals(t, 0, c.getInt(0)) }
            }
            d.execSQL("INSERT INTO relationship_intentions (text, status, createdAt, editedAt) VALUES ('More Sunday calls', 'ACTIVE', 1, 1)")
            d.query("SELECT uid FROM relationship_intentions").use { c -> c.moveToFirst(); assertEquals(36, c.getString(0).length) }
        }
    }

    @Test fun aMomentIsLinkedOnlyByYou_andForgetAndUndoKeepTheLinks() = runBlocking {
        val amma = person("Amma")
        val m = lio.log(MomentMeaning.CONNECTION, "Dinner with Amma")
        assertTrue("nothing is linked by reading the words", lio.peopleOf(m).isEmpty())
        lio.linkPerson(m, amma.uid)
        assertEquals(listOf(amma.uid), lio.peopleOf(m))
        val people = lio.peopleOf(m)
        val gone = lio.forget(m)!!
        assertTrue(lio.observePeopleLinks().first().isEmpty())
        val id = lio.restore(gone); lio.relinkPeople(id, people)
        assertEquals(setOf(amma.uid), lio.observePeopleLinks().first()[id])
        lio.unlinkPerson(id, amma.uid)
        assertTrue(lio.peopleOf(id).isEmpty())
    }

    @Test fun alsoDeleteMomentsTakesOnlyTheirOwn_sharedMomentsStay_andWordsAreUntouched() = runBlocking {
        val amma = person("Amma"); val ravi = person("Ravi")
        val solo = lio.log(MomentMeaning.CONNECTION, "Tea with Amma"); lio.linkPerson(solo, amma.uid)
        val shared = lio.log(MomentMeaning.CONNECTION, "Dinner, all of us"); lio.linkPerson(shared, amma.uid); lio.linkPerson(shared, ravi.uid)
        assertEquals(1, lio.forgetMomentsOnlyWith(amma.uid))
        val left = lio.memories()
        assertEquals(listOf(shared), left.map { it.id })
        assertEquals("Dinner, all of us", left.single().notes)
    }

    @Test fun thePurgeRemovesLinksAndTheirOwnIntentions_sharedIntentionsLoseThem() = runBlocking {
        val amma = person("Amma"); val ravi = person("Ravi")
        val m = lio.log(MomentMeaning.CONNECTION, null); lio.linkPerson(m, amma.uid); lio.linkPerson(m, ravi.uid)
        val own = rio.addIntention("More Sunday calls", setOf(amma.uid), t0)!!
        val sharedI = rio.addIntention("A trip together", setOf(amma.uid, ravi.uid), t0)!!
        people.deletePerson(amma.id, t0)
        assertEquals(PersonPurge.Result(1, 0), PersonPurge(db, rio).run(t0 + PersonDeletion.PURGE_MS))
        assertEquals(0, db.people().referencesTo(amma.id, amma.uid))
        assertEquals("the shared Moment stays, with Ravi", listOf(ravi.uid), lio.peopleOf(m))
        val left = rio.observeIntentions().first()
        assertEquals(listOf(sharedI), left.map { it.id }); assertEquals(setOf(ravi.uid), left.single().personUids)
        assertFalse(left.any { it.id == own })
    }

    @Test fun removingRelationshipContextTakesTheirOwnIntentions_too() = runBlocking {
        val amma = person("Amma"); val ravi = person("Ravi")
        rio.addIntention("Call on Sundays", setOf(amma.uid), t0)
        val shared = rio.addIntention("Plan the reunion", setOf(amma.uid, ravi.uid), t0)!!
        rio.removeContext(amma.uid)
        val left = rio.observeIntentions().first()
        assertEquals(listOf(shared), left.map { it.id }); assertEquals(setOf(ravi.uid), left.single().personUids)
        assertEquals("the person stays", 2, people.people().size)
    }

    @Test fun intentionsAreYourWords_neverTasks() = runBlocking {
        val amma = person("Amma")
        assertNull("blank adds nothing", rio.addIntention("   ", setOf(amma.uid), t0))
        assertNull("always about someone", rio.addIntention("Something", emptySet(), t0))
        val id = rio.addIntention("x".repeat(900), setOf(amma.uid), t0)!!
        assertEquals(500, rio.observeIntentions().first().single().text.length)
        rio.unlinkIntention(id, amma.uid)
        assertEquals("the last person can't be unlinked", setOf(amma.uid), rio.observeIntentions().first().single().personUids)
        rio.setArchived(id, true, t0); assertTrue(rio.observeIntentions().first().single().archived)
        rio.deleteIntention(id); assertTrue(rio.observeIntentions().first().isEmpty())
        val fields = RelationshipIntentionEntity::class.java.declaredFields.map { it.name.lowercase() }
        listOf("progress", "done", "complete", "due", "deadline", "streak", "score", "count", "remind").forEach { w ->
            assertFalse("an Intention has no '$w'", fields.any { it.contains(w) })
        }
    }

    @Test fun peopleLinksNeverReachEvidenceTioOrTheMirror() {
        assertFalse("LioMemory (read by Tio) carries no people", LioMemory::class.java.declaredFields.any { it.name.contains("person", true) || it.name.contains("people", true) })
        val outside = main.resolve("evidence").walkTopDown() + main.resolve("domain/life").walkTopDown() + main.resolve("domain/mirror").walkTopDown() +
            main.resolve("ui/life").walkTopDown() + sequenceOf(main.resolve("ui/TrioViewModel.kt"), main.resolve("ui/MirrorViewModel.kt"))
        outside.filter { it.isFile && it.extension == "kt" }.forEach { f ->
            val t = f.readText()
            listOf("momentPeople", "moment_people", "PeopleLinks", "RelationshipIntention", "relationship_intentions", "observeIntentions").forEach { assertFalse("${f.name} reads $it", t.contains(it)) }
        }
    }
}
