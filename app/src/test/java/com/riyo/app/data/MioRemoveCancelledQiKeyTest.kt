package com.riyo.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.IdHash
import com.riyo.app.data.local.MioRecurringDismissedEntity
import com.riyo.app.data.local.MioRecurringEntity
import com.riyo.app.data.local.MioRecurringPaymentEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.repository.MioRecurringRepository
import com.riyo.app.domain.mio.recurring.RecurringConfig
import com.riyo.app.domain.mio.recurring.RecurringTestKit
import com.riyo.app.domain.mio.recurring.merchantKeyOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Mio MB-1 re-check L-1 (RECHECK_MIO_MB1_2026-11-27.md; owner's MB-1 rebase line, 27 Nov 2026), signed M5 R6 RK-3: "New answers
 * are stored under the Q-I key only." "Remove" after "Yes, I cancelled it" stores its "Not a subscription" code as
 * `mio-dismiss-qi:` + the Q-I key of the record's name, worked out exactly as the re-key works it out, even while a failed re-key
 * waits and the record still holds its old key; after the re-key succeeds, that answer still matches. Synthetic shop names only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MioRemoveCancelledQiKeyTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db by lazy { Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build() }
    private val cfg = RecurringConfig.INITIAL
    /** One repository instance is one process (the container holds one). */
    private fun process() = MioRecurringRepository(db, cfg, RecurringTestKit.zone)
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)
    private val today = d(2026, 11, 23)

    @After fun close() { runCatching { db.close() } }

    private fun dump(table: String): List<List<String?>> = db.openHelper.readableDatabase.query("SELECT * FROM `$table` ORDER BY 1").use { c ->
        generateSequence { if (c.moveToNext()) (0 until c.columnCount).map { if (c.isNull(it)) null else c.getString(it) } else null }.toList()
    }
    private fun keyOf(id: String) = dump("mio_recurring").singleOrNull { it[0] == id }?.get(2)
    private fun storedCodes() = dump("mio_recurring_dismissed").map { it[0] }

    /** A record as an older build stored it: [oldKey] is the key that build gave the name. Three monthly payments on the 23rd. */
    private fun seed(id: String, name: String, oldKey: String) = runBlocking {
        val dao = db.mioRecurring()
        dao.insertRecord(MioRecurringEntity(id, name, oldKey, true, "UNKNOWN", null, null, "INR", 49_900L, "MONTHLY", "INFERRED", "ACTIVE",
            "2026-10-23", null, "CONFIRMED", "USER_CONFIRMED", "2026-08-23", "2026-10-23"))
        listOf("2026-08-23", "2026-09-23", "2026-10-23").forEachIndexed { i, day ->
            dao.insertPayment(MioRecurringPaymentEntity("$id-p$i", id, day, 49_900L, "CYCLE", i == 1, null, "OBSERVED"))
        }
    }

    /** Every re-key update of a record fails: the re-key's one transaction rolls back and the failure is contained (RK-2). */
    private fun failTheReKey() = db.openHelper.writableDatabase.execSQL(
        "CREATE TRIGGER no_rekey BEFORE UPDATE ON mio_recurring BEGIN SELECT RAISE(ABORT, 'storage failure'); END")
    private fun healTheStorage() = db.openHelper.writableDatabase.execSQL("DROP TRIGGER no_rekey")

    private fun series(name: String) = RecurringTestKit.series(name, d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23))
    private fun suggested(repo: MioRecurringRepository, name: String) = runBlocking { repo.suggestions(series(name), emptyList(), today).subscriptions.map { it.merchantKey } }

    @Test fun whileAFailedReKeyWaits_removeCancelledStoresTheQiKeyCode_andAfterTheReKeySucceedsTheAnswerStillMatches() = runBlocking {
        seed("r1", "Prime Shop", "primeshop")
        seed("r2", "Other Shop", "othershop")
        val qiKey = merchantKeyOf("Prime Shop")
        assertEquals("sanity: the Q-I key differs from the old key", "prime shop", qiKey)
        val qiCode = IdHash.of("mio-dismiss-qi:$qiKey")
        val oldKeyCode = IdHash.of("mio-dismiss-qi:primeshop")
        assertNotEquals("sanity: the two codes differ", qiCode, oldKeyCode)

        // The first process: the re-key fails, is contained, and waits for the next process start.
        failTheReKey()
        val first = process()
        first.ensureQiKeysTried()
        assertEquals("the re-key is waiting: r1 still holds its old key", "primeshop", keyOf("r1"))
        assertEquals("othershop", keyOf("r2"))

        assertTrue(first.removeCancelled("r1", today))
        assertNull("the record is gone", keyOf("r1"))
        assertEquals("only the code of the Q-I key is stored, never the code of the old key", listOf(qiCode), storedCodes())
        assertTrue(oldKeyCode !in storedCodes())
        assertTrue("the old label over the old key is never stored either", IdHash.of("mio-dismiss:primeshop") !in storedCodes())
        assertEquals("the day of the answer", today.toString(), dump("mio_recurring_dismissed").single()[1])

        // The next process start: the re-key succeeds.
        healTheStorage()
        val next = process()
        next.ensureQiKeysTried()
        assertEquals("the re-key succeeded", "other shop", keyOf("r2"))
        assertEquals("the re-key never converts a code", listOf(qiCode), storedCodes())
        assertTrue("the answer still matches: the shop is not suggested again", suggested(next, "Prime Shop").isEmpty())
        assertTrue("under any spelling with the same Q-I key", suggested(next, "  PRIME   shop ").isEmpty())
        // Control: a shop with no answer is suggested by the same look-up.
        assertEquals(listOf("third shop"), suggested(next, "Third Shop"))
    }

    /** Negative control: the code the unfixed line stored (the new label over the old key) is lost once the re-key succeeds. */
    @Test fun negativeControl_aNewLabelCodeOverTheOldKeyNoLongerMatchesAfterTheReKey() = runBlocking {
        seed("r2", "Other Shop", "othershop")
        db.mioRecurring().putDismissal(MioRecurringDismissedEntity(IdHash.of("mio-dismiss-qi:primeshop"), today.toString()))
        val repo = process()
        repo.ensureQiKeysTried()
        assertEquals("other shop", keyOf("r2"))
        assertEquals("the answer is lost: the shop is suggested again", listOf("prime shop"), suggested(repo, "Prime Shop"))
        // And the fixed code does match, in the same state.
        db.mioRecurring().putDismissal(MioRecurringDismissedEntity(IdHash.of("mio-dismiss-qi:prime shop"), today.toString()))
        assertTrue(suggested(repo, "Prime Shop").isEmpty())
    }

    /** The same derivation as the re-key: a name with no Q-I key keeps its old key in the re-key, so its code uses the old key. */
    @Test fun aNameWithNoQiKeyStoresTheCodeOfTheKeyItKeeps() = runBlocking {
        seed("r1", "X", "xold")
        assertNull("sanity: one character gives no Q-I key", merchantKeyOf("X"))
        failTheReKey()
        val first = process()
        first.ensureQiKeysTried()
        assertTrue(first.removeCancelled("r1", today))
        assertEquals(listOf(IdHash.of("mio-dismiss-qi:xold")), storedCodes())
        // Control: with a working re-key the record keeps the same key, so the same code is stored.
        healTheStorage()
        db.mioRecurring().deleteAllDismissals()
        seed("r3", "X", "xold")
        val next = process()
        next.ensureQiKeysTried()
        assertEquals("xold", keyOf("r3"))
        assertTrue(next.removeCancelled("r3", today))
        assertEquals(listOf(IdHash.of("mio-dismiss-qi:xold")), storedCodes())
    }
}
