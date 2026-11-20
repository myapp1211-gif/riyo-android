package com.riyo.app.rt1

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.EvidenceTriggers
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.BehaviourPrefs
import com.riyo.app.data.prefs.BehaviourSettings
import com.riyo.app.data.repository.BehaviourRepository
import com.riyo.app.data.repository.CollectResult
import com.riyo.app.data.repository.EvidenceRepository
import com.riyo.app.data.repository.UsageSource
import com.riyo.app.domain.behaviour.RawUsageEvent
import com.riyo.app.domain.behaviour.UsageKind
import com.riyo.app.evidence.CoverageInterval
import com.riyo.app.evidence.CoverageRules
import com.riyo.app.evidence.CoverageState
import com.riyo.app.evidence.Domain
import com.riyo.app.evidence.RetentionClass
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * RT-1 confirmation tests, row F-1 (FIO-N1): a collection gap longer than the events Android still holds.
 *
 * HOW TO READ (owner's O2 a): every test asserts the SAFE property: days nobody measured are not saved as complete zero-use
 * days and are not read as COVERED. A FAILING test means the audited behaviour is CONFIRMED at V1; a PASSING test means it
 * is REFUTED. The tests change nothing and decide nothing.
 *
 * Scenario (fixed clock, zone Asia/Kolkata, "today" = 2026-09-30 12:00): the saved cursor is at day D-12 noon, measurement began
 * at D-30, and the fake usage source only holds events from day D-7 on (nothing for D-12 .. D-8, the "gap"). One collect() runs
 * at today noon. The gap days are D-11 .. D-8. Real Room (in memory) under Robolectric, fake `UsageSource`, fake prefs, fake clock
 * (BehaviourRepository.kt:55-61 take the source, zone and clock as constructor parameters). Synthetic package names only.
 *
 * Variant (c): the permission change the app saw (a recorded Usage-access off/on) over the gap; the audit says that case is
 * partly covered, so the coverage read is expected to say NOT_PERMITTED there.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Rt1GapDaysTest {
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

    private class FakeSource(var access: Boolean = true, val events: MutableList<RawUsageEvent> = mutableListOf()) : UsageSource {
        override fun hasAccess() = access
        override fun events(from: Long, to: Long): List<RawUsageEvent> = events.filter { it.ts in from until to }
    }

    private val gapDays: List<LocalDate> = (8L..11L).map { today.minusDays(it) }          // D-8 .. D-11
    private val cursorAtGapStart = at(12, 0, today.minusDays(12))

    private val prefs = FakePrefs(BehaviourSettings(
        enabled = true, cursor = cursorAtGapStart, firstMeasuredAt = at(0, 0, today.minusDays(30)),
        lastCollectedAt = cursorAtGapStart, measurementVersion = BehaviourRepository.MEASUREMENT_VERSION))
    private val source = FakeSource()
    private var now = at(12, 0)
    private val repo = BehaviourRepository(db, prefs, source, zone = { zone }, clock = { now })

    private fun use(pkg: String, fromH: Int, fromM: Int, toH: Int, toM: Int, d: LocalDate) {
        source.events += RawUsageEvent(at(fromH, fromM, d), pkg, UsageKind.RESUMED, "Main")
        source.events += RawUsageEvent(at(toH, toM, d), pkg, UsageKind.PAUSED, "Main")
    }

    /** Android holds events only from D-7 on; nothing for the gap. */
    private fun seedEventsFromDMinus7() {
        use("synthetic.app.one", 9, 0, 9, 30, today.minusDays(7))
        use("synthetic.app.one", 9, 0, 9, 30, today.minusDays(3))
        use("synthetic.app.one", 9, 0, 9, 30, today)
    }

    /** Days in the gap that were saved as a complete day with zero use. */
    private suspend fun completeZeroGapDays(): List<String> =
        db.usage().getDays().filter { it.day in gapDays.map { d -> d.toString() } && it.complete && it.screenTimeMs == 0L }.map { it.day }

    // ------------------------------------------------------------------ F-1: the saved rows

    @Test fun gapDaysAreNotSavedAsCompleteZeroUseDays_failsIfFioN1Confirmed() = runBlocking {
        seedEventsFromDMinus7()
        assertEquals("precondition: the collection ran", CollectResult.COLLECTED, repo.collect())
        assertTrue("precondition: the day with real use (D-7) was saved", db.usage().getDays().any { it.day == today.minusDays(7).toString() && it.screenTimeMs > 0L })
        val bad = completeZeroGapDays()
        assertEquals("gap days saved as complete zero-use days (count and day keys only): $bad", emptyList<String>(), bad)
    }

    // ------------------------------------------------------------------ F-1: the coverage read

    private fun evidenceLayer(fioOn: () -> Boolean) = EvidenceRepository(db, retentionDays = { 7 }, dioPermitted = { true }, fioPermitted = { fioOn() }, zone = { zone })

    private suspend fun fioCoverage(): List<CoverageInterval> =
        db.evidence().coverage(Domain.FIO.name).map {
            CoverageInterval(Domain.FIO, it.source, it.start, it.end, CoverageState.valueOf(it.state), it.reason, RetentionClass.USAGE_SESSIONS)
        }

    @Test fun gapDaysAreNotReadAsCoveredByTheCoverageRecord_failsIfFioN1Confirmed() = runBlocking {
        EvidenceTriggers.install(db.openHelper.writableDatabase)
        seedEventsFromDMinus7()
        repo.collect()
        evidenceLayer { true }.reconcile(now)
        val gapStart = at(0, 0, gapDays.last())                                   // D-11 00:00
        val gapEnd = at(0, 0, gapDays.first().plusDays(1))                         // D-7 00:00
        val state = CoverageRules.stateOver(fioCoverage(), gapStart, gapEnd)
        assertTrue("the unmeasured gap D-11..D-8 must not read as COVERED; it read as $state", state != CoverageState.COVERED)
    }

    @Test fun gapWithARecordedUsageAccessChangeReadsNotPermitted_failsIfFioN1Confirmed() = runBlocking {
        EvidenceTriggers.install(db.openHelper.writableDatabase)
        var fioOn = true
        val layer = evidenceLayer { fioOn }
        layer.reconcile(at(12, 0, today.minusDays(12)))                            // Phase 2 starts observing Usage access
        fioOn = false; layer.checkPermissions(at(12, 0, today.minusDays(11)))      // Android reported the switch-off
        fioOn = true; layer.checkPermissions(at(12, 0, today.minusDays(8)))        // and the switch-on
        seedEventsFromDMinus7()
        repo.collect()
        layer.reconcile(now)
        val state = CoverageRules.stateOver(fioCoverage(), at(12, 0, today.minusDays(11)), at(12, 0, today.minusDays(8)))
        assertEquals("the stretch with Usage access off must read NOT_PERMITTED, not COVERED", CoverageState.NOT_PERMITTED, state)
    }
}
