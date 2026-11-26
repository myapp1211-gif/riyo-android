package com.riyo.app.service

import androidx.test.core.app.ApplicationProvider
import com.riyo.app.ReadFailingTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * O-2 (owner's notices build addition, 26 Nov 2026; LATER_BUILDS_BATCH_PLAN_2026-11-26 O-2): after Erase everything has begun,
 * nothing is written back to the liveness log. Before the fix, a screen read that failed after Erase closed the database woke the
 * M-1 R2 job, whose time-only `storage_pause` line re-made files/pilot (deleted and checked gone by Erase), so it survived into the
 * fresh start.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = ReadFailingTestApplication::class)
class EraseLivenessLogTest {
    private val app get() = ApplicationProvider.getApplicationContext<ReadFailingTestApplication>()
    private val c get() = app.container
    private val pilot get() = File(app.filesDir, "pilot")
    private val log get() = File(pilot, "liveness.log")

    @Before fun setUp() { log.delete() }
    @After fun tearDown() { app.failDbReads.set(false) }

    @Test fun o2_afterErase_aFailedReadWritesNothingBackToTheLivenessLog() = runBlocking {
        // Control: before Erase, a failed read's time is kept in the ring (M-1 R2 unchanged).
        val before = System.currentTimeMillis()
        c.visibility.onStorageReadFailed(before)
        assertTrue("sanity: the ring is written before Erase", log.readText().contains("\tstorage_pause at=$before"))

        // Off the main thread, as from the Privacy Center. The whole live test app keeps running, so only the files are judged here.
        val report = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            EraseEverything(app, c.database, c.settings, relay = null, deleteDatabaseFiles = { emptyList() }).run()
        }
        assertFalse("${report.remaining}", "diagnostic files" in report.remaining)
        assertFalse("Erase deleted files/pilot", pilot.exists())

        // After Erase the database can't be read (on the phone: Erase closed it). A screen read fails and wakes the M-1 R2 job ...
        app.failDbReads.set(true)
        assertTrue(c.reads.record("EraseLivenessLogTest", android.database.sqlite.SQLiteDiskIOException("disk I/O error (code 10)")))
        // ... and the job's own call, made here directly so the check doesn't depend on its timing.
        c.visibility.onStorageReadFailed(System.currentTimeMillis())
        // Every other line the ring can write, too.
        LivenessLog.blind("unexplained", 1, 0); LivenessLog.suspendNotCounted(1, 0); LivenessLog.sleepReconcile(1, 0); LivenessLog.shortExit(1, 0)
        LivenessLog.previousExit(com.riyo.app.domain.engine.LivenessModel.ExitRecord(before, 10))
        val end = System.currentTimeMillis() + 2_000                       // the app's job runs on its own scope: give it time to act
        while (!pilot.exists() && System.currentTimeMillis() < end) Thread.sleep(20)
        assertFalse("files/pilot is not made again after Erase", pilot.exists())
        assertEquals("nothing to read back at the fresh start", emptyList<Long>(), LivenessLog.storagePauses())
    }
}
