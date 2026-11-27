package com.riyo.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.MioRecurringEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.repository.MioRecurringRepository
import com.riyo.app.data.repository.RecurringWrite
import com.riyo.app.domain.mio.recurring.AutopayStatus
import com.riyo.app.domain.mio.recurring.CapResult
import com.riyo.app.domain.mio.recurring.Dismissal
import com.riyo.app.domain.mio.recurring.RecurringCaps
import com.riyo.app.domain.mio.recurring.RecurringConfig
import com.riyo.app.domain.mio.recurring.RecurringInterval
import com.riyo.app.domain.mio.recurring.RecurringTestKit
import com.riyo.app.evidence.SourceKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

/**
 * Mio MB-1, W16: (a) the 200-code roll-off breaks a tie of days by the code itself (A22 R2-3(a)); (b) a record the owner made by hand
 * keeps "You added this" after an edit (A22-9, R2-10; the owner's MB-1 reading OQ-7 a); (c) the entry-source comment names HAND_ADDED.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class A22SmallFixesTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db by lazy { Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build() }
    private val cfg = RecurringConfig.INITIAL
    private val mio by lazy { MioRecurringRepository(db, cfg, RecurringTestKit.zone) }
    private val today = LocalDate.of(2026, 11, 23)

    @After fun close() { runCatching { db.close() } }

    // ---------------------------------------------------------------- (a) the tie-break

    private fun full(order: List<String>): List<Dismissal> {
        val tied = order.map { Dismissal(it, LocalDate.of(2026, 1, 1)) }
        val rest = (0 until cfg.maxDismissals - tied.size).map { Dismissal("h:z%03d".format(it), LocalDate.of(2026, 3, 1)) }
        return tied + rest
    }

    @Test fun twoCodesOfTheSameDayRollOffByTheirCode_whateverOrderTheyWereRead() {
        val a = (RecurringCaps.addDismissal(full(listOf("h:bbb", "h:aaa")), "h:new", today, cfg) as CapResult.Ok).value
        val b = (RecurringCaps.addDismissal(full(listOf("h:aaa", "h:bbb")), "h:new", today, cfg) as CapResult.Ok).value
        assertEquals(cfg.maxDismissals, a.size)
        assertFalse("the smaller code of the oldest day rolls off", a.any { it.keyHash == "h:aaa" })
        assertTrue(a.any { it.keyHash == "h:bbb" } && a.any { it.keyHash == "h:new" })
        assertEquals("deterministic", a.map { it.keyHash }.toSet(), b.map { it.keyHash }.toSet())
        // Negative control: a day-only sort (the code before MB-1) keeps the read order, so the two orders differ.
        val dayOnlyA = full(listOf("h:bbb", "h:aaa")).sortedBy { it.day }.first().keyHash
        val dayOnlyB = full(listOf("h:aaa", "h:bbb")).sortedBy { it.day }.first().keyHash
        assertTrue(dayOnlyA != dayOnlyB)
    }

    @Test fun theRollOffSourceUsesTheTieBreak() {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }.absoluteFile
        val src = File(root, "com/riyo/app/domain/mio/recurring/RecurringCaps.kt").readText()
        assertTrue(src.contains("rest.sortedWith(compareBy({ it.day }, { it.keyHash }))"))
        assertFalse(src.contains("rest.sortedBy { it.day }"))
    }

    // ---------------------------------------------------------------- (b) "You added this" kept on edit

    @Test fun aHandMadeRecordStillSaysYouAddedThisAfterAnEditAndAfterStatingItsInterval() = runBlocking {
        val r = (mio.createByHand("Gym Club", 120_000, RecurringInterval.UNKNOWN, true, AutopayStatus.UNKNOWN, today) as RecurringWrite.Ok).value
        assertTrue(r.youAddedThis)
        val edited = (mio.edit(r.id, "Gym Club Plus", 130_000, today) as RecurringWrite.Ok).value
        assertEquals(SourceKind.USER_CREATED, edited.sourceKind); assertTrue(edited.youAddedThis)
        assertTrue("as stored", mio.record(r.id)!!.youAddedThis)
        assertEquals("gym club plus", mio.record(r.id)!!.merchantKey)
        val stated = (mio.confirmInterval(r.id, RecurringInterval.MONTHLY, today) as RecurringWrite.Ok).value
        assertEquals(SourceKind.USER_CREATED, stated.sourceKind); assertTrue(stated.youAddedThis)
        assertTrue(mio.record(r.id)!!.youAddedThis)
    }

    @Test fun aKeptRecordStillBecomesUserCorrectedOnEditAndOnStatingItsInterval() = runBlocking {
        db.mioRecurring().insertRecord(MioRecurringEntity("k1", "Streamflix", "streamflix", true, "UNKNOWN", null, null, "INR", 49_900L, "MONTHLY", "INFERRED", "ACTIVE",
            "2026-10-23", null, "CONFIRMED", "USER_CONFIRMED", "2026-08-23", "2026-10-23"))
        val edited = (mio.edit("k1", null, 59_900, today) as RecurringWrite.Ok).value
        assertEquals(SourceKind.USER_CORRECTED, edited.sourceKind); assertFalse(edited.youAddedThis)
        db.openHelper.writableDatabase.execSQL("UPDATE mio_recurring SET sourceKind = 'USER_CONFIRMED' WHERE id = 'k1'")
        val stated = (mio.confirmInterval("k1", RecurringInterval.MONTHLY, today) as RecurringWrite.Ok).value
        assertEquals(SourceKind.USER_CORRECTED, stated.sourceKind); assertFalse(stated.youAddedThis)
    }

    // ---------------------------------------------------------------- (c) the comment

    @Test fun theEntrySourceCommentNamesTheEnumThatExists() {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }.absoluteFile
        val entities = File(root, "com/riyo/app/data/local/MioRecurringEntities.kt").readText()
        assertTrue(entities.contains("OBSERVED (Riyo saw it) or HAND_ADDED (the owner typed it"))
        assertFalse(entities.contains("USER_ADDED"))
        assertEquals(listOf("OBSERVED", "HAND_ADDED"), com.riyo.app.domain.mio.recurring.EntrySource.values().map { it.name })
    }
}
