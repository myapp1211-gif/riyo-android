package com.riyo.app.applock

import com.riyo.app.domain.lock.AuthResult
import com.riyo.app.domain.lock.LockPrefs
import com.riyo.app.domain.lock.LockPurpose
import com.riyo.app.domain.lock.LockState
import com.riyo.app.service.AppLockController
import com.riyo.app.service.PhoneCredential
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A screen's prompt whose screen can go away (finished or destroyed) without an answer. */
class LeavingCredential(var gone: Boolean = false) : PhoneCredential {
    val asked = mutableListOf<LockPurpose>()
    override fun isDeviceSecure() = true
    override fun biometricsUsable(): Boolean? = false
    override fun authenticate(purpose: LockPurpose) { asked += purpose }
    override fun screenGone() = gone
}

/**
 * M-1 (app lock security review, 25 Nov 2026), clauses (7) and (8): an answer that never comes (the screen that showed the
 * phone's prompt was swiped away) must not leave the lock waiting for ever with Unlock silently doing nothing; it stays locked
 * and the next ask works. An answer is matched to the ask it belongs to, never to a later one. JVM only.
 */
class AppLockLostAnswerRulesTest {
    private fun controller(store: FakeLockStore) =
        AppLockController(store.state, store::setLock, store::setShots, CoroutineScope(Dispatchers.Unconfined)) { 1_000_000L }

    @Test fun m1_unlockPromptWhoseScreenWentAway_doesNotBlockUnlock_andNothingOpensMeanwhile() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store)
        val first = LeavingCredential()
        c.unlock(first)
        assertEquals(listOf(LockPurpose.UNLOCK), first.asked); assertTrue(c.asking)
        first.gone = true                                      // the task is swiped away; no answer will come
        assertEquals("still locked", LockState.LOCKED, c.view.value.state)
        val second = LeavingCredential()
        c.unlock(second)
        assertEquals("Unlock asks again", listOf(LockPurpose.UNLOCK), second.asked)
        assertEquals("asking is not opening: still locked", LockState.LOCKED, c.view.value.state)
        c.onAskResult(c.askInFlight(LockPurpose.UNLOCK)!!, AuthResult.Success())
        assertEquals(LockState.UNLOCKED, c.view.value.state)
        assertTrue("nothing written", store.writes.isEmpty())
    }

    @Test fun m1_whileTheScreenThatAskedIsStillThere_aSecondAskIsRefused_asBefore() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store)
        val first = LeavingCredential(); val second = LeavingCredential()
        c.unlock(first); c.unlock(second)
        assertTrue("one prompt at a time", second.asked.isEmpty())
        assertEquals(LockState.LOCKED, c.view.value.state)
    }

    @Test fun m1_anAnswerToAnAbandonedAsk_isIgnored_evenForTheSamePurpose() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store)
        c.unlock(FakeCredential()); c.onAuthResult(LockPurpose.UNLOCK, AuthResult.Success())
        val first = LeavingCredential()
        c.turnOff(first)
        val old = c.askInFlight(LockPurpose.TURN_OFF); assertNotNull(old)
        first.gone = true
        val second = LeavingCredential()
        c.turnOff(second)
        val now = c.askInFlight(LockPurpose.TURN_OFF); assertNotNull(now); assertNotEquals(old, now)
        c.onAskResult(old!!, AuthResult.Success())
        assertTrue("the old answer turns nothing off", store.state.value.lockOn); assertTrue(store.writes.isEmpty())
        assertTrue("the new ask is still open", c.asking)
        c.onAskResult(now!!, AuthResult.Success())
        assertEquals(listOf("lock=false"), store.writes)
        assertEquals(LockState.NO_LOCK, c.view.value.state)
    }

    @Test fun m1_aRebuiltScreenTakesOverTheAsk_andItsAnswerCounts() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store)
        c.unlock(FakeCredential()); c.onAuthResult(LockPurpose.UNLOCK, AuthResult.Success())
        val before = LeavingCredential()
        c.turnOff(before)
        val ask = c.askInFlight(LockPurpose.TURN_OFF)!!
        before.gone = true                                     // rotation: the old screen is destroyed, a new one is built
        val after = LeavingCredential()
        c.adopt(ask, after)
        c.turnOff(LeavingCredential())
        assertTrue("the rebuilt screen's prompt is still open: no second ask", c.asking)
        assertEquals(ask, c.askInFlight(LockPurpose.TURN_OFF))
        c.onAskResult(ask, AuthResult.Success())
        assertEquals(listOf("lock=false"), store.writes)
        assertEquals(LockState.NO_LOCK, c.view.value.state)
    }

    @Test fun m1_afterALostTurnOffPrompt_theLockScreenStillAsksByItself_whenTheLockComesBack() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store)
        c.unlock(FakeCredential()); c.onAuthResult(LockPurpose.UNLOCK, AuthResult.Success())
        val settings = LeavingCredential()
        c.turnOff(settings)
        settings.gone = true
        c.screenOff()
        assertEquals(LockState.LOCKED, c.view.value.state)
        assertTrue("the lost prompt does not stop the lock screen's own ask", c.shouldAskByItself())
        val lockScreen = LeavingCredential()
        c.unlock(lockScreen)
        assertEquals(listOf(LockPurpose.UNLOCK), lockScreen.asked)
        assertTrue("the lock stayed on", store.state.value.lockOn); assertTrue(store.writes.isEmpty())
    }

    @Test fun m1_answersNobodyAskedFor_orFromAnEarlierProcess_changeNothing() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store)
        c.onAskResult("an ask from an earlier process", AuthResult.Success())
        assertEquals(LockState.LOCKED, c.view.value.state)
        c.unlock(LeavingCredential())
        c.onAskResult("an ask from an earlier process", AuthResult.Success())
        assertEquals(LockState.LOCKED, c.view.value.state); assertTrue(c.asking)
        assertNull("nothing in flight for turning off", c.askInFlight(LockPurpose.TURN_OFF))
        c.adopt("an ask from an earlier process", LeavingCredential())
        c.onAskResult(c.askInFlight(LockPurpose.UNLOCK)!!, AuthResult.Cancelled)
        assertFalse(c.asking)
        assertEquals(LockState.LOCKED, c.view.value.state)
        assertTrue(store.writes.isEmpty())
    }
}
