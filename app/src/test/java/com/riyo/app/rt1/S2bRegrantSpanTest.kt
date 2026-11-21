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
 * S2b, GQ-21 a (rows): use Android recorded while Usage access was off is never stored or counted as measured.
 *
 * The off stretches come only from Riyo Core's record of the permission (coverage_transitions, at the sampled times; RGR-2 a,
 * RGR-3 a). Fixed clock, zone Asia/Kolkata, "today" = 2026-09-30. Real Room (in memory) under Robolectric, fake `UsageSource`,
 * fake prefs. Synthetic package names only. Each test fails at 9cedd951 (S2a), which ignores the record.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class S2bRegrantSpanTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 9, 30)
    private fun at(h: Int, m: Int = 0, d: LocalDate = today) = ZonedDateTime.of(d.atTime(h, m), zone).toInstant().toEpochMilli()
    private fun day(n: Long) = today.minusDays(n)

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

    private class FakeSource(var access: Boolean = true, val events: MutableList<RawUsageEvent> = mutableListOf()) : UsageSource {
        override fun hasAccess() = access
        override fun events(from: Long, to: Long): List<RawUsageEvent> = events.filter { it.ts in from until to }
    }

    private val source = FakeSource()
    private var now = at(12, 0)

    private fun use(pkg: String, from: Long, to: Long) {
        source.events += RawUsageEvent(from, pkg, UsageKind.RESUMED, "Main")
        source.events += RawUsageEvent(to, pkg, UsageKind.PAUSED, "Main")
    }

    /** Riyo Core's record of a Usage-access state, as the evidence layer writes it when it samples the permission. */
    private suspend fun recorded(at: Long, permitted: Boolean, reason: String = if (permitted) "permitted" else "not_permitted") =
        db.evidence().insertTransition(CoverageTransitionEntity(domain = Domain.FIO.name, source = CoverageRules.SOURCE_USAGE, at = at,
            permitted = permitted, reason = reason, retention = RetentionClass.USAGE_SESSIONS.name, expiresAt = null))

    private suspend fun rows(): Map<String, UsageDayEntity> = db.usage().getDays().associateBy { it.day }

    // ------------------------------------------------------------------ 1. a closed span inside one day

    @Test fun useInsideAClosedRevokedSpanIsNotCounted() = runBlocking {
        val prefs = FakePrefs(BehaviourSettings(enabled = true, measurementVersion = BehaviourRepository.MEASUREMENT_VERSION))
        now = at(13, 0)
        val repo = BehaviourRepository(db, prefs, source, zone = { zone }, clock = { now })
        recorded(at(8, 0), permitted = true, reason = "phase2_start")
        recorded(at(11, 0), permitted = false)                                   // access off, sampled at 11:00
        recorded(at(12, 0), permitted = true)                                    // and back, sampled at 12:00
        source.events += RawUsageEvent(at(9, 0), "", UsageKind.UNLOCK)
        use("synthetic.app.one", at(9, 0), at(9, 30))                            // before: 30 min
        use("synthetic.app.two", at(10, 50), at(11, 20))                         // crosses the switch-off: 10 min kept
        source.events += RawUsageEvent(at(11, 15), "", UsageKind.UNLOCK)        // inside: dropped
        use("synthetic.app.three", at(11, 30), at(11, 40))                       // inside: dropped
        use("synthetic.app.four", at(11, 50), at(12, 10))                        // crosses the switch-on: 10 min kept

        assertEquals(CollectResult.COLLECTED, repo.collect())

        val d = rows().getValue(today.toString())
        assertEquals("only use outside the revoked stretch is counted", 50 * 60_000L, d.screenTimeMs)
        assertEquals("an unlock inside the revoked stretch is not counted", 1, d.unlocks)
        assertFalse(d.complete)
        assertTrue("no stored session reaches into the revoked stretch",
            db.usage().sessionsBetween(at(11, 0), at(12, 0)).none { it.start < at(12, 0) && it.end > at(11, 0) })
    }

    // ------------------------------------------------------------------ 2 and 3. a span over several days

    /**
     * Measured up to D-4 12:00 (a stored partial row from D-4 00:00 and one stored session); Usage access recorded off from
     * D-4 18:00 to D-1 06:00; Android still holds use on every day, including inside that stretch. One collect at today 12:00.
     */
    private suspend fun multiDaySpan(): BehaviourRepository {
        val cursor = at(12, 0, day(4))
        val prefs = FakePrefs(BehaviourSettings(enabled = true, cursor = cursor, firstMeasuredAt = at(0, 0, day(10)),
            lastCollectedAt = cursor, measurementVersion = BehaviourRepository.MEASUREMENT_VERSION))
        db.usage().upsertDay(UsageDayEntity(day(4).toString(), 30 * 60_000L, 1, 0, measuredFrom = at(0, 0, day(4)), complete = false, updatedAt = cursor))
        db.usage().insertSessions(listOf(UsageSessionEntity(packageName = "synthetic.app.one", start = at(9, 0, day(4)), end = at(9, 30, day(4)), kind = BehaviourRepository.KIND_APP)))
        recorded(at(0, 0, day(10)), permitted = true, reason = "phase2_start")
        recorded(at(18, 0, day(4)), permitted = false)
        recorded(at(6, 0, day(1)), permitted = true)
        use("synthetic.app.two", at(13, 0, day(4)), at(13, 30, day(4)))           // before the switch-off
        use("synthetic.app.three", at(10, 0, day(3)), at(10, 30, day(3)))         // inside
        use("synthetic.app.three", at(10, 0, day(2)), at(10, 30, day(2)))         // inside
        use("synthetic.app.two", at(9, 0, day(1)), at(9, 30, day(1)))             // after the switch-on
        use("synthetic.app.two", at(9, 0), at(9, 30))
        now = at(12, 0)
        return BehaviourRepository(db, prefs, source, zone = { zone }, clock = { now })
    }

    @Test fun aDayWhollyInsideARevokedSpanHasNoRow() = runBlocking {
        val repo = multiDaySpan()
        assertEquals(CollectResult.COLLECTED, repo.collect())
        val r = rows()
        assertTrue("precondition: the days around the stretch were saved", day(4).toString() in r && day(1).toString() in r)
        assertNull("D-3 lies wholly inside the revoked stretch: no row", r[day(3).toString()])
        assertNull("D-2 lies wholly inside the revoked stretch: no row", r[day(2).toString()])
        assertTrue("nothing from inside the stretch is stored", repo.sessions(at(18, 0, day(4)), at(6, 0, day(1))).none { it.end > at(18, 0, day(4)) && it.start < at(6, 0, day(1)) })
        assertTrue("no rollup for a day nobody was allowed to measure", repo.rollups().none { it.day == day(3) || it.day == day(2) })
    }

    @Test fun aDayPartlyInsideARevokedSpanIsNotComplete() = runBlocking {
        val repo = multiDaySpan()
        assertEquals(CollectResult.COLLECTED, repo.collect())
        val r = rows()
        val start = r.getValue(day(4).toString())
        assertFalse("D-4 is revoked from 18:00: not complete", start.complete)
        assertEquals("D-4 is measured only up to the recorded switch-off", at(18, 0, day(4)), start.updatedAt)
        assertEquals("D-4 keeps its measured use (09:00 stored, 13:00 read)", 60 * 60_000L, start.screenTimeMs)
        val end = r.getValue(day(1).toString())
        assertFalse("D-1 is revoked until 06:00: not complete", end.complete)
        assertEquals("D-1 is measured only from the recorded switch-on", at(6, 0, day(1)), end.measuredFrom)
        assertEquals(30 * 60_000L, end.screenTimeMs)
    }

    // ------------------------------------------------------------------ 4. the open span (U1-Q2: closed at the first collect)

    @Test fun anOpenRevokedSpanWithAccessBackIsClosedAtTheFirstCollect() = runBlocking {
        val cursor = at(9, 0)
        val settings = BehaviourSettings(enabled = true, cursor = cursor, firstMeasuredAt = cursor, lastCollectedAt = cursor,
            measurementVersion = BehaviourRepository.MEASUREMENT_VERSION)
        val prefs = FakePrefs(settings)
        now = at(12, 0)
        val repo = BehaviourRepository(db, prefs, source, zone = { zone }, clock = { now })
        recorded(at(8, 0), permitted = true, reason = "phase2_start")
        recorded(at(10, 0), permitted = false)                                   // off, sampled at 10:00
        source.access = true                                                     // back at 11:00, not sampled yet
        use("synthetic.app.one", at(9, 30), at(9, 45))
        use("synthetic.app.two", at(10, 30), at(10, 40))                          // inside the stretch

        // U1-Q2 (S2b F-5): measurement does not wait for the record. Usage access is on (checked directly), so the off
        // stretch is taken as closed at this first collection after the re-grant (12:00) and this run collects normally.
        assertEquals(CollectResult.COLLECTED, repo.collect())
        assertEquals(now, prefs.s.cursor)
        val d = rows().getValue(today.toString())
        assertEquals("only use before the switch-off is counted", 15 * 60_000L, d.screenTimeMs)
        assertFalse(d.complete)
        assertEquals("measured only up to the recorded switch-off", at(10, 0), d.updatedAt)
        assertEquals("nothing from inside the off stretch is stored", 1, repo.storedSessionCount())
        assertTrue("no stored session reaches into the off stretch",
            db.usage().sessionsBetween(at(10, 0), at(12, 0)).none { it.start < at(12, 0) && it.end > at(10, 0) })
        assertEquals("the record is only read, never written", 2, db.evidence().transitions(Domain.FIO.name, CoverageRules.SOURCE_USAGE).size)
        assertEquals("the measurement version is unchanged", settings.measurementVersion, prefs.s.measurementVersion)
    }
}
