package com.riyo.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.repository.VisibilityRepository
import com.riyo.app.domain.engine.BlindPeriod
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Contract v4 Decision 9 against the real Room store: persisted liveness, blind periods, one trust notification per loss. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VisibilityRepositoryTest {
    private lateinit var db: RiyoDatabase
    private val posted = mutableListOf<BlindPeriod>()
    private var inRiyo = false
    private lateinit var repo: VisibilityRepository
    private val t0 = 1_800_000_000_000L
    private val min = 60_000L

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build()
        repo = VisibilityRepository(db, notify = { posted += it }, inRiyo = { inRiyo })
    }
    @After fun tearDown() = db.close()

    @Test fun livenessTransitionsAndLastAlive_arePersisted() = runBlocking {
        repo.alive(t0)
        assertEquals(t0, repo.lastAliveAt())
        val open = repo.onDisconnected(t0 + min)
        assertNull(open.end)
        assertEquals(t0 + min, repo.periods(0).single().start)
    }

    @Test fun lossOf40Min_endedGap_neverNotifies_onRecovery_orLater() = runBlocking {
        repo.alive(t0)
        repo.onDisconnected(t0)
        repo.onDisconnected(t0 + 5 * min)                       // still the same loss: no second period
        assertEquals(1, repo.periods(0).size)
        val closed = repo.onConnected(t0 + 40 * min)
        assertNotNull(closed); assertEquals(t0 + 40 * min, closed!!.end)
        assertTrue("A18 (matrix 14): an ended gap creates no notification", posted.isEmpty())
        repo.checkTrust(t0 + 41 * min); repo.checkTrust(t0 + 90 * min)
        assertTrue("never, later either", posted.isEmpty())
        assertEquals("but the gap stays recorded", 1, repo.periods(0).size)
    }

    @Test fun liveLoss_30MinCheck_postsOnce() = runBlocking {
        repo.onDisconnected(t0)
        repo.checkTrust(t0 + 29 * min)
        assertTrue("not yet", posted.isEmpty())
        repo.checkTrust(t0 + 30 * min)
        repo.checkTrust(t0 + 60 * min)
        repo.onConnected(t0 + 90 * min)
        assertEquals("one per loss: live while blind, and not again on recovery", 1, posted.size)
    }

    @Test fun shortGap_recordedOnly_noNotification() = runBlocking {
        repo.onDisconnected(t0)
        repo.onConnected(t0 + 9 * min)
        assertTrue(posted.isEmpty())
        assertEquals(1, repo.periods(0).size)
        repo.onDisconnected(t0 + 20 * min)
        repo.onConnected(t0 + 35 * min)                          // 15 min: gap notice only
        assertTrue(posted.isEmpty())
    }

    @Test fun riyoStoppedSilently_gapFoundFromLastSignOfLife() = runBlocking {
        repo.alive(t0)                                           // then the process died without a disconnect
        val gap = repo.onConnected(t0 + 45 * min)
        assertEquals(t0, gap!!.start); assertEquals(t0 + 45 * min, gap.end)
        assertTrue("found after the fact: already over, so no notification", posted.isEmpty())
        assertNull("a normal heartbeat cadence is not a gap", run { repo.alive(t0 + 50 * min); repo.onConnected(t0 + 53 * min) })
    }

    @Test fun lostWhileInRiyo_noNotification() = runBlocking {
        inRiyo = true
        repo.onDisconnected(t0)
        inRiyo = false
        repo.checkTrust(t0 + 45 * min)
        assertTrue("revoked in the foreground: no notification", posted.isEmpty())
        repo.onConnected(t0 + 60 * min)
        assertFalse(repo.periods(0).any { it.notified })
    }

    // ------------------------------------------------------------ Phase 1 gate P0 F4: gaps while "bound"

    /** The OnePlus case: bound the whole time, but no sign of life for 37 minutes. Recorded, never healthy. */
    @Test fun f4_aHeartbeatAfterA37MinSilence_recordsTheGap_andTheLadderRuns() = runBlocking {
        repo.onConnected(t0); repo.alive(t0)
        val gap = repo.alive(t0 + 37 * min)
        assertNotNull("the silence is recorded", gap)
        assertEquals(t0, gap!!.start); assertEquals(t0 + 37 * min, gap.end)
        assertEquals(VisibilityRepository.REASON_UNEXPLAINED, gap.reason)
        assertTrue("an ended gap (found by the heartbeat) posts nothing", posted.isEmpty())
        assertNotNull("the hold-back is due", com.riyo.app.domain.engine.Visibility.holdBack(repo.periods(0), t0 + 38 * min))
        assertFalse("no all-clear during the 24 h hold-back", com.riyo.app.domain.engine.Visibility.allClear(com.riyo.app.domain.engine.VisibilityState.OBSERVING,
            com.riyo.app.domain.engine.Visibility.holdBack(repo.periods(0), t0 + 38 * min)))
        // The next heartbeat is on time: nothing more is recorded, nothing repeats.
        assertNull(repo.alive(t0 + 42 * min)); assertTrue(posted.isEmpty())
    }

    @Test fun f4_ladder_15MinGapIsANoticeWithoutNotification_shortGapsAreNotRecorded() = runBlocking {
        repo.onConnected(t0); repo.alive(t0)
        assertNull("a late heartbeat within the staleness limit is not a gap", repo.alive(t0 + 9 * min))
        val g = repo.alive(t0 + 9 * min + 15 * min)!!
        assertEquals(com.riyo.app.domain.engine.GapLevel.NOTICE, com.riyo.app.domain.engine.Visibility.level(g.duration(0)))
        assertTrue("10–30 min: notice only, no trust notification", posted.isEmpty())
    }

    @Test fun f4_whileDisconnected_heartbeatsNeverOpenASecondPeriod() = runBlocking {
        repo.onConnected(t0); repo.alive(t0)
        repo.onDisconnected(t0 + min)
        assertNull(repo.alive(t0 + 40 * min))
        assertEquals("only the disconnect period", 1, repo.periods(0).size)
    }

    @Test fun a18_gapsOfAnyLength_stayRecorded_unchanged() = runBlocking {
        repo.onConnected(t0); repo.alive(t0)
        repo.onDisconnected(t0 + 1 * min); repo.onConnected(t0 + 1 * min + 59_000L)                    // 59 s
        repo.onDisconnected(t0 + 20 * min); repo.onConnected(t0 + 50 * min)                            // 30 min
        val all = repo.periods(0).sortedBy { it.start }
        assertEquals("both recorded in the local store (Decision 9: the data is not deleted)", 2, all.size)
        assertEquals(59_000L, all.first().end!! - all.first().start)
        assertEquals(30 * min, all.last().end!! - all.last().start)
        assertEquals(setOf("DISCONNECTED"), all.map { it.reason }.toSet())
    }

    @Test fun a18_blindNow_postsOnce_whileOpen_andOnlyThen() = runBlocking {
        repo.onDisconnected(t0)
        repo.checkTrust(t0 + 31 * min)
        assertEquals(1, posted.size); assertEquals(null, posted.single().end)
        repo.checkTrust(t0 + 60 * min)
        assertEquals("once per loss", 1, posted.size)
    }

    @Test fun f4_inRiyo_theGapIsRecorded_butNoNotification() = runBlocking {
        inRiyo = true
        repo.onConnected(t0); repo.alive(t0)
        assertNotNull(repo.alive(t0 + 40 * min)); assertTrue(posted.isEmpty())
    }

    // ------------------------------------------------------------ 0.57.2: sleep is not blindness; a death is

    private var suspended = 0L
    private var exitList = emptyList<com.riyo.app.domain.engine.LivenessModel.ExitRecord>()
    private val ringLines = mutableListOf<String>()
    private fun process() = VisibilityRepository(db, notify = { posted += it }, inRiyo = { inRiyo }, suspendedMs = { suspended }, exits = { exitList },
        ring = object : VisibilityRepository.Ring {
            override fun blind(reason: String, minutes: Long) { ringLines += "blind $reason $minutes" }
            override fun suspendNotCounted(minutes: Long) { ringLines += "suspend $minutes" }
            override fun shortExit(seconds: Long) { ringLines += "short $seconds" }
        })

    @Test fun v572_sleepingPhone_sameLiveProcess_recordsNoGap_andLogsTheSuspendNotCounted() = runBlocking {
        val r = process()
        r.onConnected(t0); r.alive(t0)
        suspended += 175 * min                                   // the processor slept 175 of the next 180 minutes
        assertNull(r.alive(t0 + 180 * min))
        assertTrue("no gap row", r.periods(0).isEmpty()); assertTrue(posted.isEmpty())
        assertEquals(listOf("suspend 175"), ringLines)
    }

    @Test fun v572_awakeSilence_isStillAGap_exactlyAsBefore() = runBlocking {
        val r = process()
        r.onConnected(t0); r.alive(t0)
        val g = r.alive(t0 + 37 * min)                           // not suspended: starved while awake
        assertEquals(t0, g!!.start); assertEquals(VisibilityRepository.REASON_UNEXPLAINED, g.reason)
        assertEquals(listOf("blind unexplained 37"), ringLines)
    }

    @Test fun v572_deathWhileAsleep_withExitRecord_gapIsFromTheExitToTheReconnect() = runBlocking {
        process().let { it.onConnected(t0); it.alive(t0) }       // the old process, then it dies at t0 + 160 min
        exitList = listOf(com.riyo.app.domain.engine.LivenessModel.ExitRecord(t0 + 160 * min, 10))
        val g = process().onConnected(t0 + 180 * min)            // a NEW process (no marker)
        assertEquals(t0 + 160 * min, g!!.start); assertEquals(t0 + 180 * min, g.end)
        assertEquals(VisibilityRepository.REASON_UNOBSERVED, g.reason)
        assertTrue(ringLines.single().startsWith("blind death 20"))
    }

    @Test fun v572_deathWithNoExitRecord_keepsTheConservativeGap() = runBlocking {
        process().let { it.onConnected(t0); it.alive(t0) }
        exitList = emptyList()
        val g = process().onConnected(t0 + 180 * min)
        assertEquals(t0, g!!.start); assertEquals(t0 + 180 * min, g.end)
        assertEquals("blind unobserved 180", ringLines.single())
    }

    @Test fun v572_quickRestart_isNotAGap_butIsNotedInTheRing() = runBlocking {
        process().let { it.onConnected(t0); it.alive(t0) }
        exitList = listOf(com.riyo.app.domain.engine.LivenessModel.ExitRecord(t0 + 180 * min - 2_000, 10))
        assertNull(process().onConnected(t0 + 180 * min))
        assertTrue(repo.periods(0).isEmpty()); assertEquals(listOf("short 2"), ringLines)
    }

    @Test fun v572_anUnbind_isAGap_andNothingIsSubtractedAcrossIt() = runBlocking {
        val r = process()
        r.onConnected(t0); r.alive(t0)
        r.onDisconnected(t0 + min)
        suspended += 100 * min
        val g = r.onConnected(t0 + 120 * min)
        assertEquals(t0 + min, g!!.start); assertEquals(t0 + 120 * min, g.end)
        assertEquals("blind unbind 119", ringLines.single())
    }

    @Test fun v572_ringLinesCarryOnlyReasonAndNumbers() = runBlocking {
        val r = process(); r.onConnected(t0); r.alive(t0); r.alive(t0 + 37 * min)
        assertTrue(ringLines.all { Regex("""(blind|suspend|short)( [a-z]+)? \d+""").matches(it) })
    }

    @Test fun v572_sleepWake_isReportedOnce_forTheSafetyNet_andNeverWithARealGap() = runBlocking {
        val r = process()
        r.onConnected(t0); r.alive(t0)
        suspended += 175 * min
        assertNull(r.alive(t0 + 180 * min))
        assertEquals(175 * min, r.takeSleepWake()); assertEquals("taken once", 0L, r.takeSleepWake())
        r.alive(t0 + 181 * min)
        assertEquals(0L, r.takeSleepWake())
        assertNotNull(r.alive(t0 + 181 * min + 40 * min))      // awake starvation: a gap
        assertEquals("a recorded gap carries no sleep wake (no double reconcile)", 0L, r.takeSleepWake())
    }
}
