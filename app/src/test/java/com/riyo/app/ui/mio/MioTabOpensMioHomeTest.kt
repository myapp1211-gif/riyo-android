package com.riyo.app.ui.mio

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.ui.RiyoApp
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertContentDescriptionEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Mio MB-2 T-20 (plan R5 section 3; spec S-19): the Mio tab opens MIO Home (K-1, built under the owner's standing build
 * delegation; an install needs its own owner line).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class MioTabOpensMioHomeTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private fun has(t: String) = MioUiTestKit.has(compose, t)

    private fun start() {
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "${app.packageName}/com.riyo.app.service.RiyoNotificationListener")
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(true, System.currentTimeMillis())
        runBlocking {
            app.container.settings.setProcessingEnabled(true)
            app.container.settings.setOnboardingDone(true); app.container.profile.save("Test", java.time.LocalDate.of(1990, 1, 1))
            kotlinx.coroutines.withTimeout(30_000) { app.container.settings.settings.first { it.processingEnabled } }
        }
        compose.setContent { RiyoTheme(dark = false) { RiyoApp() } }
        compose.waitUntil(30_000) { compose.onAllNodes(hasTestTag("nav-slot-0")).fetchSemanticsNodes().isNotEmpty() }
    }
    // Restated in the Look 2 build, stronger (Look 2 plan R5 P-43; the owner's Look 2 approval line, sha256 8d37eb6d80e8f776...): the
    // visible label is MIO (OC-09 (a)) and the bar shows on Mio's inner pages (OC-12 (a)), so every tab is tapped by its slot's
    // tag after its spoken name is checked.
    private fun tab(label: String) { com.riyo.app.look2.Look2Bar.tap(compose, label); compose.mainClock.advanceTimeBy(1_500) }

    @Test fun theMioTabShowsMioHome_isSelected_andKeepsItsLabel() {
        start()
        tab("Mio")
        compose.waitUntil(15_000) { has("MIO Home") }
        compose.onNodeWithTag("nav-slot-4").assertIsSelected().assertContentDescriptionEquals("Mio")
        assertEquals("MIO", com.riyo.app.look2.Look2Bar.visibleLabels(compose)[4])
        assertFalse(has("UNDER CONSTRUCTION"))
    }

    @Test fun anInnerPageShowsNoBottomBar_andBackReturnsToMioHome() {
        start()
        tab("Mio"); compose.waitUntil(15_000) { has("MIO Home") }
        compose.onAllNodes(hasText("Subscriptions")).onLast().performClick(); compose.mainClock.advanceTimeBy(1_500)
        compose.waitUntil(15_000) { has("Subscriptions you keep") }
        assertTrue("on the inner page the bar shows, all seven slots", com.riyo.app.look2.Look2Bar.allSlots(compose))
        compose.onNodeWithTag("nav-slot-4").assertIsSelected()
        com.riyo.app.ui.LaunchRoute.pending.value = null
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitUntil(15_000) { has("MIO Home") && !has("Subscriptions you keep") }
    }

    @Test fun switchingTabsAndBackShowsShowAmountsHidden() {
        start()
        tab("Mio"); compose.waitUntil(15_000) { has("MIO Home") }
        app.container.mioVisit.toggleShow()
        assertTrue(app.container.mioVisit.show.value.visible)
        tab("Lio"); compose.waitUntil(15_000) { !has("MIO Home") }
        assertFalse("leaving the Mio routes hides again", app.container.mioVisit.show.value.visible)
        tab("Mio"); compose.waitUntil(15_000) { has("MIO Home") }
        assertTrue(has("Show amounts"))
    }

    /**
     * The fix-and-screens re-check's H-1 (V-04): MIO Home carries the Riyo glyph button, as every other tab does, and it opens the
     * Riyo Centre, as the Mio tab did before MB-2 (LockedWorldScreen.kt:52).
     */
    @Test fun theRiyoGlyphOnMioHome_opensTheRiyoCentre() {
        start()
        tab("Mio"); compose.waitUntil(15_000) { has("MIO Home") }
        assertTrue("MIO Home carries Riyo's glyph", compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Riyo Centre", substring = true)).fetchSemanticsNodes().isNotEmpty())
        assertFalse("negative control: the Centre is not open yet", has("Dio Centre"))
        compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Riyo Centre", substring = true)).onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitUntil(15_000) { has("Dio Centre") }
        assertFalse("the Centre replaced MIO Home", has("MIO Home"))
    }

    @Test fun lockedWorldHasNoOtherUse_andTheLabelIsStillMio() {
        val main = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }.resolve("com/riyo/app")
        val users = main.walkTopDown().filter { it.isFile && it.extension == "kt" && it.readText().contains("LockedWorld.MIO") }.map { it.name }.toList()
        assertTrue("LockedWorld.MIO is used only by its own file: $users", users.all { it == "LockedWorldScreen.kt" })
        assertTrue(main.resolve("ui/RiyoApp.kt").readText().contains("RiyoNavItem(Routes.MIO, \"MIO\", com.riyo.app.ui.design.RiyoLucide.Wallet, spoken = \"Mio\")"))
    }
}
