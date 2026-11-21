package com.riyo.app.rt1

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.CoverageTransitionEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.UsageDayEntity
import com.riyo.app.data.local.UsageSessionEntity
import com.riyo.app.data.prefs.BehaviourPrefs
import com.riyo.app.data.prefs.BehaviourSettings
import com.riyo.app.data.repository.BehaviourRepository
import com.riyo.app.data.repository.CollectResult
import com.riyo.app.data.repository.UsageSource
import com.riyo.app.domain.behaviour.RawUsageEvent
import com.riyo.app.domain.behaviour.UsageKind
import com.riyo.app.evidence.CoverageRules
import com.riyo.app.evidence.Domain
import com.riyo.app.evidence.RetentionClass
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

/**
 * U1, S2a Q-R2-1: after a time-zone change with a lost gap, a row cut at the old zone's midnights that the new zone cannot
 * claim must not stay beside the new zone's day that now counts its minutes: no minute in two days' screen totals. The
 * superseded row goes with its per-app rows and rollup. A row whose time is only cut out by a revoked stretch (RGR-6 a)
 * stays as it is.
 *
 * Fixed clock, "today" = 2026-09-30; zones UTC and Asia/Kolkata (UTC+5:30). Real Room (in memory) under Robolectric, fake
 * source, fake prefs. A new repository is what a new app process gets. Synthetic package names only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class U1RecutDoubleCountTest {
    private val kolkata = ZoneId.of("Asia/Kolkata")
    private val utc = ZoneId.of("UTC")
    private var zone: ZoneId = utc
    private val today = LocalDate.of(2026, 9, 30)
    private fun day(n: Long) = today.minusDays(n)
    private fun at(d: LocalDate, h: Int, m: Int = 0, z: ZoneId) = ZonedDateTime.of(d.atTime(h, m), z).toInstant().toEpochMilli()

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

    private class FakeSource(val events: MutableList<RawUsageEvent> = mutableListOf()) : UsageSource {
        override fun hasAccess() = true
        override fun events(from: Long, to: Long): List<RawUsageEvent> = events.filter { it.ts in from until to }
    }

    private val source = FakeSource()
    private var now = at(today, 12, 0, utc)

    /** All app use, as instants: what the day rows must add up to, each minute once. */
    private val sessions = mutableListOf<Pair<Long, Long>>()
    private fun use(pkg: String, start: Long, end: Long) {
        source.events += RawUsageEvent(start, pkg, UsageKind.RESUMED, "Main")
        source.events += RawUsageEvent(end, pkg, UsageKind.PAUSED, "Main")
        sessions += start to end
    }
    private fun total() = sessions.sumOf { it.second - it.first }

    private fun process(prefs: FakePrefs) = BehaviourRepository(db, prefs, source, zone = { zone }, clock = { now })
    private suspend fun rows(): Map<String, UsageDayEntity> = db.usage().getDays().associateBy { it.day }
    private suspend fun totals(): Map<String, Long> = rows().mapValues { it.value.screenTimeMs }

    @Test fun anEastwardMoveAfterALostGapCountsNoMinuteInTwoDays() = runBlocking {
        val cursor = at(day(12), 12, 0, utc)                                       // a lost gap: Android's week no longer reaches it
        val prefs = FakePrefs(BehaviourSettings(enabled = true, cursor = cursor, firstMeasuredAt = at(day(30), 0, 0, utc),
            lastCollectedAt = cursor, measurementVersion = BehaviourRepository.MEASUREMENT_VERSION))
        use("synthetic.app.one", at(day(7), 21, 0, utc), at(day(7), 21, 30, utc))  // Android's records resume here: 02:30 Kolkata, D-6
        use("synthetic.app.one", at(day(3), 9, 0, utc), at(day(3), 9, 30, utc))
        use("synthetic.app.one", at(today, 9, 0, utc), at(today, 9, 30, utc))
        assertEquals(CollectResult.COLLECTED, process(prefs).collect())
        val utcD7 = rows().getValue(day(7).toString())
        assertFalse("precondition: UTC D-7 is measured only from where Android's records resume", utcD7.complete)
        assertEquals("precondition", 30 * 60_000L, utcD7.screenTimeMs)

        zone = kolkata                                                             // the phone moved east, then Riyo restarted
        now += 3_600_000L
        assertEquals(CollectResult.COLLECTED, process(prefs).collect())

        val after = totals()
        assertNull("UTC D-7's time lies in Kolkata D-6, which counts it: the old row is not kept beside it", after[day(7).toString()])
        assertEquals("Kolkata D-6 counts the resumed use", 30 * 60_000L, after[day(6).toString()])
        assertEquals("every minute in exactly one day", total(), after.values.sum())
        assertTrue("no per-app row left for the superseded day", db.usage().appDaysSince(day(7).toString()).none { it.day == day(7).toString() })
        assertTrue("no rollup left for the superseded day", db.usage().getBehaviourDays().none { it.day == day(7).toString() })
    }

    @Test fun aWestwardMoveAfterAGapStartingNearMidnightCountsNoMinuteInTwoDays() = runBlocking {
        // Measured in Kolkata until 01:00 on D-10 (19:30 UTC on D-11), then a lost gap. Stored as Kolkata cut it.
        val gapStart = at(day(10), 1, 0, kolkata)
        db.usage().upsertDay(UsageDayEntity(day(11).toString(), 30 * 60_000L, 1, 0, measuredFrom = at(day(11), 0, 0, kolkata), complete = true, updatedAt = gapStart))
        db.usage().upsertDay(UsageDayEntity(day(10).toString(), 30 * 60_000L, 1, 0, measuredFrom = at(day(10), 0, 0, kolkata), complete = false, updatedAt = gapStart))
        val stored = listOf(at(day(11), 10, 0, utc) to at(day(11), 10, 30, utc),            // Kolkata D-11, UTC D-11
            at(day(10), 0, 10, kolkata) to at(day(10), 0, 40, kolkata))                       // Kolkata D-10 just after midnight: UTC D-11
        db.usage().insertSessions(stored.map { (s, e) -> UsageSessionEntity(packageName = "synthetic.app.one", start = s, end = e, kind = BehaviourRepository.KIND_APP) })
        sessions += stored
        val prefs = FakePrefs(BehaviourSettings(enabled = true, cursor = gapStart, firstMeasuredAt = at(day(20), 0, 0, kolkata),
            lastCollectedAt = gapStart, measurementVersion = BehaviourRepository.MEASUREMENT_VERSION))
        use("synthetic.app.two", at(day(6), 9, 0, utc), at(day(6), 9, 30, utc))   // Android's records resume here
        use("synthetic.app.two", at(today, 9, 0, utc), at(today, 9, 30, utc))

        zone = utc                                                                 // the phone moved west
        assertEquals(CollectResult.COLLECTED, process(prefs).collect())

        val after = totals()
        assertEquals("UTC D-11 counts both stored sessions", 60 * 60_000L, after[day(11).toString()])
        assertNull("Kolkata D-10's time lies in UTC D-11, which counts it: the old row is not kept beside it", after[day(10).toString()])
        assertEquals("every minute in exactly one day", total(), after.values.sum())
    }

    @Test fun aRowOnlyCutOutByARevokedStretchStaysAsItIs() = runBlocking {
        // RGR-6 a: a row stored before S2b for a day wholly inside a recorded off stretch is left as it is (this is not a
        // row cut in another zone, so Q-R2-1 does not touch it).
        zone = kolkata
        now = at(today, 12, 0, kolkata)
        val cursor = at(day(1), 7, 0, kolkata)
        val old = UsageDayEntity(day(3).toString(), 30 * 60_000L, 1, 0, measuredFrom = at(day(3), 0, 0, kolkata), complete = true, updatedAt = cursor)
        db.usage().upsertDay(old)
        db.usage().insertSessions(listOf(UsageSessionEntity(packageName = "synthetic.app.one", start = at(day(3), 10, 0, kolkata),
            end = at(day(3), 10, 30, kolkata), kind = BehaviourRepository.KIND_APP)))
        listOf(Triple(at(day(10), 0, 0, kolkata), true, "phase2_start"), Triple(at(day(4), 18, 0, kolkata), false, "not_permitted"),
            Triple(at(day(1), 6, 0, kolkata), true, "permitted")).forEach { (t, permitted, reason) ->
            db.evidence().insertTransition(CoverageTransitionEntity(domain = Domain.FIO.name, source = CoverageRules.SOURCE_USAGE, at = t,
                permitted = permitted, reason = reason, retention = RetentionClass.USAGE_SESSIONS.name, expiresAt = null))
        }
        val prefs = FakePrefs(BehaviourSettings(enabled = true, cursor = cursor, firstMeasuredAt = at(day(10), 0, 0, kolkata),
            lastCollectedAt = cursor, measurementVersion = BehaviourRepository.MEASUREMENT_VERSION))
        use("synthetic.app.two", at(today, 9, 0, kolkata), at(today, 9, 30, kolkata))

        assertEquals(CollectResult.COLLECTED, process(prefs).collect())
        assertEquals("the old row is neither rewritten nor removed", old, rows()[day(3).toString()])
    }

    // ------------------------------------------------------------------ U1 round 2, F-B (OQ-1 keep): unbacked minutes stay

    @Test fun aSupersededRowWhoseMinutesCameFromAnAppStillOpenBeforeALostGapIsKept() = runBlocking {
        // Kolkata, last collection at D-10 01:00 K with an app open since 00:30 K: the D-10 row counts those 30 minutes up to
        // the collection, but an open app is never stored, and after the lost gap Android no longer returns it.
        val lastCollect = at(day(10), 1, 0, kolkata)
        db.usage().upsertDay(UsageDayEntity(day(11).toString(), 30 * 60_000L, 1, 0, measuredFrom = at(day(11), 0, 0, kolkata), complete = true, updatedAt = lastCollect))
        val unbacked = UsageDayEntity(day(10).toString(), 30 * 60_000L, 1, 0, measuredFrom = at(day(10), 0, 0, kolkata), complete = false, updatedAt = lastCollect)
        db.usage().upsertDay(unbacked)
        db.usage().insertSessions(listOf(UsageSessionEntity(packageName = "synthetic.app.one", start = at(day(11), 10, 0, utc),
            end = at(day(11), 10, 30, utc), kind = BehaviourRepository.KIND_APP)))
        val prefs = FakePrefs(BehaviourSettings(enabled = true, cursor = at(day(10), 0, 30, kolkata), firstMeasuredAt = at(day(20), 0, 0, kolkata),
            lastCollectedAt = lastCollect, measurementVersion = BehaviourRepository.MEASUREMENT_VERSION))
        use("synthetic.app.two", at(day(6), 9, 0, utc), at(day(6), 9, 30, utc))   // Android's records resume here
        use("synthetic.app.two", at(today, 9, 0, utc), at(today, 9, 30, utc))

        zone = utc                                                                 // the phone moved west
        assertEquals(CollectResult.COLLECTED, process(prefs).collect())

        assertEquals("UTC D-11 counts only the stored session", 30 * 60_000L, totals()[day(11).toString()])
        assertEquals("the D-10 row's minutes exist nowhere else: it is kept as it was", unbacked, rows()[day(10).toString()])
    }

    @Test fun aSupersededRowWhoseSessionsWerePrunedDuringAGapOverFourteenDaysIsKept() = runBlocking {
        // Kolkata, measured until D-20 01:00 K, then more than 14 days with no collection: Retention pruned that day's
        // sessions (the day row itself is kept 180 days).
        val lastCollect = at(day(20), 1, 0, kolkata)
        val pruned = UsageDayEntity(day(20).toString(), 30 * 60_000L, 1, 0, measuredFrom = at(day(20), 0, 0, kolkata), complete = false, updatedAt = lastCollect)
        db.usage().upsertDay(pruned)
        db.usage().insertSessions(listOf(UsageSessionEntity(packageName = "synthetic.app.one", start = at(day(20), 0, 10, kolkata),
            end = at(day(20), 0, 40, kolkata), kind = BehaviourRepository.KIND_APP)))
        BehaviourRepository.pruneByTime(db.usage(), now, utc, keepHistory = true, perApp = true)    // the rule Retention.run applies
        assertEquals("precondition: the day's sessions are pruned", 0, db.usage().sessionCount())
        assertEquals("precondition: the day row is kept", pruned, rows()[day(20).toString()])
        val prefs = FakePrefs(BehaviourSettings(enabled = true, cursor = lastCollect, firstMeasuredAt = at(day(30), 0, 0, kolkata),
            lastCollectedAt = lastCollect, measurementVersion = BehaviourRepository.MEASUREMENT_VERSION))
        use("synthetic.app.two", at(day(6), 9, 0, utc), at(day(6), 9, 30, utc))   // Android's records resume here
        use("synthetic.app.two", at(today, 9, 0, utc), at(today, 9, 30, utc))

        zone = utc                                                                 // the phone moved west
        assertEquals(CollectResult.COLLECTED, process(prefs).collect())

        assertEquals("the D-20 row's minutes exist nowhere else: it is kept as it was", pruned, rows()[day(20).toString()])
    }
}
