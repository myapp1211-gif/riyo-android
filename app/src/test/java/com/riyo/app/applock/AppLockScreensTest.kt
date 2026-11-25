package com.riyo.app.applock

import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.riyo.app.domain.lock.AuthResult
import com.riyo.app.domain.lock.LockPrefs
import com.riyo.app.domain.lock.LockPurpose
import com.riyo.app.service.AppLockController
import com.riyo.app.ui.lock.AppLockGate
import com.riyo.app.ui.lock.AppLockSettingsCard
import com.riyo.app.ui.lock.AppLockUi
import com.riyo.app.ui.lock.AppLockWords
import com.riyo.app.ui.lock.LOCK_SWITCH_TAG
import com.riyo.app.ui.lock.LocalAppLock
import com.riyo.app.ui.lock.SCREENSHOT_SWITCH_TAG
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Core Amendment D clauses (1), (8), (9) and (11) on screen: the Settings card and the lock screen's named states (readiness 2.6 tests 1, 7). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppLockScreensTest {
    @get:Rule val compose = createComposeRule()
    private val clock = 5_000L

    @org.junit.Before fun calm() { com.riyo.app.ui.design.RiyoAmbient.enabled = false }   // no endless ambient animation in tests

    private fun ui(store: FakeLockStore, phone: FakeCredential): AppLockUi =
        AppLockUi(AppLockController(store.state, store::setLock, store::setShots, CoroutineScope(Dispatchers.Unconfined)) { clock }, phone)

    private fun settingsCard(lock: AppLockUi) = compose.setContent {
        RiyoTheme { CompositionLocalProvider(LocalAppLock provides lock) { AppLockSettingsCard() } }
    }

    @Test fun settings_offByDefault_withTheLimitsText() {
        settingsCard(ui(FakeLockStore(), FakeCredential()))
        compose.onNodeWithText(AppLockWords.LOCK_TITLE).assertExists()
        compose.onNodeWithTag(LOCK_SWITCH_TAG).assertIsOff()
        compose.onNodeWithTag(SCREENSHOT_SWITCH_TAG).assertIsOff()
        compose.onNodeWithText(AppLockWords.LIMITS).assertExists()
        compose.onNodeWithText(AppLockWords.SCREENSHOT_SUBTITLE).assertExists()
    }

    @Test fun settings_noScreenLock_theSwitchCannotBeTurnedOn_andSaysWhy() {
        val store = FakeLockStore()
        settingsCard(ui(store, FakeCredential(secure = false)))
        compose.onNodeWithText(AppLockWords.NO_SCREEN_LOCK).assertExists()
        compose.onNodeWithTag(LOCK_SWITCH_TAG).assertIsNotEnabled()
        assertTrue(store.writes.isEmpty())
    }

    @Test fun settings_turningOn_thenOff_asksThePhoneFirst() {
        val store = FakeLockStore(); val phone = FakeCredential()
        val lock = ui(store, phone)
        settingsCard(lock)
        compose.onNodeWithTag(LOCK_SWITCH_TAG).performClick()
        compose.waitForIdle()
        assertEquals(listOf("lock=true"), store.writes)
        compose.onNodeWithTag(LOCK_SWITCH_TAG).assertIsOn()
        assertTrue("turning on asks nothing", phone.asked.isEmpty())
        compose.onNodeWithTag(LOCK_SWITCH_TAG).performClick()
        compose.waitForIdle()
        assertEquals("turning off asks the phone", listOf(LockPurpose.TURN_OFF), phone.asked)
        assertEquals("and nothing is written yet", listOf("lock=true"), store.writes)
        compose.onNodeWithTag(LOCK_SWITCH_TAG).assertIsOn()
        compose.runOnIdle { lock.controller.onAuthResult(LockPurpose.TURN_OFF, AuthResult.Success()) }
        compose.waitForIdle()
        assertEquals(listOf("lock=true", "lock=false"), store.writes)
        compose.onNodeWithTag(LOCK_SWITCH_TAG).assertIsOff()
    }

    @Test fun settings_screenshotSwitch_worksWithTheLockOff() {
        val store = FakeLockStore()
        settingsCard(ui(store, FakeCredential()))
        compose.onNodeWithTag(SCREENSHOT_SWITCH_TAG).performClick(); compose.waitForIdle()
        assertEquals(LockPrefs(lockOn = false, screenshotBlock = true), store.state.value)
        compose.onNodeWithTag(SCREENSHOT_SWITCH_TAG).assertIsOn()
    }

    // ---- the lock screen's named states (clause (8))

    private fun gate(lock: AppLockUi) = compose.setContent { RiyoTheme { AppLockGate(lock) { Text("RIYO CONTENT") } } }

    @Test fun lockScreen_isNamed_andHidesRiyo_untilThePhoneSaysYes() {
        val lock = ui(FakeLockStore(LockPrefs(lockOn = true)), FakeCredential())
        gate(lock)
        compose.onNodeWithText(AppLockWords.LOCKED_TITLE).assertExists()
        compose.onNodeWithText("RIYO CONTENT").assertDoesNotExist()
        compose.runOnIdle { lock.controller.onAuthResult(LockPurpose.UNLOCK, AuthResult.Success()) }
        compose.onNodeWithText("RIYO CONTENT").assertExists()
    }

    @Test fun lockScreen_biometricUnavailable_isNamed() {
        gate(ui(FakeLockStore(LockPrefs(lockOn = true)), FakeCredential(biometrics = false)))
        compose.onNodeWithText(AppLockWords.BIOMETRIC_UNAVAILABLE).assertExists()
        compose.onNodeWithText("RIYO CONTENT").assertDoesNotExist()
    }

    @Test fun lockScreen_tryAgain_isNamed_andTheButtonAsksAgain() {
        val phone = FakeCredential()
        val lock = ui(FakeLockStore(LockPrefs(lockOn = true)), phone)
        gate(lock)
        compose.runOnIdle { lock.controller.onAuthResult(LockPurpose.UNLOCK, AuthResult.Unavailable) }
        compose.onNodeWithText(AppLockWords.TRY_AGAIN).assertExists()
        compose.onNodeWithText(AppLockWords.UNLOCK_BUTTON).performClick()
        compose.waitForIdle()
        assertEquals(2, phone.asked.size)
        compose.onNodeWithText("RIYO CONTENT").assertDoesNotExist()
    }

    @Test fun lockScreen_screenLockRemoved_showsTheRecoveryPath_andNothingIsDeleted() {
        val store = FakeLockStore(LockPrefs(lockOn = true))
        gate(ui(store, FakeCredential(secure = false)))
        compose.onNodeWithText(AppLockWords.SCREEN_LOCK_REMOVED).assertExists()
        compose.onNodeWithText("RIYO CONTENT").assertDoesNotExist()
        assertTrue(store.writes.isEmpty())
    }

    @Test fun lockScreen_cancel_doesNotAskAgainByItself() {
        val phone = FakeCredential()
        val lock = ui(FakeLockStore(LockPrefs(lockOn = true)), phone)
        gate(lock)
        compose.waitForIdle()
        assertEquals("asked once by itself", 1, phone.asked.size)
        compose.runOnIdle { lock.controller.onAuthResult(LockPurpose.UNLOCK, AuthResult.Cancelled) }
        compose.waitForIdle()
        assertEquals("no loop of prompts", 1, phone.asked.size)
        compose.onNodeWithText(AppLockWords.LOCKED_TITLE).assertExists()
    }
}
