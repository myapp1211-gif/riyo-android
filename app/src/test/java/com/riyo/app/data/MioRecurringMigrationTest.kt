package com.riyo.app.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.LIO_STAGE1A_FROM
import com.riyo.app.data.local.LIO_STAGE1A_TO
import com.riyo.app.data.local.MIO_RECURRING_FROM
import com.riyo.app.data.local.MIO_RECURRING_TO
import com.riyo.app.data.local.RIO_CIRCLES_FROM
import com.riyo.app.data.local.RIO_CIRCLES_TO
import com.riyo.app.data.local.RIO_LABELS_FROM
import com.riyo.app.data.local.RIO_LABELS_TO
import com.riyo.app.data.local.RIYO_DB_VERSION
import com.riyo.app.data.local.RiyoDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A22 R1 (ST-97, ST-144): the migration that adds the three Mio tables. Version-agnostic: every number comes from the constants of the
 * migration (MIO_RECURRING_FROM / MIO_RECURRING_TO), so a mechanical renumber at merge needs no edit here. Framework SQLite under
 * Robolectric; the real SQLCipher migration is NOT run here (it is an androidTest on the emulator, not part of this gate).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MioRecurringMigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)

    private fun tables(d: androidx.sqlite.db.SupportSQLiteDatabase) =
        d.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name NOT IN ('room_master_table', 'android_metadata') ORDER BY name")
            .use { c -> generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList() }
    private fun count(d: androidx.sqlite.db.SupportSQLiteDatabase, t: String) = d.query("SELECT COUNT(*) FROM `$t`").use { it.moveToFirst(); it.getLong(0) }

    @Test fun theMigrationIsBuiltFromTheNamedConstantsAndTheDatabaseVersionIsTheTarget() {
        // Restated at equal strength in the B labels build (owner L2485 item 6): the Mio step ends where the B labels step begins,
        // and that step ends at the database version.
        assertEquals(RIO_LABELS_FROM, MIO_RECURRING_TO)
        // Restated at equal strength in the Lio Stage 1A build (owner's typed Stage 1A pins line, 27 Nov 2026, "because v32 adds a migration"): the B labels step ends where
        // the Lio Stage 1A step begins, and that step ends at the database version.
        assertEquals(LIO_STAGE1A_FROM, RIO_LABELS_TO)
        // Restated at equal strength in the circles build (circles phase 0 R4 section 5, under the owner's standing build delegation (Master's pin P-03); v33 adds a migration): the Lio Stage 1A step ends where the
        // circles step begins, and that step ends at the database version. (P-03)
        assertEquals(RIO_CIRCLES_FROM, LIO_STAGE1A_TO); assertEquals(RIYO_DB_VERSION, RIO_CIRCLES_TO)
        assertEquals(MIO_RECURRING_FROM, RiyoDatabase.MIGRATION_MIO_RECURRING.startVersion)
        assertEquals(MIO_RECURRING_TO, RiyoDatabase.MIGRATION_MIO_RECURRING.endVersion)
        assertTrue("one migration step", MIO_RECURRING_TO == MIO_RECURRING_FROM + 1)
        // Restated at equal strength (owner's typed MQ-1 line, 26 Nov 2026): v31 adds the B labels step after the Mio step.
        // Restated at equal strength in the Lio Stage 1A build (owner's typed Stage 1A pins line, 27 Nov 2026, "because v32 adds a migration"): the Mio step, then B labels,
        // then Lio Stage 1A, last.
        // Restated at equal strength in the circles build (circles phase 0 R4 section 5, under the owner's standing build delegation (Master's pins P-04, P-05 and P-06); v33 adds a migration): the Mio step, then B labels, then Lio Stage 1A,
        // then circles, last. (P-04, P-05, P-06)
        assertTrue(RiyoDatabase.ALL_MIGRATIONS[RiyoDatabase.ALL_MIGRATIONS.size - 4] === RiyoDatabase.MIGRATION_MIO_RECURRING)
        assertTrue(RiyoDatabase.ALL_MIGRATIONS[RiyoDatabase.ALL_MIGRATIONS.size - 3] === RiyoDatabase.MIGRATION_RIO_LABELS)
        assertTrue(RiyoDatabase.ALL_MIGRATIONS[RiyoDatabase.ALL_MIGRATIONS.size - 2] === RiyoDatabase.MIGRATION_LIO_STAGE1A)
        assertTrue(RiyoDatabase.ALL_MIGRATIONS.last() === RiyoDatabase.MIGRATION_RIO_CIRCLES)
        // consecutive: every migration starts where the previous one ended
        RiyoDatabase.ALL_MIGRATIONS.toList().zipWithNext().forEach { (a, b) -> assertEquals(a.endVersion, b.startVersion) }
    }

    @Test fun existingRowsAreKept_theThreeTablesAreNewAndEmpty_otherTablesAreUnchanged() {
        var before: List<String> = emptyList()
        helper.createDatabase("mio-recurring", MIO_RECURRING_FROM).use { d ->
            d.execSQL("INSERT INTO daily_stats (day, captured) VALUES ('2026-10-10', 5)")
            d.execSQL("INSERT INTO people (id, name, source, privacy, createdAt, updatedAt, uid) VALUES (1, 'Synthetic person', 'MANUAL', 'NORMAL', 1, 1, 'p-1')")
            before = tables(d)
        }
        helper.runMigrationsAndValidate("mio-recurring", MIO_RECURRING_TO, true, RiyoDatabase.MIGRATION_MIO_RECURRING).use { d ->
            assertEquals(1L, count(d, "daily_stats")); assertEquals(1L, count(d, "people"))
            listOf("mio_recurring", "mio_recurring_payments", "mio_recurring_dismissed").forEach { assertEquals("$it starts empty", 0L, count(d, it)) }
            assertEquals("only the three new tables", (before + listOf("mio_recurring", "mio_recurring_payments", "mio_recurring_dismissed")).sorted(), tables(d))
        }
    }

    @Test fun theUniqueKeyIndexAllowsManyNullKeysButNoDuplicateKey() {
        helper.createDatabase("mio-unique", MIO_RECURRING_FROM).close()
        helper.runMigrationsAndValidate("mio-unique", MIO_RECURRING_TO, true, RiyoDatabase.MIGRATION_MIO_RECURRING).use { d ->
            fun add(id: String, key: String?) = d.execSQL("INSERT INTO mio_recurring_payments (id, recordId, payDay, amountMinor, role, uncertain, evidenceKey, entrySource) VALUES ('$id', 'r', '2026-01-01', 100, 'CYCLE', 0, ${key?.let { "'$it'" } ?: "NULL"}, 'OBSERVED')")
            add("a", null); add("b", null); add("c", "k1")
            val dup = runCatching { add("d", "k1") }
            assertTrue("a duplicate (recordId, evidenceKey) is refused", dup.isFailure)
        }
    }
}
