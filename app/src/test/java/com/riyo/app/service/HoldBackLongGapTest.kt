package com.riyo.app.service

import android.app.ApplicationExitInfo
import android.os.Looper
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.AwaitTestDbIdle
import com.riyo.app.RiyoApplication
import com.riyo.app.data.local.BlindPeriodEntity
import com.riyo.app.data.repository.VisibilityRepository
import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.engine.LivenessModel.ExitRecord
import com.riyo.app.ui.HomeViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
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
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicReference

/**
 * MD-1 (RECHECK_118_M1R2_2026-11-26; owner's line "Storage fix MD-1", 26 Nov 2026): Home, the widget and the shade also count the
 * gaps that are still open or ended in the last 2 days, not only those that started in them. A gap that started more than 2 days
 * ago (a long storage pause) and is still open, or ended recently, holds back the calm claim under the existing A18 rule
 * ([com.riyo.app.domain.engine.Visibility.holdBack]: an open one always; a closed one of 10 minutes or more for 24 h).
 *
 * Through the real surfaces: Home's [HomeViewModel.holdBack], the widget's [summary] and the shade's [ShadeRefresher.fullyObservedNow]
 * and [ShadeRefresher.compute], on the app's real database, with Riyo observing now (access granted, connected, a fresh sign of life).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HoldBackLongGapTest {
    @get:Rule val idle = AwaitTestDbIdle()
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val c get() = app.container
    private val min = 60_000L
    private val hour = 60 * min
    private val day = 24 * hour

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
        RiyoNotificationListener.markObservedForTests(null, null)
        Settings.Secure.putString(app.contentResolver, NotificationAccess.LISTENERS_SETTING, "")
    }

    private fun insert(start: Long, end: Long?): Long = runBlocking {
        c.database.visibility().insertPeriod(BlindPeriodEntity(start = start, end = end, reason = VisibilityRepository.REASON_UNOBSERVED))
    }

    private fun pump(maxMs: Long, done: () -> Boolean) {
        val end = System.currentTimeMillis() + maxMs
        while (!done() && System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
    }

    /**
     * Home's hold-back, as Home computes it: waits (polling) up to [waitMs] for a non-null value. When none came, a liveness control
     * opens a new gap now and requires Home to see it, so the null was Home's real answer and not a flow that never ran. Call it
     * last in a test (the control adds a row).
     */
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

    /** The surfaces hold back; [startOfHeld] is the start of the gap Home must name. */
    private fun assertHeldBack(startOfHeld: Long, why: String) {
        assertFalse("widget: no All clear ($why)", widgetCalm())
        assertFalse("shade: not fully observed ($why)", shadeCalm())
        assertTrue("shade: never the calm tone ($why)", shadeHoldBackTone() != com.riyo.app.domain.engine.ShadeTone.CALM)
        assertEquals("Home holds back on this gap ($why)", startOfHeld, homeHoldBack(10_000)?.start)
    }

    private fun assertCalm(why: String) {
        assertTrue("widget: All clear ($why)", widgetCalm())
        assertTrue("shade: fully observed ($why)", shadeCalm())
        assertNull("Home: no hold-back ($why)", homeHoldBack(2_000))
    }

    @Test fun control_noGap_allThreeSurfacesAreCalm_soTheTestsBelowReallyCheckTheHoldBack() {
        assertCalm("no gap at all")
    }

    @Test fun aGapStartedThreeDaysAgo_stillOpen_homeWidgetAndShadeHoldBack() {
        val now = System.currentTimeMillis()
        val start = now - 3 * day
        insert(start, null)
        assertHeldBack(start, "open since 3 days ago")
    }

    @Test fun aGapStartedThreeDaysAgo_endedAnHourAgo_isHeldBackFor24Hours() {
        val now = System.currentTimeMillis()
        val start = now - 3 * day
        insert(start, now - hour)
        assertHeldBack(start, "3 days long, ended 1 h ago")
    }

    @Test fun aGapStartedThreeDaysAgo_ended25HoursAgo_theExisting24HourRuleHasExpiredIt() {
        val now = System.currentTimeMillis()
        insert(now - 3 * day, now - 25 * hour)
        assertTrue("sanity: it is selected for the hold-back (ended in the last 2 days)",
            runBlocking { c.visibility.holdBackPeriods(now - 2 * day) }.any { it.start == now - 3 * day })
        assertCalm("ended 25 h ago: past the 24 h hold-back")
    }

    @Test fun aGapStartedAndEndedThreeDaysAgo_isNotCounted() {
        val now = System.currentTimeMillis()
        insert(now - 3 * day, now - 3 * day + hour)
        assertTrue("not selected", runBlocking { c.visibility.holdBackPeriods(now - 2 * day) }.isEmpty())
        assertCalm("started and ended 3 days ago")
    }

    @Test fun shortGaps_unchanged_under10MinutesRecordOnly_10MinutesOrMoreHeldBackFor24Hours() {
        val now = System.currentTimeMillis()
        insert(now - hour, now - hour + 5 * min)                         // 5 minutes, ended 55 min ago: record only
        insert(now - 26 * hour, now - 26 * hour + 15 * min)              // 15 minutes, ended about 26 h ago: expired
        assertCalm("a 5-minute gap and an expired 15-minute gap")
    }

    @Test fun aShortRecentGapOf10MinutesOrMore_stillHeldBack_unchanged() {
        val now = System.currentTimeMillis()
        val start = now - 3 * hour
        insert(start, start + 15 * min)
        assertHeldBack(start, "15 minutes, ended 2 h 45 min ago")
    }

    @Test fun selection_holdBackAddsOpenAndRecentlyEndedGaps_theStartOnlySelectionOtherScreensUseIsUnchanged() = runBlocking {
        val now = System.currentTimeMillis()
        val since = now - 2 * day
        val open = insert(now - 3 * day, null)
        val endedRecently = insert(now - 3 * day + 2 * hour, now - hour)
        insert(now - 3 * day + 4 * hour, now - 3 * day + 5 * hour)         // started and ended before the window
        val recent = insert(now - hour, now - 30 * min)
        assertEquals("Home, the widget and the shade: started, still open or ended in the window (newest start first)",
            listOf(recent, endedRecently, open), c.visibility.holdBackPeriods(since).map { it.id })
        assertEquals("the same through the flow Home observes",
            listOf(recent, endedRecently, open), kotlinx.coroutines.withTimeout(10_000) { c.visibility.observeHoldBackPeriods(since).first() }.map { it.id })
        assertEquals("the start-only selection (Dio's gap screens, the Centre, the trust check) is unchanged",
            listOf(recent), c.visibility.periods(since).map { it.id })
    }

    @Test fun storagePauseLongerThanTwoDays_thenTryAgain_homeIsNotCalm() {
        // The pause: a storage read failed 3 days ago (the app's job opens the unobserved period at the failure time, M-1 R2).
        val failedAt = System.currentTimeMillis() - 3 * day
        runBlocking { c.visibility.onStorageReadFailed(failedAt) }
        assertEquals("open from the failure", listOf<Pair<Long, Long?>>(failedAt to null), runBlocking { c.visibility.periods(0) }.map { it.start to it.end })
        // Try again more than 2 days later: Runtime.exit 20 s before the new process connects (REASON_EXIT_SELF, API 30+).
        val restartAt = System.currentTimeMillis()
        runBlocking {
            VisibilityRepository(c.database, exits = { listOf(ExitRecord(restartAt - 20_000L, ApplicationExitInfo.REASON_EXIT_SELF)) })
                .onConnected(restartAt)
        }
        RiyoNotificationListener.markObservedForTests(true)              // the new process is observing now
        assertEquals("the whole pause is recorded: from the failure to the restart",
            listOf<Pair<Long, Long?>>(failedAt to restartAt), runBlocking { c.visibility.periods(0) }.map { it.start to it.end })
        assertTrue("MD-1 itself: the start-only selection misses it", runBlocking { c.visibility.periods(restartAt - 2 * day) }.isEmpty())
        assertHeldBack(failedAt, "a 3-day storage pause ended by Try again just now")
    }
}
