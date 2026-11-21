package com.riyo.app.rt1

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.CoverageTransitionEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.UsageDayEntity
import com.riyo.app.data.prefs.BehaviourPrefs
import com.riyo.app.data.prefs.BehaviourSettings
import com.riyo.app.data.repository.BehaviourRepository
import com.riyo.app.data.repository.CollectResult
import com.riyo.app.data.repository.UsageSource
import com.riyo.app.data.repository.UsageSourceUnavailable
import com.riyo.app.domain.behaviour.RawUsageEvent
import com.riyo.app.domain.behaviour.UsageKind
import com.riyo.app.evidence.CoverageRules
import com.riyo.app.evidence.Domain
import com.riyo.app.evidence.RetentionClass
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
 * U1, S2b F-5 (owner U1-Q2 yes): while the "on" transition is missing, collection checks Usage access directly. If access is
 * on, it collects normally and treats the off stretch as closed at the first collection after the re-grant, so measurement
 * never waits on the evidence layer, with no time limit. Transitions are only read by this path, never written.
 *
 * Fixed clock, zone Asia/Kolkata, "today" = 2026-09-30. Real Room (in memory) under Robolectric, fake source, fake prefs.
 * Riyo Core's record is written directly with the existing DAO, as the evidence layer writes it. Synthetic package names only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class U1RegrantWithoutRecordTest {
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

    /**
     * Usage access as Android answers it, one answer per check (the last answer repeats). With [failing], a read cannot be
     * answered (as AndroidUsageSource fails an empty answer while access is off, F-2). [duringRead] runs once inside the
     * next read, so something else can happen while a collection is running (as the Usage-access watcher does).
     */
    private class FakeSource(val events: MutableList<RawUsageEvent> = mutableListOf()) : UsageSource {
        var access: MutableList<Boolean> = mutableListOf(true)
        var failing = false
        var duringRead: (() -> Unit)? = null
        var queries = 0
        override fun hasAccess(): Boolean = if (access.size > 1) access.removeAt(0) else access.first()
        override fun events(from: Long, to: Long): List<RawUsageEvent> {
            queries++
            duringRead?.let { duringRead = null; it() }
            if (failing) throw UsageSourceUnavailable("synthetic: usage access off, empty answer")
            return events.filter { it.ts in from until to }
        }
    }

    private val source = FakeSource()
    private var now = at(12, 0)
    private val cursor = at(9, 0)
    private val prefs = FakePrefs(BehaviourSettings(enabled = true, cursor = cursor, firstMeasuredAt = cursor, lastCollectedAt = cursor,
        measurementVersion = BehaviourRepository.MEASUREMENT_VERSION))
    private val repo = BehaviourRepository(db, prefs, source, zone = { zone }, clock = { now })

    private fun use(pkg: String, from: Long, to: Long) {
        source.events += RawUsageEvent(from, pkg, UsageKind.RESUMED, "Main")
        source.events += RawUsageEvent(to, pkg, UsageKind.PAUSED, "Main")
    }

    private suspend fun recorded(at: Long, permitted: Boolean, reason: String = if (permitted) "permitted" else "not_permitted") =
        db.evidence().insertTransition(CoverageTransitionEntity(domain = Domain.FIO.name, source = CoverageRules.SOURCE_USAGE, at = at,
            permitted = permitted, reason = reason, retention = RetentionClass.USAGE_SESSIONS.name, expiresAt = null))

    private suspend fun transitions() = db.evidence().transitions(Domain.FIO.name, CoverageRules.SOURCE_USAGE)
    private suspend fun row(d: LocalDate = today): UsageDayEntity = db.usage().getDays().single { it.day == d.toString() }

    /** Recorded on at 08:00 and off at 10:00; access came back at 11:00 but the evidence layer has not recorded it. */
    private suspend fun offWithNoRecordedSwitchOn() {
        recorded(at(8, 0), permitted = true, reason = "phase2_start")
        recorded(at(10, 0), permitted = false)
        use("synthetic.app.one", at(9, 30), at(9, 45))                            // before the switch-off
        use("synthetic.app.two", at(10, 30), at(10, 40))                           // inside the off stretch
    }

    @Test fun withAccessBackMeasurementGoesOnWithoutWaitingForTheRecord() = runBlocking {
        offWithNoRecordedSwitchOn()
        val record = transitions()

        assertEquals("access is on (checked directly): collected, not held back", CollectResult.COLLECTED, repo.collect())
        assertEquals(now, prefs.s.cursor)
        assertEquals("only use before the switch-off is counted", 15 * 60_000L, row().screenTimeMs)
        assertEquals("measured only up to the recorded switch-off", at(10, 0), row().updatedAt)

        // Still no switch-on recorded: the next collection measures after the first one, which closed the off stretch.
        now = at(13, 0)
        use("synthetic.app.three", at(12, 20), at(12, 40))
        assertEquals(CollectResult.COLLECTED, repo.collect())
        val d = row()
        assertEquals("the use after the re-grant is measured (15 + 20 minutes)", 35 * 60_000L, d.screenTimeMs)
        assertEquals("measured from the first collection after the re-grant", at(12, 0), d.measuredFrom)
        assertEquals(now, d.updatedAt)
        assertFalse(d.complete)
        assertEquals("nothing inside the off stretch is stored", 2, repo.storedSessionCount())

        // No time limit: two days on, with the switch-on still not recorded, measurement still runs.
        now = at(12, 0, today.plusDays(2))
        use("synthetic.app.four", at(9, 0, today.plusDays(2)), at(9, 10, today.plusDays(2)))
        assertEquals(CollectResult.COLLECTED, repo.collect())
        assertEquals(10 * 60_000L, row(today.plusDays(2)).screenTimeMs)
        assertTrue("the day in between was measured whole", row(today.plusDays(1)).complete)

        assertEquals("the record is only read, never written", record, transitions())
    }

    @Test fun withAccessStillOffNothingIsReadOrWritten() = runBlocking {
        offWithNoRecordedSwitchOn()
        source.access = mutableListOf(false)
        val settings = prefs.s

        assertEquals(CollectResult.NO_ACCESS, repo.collect())
        assertEquals(settings, prefs.s)
        assertEquals(0, source.queries)
        assertTrue(db.usage().getDays().isEmpty())
        assertEquals(0, repo.storedSessionCount())
    }

    @Test fun accessFoundOffWhenCheckedAgainAfterTheRecordIsReadMeansNothingIsReadOrWritten() = runBlocking {
        // The first check says on, the check made after reading the record says off (a switch-off landing as collection
        // starts): the off stretch is not taken as closed.
        offWithNoRecordedSwitchOn()
        source.access = mutableListOf(true, false)
        val settings = prefs.s

        assertEquals(CollectResult.NO_ACCESS, repo.collect())
        assertEquals(settings, prefs.s)
        assertEquals(0, source.queries)
        assertTrue(db.usage().getDays().isEmpty())

        // Access is then found on at 12:30 (both checks): the stretch closes there, not at the attempt at 12:00.
        source.access = mutableListOf(true)
        now = at(12, 30)
        use("synthetic.app.three", at(12, 10), at(12, 20))                         // after that attempt, before access was confirmed
        assertEquals(CollectResult.COLLECTED, repo.collect())
        assertEquals("only the 15 minutes before the switch-off are counted", 15 * 60_000L, row().screenTimeMs)
        assertEquals(1, repo.storedSessionCount())
    }

    @Test fun onceTheSwitchOnIsRecordedTheRecordedTimeIsUsed() = runBlocking {
        offWithNoRecordedSwitchOn()
        assertEquals(CollectResult.COLLECTED, repo.collect())                       // closed at 12:00 for now
        recorded(at(12, 30), permitted = true)                                     // the evidence layer samples it at 12:30
        now = at(13, 0)
        use("synthetic.app.three", at(12, 20), at(12, 40))
        assertEquals(CollectResult.COLLECTED, repo.collect())
        // The recorded stretch (10:00 to 12:30) is what coverage reads as NOT_PERMITTED: rows follow it, claiming less.
        assertEquals("15 minutes before the switch-off, 10 after the recorded switch-on", 25 * 60_000L, row().screenTimeMs)
        assertEquals(at(12, 30), row().measuredFrom)
    }

    // ------------------------------------------------------------------ U1 round 2, F-A and F-E

    @Test fun accessFoundOffAgainForgetsTheRememberedEndSoTheSecondOffStretchIsNotCounted() = runBlocking {
        offWithNoRecordedSwitchOn()
        val record = transitions()
        assertEquals(CollectResult.COLLECTED, repo.collect())                       // 12:00: the stretch closes here, for now

        source.access = mutableListOf(false)                                       // off again at 12:20; the record gets no new row
        now = at(12, 30)
        assertEquals(CollectResult.NO_ACCESS, repo.collect())
        use("synthetic.app.three", at(12, 40), at(12, 50))                         // Android records it anyway

        source.access = mutableListOf(true)                                        // back at 12:55
        now = at(13, 0)
        assertEquals(CollectResult.COLLECTED, repo.collect())
        assertEquals("the use while access was off again is not counted", 15 * 60_000L, row().screenTimeMs)
        assertTrue("no stored session reaches into 12:00 to 13:00",
            db.usage().sessionsBetween(at(12, 0), at(13, 0)).none { it.start < at(13, 0) && it.end > at(12, 0) })
        assertEquals("the record is only read, never written", record, transitions())
    }

    @Test fun aReadFailingWithAccessFoundOffForgetsTheRememberedEnd() = runBlocking {
        offWithNoRecordedSwitchOn()
        assertEquals(CollectResult.COLLECTED, repo.collect())                       // 12:00: the stretch closes here, for now

        // 12:30: access reads on at the start, then goes off: Android answers nothing and the read fails (F-2).
        source.access = mutableListOf(true, false)
        source.failing = true
        now = at(12, 30)
        assertEquals(CollectResult.FAILED, repo.collect())
        use("synthetic.app.three", at(12, 40), at(12, 50))                         // recorded while access was off

        source.access = mutableListOf(true)
        source.failing = false
        now = at(13, 0)
        assertEquals(CollectResult.COLLECTED, repo.collect())
        assertEquals("the use while access was off again is not counted", 15 * 60_000L, row().screenTimeMs)
        assertEquals(1, repo.storedSessionCount())
    }

    @Test fun aNewProcessEndsTheOffStretchAtItsOwnFirstCollectionAndClaimsLess() = runBlocking {
        // D-1 (OQ-2 accepted): the remembered end is in memory only. A new process, with the switch-on still unrecorded,
        // ends the stretch at its own first collection, so what the old process measured after 12:00 is no longer claimed.
        offWithNoRecordedSwitchOn()
        assertEquals(CollectResult.COLLECTED, repo.collect())                       // 12:00, in the first process

        now = at(13, 0)
        use("synthetic.app.three", at(12, 20), at(12, 40))                         // in the same process this would count
        val restarted = BehaviourRepository(db, prefs, source, zone = { zone }, clock = { now })
        assertEquals(CollectResult.COLLECTED, restarted.collect())
        val d = row()
        assertEquals("only the 15 minutes before the switch-off: less, never more", 15 * 60_000L, d.screenTimeMs)
        assertEquals("measured only up to the recorded switch-off", at(10, 0), d.updatedAt)
        assertEquals(1, restarted.storedSessionCount())
    }

    // ------------------------------------------------------------------ U1 round 3, F-R2-1

    @Test fun anOffAnswerToTheWatcherForgetsTheRememberedEndSoTheOffStretchIsNotCounted() = runBlocking {
        offWithNoRecordedSwitchOn()
        val record = transitions()
        assertEquals(CollectResult.COLLECTED, repo.collect())                       // 12:00: the stretch closes here, for now

        // 12:10: Usage access is switched off. The Usage-access watcher asks (through hasAccess) and gets "off"; the record
        // already ends "off", so nothing writes a row, and no collection runs while access is off.
        source.access = mutableListOf(false)
        now = at(12, 10)
        assertFalse(repo.hasAccess())
        use("synthetic.app.three", at(12, 12), at(12, 22))                         // Android records it anyway

        source.access = mutableListOf(true)                                        // back at 12:25; the "on" row is not written
        now = at(12, 31)
        assertEquals(CollectResult.COLLECTED, repo.collect())
        assertEquals("the use while access was off is not counted", 15 * 60_000L, row().screenTimeMs)
        assertTrue("no stored session reaches into 12:00 to 12:31",
            db.usage().sessionsBetween(at(12, 0), at(12, 31)).none { it.start < at(12, 31) && it.end > at(12, 0) })
        assertEquals("the record is only read, never written", record, transitions())
    }

    @Test fun anOffAnswerDuringACollectionKeepsThatCollectionFromRememberingItsEnd() = runBlocking {
        offWithNoRecordedSwitchOn()
        // 12:00: while this collection is reading, access is switched off, the watcher gets "off", and access is switched
        // back on before the collection ends. The "on" row is never written.
        source.duringRead = {
            source.access = mutableListOf(false)
            assertFalse(repo.hasAccess())
            source.access = mutableListOf(true)
        }
        assertEquals(CollectResult.COLLECTED, repo.collect())
        assertEquals("this collection itself counts only use before the switch-off", 15 * 60_000L, row().screenTimeMs)

        use("synthetic.app.three", at(12, 5), at(12, 15))                          // recorded during that switch-off
        now = at(12, 30)
        assertEquals(CollectResult.COLLECTED, repo.collect())
        assertEquals("the stale end was not kept: the off stretch is not counted", 15 * 60_000L, row().screenTimeMs)
        assertEquals(1, repo.storedSessionCount())
    }
}
