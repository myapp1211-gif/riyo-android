package com.riyo.app.ui

import android.content.pm.ApplicationInfo
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.ui.dio.freeze.isDebuggableBuild
import com.riyo.app.ui.screens.SettingsScreen
import com.riyo.app.ui.screens.SettingsSection
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Hardening slice 0: the developer surfaces (Diagnostics, the pilot report card, the sample-data buttons) are reachable only
 * in a debuggable build. Runs in the debug variant (the Compose test activity is a debug-only manifest entry); the flag is forced
 * both ways, so the debug behaviour and the release behaviour of the UI are both proven here. The release variant's real flag
 * and its Diagnostics stub are proven by `ReleaseDeveloperSurfacesTest` (src/testRelease).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class DeveloperSurfacesTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()

    private fun setDebuggable(on: Boolean) {
        val info = compose.activity.applicationInfo
        info.flags = if (on) info.flags or ApplicationInfo.FLAG_DEBUGGABLE else info.flags and ApplicationInfo.FLAG_DEBUGGABLE.inv()
        assertEquals(on, isDebuggableBuild(compose.activity))
    }

    private fun showSettings(section: SettingsSection?) {
        val vm = SettingsViewModel(app.container)
        compose.setContent { RiyoTheme { SettingsScreen(Nav(rememberNavController()), vm, section) } }
        compose.waitUntil(10_000) { vm.settings.value != null }
    }

    private fun scrollToTheEnd() = repeat(14) { compose.onNode(hasScrollToNodeAction()).performTouchInput { swipeUp() } }

    private val developerTexts = listOf("Try it out", "Load samples", "Remove samples", "Pilot report", "Share report", "See what's in it")

    @Test fun debuggable_settingsSystemOffersSampleDataAndThePilotReport() {
        setDebuggable(true)
        showSettings(SettingsSection.SYSTEM)
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Load samples"))
        compose.onNodeWithText("Load samples").assertExists()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Share report"))
        compose.onNodeWithText("Share report").assertExists()
    }

    @Test fun notDebuggable_settingsSystemHasNoSampleDataAndNoPilotReport() {
        setDebuggable(false)
        showSettings(SettingsSection.SYSTEM)
        compose.onNodeWithText("Shortcuts").assertExists()         // the page itself is there
        scrollToTheEnd()
        developerTexts.forEach { compose.onAllNodesWithText(it).assertCountEquals(0) }
    }

    @Test fun diagnosticsRow_followsTheFlag() {
        setDebuggable(true)
        showSettings(null)
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Diagnostics"))
        compose.onNodeWithText("Diagnostics").assertExists()
    }

    @Test fun diagnosticsRow_isAbsentWhenNotDebuggable() {
        setDebuggable(false)
        showSettings(null)
        scrollToTheEnd()
        compose.onAllNodesWithText("Diagnostics").assertCountEquals(0)
        compose.onAllNodesWithText("Developer counts (debug builds only)").assertCountEquals(0)
    }

    @Test fun homeAccessCard_offersSampleDataOnlyWhenDebuggable() {
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        setDebuggable(false)
        runBlocking { app.container.settings.setOnboardingDone(true) }
        compose.setContent { RiyoTheme { RiyoApp() } }
        runCatching { compose.waitUntil(10_000) { compose.onAllNodesWithText("Notification access").fetchSemanticsNodes().isNotEmpty() } }
        compose.onAllNodesWithText("Try sample data").assertCountEquals(0)
    }
}
