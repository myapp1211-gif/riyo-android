package com.riyo.app.rt1

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.UsageDayEntity
import com.riyo.app.data.local.UsageSessionEntity
import com.riyo.app.data.prefs.BehaviourPrefs
import com.riyo.app.data.prefs.BehaviourSettings
import com.riyo.app.data.repository.BehaviourRepository
import com.riyo.app.data.repository.CollectResult
import com.riyo.app.data.repository.UsageSource
import com.riyo.app.data.repository.UsageSourceUnavailable
import com.riyo.app.domain.behaviour.RawUsageEvent
import com.riyo.app.domain.behaviour.UsageKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * U1 (A6 / F-3): the failed-read path, on its own. A read Android cannot answer (the source throws UsageSourceUnavailable,
 * as AndroidUsageSource does) is FAILED: nothing is written or deleted, and the cursor and the measurement version stay, so
 * the stretch stays unmeasured (never zero use, never quiet) and the next read recovers it. Also A6's other path: a lost
 * gap where Android returns nothing writes no row and leaves the cursor.
 *
 * Fixed clock, zone Asia/Kolkata, "today" = 2026-09-30. Real Room (in memory) under Robolectric, fake source, fake prefs.
 * Synthetic package names only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class U1FailedReadTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 9, 30)
    private fun at(h: Int, m: Int = 0, d: LocalDate = today) = ZonedDateTime.of(d.atTime(h, m), zone).toInstant().toEpochMilli()

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java)
        .allowMainThreadQueries().build()
    @After fun tearDown() = db.close()

    private class FakePrefs(var s: BehaviourSettings) : BehaviourPrefs {
        override suspend fun behaviour() = s
        override suspend fun saveProgress(cursor: Long, firstMeasuredAt: Long?, lastCollectedAt: Long) {
            s = s.copy(cursor = cursor, firstMeasuredAt = firstMeasuredAt, lastCollectedAt = lastCollectedAt)
        }
        override suspend fun resetProgress() { s = s.copy(cursor = null, firstMeasuredAt = null, lastCollectedAt = null) }
        override suspend fun saveMeasurementVersion(v: Int) { s = s.copy(measurementVersion = v) }
    }

    /** Android's records; a read for which [failing] says true cannot be answered (the platform fails). */
    private class FakeSource(val events: MutableList<RawUsageEvent> = mutableListOf()) : UsageSource {
        var failing: (Long, Long) -> Boolean = { _, _ -> false }
        var queries = 0
        override fun hasAccess() = true
        override fun events(from: Long, to: Long): List<RawUsageEvent> {
            queries++
            if (failing(from, to)) throw UsageSourceUnavailable("synthetic: the platform could not answer")
            return events.filter { it.ts in from until to }
        }
    }

    private val source = FakeSource()
    private var now = at(12, 0)

    private fun use(pkg: String, from: Long, to: Long) {
        source.events += RawUsageEvent(from, pkg, UsageKind.RESUMED, "Main")
        source.events += RawUsageEvent(to, pkg, UsageKind.PAUSED, "Main")
    }

    /** Measured this morning up to 09:00: today's partial row from 00:00, one stored session, the cursor at 09:00. */
    private suspend fun measuredMorning(version: Int = BehaviourRepository.MEASUREMENT_VERSION): FakePrefs {
        val cursor = at(9, 0)
        db.usage().upsertDay(UsageDayEntity(today.toString(), 20 * 60_000L, 1, 0, measuredFrom = at(0, 0), complete = false, updatedAt = cursor))
        db.usage().insertSessions(listOf(UsageSessionEntity(packageName = "synthetic.app.one", start = at(8, 0), end = at(8, 20), kind = BehaviourRepository.KIND_APP)))
        return FakePrefs(BehaviourSettings(enabled = true, cursor = cursor, firstMeasuredAt = at(0, 0), lastCollectedAt = cursor, measurementVersion = version))
    }

    /** Everything collection can write: day rows, stored sessions (all kinds), per-app days and rollups. */
    private suspend fun stored(): List<Any> = listOf(
        db.usage().getDays(),
        db.usage().sessionsBetween(0, Long.MAX_VALUE),
        db.usage().appDaysSince("0000-01-01"),
        db.usage().getBehaviourDays(),
    )

    @Test fun aFailedReadIsFailedWritesNothingAndTheNextReadRecoversIt() = runBlocking {
        val prefs = measuredMorning()
        val repo = BehaviourRepository(db, prefs, source, zone = { zone }, clock = { now })
        use("synthetic.app.two", at(10, 0), at(10, 30))                          // Android holds it, but cannot answer now
        source.failing = { _, _ -> true }
        val settings = prefs.s
        val before = stored()

        assertEquals(CollectResult.FAILED, repo.collect())
        assertEquals("the cursor, where measurement began, the last collection and the version are unchanged", settings, prefs.s)
        assertEquals("no row, session, per-app day or rollup was written or deleted", before, stored())
        val row = db.usage().getDays().single()
        assertFalse("today is not claimed as measured past where it was", row.complete)
        assertEquals(at(9, 0), row.updatedAt)

        // The platform answers again: the next read starts at the unchanged cursor and recovers the whole stretch.
        source.failing = { _, _ -> false }
        now = at(12, 5)
        assertEquals(CollectResult.COLLECTED, repo.collect())
        val d = db.usage().getDays().single { it.day == today.toString() }
        assertEquals("the morning's 20 minutes and the 30 minutes read late", 50 * 60_000L, d.screenTimeMs)
        assertEquals(now, d.updatedAt)
        assertEquals(now, prefs.s.cursor)
    }

    @Test fun aFailedReadDuringARebuildDeletesNothingAndKeepsTheOldVersion() = runBlocking {
        val prefs = measuredMorning(version = 1)                                   // older rules: this run would rebuild
        val repo = BehaviourRepository(db, prefs, source, zone = { zone }, clock = { now })
        source.failing = { _, _ -> true }
        val settings = prefs.s
        val before = stored()

        assertEquals(CollectResult.FAILED, repo.collect())
        assertEquals("the version stays 1, so the rebuild runs in full on a later read", settings, prefs.s)
        assertEquals("the rebuild deleted nothing", before, stored())
    }

    @Test fun aFailedScreenBackReadDuringTheV3UpgradeWritesNothing() = runBlocking {
        val prefs = measuredMorning(version = 2)                                   // v3 reads screen periods back first
        val repo = BehaviourRepository(db, prefs, source, zone = { zone }, clock = { now })
        source.failing = { _, to -> to <= at(9, 0) }                               // only the back-read (it ends at the cursor) fails
        val settings = prefs.s
        val before = stored()

        assertEquals(CollectResult.FAILED, repo.collect())
        assertEquals("the main read was never reached", 1, source.queries)
        assertEquals(settings, prefs.s)
        assertEquals(before, stored())
    }

    @Test fun aLostGapWhereAndroidReturnsNothingWritesNoRowAndLeavesTheCursor() = runBlocking {
        val cursor = at(12, 0, today.minusDays(12))                                // older than the week Android keeps
        val prefs = FakePrefs(BehaviourSettings(enabled = true, cursor = cursor, firstMeasuredAt = at(0, 0, today.minusDays(30)),
            lastCollectedAt = cursor, measurementVersion = 4))
        val repo = BehaviourRepository(db, prefs, source, zone = { zone }, clock = { now })
        val settings = prefs.s

        // Android answered (an empty list), but its records no longer reach the gap and nothing happened since.
        assertEquals(CollectResult.COLLECTED, repo.collect())
        assertEquals("nothing is measured yet: the cursor and the version stay", settings, prefs.s)
        assertTrue("no day row, so no zero-use days over the gap", db.usage().getDays().isEmpty())
        assertTrue("no rollup", db.usage().getBehaviourDays().isEmpty())
        assertEquals(0, db.usage().sessionCount())
    }
}
