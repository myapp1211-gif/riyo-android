package com.riyo.app.rio.circles

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.FailingOpenHelper
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.ContactDates
import com.riyo.app.data.repository.LioRepository
import com.riyo.app.data.repository.PeopleRepository
import com.riyo.app.data.repository.PersonPurge
import com.riyo.app.data.repository.RelationshipRepository
import com.riyo.app.domain.people.ContactEvent
import com.riyo.app.domain.people.LifeMoment
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.MomentParser
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.people.PersonDeletion
import com.riyo.app.domain.rio.RioCircle
import com.riyo.app.domain.rio.RitualRhythmChoice
import com.riyo.app.domain.rio.Season
import com.riyo.app.ui.people.RioBoundary
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Signed RIO Amendment A (circles), the store and its rules (circles phase 0 R4, section 4, T-S1 to T-S12), with the owner's lines:
 * D2 Option 3 (L2498 item 3: memberships go at (6A) inside Rio's purge function and Core's final check counts them), C-Q2, C-Q3
 * (the late-write gap carried and stated, pinned here on purpose), C-Q6 (Clear people and moments keeps circles, empty) and C-Q7
 * (a hidden member is never touched by the picker). In-memory Room; made-up names only. No mocking library, no main seam: read
 * failures use the existing FailingOpenHelper, statement failures use test-made TEMP triggers (not part of the schema).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RioCirclesStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val failReads = AtomicBoolean(false)
    private val db by lazy {
        val framework = Class.forName("androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory").getDeclaredConstructor().newInstance() as SupportSQLiteOpenHelper.Factory
        Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries()
            .openHelperFactory(object : SupportSQLiteOpenHelper.Factory {
                override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper =
                    FailingOpenHelper(framework.create(configuration)) { if (failReads.get()) throw android.database.sqlite.SQLiteDiskIOException("disk I/O error (code 10)") }
            }).build()
    }
    private val settings by lazy { SettingsRepository(ApplicationProvider.getApplicationContext(), PreferenceDataStoreFactory.create { tmp.newFile("p.preferences_pb") }) }
    private val people by lazy { PeopleRepository(db, settings, object : ContactDates { override fun permitted() = false; override fun events() = emptyList<ContactEvent>() }) }
    private val rio by lazy { RelationshipRepository(db) }
    private val t0 = 1_800_000_000_000L

    @After fun close() { failReads.set(false); runCatching { db.close() } }

    private val w get() = db.openHelper.writableDatabase
    private fun count(sql: String) = w.query(sql).use { it.moveToFirst(); it.getInt(0) }
    private fun circleRows(): List<String> = w.query("SELECT uid, name, place, createdAt, updatedAt FROM rio_circles ORDER BY uid").use { c ->
        generateSequence { if (c.moveToNext()) (0 until 5).joinToString("|") { c.getString(it).toString() } else null }.toList()
    }
    private fun memberRows(): List<String> = w.query("SELECT circleUid, personUid FROM rio_circle_members ORDER BY circleUid, personUid").use { c ->
        generateSequence { if (c.moveToNext()) "${c.getString(0)}|${c.getString(1)}" else null }.toList()
    }
    private fun snapshot() = circleRows() to memberRows()

    private suspend fun add(name: String): Person {
        val id = people.addPerson(Person(name = name), t0)
        people.addMoment(LifeMoment(personId = id, kind = MomentKind.BIRTHDAY, month = 5, day = 12), t0)
        return people.people().single { it.id == id }
    }
    private suspend fun circles(): List<RioCircle> = rio.observeCircles().first()
    private suspend fun make(name: String): RioCircle {
        assertTrue(rio.makeCircle(name, t0))
        return circles().single { it.name == name }
    }

    /** Statement failures: TEMP triggers that raise on every write to both circle tables (FailingOpenHelper gates reads only). */
    private fun failWrites(on: Boolean) {
        listOf("rio_circles", "rio_circle_members").forEach { t ->
            listOf("INSERT", "UPDATE", "DELETE").forEach { op ->
                if (on) w.execSQL("CREATE TEMP TRIGGER IF NOT EXISTS fail_${t}_$op BEFORE $op ON $t BEGIN SELECT RAISE(ABORT, 'test: injected failure'); END")
                else w.execSQL("DROP TRIGGER IF EXISTS fail_${t}_$op")
            }
        }
    }

    // ------------------------------------------------------------------ T-S1

    @Test fun t_s1_makeRenameMove_oneRowEach_place1To6OnlyIfFree_constraintAndStorageFailuresReturnFalse_withNothingChanged() = runBlocking {
        val family = make("Family")
        assertEquals(1, count("SELECT COUNT(*) FROM rio_circles"))
        assertEquals("a new circle has no place", null, family.place)
        assertFalse("blank name: nothing made", rio.makeCircle("   ", t0))
        assertEquals(1, count("SELECT COUNT(*) FROM rio_circles"))
        assertTrue(rio.renameCircle(family.uid, " Relatives ", t0 + 5))
        val renamed = circles().single()
        assertEquals("Relatives", renamed.name); assertEquals(family.uid, renamed.uid); assertEquals(null, renamed.place)
        assertTrue(w.query("SELECT updatedAt, createdAt FROM rio_circles").use { it.moveToFirst(); it.getLong(0) == t0 + 5 && it.getLong(1) == t0 })
        assertFalse("blank rename", rio.renameCircle(family.uid, "  ", t0))
        assertTrue(rio.moveCircle(family.uid, 6, t0 + 6))
        assertEquals(6, circles().single().place)
        assertFalse("outside 1 to 6", rio.moveCircle(family.uid, 0, t0)); assertFalse(rio.moveCircle(family.uid, 7, t0))
        val friends = make("Friends")
        assertFalse("not free", rio.moveCircle(friends.uid, 6, t0))
        assertTrue(rio.moveCircle(friends.uid, 3, t0))
        val before = snapshot()
        // The race: a TEMP trigger takes place 3 after the free-place check read it as free and before the update writes it.
        val aunts = make("Aunts")
        val raceBefore = snapshot()
        w.execSQL("CREATE TEMP TRIGGER race BEFORE UPDATE OF place ON rio_circles WHEN NEW.place = 4 BEGIN " +
            "INSERT INTO rio_circles (uid, name, place, createdAt, updatedAt) VALUES ('race-test', 'Race', 4, 0, 0); END")
        assertFalse("the unique place index throws inside the write: false, not a crash", rio.moveCircle(aunts.uid, 4, t0))
        w.execSQL("DROP TRIGGER race")
        assertEquals("every row as it was, the trigger's row included", raceBefore, snapshot())
        assertTrue(rio.deleteCircle(aunts.uid)); assertEquals(before, snapshot())
        // A circle that no longer exists.
        assertFalse(rio.renameCircle("gone", "X", t0)); assertFalse(rio.moveCircle("gone", 1, t0)); assertFalse(rio.deleteCircle("gone"))
        // (i) A read failure: each write's rule check reads inside its transaction, so the write returns false with every row as before.
        val p = add("Bela")
        failReads.set(true)
        assertFalse(rio.renameCircle(family.uid, "Kin", t0)); assertFalse(rio.moveCircle(friends.uid, 2, t0)); assertFalse(rio.deleteCircle(family.uid))
        assertFalse(rio.addToCircle(family.uid, p.uid)); assertFalse(rio.removeFromCircle(family.uid, p.uid))
        failReads.set(false)
        assertEquals(before, snapshot())
        // (ii) A statement failure, make included.
        assertTrue(rio.addToCircle(friends.uid, p.uid))
        val held = snapshot()
        failWrites(true)
        assertFalse(rio.makeCircle("Neighbours", t0)); assertFalse(rio.renameCircle(family.uid, "Kin", t0)); assertFalse(rio.moveCircle(friends.uid, 2, t0))
        assertFalse(rio.deleteCircle(friends.uid)); assertFalse(rio.addToCircle(family.uid, p.uid)); assertFalse(rio.removeFromCircle(friends.uid, p.uid))
        failWrites(false)
        assertEquals("nothing changed", held, snapshot())
    }

    // ------------------------------------------------------------------ T-S2 [A 8]

    @Test fun t_s2_deletingACircle_removesItAndItsMembershipsOnly() = runBlocking {
        val a = add("Amma"); val b = add("Bina")
        rio.addRelationshipLabel(a.uid, "Mom", t0); rio.setSeason(a.uid, Season.CLOSE, t0)
        rio.addIntention("Sunday calls", setOf(a.uid), t0); rio.addRitual("Walk", setOf(b.uid), RitualRhythmChoice.Weekly(7), t0)
        val family = make("Family"); val other = make("Other")
        rio.addToCircle(family.uid, a.uid); rio.addToCircle(family.uid, b.uid); rio.addToCircle(other.uid, a.uid)
        val keep = listOf("people", "life_moments", "relationship_context", "relationship_intentions", "intention_people", "relationship_anchors", "anchor_people")
            .associateWith { count("SELECT COUNT(*) FROM $it") }
        assertTrue(rio.deleteCircle(family.uid))
        assertEquals(listOf("Other"), circles().map { it.name })
        assertEquals(listOf("${other.uid}|${a.uid}"), memberRows())
        keep.forEach { (t, n) -> assertEquals("$t untouched", n, count("SELECT COUNT(*) FROM $t")) }
    }

    // ------------------------------------------------------------------ T-S3 [A 3]

    @Test fun t_s3_addAndRemoveOnePerson_exactlyOneRowEach_addingTwiceIsOneRow() = runBlocking {
        val a = add("Amma"); val family = make("Family")
        assertTrue(rio.addToCircle(family.uid, a.uid)); assertEquals(1, memberRows().size)
        assertTrue("adding twice is the same one row", rio.addToCircle(family.uid, a.uid)); assertEquals(1, memberRows().size)
        assertTrue(rio.removeFromCircle(family.uid, a.uid)); assertTrue(memberRows().isEmpty())
        assertFalse("removing someone not in it changes nothing", rio.removeFromCircle(family.uid, a.uid))
        assertFalse("blank uids", rio.addToCircle(family.uid, "")); assertFalse(rio.addToCircle("", a.uid))
    }

    // ------------------------------------------------------------------ T-S4 (C-Q7)

    @Test fun t_s4_thePickersRule_aHiddenMembersRowIsNeverTouched_aSealedMembersRowIsUntouched() = runBlocking {
        val a = add("Amma"); val g = add("Gale"); val s = add("Sealed"); val c = add("Cato")
        val family = make("Family")
        listOf(a, g, s).forEach { rio.addToCircle(family.uid, it.uid) }
        people.setHidden(g.id, true, t0); people.deletePerson(s.id, t0)
        // The picker lists who is listed (active, not hidden) and ticks or unticks only them.
        val listed = people.people().filterNot { it.hidden }
        assertEquals(setOf("Amma", "Cato"), listed.map { it.name }.toSet())
        assertTrue(rio.addToCircle(family.uid, c.uid)); assertTrue(rio.removeFromCircle(family.uid, a.uid)); assertTrue(rio.addToCircle(family.uid, a.uid))
        assertTrue("the hidden member's row is still there", "${family.uid}|${g.uid}" in memberRows())
        assertTrue("the sealed member's row is untouched", "${family.uid}|${s.uid}" in memberRows())
    }

    // ------------------------------------------------------------------ T-S5 [A 6; Option 3]

    @Test fun t_s5_purge_deletesThePersonsMembershipsAtRiosStep_referencesToCountsThem_theCircleStays() = runBlocking {
        val a = add("Amma"); val b = add("Bina")
        val family = make("Family"); rio.moveCircle(family.uid, 2, t0)
        rio.addToCircle(family.uid, a.uid); rio.addToCircle(family.uid, b.uid)
        val circleBefore = circleRows()
        people.deletePerson(a.id, t0)
        assertTrue("Core's check counts the membership while it exists", db.people().referencesTo(a.id, a.uid) >= 1)
        val steps = mutableListOf<PersonPurge.Step>()
        assertEquals(PersonPurge.Result(1, 0), PersonPurge(db, rio, beforeStep = { step, _ -> steps += step }).run(t0 + PersonDeletion.PURGE_MS))
        assertEquals("PersonPurge untouched: the shipped steps", listOf(PersonPurge.Step.MOMENT_LINKS, PersonPurge.Step.RELATIONSHIP, PersonPurge.Step.PERSON_DATES,
            PersonPurge.Step.PERSON, PersonPurge.Step.VERIFY), steps)
        assertEquals(0, db.people().referencesTo(a.id, a.uid))
        assertEquals(listOf("${family.uid}|${b.uid}"), memberRows())
        assertEquals("the circle, its name and its place are unchanged", circleBefore, circleRows())
    }

    // ------------------------------------------------------------------ T-S6 [A 6, D2 (9)]

    @Test fun t_s6_aFailingPurgeRollsBack_everyMembershipKept() = runBlocking {
        listOf(PersonPurge.Step.PERSON_DATES, PersonPurge.Step.PERSON, PersonPurge.Step.VERIFY).forEach { failAt ->
            val a = add("A-$failAt"); val family = make("F-$failAt")
            rio.addToCircle(family.uid, a.uid)
            people.deletePerson(a.id, t0)
            val before = memberRows()
            val failing = PersonPurge(db, rio, beforeStep = { step, _ -> if (step == failAt) error("disk") })
            assertEquals(PersonPurge.Result(0, 1), failing.run(t0 + PersonDeletion.PURGE_MS))
            assertEquals("$failAt: every membership kept", before, memberRows())
            PersonPurge(db, rio).run(t0 + PersonDeletion.PURGE_MS)
        }
    }

    // ------------------------------------------------------------------ T-S7 (C-Q6)

    @Test fun t_s7_clearPeopleAndMoments_removesEveryMembership_sealedIncluded_everyCircleKeptWithNameAndPlace() = runBlocking {
        val a = add("Amma"); val b = add("Bina")
        val family = make("Family"); val friends = make("Friends"); rio.moveCircle(friends.uid, 6, t0)
        rio.addToCircle(family.uid, a.uid); rio.addToCircle(friends.uid, b.uid)
        people.deletePerson(b.id, t0)
        val kept = circleRows()
        people.clearAll()
        assertEquals(0, count("SELECT COUNT(*) FROM rio_circle_members"))
        assertEquals("circles kept, names and places unchanged", kept, circleRows())
    }

    // ------------------------------------------------------------------ T-S8 [A 9]

    @Test fun t_s8_eraseLeavesNoCircle_andLioForgetAllLeavesBoth() = runBlocking {
        val a = add("Amma"); val family = make("Family"); rio.addToCircle(family.uid, a.uid)
        val lio = LioRepository(db, settings, { emptyList() }, { _, _ -> emptyList() })
        lio.forgetAll()
        assertEquals("Lio's Forget all leaves Rio's circles", 1, count("SELECT COUNT(*) FROM rio_circles"))
        assertEquals(1, count("SELECT COUNT(*) FROM rio_circle_members"))
        db.clearAllTables()                     // what EraseEverything does to the database (service/EraseEverything.kt)
        assertEquals(0, count("SELECT COUNT(*) FROM rio_circles")); assertEquals(0, count("SELECT COUNT(*) FROM rio_circle_members"))
    }

    // ------------------------------------------------------------------ T-S9 [A 7, A (14), A (13)]

    @Test fun t_s9_removeRelationshipContext_andHideAndShowAgain_changeNoMembership() = runBlocking {
        val a = add("Amma"); rio.addRelationshipLabel(a.uid, "Mom", t0)
        val family = make("Family"); rio.addToCircle(family.uid, a.uid)
        val before = memberRows()
        assertTrue(rio.removeContext(a.uid))
        assertEquals("A (14): Remove relationship context keeps the memberships", before, memberRows())
        people.setHidden(a.id, true, t0); assertEquals(before, memberRows())
        people.setHidden(a.id, false, t0); assertEquals(before, memberRows())
    }

    // ------------------------------------------------------------------ T-S10 [A 6]

    @Test fun t_s10_aSealedPersonIsAbsentFromEveryCircleViewAtOnce_andReappearsNowhere() = runBlocking {
        val a = add("Amma"); val b = add("Bina")
        val family = make("Family"); rio.addToCircle(family.uid, a.uid); rio.addToCircle(family.uid, b.uid)
        suspend fun shown(): List<String> {
            // Exactly the Rio tab's read: the active people, then RioBoundary.forActivePeople, then the shown members.
            val list = people.observePeople().first()
            val read = RioBoundary.forActivePeople(list.mapTo(HashSet()) { it.uid }, emptyMap(), emptyList(), emptyList(), emptyList(), rio.observeCircles().first())
            return RioBoundary.shownMembers(read.circles.single(), list).map { it.name }
        }
        assertEquals(listOf("Amma", "Bina"), shown())
        people.deletePerson(a.id, t0)
        assertEquals("at once", listOf("Bina"), shown())
        assertTrue("the row is kept until the purge", "${family.uid}|${a.uid}" in memberRows())
        PersonPurge(db, rio).run(t0 + PersonDeletion.PURGE_MS)
        assertEquals(listOf("Bina"), shown())
    }

    // ------------------------------------------------------------------ T-S11 (C-Q3): the carried gap, pinned on purpose

    /**
     * PINS A KNOWN GAP ON PURPOSE (the owner's C-Q3 "Carry the gap, stated (as labels)"; Option 3 line L2498 item 3). Like every Rio
     * write except removeContext, a circle membership write does not check that the person is still ACTIVE: a write for a sealed
     * person reaches the row (the purge then removes it), and one for a purged uid makes a row that no circle view shows. When the
     * owner's own late-write line authorises the fix, that build changes this test to assert the opposite.
     */
    @Test fun t_s11_theCarriedLateWriteGap_isPinned() = runBlocking {
        val amma = add("Amma"); val family = make("Family")
        people.deletePerson(amma.id, t0)
        assertTrue("CARRIED GAP: a sealed person's membership write is not refused", rio.addToCircle(family.uid, amma.uid))
        assertTrue("${family.uid}|${amma.uid}" in memberRows())
        PersonPurge(db, rio).run(t0 + PersonDeletion.PURGE_MS)
        assertFalse("the purge removed it", "${family.uid}|${amma.uid}" in memberRows())
        assertTrue("CARRIED GAP: a purged uid's membership write makes a row", rio.addToCircle(family.uid, amma.uid))
        assertTrue("${family.uid}|${amma.uid}" in memberRows())
        val list = people.observePeople().first()
        val read = RioBoundary.forActivePeople(list.mapTo(HashSet()) { it.uid }, emptyMap(), emptyList(), emptyList(), emptyList(), rio.observeCircles().first())
        assertTrue("no circle view shows it", read.circles.single().memberUids.isEmpty())
        assertTrue(RioBoundary.shownMembers(read.circles.single(), list).isEmpty())
    }

    // ------------------------------------------------------------------ T-S12 [A 3, K-027; D-18]

    @Test fun t_s12_noMembershipIsEverGuessed() = runBlocking {
        val family = make("Family"); make("Mom")
        add("Family")
        people.remember(MomentParser.parse("Mom's birthday is November 14", LocalDate.of(2026, 10, 7)) as MomentParser.Parsed)
        val p = people.people().first { it.name == "Family" }
        rio.addRelationshipLabel(p.uid, "Family", t0)
        assertTrue("no membership from a name or a label", memberRows().isEmpty())
        assertNotEquals(family.uid, "")
    }
}
