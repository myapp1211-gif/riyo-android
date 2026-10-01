package com.riyo.app.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.MigrationTest.Companion.count
import com.riyo.app.data.local.RiyoDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** v14 → v15 adds Health Connect fields to life_days; every stored day keeps what it had. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HealthMigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)

    @Test fun v14ToV15KeepsEveryDay() {
        val name = "v15-migration.db"
        helper.createDatabase(name, 14).use { d ->
            d.execSQL("INSERT INTO life_days (day, coverage, restMs, steps, domainMinutes, updatedAt) VALUES ('2026-09-29', 1.0, 25200000, 4200, '', 5)")
        }
        helper.runMigrationsAndValidate(name, 15, true, RiyoDatabase.MIGRATION_14_15).use { d ->
            assertEquals(1, d.count("life_days"))
            d.query("SELECT restMs, steps, restMeasured, exerciseMin FROM life_days").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(25_200_000L, c.getLong(0)); assertEquals(4200, c.getInt(1))
                assertEquals("an old estimate is not a measured sleep", 0, c.getInt(2)); assertTrue(c.isNull(3))
            }
        }
    }
}
