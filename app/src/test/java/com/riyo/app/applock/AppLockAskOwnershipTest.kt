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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.ref.WeakReference

/**
 * R-1 and R-3 of the app lock fix re-check (APPLOCK_FIX_RECHECK_2026-11-25). JVM only.
 *  - R-1: the controller lives as long as the process. It must not keep the screen's prompt that asked (and through it a gone
 *    screen) in memory until the next ask: it holds that prompt weakly, and a prompt nothing else holds counts as gone. Riyo
 *    stays locked meanwhile, and the one-prompt-at-a-time rule is unchanged while the screen still holds its prompt.
 *  - R-3: the purpose-only answer (`onAuthResult`) is for tests only. The one production path that used it, a prompt that
 *    could not be shown, answers its own ask by id, so it can never close a newer ask for the same purpose.
 */
class AppLockAskOwnershipTest {
    private fun controller(store: FakeLockStore) =
        AppLockController(store.state, store::setLock, store::setShots, CoroutineScope(Dispatchers.Unconfined)) { 1_000_000L }

    /**
     * Asks through a screen's prompt that nothing but the controller can reach afterwards (its screen went away and nothing
     * else holds it). The prompt itself still says its screen is not gone, so only a weak hold lets it go.
     */
    private fun askFromAPromptNobodyHolds(c: AppLockController, purpose: LockPurpose): WeakReference<PhoneCredential> {
        val prompt = LeavingCredential(gone = false)
        if (purpose == LockPurpose.UNLOCK) c.unlock(prompt) else c.turnOff(prompt)
        assertEquals(listOf(purpose), prompt.asked)
        return WeakReference(prompt)
    }

    /** Runs the garbage collector until [ref] is cleared, at most 50 times. */
    private fun collected(ref: WeakReference<*>): Boolean {
        repeat(50) {
            if (ref.get() == null) return true
            System.gc()
            Thread.sleep(20)
        }
        return ref.get() == null
    }

    // ---- R-1

    @Test fun r1_theControllerHoldsTheAskingPromptOnlyWeakly_andACollectedOneDoesNotBlockUnlock() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store)
        val ref = askFromAPromptNobodyHolds(c, LockPurpose.UNLOCK)
        assertTrue(c.asking)
        assertTrue("the controller must not keep the asking screen's prompt (and its screen) in memory", collected(ref))
        assertEquals("still locked", LockState.LOCKED, c.view.value.state)
        val next = LeavingCredential()
        c.unlock(next)
        assertEquals("a prompt nothing holds any more does not block Unlock", listOf(LockPurpose.UNLOCK), next.asked)
        assertEquals("asking is not opening", LockState.LOCKED, c.view.value.state)
        c.onAskResult(c.askInFlight(LockPurpose.UNLOCK)!!, AuthResult.Success())
        assertEquals(LockState.UNLOCKED, c.view.value.state)
        assertTrue("nothing written", store.writes.isEmpty())
    }

    @Test fun r1_aCollectedTurnOffPrompt_doesNotStopTheLockScreensOwnAsk_andTheLockStaysOn() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store)
        c.unlock(FakeCredential()); c.onAuthResult(LockPurpose.UNLOCK, AuthResult.Success())
        val ref = askFromAPromptNobodyHolds(c, LockPurpose.TURN_OFF)
        assertTrue("the controller must not keep Settings' prompt (and its screen) in memory", collected(ref))
        c.screenOff()
        assertEquals(LockState.LOCKED, c.view.value.state)
        assertTrue("the lock screen still asks by itself", c.shouldAskByItself())
        val lockScreen = LeavingCredential()
        c.unlock(lockScreen)
        assertEquals(listOf(LockPurpose.UNLOCK), lockScreen.asked)
        assertTrue("the lock stayed on", store.state.value.lockOn); assertTrue(store.writes.isEmpty())
    }

    /** Guard for the weak hold (passes before and after the fix): a prompt its screen still holds is not let go. */
    @Test fun r1_aPromptItsScreenStillHolds_staysTheOneInFlight_andASecondAskIsStillRefused() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store)
        val held = LeavingCredential()
        c.unlock(held)
        repeat(5) { System.gc(); Thread.sleep(10) }
        val second = LeavingCredential()
        c.unlock(second)
        assertTrue("one prompt at a time while its screen holds it", second.asked.isEmpty())
        assertTrue(c.asking)
        c.onAskResult(c.askInFlight(LockPurpose.UNLOCK)!!, AuthResult.Success())
        assertEquals(LockState.UNLOCKED, c.view.value.state)
        assertEquals("the held prompt asked once", listOf(LockPurpose.UNLOCK), held.asked)
    }

    // ---- R-3

    @Test fun r3_aPromptThatCannotBeShown_closesOnlyItsOwnAsk_neverANewerOneForTheSamePurpose() {
        val store = FakeLockStore(LockPrefs(lockOn = true)); val c = controller(store)
        val newer = LeavingCredential()
        val failing = object : PhoneCredential {
            var gone = false
            override fun isDeviceSecure() = true
            override fun biometricsUsable(): Boolean? = false
            override fun screenGone() = gone
            override fun authenticate(purpose: LockPurpose) {
                // While this screen failed to show its prompt, it went away and another Riyo screen asked for the same purpose.
                gone = true
                c.unlock(newer)
                error("the prompt could not be shown")
            }
        }
        c.unlock(failing)
        assertEquals("the newer screen asked", listOf(LockPurpose.UNLOCK), newer.asked)
        assertTrue("the failure closed only its own ask: the newer one is still open", c.asking)
        val ask = c.askInFlight(LockPurpose.UNLOCK)
        assertNotNull(ask)
        assertEquals("still locked", LockState.LOCKED, c.view.value.state)
        c.onAskResult(ask!!, AuthResult.Success())
        assertEquals("the newer prompt's yes still opens Riyo", LockState.UNLOCKED, c.view.value.state)
        assertTrue("nothing written", store.writes.isEmpty())
    }

    @Test fun r3_thePurposeOnlyAnswer_isTestOnly_andNoProductionCodeAnswersThroughIt() {
        val app = listOf(File("."), File("app")).first { File(it, "src/main/AndroidManifest.xml").isFile }
        val main = File(app, "src/main/java")
        fun bare(t: String) = t.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), " ").lines().joinToString("\n") { it.substringBefore("//") }
        // Every production source set (main, debug, release, tools ...); not the test ones.
        val production = File(app, "src").listFiles().orEmpty().filter { it.isDirectory && !it.name.startsWith("test") && it.name != "androidTest" }
        assertTrue("sanity: main is scanned", production.any { it.name == "main" })
        val uses = production.flatMap { set -> set.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
            .flatMap { f -> Regex("""\bonAuthResult\s*\(""").findAll(bare(f.readText())).map { f.name }.toList() }
        assertEquals("onAuthResult appears only where it is declared: no production caller", listOf("AppLockController.kt"), uses)
        val controller = bare(File(main, "com/riyo/app/service/AppLockController.kt").readText())
        assertTrue("declared test-only and internal",
            Regex("""@androidx\.annotation\.VisibleForTesting\s+internal\s+fun\s+onAuthResult\s*\(""").containsMatchIn(controller))
        assertTrue("no public method of that name in the compiled class",
            AppLockController::class.java.methods.none { it.name == "onAuthResult" })
    }
}
