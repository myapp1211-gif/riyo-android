package com.riyo.app.service

import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.AppContainer
import com.riyo.app.AwaitTestDbIdle
import com.riyo.app.InMemoryPreferencesStore
import com.riyo.app.RiyoApplication
import com.riyo.app.StorageOpen
import com.riyo.app.data.repository.VisibilityRepository
import com.riyo.app.evidence.CoverageRules
import com.riyo.app.evidence.Domain
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M-1 (REVIEW_0611_118_2026-11-26; owner's fix, 26 Nov 2026): while a storage read has failed, capture and the relay are paused (S3),
 * so that time is not watched time. The heartbeat saves no sign of life, the next good start records the pause as an unobserved
 * interval through the usual gap path, and Dio evidence is not permitted until storage is usable again (a fresh process).
 * The read failure is recorded the way a screen's failed read records it; the database itself keeps working, so what Riyo
 * writes during the pause can be seen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StorageReadLivenessTest {
    @get:Rule val idle = AwaitTestDbIdle()
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val c get() = app.container
    private val hour = 3_600_000L

    @Before fun setUp() {
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners",
            android.content.ComponentName(app, RiyoNotificationListener::class.java).flattenToString())
        runBlocking { c.settings.setProcessingEnabled(true); c.settings.setCaptureLocked(false) }
    }

    private fun failARead(container: AppContainer = c) =
        assertTrue("sanity: recorded as a storage read failure", container.reads.record("StorageReadLivenessTest", android.database.sqlite.SQLiteDiskIOException("disk I/O error (code 10)")))

    /**
     * M-1 R2: waits (up to 10 s, polling; never a fixed sleep) until the app's read-failure job has opened the pause's period, and
     * returns the failure time it must start at (reads.problem.at). A period that never opens fails the assertion that uses it.
     */
    private fun awaitPauseOpened(container: AppContainer = c): Long {
        val at = container.reads.problem.value!!.at
        val end = System.currentTimeMillis() + 10_000
        while (runBlocking { container.database.visibility().openPeriod() } == null && System.currentTimeMillis() < end) Thread.sleep(5)
        return at
    }

    private fun lastDio(container: AppContainer) = runBlocking { container.database.evidence().lastTransition(Domain.DIO.name, CoverageRules.SOURCE_NOTIFICATIONS) }

    @Test fun readFailed_theHeartbeatSavesNoSignOfLife() = runBlocking {
        val listener = Robolectric.buildService(RiyoNotificationListener::class.java).create().get()
        listener.evidence()
        val before = c.visibility.lastAliveAt()
        assertNotNull("sanity: storage usable, the heartbeat saves a sign of life", before)
        Thread.sleep(20); listener.evidence()
        assertNotEquals("sanity: storage usable, each heartbeat moves it on (unchanged behaviour)", before, c.visibility.lastAliveAt())
        val lastGood = c.visibility.lastAliveAt()

        failARead()
        assertFalse(c.storageUsable())
        repeat(3) { Thread.sleep(20); listener.evidence() }
        assertEquals("no liveness write while a read has failed", lastGood, c.visibility.lastAliveAt())
        assertEquals("the only period is the open one from the failure time; the heartbeat recorded no closed one",
            listOf<Pair<Long, Long?>>(awaitPauseOpened() to null), c.visibility.periods(0).map { it.start to it.end })
    }

    @Test fun readFailed_theNextGoodStartRecordsThePauseAsUnobserved() = runBlocking {
        val listener = Robolectric.buildService(RiyoNotificationListener::class.java).create().get()
        listener.evidence()
        val lastGood = c.visibility.lastAliveAt()!!
        failARead()
        repeat(3) { Thread.sleep(20); listener.evidence() }          // the paused process's heartbeats
        val failedAt = awaitPauseOpened()

        // The next process (Try again), three hours later: same database, no sign of life in memory, no exit record (doubt).
        val restartAt = lastGood + 3 * hour
        VisibilityRepository(c.database, exits = { emptyList() }).onConnected(restartAt)
        val gaps = c.visibility.periods(0)
        assertEquals(1, gaps.size)
        assertEquals("from the failure time (reads.problem.at)", failedAt, gaps[0].start)
        assertEquals("to the good start", restartAt, gaps[0].end)
        assertEquals(VisibilityRepository.REASON_UNOBSERVED, gaps[0].reason)
    }

    @Test fun readFailed_dioIsNotPermitted_andIsAgainOnceStorageIsUsable() = runBlocking {
        val t0 = System.currentTimeMillis() + hour
        c.evidence.reconcile(t0)
        assertEquals("sanity: storage fine, Dio permitted (unchanged behaviour)", true, lastDio(c)?.permitted)

        failARead()
        c.evidence.checkPermissions(t0 + hour)
        val paused = lastDio(c)!!
        assertFalse("not permitted while a read has failed", paused.permitted)
        assertEquals(t0 + hour, paused.at)

        // Try again: a fresh process opens the same storage, and no read of it has failed there.
        val next = AppContainer(app, StorageOpen(c.database, null), InMemoryPreferencesStore())
        try {
            next.settings.setProcessingEnabled(true); next.settings.setCaptureLocked(false)
            assertTrue(next.storageUsable())
            next.evidence.checkPermissions(t0 + 2 * hour)
            val back = lastDio(next)!!
            assertTrue("permitted again once storage is usable", back.permitted)
            assertEquals(t0 + 2 * hour, back.at)
        } finally { next.appScope.cancel() }
    }

    @Test fun storageFine_dioStillFollowsPause() = runBlocking {
        val t0 = System.currentTimeMillis() + hour
        c.evidence.reconcile(t0)
        assertEquals(true, lastDio(c)?.permitted)
        c.settings.setProcessingEnabled(false)
        c.evidence.checkPermissions(t0 + hour)
        assertEquals("the existing conditions are kept: paused = not permitted", false, lastDio(c)?.permitted)
        c.settings.setProcessingEnabled(true)
        c.evidence.checkPermissions(t0 + 2 * hour)
        assertEquals(true, lastDio(c)?.permitted)
    }
}
