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

    @Test fun lossOf40Min_oneTrustNotification_onRecovery_neverRepeated() = runBlocking {
        repo.alive(t0)
        repo.onDisconnected(t0)
        repo.onDisconnected(t0 + 5 * min)                       // still the same loss: no second period
        assertEquals(1, repo.periods(0).size)
        val closed = repo.onConnected(t0 + 40 * min)
        assertNotNull(closed); assertEquals(t0 + 40 * min, closed!!.end)
        assertEquals(1, posted.size)
        repo.checkTrust(t0 + 41 * min); repo.checkTrust(t0 + 90 * min)
        assertEquals("never repeated", 1, posted.size)
    }

    @Test fun liveLoss_30MinCheck_postsOnce() = runBlocking {
        repo.onDisconnected(t0)
        repo.checkTrust(t0 + 29 * min)
        assertTrue("not yet", posted.isEmpty())
        repo.checkTrust(t0 + 30 * min)
        repo.checkTrust(t0 + 60 * min)
        repo.onConnected(t0 + 90 * min)
        assertEquals("one per loss: live, and not again on recovery", 1, posted.size)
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
        assertEquals(1, posted.size)
        assertNull("a normal heartbeat cadence is not a gap", run { repo.alive(t0 + 50 * min); repo.onConnected(t0 + 53 * min) })
    }

    @Test fun lostWhileInRiyo_orNoticeSeen_noNotification() = runBlocking {
        inRiyo = true
        repo.onDisconnected(t0)
        inRiyo = false
        repo.onConnected(t0 + 60 * min)
        assertTrue("revoked in the foreground: no notification", posted.isEmpty())
        repo.onDisconnected(t0 + 100 * min)
        val open = repo.periods(0).first { it.end == null }
        repo.markNoticeSeen(open.id)
        repo.onConnected(t0 + 200 * min)
        assertTrue("gap notice already seen", posted.isEmpty())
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
        assertEquals("≥30 min: exactly one trust notification", 1, posted.size)
        assertNotNull("the Home notice is due", com.riyo.app.domain.engine.Visibility.notice(repo.periods(0), t0 + 38 * min))
        assertFalse("no all-clear until it is seen", com.riyo.app.domain.engine.Visibility.allClear(com.riyo.app.domain.engine.VisibilityState.OBSERVING,
            com.riyo.app.domain.engine.Visibility.notice(repo.periods(0), t0 + 38 * min)))
        // The next heartbeat is on time: nothing more is recorded, nothing repeats.
        assertNull(repo.alive(t0 + 42 * min)); assertEquals(1, posted.size)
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

    @Test fun f4_inRiyo_theGapIsRecorded_butNoNotification() = runBlocking {
        inRiyo = true
        repo.onConnected(t0); repo.alive(t0)
        assertNotNull(repo.alive(t0 + 40 * min)); assertTrue(posted.isEmpty())
    }
}
