package com.riyo.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.IdHash
import com.riyo.app.data.local.MioRecurringDismissedEntity
import com.riyo.app.data.local.MioRecurringEntity
import com.riyo.app.data.local.MioRecurringPaymentEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.repository.MioRecurringRepository
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.data.repository.QiRekeyCounts
import com.riyo.app.domain.mio.recurring.PaymentMatch
import com.riyo.app.domain.mio.recurring.PaymentToRecord
import com.riyo.app.domain.mio.recurring.RecurringConfig
import com.riyo.app.domain.mio.recurring.RecurringTestKit
import com.riyo.app.domain.mio.recurring.merchantKeyOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

/**
 * Mio MB-1 (signed M5 R6 RK-2, RK-3, RK-10 B, RK-11 a, RK-12 b; M5 section 9 tests 3, 4, 5 and 9): the one-time re-key of kept
 * records to the Q-I key, and the dual look-up of "Not a subscription" codes. Records stored by an older build (old keys) are
 * written straight through the DAO, as that build left them. Synthetic shop names only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MioQiRekeyStoreTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db by lazy { Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build() }
    private val zone = RecurringTestKit.zone
    private val cfg = RecurringConfig.INITIAL
    /** One repository instance is one process (the container holds one). */
    private fun process() = MioRecurringRepository(db, cfg, zone)
    private val notifications by lazy { NotificationRepository(db, settings = { RiyoSettings() }) }
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)
    private val today = d(2026, 11, 23)

    @After fun close() { runCatching { db.close() } }

    private fun dump(table: String): List<List<String?>> = db.openHelper.readableDatabase.query("SELECT * FROM `$table` ORDER BY 1").use { c ->
        generateSequence { if (c.moveToNext()) (0 until c.columnCount).map { if (c.isNull(it)) null else c.getString(it) } else null }.toList()
    }
    private fun count(table: String) = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM `$table`").use { it.moveToFirst(); it.getLong(0) }
    private fun tables() = listOf("mio_recurring", "mio_recurring_payments", "mio_recurring_dismissed")
    private fun snapshot() = tables().associateWith { dump(it) }
    private fun keyOf(id: String) = dump("mio_recurring").single { it[0] == id }[2]
    /** Every column of every record except merchantKey (column 2). */
    private fun recordsWithoutKey() = dump("mio_recurring").map { it.filterIndexed { i, _ -> i != 2 } }

    /** A record as an older build stored it: [oldKey] is the key that build gave the name. Three monthly payments on the 23rd. */
    private fun seed(id: String, name: String, oldKey: String, source: String = "USER_CONFIRMED", keyed: Boolean = true) = runBlocking {
        val dao = db.mioRecurring()
        dao.insertRecord(MioRecurringEntity(id, name, oldKey, true, "UNKNOWN", null, null, "INR", 49_900L, "MONTHLY", "INFERRED", "ACTIVE",
            "2026-10-23", null, "CONFIRMED", source, "2026-08-23", "2026-10-23"))
        listOf("2026-08-23", "2026-09-23", "2026-10-23").forEachIndexed { i, day ->
            dao.insertPayment(MioRecurringPaymentEntity("$id-p$i", id, day, 49_900L, "CYCLE", i == 1, if (keyed && i == 2) "k-$id" else null, "OBSERVED"))
        }
    }

    /** A code stored before this build: the old label over the old key. */
    private fun seedOldCode(oldKey: String, day: LocalDate) = runBlocking {
        db.mioRecurring().putDismissal(MioRecurringDismissedEntity(IdHash.of("mio-dismiss:$oldKey"), day.toString()))
    }

    private fun seedThree() {
        seed("r1", "Streamflix Pvt Ltd", "streamflix")
        seed("r2", "Prime Shop", "primeshop")
        seed("r3", "Gym Club", "gymclub", source = "USER_CREATED", keyed = false)
        seedOldCode("somewhere", d(2026, 10, 1))
    }

    // ------------------------------------------------------------------ the re-key (M5 section 9 test 3)

    @Test fun theReKeyGivesEveryRecordTheQiKeyOfItsOwnName_andChangesNothingElse() = runBlocking {
        seedThree()
        assertNotEquals("sanity: the stored keys are the old ones", merchantKeyOf("Prime Shop"), keyOf("r2"))
        val before = snapshot(); val restBefore = recordsWithoutKey()
        val counts = process().rekeyToQi()
        assertEquals(QiRekeyCounts(3, 3, 9, 9, 3), counts)
        assertEquals("streamflix pvt ltd", keyOf("r1")); assertEquals("prime shop", keyOf("r2")); assertEquals("gym club", keyOf("r3"))
        dump("mio_recurring").forEach { assertEquals(merchantKeyOf(it[1]), it[2]) }
        assertEquals("no other record column moved (days, status, answers, provenance, source kind)", restBefore, recordsWithoutKey())
        assertEquals("every payment entry is byte-identical (ids, days, amounts, roles, markers)", before["mio_recurring_payments"], dump("mio_recurring_payments"))
        assertEquals("the codes are never converted", before["mio_recurring_dismissed"], dump("mio_recurring_dismissed"))
        val stored = tables().flatMap { dump(it).flatten() }.filterNotNull()
        listOf("streamflix", "primeshop", "gymclub").forEach { old -> assertFalse("no old key is stored: $old", stored.any { it == old }) }
    }

    @Test fun theReKeyIsIdempotent() = runBlocking {
        seedThree()
        process().rekeyToQi()
        val after = snapshot()
        assertEquals(0, process().rekeyToQi().keysChanged)
        assertEquals(0, process().also { it.ensureQiKeysTried() }.rekeyToQi().keysChanged)
        assertEquals(after, snapshot())
    }

    @Test fun aFaultMidWayChangesNothing_paymentsAttachOnlyWhereTheQiKeyEqualsTheOldKey_andTheNextProcessRetries() = runBlocking {
        seedThree()
        val before = snapshot()
        // r1 is re-keyed first (ORDER BY createdDay, id), then the update of r2 fails: the whole transaction must roll back.
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER no_rekey BEFORE UPDATE ON mio_recurring WHEN OLD.id = 'r2' BEGIN SELECT RAISE(ABORT, 'storage failure'); END")
        try { process().rekeyToQi(); fail("the fault must surface from rekeyToQi") } catch (_: Exception) { }
        assertEquals("a fault mid-way leaves every row as before", before, snapshot())
        // The first process: the try failed, is contained, and is not repeated in this process.
        val first = process()
        first.ensureQiKeysTried()
        assertEquals(before, snapshot())
        // While it waits: "Streamflix" (Q-I key "streamflix") equals r1's OLD key and attaches; "Prime Shop" (Q-I "prime shop") does not.
        assertTrue(first.attachObserved(RecurringTestKit.event("101", today, "Streamflix"), today))
        assertFalse(first.attachObserved(RecurringTestKit.event("102", today, "Prime Shop"), today))
        assertEquals(10L, count("mio_recurring_payments"))
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER no_rekey")
        first.ensureQiKeysTried()
        assertEquals("not retried inside the same process", "primeshop", keyOf("r2"))
        // The next process start retries and succeeds.
        val next = process()
        next.ensureQiKeysTried()
        assertEquals("streamflix pvt ltd", keyOf("r1")); assertEquals("prime shop", keyOf("r2"))
        assertTrue(next.attachObserved(RecurringTestKit.event("103", today, "Prime Shop"), today))
        assertFalse("the plain spelling no longer joins the suffixed record", next.attachObserved(RecurringTestKit.event("104", today.plusDays(1), "Streamflix"), today))
        assertEquals(3L, count("mio_recurring"))
    }

    // ------------------------------------------------------------------ RK-11 a: tried before any payment is attached

    @Test fun attachingAPaymentWaitsForTheReKey() = runBlocking {
        seed("r2", "Prime Shop", "primeshop")
        val fresh = process()                                                   // nothing has called the start-up step yet
        assertTrue(fresh.attachObserved(RecurringTestKit.event("201", today, "Prime Shop"), today))
        assertEquals("the re-key ran first", "prime shop", keyOf("r2"))
        assertEquals(4L, count("mio_recurring_payments"))
    }

    @Test fun reconcileSuggestionsDismissAndRemoveCancelledAlsoWaitForTheReKey() = runBlocking {
        seed("r1", "Prime Shop", "primeshop")
        process().reconcile(emptyList(), today); assertEquals("prime shop", keyOf("r1"))
        db.openHelper.writableDatabase.execSQL("UPDATE mio_recurring SET merchantKey = 'primeshop'")
        process().suggestions(emptyList(), emptyList(), today); assertEquals("prime shop", keyOf("r1"))
        db.openHelper.writableDatabase.execSQL("UPDATE mio_recurring SET merchantKey = 'primeshop'")
        process().dismiss("elsewhere", today); assertEquals("prime shop", keyOf("r1"))
        db.openHelper.writableDatabase.execSQL("UPDATE mio_recurring SET merchantKey = 'primeshop'")
        seed("r9", "Other Shop", "othershop")
        process().removeCancelled("r9", today); assertEquals("prime shop", keyOf("r1"))
        // Negative control: a path that does not compare keys (reading the records) does not run it.
        db.openHelper.writableDatabase.execSQL("UPDATE mio_recurring SET merchantKey = 'primeshop'")
        process().records(); assertEquals("primeshop", keyOf("r1"))
    }

    // ------------------------------------------------------------------ M5 section 9 test 4, and A22-16(d)

    @Test fun aNameWithNoQiKeyKeepsItsOldKeyAndIsNeverDeleted() = runBlocking {
        seed("r1", "X", "xold")
        seed("r2", "Prime Shop", "primeshop")
        val counts = process().rekeyToQi()
        assertEquals(QiRekeyCounts(2, 2, 6, 6, 1), counts)
        assertEquals("xold", keyOf("r1")); assertEquals("prime shop", keyOf("r2"))
        assertEquals(2L, count("mio_recurring"))
    }

    @Test fun twoRecordsThatEndWithOneKeyStayTwo_andAFittingPaymentAttachesToNeither() = runBlocking {
        seed("r1", "Acme Stream", "acmestream")
        seed("r2", "acme  stream", "acmestream")
        val repo = process()
        repo.ensureQiKeysTried()
        assertEquals(2L, count("mio_recurring"))
        assertEquals("acme stream", keyOf("r1")); assertEquals("acme stream", keyOf("r2"))
        assertEquals(PaymentMatch.Ambiguous, PaymentToRecord.match(RecurringTestKit.fact("ACME STREAM", today), repo.records(), cfg))
        assertFalse(repo.attachObserved(RecurringTestKit.event("301", today, "ACME STREAM"), today))
        assertEquals(6L, count("mio_recurring_payments"))
    }

    // ------------------------------------------------------------------ RK-3, RK-3 a and RK-12 b (M5 section 9 test 5)

    private fun series(name: String) = RecurringTestKit.series(name, d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23))

    @Test fun anOldCodeStillHidesTheShopUnderEitherSpelling_isTouchedOncePerDay_andNoRowIsAdded() = runBlocking {
        seedOldCode("streamflix", d(2026, 6, 1))
        val repo = process()
        assertTrue(repo.suggestions(series("Streamflix Pvt Ltd"), emptyList(), d(2026, 11, 1)).subscriptions.isEmpty())
        assertTrue(repo.suggestions(series("STREAMFLIX"), emptyList(), d(2026, 11, 1)).subscriptions.isEmpty())
        assertEquals("touched: its day refreshed", "2026-11-01", dump("mio_recurring_dismissed").single()[1])
        assertEquals("no Q-I code is stored for it", 1L, count("mio_recurring_dismissed"))
        repo.suggestions(series("Streamflix"), emptyList(), d(2026, 11, 1))
        assertEquals("2026-11-01", dump("mio_recurring_dismissed").single()[1])
        // Negative control: a shop with no code is suggested.
        assertEquals(listOf("prime shop"), repo.suggestions(series("Prime Shop"), emptyList(), d(2026, 11, 2)).subscriptions.map { it.merchantKey })
        assertEquals(1L, count("mio_recurring_dismissed"))
    }

    @Test fun aNewAnswerStoresOnlyANewLabelCode_whichTheOldKeyLookUpNeverFinds() = runBlocking {
        val repo = process()
        repo.dismiss("streamflix", today)
        val code = dump("mio_recurring_dismissed").single()[0]!!
        assertTrue(code.startsWith("h:"))
        assertNotEquals("not the old label over the same key", IdHash.of("mio-dismiss:streamflix"), code)
        // RK-12 b: the new code covers its own Q-I spelling only.
        assertTrue(repo.suggestions(series("Streamflix"), emptyList(), today).subscriptions.isEmpty())
        assertEquals("a suffixed spelling (old key \"streamflix\") is not covered by a new-label code", listOf("streamflix pvt ltd"),
            repo.suggestions(series("Streamflix Pvt Ltd"), emptyList(), today).subscriptions.map { it.merchantKey })
        assertEquals(1L, count("mio_recurring_dismissed"))
    }

    @Test fun anOldCodeOfAnotherOldKeyDoesNotHideTheShop() = runBlocking {
        seedOldCode("primeshop", d(2026, 10, 1))
        // "Prime Shop" has old key "primeshop": hidden. "Prime Shop Plus" has old key "primeshopplus": not hidden.
        assertTrue(process().suggestions(series("Prime Shop"), emptyList(), today).subscriptions.isEmpty())
        assertEquals(listOf("prime shop plus"), process().suggestions(series("Prime Shop Plus"), emptyList(), today).subscriptions.map { it.merchantKey })
    }

    @Test fun theTwoHundredLimitCountsBothLabels() = runBlocking {
        repeat(cfg.maxDismissals) { i -> seedOldCode("oldshop$i", d(2026, 1, 1)) }
        process().dismiss("new shop", d(2026, 2, 1))
        assertEquals(cfg.maxDismissals.toLong(), count("mio_recurring_dismissed"))
    }

    // ------------------------------------------------------------------ M5 section 9 test 9: Reset learning, Delete history

    @Test fun resetLearningRemovesCodesOfBothLabels() = runBlocking {
        seedOldCode("streamflix", today); process().dismiss("prime shop", today)
        assertEquals(2L, count("mio_recurring_dismissed"))
        notifications.resetLearning()
        assertEquals(0L, count("mio_recurring_dismissed"))
    }

    @Test fun deleteHistoryLeavesEveryA22RowAsItWasAfterTheReKey() = runBlocking {
        seedThree(); process().dismiss("prime shop", today)
        process().rekeyToQi()
        val before = snapshot()
        notifications.deleteAllHistory()
        assertEquals(before, snapshot())
    }

    // ------------------------------------------------------------------ RK-10 B: A22-1 otherwise as signed

    private val root: File = File("src/main/java/com/riyo/app").absoluteFile.let { if (it.isDirectory) it else File("app/src/main/java/com/riyo/app").absoluteFile }
    private fun code(f: File) = f.readLines().filter { l -> val t = l.trimStart(); !t.startsWith("*") && !t.startsWith("//") && !t.startsWith("/*") }

    @Test fun theReKeyReadsNoNotificationRowAndTheExtractorVersionStays() {
        val repo = code(File(root, "data/repository/MioRecurringRepository.kt")).joinToString("\n")
        val head = "suspend fun rekeyToQi(): QiRekeyCounts = db.withTransaction {"
        assertTrue(repo.contains(head))
        val body = repo.substringAfter(head).substringBefore("\n    }")
        assertEquals("only its own records and entries", setOf("recordCount", "allPayments", "records", "setMerchantKey"),
            Regex("""dao\.(\w+)""").findAll(body).map { it.groupValues[1] }.toSet())
        listOf("rowsBetween", "allRowIds", "notifications", "RiyoNotification", "db.notifications", "backfill").forEach { assertFalse(it, body.contains(it)) }
        // Negative control: the extraction sees a DAO call when one is there.
        assertEquals(setOf("allIds"), Regex("""dao\.(\w+)""").findAll("x = dao.allIds()").map { it.groupValues[1] }.toSet())
        assertEquals(5, com.riyo.app.domain.engine.RuleBasedEventExtractor.VERSION)
    }

    @Test fun theStartUpCallSitsOnlyInRiyoApplication_andSchedulesNotifiesOrLogsNothing() {
        val callers = root.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { f -> code(f).any { it.contains("ensureQiKeysTried()") } }.map { it.relativeTo(root).path.replace('\\', '/') }.toSet()
        assertEquals(setOf("RiyoApplication.kt", "data/repository/MioRecurringRepository.kt"), callers)
        val app = code(File(root, "RiyoApplication.kt")).filter { it.contains("ensureQiKeysTried") }
        assertEquals(listOf("if (container.storageProblem == null) container.appScope.launch { runCatching { container.mioRecurring.ensureQiKeysTried() } }"), app.map { it.trim() })
        val repo = code(File(root, "data/repository/MioRecurringRepository.kt"))
        val banned = listOf("WorkManager", "JobScheduler", "AlarmManager", "Handler", "postDelayed", "NotificationManager", "NotificationCompat",
            "Notification.Builder", ".notify(", "Log.", "PilotLog", "LivenessLog", "println(", "Timber")
        val hits = (repo + app).filter { l -> banned.any { l.contains(it) } }
        assertTrue("the re-key schedules, notifies or logs: $hits", hits.isEmpty())
        // Negative control.
        assertEquals(1, listOf("WorkManager.getInstance(c)").count { l -> banned.any { l.contains(it) } })
    }
}
