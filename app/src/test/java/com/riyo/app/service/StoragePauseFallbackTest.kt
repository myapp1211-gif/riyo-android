package com.riyo.app.service

import android.app.ApplicationExitInfo
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.AwaitTestDbIdle
import com.riyo.app.ReadFailingTestApplication
import com.riyo.app.data.repository.VisibilityRepository
import com.riyo.app.domain.engine.LivenessModel.ExitRecord
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M-1 R2, the liveness-ring fallback: when the database's reads fail, the open-period check can't be read, so no period is inserted
 * (never a second open one). The failure time is in the liveness ring (a file outside the database) first, and the next good start
 * records the pause from it, whatever exit Android recorded. The database here fails every query while [ReadFailingTestApplication.failDbReads]
 * is set, as a damaged page or a closed database fails on a phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = ReadFailingTestApplication::class)
class StoragePauseFallbackTest {
    @get:Rule val idle = AwaitTestDbIdle()
    private val app get() = ApplicationProvider.getApplicationContext<ReadFailingTestApplication>()
    private val c get() = app.container
    private val min = 60_000L
    private val hour = 60 * min

    @Before fun setUp() { java.io.File(app.filesDir, "pilot/liveness.log").delete() }
    @After fun tearDown() { app.failDbReads.set(false) }

    private fun nextProcess(vararg exits: ExitRecord) =
        VisibilityRepository(c.database, exits = { exits.toList() }, storagePauses = { LivenessLog.storagePauses() })

    private fun spans() = runBlocking { c.visibility.periods(0).map { it.start to it.end }.sortedBy { it.first } }

    @Test fun theDatabaseCannotKeepTheOpenPeriod_theNextGoodStartRecordsThePauseFromTheRing() = runBlocking {
        val lastGood = System.currentTimeMillis()
        c.visibility.alive(lastGood)
        val at = lastGood + 2 * min
        app.failDbReads.set(true)
        try { c.visibility.onStorageReadFailed(at) } finally { app.failDbReads.set(false) }
        assertTrue("sanity: the database's reads did fail", app.dbFailures.get() > 0)
        assertEquals("the database could not keep the period: nothing inserted", emptyList<Pair<Long, Long?>>(), spans())
        assertEquals("the failure time is in the liveness ring", listOf(at), LivenessLog.storagePauses())

        // Try again on API 30+: the exit 20 s before the restart would record nothing on its own (H-1).
        val restartAt = at + 3 * hour
        nextProcess(ExitRecord(restartAt - 20_000L, ApplicationExitInfo.REASON_EXIT_SELF)).onConnected(restartAt)
        assertEquals("the whole pause, from the failure to the restart; one period", listOf<Pair<Long, Long?>>(at to restartAt), spans())

        // Used once: a later death records only its own exit-based gap.
        val diedAt = restartAt + hour
        nextProcess(ExitRecord(diedAt, ApplicationExitInfo.REASON_LOW_MEMORY)).onConnected(diedAt + 30 * min)
        assertEquals(listOf<Pair<Long, Long?>>(at to restartAt, diedAt to diedAt + 30 * min), spans())
    }

    @Test fun theOpenPeriodAndTheRingBothExist_oneClosedPeriodOnly() = runBlocking {
        val lastGood = System.currentTimeMillis()
        c.visibility.alive(lastGood)
        val at = lastGood + 2 * min
        c.visibility.onStorageReadFailed(at)                             // reads fine here: the open period is saved, and the ring keeps the time
        assertEquals(listOf<Pair<Long, Long?>>(at to null), spans())
        assertEquals(listOf(at), LivenessLog.storagePauses())
        val restartAt = at + 3 * hour
        nextProcess(ExitRecord(at + hour, ApplicationExitInfo.REASON_EXIT_SELF)).onConnected(restartAt)
        assertEquals("closed once, from the failure; no second period from the ring or the exit", listOf<Pair<Long, Long?>>(at to restartAt), spans())
    }
}
