package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.MioRecurringIngest
import com.riyo.app.data.repository.MioRecurringRepository
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.data.repository.RecurringWrite
import com.riyo.app.data.repository.Retention
import com.riyo.app.domain.mio.MioEvidenceGate
import com.riyo.app.domain.mio.recurring.AutopayStatus
import com.riyo.app.domain.mio.recurring.CapResult
import com.riyo.app.domain.mio.recurring.EntrySource
import com.riyo.app.domain.mio.recurring.OwnerAnswer
import com.riyo.app.domain.mio.recurring.PaymentRole
import com.riyo.app.domain.mio.recurring.RecurringConfig
import com.riyo.app.domain.mio.recurring.RecurringInterval
import com.riyo.app.domain.mio.recurring.RecurringLifecycle
import com.riyo.app.domain.mio.recurring.RecurringSuggestions
import com.riyo.app.domain.mio.recurring.RecurringTestKit
import com.riyo.app.domain.mio.recurring.SubscriptionSuggestion
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.evidence.Confidence
import com.riyo.app.evidence.Provenance
import com.riyo.app.service.EraseEverything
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
import java.io.File
import java.time.LocalDate

/**
 * A22 R1, stage "stored": the owner's records in the one encrypted database (framework SQLite under Robolectric; the real SQLCipher run is
 * an androidTest and is NOT run here). Synthetic merchants only. The pure rules have their own tests in domain/mio/recurring.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MioRecurringStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db by lazy { Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build() }
    private val zone = RecurringTestKit.zone
    private val cfg = RecurringConfig.INITIAL
    private val mio by lazy { MioRecurringRepository(db, cfg, zone) }
    private val notifications by lazy { NotificationRepository(db, settings = { RiyoSettings() }) }
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)
    private val today = d(2026, 11, 1)

    @After fun close() { runCatching { db.close() } }

    private fun count(table: String) = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM `$table`").use { it.moveToFirst(); it.getLong(0) }
    private fun columns(table: String): Set<String> = db.openHelper.readableDatabase.query("PRAGMA table_info(`$table`)").use { c ->
        generateSequence { if (c.moveToNext()) c.getString(c.getColumnIndexOrThrow("name")) else null }.toSet()
    }
    private fun dump(table: String): List<List<String?>> = db.openHelper.readableDatabase.query("SELECT * FROM `$table` ORDER BY 1").use { c ->
        generateSequence { if (c.moveToNext()) (0 until c.columnCount).map { if (c.isNull(it)) null else c.getString(it) } else null }.toList()
    }
    private fun allTables() = listOf("mio_recurring", "mio_recurring_payments", "mio_recurring_dismissed")

    private fun suggestion(name: String, vararg days: LocalDate, amountMinor: Long = 49_900L, interval: RecurringInterval = RecurringInterval.MONTHLY) =
        SubscriptionSuggestion(RecurringTestKit.fact(name, days.first()).merchantKey, name, interval, days.toList(), days.map { amountMinor }, Provenance.INFERRED, Confidence.MEDIUM)

    private fun keep(name: String, vararg days: LocalDate, amountMinor: Long = 49_900L) =
        (runBlocking { mio.confirmSuggestion(suggestion(name, *days, amountMinor = amountMinor), null, today) } as RecurringWrite.Ok).value

    private fun keepMonthly(name: String = "Streamflix") = keep(name, d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23))

    // ------------------------------------------------------------------ nothing stored without the owner (ST-55..57)

    @Test fun nothingIsStoredUntilTheOwnerKeepsIt_suggestionsLiveInMemory() = runBlocking {
        val events = RecurringTestKit.series("Streamflix", d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23))
        val s = mio.suggestions(events, emptyList(), today)
        assertEquals(1, s.subscriptions.size)
        allTables().forEach { assertEquals("$it must be empty", 0L, count(it)) }
        mio.dismiss("streamflix", today)                       // a dismissal is a salted key and a day, not a record
        assertEquals(0L, count("mio_recurring")); assertEquals(0L, count("mio_recurring_payments"))
    }

    @Test fun theColumnsAreExactlyTheA22FieldListAndNothingElse() {
        assertEquals(setOf("id", "displayName", "merchantKey", "inSubscriptions", "autopayStatus", "autopayConfirmedDay", "lastAutopayNoticeDay", "currency",
            "typicalAmountMinor", "intervalKind", "intervalProvenance", "lifecycle", "lifecycleDay", "askedForCycleDay", "provenance", "sourceKind", "createdDay", "updatedDay"), columns("mio_recurring"))
        assertEquals(setOf("id", "recordId", "payDay", "amountMinor", "role", "uncertain", "evidenceKey", "entrySource"), columns("mio_recurring_payments"))
        assertEquals(setOf("keyHash", "dismissedDay"), columns("mio_recurring_dismissed"))
        assertTrue("no removalOfferDeclinedDay (dropped by A22 R3)", "removalOfferDeclinedDay" !in columns("mio_recurring"))
    }

    @Test fun keepingARecordStoresNoSourceTextSenderAppDigitsOrReference() = runBlocking {
        // Observations carrying sentinel last-4, reference and app: none of it can reach the tables.
        val events = (1..3).map { i ->
            val e = RecurringTestKit.event("SENTINEL_EVENT_$i", d(2026, 7 + i, 23), "Streamflix", pkg = "com.sentinel.app$i")
            e.copy(observations = e.observations.map { it.copy(accountLast4 = "7777", reference = "SENTINEL_REF_123456", issuer = "sentinelbank") })
        }
        val sug = mio.suggestions(events, emptyList(), today).subscriptions.single()
        assertTrue(mio.confirmSuggestion(sug, null, today) is RecurringWrite.Ok)
        val blob = allTables().flatMap { dump(it).flatten() }.filterNotNull().joinToString("|")
        // The last-4 counts only as digits of its own: row ids are random UUIDs (hex), and about 1 run in 1,100 one contains "7777".
        assertFalse("7777", Regex("(?<![0-9A-Fa-f])7777(?![0-9A-Fa-f])").containsMatchIn(blob))
        listOf("SENTINEL_REF", "sentinelbank", "com.sentinel", "SENTINEL_EVENT").forEach { assertFalse(it, blob.contains(it)) }
        assertTrue(blob.contains("Streamflix"))               // the name the owner saw and kept
    }

    @Test fun daysAreDatesOnlyAndAmountsArePositiveIntegers() {
        keepMonthly()
        val day = Regex("""\d{4}-\d{2}-\d{2}""")
        // Every day column, by name (the record id is a random UUID; about 1 in 256 of them starts with "20").
        val dayColumns = columns("mio_recurring").filter { it.endsWith("Day") }.sorted()
        assertEquals(listOf("askedForCycleDay", "autopayConfirmedDay", "createdDay", "lastAutopayNoticeDay", "lifecycleDay", "updatedDay"), dayColumns)
        val days = db.openHelper.readableDatabase.query("SELECT ${dayColumns.joinToString { "`$it`" }} FROM `mio_recurring`").use { c ->
            assertEquals(1, c.count); c.moveToFirst(); dayColumns.indices.map { if (c.isNull(it)) null else c.getString(it) }
        }
        days.filterNotNull().forEach { assertTrue(it, day.matches(it)) }
        assertEquals("2026-11-01", days[dayColumns.indexOf("createdDay")])
        dump("mio_recurring_payments").forEach { assertTrue(day.matches(it[2]!!)); assertTrue(it[3]!!.toLong() in 1..10_000_000) }
    }

    @Test fun nameRulesRejectHandlesNumbersAndLongNames() = runBlocking {
        listOf("shop@upi", "9876543210", "+91 98765 43210", "12345", "", "   ", "x".repeat(61)).forEach {
            assertTrue("[$it]", mio.createByHand(it, 49_900, RecurringInterval.MONTHLY, true, AutopayStatus.UNKNOWN, today) is RecurringWrite.Invalid)
        }
        assertTrue(mio.createByHand("Streamflix", 0, RecurringInterval.MONTHLY, true, AutopayStatus.UNKNOWN, today) is RecurringWrite.Invalid)
        assertTrue("in neither list", mio.createByHand("Streamflix", 100, RecurringInterval.MONTHLY, false, AutopayStatus.UNKNOWN, today) is RecurringWrite.Invalid)
        assertEquals(0L, count("mio_recurring"))
    }

    // ------------------------------------------------------------------ the owner's own records (ST-63, 64, 127..130)

    @Test fun aHandMadeRecordIsCreatedByTheOwnerAndNeverSaysDetected() = runBlocking {
        val r = (mio.createByHand("Gym Club", 120_000, RecurringInterval.MONTHLY, true, AutopayStatus.UNKNOWN, today) as RecurringWrite.Ok).value
        assertTrue(r.youAddedThis); assertEquals(Provenance.CONFIRMED, r.provenance); assertEquals(Provenance.CONFIRMED, r.intervalProvenance)
        assertEquals(com.riyo.app.evidence.SourceKind.USER_CREATED, r.sourceKind)
        val kept = keepMonthly()
        assertFalse(kept.youAddedThis); assertEquals(com.riyo.app.evidence.SourceKind.USER_CONFIRMED, kept.sourceKind)
        val edited = (mio.edit(kept.id, "Streamflix Plus", null, today) as RecurringWrite.Ok).value
        assertEquals(com.riyo.app.evidence.SourceKind.USER_CORRECTED, edited.sourceKind)
        assertEquals("later payments match the new key", RecurringTestKit.fact("Streamflix Plus", today).merchantKey, edited.merchantKey)
    }

    @Test fun aPaymentAddedByHandIsLabelledKeyless_andNeverCountsTowardTheThreeObservations() = runBlocking {
        val r = (mio.createByHand("Gym Club", 120_000, RecurringInterval.UNKNOWN, true, AutopayStatus.UNKNOWN, today) as RecurringWrite.Ok).value
        listOf(d(2026, 8, 5), d(2026, 9, 5), d(2026, 10, 5)).forEach { mio.addPaymentByHand(r.id, it, 120_000, today) }
        val back = mio.record(r.id)!!
        assertEquals(3, back.payments.size)
        assertTrue(back.payments.all { it.entrySource == EntrySource.HAND_ADDED && it.evidenceKey == null && !it.uncertain && it.role == PaymentRole.CYCLE })
        assertEquals("three hand-added payments are not three observations", RecurringInterval.UNKNOWN, back.interval)
        dump("mio_recurring_payments").forEach { assertEquals("HAND_ADDED", it[7]); assertNull(it[6]) }
    }

    // ------------------------------------------------------------------ caps (ST-67..69)

    @Test fun theFiftyFirstRecordIsRefusedAndNothingIsDeleted() = runBlocking {
        repeat(cfg.maxRecords) { i -> assertTrue(mio.createByHand("Shop number ${'a' + (i % 26)}${i / 26}", 100, RecurringInterval.MONTHLY, true, AutopayStatus.UNKNOWN, today) is RecurringWrite.Ok) }
        assertEquals(cfg.maxRecords.toLong(), count("mio_recurring"))
        val before = dump("mio_recurring")
        assertEquals(RecurringWrite.CapReached(cfg.maxRecords), mio.createByHand("One more", 100, RecurringInterval.MONTHLY, true, AutopayStatus.UNKNOWN, today))
        assertEquals(before, dump("mio_recurring"))
    }

    @Test fun theSeventhPaymentRollsOffTheOldestAndPhysicallyDeletesIt() = runBlocking {
        val r = keepMonthly()
        (1..4).forEach { m ->
            val ev = RecurringTestKit.event("e$m", d(2026, 10, 23).plusMonths(m.toLong()), "Streamflix")
            assertTrue(mio.attachObserved(ev, today))
        }
        val rows = dump("mio_recurring_payments")
        assertEquals(6, rows.size)
        assertFalse("the oldest is physically gone", rows.any { it[2] == "2026-08-23" })
        assertEquals(1L, count("mio_recurring")); assertNotNull(r)
    }

    @Test fun theTwoHundredAndFirstDismissalRollsOffTheOldestDeterministically() = runBlocking {
        repeat(cfg.maxDismissals) { i -> assertTrue(mio.dismiss("shop$i", d(2026, 1, 1).plusDays(i.toLong() % 100)) is CapResult.Ok) }
        assertEquals(cfg.maxDismissals.toLong(), count("mio_recurring_dismissed"))
        val oldest = dump("mio_recurring_dismissed").sortedWith(compareBy({ it[1] }, { it[0] })).first()[0]
        assertTrue(mio.dismiss("brand-new", d(2026, 4, 10)) is CapResult.Ok)
        assertEquals(cfg.maxDismissals.toLong(), count("mio_recurring_dismissed"))
        assertFalse(dump("mio_recurring_dismissed").any { it[0] == oldest })
        assertNull("no merchant text is stored", dump("mio_recurring_dismissed").flatten().firstOrNull { it != null && it.contains("brand-new") })
    }

    // ------------------------------------------------------------------ Delete history, Reset learning, Erase, removal (ST-71..77)

    @Test fun deleteHistoryKeepsTheRecordsByteForByte() = runBlocking {
        keepMonthly(); mio.dismiss("somewhere", today)
        val before = allTables().map { dump(it) }
        notifications.deleteAllHistory()
        assertEquals(before, allTables().map { dump(it) })
    }

    @Test fun resetLearningRemovesOnlyTheDismissals() = runBlocking {
        keepMonthly(); mio.dismiss("somewhere", today)
        notifications.resetLearning()
        assertEquals(1L, count("mio_recurring")); assertEquals(3L, count("mio_recurring_payments")); assertEquals(0L, count("mio_recurring_dismissed"))
    }

    @Test fun eraseEverythingRemovesEveryRecordEntryAndKey() = runBlocking {
        keepMonthly(); mio.dismiss("somewhere", today)
        val store = PreferenceDataStoreFactory.create { File(tmp.root, "erase.preferences_pb") }
        val report = EraseEverything(context, db, SettingsRepository(context, store), relay = null, deleteDatabaseFiles = { emptyList() }).run()
        assertTrue("${report.remaining}", report.ok)
        allTables().forEach { assertEquals(it, 0L, count(it)) }
    }

    @Test fun resetEverythingAlsoClearsThem() = runBlocking {
        keepMonthly(); mio.dismiss("somewhere", today)
        notifications.resetEverything()
        allTables().forEach { assertEquals(it, 0L, count(it)) }
    }

    @Test fun removeIsAHardDeleteAndRemoveCancelledKeepsOnlyAOneWayCode() = runBlocking {
        val a = keepMonthly("Streamflix"); val b = keepMonthly("Primeshop")
        assertTrue(mio.removeRecord(a.id))
        assertEquals(1L, count("mio_recurring")); assertEquals(3L, count("mio_recurring_payments")); assertEquals(0L, count("mio_recurring_dismissed"))
        mio.applyOwnerAnswer(b.id, OwnerAnswer.CANCELLED, today)
        assertTrue(mio.removeCancelled(b.id, today))
        assertEquals(0L, count("mio_recurring")); assertEquals(0L, count("mio_recurring_payments"))
        val code = dump("mio_recurring_dismissed").single()
        assertTrue(code[0]!!.startsWith("h:")); assertEquals(today.toString(), code[1])
        assertFalse(dump("mio_recurring_dismissed").flatten().any { it != null && it.contains("Primeshop", ignoreCase = true) })
        // The one-way code keeps the suggestion from coming back.
        val events = RecurringTestKit.series("Primeshop", d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23))
        assertTrue(mio.suggestions(events, emptyList(), today).subscriptions.isEmpty())
    }

    @Test fun removeAllClearsRecordsAndEntriesButNotTheDismissals() = runBlocking {
        keepMonthly("Streamflix"); keepMonthly("Primeshop"); mio.dismiss("somewhere", today)
        assertEquals(2, mio.removeAll())
        assertEquals(0L, count("mio_recurring")); assertEquals(0L, count("mio_recurring_payments")); assertEquals(1L, count("mio_recurring_dismissed"))
    }

    // ------------------------------------------------------------------ AutoPay is the owner's word (ST-45..47)

    @Test fun autopayIsActiveOnlyBecauseTheOwnerSaidSo() = runBlocking {
        val r = keepMonthly()
        assertEquals(AutopayStatus.UNKNOWN, r.autopayStatus)
        val owner = (mio.setAutopayStatus(r.id, AutopayStatus.ACTIVE, today) as RecurringWrite.Ok).value
        assertEquals(AutopayStatus.ACTIVE, owner.autopayStatus); assertEquals(today, owner.autopayConfirmedDay)
        // Payments, answers and edits never change it.
        mio.attachObserved(RecurringTestKit.event("e9", d(2026, 11, 23), "Streamflix"), today)
        mio.applyOwnerAnswer(r.id, OwnerAnswer.NOT_SURE, today)
        assertEquals(AutopayStatus.ACTIVE, mio.record(r.id)!!.autopayStatus)
        val src = File("src/main/java/com/riyo/app/data/repository").absoluteFile.let { if (it.isDirectory) it else File("app/src/main/java/com/riyo/app/data/repository").absoluteFile }
        val code = File(src, "MioRecurringRepository.kt").readLines().filter { !it.trimStart().startsWith("*") && !it.trimStart().startsWith("//") }
        assertTrue("only the owner's answer writes a status", code.none { it.contains("AutopayStatus.ACTIVE") })
    }

    // ------------------------------------------------------------------ the retention step and the adoption guard (addendum 6)

    @Test fun aKeyIsNulledOnlyWhenItsSourceRowIsGone_afterPruneOld_andNeverByTimeAlone() = runBlocking {
        val r = keepMonthly()
        val ev = RecurringTestKit.event("77", d(2026, 11, 23), "Streamflix")
        assertTrue(mio.attachObserved(ev, today))
        val keyed = dump("mio_recurring_payments").single { it[6] != null }
        // The source row still exists (id 77): the key stays, however old it is.
        mio.sweep(listOf(77L), d(2027, 6, 1))
        assertEquals(keyed[6], dump("mio_recurring_payments").single { it[0] == keyed[0] }[6])
        // The row is gone: only now is the key nulled; the entry and the record stay.
        mio.sweep(emptyList(), d(2027, 6, 1))
        assertNull(dump("mio_recurring_payments").single { it[0] == keyed[0] }[6])
        assertEquals(4, dump("mio_recurring_payments").size); assertEquals(1L, count("mio_recurring")); assertNotNull(r)
    }

    @Test fun aRetainedAlertWhoseEntryLostItsKeyIsAdoptedNeverAddedTwice_butAHandAddedEntryIsNotAdopted() = runBlocking {
        val r = keepMonthly()
        val ev = RecurringTestKit.event("88", d(2026, 11, 23), "Streamflix")
        assertTrue(mio.attachObserved(ev, today)); assertEquals(4, dump("mio_recurring_payments").size)
        mio.sweep(emptyList(), today)                                            // the key is nulled although the event could return
        assertTrue("adopted", mio.attachObserved(ev, today))
        assertEquals("no duplicate entry", 4, dump("mio_recurring_payments").size)
        assertEquals(1, dump("mio_recurring_payments").count { it[6] != null })
        assertFalse("the same event again does nothing", mio.attachObserved(ev, today))
        // A hand-added entry on the same day and amount stays separate.
        val hand = RecurringTestKit.event("89", d(2026, 12, 23), "Streamflix")
        mio.addPaymentByHand(r.id, d(2026, 12, 23), 49_900, today)
        assertTrue(mio.attachObserved(hand, today))
        assertEquals(6, dump("mio_recurring_payments").size)
    }

    @Test fun retentionRunSweepsAfterPruneOldAndNeverRemovesARecordOrARealEntry() = runBlocking {
        val r = keepMonthly(); mio.attachObserved(RecurringTestKit.event("5", d(2026, 11, 23), "Streamflix"), today)
        val store = PreferenceDataStoreFactory.create { File(tmp.root, "ret.preferences_pb") }
        val settings = SettingsRepository(context, store)
        Retention(db, settings, notifications, mio).run(System.currentTimeMillis() + 400L * 86_400_000L)
        assertEquals(1L, count("mio_recurring")); assertEquals(4L, count("mio_recurring_payments"))
        assertEquals("every key is gone with its (absent) source row", 0, dump("mio_recurring_payments").count { it[6] != null })
        assertNotNull(r)
    }

    // ------------------------------------------------------------------ Mio sweep fix (owner, L2487; MIO_SWEEP_CHECK_2026-11-26 section 6)

    /** An entry whose record is gone, written straight into the table (Riyo's own code never leaves one). [key]: its evidenceKey. */
    private fun orphan(id: String = "orphan", key: String? = null) = db.openHelper.writableDatabase.execSQL(
        "INSERT INTO mio_recurring_payments (id, recordId, payDay, amountMinor, role, uncertain, evidenceKey, entrySource) " +
            "VALUES ('$id', 'no-such-record', '2026-01-01', 100, 'CYCLE', 0, ${key?.let { "'$it'" } ?: "NULL"}, 'OBSERVED')")
    private fun orphanRow(id: String = "orphan") = dump("mio_recurring_payments").singleOrNull { it[0] == id }

    /**
     * ST-78 restated at equal strength (owner, L2487; was `anOrphanEntryIsSweptButARecordNeverIs`, which pinned the removed orphan
     * delete): A22-29, retention never deletes an entry, with or without its record. The entry stays; only its key is nulled.
     */
    @Test fun anEntryWithoutARecordIsNeverDeletedByTheSweep_onlyItsKeyIsNulled() = runBlocking {
        val r = keepMonthly()
        orphan(key = "k-orphan")                                                     // keyed: the sweep takes its full path
        mio.sweep(emptyList(), today)
        assertEquals(1L, count("mio_recurring")); assertEquals(4L, count("mio_recurring_payments"))
        val o = orphanRow()
        assertNotNull("the entry without a record is still there", o)
        assertEquals("no-such-record", o!![1]); assertEquals("2026-01-01", o[2]); assertEquals("100", o[3])
        assertNull("only its key is nulled (its source row is gone)", o[6])
        assertNotNull(r)
    }

    @Test fun theEarlyExitDeletesNothing_anUnkeyedOrphanWithNoDismissalStays() = runBlocking {
        orphan()                                                                     // no keyed entry and no dismissal anywhere
        var loads = 0
        mio.sweep({ loads++; emptyList() }, today)
        assertEquals("the early exit was taken", 0, loads)
        assertEquals(1L, count("mio_recurring_payments")); assertNotNull(orphanRow())
        keepMonthly()                                                                // records whose entries carry no key: still the early exit
        mio.sweep({ loads++; emptyList() }, today)
        assertEquals(0, loads)
        assertEquals(4L, count("mio_recurring_payments")); assertNotNull(orphanRow())
    }

    @Test fun retentionRunNeverDeletesAnEntryEvenWithoutARecord_atEverySetting() = runBlocking {
        val r = keepMonthly(); assertTrue(mio.attachObserved(RecurringTestKit.event("5", d(2026, 11, 23), "Streamflix"), today))
        orphan(key = "k-orphan"); orphan("orphan-unkeyed")
        val store = PreferenceDataStoreFactory.create { File(tmp.root, "ret-every.preferences_pb") }
        val settings = SettingsRepository(context, store)
        listOf(1, 3, 7, 30).forEach { days ->
            settings.setRetentionDays(days)
            assertEquals(days, settings.current().retentionDays)
            db.openHelper.writableDatabase.execSQL("UPDATE mio_recurring_payments SET evidenceKey = 'k-$days' WHERE id = 'orphan'")
            Retention(db, settings, notifications, mio).run(System.currentTimeMillis() + 400L * 86_400_000L)
            assertEquals("retention $days: the record stays", 1L, count("mio_recurring"))
            assertEquals("retention $days: every entry stays, with or without its record", 6L, count("mio_recurring_payments"))
            assertNotNull("retention $days", orphanRow()); assertNotNull("retention $days", orphanRow("orphan-unkeyed"))
            assertNull("retention $days: the sweep ran and only nulled the key", orphanRow()!![6])
        }
        assertNotNull(r)
    }

    @Test fun ownerRemovalAndEraseStillRemoveAnEntryWithoutARecord() = runBlocking {
        keepMonthly(); orphan()
        mio.removeAll()
        assertEquals("Remove all (A22-32)", 0L, count("mio_recurring_payments"))
        keepMonthly(); orphan()
        notifications.resetEverything()
        assertEquals("reset everything", 0L, count("mio_recurring_payments"))
        keepMonthly(); orphan()
        val store = PreferenceDataStoreFactory.create { File(tmp.root, "erase-orphan.preferences_pb") }
        val report = EraseEverything(context, db, SettingsRepository(context, store), relay = null, deleteDatabaseFiles = { emptyList() }).run()
        assertTrue("${report.remaining}", report.ok)
        assertEquals("Erase Everything", 0L, count("mio_recurring_payments"))
    }

    // ------------------------------------------------------------------ the hook and reconcile (ST-18, 19, 105, 106)

    private val streamflixAt = d(2026, 11, 23).atTime(11, 0).atZone(zone).toInstant().toEpochMilli()
    private fun paid(key: String, at: Long = streamflixAt) = RawNotification(key, "com.phonepe.app", "PhonePe", "PhonePe", "Paid Rs 499 to Streamflix", postedAt = at)

    @Test fun theHookDoesNothingAndReadsNothingWhenThereIsNoRecord() = runBlocking {
        var reads = 0
        val ingest = MioRecurringIngest(mio, { _, _ -> reads++; emptyList() }) { today }
        notifications.onRowStored = { id, at -> runBlocking { ingest.onStored(id, at) } }
        assertNotNull(notifications.ingest(paid("k1")))
        assertEquals(0, reads); assertEquals(0L, count("mio_recurring_payments"))
    }

    @Test fun aStoredPaymentAttachesToItsRecordOnceAndTheSameRowAgainAddsNothing() = runBlocking {
        val r = keepMonthly()
        val ingest = MioRecurringIngest(mio, { f, t -> notifications.rowsBetween(f, t) }) { d(2026, 11, 23) }
        notifications.onRowStored = { id, at -> runBlocking { ingest.onStored(id, at) } }
        val res = notifications.ingest(paid("k1"))!!
        assertEquals(4, dump("mio_recurring_payments").size)
        ingest.onStored(res.id, streamflixAt)                                       // a second call for the same row
        assertEquals(4, dump("mio_recurring_payments").size)
        assertEquals(RecurringLifecycle.ACTIVE, mio.record(r.id)!!.lifecycle)
    }

    @Test fun reconcileIsIdempotentAndRepairsAMissedHook() = runBlocking {
        keepMonthly()
        notifications.ingest(paid("k1"))                                            // no hook set: the payment is stored but not attached
        assertEquals(3, dump("mio_recurring_payments").size)
        val rows = notifications.rowsBetween(0, Long.MAX_VALUE)
        assertEquals(1, mio.reconcile(rows, d(2026, 11, 23)))
        assertEquals(0, mio.reconcile(rows, d(2026, 11, 23)))
        assertEquals(4, dump("mio_recurring_payments").size)
    }

    // ------------------------------------------------------------------ Phase 2C: demo rows are never evidence; the sweep exits early

    @Test fun aDemoRowNeverAttachesAsAnObservedPaymentEvenNextToARealRecord() = runBlocking {
        val r = keepMonthly()
        val ingest = MioRecurringIngest(mio, { f, t -> notifications.rowsBetween(f, t) }) { d(2026, 11, 23) }
        notifications.onRowStored = { id, at -> runBlocking { ingest.onStored(id, at) } }
        val demo = notifications.ingest(paid("demo|1").copy(isDemo = true))!!
        assertEquals(3, dump("mio_recurring_payments").size)                         // the demo debit attached nothing
        ingest.onStored(demo.id, streamflixAt)
        assertEquals(3, dump("mio_recurring_payments").size)
        assertTrue(notifications.rowsBetween(0, Long.MAX_VALUE).isEmpty())           // the one query hides it from every caller
        notifications.ingest(paid("real|1"))                                          // a real payment on the same day still attaches
        assertEquals(4, dump("mio_recurring_payments").size)
        assertEquals(1, notifications.rowsBetween(0, Long.MAX_VALUE).size)
        assertNotNull(r)
    }

    @Test fun demoRowsNeverFeedReconcileOrSuggestions_andClearingThemChangesNothingStored() = runBlocking {
        val now = d(2026, 11, 1).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        com.riyo.app.domain.engine.DemoData.generate(now, zone).forEach { notifications.ingest(it) }
        listOf(d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23)).forEachIndexed { i, day ->
            notifications.ingest(paid("demo|s$i", day.atTime(11, 0).atZone(zone).toInstant().toEpochMilli()).copy(isDemo = true))
        }
        assertTrue(notifications.rowsBetween(0, Long.MAX_VALUE).isEmpty())
        assertEquals(0, mio.reconcile(notifications.rowsBetween(0, Long.MAX_VALUE), today))
        val s = mio.suggestions(MioEvidenceGate.resolveRows(notifications.rowsBetween(0, Long.MAX_VALUE)).events, emptyList(), today)
        assertTrue("a demo series must not suggest a subscription", s.subscriptions.isEmpty())
        allTables().forEach { assertEquals(0L, count(it)) }
        notifications.clearDemoData()
        allTables().forEach { assertEquals(0L, count(it)) }
    }

    @Test fun theSweepLoadsAndHashesNothingWhenThereIsNoKeyedEntryAndNoDismissal() = runBlocking {
        var loads = 0
        mio.sweep({ loads++; listOf(1L, 2L, 3L) }, today)
        assertEquals("no records: not a single id is loaded or hashed", 0, loads)
        keepMonthly()                                                                // entries without a key (from a suggestion)
        mio.sweep({ loads++; emptyList() }, today)
        assertEquals("records whose entries carry no key: still nothing to do", 0, loads)
        mio.attachObserved(RecurringTestKit.event("5", d(2026, 11, 23), "Streamflix"), today)   // one keyed entry
        mio.sweep({ loads++; emptyList() }, today)
        assertEquals("a keyed entry: the ids are loaded once", 1, loads)
        mio.dismiss("streamflix", today)
        mio.sweep({ loads++; emptyList() }, today)
        assertEquals(2, loads)
    }

    @Test fun anExceptionInTheHookNeverFailsIngestion() = runBlocking {
        notifications.onRowStored = { _, _ -> error("boom") }
        assertNotNull(notifications.ingest(paid("k2")))
        assertEquals(1, notifications.rowsBetween(0, Long.MAX_VALUE).size)
    }

    // ------------------------------------------------------------------ the touch: the one write on a read path (ST-141, 142)

    @Test fun openingTheSectionTouchesAMatchingDismissalAtMostOncePerDayAndNeverCreatesARow() = runBlocking {
        mio.dismiss("streamflix", d(2026, 6, 1))
        val events = RecurringTestKit.series("Streamflix", d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23))
        val first = mio.suggestions(events, emptyList(), d(2026, 11, 1))
        assertTrue(first.subscriptions.isEmpty())
        assertEquals("2026-11-01", dump("mio_recurring_dismissed").single()[1])
        mio.suggestions(events, emptyList(), d(2026, 11, 1))                         // same day: nothing changes
        assertEquals("2026-11-01", dump("mio_recurring_dismissed").single()[1])
        // A merchant with no dismissal creates no row.
        mio.suggestions(RecurringTestKit.series("Primeshop", d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23)), emptyList(), d(2026, 11, 2))
        assertEquals(1L, count("mio_recurring_dismissed"))
        // 180 days after the LAST touch it expires, not 180 days after creation.
        mio.sweep(emptyList(), d(2026, 11, 1).plusDays(179)); assertEquals(1L, count("mio_recurring_dismissed"))
        mio.sweep(emptyList(), d(2026, 11, 1).plusDays(181)); assertEquals(0L, count("mio_recurring_dismissed"))
    }

    @Test fun aFailedTouchWriteNeverChangesTheSuggestionsShown() = runBlocking {
        mio.dismiss("streamflix", d(2026, 6, 1))
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER no_touch BEFORE UPDATE ON mio_recurring_dismissed BEGIN SELECT RAISE(ABORT, 'storage failure'); END")
        val events = RecurringTestKit.series("Streamflix", d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23)) +
            RecurringTestKit.series("Primeshop", d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23))
        val s = mio.suggestions(events, emptyList(), d(2026, 11, 1))
        assertEquals("the dismissed shop stays hidden, the other is suggested, no error", listOf("primeshop"), s.subscriptions.map { it.merchantKey })
        assertEquals("the day did not move", "2026-06-01", dump("mio_recurring_dismissed").single()[1])
    }

    @Test fun markingAQuestionShownSetsTheAskedCycleOnlyForThatRecord() = runBlocking {
        val a = keepMonthly("Streamflix"); val b = keepMonthly("Primeshop")
        mio.markQuestionShown(a.id, d(2026, 11, 23), today)
        assertEquals(d(2026, 11, 23), mio.record(a.id)!!.askedForCycleDay); assertNull(mio.record(b.id)!!.askedForCycleDay)
    }

    @Test fun aMissedBillAfterThe5DayGraceStillShowsNothingBecauseCoverageFailsClosed() {
        // R1 wires no coverage source: the status is NOT_WATCHED, never "payment hasn't appeared yet" (addendum C1).
        val r = keepMonthly()
        val st = com.riyo.app.domain.mio.recurring.CycleStatuses.of(r, d(2026, 11, 30), null, cfg)
        assertEquals(com.riyo.app.domain.mio.recurring.CycleStatus.NOT_WATCHED, st)
        assertTrue(RecurringSuggestions.compute(emptyList(), emptyList(), emptyList(), { false }, cfg, zone).subscriptions.isEmpty())
        assertTrue(MioEvidenceGate.resolveRows(emptyList()).events.isEmpty())
    }
}
