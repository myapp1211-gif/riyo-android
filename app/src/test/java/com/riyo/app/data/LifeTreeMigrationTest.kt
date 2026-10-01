package com.riyo.app.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.MigrationTest.Companion.count
import com.riyo.app.data.local.LifeDayEntity
import com.riyo.app.data.local.RiyoDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Life Tree storage: v11 → v12 keeps everything; clearing Life Tree really removes it (privacy). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LifeTreeMigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build()
    @After fun tearDown() = db.close()

    @Test fun v11ToV12AddsLifeTreeAndKeepsEverything() {
        val name = "v12-migration.db"
        helper.createDatabase(name, 11).use { d ->
            d.execSQL("INSERT INTO usage_days (day, screenTimeMs, sessions, unlocks, measuredFrom, complete, updatedAt) VALUES ('2026-09-29', 1000, 2, 3, 0, 1, 5)")
            d.execSQL("INSERT INTO source_days (day, source, packageName, appName, label, isPerson, received, mattered, updatedAt) VALUES ('2026-09-29', 'a:x', 'x', 'X', 'X', 0, 3, 1, 1)")
        }
        helper.runMigrationsAndValidate(name, 12, true, RiyoDatabase.MIGRATION_11_12).use { d ->
            assertEquals(1, d.count("usage_days")); assertEquals(1, d.count("source_days"))
            assertEquals(0, d.count("life_days")); assertEquals(0, d.count("life_snapshots")); assertEquals(0, d.count("life_recognitions")); assertEquals(0, d.count("step_hours"))
        }
    }

    @Test fun clearingLifeTreeRemovesItsData() = runBlocking {
        val dao = db.life()
        dao.upsertDays(listOf(LifeDayEntity("2026-09-29", 1f, 1L, 1, 1, 1, 1, 1L, 1, 1L, 1, 1, 1L, 2L, 1L, 1L, 1L, "WORK=1", 1, 1, 100, 1, null, null, 0)))
        dao.ensureStepHour(0L); dao.addSteps(0L, 120)
        assertEquals(120, dao.stepHours(0L, 1L).single().steps)
        dao.clearDays(); dao.clearSnapshots(); dao.clearRecognitions(); dao.clearSteps()
        assertTrue(dao.days().isEmpty()); assertTrue(dao.stepHours(0L, Long.MAX_VALUE).isEmpty())
    }
}
