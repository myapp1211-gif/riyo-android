package com.riyo.app.service

import android.app.Notification
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.ui.SettingsViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import android.os.Looper

/**
 * Approved option A (2026-10-04, device session 17): ERASE → EMPTY → SETUP → RECONCILE WHAT ANDROID STILL SHOWS →
 * NORMAL. Drives the real listener catch-up and the real setup completion; synthetic notifications only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = com.riyo.app.InMemorySettingsTestApplication::class)
class SetupReconcileTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val c get() = app.container
    private lateinit var listener: RiyoNotificationListener
    private var nextId = 1

    @Before fun setUp() = runBlocking {
        // The state Erase Everything leaves: capture locked, setup not done (from a clean DataStore, not whatever an earlier test left).
        c.settings.eraseAll()
        c.settings.setCaptureLocked(true)
        c.settings.setOnboardingDone(false)
        RiyoNotificationListener.setReconcilingForTests(false)
        listener = Robolectric.buildService(RiyoNotificationListener::class.java).create().get()
    }

    @After fun tearDown() {
        // The riyo_settings DataStore outlives this test's app (one JVM, one file): Erase Everything leaves capture LOCKED, which
        // silently stops every later test's ingest (found via ShadeComputeCostTest, which failed only after this class). Put the
        // settings back to the defaults a fresh install has.
        runBlocking { c.settings.eraseAll(); c.settings.setCaptureLocked(false) }
        RiyoNotificationListener.setReconcilingForTests(false)
        RiyoNotificationListener.markObservedForTests(null, null)
    }

    private fun sbn(pkg: String, title: String, text: String): StatusBarNotification {
        val n = NotificationCompat.Builder(app, "c").setContentTitle(title).setContentText(text).setSmallIcon(android.R.drawable.ic_dialog_info).build()
        @Suppress("DEPRECATION")
        return StatusBarNotification(pkg, pkg, nextId++, null, Process.myUid(), 0, 0, n, Process.myUserHandle(), System.currentTimeMillis() - 60_000L)
    }

    /** In the shade now (Android still shows it). */
    private fun active(pkg: String, title: String, text: String): StatusBarNotification =
        sbn(pkg, title, text).also { shadowOf(listener).addActiveNotification(it) }

    /** Connected while capture is locked (after the erase): the connect catch-up stores nothing. */
    private fun connectWhileLocked() = runBlocking {
        listener.onListenerConnected()
        idleUntil { !RiyoNotificationListener.reconciling.value }
        assertEquals("locked: nothing stored", 0, stored())
    }

    /** The user finishes setup: the real ViewModel path. */
    private fun completeSetup() {
        SettingsViewModel(c).completeOnboarding("")
        idleUntil { !RiyoNotificationListener.reconciling.value && runBlocking { !c.settings.current().captureLocked } }
    }

    private fun idleUntil(done: () -> Boolean) = runBlocking {
        withTimeout(20_000) {
            while (true) {
                shadowOf(Looper.getMainLooper()).idle()
                if (done()) break
                kotlinx.coroutines.delay(50)
            }
        }
        RiyoNotificationListener.runningCatchUpForTests()?.join()
    }

    private fun stored(): Int = runBlocking { c.repository.observeAll().first().size }
    private fun storedKeys(): List<String> = runBlocking { c.repository.observeAll().first().map { it.key } }

    // a
    @Test fun a_aNotificationPresentDuringSetup_isIngestedWhenSetupCompletes() {
        val call = active("com.whatsapp", "Asha", "Call me when you're free")
        connectWhileLocked()
        completeSetup()
        assertEquals(listOf(call.key), storedKeys())
    }

    // b
    @Test fun b_everyActiveNotification_isReconciled() {
        val keys = listOf(
            active("com.whatsapp", "Asha", "Call me when you're free"),
            active("com.synthetic.bank", "Bank", "Rs 500 credited to your account"),
            active("com.synthetic.shop", "Delivered", "Your package with order #OD4440004 was delivered."),
        ).map { it.key }
        connectWhileLocked()
        completeSetup()
        assertEquals(keys.toSet(), storedKeys().toSet())
    }

    // c
    @Test fun c_aNotificationRemovedBeforeSetupCompletes_isNotReconstructed() {
        val stays = active("com.whatsapp", "Asha", "Call me when you're free")
        connectWhileLocked()
        // Posted while locked (not stored), then removed from the shade before setup finished: Android no longer shows it.
        val gone = sbn("com.whatsapp", "Ravi", "Running late")
        // onNotificationPosted hands the post to a listener coroutine that nothing can join; under load it can run after setup has
        // unlocked capture, and would then rightly store the post. Run the same handler to completion here, while capture is locked.
        runBlocking { listener.handleForTests(gone, live = true) }
        listener.onNotificationRemoved(gone, null, android.service.notification.NotificationListenerService.REASON_CANCEL)
        completeSetup()
        assertEquals(listOf(stays.key), storedKeys())
        assertFalse(gone.key in storedKeys())
    }

    // d
    @Test fun d_noActiveNotifications_homeMayShowTheEmptyStateOnceReconciled() {
        connectWhileLocked()
        completeSetup()
        assertEquals(0, stored())
        assertFalse(RiyoNotificationListener.reconciling.value)
        val now = System.currentTimeMillis()
        val state = Visibility.state(paused = false, accessGranted = true, connected = true, lastAliveAt = now, now = now,
            reconciling = RiyoNotificationListener.reconciling.value)
        assertEquals(VisibilityState.OBSERVING, state)
        assertTrue("legitimately empty: the all-clear is allowed", Visibility.allClear(state, null))
    }

    // e
    @Test fun e_reconcilingAgain_neverDuplicates() {
        active("com.whatsapp", "Asha", "Call me when you're free")
        active("com.synthetic.bank", "Bank", "Rs 500 credited to your account")
        connectWhileLocked()
        completeSetup()
        val first = storedKeys().sorted()
        repeat(2) { runBlocking { listener.reconcileNow().join() } }
        listener.onListenerConnected(); idleUntil { !RiyoNotificationListener.reconciling.value }
        assertEquals("same rows, no second instance", first, storedKeys().sorted())
        assertEquals(2, stored())
    }

    // f
    @Test fun f_anItemAlreadyStored_isDeduplicated() = runBlocking {
        c.settings.setCaptureLocked(false)
        val known = active("com.whatsapp", "Asha", "Call me when you're free")
        listener.onListenerConnected(); idleUntil { !RiyoNotificationListener.reconciling.value }
        assertEquals(listOf(known.key), storedKeys())
        c.settings.setCaptureLocked(true)                                   // e.g. a setup replay
        completeSetup()
        assertEquals("one row for the same notification", listOf(known.key), storedKeys())
    }

    // Invariant 1: no all-clear before the first read of the shade.
    @Test fun homeCannotSayNothingNeedsYou_untilTheFirstReadAfterSetup() {
        val now = System.currentTimeMillis()
        RiyoNotificationListener.beginSetupReconcile()
        val waiting = Visibility.state(paused = false, accessGranted = true, connected = true, lastAliveAt = now, now = now,
            reconciling = RiyoNotificationListener.reconciling.value)
        assertEquals(VisibilityState.UNKNOWN, waiting)
        assertFalse(Visibility.allClear(waiting, null))
        // Access and connection problems still say what they are.
        assertEquals(VisibilityState.NO_ACCESS, Visibility.state(false, false, true, now, now, reconciling = true))
        assertEquals(VisibilityState.DISCONNECTED, Visibility.state(false, true, false, now, now, reconciling = true))
        // The setup path clears it only once the shade has been read.
        active("com.whatsapp", "Asha", "Call me when you're free")
        connectWhileLocked()
        completeSetup()
        assertFalse(RiyoNotificationListener.reconciling.value)
        assertEquals(1, stored())
    }

    // D-8 (OWNER-D8-1017): observing_since is written once, at the first connect with capture allowed.
    @Test fun d8_observingSince_isWrittenOnceWhenWatchingBegins_notWhileCaptureIsLocked() {
        runBlocking { c.settings.eraseAll() }                         // the app's settings can carry an earlier test's value
        connectWhileLocked()
        assertEquals("a locked connect observes nothing", 0L, runBlocking { c.settings.current().observingSince })
        completeSetup()
        val first = runBlocking { c.settings.current().observingSince }
        assertTrue("recorded at setup completion", first > 0L)
        listener.onListenerConnected()
        idleUntil { !RiyoNotificationListener.reconciling.value }
        assertEquals("a later connect never overwrites it", first, runBlocking { c.settings.current().observingSince })
        runBlocking { c.settings.eraseAll() }                         // leave the shared settings as setUp expects
    }

    // D8-1: the gate is the effective pause (!processingEnabled || captureLocked), the same expression Visibility.state uses.
    @Test fun d8_1_observingSince_isNotRecordedWhileThePauseIsOn_andIsRecordedOnceWhenCaptureRuns() {
        runBlocking { c.settings.eraseAll(); c.settings.setCaptureLocked(false); c.settings.setProcessingEnabled(false) }
        listener.onListenerConnected()
        idleUntil { !RiyoNotificationListener.reconciling.value }
        assertEquals("paused by the user: nothing is captured, nothing recorded", 0L, runBlocking { c.settings.current().observingSince })
        runBlocking { c.settings.setCaptureLocked(true); c.settings.setProcessingEnabled(true) }
        listener.onListenerConnected()
        idleUntil { !RiyoNotificationListener.reconciling.value }
        assertEquals("capture locked still blocks", 0L, runBlocking { c.settings.current().observingSince })
        runBlocking { c.settings.setCaptureLocked(false) }
        listener.onListenerConnected()
        idleUntil { !RiyoNotificationListener.reconciling.value }
        val first = runBlocking { c.settings.current().observingSince }
        assertTrue("capture running: recorded", first > 0L)
        listener.onListenerConnected()
        idleUntil { !RiyoNotificationListener.reconciling.value }
        assertEquals("exactly once", first, runBlocking { c.settings.current().observingSince })
        runBlocking { c.settings.eraseAll() }
    }
}
