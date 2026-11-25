package com.riyo.app.applock

import android.app.Activity
import android.app.KeyguardManager
import android.hardware.biometrics.BiometricManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.HealthRationaleActivity
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.lock.AuthResult
import com.riyo.app.domain.lock.LockPurpose
import com.riyo.app.domain.lock.LockState
import com.riyo.app.service.SystemPhoneCredential
import com.riyo.app.ui.lock.LOCK_SCREEN_TAG
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivity
import org.robolectric.util.ReflectionHelpers

/**
 * M-1 (app lock security review, 25 Nov 2026) through the real [SystemPhoneCredential] and a real gated screen
 * (HealthRationaleActivity, Q-D1): on Android 8 and 10 the phone's own PIN, pattern or password screen
 * (`createConfirmDeviceCredentialIntent`) answers through the screen's activity result, so
 *  - a screen rebuilt while that screen is open (rotation, dark mode, font or split-screen change) must still answer the ask the
 *    controller has in flight (turning the lock off after the phone said yes), and
 *  - a screen that goes away for good with no answer (the task swiped away in Recents) must not leave Unlock doing nothing:
 *    Riyo stays locked, and a new screen's Unlock asks the phone again.
 *
 * Robolectric runs these on its API 34 image (the only images on this machine are 34 and 35; fetching the API 27 and 29 images
 * would need the network). The Android version that SystemPhoneCredential reads (`Build.VERSION.SDK_INT`) is set to 27 or 29
 * only while the lock asks, so the code takes its Android 8 or Android 10 (no fingerprint or face ready) path.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppLockCredentialScreenTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val lock get() = app.container.appLock
    private val realSdk = Build.VERSION.SDK_INT
    /** Every screen built, with its own prompt (the default SystemPhoneCredential, recorded). */
    private val screens = mutableListOf<Pair<ComponentActivity, SystemPhoneCredential>>()
    private var health: ActivityScenario<HealthRationaleActivity>? = null

    @Before fun lockOn() {
        lock.credentialFor = { a -> SystemPhoneCredential(a, lock).also { screens += a to it } }
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)      // the phone has a PIN
        org.robolectric.shadow.api.Shadow.extract<org.robolectric.shadows.ShadowBiometricManager>(app.getSystemService(BiometricManager::class.java))
            .setCanAuthenticate(false)                                                            // no fingerprint or face ready
        runBlocking {
            app.container.settings.setOnboardingDone(true)
            app.container.settings.setAppLock(true)
            withTimeout(10_000) { lock.view.first { it.state == LockState.LOCKED } }
        }
    }

    @After fun close() {
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", realSdk)
        runCatching { health?.close() }
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(false)
        runCatching { app.container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
        Thread.sleep(300)
    }

    /** As on Android [sdk] while [block] runs (only the version checks read it); back to Robolectric's own version after. */
    private fun onAndroid(sdk: Int, block: () -> Unit) {
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", sdk)
        try { block() } finally { ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", realSdk) }
    }
    private fun settle() { repeat(3) { compose.mainClock.advanceTimeBy(300); compose.waitForIdle() } }
    private fun lockScreenShown() = compose.onAllNodes(hasTestTag(LOCK_SCREEN_TAG)).fetchSemanticsNodes().isNotEmpty()
    /** The phone's own credential screen that [a] opened for a result (Robolectric records it; nothing is started). */
    private fun credentialScreenOpenedBy(a: Activity): ShadowActivity.IntentForResult {
        val opened = shadowOf(a).nextStartedActivityForResult
        assertNotNull("the phone's PIN, pattern or password screen was opened", opened)
        assertEquals("android.app.action.CONFIRM_DEVICE_CREDENTIAL", opened!!.intent.action)
        return opened
    }

    private fun lostAnswer_aNewScreenCanAskAgain_andStaysLockedUntilThePhoneSaysYes(sdk: Int) {
        assertTrue("the lock screen's own first ask is used up, so this test asks at Android $sdk", lock.shouldAskByItself())
        health = ActivityScenario.launch(HealthRationaleActivity::class.java); settle()
        assertTrue(lockScreenShown())
        val (first, firstPrompt) = screens.single()
        onAndroid(sdk) { lock.unlock(firstPrompt) }
        credentialScreenOpenedBy(first)
        assertTrue(lock.asking)
        health!!.close(); health = null              // swiped away in Recents: the screen is finished and destroyed, no answer comes
        assertTrue(first.isDestroyed)
        assertEquals("still locked", LockState.LOCKED, lock.view.value.state)

        health = ActivityScenario.launch(HealthRationaleActivity::class.java); settle()
        assertTrue("a new screen shows the lock screen", lockScreenShown())
        val (second, secondPrompt) = screens.last()
        assertNotSame(first, second)
        onAndroid(sdk) { lock.unlock(secondPrompt) }       // what the Unlock button does
        val opened = credentialScreenOpenedBy(second)
        assertEquals("asking again opens nothing by itself", LockState.LOCKED, lock.view.value.state)
        settle(); assertTrue(lockScreenShown())
        assertTrue("delivered", second.activityResultRegistry.dispatchResult(opened.requestCode, Activity.RESULT_OK, null))   // the phone says yes
        settle()
        assertEquals(LockState.UNLOCKED, lock.view.value.state)
        assertFalse(lockScreenShown())
        assertFalse(lock.asking)
    }

    private fun turnOff_screenRebuiltWhileThePhonesScreenIsOpen_theAnswerStillCounts(sdk: Int) {
        lock.unlock(FakeCredential()); lock.onAuthResult(LockPurpose.UNLOCK, AuthResult.Success())
        assertEquals(LockState.UNLOCKED, lock.view.value.state)
        health = ActivityScenario.launch(HealthRationaleActivity::class.java); settle()
        assertFalse(lockScreenShown())
        val (before, beforePrompt) = screens.single()
        onAndroid(sdk) { lock.turnOff(beforePrompt) }       // Settings: turning the lock off asks the phone first
        val opened = credentialScreenOpenedBy(before)
        assertTrue(lock.asking)
        assertTrue("nothing changes before the phone answers", lock.view.value.prefs?.lockOn == true)

        health!!.recreate(); settle()                       // rotation, dark mode, font or split-screen change
        val (after, _) = screens.last()
        assertNotSame(before, after)
        assertTrue("the rebuilt screen is still waiting for the same answer", lock.asking)
        assertTrue("delivered", after.activityResultRegistry.dispatchResult(opened.requestCode, Activity.RESULT_OK, null))   // the phone says yes, to the rebuilt screen
        runBlocking { withTimeout(10_000) { lock.view.first { it.state == LockState.NO_LOCK } } }
        assertFalse(lock.asking)
        assertTrue(lock.view.value.prefs?.lockOn == false)
    }

    private fun turnOff_rebuiltScreen_aCancelKeepsTheLockOn_andTurningOffAsksAgain(sdk: Int) {
        lock.unlock(FakeCredential()); lock.onAuthResult(LockPurpose.UNLOCK, AuthResult.Success())
        health = ActivityScenario.launch(HealthRationaleActivity::class.java); settle()
        val (before, beforePrompt) = screens.single()
        onAndroid(sdk) { lock.turnOff(beforePrompt) }
        val opened = credentialScreenOpenedBy(before)
        health!!.recreate(); settle()
        val (after, afterPrompt) = screens.last()
        assertTrue("delivered", after.activityResultRegistry.dispatchResult(opened.requestCode, Activity.RESULT_CANCELED, null))   // the user backs out
        settle()
        assertFalse("the answer was taken: not waiting any more", lock.asking)
        assertTrue("cancel: the lock stays on", lock.view.value.prefs?.lockOn == true)
        assertEquals(LockState.UNLOCKED, lock.view.value.state)
        onAndroid(sdk) { lock.turnOff(afterPrompt) }
        credentialScreenOpenedBy(after)
        assertTrue("turning off asks again", lock.asking)
    }

    @Test fun m1_android8_unlock_screenSwipedAwayWithNoAnswer_aNewScreenCanAskAgain() = lostAnswer_aNewScreenCanAskAgain_andStaysLockedUntilThePhoneSaysYes(27)
    @Test fun m1_android10_unlock_screenSwipedAwayWithNoAnswer_aNewScreenCanAskAgain() = lostAnswer_aNewScreenCanAskAgain_andStaysLockedUntilThePhoneSaysYes(29)
    @Test fun m1_android8_turnOff_screenRebuilt_thePhonesYesTurnsTheLockOff() = turnOff_screenRebuiltWhileThePhonesScreenIsOpen_theAnswerStillCounts(27)
    @Test fun m1_android10_turnOff_screenRebuilt_thePhonesYesTurnsTheLockOff() = turnOff_screenRebuiltWhileThePhonesScreenIsOpen_theAnswerStillCounts(29)
    @Test fun m1_android8_turnOff_screenRebuilt_aCancelKeepsTheLockOn_andAsksAgain() = turnOff_rebuiltScreen_aCancelKeepsTheLockOn_andTurningOffAsksAgain(27)
}
