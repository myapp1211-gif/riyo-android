package com.riyo.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.MioRecurringEntity
import com.riyo.app.data.local.MioRecurringPaymentEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.repository.NotificationRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Mio MB-2 T-16 (plan R5 section 3; E-13, signed M4 DH-B, spec S-15): Delete history is ONE step. A fault on any of its five
 * tables, injected in turn as an SQLite trigger, leaves every table (the three A22 tables included) byte-unchanged and returns
 * failure; a success empties the five and leaves the A22 tables identical (K-012, G-13).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeleteHistoryOneStepTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db by lazy { Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build() }
    private val notifications by lazy { NotificationRepository(db, settings = { RiyoSettings() }) }
    private val sql get() = db.openHelper.writableDatabase

    @After fun close() { runCatching { db.close() } }

    /** The five tables Delete history clears, with the condition of each delete. */
    private val five = listOf("notifications", "reminders", "event_ledger", "source_days", "lio_candidates")
    private val a22 = listOf("mio_recurring", "mio_recurring_payments", "mio_recurring_dismissed")

    private fun dump(table: String): List<List<String?>> = sql.query("SELECT * FROM `$table` ORDER BY 1").use { c ->
        generateSequence { if (c.moveToNext()) (0 until c.columnCount).map { if (c.isNull(it)) null else c.getString(it) } else null }.toList()
    }
    private fun snapshot() = (five + a22).associateWith { dump(it) }

    /** One row in [table], with a value of its column's type in every column (source_days: a person row, which Delete history clears). */
    private fun seedRow(table: String, n: Int) {
        val cols = sql.query("PRAGMA table_info(`$table`)").use { c ->
            generateSequence { if (c.moveToNext()) c.getString(c.getColumnIndexOrThrow("name")) to c.getString(c.getColumnIndexOrThrow("type")).uppercase() else null }.toList()
        }
        val values = cols.map { (name, type) ->
            when {
                table == "source_days" && name == "isPerson" -> "1"
                type.contains("INT") -> "$n"
                type.contains("REAL") -> "$n.0"
                type.contains("BLOB") -> "x'00'"
                else -> "'t$n'"
            }
        }
        sql.execSQL("INSERT INTO `$table` (${cols.joinToString(", ") { "`${it.first}`" }}) VALUES (${values.joinToString(", ")})")
    }

    private fun seed() = runBlocking {
        sql.execSQL("PRAGMA foreign_keys = OFF")
        five.forEach { seedRow(it, 1) }
        val dao = db.mioRecurring()
        dao.insertRecord(MioRecurringEntity("r1", "Streamflix", "streamflix", true, "UNKNOWN", null, null, "INR", 49_900L, "MONTHLY", "INFERRED", "ACTIVE",
            "2026-10-23", null, "CONFIRMED", "USER_CONFIRMED", "2026-08-23", "2026-10-23"))
        dao.insertPayment(MioRecurringPaymentEntity("r1-p0", "r1", "2026-10-23", 49_900L, "CYCLE", false, null, "OBSERVED"))
        five.forEach { assertEquals("sanity: $it is seeded", 1, dump(it).size) }
    }

    @Test fun aFaultOnAnyOfTheFiveTables_changesNothingAndReturnsFailure() {
        seed()
        val before = snapshot()
        five.forEach { t ->
            sql.execSQL("CREATE TRIGGER mb2_fail_$t BEFORE DELETE ON `$t` BEGIN SELECT RAISE(ABORT, 'injected'); END")
            val ok = runBlocking { notifications.deleteAllHistory() }
            assertFalse("$t: the fault is reported as failure", ok)
            assertEquals("$t: every table, A22 included, is byte-unchanged", before, snapshot())
            sql.execSQL("DROP TRIGGER mb2_fail_$t")
        }
    }

    @Test fun aSuccessEmptiesTheFive_andLeavesTheA22TablesIdentical() {
        seed()
        val a22Before = a22.associateWith { dump(it) }
        assertTrue(runBlocking { notifications.deleteAllHistory() })
        five.forEach { assertTrue("$it is empty", dump(it).isEmpty()) }
        assertEquals(a22Before, a22.associateWith { dump(it) })
    }
}
