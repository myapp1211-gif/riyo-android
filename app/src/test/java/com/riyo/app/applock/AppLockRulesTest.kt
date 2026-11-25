package com.riyo.app.applock

import com.riyo.app.domain.lock.AppLockSession
import com.riyo.app.domain.lock.AuthResult
import com.riyo.app.domain.lock.LockNote
import com.riyo.app.domain.lock.LockPrefs
import com.riyo.app.domain.lock.LockPurpose
import com.riyo.app.domain.lock.LockRead
import com.riyo.app.domain.lock.LockState
import com.riyo.app.service.AppLockController
import com.riyo.app.service.PhoneCredential
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A fake of the phone's own prompt: it records what was asked and answers only when the test says so. */
class FakeCredential(var secure: Boolean = true, var biometrics: Boolean? = true) : PhoneCredential {
    val asked = mutableListOf<LockPurpose>()
    override fun isDeviceSecure() = secure
    override fun biometricsUsable() = biometrics
    override fun authenticate(purpose: LockPurpose) { asked += purpose }
}

/** The two switches, in memory; [writes] counts every write (the no-wipe tests expect none). */
class FakeLockStore(initial: LockPrefs = LockPrefs(), var failWrites: Boolean = false) {
    val state = MutableStateFlow(initial)
    val writes = mutableListOf<String>()
    suspend fun setLock(on: Boolean): Boolean { writes += "lock=$on"; if (failWrites) return false; state.value = state.value.copy(lockOn = on); return true }
    suspend fun setShots(on: Boolean): Boolean { writes += "shots=$on"; if (failWrites) return false; state.value = state.value.copy(screenshotBlock = on); return true }
}

/**
 * Core Amendment D, signed section 3, as pure rules (readiness report section 2.6, tests 1, 4, 6, 7 and Q-D5). JVM only; the
 * clock is injected. Each test names the clause it checks.
 */
class AppLockRulesTest {
    private var clock = 1_000_000L
    private fun controller(store: FakeLockStore, prefs: Flow<LockPrefs> = store.state) =
        AppLockController(prefs, store::setLock, store::setShots, CoroutineScope(Dispatchers.Unconfined)) { clock }

    // ---- clause (1): optional, off by default, only the user turns it on or off; turning it off asks first

    @Test fun clause1_offByDefault_riyoOpensAsBefore() {
        assertEquals(LockPrefs(lockOn = false, screenshotBlock = false), LockPrefs())
        val c = controller(FakeLockStore())
        assertEquals(LockState.NO_LOCK, c.view.value.state)
        assertTrue(c.view.value.state.showsRiyo)
    }

    @Test fun clause1_turningOn_needsAPhoneWithAScreenLock() {
        val store = FakeLockStore(); val c = controller(store)
        c.turnOn(FakeCredential(secure = false))
        assertEquals("nothing written", emptyList<String>(), store.writes)
        assertEquals(LockNote.NO_SCREEN_LOCK, c.view.value.note)
        assertEquals(LockState.NO_LOCK, c.view.value.state)
        c.turnOn(FakeCredential(secure = true))
        assertEquals(listOf("lock=true"), store.writes)
        assertEquals("turned on from inside: this visit stays open", LockState.UNLOCKED, c.view.value.state)
    }

