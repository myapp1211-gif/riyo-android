package com.riyo.app.service

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Regression: the listener's own scope had no exception handler, so a catch-up whose retention step failed (storage
 * unavailable; here a table it prunes is gone) escaped as an uncaught coroutine failure: an app crash on a phone, and
 * UncaughtExceptionsBeforeTest in the next test. A failure must be logged and contained, like the app scope's.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ListenerFailureContainmentTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private lateinit var listener: RiyoNotificationListener

    @Before fun setUp() {
        RiyoNotificationListener.setReconcilingForTests(false)
        listener = Robolectric.buildService(RiyoNotificationListener::class.java).create().get()
    }

    @After fun tearDown() {
        joinListenerWork()
        RiyoNotificationListener.setReconcilingForTests(false)
    }

    /** Wait (bounded) until the listener's own background work has finished, so none of it outlives this test. */
    private fun joinListenerWork() {
        val field = RiyoNotificationListener::class.java.getDeclaredField("scope").apply { isAccessible = true }
        val job = (field.get(listener) as kotlinx.coroutines.CoroutineScope).coroutineContext[kotlinx.coroutines.Job]!!
        val deadline = System.currentTimeMillis() + 10_000
        while (job.children.any { it.isActive } && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        check(job.children.none { it.isActive }) { "the listener's background work did not finish" }
    }

    @Test fun aFailedCatchUp_isContained_neverEscapesToTheNextTest() {
        kotlinx.coroutines.test.runTest { }      // as in a full run: an earlier test scope has enabled the coroutine-test collector
        // The catch-up's retention step (outside any runCatching) prunes event_ledger: it will fail.
        app.container.database.openHelper.writableDatabase.execSQL("DROP TABLE event_ledger")
        listener.reconcileNow()
        joinListenerWork()
        kotlinx.coroutines.test.runTest { }      // throws UncaughtExceptionsBeforeTest if the failure escaped
    }
}
