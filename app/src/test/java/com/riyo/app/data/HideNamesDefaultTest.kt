package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.prefs.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Owner decision OWNER-DIOV2-FOLLOWUPS-1029: Hide names defaults ON for NEW installs only.
 * Rule: an install is fresh when the `onboarding_done` marker was never stored (it is stored true after setup and false
 * after a replay, so every install that has reached onboarding carries it). A stored Hide names value always wins.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HideNamesDefaultTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun <T> withRepo(file: File, block: suspend (SettingsRepository) -> T): T {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val store = PreferenceDataStoreFactory.create(scope = scope) { file }
            return runBlocking { block(SettingsRepository(ApplicationProvider.getApplicationContext(), store)) }
        } finally {
            runBlocking { scope.coroutineContext[kotlinx.coroutines.Job]!!.cancelAndJoin() }
        }
    }

    private fun file() = File(tmp.root, "hide-${System.nanoTime()}.preferences_pb")

    @Test fun freshInstallIsOn_beforeAndAfterSetup_andSurvivesARestart() {
        val f = file()
        assertTrue("fresh install, before setup", withRepo(f) { it.current().hideNames })
        withRepo(f) { it.setOnboardingDone(true) }
        assertTrue("after setup completes", withRepo(f) { it.current().hideNames })
    }

    @Test fun freshInstall_userTurnsItOff_staysOff() {
        val f = file()
        withRepo(f) { it.setOnboardingDone(true); it.setHideNames(false) }
        assertFalse(withRepo(f) { it.current().hideNames })
    }

    @Test fun existingInstall_storedOff_staysOff_andReplayDoesNotOverwrite() {
        val f = file()
        withRepo(f) { it.setHideNames(false); it.setOnboardingDone(true) }
        // An explicit choice stored before the marker must win at setup too.
        assertFalse(withRepo(f) { it.current().hideNames })
        withRepo(f) { it.setOnboardingDone(false) }               // replay intro
        assertFalse("replay start", withRepo(f) { it.current().hideNames })
        withRepo(f) { it.setOnboardingDone(true) }                // replay finish
        assertFalse("replay finish", withRepo(f) { it.current().hideNames })
    }

    @Test fun existingInstall_storedOn_staysOn_andReplayDoesNotChangeIt() {
        val f = file()
        withRepo(f) { it.setOnboardingDone(true); it.setHideNames(true) }
        withRepo(f) { it.setOnboardingDone(false); it.setOnboardingDone(true) }
        assertTrue(withRepo(f) { it.current().hideNames })
    }

    @Test fun upgrade_noStoredKey_onboardingMarkerPresent_isNotForced() {
        // 0.57.x / 0.58.0 user who never touched the toggle: onboarding_done=true, no hide_names_home key.
        val f = file()
        withRepo(f) { it.setUserName("A") }
        runBlocking {
            val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
            try {
                val store = PreferenceDataStoreFactory.create(scope = scope) { f }
                store.edit { it[booleanPreferencesKey("onboarding_done")] = true }
            } finally { scope.coroutineContext[kotlinx.coroutines.Job]!!.cancelAndJoin() }
        }
        assertFalse("upgrade keeps the old default", withRepo(f) { it.current().hideNames })
        withRepo(f) { it.setOnboardingDone(false) }               // replay
        withRepo(f) { it.setOnboardingDone(true) }
        assertFalse("replay does not flip it", withRepo(f) { it.current().hideNames })
    }

    @Test fun eraseEverything_returnsToFreshInstallDefault() {
        val f = file()
        withRepo(f) { it.setOnboardingDone(true); it.setHideNames(false); it.eraseAll() }
        assertTrue("erased = first run again", withRepo(f) { it.current().hideNames })
        assertEquals(false, withRepo(f) { it.current().onboardingDone })
    }
}
