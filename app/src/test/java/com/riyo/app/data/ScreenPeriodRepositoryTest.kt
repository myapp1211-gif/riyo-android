package com.riyo.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.UsageSessionEntity
import com.riyo.app.data.prefs.BehaviourPrefs
import com.riyo.app.data.prefs.BehaviourSettings
import com.riyo.app.data.repository.BehaviourRepository
import com.riyo.app.data.repository.UsageSource
import com.riyo.app.domain.behaviour.RawUsageEvent
import com.riyo.app.domain.behaviour.ScreenPeriod
import com.riyo.app.domain.behaviour.UsageKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** V2: screen-on periods are stored (no schema change) and the v2 → v3 upgrade keeps existing days. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScreenPeriodRepositoryTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 9, 30)
    private fun at(h: Int, m: Int = 0) = ZonedDateTime.of(today.atTime(h, m), zone).toInstant().toEpochMilli()

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java)
        .allowMainThreadQueries().build()
    @After fun tearDown() = db.close()

    private class Prefs(var s: BehaviourSettings = BehaviourSettings(enabled = true)) : BehaviourPrefs {
        override suspend fun behaviour() = s
        override suspend fun saveProgress(cursor: Long, firstMeasuredAt: Long?, lastCollectedAt: Long) {
            s = s.copy(cursor = cursor, firstMeasuredAt = firstMeasuredAt, lastCollectedAt = lastCollectedAt)
        }
        override suspend fun resetProgress() { s = s.copy(cursor = null, firstMeasuredAt = null, lastCollectedAt = null) }
        override suspend fun saveMeasurementVersion(v: Int) { s = s.copy(measurementVersion = v) }
    }

    private val events = mutableListOf<RawUsageEvent>()
    private val source = object : UsageSource {
        override fun hasAccess() = true
        override fun events(from: Long, to: Long) = events.filter { it.ts in from until to }
    }
    private val prefs = Prefs()
    private var now = at(12)
    private val repo = BehaviourRepository(db, prefs, source, zone = { zone }, clock = { now })

    private fun screen(h: Int, m: Int, h2: Int, m2: Int, unlock: Boolean = true) {
        events += RawUsageEvent(at(h, m), "android", UsageKind.SCREEN_ON)
        if (unlock) events += RawUsageEvent(at(h, m) + 1_000, "", UsageKind.UNLOCK)
        events += RawUsageEvent(at(h2, m2), "android", UsageKind.SCREEN_OFF)
    }

    @Test fun screenPeriodsAreStoredWithoutDuplicates() = runBlocking {
        screen(9, 0, 9, 10)
        events += RawUsageEvent(at(11, 50), "android", UsageKind.SCREEN_ON)               // still on at collection
        repo.collect()
        assertEquals(listOf(ScreenPeriod(at(9), at(9, 10))), repo.checks(at(0), now).second)
        events += RawUsageEvent(at(12, 5), "android", UsageKind.SCREEN_OFF)
        now = at(13)
        repo.collect()
        repo.collect()
        assertEquals(listOf(ScreenPeriod(at(9), at(9, 10)), ScreenPeriod(at(11, 50), at(12, 5))), repo.checks(at(0), now).second)
        assertEquals(1, repo.checks(at(0), now).first.size)
    }

    @Test fun upgradeFromV2AddsScreensAndKeepsDays() = runBlocking {
        screen(9, 0, 9, 10)
        // Measured by 0.9.x: app sessions and the day are stored, no screen periods.
        db.usage().insertSessions(listOf(UsageSessionEntity(packageName = "wa", start = at(9, 1), end = at(9, 9), kind = "APP")))
        db.usage().upsertDay(com.riyo.app.data.local.UsageDayEntity(today.toString(), 8 * 60_000L, 1, 1, at(0), false, at(11)))
        prefs.s = prefs.s.copy(measurementVersion = 2, cursor = at(11), firstMeasuredAt = at(0))
        repo.collect()
        assertEquals(BehaviourRepository.MEASUREMENT_VERSION, prefs.s.measurementVersion)
        assertEquals(listOf(ScreenPeriod(at(9), at(9, 10))), repo.checks(at(0), now).second)
        assertEquals(8 * 60_000L, repo.observeDays().first().single().screenTimeMs)       // not wiped, not changed
        assertEquals(1, repo.sessions(at(0), now).size)
    }
}
