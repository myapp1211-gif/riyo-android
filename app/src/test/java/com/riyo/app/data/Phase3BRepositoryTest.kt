package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.MigrationTest.Companion.count
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.BehaviourPrefs
import com.riyo.app.data.prefs.BehaviourSettings
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.BehaviourRepository
import com.riyo.app.data.repository.UsageSource
import com.riyo.app.domain.behaviour.ModeHistory
import com.riyo.app.domain.behaviour.ModePeriod
import com.riyo.app.domain.behaviour.RawUsageEvent
import com.riyo.app.domain.behaviour.UsageKind
import com.riyo.app.domain.model.AttentionMode
import kotlinx.coroutines.flow.first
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
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Phase 3B storage: rollups are stored, cleared and upgraded into; mode history; v8 → v9 keeps everything. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase3BRepositoryTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 9, 30)
    private fun at(h: Int, m: Int = 0) = ZonedDateTime.of(today.atTime(h, m), zone).toInstant().toEpochMilli()

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java)
        .allowMainThreadQueries().build()
    @After fun tearDown() = db.close()

    @get:Rule val tmp = TemporaryFolder()
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)

    private class Prefs(var s: BehaviourSettings = BehaviourSettings(enabled = true), var modes: ModeHistory? = null) : BehaviourPrefs {
        override suspend fun behaviour() = s
        override suspend fun saveProgress(cursor: Long, firstMeasuredAt: Long?, lastCollectedAt: Long) {
            s = s.copy(cursor = cursor, firstMeasuredAt = firstMeasuredAt, lastCollectedAt = lastCollectedAt)
        }
        override suspend fun resetProgress() { s = s.copy(cursor = null, firstMeasuredAt = null, lastCollectedAt = null) }
        override suspend fun saveMeasurementVersion(v: Int) { s = s.copy(measurementVersion = v) }
        override suspend fun modeHistory(now: Long) = modes
    }

    private val events = mutableListOf<RawUsageEvent>()
    private val source = object : UsageSource {
        override fun hasAccess() = true
        override fun events(from: Long, to: Long) = events.filter { it.ts in from until to }
    }
    private val prefs = Prefs()
    private var now = at(23)
    private val repo = BehaviourRepository(db, prefs, source, zone = { zone }, clock = { now })

    private fun use(pkg: String, h: Int, m: Int, h2: Int, m2: Int) {
        events += RawUsageEvent(at(h, m), "android", UsageKind.SCREEN_ON)
        events += RawUsageEvent(at(h, m) + 500, "", UsageKind.UNLOCK)
        events += RawUsageEvent(at(h, m) + 1000, pkg, UsageKind.RESUMED, "Main")
        events += RawUsageEvent(at(h2, m2), pkg, UsageKind.PAUSED, "Main")
        events += RawUsageEvent(at(h2, m2) + 500, "android", UsageKind.SCREEN_OFF)
    }

    @Test fun collectionStoresTheDaysRollup() = runBlocking {
        use("wa", 9, 0, 9, 30); use("chrome", 20, 0, 20, 5); use("wa", 20, 6, 20, 7)
        prefs.modes = ModeHistory(at(0), listOf(ModePeriod("FOCUS", at(8), at(10)), ModePeriod("NORMAL", at(10), now)))
        repo.collect()
        val r = repo.observeRollups().first().single()
        assertEquals(today, r.day)
        assertEquals(3, r.unlocks); assertEquals(3, r.checks)
        assertEquals(30, r.hourScreenMin[9])                                                // 9:00:01 to 9:30, rounded
        assertEquals(30 * 60_000L - 1000, r.longestMs)
        assertEquals(2 * 3_600_000L, r.focusMs); assertEquals(1, r.focusChecks)
        assertNull(r.linked)                                                                // notification analysis is off
    }

    @Test fun clearHistoryAlsoClearsRollups() = runBlocking {
        use("wa", 9, 0, 9, 30)
        repo.collect()
        repo.clearHistory()
        assertTrue(repo.rollups().isEmpty())
    }

    @Test fun upgradeFromV3BuildsRollupsForKeptDays() = runBlocking {
        use("wa", 9, 0, 9, 30)
        prefs.s = prefs.s.copy(measurementVersion = 3)
        repo.collect()
        assertEquals(BehaviourRepository.MEASUREMENT_VERSION, prefs.s.measurementVersion)
        assertNotNull(repo.rollups().singleOrNull { it.day == today })
    }

    @Test fun modeHistoryRecordsEveryChange() = runBlocking {
        val store = PreferenceDataStoreFactory.create { tmp.newFile("prefs.preferences_pb") }
        val settings = SettingsRepository(ApplicationProvider.getApplicationContext(), store)
        settings.startModeHistory(at(8))
        settings.setMode(AttentionMode.FOCUS, at(9))
        settings.setMode(AttentionMode.NORMAL, at(10, 30))
        val h = settings.modeHistory(at(12))!!
        assertEquals(at(8), h.coveredFrom)
        assertEquals(listOf(ModePeriod("NORMAL", at(8), at(9)), ModePeriod("FOCUS", at(9), at(10, 30)), ModePeriod("NORMAL", at(10, 30), at(12))), h.periods)
    }

    @Test fun v8ToV9AddsRollupsAndKeepsEverything() {
        val name = "v9-migration.db"
        helper.createDatabase(name, 8).use { db ->
            db.execSQL("INSERT INTO usage_days (day, screenTimeMs, sessions, unlocks, measuredFrom, complete, updatedAt) VALUES ('2026-09-29', 1000, 2, 3, 0, 1, 5)")
            db.execSQL("INSERT INTO usage_sessions (packageName, start, `end`, kind) VALUES ('wa', 1, 2, 'APP')")
        }
        helper.runMigrationsAndValidate(name, 9, true, RiyoDatabase.MIGRATION_8_9).use { db ->
            assertEquals(1, db.count("usage_days"))
            assertEquals(1, db.count("usage_sessions"))
            assertEquals(0, db.count("behaviour_days"))
        }
    }
}
