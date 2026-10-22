package com.riyo.app.service

import android.app.Notification
import android.os.Process
import android.provider.Settings
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** 0.57.2 safety net: a long suspend in the same live process re-reads the shade once, records no gap. Synthetic notifications only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SleepReconcileTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val c get() = app.container
    private lateinit var listener: RiyoNotificationListener
    private var nextId = 1
    private val min = 60_000L
    private val e0 = 10_000_000L

    @Before fun setUp() {
        grant(true)
        runBlocking { c.settings.setProcessingEnabled(true); c.settings.setCaptureLocked(false) }
        listener = Robolectric.buildService(RiyoNotificationListener::class.java).create().get()
    }

    private fun grant(on: Boolean) = Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners",
        if (on) android.content.ComponentName(app, RiyoNotificationListener::class.java).flattenToString() else "")

    private fun post(pkg: String, text: String) {
        val n = NotificationCompat.Builder(app, "c").setContentTitle("Asha").setContentText(text).setSmallIcon(android.R.drawable.ic_dialog_info).build()
        @Suppress("DEPRECATION")
        shadowOf(listener).addActiveNotification(StatusBarNotification(pkg, pkg, nextId++, null, Process.myUid(), 0, 0, n, Process.myUserHandle(), System.currentTimeMillis() - 60_000L))
    }

    private fun stored() = runBlocking { c.repository.observeAll().first().size }
    private fun logged() = PilotLog.read().count { it.kind == "sleep_reconcile" }
    private fun ring() = LivenessLog.read().count { it.contains("sleep_reconcile") }
    private fun gaps() = runBlocking { c.visibility.periods(0).size }

    @Test fun longSuspend_reconcilesExactlyOnce_andRecordsNoGap() = runBlocking {
        post("com.whatsapp", "Call me")
        listener.sleepReconcile(11 * min, e0)
        assertEquals(1, stored()); assertEquals(1, logged()); assertEquals(1, ring()); assertEquals("no gap", 0, gaps())
        assertTrue("minutes only, no package or text", PilotLog.read().last { it.kind == "sleep_reconcile" }.detail.matches(Regex("""\d+m shade=\d+""")))
    }

    @Test fun shortSuspend_doesNothing() = runBlocking {
        post("com.whatsapp", "Call me")
        listener.sleepReconcile(9 * min, e0)
        assertEquals(0, stored()); assertEquals(0, logged())
    }

    @Test fun rateLimited_onceInTenMinutes() = runBlocking {
        post("com.whatsapp", "one")
        listener.sleepReconcile(30 * min, e0)
        post("com.whatsapp", "two")
        listener.sleepReconcile(30 * min, e0 + 9 * min)
        assertEquals(1, logged()); assertEquals(1, stored())
        listener.sleepReconcile(30 * min, e0 + 10 * min)
        assertEquals(2, logged()); assertEquals(2, stored())
    }

    @Test fun notWhilePausedOrLocked() = runBlocking {
        post("com.whatsapp", "x")
        c.settings.setProcessingEnabled(false)
        listener.sleepReconcile(60 * min, e0)
        c.settings.setProcessingEnabled(true); c.settings.setCaptureLocked(true)
        listener.sleepReconcile(60 * min, e0 + 20 * min)
        assertEquals(0, stored()); assertEquals(0, logged())
    }

    @Test fun notWithoutAccess() = runBlocking {
        post("com.whatsapp", "x"); grant(false)
        listener.sleepReconcile(60 * min, e0)
        assertEquals(0, stored()); assertEquals(0, logged())
    }

    @Test fun aRealGapWake_usesTheExistingGapReconcile_once_andNotTheSleepOne() = runBlocking {
        post("com.whatsapp", "Call me")
        val t = System.currentTimeMillis()
        c.visibility.alive(t - 40 * min)             // awake silence of 40 minutes (the test clock does not suspend)
        listener.evidence()
        assertEquals("the gap path ran once", 1, PilotLog.read().count { it.kind == "gap_reconciled" })
        assertEquals("and the sleep one did not", 0, logged())
        assertEquals(1, stored())
    }
}
