package com.riyo.app.service

import android.app.ApplicationExitInfo
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.AwaitTestDbIdle
import com.riyo.app.RiyoApplication
import com.riyo.app.data.repository.VisibilityRepository
import com.riyo.app.domain.engine.LivenessModel.ExitRecord
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M-1 R2 (RECHECK_118_M1_2026-11-26 H-1 and M-1; owner's line "Storage fix M-1 R2", 26 Nov 2026): from the moment a storage read
 * fails, Riyo can't see. The app opens an unobserved period at the failure time (reads.problem.at); it stays open through the pause
 * and the next good start closes it, whatever Android recorded about the paused process's end. On Android 11+ Try again ends the
 * process with Runtime.exit (ApplicationExitInfo REASON_EXIT_SELF), which before this fix made the next start count only from that
 * exit, and nothing at all when the restart came within 5 minutes of it.
 *
 * "The next process" is a fresh [VisibilityRepository] on the same database (no sign of life in memory, reads usable), with the exit
 * records Android would report (API 30+) or none (API 29 and older). The database works here, so the open period is what is closed;
 * the liveness-ring fallback for a database that can't keep it is [StoragePauseFallbackTest]. This class uses no new API, so it
 * also runs against ef3ad0f8's code (the negative control).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StoragePauseUnobservedTest {
    @get:Rule val idle = AwaitTestDbIdle()
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val c get() = app.container
    private val min = 60_000L
    private val hour = 60 * min

    @Before fun setUp() {
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners",
            android.content.ComponentName(app, RiyoNotificationListener::class.java).flattenToString())
        runBlocking { c.settings.setProcessingEnabled(true); c.settings.setCaptureLocked(false) }
        java.io.File(app.filesDir, "pilot/liveness.log").delete()       // this test's own ring only
    }

    /** A healthy sign of life, then a storage read failure; returns (last sign of life, failure time) once the period is open. */
    private fun healthyThenReadFails(): Pair<Long, Long> = runBlocking {
        val listener = Robolectric.buildService(RiyoNotificationListener::class.java).create().get()
        listener.evidence()
        val lastGood = c.visibility.lastAliveAt()!!
        Thread.sleep(5)                                                  // the failure comes after the last sign of life
        assertTrue(c.reads.record("StoragePauseUnobservedTest", android.database.sqlite.SQLiteDiskIOException("disk I/O error (code 10)")))
        repeat(2) { Thread.sleep(10); listener.evidence() }              // the paused process's heartbeats
        lastGood to awaitOpen()
    }

    /** Waits (polling, up to 10 s; never a fixed sleep) for the app's read-failure job; returns reads.problem.at. Each test asserts the result. */
    private fun awaitOpen(): Long {
        val at = c.reads.problem.value!!.at
        val end = System.currentTimeMillis() + 10_000
        while (open() == null && System.currentTimeMillis() < end) Thread.sleep(5)
        return at
    }

    private fun open() = runBlocking { c.database.visibility().openPeriod() }

    private fun nextProcess(vararg exits: ExitRecord) =
        VisibilityRepository(c.database, exits = { exits.toList() })

    private fun spans() = runBlocking { c.visibility.periods(0).map { it.start to it.end }.sortedBy { it.first } }

    @Test fun readFailure_opensAnUnobservedPeriodAtTheFailureTime() = runBlocking {
        val (lastGood, at) = healthyThenReadFails()
        assertEquals("one period, open from the failure", listOf<Pair<Long, Long?>>(at to null), spans())
        val p = c.visibility.periods(0).single()
        assertEquals("from the moment the read failed", at, p.start)
        assertNull("left open", p.end)
        assertEquals(VisibilityRepository.REASON_UNOBSERVED, p.reason)
        assertEquals("no sign of life saved during the pause", lastGood, c.visibility.lastAliveAt())
        assertTrue("the failure time is also in the liveness ring (the fallback)", LivenessLog.read().any { it.endsWith("\tstorage_pause at=$at") })
    }

    @Test fun tryAgain_api30_exitRecordWithin5Minutes_theNextGoodStartRecordsTheWholePause() = runBlocking {
        val (_, at) = healthyThenReadFails()
        val restartAt = at + 3 * hour
        // Try again: Runtime.exit(0) 20 s before the new process connects (Android records it as REASON_EXIT_SELF).
        nextProcess(ExitRecord(restartAt - 20_000L, ApplicationExitInfo.REASON_EXIT_SELF)).onConnected(restartAt)
        assertEquals("the whole pause, from the failure to the restart; one period", listOf<Pair<Long, Long?>>(at to restartAt), spans())
    }

    @Test fun tryAgain_api30_exitMoreThan5MinutesBeforeTheRestart_stillFromTheFailure() = runBlocking {
        val (_, at) = healthyThenReadFails()
        val exitAt = at + hour
        val restartAt = exitAt + 20 * min
        nextProcess(ExitRecord(exitAt, ApplicationExitInfo.REASON_EXIT_SELF)).onConnected(restartAt)
        assertEquals("from the failure, not from the exit; one period", listOf<Pair<Long, Long?>>(at to restartAt), spans())
    }

    @Test fun androidKillsThePausedProcess_theNextStartRecordsFromTheFailure() = runBlocking {
        val (_, at) = healthyThenReadFails()
        val killedAt = at + 2 * hour
        val restartAt = killedAt + 2 * min
        nextProcess(ExitRecord(killedAt, ApplicationExitInfo.REASON_LOW_MEMORY)).onConnected(restartAt)
        assertEquals(listOf<Pair<Long, Long?>>(at to restartAt), spans())
    }

    @Test fun api29_noExitRecord_theNextStartRecordsFromTheFailure() = runBlocking {
        val (lastGood, at) = healthyThenReadFails()
        assertTrue("sanity: the failure came after the last sign of life", at > lastGood)
        val restartAt = at + 3 * hour
        nextProcess().onConnected(restartAt)
        assertEquals("from the failure time (not the last sign of life); one period", listOf<Pair<Long, Long?>>(at to restartAt), spans())
    }

    @Test fun noDoubleRecording_orOverlap_withTheExitBasedGap() = runBlocking {
        val (_, at) = healthyThenReadFails()
        val restartAt = at + 3 * hour
        // The close uses the open period: one period, no second one from the exit record.
        nextProcess(ExitRecord(restartAt - 20_000L, ApplicationExitInfo.REASON_EXIT_SELF)).onConnected(restartAt)
        assertEquals(listOf<Pair<Long, Long?>>(at to restartAt), spans())
        // A later, ordinary process death: its own exit-based gap only; the old failure time is not used again.
        val diedAt = restartAt + hour
        val againAt = diedAt + 30 * min
        nextProcess(ExitRecord(diedAt, ApplicationExitInfo.REASON_USER_REQUESTED)).onConnected(againAt)
        assertEquals(listOf<Pair<Long, Long?>>(at to restartAt, diedAt to againAt), spans())
    }

    @Test fun aRebindDuringThePause_keepsThePeriodOpen_andSavesNoSignOfLife() = runBlocking {
        val (lastGood, at) = healthyThenReadFails()
        assertNull("not a good start while a read has failed", c.visibility.onConnected(at + hour))
        assertEquals("still open from the failure", listOf<Pair<Long, Long?>>(at to null), spans())
        assertEquals("no sign of life saved", lastGood, c.visibility.lastAliveAt())
        c.visibility.onDisconnected(at + 2 * hour)
        assertEquals("an unbind during the pause keeps the same period", listOf<Pair<Long, Long?>>(at to null), spans())
    }

    @Test fun storageFine_nothingOpens_andTheNextStartIsUnchanged() = runBlocking {
        val listener = Robolectric.buildService(RiyoNotificationListener::class.java).create().get()
        listener.evidence()
        val lastGood = c.visibility.lastAliveAt()!!
        assertTrue(c.storageUsable())
        assertEquals("no period while storage is fine", emptyList<Pair<Long, Long?>>(), spans())
        assertTrue("no failure time in the ring", LivenessLog.read().none { "storage_pause" in it })
        // As before: an exit within 5 minutes of the restart records nothing; no exit record (doubt) records from the last sign of life.
        nextProcess(ExitRecord(lastGood + 3 * hour - 20_000L, ApplicationExitInfo.REASON_EXIT_SELF)).onConnected(lastGood + 3 * hour)
        assertEquals(emptyList<Pair<Long, Long?>>(), spans())
        val later = lastGood + 3 * hour + 2 * hour
        nextProcess().onConnected(later)
        assertEquals(listOf<Pair<Long, Long?>>(lastGood + 3 * hour to later), spans())
        assertFalse(c.reads.problem.value != null)
    }
}
