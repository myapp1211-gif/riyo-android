package com.riyo.app.applock

import android.content.Intent
import android.net.Uri
import android.view.WindowManager
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.HealthRationaleActivity
import com.riyo.app.MainActivity
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.lock.AuthResult
import com.riyo.app.domain.lock.LockPurpose
import com.riyo.app.domain.lock.LockState
import com.riyo.app.ui.IncomingCard
import com.riyo.app.ui.LaunchRoute
import com.riyo.app.ui.Routes
import com.riyo.app.ui.lock.AppLockWords
import com.riyo.app.ui.lock.LOCK_SCREEN_TAG
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Core Amendment D clauses (2), (5) and (12), with the real MainActivity and HealthRationaleActivity (readiness 2.6 test 2):
 * for every way in, nothing of Riyo is composed until the phone's own prompt succeeds, and what the entry carried (a route,
 * a shared image) waits and is delivered after unlocking. The phone's prompt is the [FakeCredential].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppLockGateTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val lock get() = app.container.appLock
    private val phone = FakeCredential()
    private var main: ActivityScenario<MainActivity>? = null
    private var health: ActivityScenario<HealthRationaleActivity>? = null

    @Before fun lockOn() {
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        lock.credentialFor = { phone }
        runBlocking {
            app.container.settings.setOnboardingDone(true)
            app.container.settings.setAppLock(true)
            withTimeout(10_000) { lock.view.first { it.state == LockState.LOCKED } }
        }
    }

    @After fun close() {
        runCatching { main?.close() }; runCatching { health?.close() }
        LaunchRoute.pending.value = null; IncomingCard.pending.value = null
        runCatching { app.container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
        Thread.sleep(300)
    }

    private fun settle() { repeat(3) { compose.mainClock.advanceTimeBy(300); compose.waitForIdle() } }
    private fun lockScreenShown() = compose.onAllNodes(hasTestTag(LOCK_SCREEN_TAG)).fetchSemanticsNodes().isNotEmpty()
    /** Every text on screen; while locked only the lock screen's own words may be there. */
    private fun texts(): List<String> = compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().flatMap { root ->
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
            (n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.map { it.text }.orEmpty()) + n.children.flatMap(::walk)
        walk(root)
    }
    private fun assertOnlyTheLockScreen(where: String) {
        settle()
        assertTrue("$where: the lock screen is shown", lockScreenShown())
        val allowed = setOf(AppLockWords.LOCKED_TITLE, AppLockWords.UNLOCK_BUTTON) + AppLockWords.ALL
        val extra = texts().filterNot { it in allowed }
        assertTrue("$where: nothing of Riyo is composed under the lock, found $extra", extra.isEmpty())
    }
    private fun unlock() {
        assertTrue("the lock screen asked the phone by itself", phone.asked.isNotEmpty())
        compose.runOnIdle { lock.onAuthResult(LockPurpose.UNLOCK, AuthResult.Success()) }
        settle()
        assertFalse("unlocked: the lock screen is gone", lockScreenShown())
        assertTrue("unlocked: Riyo's screens are composed", texts().any { it !in AppLockWords.ALL })
    }

    @Test fun launcher_isGated_thenOpens() {
        main = ActivityScenario.launch(MainActivity::class.java)
        assertOnlyTheLockScreen("launcher")
        unlock()
    }

    @Test fun riyoNotificationRoute_waitsUntilUnlock_thenIsDelivered() {
        main = ActivityScenario.launch(Intent(app, MainActivity::class.java).putExtra(LaunchRoute.EXTRA, Routes.CENTRE))
        assertOnlyTheLockScreen("notification route")
        assertEquals("the route waits while locked", Routes.CENTRE, LaunchRoute.pending.value)
        unlock()
        assertNull("delivered after unlock", LaunchRoute.pending.value)
    }

    @Test fun oneNotificationsDetail_waitsUntilUnlock() {
        main = ActivityScenario.launch(Intent(app, MainActivity::class.java).putExtra(LaunchRoute.EXTRA, "notification/42"))
        assertOnlyTheLockScreen("notification detail")
        assertEquals("notification/42", LaunchRoute.pending.value)
        unlock()
        assertNull(LaunchRoute.pending.value)
    }

    @Test fun widgetSummaryBirthdayTrustAndTileIntents_allLandInTheSameGate() {
        // Outside.kt (widget, calm summary, moments), BirthdayAlerts, TrustNotice and the tiles all open MainActivity with
        // FLAG_ACTIVITY_NEW_TASK and no extra (AppLockEntryScanTest checks that no other activity is ever opened).
        main = ActivityScenario.launch(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        assertOnlyTheLockScreen("widget / summary / alert")
        unlock()
    }

    @Test fun shareIntoRiyo_andOpenImageWithRiyo_waitUntilUnlock() {
        val image = Uri.parse("content://com.example.photos/1")
        main = ActivityScenario.launch(Intent(app, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, image))
        assertOnlyTheLockScreen("share")
        assertEquals("the shared image waits while locked", image, IncomingCard.pending.value)
        main?.close(); IncomingCard.pending.value = null
        main = ActivityScenario.launch(Intent(app, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setDataAndType(image, "image/jpeg"))
        assertOnlyTheLockScreen("open with")
        assertEquals(image, IncomingCard.pending.value)
    }

    @Test fun aNewIntentWhileLocked_isGatedToo() {
        // (Robolectric.buildActivity was tried first: its activity left Compose not idle for the UI tests that follow.)
        main = ActivityScenario.launch(MainActivity::class.java)
        assertOnlyTheLockScreen("first")
        main!!.onActivity { a ->
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                .callActivityOnNewIntent(a, Intent(app, MainActivity::class.java).putExtra(LaunchRoute.EXTRA, Routes.CENTRE))
        }
        assertOnlyTheLockScreen("onNewIntent")
        assertEquals(Routes.CENTRE, LaunchRoute.pending.value)
    }

    @Test fun recreation_split_screen_and_returnFromRecents_stayLocked() {
        main = ActivityScenario.launch(MainActivity::class.java)
        assertOnlyTheLockScreen("first")
        main!!.recreate()                                   // rotation, split screen resize, dark-mode change
        assertOnlyTheLockScreen("recreated")
        main!!.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)   // another app on top / Recents
        main!!.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        assertOnlyTheLockScreen("back from another app")
    }

    // The 1-minute rule itself is tested with an injected clock in AppLockRulesTest (clause4_*), and on the API 35 emulator.
    // Advancing Robolectric's system clock here left Compose's frame clock behind for the tests that follow (AppNotIdle).
    @Test fun afterUnlock_aShortTimeAwayStaysOpen_andTheScreenTurningOff_locksAtOnce() {
        main = ActivityScenario.launch(MainActivity::class.java)
        assertOnlyTheLockScreen("first"); unlock()
        main!!.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        main!!.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        settle(); assertFalse("back within the minute: still open", lockScreenShown())
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertOnlyTheLockScreen("screen off")
    }

    @Test fun healthConnectPage_isGatedToo_qd1() {
        health = ActivityScenario.launch(HealthRationaleActivity::class.java)
        assertOnlyTheLockScreen("Health Connect page")
        unlock()
        assertTrue(texts().contains("How Riyo uses Health Connect"))
    }

    @Test fun clause12_eraseEverything_isNotReachableWhileLocked() {
        main = ActivityScenario.launch(MainActivity::class.java)
        assertOnlyTheLockScreen("locked")
        assertTrue(compose.onAllNodes(hasText("Erase", substring = true)).fetchSemanticsNodes().isEmpty())
    }

    @Test fun clause9_screenshotSwitch_setsFlagSecure_withTheLockOnOrOff_inThisDebugBuild_qd2() {
        fun secure(a: android.app.Activity) = (a.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        main = ActivityScenario.launch(MainActivity::class.java); settle()
        runBlocking { app.container.settings.setScreenshotBlock(true); withTimeout(10_000) { lock.view.first { it.prefs?.screenshotBlock == true } } }
        settle()
        main!!.onActivity { assertTrue("switch on, lock on", secure(it)) }
        compose.runOnIdle { lock.onAuthResult(LockPurpose.UNLOCK, AuthResult.Success()) }
        lock.turnOff(phone); compose.runOnIdle { lock.onAuthResult(LockPurpose.TURN_OFF, AuthResult.Success()) }
        runBlocking { withTimeout(10_000) { lock.view.first { it.state == LockState.NO_LOCK } } }
        settle()
        main!!.onActivity { assertTrue("switch on, lock off (D-Q5 yes)", secure(it)) }
        runBlocking { app.container.settings.setScreenshotBlock(false); withTimeout(10_000) { lock.view.first { it.prefs?.screenshotBlock == false } } }
        settle()
        main!!.onActivity { assertFalse("switch off, lock off, debug build, API 34: D-8 option C unchanged (nothing)", secure(it)) }
        health = ActivityScenario.launch(HealthRationaleActivity::class.java)
        runBlocking { app.container.settings.setScreenshotBlock(true); withTimeout(10_000) { lock.view.first { it.prefs?.screenshotBlock == true } } }
        settle()
        health!!.onActivity { assertTrue("every Riyo screen: the Health Connect page too", secure(it)) }
    }

    @Test fun clause7_failuresThroughTheRealApp_deleteNothing_andChangeNoSetting() {
        runBlocking { app.container.repository.loadDemoData() }
        val before = runBlocking { app.container.repository.observeAll().first().size }
        val settingsBefore = runBlocking { app.container.settings.current() }
        val keysBefore = runBlocking { app.container.settings.keyCount() }
        main = ActivityScenario.launch(MainActivity::class.java)
        assertOnlyTheLockScreen("locked")
        repeat(50) { i ->
            compose.runOnIdle { lock.onAuthResult(LockPurpose.UNLOCK, if (i % 2 == 0) AuthResult.Cancelled else AuthResult.Unavailable) }
            compose.runOnIdle { lock.unlock(phone) }
        }
        settle()
        assertOnlyTheLockScreen("after 50 failures")
        assertTrue(before > 0)
        assertEquals("no row deleted", before, runBlocking { app.container.repository.observeAll().first().size })
        assertEquals("no setting changed", settingsBefore, runBlocking { app.container.settings.current() })
        assertEquals(keysBefore, runBlocking { app.container.settings.keyCount() })
    }

    @Test fun clause6_turningTheLockOnAndOff_changesNoFileOfRiyos() {
        fun snapshot(): Map<String, Long> = app.dataDir.walkTopDown().filter { it.isFile }
            .filterNot { f -> listOf("log", "pilot", "usage", "liveness").any { f.path.contains(it, ignoreCase = true) } }   // developer counters, not data
            .associate { it.relativeTo(app.dataDir).path to it.length() }
        main = ActivityScenario.launch(MainActivity::class.java)
        assertOnlyTheLockScreen("locked"); unlock()
        val before = snapshot()
        lock.turnOff(phone); compose.runOnIdle { lock.onAuthResult(LockPurpose.TURN_OFF, AuthResult.Success()) }
        runBlocking { withTimeout(10_000) { lock.view.first { it.state == LockState.NO_LOCK } } }
        lock.turnOn(phone)
        runBlocking { withTimeout(10_000) { lock.view.first { it.state == LockState.UNLOCKED } } }
        assertEquals("no key file, database or other file changed (settings live in the test's in-memory store)", before, snapshot())
    }
}
