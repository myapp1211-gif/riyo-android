package com.riyo.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.BehaviourPrefs
import com.riyo.app.data.prefs.BehaviourSettings
import com.riyo.app.data.repository.BehaviourRepository
import com.riyo.app.data.repository.CollectResult
import com.riyo.app.data.repository.UsageSource
import com.riyo.app.domain.behaviour.RawUsageEvent
import com.riyo.app.domain.behaviour.UsageKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** The measurement pipeline on a real (in-memory) database with a fake Android source. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BehaviourRepositoryTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 9, 30)
    private fun at(h: Int, m: Int = 0, d: LocalDate = today) = ZonedDateTime.of(d.atTime(h, m), zone).toInstant().toEpochMilli()

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java)
        .allowMainThreadQueries().build()
    @After fun tearDown() = db.close()

    private class FakePrefs(var s: BehaviourSettings = BehaviourSettings(enabled = true)) : BehaviourPrefs {
        override suspend fun behaviour() = s
        override suspend fun saveProgress(cursor: Long, firstMeasuredAt: Long?, lastCollectedAt: Long) {
            s = s.copy(cursor = cursor, firstMeasuredAt = firstMeasuredAt, lastCollectedAt = lastCollectedAt)
        }
        override suspend fun resetProgress() { s = s.copy(cursor = null, firstMeasuredAt = null, lastCollectedAt = null) }
        override suspend fun saveMeasurementVersion(v: Int) { s = s.copy(measurementVersion = v) }
    }

    private class FakeSource(var access: Boolean = true, val events: MutableList<RawUsageEvent> = mutableListOf()) : UsageSource {
        var queries = 0
        override fun hasAccess() = access
        override fun events(from: Long, to: Long): List<RawUsageEvent> { queries++; return events.filter { it.ts in from until to } }
    }

    private val prefs = FakePrefs()
    private val source = FakeSource()
    private var now = at(12)
    private val repo = BehaviourRepository(db, prefs, source, zone = { zone }, clock = { now })

    private fun use(pkg: String, fromH: Int, fromM: Int, toH: Int, toM: Int, d: LocalDate = today) {
        source.events += RawUsageEvent(at(fromH, fromM, d), pkg, UsageKind.RESUMED, "Main")
        source.events += RawUsageEvent(at(toH, toM, d), pkg, UsageKind.PAUSED, "Main")
    }

    @Test fun disabledMeansNothingIsMeasured() = runBlocking {
        prefs.s = BehaviourSettings(enabled = false)
        use("wa", 9, 0, 9, 30)
        assertEquals(CollectResult.DISABLED, repo.collect())
        assertEquals(0, source.queries)
        assertTrue(repo.observeDays().first().isEmpty())
    }

    @Test fun noAccessMeansUnavailableNotZero() = runBlocking {
        source.access = false
        assertEquals(CollectResult.NO_ACCESS, repo.collect())
        assertTrue(repo.observeDays().first().isEmpty())                    // no fake zero day
    }

    @Test fun collectsScreenTimeSessionsAndApps() = runBlocking {
        source.events += RawUsageEvent(at(0, 1, today.minusDays(1)), "", UsageKind.UNLOCK)   // Android's history reaches back to yesterday
        use("wa", 9, 0, 9, 30)
        use("yt", 10, 0, 10, 45)
        use("wa", 11, 0, 11, 10)
        assertEquals(CollectResult.COLLECTED, repo.collect())
        val d = repo.observeDays().first().single { it.day == today }
        assertEquals(85 * 60_000L, d.screenTimeMs)
        assertEquals(3, d.sessions)
        assertFalse(d.complete)                                              // today is still running
        val apps = repo.observeApps(today).first()
        assertEquals(listOf("yt" to 45 * 60_000L, "wa" to 40 * 60_000L), apps.map { it.packageName to it.foregroundMs })
        // Yesterday was measured from its first minute: a partial day (measurement began at 00:01).
        assertFalse(repo.observeDays().first().single { it.day == today.minusDays(1) }.complete)
    }

    @Test fun collectingAgainNeverDoubleCounts() = runBlocking {
        use("wa", 9, 0, 9, 30)
        source.events += RawUsageEvent(at(11, 50), "insta", UsageKind.RESUMED, "Main")          // still open at noon
        repo.collect()
        val first = repo.observeDays().first().single { it.day == today }
        assertEquals(40 * 60_000L, first.screenTimeMs)                                             // 30 + 10 provisional
        now = at(12, 30)
        source.events += RawUsageEvent(at(12, 20), "insta", UsageKind.PAUSED, "Main")
        repo.collect(); repo.collect()
        val again = repo.observeDays().first().single { it.day == today }
        assertEquals(60 * 60_000L, again.screenTimeMs)                                             // 30 + 30, once
        assertEquals(2, again.sessions)
        assertEquals(2, repo.storedSessionCount())
    }

    @Test fun completeDaysNeedMeasurementFromMidnight() = runBlocking {
        source.events += RawUsageEvent(at(23, 0, today.minusDays(3)), "", UsageKind.UNLOCK)
        use("wa", 9, 0, 9, 30, today.minusDays(2))
        repo.collect()
        val days = repo.observeDays().first().associateBy { it.day }
        assertFalse(days.getValue(today.minusDays(3)).complete)                // began at 23:00
        assertTrue(days.getValue(today.minusDays(2)).complete)
        assertEquals(30 * 60_000L, days.getValue(today.minusDays(2)).screenTimeMs)
        assertNull(days[today.minusDays(5)])                                   // before any event: no row at all
    }

    @Test fun perAppOffKeepsOnlyTotals() = runBlocking {
        prefs.s = prefs.s.copy(perAppDetail = false)
        use("wa", 9, 0, 9, 30)
        repo.collect()
        assertTrue(repo.observeApps(today).first().isEmpty())
        assertEquals(30 * 60_000L, repo.observeDays().first().single { it.day == today }.screenTimeMs)
    }

    @Test fun historyOffKeepsOnlyTwoDays() = runBlocking {
        source.events += RawUsageEvent(at(0, 0, today.minusDays(5)) - 60_000, "", UsageKind.UNLOCK)
        use("wa", 9, 0, 9, 30, today.minusDays(4))
        use("wa", 9, 0, 9, 30)
        prefs.s = prefs.s.copy(keepHistory = false)
        repo.collect()
        assertTrue(repo.observeDays().first().all { it.day >= today.minusDays(1) })
    }

    @Test fun clearHistoryEmptiesEverythingAndStartsFresh() = runBlocking {
        use("wa", 9, 0, 9, 30)
        repo.collect()
        repo.clearHistory()
        assertTrue(repo.observeDays().first().isEmpty())
        assertEquals(0, repo.storedSessionCount())
        assertNull(prefs.s.cursor)
        assertNull(prefs.s.firstMeasuredAt)
    }

    @Test fun olderMeasurementRulesAreRebuiltFromAndroidRecords() = runBlocking {
        use("wa", 9, 0, 9, 30)
        prefs.s = prefs.s.copy(measurementVersion = 1, cursor = at(11), firstMeasuredAt = at(8))    // data from older rules
        db.usage().insertSessions(listOf(com.riyo.app.data.local.UsageSessionEntity(packageName = "wa", start = at(9), end = at(9, 5), kind = "APP")))
        repo.collect()
        assertEquals(BehaviourRepository.MEASUREMENT_VERSION, prefs.s.measurementVersion)
        assertEquals(30 * 60_000L, repo.observeDays().first().single { it.day == today }.screenTimeMs)   // rebuilt, not 5 min
        assertEquals(1, repo.storedSessionCount())
    }

    @Test fun permissionRevokedThenRestoredCatchesUp() = runBlocking {
        use("wa", 9, 0, 9, 30)
        repo.collect()
        source.access = false
        now = at(15)
        use("yt", 13, 0, 13, 20)                                               // Android records it anyway
        // GQ-21 a (RGR-4): Riyo Core's record of the switch-off (sampled at 12:30) and of the switch-on (sampled at 15:00).
        db.evidence().insertTransition(com.riyo.app.data.local.CoverageTransitionEntity(domain = com.riyo.app.evidence.Domain.FIO.name,
            source = com.riyo.app.evidence.CoverageRules.SOURCE_USAGE, at = at(12, 30), permitted = false, reason = "not_permitted", retention = "USAGE_SESSIONS", expiresAt = null))
        assertEquals(CollectResult.NO_ACCESS, repo.collect())
        source.access = true
        db.evidence().insertTransition(com.riyo.app.data.local.CoverageTransitionEntity(domain = com.riyo.app.evidence.Domain.FIO.name,
            source = com.riyo.app.evidence.CoverageRules.SOURCE_USAGE, at = at(15), permitted = true, reason = "permitted", retention = "USAGE_SESSIONS", expiresAt = null))
        repo.collect()
        // The use recorded while access was off is not counted (30, not 50 minutes), and the day is not measured across that stretch.
        assertEquals(30 * 60_000L, repo.observeDays().first().single { it.day == today }.screenTimeMs)
        val row = db.usage().getDays().single { it.day == today.toString() }
        assertFalse(row.complete)
        assertEquals(at(12, 30), row.updatedAt)                                // measured only up to the recorded switch-off
    }
}
