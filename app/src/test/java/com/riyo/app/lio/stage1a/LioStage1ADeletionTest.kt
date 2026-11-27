package com.riyo.app.lio.stage1a

import com.riyo.app.data.local.PersonEntity
import com.riyo.app.data.repository.PeopleRepository
import com.riyo.app.domain.lio.Cadence
import com.riyo.app.domain.lio.ExperienceBook
import com.riyo.app.domain.lio.MomentMeaning
import com.riyo.app.service.EraseEverything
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

/**
 * Signed Lio Stage 1A R7, section 4 (deletion): the exclusions half of T09, and N05, N06 (Stage 1A part), N07 to N11, N12
 * (Stage 1A part) and N13. Every clean-up runs inside the deletion's own transaction (SH-1 (7), PC-Q4c).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LioStage1ADeletionTest {
    @get:Rule val tmp = TemporaryFolder()
    private val f by lazy { Stage1AFixture(tmp.root) }
    @After fun close() { runCatching { f.close() } }
    private val now = System.currentTimeMillis()
    private val k1 = "2026-11-01/2026-12-01"
    private val k2 = "2026-09-01/2026-12-01"

    /** A Moment with a star, two left-out marks and two memberships; returns its id, its uid and the two collection ids. */
    private suspend fun marked(meaning: MomentMeaning = MomentMeaning.JOY): Triple<Long, String, List<Long>> {
        val id = f.lio.log(meaning, now = now); val uid = f.uid(id)
        val a = f.centre.create("Firsts", now)!!; val b = f.centre.create("Quiet weekends", now)!!
        f.centre.star(uid, true); f.centre.leaveOut(k1, uid); f.centre.leaveOut(k2, uid)
        f.centre.add(a, listOf(uid)); f.centre.add(b, listOf(uid))
        return Triple(id, uid, listOf(a, b))
    }
    private suspend fun person(name: String) = f.db.people().insertPerson(PersonEntity(name = name, label = null, note = null, source = "USER", privacy = "NORMAL",
        createdAt = now, updatedAt = now)).let { f.db.people().person(it)!!.uid }

    /** T09, exclusions half. The snapshots half returns with preserved books (out of Stage 1A); no snapshot table exists here. */
    @Test fun forgetAllAndEraseEverythingDeleteSnapshotsAndExclusions() = runBlocking {
        marked()
        f.lio.forgetAll()
        assertEquals("Forget all removes every exclusion", 0, f.count("book_exclusion"))
        marked()
        assertTrue(EraseEverything(f.context, f.db, f.settings, relay = null, deleteDatabaseFiles = { emptyList() }).run().ok)
        assertEquals("Erase everything removes every exclusion", 0, f.count("book_exclusion"))
        val tables = f.db.openHelper.readableDatabase.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { c -> generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList() }
        assertTrue("no snapshot table exists in Stage 1A", tables.none { it.startsWith("experience_snapshot") })
    }

    @Test fun eraseLeavesNoRowInAnyStage1ATable_andResetsExperienceBookSettings() = runBlocking {
        marked()
        f.centre.setSchedule(true); f.centre.setCadence(Cadence.NINE_MONTHS); f.centre.setStartMonth(9); f.centre.chooseFallback("Asia/Kolkata")
        // The signed nine-month amendment R2: 9 months chosen, so a year is stored before Erase (the (C) year for the fixture's day).
        assertEquals("a year is stored before Erase", ExperienceBook.anchorYearFor(9, f.day), f.settings.current().ebNineMonthAnchorYear)
        assertTrue(EraseEverything(f.context, f.db, f.settings, relay = null, deleteDatabaseFiles = { emptyList() }).run().ok)
        Stage1AFixture.FOUR.forEach { assertEquals("$it after Erase", 0, f.count(it)) }
        val s = f.settings.current()
        assertEquals("defaults again", listOf<Any?>(false, "MONTHLY", null, null, null), listOf(s.ebScheduleEnabled, s.ebCadence, s.ebStartMonth, s.ebFallbackTz, s.ebNineMonthAnchorYear))
    }

    /** N06, Stage 1A part (the books and entries part returns with preserved books). */
    @Test fun forgetAllRemovesCollectionsMembershipsStarsExclusionsBooksEntries_keepsExperienceBookSettings() = runBlocking {
        marked(); f.centre.create("Empty one", now)
        f.centre.setSchedule(true); f.centre.setCadence(Cadence.THREE_MONTHS); f.centre.setStartMonth(9); f.centre.chooseFallback("Asia/Kolkata")
        assertNull("3 months: no year before", f.settings.current().ebNineMonthAnchorYear)
        f.lio.forgetAll()
        Stage1AFixture.FOUR.forEach { assertEquals("$it after Forget all", 0, f.count(it)) }
        val s = f.settings.current()
        assertEquals("DEL-Q2: the settings are kept", listOf<Any?>(true, "THREE_MONTHS", 9, "Asia/Kolkata"), listOf(s.ebScheduleEnabled, s.ebCadence, s.ebStartMonth, s.ebFallbackTz))
        assertNull("3 months: no year after", s.ebNineMonthAnchorYear)
        // The signed nine-month amendment R2: on 9 months the year (the (C) year for the fixture's day) is kept by Forget all too.
        marked(); f.centre.setCadence(Cadence.NINE_MONTHS)
        val year = ExperienceBook.anchorYearFor(9, f.day)
        assertEquals(year, f.settings.current().ebNineMonthAnchorYear)
        f.lio.forgetAll()
        Stage1AFixture.FOUR.forEach { assertEquals("$it after the second Forget all", 0, f.count(it)) }
        val n = f.settings.current()
        assertEquals("Forget all keeps the five", listOf<Any?>(true, "NINE_MONTHS", 9, "Asia/Kolkata", year),
            listOf(n.ebScheduleEnabled, n.ebCadence, n.ebStartMonth, n.ebFallbackTz, n.ebNineMonthAnchorYear))
    }

    @Test fun forgetOneMomentRemovesItsStarExclusionsAndMemberships_inOneTransaction() = runBlocking {
        val (id, uid, cols) = marked()
        val (other, otherUid, _) = marked(MomentMeaning.PEACE)
        f.lio.forget(id)
        listOf("memory_star", "book_exclusion", "collection_member").forEach { t -> assertTrue("$t: nothing of the forgotten Moment", f.rows(t).none { uid in it }) }
        assertTrue("the other Moment keeps its marks", f.rows("memory_star").any { otherUid in it } && f.rows("book_exclusion").count { otherUid in it } == 2)
        assertEquals("collections themselves stay", 4, f.count("collection"))
        assertTrue(cols.all { f.db.lioCentre().collection(it) != null })
        // One transaction: when the delete of the Moment fails, none of its marks is gone.
        f.db.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_once BEFORE DELETE ON lio_memories BEGIN SELECT RAISE(ABORT, 'synthetic failure'); END")
        val before = Stage1AFixture.FOUR.associateWith { f.rows(it) }
        assertTrue(runCatching { f.lio.forget(other) }.isFailure)
        Stage1AFixture.FOUR.forEach { assertEquals("$it rolled back with the failed Forget", before[it], f.rows(it)) }
        f.db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_once")
    }

    @Test fun undoForgetRestoresStarExclusionsAndMemberships_notADeletedCollection() = runBlocking {
        val (id, uid, cols) = marked()
        val before = listOf("memory_star", "book_exclusion").associateWith { f.rows(it) }
        val gone = f.lio.forget(id)!!
        f.centre.delete(cols[1])   // deleted while the Moment was forgotten
        f.lio.restore(gone)
        listOf("memory_star", "book_exclusion").forEach { assertEquals("$it restored", before[it], f.rows(it)) }
        assertEquals("only the collection that still exists gets it back", listOf("${cols[0]}|$uid"), f.rows("collection_member"))
        assertNull("a deleted collection is not recreated", f.db.lioCentre().collection(cols[1]))
        assertEquals(1, f.count("collection"))
    }

    @Test fun undoForgetLeavesEveryStage1AReferencePointingAtTheRestoredMoment() = runBlocking {
        val (id, uid, _) = marked()
        val rowsBefore = f.count("lio_memories")
        val gone = f.lio.forget(id)!!
        assertEquals(uid, gone.uid)
        val back = f.lio.restore(gone)
        assertEquals("the same Moment comes back: the same id", id, back)
        assertEquals("and the same uid", uid, f.uid(id))
        assertEquals("one record restored, no other", rowsBefore, f.count("lio_memories"))
        val uids = f.lio.memories().map { it.uid }.toSet()
        listOf("memory_star", "book_exclusion", "collection_member").forEach { t ->
            val col = if (t == "collection_member") 1 else if (t == "book_exclusion") 1 else 0
            val refs = f.db.openHelper.readableDatabase.query("SELECT * FROM `$t`").use { c -> generateSequence { if (c.moveToNext()) c.getString(col) else null }.toList() }
            assertTrue("$t: every reference finds a stored Moment", refs.isNotEmpty() && refs.all { it in uids })
        }
        // No id is given to another record: a Moment made after the Undo gets a new id and a new uid.
        val next = f.lio.log(MomentMeaning.PEACE, now = now)
        assertTrue(next > id); assertFalse(f.uid(next) == uid)
        assertTrue(f.centre.observeStars().first() == setOf(uid))
    }

    @Test fun alsoDeleteMomentsOnlyTheyWerePartOf_cleansStage1AReferencesLikeForget() = runBlocking {
        val amma = person("Amma"); val ravi = person("Ravi")
        val (only, onlyUid, _) = marked()
        val (shared, sharedUid, _) = marked(MomentMeaning.PEACE)
        f.lio.linkPerson(only, amma); f.lio.linkPerson(shared, amma); f.lio.linkPerson(shared, ravi)
        assertEquals(1, f.lio.forgetMomentsOnlyWith(amma))
        listOf("memory_star", "book_exclusion", "collection_member").forEach { t ->
            assertTrue("$t: the forgotten Moment's marks are gone", f.rows(t).none { onlyUid in it })
            assertTrue("$t: the shared Moment keeps its marks", f.rows(t).any { sharedUid in it })
        }
        assertEquals("collections stay", 4, f.count("collection"))
    }

    @Test fun personPurgeAndClearPeopleTouchNoStage1ARecord() = runBlocking {
        val amma = person("Amma")
        val (id, _, _) = marked(); f.lio.linkPerson(id, amma)
        val before = Stage1AFixture.FOUR.associateWith { f.rows(it) }
        val people = PeopleRepository(f.db, f.settings, object : com.riyo.app.data.repository.ContactDates {
            override fun permitted() = false
            override fun events() = emptyList<com.riyo.app.domain.people.ContactEvent>()
        })
        val pid = f.db.people().people().single { it.uid == amma }.id
        people.deletePerson(pid, now)
        com.riyo.app.data.repository.PersonPurge(f.db, com.riyo.app.data.repository.RelationshipRepository(f.db)).run(now + 8 * 86_400_000L)
        Stage1AFixture.FOUR.forEach { assertEquals("$it untouched by the purge", before[it], f.rows(it)) }
        people.clearAll()
        Stage1AFixture.FOUR.forEach { assertEquals("$it untouched by Clear people and moments", before[it], f.rows(it)) }
    }

    /** N12, Stage 1A part (the preserved-book part returns with preserved books). */
    @Test fun deletingACollectionKeepsEveryMomentAndEveryPreservedBook() = runBlocking {
        val (_, uid, cols) = marked()
        val moments = f.rows("lio_memories")
        f.centre.delete(cols[0])
        assertEquals("every Moment stays", moments, f.rows("lio_memories"))
        assertNull(f.db.lioCentre().collection(cols[0]))
        assertEquals("its memberships go; the other collection's stays", listOf("${cols[1]}|$uid"), f.rows("collection_member"))
        assertEquals("the star and the marks stay", 1, f.count("memory_star")); assertEquals(2, f.count("book_exclusion"))
    }

    @Test fun removingOneMembershipTouchesNoOther() = runBlocking {
        val (_, uid, cols) = marked()
        val (_, other, _) = marked(MomentMeaning.PEACE)
        f.centre.add(cols[0], listOf(other))
        f.centre.remove(cols[0], uid)
        assertEquals(listOf("${cols[0]}|$other", "${cols[1]}|$uid").sorted(), f.rows("collection_member").filter { it.startsWith("${cols[0]}|") || it.startsWith("${cols[1]}|") })
        assertEquals("the Moment, its star and its marks stay", 2, f.count("lio_memories"))
    }
}