    @Test fun clause1_turningOff_asksThePhoneFirst_andIsRefusedUnlessItSucceeds() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store); val phone = FakeCredential()
        c.unlock(phone); c.onAuthResult(LockPurpose.UNLOCK, AuthResult.Success())
        assertEquals(LockState.UNLOCKED, c.view.value.state)
        c.turnOff(phone)
        assertEquals(listOf(LockPurpose.UNLOCK, LockPurpose.TURN_OFF), phone.asked)
        assertTrue("nothing written before the phone answers", store.writes.isEmpty())
        c.onAuthResult(LockPurpose.TURN_OFF, AuthResult.Cancelled)
        assertTrue("cancel: still on", store.state.value.lockOn); assertTrue(store.writes.isEmpty())
        c.turnOff(phone); c.onAuthResult(LockPurpose.TURN_OFF, AuthResult.Unavailable)
        assertTrue("error: still on", store.state.value.lockOn); assertTrue(store.writes.isEmpty())
        c.turnOff(phone); c.onAuthResult(LockPurpose.TURN_OFF, AuthResult.Success())
        assertEquals(listOf("lock=false"), store.writes)
        assertEquals(LockState.NO_LOCK, c.view.value.state)
    }

    @Test fun clause1_turningOff_isNotOfferedWhileLocked() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store); val phone = FakeCredential()
        c.turnOff(phone)
        assertTrue(phone.asked.isEmpty()); assertTrue(store.writes.isEmpty())
    }

    @Test fun clause1_aResultNobodyAskedFor_changesNothing() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store)
        c.onAuthResult(LockPurpose.UNLOCK, AuthResult.Success())
        c.onAuthResult(LockPurpose.TURN_OFF, AuthResult.Success())
        assertEquals(LockState.LOCKED, c.view.value.state); assertTrue(store.writes.isEmpty())
    }

    // ---- clause (4): 1 minute away (D3 b), screen off, restart

    @Test fun clause4_59SecondsAwayStaysOpen_60SecondsLocks() {
        val s = AppLockSession { clock }
        s.opened()
        s.left(); clock += 59_999; s.returned()
        assertTrue("59.999 s away: still open", s.authenticated)
        s.left(); clock += 60_000; s.returned()
        assertFalse("60 s away: locked", s.authenticated)
        assertEquals(60_000L, AppLockSession.AWAY_LIMIT_MS)
    }

    @Test fun clause4_theScreenTurningOffLocksAtOnce() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store); val phone = FakeCredential()
        c.unlock(phone); c.onAuthResult(LockPurpose.UNLOCK, AuthResult.Success())
        assertEquals(LockState.UNLOCKED, c.view.value.state)
        c.screenOff()
        assertEquals(LockState.LOCKED, c.view.value.state)
    }

    @Test fun clause4_aNewProcessStartsLocked() {
        val store = FakeLockStore(LockPrefs(lockOn = true))
        val first = controller(store); val phone = FakeCredential()
        first.unlock(phone); first.onAuthResult(LockPurpose.UNLOCK, AuthResult.Success())
        assertEquals(LockState.UNLOCKED, first.view.value.state)
        // A phone restart or Riyo's process restarting = a new container = a new controller; nothing about "opened" is stored.
        assertEquals(LockState.LOCKED, controller(store).view.value.state)
        assertTrue("opening wrote nothing to the settings file", store.writes.isEmpty())
    }

    @Test fun clause4_awayIsCountedFromTheLastRiyoScreen() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store); val phone = FakeCredential()
        c.screenStarted(); c.unlock(phone); c.onAuthResult(LockPurpose.UNLOCK, AuthResult.Success())
        c.screenStarted()                    // a second Riyo screen opens over the first (e.g. the Health Connect page)
        c.screenStopped(); clock += 120_000; c.screenStarted()   // one screen stopped, but Riyo never left the screen
        assertEquals(LockState.UNLOCKED, c.view.value.state)
        c.screenStopped(); c.screenStopped(); clock += 60_000; c.screenStarted()
        assertEquals(LockState.LOCKED, c.view.value.state)
    }

    // ---- clause (3): the phone's own prompt; clause (8): named states

    @Test fun clause8_biometricUnavailable_isNamed_andThePhoneCredentialIsAsked() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store); val phone = FakeCredential(biometrics = false)
        c.unlock(phone)
        assertEquals(listOf(LockPurpose.UNLOCK), phone.asked)
        assertEquals(LockNote.BIOMETRIC_UNAVAILABLE, c.view.value.note)
        c.onAuthResult(LockPurpose.UNLOCK, AuthResult.Success(usedFallback = true))
        assertEquals(LockState.UNLOCKED, c.view.value.state)
    }

    @Test fun clause8_temporarilyUnavailable_saysTryAgain_andStaysLocked() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store); val phone = FakeCredential()
        c.unlock(phone); c.onAuthResult(LockPurpose.UNLOCK, AuthResult.Unavailable)
        assertEquals(LockState.LOCKED, c.view.value.state); assertEquals(LockNote.TRY_AGAIN, c.view.value.note)
        val broken = object : PhoneCredential by phone { override fun authenticate(purpose: LockPurpose) = error("prompt refused") }
        c.unlock(broken)
        assertEquals(LockState.LOCKED, c.view.value.state); assertEquals(LockNote.TRY_AGAIN, c.view.value.note)
    }

    @Test fun clause8_screenLockRemovedWhileOn_staysLocked_showsTheRecoveryPath_deletesNothing() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store); val phone = FakeCredential(secure = false)
        c.unlock(phone)
        assertTrue("no prompt without a credential", phone.asked.isEmpty())
        assertEquals(LockState.LOCKED, c.view.value.state)
        assertEquals(LockNote.SCREEN_LOCK_REMOVED, c.view.value.note)
        assertTrue("never turned off, never deleted", store.state.value.lockOn && store.writes.isEmpty())
        // The phone answers "no credential" (removed during the prompt): the same.
        phone.secure = true; c.unlock(phone); c.onAuthResult(LockPurpose.UNLOCK, AuthResult.NoCredential)
        assertEquals(LockNote.SCREEN_LOCK_REMOVED, c.view.value.note); assertEquals(LockState.LOCKED, c.view.value.state)
        // Recovery: a screen lock is set again; the next Unlock asks and opens.
        c.unlock(phone); c.onAuthResult(LockPurpose.UNLOCK, AuthResult.Success())
        assertEquals(LockState.UNLOCKED, c.view.value.state); assertNull(c.view.value.note)
    }

    @Test fun clause3_onePromptAtATime() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store); val phone = FakeCredential()
        c.unlock(phone); c.unlock(phone); c.unlock(phone)
        assertEquals(1, phone.asked.size)
        assertTrue(c.asking)
    }

    @Test fun lockScreen_asksByItselfOncePerLocking() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store); val phone = FakeCredential()
        assertTrue(c.shouldAskByItself()); assertFalse(c.shouldAskByItself())
        c.unlock(phone); c.onAuthResult(LockPurpose.UNLOCK, AuthResult.Success()); c.screenOff()
        assertTrue("locked again: it may ask once more", c.shouldAskByItself())
    }

    // ---- clause (7): failure never deletes

    @Test fun clause7_anyNumberOfFailures_writesNothing_andNeverOpens() {
        val store = FakeLockStore(LockPrefs(lockOn = true, screenshotBlock = true)); val c = controller(store); val phone = FakeCredential()
        repeat(500) { i ->
            c.unlock(phone)
            c.onAuthResult(LockPurpose.UNLOCK, when (i % 3) { 0 -> AuthResult.Cancelled; 1 -> AuthResult.Unavailable; else -> AuthResult.NoCredential })
        }
        assertEquals(500, phone.asked.size)
        assertTrue("no write of any kind", store.writes.isEmpty())
        assertEquals(LockPrefs(lockOn = true, screenshotBlock = true), store.state.value)
        assertEquals(LockState.LOCKED, c.view.value.state)
    }

    // ---- Q-D5: unreadable settings mean "try again", never unlocked

    @Test fun qd5_unreadableSettings_areTryAgain_neverUnlocked_andTryAgainReadsThemAgain() {
        var fail = true
        val store = FakeLockStore(LockPrefs(lockOn = false))
        val prefs = flow { if (fail) throw java.io.IOException("unreadable"); emit(Unit) }.map { store.state.value }
        val c = controller(store, prefs)
        assertEquals(LockState.UNREADABLE, c.view.value.state)
        assertFalse(c.view.value.state.showsRiyo)
        assertEquals(LockNote.TRY_AGAIN, c.view.value.note)
        val phone = FakeCredential()
        c.unlock(phone)
        assertTrue("no prompt while the switches are unknown", phone.asked.isEmpty())
        assertEquals(LockState.UNREADABLE, c.view.value.state)
        fail = false; c.unlock(phone)
        assertEquals("read again: lock off, Riyo opens", LockState.NO_LOCK, c.view.value.state)
        assertTrue(store.writes.isEmpty())
    }

    @Test fun qd5_loadingIsClosed() {
        val s = AppLockSession { clock }
        assertEquals(LockState.LOADING, s.state(LockRead.Loading)); assertFalse(LockState.LOADING.showsRiyo)
        assertEquals(LockState.UNREADABLE, s.state(LockRead.Unreadable)); assertFalse(LockState.UNREADABLE.showsRiyo)
        assertEquals(LockState.LOCKED, s.state(LockRead.Read(LockPrefs(lockOn = true)))); assertFalse(LockState.LOCKED.showsRiyo)
        assertTrue(LockState.NO_LOCK.showsRiyo); assertTrue(LockState.UNLOCKED.showsRiyo)
    }

    // ---- clause (9): the screenshot switch is written as chosen, lock on or off

    @Test fun clause9_screenshotSwitch_isIndependentOfTheLock() {
        val store = FakeLockStore(); val c = controller(store)
        c.setScreenshotBlock(true)
        assertEquals(LockPrefs(lockOn = false, screenshotBlock = true), store.state.value)
        assertEquals(LockState.NO_LOCK, c.view.value.state)
        c.setScreenshotBlock(false)
        assertEquals(LockPrefs(), store.state.value)
    }

    @Test fun aFailedWrite_isNamed_andChangesNothing() {
        val store = FakeLockStore(failWrites = true); val c = controller(store)
        c.turnOn(FakeCredential())
        assertFalse(store.state.value.lockOn); assertEquals(LockNote.TRY_AGAIN, c.view.value.note)
    }
}
