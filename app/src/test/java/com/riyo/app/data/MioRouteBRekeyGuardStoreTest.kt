package com.riyo.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.MioRecurringEntity
import com.riyo.app.data.local.MioRecurringPaymentEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.repository.MioRecurringRepository
import com.riyo.app.domain.mio.recurring.AutopayStatus
import com.riyo.app.domain.mio.recurring.AutopaySuggestion
import com.riyo.app.domain.mio.recurring.OwnerAnswer
import com.riyo.app.domain.mio.recurring.RecurringConfig
import com.riyo.app.domain.mio.recurring.RecurringInterval
import com.riyo.app.domain.mio.recurring.RecurringTestKit
import com.riyo.app.domain.mio.recurring.SubscriptionSuggestion
import com.riyo.app.domain.mio.recurring.merchantKeyOf
import com.riyo.app.evidence.Confidence
import com.riyo.app.evidence.Provenance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.Collections

/**
 * Mio MB-2 T-08 (plan R5 section 3; E-1, the MB-1 re-check's L-3 rule): every owner write and the view path wait for the one-time
 * re-key, and the read-modify-write paths read inside their transaction. Records stored by an older build (old keys) are written
 * straight through the DAO, as in MioQiRekeyStoreTest. A fresh repository is a fresh process. Synthetic names only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MioRouteBRekeyGuardStoreTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db by lazy { Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build() }
    private val zone = RecurringTestKit.zone
    private val cfg = RecurringConfig.INITIAL
    private fun process() = MioRecurringRepository(db, cfg, zone)
    private val today = LocalDate.of(2026, 11, 23)

    @After fun close() { runCatching { db.close() } }

    private fun keyOf(id: String): String? = db.openHelper.readableDatabase.query("SELECT merchantKey FROM mio_recurring WHERE id = ?", arrayOf<Any>(id)).use { c -> if (c.moveToFirst()) c.getString(0) else null }
    private fun paymentDays(id: String): List<String> = db.openHelper.readableDatabase.query("SELECT payDay FROM mio_recurring_payments WHERE recordId = ? ORDER BY payDay", arrayOf<Any>(id)).use { c ->
        generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList()
    }

    /** A record as an older build stored it, with [oldKey]; three monthly payments on the 23rd. */
    private fun seed(id: String, name: String, oldKey: String) = runBlocking {
        val dao = db.mioRecurring()
        dao.insertRecord(MioRecurringEntity(id, name, oldKey, true, "UNKNOWN", null, null, "INR", 49_900L, "MONTHLY", "INFERRED", "ACTIVE",
            "2026-10-23", null, "CONFIRMED", "USER_CONFIRMED", "2026-08-23", "2026-10-23"))
        listOf("2026-08-23", "2026-09-23", "2026-10-23").forEachIndexed { i, day ->
            dao.insertPayment(MioRecurringPaymentEntity("$id-p$i", id, day, 49_900L, "CYCLE", false, null, "OBSERVED"))
        }
    }

    private fun seedOld() { seed("r1", "Streamflix Pvt Ltd", "streamflix"); seed("r2", "Prime Shop", "primeshop") }
    private fun assertRekeyed(vararg ids: String) = ids.forEach { id ->
        val name = db.openHelper.readableDatabase.query("SELECT displayName FROM mio_recurring WHERE id = ?", arrayOf<Any>(id)).use { it.moveToFirst(); it.getString(0) }
        assertEquals("$id: re-keyed before the write, and the write did not put the old key back", merchantKeyOf(name), keyOf(id))
    }

    private val suggestion get() = SubscriptionSuggestion("musicbox", "Musicbox", RecurringInterval.MONTHLY,
        listOf(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 9, 1), LocalDate.of(2026, 10, 1)), listOf(19_900L, 19_900L, 19_900L), Provenance.INFERRED, Confidence.MEDIUM)

    private suspend fun write(name: String, r: MioRecurringRepository) {
        when (name) {
            "confirmSuggestion" -> r.confirmSuggestion(suggestion, null, today)
            "confirmAutopay" -> r.confirmAutopay(AutopaySuggestion("insurer", "Insurer", today), 49_900L, AutopayStatus.ACTIVE, today)
            "createByHand" -> r.createByHand("Gym", 49_900L, RecurringInterval.MONTHLY, true, AutopayStatus.UNKNOWN, today)
            "addPaymentByHand" -> r.addPaymentByHand("r2", LocalDate.of(2026, 11, 20), 49_900L, today)
            "applyOwnerAnswer" -> r.applyOwnerAnswer("r2", OwnerAnswer.NOT_SURE, today)
            "markQuestionShown" -> r.markQuestionShown("r2", LocalDate.of(2026, 11, 23), today)
            "setAutopayStatus" -> r.setAutopayStatus("r2", AutopayStatus.ACTIVE, today)
            "edit" -> r.edit("r2", null, 50_000L, today)
            "confirmInterval" -> r.confirmInterval("r2", RecurringInterval.MONTHLY, today)
            else -> error("unknown write $name")
        }
    }

    private fun clear() = db.openHelper.writableDatabase.let { it.execSQL("DELETE FROM mio_recurring_payments"); it.execSQL("DELETE FROM mio_recurring") }

    @Test fun eachOfTheNineNonRemovingWrites_reKeysFirst_andNeverWritesTheOldKeyBack() {
        val writes = listOf("confirmSuggestion", "confirmAutopay", "createByHand", "addPaymentByHand", "applyOwnerAnswer", "markQuestionShown",
            "setAutopayStatus", "edit", "confirmInterval")
        writes.forEach { name ->
            clear(); seedOld()
            assertNotEquals("$name: sanity, the stored key is the old one", merchantKeyOf("Prime Shop"), keyOf("r2"))
            runBlocking { write(name, process()) }
            assertRekeyed("r1", "r2")
        }
    }

    @Test fun removeRecord_reKeysTheOtherRecordFirst() = runBlocking {
        seedOld()
        assertTrue(process().removeRecord("r1"))
        assertEquals(null, keyOf("r1"))
        assertRekeyed("r2")
    }

    @Test fun removeAll_theTryCompletesBeforeTheTransactionStarts() = runBlocking {
        seedOld()
        val log = Collections.synchronizedList(mutableListOf<String>())
        val repo = process().apply { testHooks = MioRecurringRepository.TestHooks(tried = { log += "tried" }, writeStarted = { log += "start:$it" }) }
        repo.removeAll()
        assertEquals(listOf("tried", "start:removeAll"), log)
        // Negative control: a non-comparing read does not run the try.
        val log2 = Collections.synchronizedList(mutableListOf<String>())
        val fresh = process().apply { testHooks = MioRecurringRepository.TestHooks(tried = { log2 += "tried" }) }
        fresh.records()
        assertTrue(log2.isEmpty())
    }

    @Test fun aPaymentAttachedByTheHookDuringAnEdit_isStillThereAfterwards() = runBlocking {
        seedOld()
        val repo = process()
        repo.ensureQiKeysTried()
        var attach: Deferred<Boolean>? = null
        val ev = RecurringTestKit.event("e-nov", today, "Prime Shop")
        repo.testHooks = MioRecurringRepository.TestHooks(afterRead = { path ->
            // The ingestion hook arrives between the edit's read and its save (in another coroutine, as the app's hook does).
            if (path == "edit" && attach == null) attach = CoroutineScope(Dispatchers.IO).async { repo.attachObserved(ev, today) }
        })
        repo.edit("r2", null, 50_000L, today)
        assertNotNull(attach)
        assertTrue("the hook's payment was attached", attach!!.await())
        assertTrue("and the edit's save did not drop it", paymentDays("r2").contains("2026-11-23"))
    }

    @Test fun theViewPath_emitsOnlyAfterTheTry() = runBlocking {
        seedOld()
        val log = Collections.synchronizedList(mutableListOf<String>())
        val repo = process().apply { testHooks = MioRecurringRepository.TestHooks(tried = { log += "tried" }) }
        val first = repo.observeAfterRekey().first()
        log += "emitted"
        assertEquals(listOf("tried", "emitted"), log)
        assertEquals(setOf("streamflix pvt ltd", "prime shop"), first.map { it.merchantKey }.toSet())
    }
}
