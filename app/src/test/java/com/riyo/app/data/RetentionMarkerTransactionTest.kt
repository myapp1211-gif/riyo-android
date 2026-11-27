package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.IdHash
import com.riyo.app.data.local.MioRecurringEntity
import com.riyo.app.data.local.MioRecurringPaymentEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.MioRecurringRepository
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.data.repository.Retention
import com.riyo.app.domain.mio.recurring.RecurringTestKit
import com.riyo.app.domain.model.RawNotification
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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

/**
 * Mio MB-1, N-3 (signed M3 DM-9 (a), SH-10 (7); M3 section 9 test 7; the owner's MB-1 reading OQ-6 a): at retention expiry the A22
 * payment markers of the removed notification rows are nulled in the SAME transaction as the removal. A fault in either part changes
 * nothing in both; the rest of the retention run still runs; the next run retries. No Mio record or payment entry is ever deleted.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RetentionMarkerTransactionTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db by lazy { Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build() }
    private val notifications by lazy { NotificationRepository(db, settings = { RiyoSettings() }) }
    private val mio by lazy { MioRecurringRepository(db, RecurringTestKit.CFG, RecurringTestKit.zone) }
    private val settings by lazy { SettingsRepository(context, PreferenceDataStoreFactory.create { File(tmp.root, "n3.preferences_pb") }) }
    private val day = 86_400_000L

    @After fun close() { runCatching { db.close() } }

    private fun count(sql: String) = db.openHelper.readableDatabase.query(sql).use { it.moveToFirst(); it.getLong(0) }
    private fun marker(id: String): String? = db.openHelper.readableDatabase.query("SELECT evidenceKey FROM mio_recurring_payments WHERE id = '$id'").use {
        it.moveToFirst(); if (it.isNull(0)) null else it.getString(0)
    }
    private fun rowExists(id: Long) = count("SELECT COUNT(*) FROM notifications WHERE id = $id") == 1L

    private fun post(key: String, postedAt: Long) = runBlocking {
        notifications.ingest(RawNotification(key, "com.phonepe.app", "PhonePe", "PhonePe", "Paid Rs 499 to Streamflix", postedAt = postedAt))!!.id
    }

    /** One record with two entries: [expired] carries the marker of a row past retention, [kept] the marker of a retained row. */
    private fun setUp(): Pair<Long, Long> = runBlocking {
        val now = System.currentTimeMillis()
        val old = post("old", now - 40 * day)
        val fresh = post("fresh", now - day)
        val dao = db.mioRecurring()
        dao.insertRecord(MioRecurringEntity("r1", "Streamflix", "streamflix", true, "UNKNOWN", null, null, "INR", 49_900L, "MONTHLY", "INFERRED", "ACTIVE",
            "2026-10-23", null, "CONFIRMED", "USER_CONFIRMED", "2026-08-23", "2026-10-23"))
        dao.insertPayment(MioRecurringPaymentEntity("expired", "r1", "2026-09-23", 49_900L, "CYCLE", false, IdHash.of("mio-pay:$old"), "OBSERVED"))
        dao.insertPayment(MioRecurringPaymentEntity("kept", "r1", "2026-10-23", 49_900L, "CYCLE", false, IdHash.of("mio-pay:$fresh"), "OBSERVED"))
        old to fresh
    }

    @Test fun onSuccessTheExpiredRowsGoAndTheirMarkersAreNulledTogether_aRetainedRowsMarkerIsUntouched() = runBlocking {
        val (old, fresh) = setUp()
        val keptMarker = marker("kept")
        Retention(db, settings, notifications, mio).run()
        assertTrue(!rowExists(old)); assertTrue(rowExists(fresh))
        assertNull("the removed row's marker is nulled", marker("expired"))
        assertEquals("a retained row's marker is untouched", keptMarker, marker("kept"))
        assertEquals("no record is deleted", 1L, count("SELECT COUNT(*) FROM mio_recurring"))
        assertEquals("no entry is deleted", 2L, count("SELECT COUNT(*) FROM mio_recurring_payments"))
    }

    @Test fun aSweepFaultLeavesBothTheExpiredRowsAndTheirMarkersAsBefore_theRunContinues_andTheNextRunRetries() = runBlocking {
        val (old, fresh) = setUp()
        val expiredMarker = marker("expired"); val keptMarker = marker("kept")
        assertNotNull(expiredMarker)
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER no_null BEFORE UPDATE ON mio_recurring_payments BEGIN SELECT RAISE(ABORT, 'storage failure'); END")
        val before = count("SELECT COUNT(*) FROM notifications")
        Retention(db, settings, notifications, mio).run()                          // must not throw (OQ-6 a)
        assertTrue("the expired row was NOT removed: its marker could not be nulled", rowExists(old))
        assertEquals(before, count("SELECT COUNT(*) FROM notifications"))
        assertEquals("its marker stays as before", expiredMarker, marker("expired"))
        assertEquals(keptMarker, marker("kept"))
        // Negative control: the same run without the fault removes it and nulls the marker together.
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER no_null")
        Retention(db, settings, notifications, mio).run()
        assertTrue(!rowExists(old)); assertTrue(rowExists(fresh))
        assertNull(marker("expired")); assertEquals(keptMarker, marker("kept"))
        assertEquals(1L, count("SELECT COUNT(*) FROM mio_recurring")); assertEquals(2L, count("SELECT COUNT(*) FROM mio_recurring_payments"))
    }

    @Test fun aRemovalFaultAlsoLeavesTheMarkersAsBefore() = runBlocking {
        val (old, _) = setUp()
        val expiredMarker = marker("expired")
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER no_prune BEFORE DELETE ON notifications BEGIN SELECT RAISE(ABORT, 'storage failure'); END")
        Retention(db, settings, notifications, mio).run()
        assertTrue(rowExists(old)); assertEquals(expiredMarker, marker("expired"))
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER no_prune")
        Retention(db, settings, notifications, mio).run()
        assertTrue(!rowExists(old)); assertNull(marker("expired"))
    }

    @Test fun theLaterRetentionStepsStillRunAfterAFault() = runBlocking {
        setUp()
        val ended = System.currentTimeMillis() - 40 * day
        // A blind period that ended 40 days ago: a later step of the same run (30 days rolling) removes it.
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO blind_periods (id, start, `end`, reason, notified, noticeSeen, noticeDismissed, suppressed) VALUES (7, ${ended - 500}, $ended, 'UNEXPLAINED', 0, 0, 0, 0)")
        assertEquals("sanity", 1L, count("SELECT COUNT(*) FROM blind_periods"))
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER no_null BEFORE UPDATE ON mio_recurring_payments BEGIN SELECT RAISE(ABORT, 'storage failure'); END")
        Retention(db, settings, notifications, mio).run()
        assertEquals("the run went on past the contained fault", 0L, count("SELECT COUNT(*) FROM blind_periods"))
    }
}
