package com.riyo.app.service

import android.os.Looper
import android.provider.Settings
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.AwaitTestDbIdle
import com.riyo.app.RiyoApplication
import com.riyo.app.data.local.BlindPeriodEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.repository.VisibilityRepository
import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.ui.HomeViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicReference

/**
 * MD-2 (RECHECK_118_MD1_2026-11-26; owner's line "Storage fix MD-2", 26 Nov 2026): the 30-day clean-up keeps a gap that is still
 * open and deletes a closed one by when it ENDED, not by when it began. The retention period itself stays 30 days; Erase still
 * deletes every gap.
 *
 * Through the real clean-up ([com.riyo.app.data.repository.Retention.run], the app's container, the app's real database) and the
 * real reconnect ([RiyoNotificationListener.onListenerConnected]: `visibility.onConnected()` first, then the catch-up whose
 * `retention.run()` used to delete the gap it had just closed). Home, the widget and the shade are then read as in
 * [HoldBackLongGapTest], with Riyo observing now.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RetentionLongGapTest {
    @get:Rule val idle = AwaitTestDbIdle()
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val c get() = app.container
    private val min = 60_000L
    private val hour = 60 * min
    private val day = 24 * hour
    private var listener: RiyoNotificationListener? = null

    @Before fun setUp() {
        Settings.Secure.putString(app.contentResolver, NotificationAccess.LISTENERS_SETTING,
            "${app.packageName}/${RiyoNotificationListener::class.java.name}")
        runBlocking { c.settings.setProcessingEnabled(true); c.settings.setCaptureLocked(false) }
        java.io.File(app.filesDir, "pilot/liveness.log").delete()
        RiyoNotificationListener.setReconcilingForTests(false)
        RiyoNotificationListener.markObservedForTests(true)
        ShadeRefresher.resetForTests()
    }

    @After fun tearDown() {
        listener?.let { runCatching { it.onDestroy() } }
        RiyoNotificationListener.markObservedForTests(null, null)
        Settings.Secure.putString(app.contentResolver, NotificationAccess.LISTENERS_SETTING, "")
    }

    private fun insert(start: Long, end: Long?): Long = runBlocking {
        c.database.visibility().insertPeriod(BlindPeriodEntity(start = start, end = end, reason = VisibilityRepository.REASON_UNOBSERVED))
    }

    private fun stored(): List<Pair<Long, Long?>> = runBlocking { c.visibility.periods(0) }.map { it.start to it.end }
    private fun ids(): Set<Long> = runBlocking { c.visibility.periods(0) }.map { it.id }.toSet()
    private fun cleanUp(now: Long = System.currentTimeMillis()) = runBlocking { c.retention.run(now) }

    private fun pump(maxMs: Long, done: () -> Boolean) {
        val end = System.currentTimeMillis() + maxMs
        while (!done() && System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
    }

    /** Home's hold-back as Home computes it (the same helper as [HoldBackLongGapTest]); its liveness control adds a row, so call it last. */
    private fun homeHoldBack(waitMs: Long): BlindPeriod? {
        val vm = HomeViewModel(c)
        val seen = AtomicReference<BlindPeriod?>(null)
        val job = CoroutineScope(Dispatchers.Main.immediate).launch { vm.holdBack.collect { if (it != null) seen.compareAndSet(null, it) } }
        try {
            pump(waitMs) { seen.get() != null }
            val result = seen.get()
            if (result == null) {
                insert(System.currentTimeMillis(), null)
                pump(10_000) { seen.get() != null }
                assertNotNull("liveness control: Home's hold-back flow was running (it sees a new open gap)", seen.get())
            }
            return result
        } finally { job.cancel() }
    }

    private fun widgetCalm() = runBlocking { summary(app).health.allClear }
    private fun shadeCalm() = runBlocking { ShadeRefresher.fullyObservedNow(app) }
    private fun shadeHoldBackTone() = runBlocking { ShadeRefresher.resetForTests(); ShadeRefresher.compute(app).tone }

    private fun assertHeldBack(startOfHeld: Long, why: String) {
        assertFalse("widget: no All clear ($why)", widgetCalm())
        assertFalse("shade: not fully observed ($why)", shadeCalm())
        assertTrue("shade: never the calm tone ($why)", shadeHoldBackTone() != com.riyo.app.domain.engine.ShadeTone.CALM)
        assertEquals("Home holds back on this gap ($why)", startOfHeld, homeHoldBack(10_000)?.start)
    }

    // ------------------------------------------------------------------------------------------- the clean-up itself

    @Test fun control_aGapThatEnded31DaysAgo_isDeleted_soTheCleanUpReallyRan() {
        val now = System.currentTimeMillis()
        val old = insert(now - 32 * day, now - 31 * day)
        val shortOld = insert(now - 31 * day - hour, now - 31 * day - hour + 5 * min)
        cleanUp(now)
        assertFalse("closed 31 days ago: deleted", old in ids())
        assertFalse("a short gap that began and ended 31 days ago: deleted, as before", shortOld in ids())
    }

    @Test fun aGapStarted35DaysAgo_stillOpen_survivesTheCleanUp() {
        val now = System.currentTimeMillis()
        val start = now - 35 * day
        insert(start, null)
        cleanUp(now)
        assertEquals("the open gap is kept", listOf<Pair<Long, Long?>>(start to null), stored())
    }

    @Test fun aGapStarted35DaysAgo_closedADayAgo_survivesTheCleanUp() {
        val now = System.currentTimeMillis()
        val start = now - 35 * day
        insert(start, now - day)
        cleanUp(now)
        assertEquals("kept until 30 days after it ended", listOf<Pair<Long, Long?>>(start to now - day), stored())
    }

    @Test fun mixed_keepsOpenAndRecentlyEnded_deletesOnlyThoseThatEndedMoreThan30DaysAgo() {
        val now = System.currentTimeMillis()
        val open = insert(now - 35 * day, null)
        val endedYesterday = insert(now - 40 * day, now - day)
        val ended29 = insert(now - 33 * day, now - 29 * day)
        val ended31 = insert(now - 32 * day, now - 31 * day)
        val recent = insert(now - 2 * hour, now - hour)
        cleanUp(now)
        assertEquals(setOf(open, endedYesterday, ended29, recent), ids())
        assertFalse(ended31 in ids())
        // A later clean-up, 31 days after "yesterday": that one goes too; the open one stays until it is closed.
        cleanUp(now + 31 * day)
        assertEquals(setOf(open), ids())
    }

    // ------------------------------------------------------------------------------------------- reconnect, then the catch-up's clean-up

    @Test fun storagePause35Days_thenTheRealReconnect_keepsTheGap_andHomeWidgetAndShadeHoldBack() {
        // The pause: a storage read failed 35 days ago; the open period starts at the failure (M-1 R2).
        val failedAt = System.currentTimeMillis() - 35 * day
        runBlocking { c.visibility.onStorageReadFailed(failedAt) }
        assertEquals("open from the failure", listOf<Pair<Long, Long?>>(failedAt to null), stored())
        // Try again: the listener connects. onConnected closes the period, then the catch-up runs retention.run().
        val l = Robolectric.buildService(RiyoNotificationListener::class.java).create().get().also { listener = it }
        val before = System.currentTimeMillis()
        l.onListenerConnected()
        RiyoNotificationListener.runningCatchUpForTests()?.let { runBlocking { it.join() } }
        val after = System.currentTimeMillis()
        val rows = stored()
        assertEquals("the one gap is still stored after the catch-up's clean-up", 1, rows.size)
        assertEquals("from the failure", failedAt, rows.single().first)
        val end = rows.single().second
        assertNotNull("closed by the reconnect", end)
        assertTrue("closed at the reconnect", end!! in before..after)
        RiyoNotificationListener.markObservedForTests(true)              // observing now
        assertHeldBack(failedAt, "a 35-day storage pause ended by Try again just now")
    }

    @Test fun accessOff35Days_thenOnConnected_thenTheCleanUp_keepsTheGap_andHomeWidgetAndShadeHoldBack() {
        val lostAt = System.currentTimeMillis() - 35 * day
        runBlocking { c.visibility.onDisconnected(lostAt, VisibilityRepository.REASON_DISCONNECTED) }
        val connectedAt = System.currentTimeMillis()
        runBlocking { c.visibility.onConnected(connectedAt) }            // the order the listener uses: onConnected, then the catch-up
        cleanUp()
        assertEquals("the whole 35 days are kept", listOf<Pair<Long, Long?>>(lostAt to connectedAt), stored())
        assertHeldBack(lostAt, "35 days without access, reconnected just now")
    }

    // ------------------------------------------------------------------------------------------- Erase is unchanged

    @Test fun eraseEverything_stillDeletesEveryGap_openRecentAndOld() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(app, RiyoDatabase::class.java).allowMainThreadQueries().build()
        try {
            val now = System.currentTimeMillis()
            listOf(now - 35 * day to null, now - 35 * day to now - day, now - 32 * day to now - 31 * day, now - hour to now - 30 * min).forEach { (s, e) ->
                db.visibility().insertPeriod(BlindPeriodEntity(start = s, end = e, reason = VisibilityRepository.REASON_UNOBSERVED))
            }
            fun count() = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM blind_periods").use { it.moveToFirst(); it.getInt(0) }
            assertEquals(4, count())
            val report = EraseEverything(app, db, c.settings, relay = null, deleteDatabaseFiles = { emptyList() }).run()
            assertEquals("every gap is gone", 0, count())
            assertFalse("Erase reports nothing left in blind_periods", report.remaining.any { it.contains("blind_periods") })
        } finally { db.close() }
    }

    @Test fun nothingLeftOpen_noGap_theSurfacesAreCalm_control() {
        cleanUp()
        assertTrue("no gap stored", stored().isEmpty())
        assertTrue("widget: All clear (control)", widgetCalm())
        assertTrue("shade: fully observed (control)", shadeCalm())
        assertNull("Home: no hold-back (control)", homeHoldBack(2_000))
    }
}
