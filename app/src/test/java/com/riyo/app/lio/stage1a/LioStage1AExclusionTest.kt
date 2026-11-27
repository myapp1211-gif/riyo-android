package com.riyo.app.lio.stage1a

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.lio.ExperienceBook
import com.riyo.app.domain.lio.LabelKind
import com.riyo.app.domain.lio.MomentMeaning
import com.riyo.app.ui.LioViewModel
import kotlinx.coroutines.flow.first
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

/**
 * Signed Lio Stage 1A R7: leaving an entry out of a book (the exclusion guarantee, EB-Q7e, K-2, C-10). T01, T02, T04, T05,
 * the exclusion half of T06 (its snapshot half returns with preserved books, which are out of Stage 1A), and N31.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LioStage1AExclusionTest {
    @get:Rule val tmp = TemporaryFolder()
    private val f by lazy { Stage1AFixture(tmp.root) }
    @After fun close() { runCatching { f.close() } }
    private val now = System.currentTimeMillis()
    private val key = ExperienceBook.periodOf(LocalDate.now(), com.riyo.app.domain.lio.Cadence.MONTHLY, null, null).bookKey

    private suspend fun aMomentWithLabelAndPerson(): Long {
        val id = f.lio.log(MomentMeaning.JOY, "Synthetic words", now = now)
        f.lio.setTitle(id, "Synthetic title")
        f.lio.setLabel(id, LabelKind.PLACE, "Home", now)
        f.db.people().insertPerson(com.riyo.app.data.local.PersonEntity(name = "Amma", label = null, note = null, source = "USER", privacy = "NORMAL", createdAt = now, updatedAt = now))
        f.lio.linkPerson(id, f.db.people().people().single().uid)
        return id
    }

    @Test fun leavingOutAnEntryChangesNoLioMemoriesRowLabelOrPersonLink() = runBlocking {
        val id = aMomentWithLabelAndPerson()
        val live = Stage1AFixture.LIVE.associateWith { f.rows(it) }
        assertTrue(f.centre.leaveOut(key, f.uid(id)))
        Stage1AFixture.LIVE.forEach { assertEquals("$it byte-identical", live[it], f.rows(it)) }
        assertEquals("one book_exclusion row, nothing else", listOf("$key|${f.uid(id)}"), f.rows("book_exclusion"))
        listOf("memory_star", "collection", "collection_member").forEach { assertEquals(0, f.count(it)) }
    }

    @Test fun adHocCustomRangeExclusionPersistsNothing() {
        val app = ApplicationProvider.getApplicationContext<RiyoApplication>()
        try {
            val c = app.container
            val id = runBlocking { c.settings.setOnboardingDone(true); c.lio.log(MomentMeaning.JOY, now = now) }
            val vm = LioViewModel(c)
            // The screen's one write on opening is the fallback zone, captured once (EB-Q6e); let it land before counting keys.
            val until = System.currentTimeMillis() + 10_000
            while (runBlocking { c.settings.current() }.ebFallbackTz == null && System.currentTimeMillis() < until) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(20) }
            assertTrue("the fallback zone was captured", runBlocking { c.settings.current() }.ebFallbackTz != null)
            shadowOf(Looper.getMainLooper()).idle()
            val m = runBlocking { c.lio.observeMemories().first() }.single { it.id == id }
            fun tableRows() = Stage1AFixture.FOUR.associateWith { t -> c.database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM `$t`").use { it.moveToFirst(); it.getInt(0) } }
            val rowsBefore = tableRows(); val keysBefore = runBlocking { c.settings.keyCount() }
            val stored = runBlocking { c.settings.current() }
            val range = ExperienceBook.chosen(LocalDate.now().minusDays(3), LocalDate.now())
            vm.chooseDates(range)
            vm.leaveOut(null, m)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("left out for this visit", setOf(m.uid), vm.adHoc.value.leftOut)
            assertEquals(range, vm.adHoc.value.range)
            assertEquals("no row in any Stage 1A table", rowsBefore, tableRows())
            assertEquals("no settings key", keysBefore, runBlocking { c.settings.keyCount() })
            val after = runBlocking { c.settings.current() }
            assertEquals("the stored period is untouched", stored.ebCadence, after.ebCadence); assertEquals(stored.ebStartMonth, after.ebStartMonth)
            assertEquals("the 9-month anchor year is untouched", stored.ebNineMonthAnchorYear, after.ebNineMonthAnchorYear)
            vm.bringBack(null, m.uid); assertTrue(vm.adHoc.value.leftOut.isEmpty())
            vm.leaveOut(null, m)
            // The view model is made again (Lio opened anew): the range and the mark are gone; nothing was ever written.
            val again = LioViewModel(c)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(null, again.adHoc.value.range); assertTrue(again.adHoc.value.leftOut.isEmpty())
            assertEquals(rowsBefore, tableRows())
        } finally {
            runCatching { app.container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
        }
    }

    @Test fun leaveOutControlInvokesNoForgetOrDeletePath() = runBlocking {
        // Behaviour: leaving out keeps the Moment.
        val id = aMomentWithLabelAndPerson()
        f.centre.leaveOut(key, f.uid(id))
        assertEquals(1, f.count("lio_memories")); assertEquals(1, f.count("moment_labels")); assertEquals(1, f.count("moment_people"))
        // Scan: the leave-out path, from the Moment sheet's control to the store, names no forget or delete path.
        val main = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }
        fun body(file: String, start: String): String {
            val t = main.resolve(file).readText(); val i = t.indexOf(start)
            assertTrue("$file: $start", i >= 0)
            val lines = t.substring(i).lines()
            // The function only: its first line, then every line up to the next declaration, comment or blank line.
            val stop = Regex("""^\s*(suspend fun |fun |/\*\*|//|$)""")
            return (listOf(lines.first()) + lines.drop(1).takeWhile { !stop.containsMatchIn(it) }).joinToString("\n")
        }
        val paths = listOf(body("data/repository/LioCentreRepository.kt", "suspend fun leaveOut("), body("ui/LioViewModel.kt", "fun leaveOut("),
            body("domain/lio/ExperienceBook.kt", "fun leaveOut("))
        val banned = Regex("""forget|deleteMemory|deleteLinksOfMemory|deleteOfMoment|\.clear|DELETE""")
        paths.forEach { p -> assertFalse(p, banned.containsMatchIn(p)) }
        val sheet = main.resolve("ui/lio/LioScreen.kt").readText().lines().single { it.contains("LioCentreWords.LEAVE_OUT") }
        assertTrue(sheet, sheet.contains("vm.leaveOut(") && !banned.containsMatchIn(sheet))
    }

    @Test fun removingAnExclusionBringsTheEntryBackWithoutRecreatingIt() = runBlocking {
        val id = aMomentWithLabelAndPerson()
        val uid = f.uid(id); val rowid = f.rowid(id); val live = Stage1AFixture.LIVE.associateWith { f.rows(it) }
        f.centre.leaveOut(key, uid)
        f.centre.bringBack(key, uid)
        assertEquals(0, f.count("book_exclusion"))
        assertEquals("same id, same uid, same rowid", Triple(id, uid, rowid), Triple(f.lio.memories().single().id, f.uid(id), f.rowid(id)))
        Stage1AFixture.LIVE.forEach { assertEquals("$it unchanged: nothing re-inserted", live[it], f.rows(it)) }
    }

    /**
     * T06, exclusion half. "AndNotItsSnapshotEntry" is deferred with preserved books (signed R7, OQ-1 and OQ-10 answers): no
     * snapshot table exists in Stage 1A, which this test also holds.
     */
    @Test fun forgetMomentRemovesItsExclusionRowAndNotItsSnapshotEntry() = runBlocking {
        val id = aMomentWithLabelAndPerson(); val other = f.lio.log(MomentMeaning.PEACE, now = now)
        f.centre.leaveOut(key, f.uid(id)); f.centre.leaveOut("2026-01-01/2026-02-01", f.uid(id)); f.centre.leaveOut(key, f.uid(other))
        f.lio.forget(id)
        assertEquals("only the other Moment's mark is left", listOf("$key|${f.uid(other)}"), f.rows("book_exclusion"))
        val tables = f.db.openHelper.readableDatabase.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { c -> generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList() }
        assertTrue("no snapshot table exists in Stage 1A", tables.none { it.startsWith("experience_snapshot") })
    }

    @Test fun undoForgetRestoresItsExclusion() = runBlocking {
        val id = aMomentWithLabelAndPerson(); val uid = f.uid(id)
        f.centre.leaveOut(key, uid); f.centre.leaveOut("2026-01-01/2026-02-01", uid)
        val before = f.rows("book_exclusion")
        val gone = f.lio.forget(id)!!
        assertEquals(0, f.count("book_exclusion"))
        f.lio.restore(gone)
        assertEquals("both marks back, on the same uid", before, f.rows("book_exclusion"))
        assertEquals(uid, f.uid(id))
    }

    @Test fun dormantExclusionsStayHiddenAndCanOnlyBeDeleted() = runBlocking {
        val id = f.lio.log(MomentMeaning.JOY, now = now); val uid = f.uid(id)
        val earlier = "2026-09-01/2026-10-01"
        f.centre.leaveOut(earlier, uid); f.centre.leaveOut(key, uid)
        val current = ExperienceBook.parseKey(key)!!
        val marks = f.centre.observeLeftOut().first()
        assertEquals("only the earlier book's mark is dormant", listOf(earlier to uid), ExperienceBook.dormant(marks, current))
        // Hidden: the book shown now leaves out only by its own key; the dormant mark changes nothing in it.
        assertEquals(setOf(uid), marks.filter { it.first == current.bookKey }.map { it.second }.toSet())
        // Delete only: the mark goes, the Moment stays; there is no other action on a dormant mark in the store.
        f.centre.bringBack(earlier, uid)
        assertEquals(listOf("$key|$uid"), f.rows("book_exclusion")); assertEquals(1, f.count("lio_memories"))
        assertFalse("a candidate is never left out", f.centre.leaveOut(earlier, "not-a-moment"))
    }
}
