package com.riyo.app.rio.n02

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.AwaitTestDbIdle
import com.riyo.app.ReadFailingTestApplication
import com.riyo.app.recordingUncaught
import com.riyo.app.ui.RioDatesUi
import com.riyo.app.ui.RioDatesViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Rio N-02: Birthdays and dates reads storage, so (as every screen flow, ScreenFlowsStorageFailureTest's rule) a failed read is
 * the one explicit storage-read state: no crash, and never "No days yet" in its place (missing data is never shown as empty).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = ReadFailingTestApplication::class)
class RioDatesStorageFailureTest {
    @get:Rule val idle = AwaitTestDbIdle()

    @Test fun aFailedRead_isTheExplicitState_neverACrash_neverAnEmptyList() {
        val app = ApplicationProvider.getApplicationContext<ReadFailingTestApplication>()
        val c = app.container
        app.failDbReads.set(true); app.failSettingsReads.set(true)
        val uncaught = mutableListOf<Throwable>()
        val seen = mutableListOf<RioDatesUi>()
        recordingUncaught(uncaught) {
            val flow = RioDatesViewModel(c).ui
            val job = CoroutineScope(Dispatchers.Main.immediate).launch { runCatching { flow.collect { seen += it } } }
            val end = System.currentTimeMillis() + 10_000
            while (c.reads.problem.value == null && System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
            repeat(3) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
            job.cancel()
        }
        app.failDbReads.set(false); app.failSettingsReads.set(false)
        val p = c.reads.problem.value
        assertNotNull("no explicit storage-read state", p)
        assertEquals("RioDatesViewModel.ui", p!!.where)
        assertEquals("nothing may reach the crash handler", emptyList<String>(), uncaught.map { it.javaClass.name + ": " + it.message })
        assertFalse("never a loaded empty list in place of the failed read", seen.any { it.loaded })
        assertTrue("capture is paused while storage can't be read", !c.storageUsable())
    }
}
