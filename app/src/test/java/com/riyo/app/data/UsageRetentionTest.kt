package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.UsageAppDayEntity
import com.riyo.app.data.local.UsageDayEntity
import com.riyo.app.data.local.UsageSessionEntity
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.BehaviourRepository
import com.riyo.app.data.repository.CollectResult
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.data.repository.Retention
import com.riyo.app.data.repository.UsageSource
import com.riyo.app.data.repository.toEntity
import com.riyo.app.domain.behaviour.DayRollup
import com.riyo.app.domain.behaviour.RawUsageEvent
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Contract v4 Decision 5: usage rows are physically removed by time (sessions 14 days; days, app-days and behaviour days
 * 180 days, 2 with history off; no app-days with per-app detail off) by the app-wide retention run, whether or not
 * measurement is on or Usage access is granted.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UsageRetentionTest {
    @get:Rule val tmp = TemporaryFolder()

    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 9, 30)
    private val now = ZonedDateTime.of(today.atTime(12, 0), zone).toInstant().toEpochMilli()
    private val day = BehaviourRepository.DAY_MS

    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private lateinit var db: RiyoDatabase
    private lateinit var settings: SettingsRepository

    private class FakeSource(var access: Boolean) : UsageSource {
        var queries = 0
        override fun hasAccess() = access
        override fun events(from: Long, to: Long): List<RawUsageEvent> { queries++; return emptyList() }
    }

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build()
        // A store of this test's own (never the process-wide app settings).
        settings = SettingsRepository(context, PreferenceDataStoreFactory.create { File(tmp.root, "prefs.preferences_pb") })
    }

    @After fun tearDown() = db.close()

    private fun retention() = Retention(db, settings, NotificationRepository(db, settings = { settings.current() }))

    private fun rollup(d: LocalDate) = DayRollup(d, 1, null, null, null, 0, 0, 0, 0, null, 0, 0, emptyMap(), null, null, null, null, 0,
        null, null, null, null, List(24) { 0 }, List(24) { 0 }, List(24) { 0 }, List(24) { 0 }, List(24) { 0 }, null, null).toEntity(0)

    /** Rows just either side of each boundary, plus today's. */
    private suspend fun seed() {
        val dao = db.usage()
        dao.insertSessions(listOf(
            UsageSessionEntity(packageName = "old", start = now - 15 * day, end = now - 14 * day - 60_000, kind = BehaviourRepository.KIND_APP),
            UsageSessionEntity(packageName = "kept", start = now - 14 * day, end = now - 14 * day + 60_000, kind = BehaviourRepository.KIND_APP),
            UsageSessionEntity(packageName = "", start = now - 60_000, end = now - 60_000, kind = BehaviourRepository.KIND_UNLOCK),
        ))
        for (d in listOf(today.minusDays(180), today.minusDays(179), today.minusDays(2), today.minusDays(1), today)) {
            dao.upsertDay(UsageDayEntity(d.toString(), 60_000, 1, 1, 0, true, 0))
            dao.upsertAppDays(listOf(UsageAppDayEntity(d.toString(), "wa", 60_000, 1)))
            dao.upsertBehaviourDay(rollup(d))
        }
    }

    private suspend fun sessions() = db.usage().sessionCount()
    private suspend fun days() = db.usage().getDays().map { it.day }.sorted()
    private suspend fun appDays() = db.usage().appDaysSince("0000-01-01").map { it.day }.sorted()
    private suspend fun behaviourDays() = db.usage().getBehaviourDays().map { it.day }.sorted()

    private val within180 = listOf(today.minusDays(179), today.minusDays(2), today.minusDays(1), today).map { it.toString() }
    private val lastTwo = listOf(today.minusDays(1), today).map { it.toString() }

    @Test fun measurementOffStillRemovesOldUsageRows() = runBlocking {
        settings.setBehaviourEnabled(false)
        seed()
        val source = FakeSource(access = true)
        assertEquals(CollectResult.DISABLED, BehaviourRepository(db, settings, source, zone = { zone }, clock = { now }).collect())
        assertEquals(3, sessions())                                         // collect did not run, so nothing went yet
        assertEquals(5, days().size)

        retention().run(now, zone)

        assertEquals(2, sessions())                                         // older than 14 days: gone
        assertEquals(within180, days())                                     // older than 180 days: gone
        assertEquals(within180, appDays())
        assertEquals(within180, behaviourDays())
        assertEquals(0, source.queries)                                     // retention never reads Android's records
    }

    @Test fun usageAccessRevokedStillRemovesOldUsageRows() = runBlocking {
        settings.setBehaviourEnabled(true)
        seed()
        val source = FakeSource(access = false)
        assertEquals(CollectResult.NO_ACCESS, BehaviourRepository(db, settings, source, zone = { zone }, clock = { now }).collect())
        assertEquals(3, sessions())
        assertEquals(5, days().size)

        retention().run(now, zone)

        assertEquals(2, sessions())
        assertEquals(within180, days())
        assertEquals(within180, appDays())
        assertEquals(within180, behaviourDays())
        assertEquals(0, source.queries)
    }

    @Test fun historyOffKeepsOnlyTwoDaysOnTheRetentionPath() = runBlocking {
        settings.setBehaviourEnabled(false)
        settings.setBehaviourHistory(false)
        seed()

        retention().run(now, zone)

        assertEquals(2, sessions())                                         // sessions keep their own 14 days
        assertEquals(lastTwo, days())
        assertEquals(lastTwo, appDays())
        assertEquals(lastTwo, behaviourDays())
    }

    @Test fun perAppDetailOffRemovesAllAppDaysOnTheRetentionPath() = runBlocking {
        settings.setBehaviourEnabled(false)
        settings.setBehaviourPerApp(false)
        seed()

        retention().run(now, zone)

        assertEquals(emptyList<String>(), appDays())
        assertEquals(within180, days())                                     // daily totals are kept
        assertEquals(within180, behaviourDays())
        assertEquals(2, sessions())
    }

    @Test fun nothingWithinRetentionIsRemoved() = runBlocking {
        settings.setBehaviourEnabled(false)
        seed()
        val dao = db.usage()
        dao.deleteDaysBefore(today.minusDays(179).toString()); dao.deleteAppDaysBefore(today.minusDays(179).toString())
        dao.deleteBehaviourDaysBefore(today.minusDays(179).toString()); dao.deleteSessionsBefore(now - 14 * day)

        retention().run(now, zone)
        retention().run(now, zone)                                          // idempotent

        assertEquals(2, sessions())
        assertEquals(within180, days())
        assertEquals(within180, appDays())
        assertEquals(within180, behaviourDays())
    }

    @Test fun collectStillPrunesByTheSameRule() = runBlocking {
        settings.setBehaviourEnabled(true)
        settings.saveMeasurementVersion(BehaviourRepository.MEASUREMENT_VERSION)    // current rules: no rebuild
        seed()
        assertEquals(CollectResult.COLLECTED, BehaviourRepository(db, settings, FakeSource(access = true), zone = { zone }, clock = { now }).collect())

        // collect() re-reads the last week from Android (none here), so today's unlock is replaced; the 14-day rule did the rest.
        assertEquals(listOf("kept"), db.usage().sessionsBetween(0, Long.MAX_VALUE).map { it.packageName })
        assertEquals(within180, days())
        assertEquals(within180, appDays())
        assertEquals(within180, behaviourDays())
    }
}
