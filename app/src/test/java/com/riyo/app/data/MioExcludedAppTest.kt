package com.riyo.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.MioRecurringEntity
import com.riyo.app.data.local.MioRecurringPaymentEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.repository.MioRecurringIngest
import com.riyo.app.data.repository.MioRecurringRepository
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.domain.mio.recurring.RecurringTestKit
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Mio MB-1, N-4 (signed M3 DM-1; M3 section 9 test 3): the rows of an app the owner excluded ("Don't collect") never reach Mio's gate.
 * A post from an excluded app is not stored, so the hook never runs for it; adding the rule removes the app's stored rows, so neither
 * the hook nor reconcile can see them. The owner's A22 records and entries are not touched by the rule. Synthetic content only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MioExcludedAppTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db by lazy { Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build() }
    private val zone = RecurringTestKit.zone
    private val mio by lazy { MioRecurringRepository(db, RecurringTestKit.CFG, zone) }
    private val notifications by lazy { NotificationRepository(db, settings = { RiyoSettings() }) }
    private val day = LocalDate.of(2026, 11, 23)

    @After fun close() { runCatching { db.close() } }

    private fun count(table: String) = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM `$table`").use { it.moveToFirst(); it.getLong(0) }
    private fun at(d: LocalDate) = d.atTime(11, 0).atZone(zone).toInstant().toEpochMilli()
    private fun paid(key: String, pkg: String, d: LocalDate) = RawNotification(key, pkg, "PhonePe", "PhonePe", "Paid Rs 499 to Streamflix", postedAt = at(d))

    private fun keepStreamflix() = runBlocking {
        val dao = db.mioRecurring()
        dao.insertRecord(MioRecurringEntity("r1", "Streamflix", "streamflix", true, "UNKNOWN", null, null, "INR", 49_900L, "MONTHLY", "INFERRED", "ACTIVE",
            "2026-10-23", null, "CONFIRMED", "USER_CONFIRMED", "2026-08-23", "2026-10-23"))
        listOf("2026-08-23", "2026-09-23", "2026-10-23").forEachIndexed { i, d ->
            dao.insertPayment(MioRecurringPaymentEntity("p$i", "r1", d, 49_900L, "CYCLE", false, null, "OBSERVED"))
        }
    }

    @Test fun aPostFromAnExcludedAppIsNotStoredAndNeverReachesTheGate() = runBlocking {
        keepStreamflix()
        var hooks = 0
        val ingest = MioRecurringIngest(mio, { f, t -> notifications.rowsBetween(f, t) }) { day }
        notifications.onRowStored = { id, postedAt -> hooks++; runBlocking { ingest.onStored(id, postedAt) } }
        // Negative control: the same post from an app that is collected is stored and attaches.
        assertNotNull(notifications.ingest(paid("collected", "com.phonepe.app", day)))
        assertEquals(1, hooks); assertEquals(4L, count("mio_recurring_payments"))
        notifications.addRule(RuleScope.APP, RuleAction.EXCLUDE, "Pay app", packageName = "com.google.android.apps.nbu.paisa.user")
        assertNull("not stored", notifications.ingest(paid("excluded", "com.google.android.apps.nbu.paisa.user", day.plusMonths(1))))
        assertEquals("the hook never ran for it", 1, hooks)
        assertTrue(notifications.rowsBetween(0, Long.MAX_VALUE).none { it.packageName == "com.google.android.apps.nbu.paisa.user" })
        assertEquals(4L, count("mio_recurring_payments"))
    }

    @Test fun addingTheRuleRemovesTheAppsStoredRows_soReconcileSeesNone_andTheRecordsStay() = runBlocking {
        keepStreamflix()
        assertNotNull(notifications.ingest(paid("before", "com.phonepe.app", day)))   // stored before the rule; no hook set
        // Negative control: before the rule, reconcile finds and attaches it.
        val rowsBefore = notifications.rowsBetween(0, Long.MAX_VALUE)
        assertEquals(1, rowsBefore.size)
        notifications.addRule(RuleScope.APP, RuleAction.EXCLUDE, "PhonePe", packageName = "com.phonepe.app")
        val rowsAfter = notifications.rowsBetween(0, Long.MAX_VALUE)
        assertTrue("the excluded app's rows are gone", rowsAfter.isEmpty())
        assertEquals(0, mio.reconcile(rowsAfter, day))
        assertEquals(3L, count("mio_recurring_payments"))
        assertEquals("the rule touches no A22 record", 1L, count("mio_recurring"))
        // The control: had the row been kept, reconcile would have attached it.
        assertEquals(1, mio.reconcile(rowsBefore, day))
    }
}
