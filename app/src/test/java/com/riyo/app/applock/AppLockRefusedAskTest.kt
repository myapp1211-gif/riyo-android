package com.riyo.app.applock

import com.riyo.app.domain.lock.AuthResult
import com.riyo.app.domain.lock.LockPrefs
import com.riyo.app.domain.lock.LockPurpose
import com.riyo.app.domain.lock.LockState
import com.riyo.app.service.AppLockController
import com.riyo.app.ui.lock.AppLockWords
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R-2 a (APPLOCK_FIX_RECHECK_2026-11-25; owner, 26 Nov 2026): when Unlock is refused because the phone's prompt is already open for
 * another Riyo screen (alive elsewhere, so not abandoned), the lock screen says so in a short message (wording PROPOSED), never
 * silently (clause (8)). The lock still fails closed: nothing opens without the phone's yes. JVM only. Written against APIs that
 * existed before this build; the message is compared as text.
 */
class AppLockRefusedAskTest {
    private val message = "Riyo is already asking for this phone's lock. Finish or cancel that first."
    private fun controller(store: FakeLockStore) =
        AppLockController(store.state, store::setLock, store::setShots, CoroutineScope(Dispatchers.Unconfined)) { 1_000_000L }
    private fun shown(c: AppLockController) = c.view.value.note?.let(AppLockWords::note)

    @Test fun r2_unlockRefusedWhileAnotherScreensPromptIsOpen_saysSo_andStaysLocked() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store)
        val elsewhere = LeavingCredential()                    // e.g. MainActivity's PIN screen waiting in Riyo's task
        val here = FakeCredential()                            // the Health Connect page's lock screen
        c.unlock(elsewhere)
        assertTrue(c.asking)
        c.unlock(here)
        assertTrue("refused: only one prompt at a time, as before", here.asked.isEmpty())
        assertEquals("the lock screen names why", message, shown(c))
        assertEquals("fails closed", LockState.LOCKED, c.view.value.state)
        assertTrue("nothing written", store.writes.isEmpty())
    }

    @Test fun r2_theMessageGoes_whenThatPromptAnswers_andOnlyTheYesOpens() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store)
        val elsewhere = LeavingCredential(); val here = FakeCredential()
        c.unlock(elsewhere); c.unlock(here)
        assertEquals(message, shown(c))
        c.onAskResult(c.askInFlight(LockPurpose.UNLOCK)!!, AuthResult.Cancelled)
        assertNull("cancelled there: the note goes", c.view.value.note)
        assertEquals(LockState.LOCKED, c.view.value.state)
        c.unlock(here)
        assertEquals("Unlock asks again here", listOf(LockPurpose.UNLOCK), here.asked)
        assertNull(c.view.value.note)
        c.onAskResult(c.askInFlight(LockPurpose.UNLOCK)!!, AuthResult.Success())
        assertEquals(LockState.UNLOCKED, c.view.value.state)
    }

    @Test fun r2_aPromptWhoseScreenWentAway_isNotARefusal_theNewAskGoesAhead() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store)
        val gone = LeavingCredential(); c.unlock(gone); gone.gone = true
        val here = FakeCredential()
        c.unlock(here)
        assertEquals(listOf(LockPurpose.UNLOCK), here.asked)
        assertTrue("no refusal note", shown(c) != message)
    }

    @Test fun r2_aRefusedTurnOff_isNotUnlock_andLeavesNoNoteBehind() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store)
        c.unlock(FakeCredential()); c.onAskResult(c.askInFlight(LockPurpose.UNLOCK)!!, AuthResult.Success())
        val first = LeavingCredential(); c.turnOff(first)
        c.turnOff(FakeCredential())
        assertTrue("the turn-off still waits for the first prompt", store.state.value.lockOn)
        assertTrue("no stale lock-screen note is kept for later", shown(c) != message)
    }

    @Test fun r2_theWordIsOneOfTheLockWords_markedProposed() {
        assertTrue("in ALL, so every lock-word scan covers it", message in AppLockWords.ALL)
    }
}
