package com.riyo.app.service

import android.app.AlarmManager
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.engine.RebindPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/** 0.57.2: the inexact watchdog: armed/cancelled with pause, cheap decisions, one rebind request after a confirmation, no heavy work. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RebindWatchdogTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val am get() = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val requests = AtomicInteger()
    private var now = 5_000_000L
    private lateinit var oldRequester: (android.content.Context) -> Unit
    private lateinit var oldPolicy: RebindPolicy

    @Before fun setUp() {
        oldRequester = RebindControl.requester; oldPolicy = RebindControl.policy
        RebindControl.requester = { requests.incrementAndGet() }
        RebindControl.policy = RebindPolicy { now }
        // The app's own settings collector calls sync() asynchronously; let it settle with access NOT granted (it can only cancel).
        grant(false)
        kotlinx.coroutines.runBlocking { app.container.settings.setProcessingEnabled(true); app.container.settings.setCaptureLocked(false) }
        Thread.sleep(500)
        RebindWatchdog.cancel(app)
        grant(true)
    }

    private fun grant(on: Boolean) = android.provider.Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners",
        if (on) android.content.ComponentName(app, RiyoNotificationListener::class.java).flattenToString() else "")

    @After fun tearDown() { RebindControl.requester = oldRequester; RebindControl.policy = oldPolicy; RebindWatchdog.cancel(app) }

    @Test fun armedWhileWatching_cancelledWhilePaused_andArmingIsIdempotent() {
        RebindWatchdog.sync(app, paused = false)
        assertEquals(1, am.scheduledAlarms.size)
        RebindWatchdog.sync(app, paused = false); RebindWatchdog.sync(app, paused = false)
        assertEquals("repeated sync never stacks or pushes it back", 1, am.scheduledAlarms.size)
        RebindWatchdog.sync(app, paused = true)
        assertTrue("paused, locked or erased: no watchdog", am.scheduledAlarms.isEmpty())
    }

    @Test fun withoutNotificationAccess_noAlarmIsArmed() {
        grant(false)
        RebindWatchdog.sync(app, paused = false, force = true)
        assertTrue(am.scheduledAlarms.isEmpty())
    }

    @Test fun theAlarmIsAboutFifteenMinutesOut() {
        val before = System.currentTimeMillis()
        RebindWatchdog.arm(app)
        val a = am.scheduledAlarms.single()
        assertTrue(a.triggerAtTime - before in 14 * 60_000L..16 * 60_000L)
    }

    @Test fun bound_noRequest_andRearmed() {
        RebindWatchdog.onAlarm(app, confirmation = false, accessGranted = true, bound = true)
        assertEquals(0, requests.get()); assertEquals(1, am.scheduledAlarms.size)
    }

    @Test fun unboundAtTheTick_waitsForAConfirmation_thenRequestsOnce() {
        RebindWatchdog.onAlarm(app, confirmation = false, accessGranted = true, bound = false)
        assertEquals("not yet: look again in ~2 minutes", 0, requests.get())
        assertEquals("the next tick and the confirmation", 2, am.scheduledAlarms.size)
        RebindWatchdog.onAlarm(app, confirmation = true, accessGranted = true, bound = false)
        assertEquals(1, requests.get())
        val e = PilotLog.read().last { it.kind == "rebind_requested" }
        assertEquals("watchdog n=1", e.detail)
    }

    @Test fun reconnectedBeforeTheConfirmation_noRequest() {
        RebindWatchdog.onAlarm(app, confirmation = false, accessGranted = true, bound = false)
        RebindWatchdog.onAlarm(app, confirmation = true, accessGranted = true, bound = true)
        assertEquals(0, requests.get())
    }

    @Test fun accessRevoked_cancelsAndNeverRequests() {
        RebindWatchdog.arm(app)
        RebindWatchdog.onAlarm(app, confirmation = true, accessGranted = false, bound = false)
        assertEquals(0, requests.get()); assertTrue(am.scheduledAlarms.isEmpty())
    }

    @Test fun theBackOffAppliesToTheWatchdogToo() {
        repeat(5) { RebindControl.policy.tryRequest(); now += 30_000 }
        RebindWatchdog.onAlarm(app, confirmation = true, accessGranted = true, bound = false)
        assertEquals("backed off: no request", 0, requests.get())
    }

    @Test fun eraseCancelsTheWatchdog_source() {
        assertTrue(File(srcRoot(), "service/EraseEverything.kt").readText().contains("RebindWatchdog.cancel(context)"))
    }

    @Test fun watchdogAndRebindPath_haveNoSnoozeCancelNetworkDbShadeOrBlockingSymbols() {
        val forbidden = listOf("snooze", "cancelNotification", "cancelAllNotifications", "activeNotifications", "getActiveNotifications",
            "java.net", "okhttp", "HttpURLConnection", "Socket", "RiyoDatabase", "Dao", "container.", "runBlocking", "goAsync", "setExact",
            "SCHEDULE_EXACT_ALARM", "startForeground", "WorkManager", "Settings.", "settings.current", "PendingResult", "Thread.sleep")
        listOf("service/RebindWatchdog.kt", "service/RebindControl.kt", "domain/engine/RebindPolicy.kt").forEach { f ->
            val code = File(srcRoot(), f).readLines().filterNot { it.trim().let { t -> t.startsWith("*") || t.startsWith("//") || t.startsWith("/*") } }.joinToString("\n")
            forbidden.forEach { assertFalse("$f must not contain $it", code.contains(it)) }
        }
    }

    @Test fun manifest_receiverIsNotExported_noNewPermissionsOrBootReceiver() {
        val m = File(srcRoot(), "../../../../AndroidManifest.xml").readText()
        val r = Regex("""<receiver\s+android:name="\.service\.RebindWatchdogReceiver"\s+android:exported="false"\s*/>""")
        assertTrue(r.containsMatchIn(m))
        assertFalse(m.contains("SCHEDULE_EXACT_ALARM")); assertFalse(m.contains("USE_EXACT_ALARM")); assertFalse(m.contains("RECEIVE_BOOT_COMPLETED"))
        assertFalse(m.contains("FOREGROUND_SERVICE"))
    }

    private fun srcRoot(): File = listOf("src/main/java/com/riyo/app", "app/src/main/java/com/riyo/app").map { File(it) }.first { it.exists() }
}
