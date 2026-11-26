package com.riyo.app.ui

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.AwaitTestDbIdle
import com.riyo.app.ReadFailingTestApplication
import com.riyo.app.recordingUncaught
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * S4 (owner, 26 Nov 2026): the three false stand-ins are fixed. A fault in Home's hold-back, the Riyo glyph's count or the
 * suggestion count used to become "no hold-back" (which allows "Nothing needs you") or 0 even when it was a bug, not storage.
 * Now any fault there (not only a storage one) is the explicit storage-read state; never calm, never zero.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = ReadFailingTestApplication::class)
class StorageReadStandInsTest {
    @get:Rule val idle = AwaitTestDbIdle()
    private val app get() = ApplicationProvider.getApplicationContext<ReadFailingTestApplication>()
    private val bug = { IllegalArgumentException("a fault in the read, not storage") }

    private fun collectUntilRecorded(flow: Flow<*>): List<Throwable> {
        val uncaught = mutableListOf<Throwable>()
        recordingUncaught(uncaught) {
            val job = CoroutineScope(Dispatchers.Main.immediate).launch { runCatching { flow.collect { } } }
            val end = System.currentTimeMillis() + 10_000
            while (app.container.reads.problem.value == null && System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
            repeat(3) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
            job.cancel()
        }
        app.failDbReads.set(false); app.failSettingsReads.set(false)
        return uncaught
    }

    @Test fun holdBack_aNonStorageFault_isTheExplicitState_neverNoHoldBack() {
        app.dbFailure.set(bug); app.failDbReads.set(true)
        val uncaught = collectUntilRecorded(HomeViewModel(app.container).holdBack)
        assertEquals("HomeViewModel.holdBack", app.container.reads.problem.value?.where)
        assertTrue("not a crash either", uncaught.isEmpty())
    }

    @Test fun inRiyo_aNonStorageFault_isTheExplicitState_neverZero() {
        app.dbFailure.set(bug); app.failDbReads.set(true)
        val uncaught = collectUntilRecorded(HomeViewModel(app.container).inRiyo)
        assertEquals("HomeViewModel.inRiyo", app.container.reads.problem.value?.where)
        assertTrue("not a crash either", uncaught.isEmpty())
    }

    @Test fun suggestionCount_aNonStorageFault_isTheExplicitState_neverZero() {
        // Its only direct read is the settings flow, which Home's other flows share: a non-storage fault there also (and rightly,
        // as before) crashes those flows, which would leak into later tests. So the operator its chain ends in (pinned by
        // ScreenFlowsGuardTest.s4_...) is checked here on a failing flow of the same shape.
        val count: Flow<Int> = kotlinx.coroutines.flow.flow<Int> { throw IllegalStateException("a fault in the read, not storage") }
            .storageRead(app.container, "HomeViewModel.suggestionCount").faultIsExplicit(app.container, "HomeViewModel.suggestionCount")
        val uncaught = collectUntilRecorded(count)
        assertEquals("HomeViewModel.suggestionCount", app.container.reads.problem.value?.where)
        assertTrue("not a crash either", uncaught.isEmpty())
    }

    @Test fun otherQuietCatches_keepTodaysBehaviourForANonStorageFault() {
        // S4 changes only the three false stand-ins; e.g. the glimpses still hide on a bug (a non-storage fault is not recorded there).
        app.dbFailure.set(bug); app.failDbReads.set(true)
        val vm = HomeViewModel(app.container)
        val uncaught = mutableListOf<Throwable>()
        recordingUncaught(uncaught) {
            val job = CoroutineScope(Dispatchers.Main.immediate).launch { runCatching { vm.packages.collect { } } }
            val end = System.currentTimeMillis() + 3_000
            while (app.dbFailures.get() == 0 && System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
            repeat(5) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
            job.cancel()
        }
        app.failDbReads.set(false)
        assertTrue("sanity: the read failed", app.dbFailures.get() > 0)
        assertEquals("a bug is not the storage state there", null, app.container.reads.problem.value)
        assertTrue(uncaught.isEmpty())
    }
}
