package com.riyo.app.ui.dio.explore

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.AwaitTestDbIdle
import com.riyo.app.RiyoApplication
import com.riyo.app.data.local.BlindPeriodEntity
import com.riyo.app.data.repository.VisibilityRepository
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.engine.VisibilityState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicReference

/**
 * L-A (RECHECK_118_MD1_2026-11-26; owner's line "Storage fix MD-2", 26 Nov 2026): Dio Explore also counts the gaps that are still
 * open or ended in its window (Home's hold-back selection), and decides its calm line ("No live updates in Riyo right now.") by
 * Home's 10-minute rule ([Visibility.holdBack]: open always; closed of 10 minutes or more for 24 h).
 *
 * Through the real [DioExploreViewModel] on the app's real database, then [DioExploreModel.calmAllowed], the one decision the
 * screen's calm line uses (checked below in the screen's source). Riyo's coverage is given as OBSERVING (on screen it comes from
 * rememberDioCoverage), so only the gaps decide.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DioExploreHoldBackTest {
    @get:Rule val idle = AwaitTestDbIdle()
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val c get() = app.container
    private val min = 60_000L
    private val hour = 60 * min
    private val day = 24 * hour

    private fun insert(start: Long, end: Long?): Long = runBlocking {
        c.database.visibility().insertPeriod(BlindPeriodEntity(start = start, end = end, reason = VisibilityRepository.REASON_UNOBSERVED))
    }

    private fun pump(maxMs: Long, done: () -> Boolean) {
        val end = System.currentTimeMillis() + maxMs
        while (!done() && System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
    }

    /** The first loaded state of the real Explore ViewModel (it combines the source, the period and the stored gaps, so loaded = gaps read). */
    private fun explore(): DioExplore {
        val vm = DioExploreViewModel(c)
        val seen = AtomicReference<DioExplore?>(null)
        val job = CoroutineScope(Dispatchers.Main.immediate).launch { vm.state.collect { if (it.loaded) seen.compareAndSet(null, it) } }
        try {
            pump(15_000) { seen.get() != null }
            val e = seen.get()
            assertNotNull("Explore loaded", e)
            return e!!
        } finally { job.cancel() }
    }

    private fun calm(e: DioExplore) = DioExploreModel.calmAllowed(VisibilityState.OBSERVING, e)

    @Test fun control_noGap_theCalmLineIsAllowed_andOnlyWhileObserving() {
        val e = explore()
        assertNull(e.holdBack)
        assertTrue("no gap, observing: calm allowed", calm(e))
        VisibilityState.entries.filter { it != VisibilityState.OBSERVING }.forEach {
            assertFalse("never calm while $it", DioExploreModel.calmAllowed(it, e))
        }
    }

    @Test fun aPauseStarted10DaysAgo_endedAnHourAgo_noCalmLine() {
        val now = System.currentTimeMillis()
        val start = now - 10 * day
        insert(start, now - hour)
        assertTrue("L-A itself: the start-only selection (8 days) misses it", runBlocking { c.visibility.periods(now - 8 * day) }.isEmpty())
        val e = explore()
        assertEquals("Explore holds back on it", start, e.holdBack?.start)
        assertFalse("no calm line straight after the pause", calm(e))
    }

    @Test fun anOpenGapStarted10DaysAgo_noCalmLine() {
        val now = System.currentTimeMillis()
        val start = now - 10 * day
        insert(start, null)
        val e = explore()
        assertEquals(start, e.holdBack?.start)
        assertNull("still open", e.holdBack?.end)
        assertFalse(calm(e))
    }

    @Test fun a15MinuteGap_endedRecently_nowCounts_homes10MinuteRule() {
        val now = System.currentTimeMillis()
        val start = now - 3 * hour
        insert(start, start + 15 * min)
        val e = explore()
        assertEquals(start, e.holdBack?.start)
        assertEquals("the same decision as Home's rule over the same gaps", Visibility.holdBack(runBlocking { c.visibility.holdBackPeriods(now - 8 * day) }, e.now)?.id, e.holdBack?.id)
        assertFalse("15 minutes, ended 2 h 45 min ago: no calm line", calm(e))
    }

    @Test fun a5MinuteGap_stillDoesNotCount() {
        val now = System.currentTimeMillis()
        insert(now - hour, now - hour + 5 * min)
        val e = explore()
        assertNull("under 10 minutes: record only", e.holdBack)
        assertTrue(calm(e))
    }

    @Test fun shortAndOldGaps_asBefore() {
        val now = System.currentTimeMillis()
        insert(now - 26 * hour, now - 26 * hour + 15 * min)             // 15 minutes, ended about 26 h ago: expired
        insert(now - 3 * day, now - 3 * day + 45 * min)                 // 45 minutes, 3 days ago: expired
        insert(now - 9 * day, now - 9 * day + 2 * hour)                 // started and ended before the window
        insert(now - 2 * hour, now - 2 * hour + 3 * min)                 // 3 minutes, recent: record only
        val e = explore()
        assertNull(e.holdBack)
        assertTrue("nothing open, nothing of 10 minutes or more in the last 24 h: calm allowed as before", calm(e))
    }

    @Test fun aRecent45MinuteGap_stillHoldsBack_asBefore() {
        val now = System.currentTimeMillis()
        val start = now - 2 * hour
        insert(start, start + 45 * min)
        val e = explore()
        assertEquals(start, e.holdBack?.start)
        assertFalse(calm(e))
    }

    @Test fun theScreensCalmLine_usesCalmAllowed() {
        val root = listOf(File("."), File("app")).first { File(it, "src/main/AndroidManifest.xml").exists() }.canonicalFile
        val screen = File(root, "src/main/java/com/riyo/app/ui/dio/explore/DioExploreScreen.kt").readText()
        assertTrue("the screen's `observing` is DioExploreModel.calmAllowed", screen.contains("val observing = DioExploreModel.calmAllowed(coverage, e)"))
        assertTrue("and the calm line is shown only when it holds", screen.contains("if (observing) DioEmptyState(\"No live updates in Riyo right now.\""))
    }
}
