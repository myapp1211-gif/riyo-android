package com.riyo.app.ui

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * One place for access: Settings → Riyo access lists every access by purpose. Opening Trio (and its
 * Explore sheet) with nothing granted never starts a permission request; it points to Riyo access.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class AccessUiTest {
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()

    private fun allText(): List<String> = compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().flatMap { root ->
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
            (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()) + n.children.flatMap(::walk)
        walk(root)
    }

    private fun start() {
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "${app.packageName}/com.riyo.app.service.RiyoNotificationListener")
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(true)          // Robolectric never binds a listener
        runBlocking { app.container.settings.setOnboardingDone(true); app.container.profile.save("Test", java.time.LocalDate.of(1990, 1, 1)) }
        compose.setContent { RiyoTheme(dark = false) { RiyoApp() } }
        compose.mainClock.advanceTimeBy(1_500)
        // RiyoApp shows a blank screen until settings and the profile load: a "not shown" check or a tap made before Home
        // exists proves nothing or misses. Wait, bounded, for Home (its tab and Riyo's glyph); never rendering fails here.
        compose.waitUntil(10_000) { homeShown() }
    }

    private fun homeShown(): Boolean =
        com.riyo.app.look2.Look2Bar.shown(compose, "Home") && // Look 2 plan R5 P-18: the Home slot by tag and spoken name
            compose.onAllNodes(hasContentDescription("Riyo Centre", substring = true)).fetchSemanticsNodes().isNotEmpty()

    /** Home shows access is off: its access card (shown exactly when access is not granted) or the blind headline. The
     * headline sits lower in the list and is not always laid out when the test reads the screen, the card is first. */
    private fun accessOffShown(): Boolean = allText().any { it == "Notification access" || it.contains("Riyo can't see your notifications") }

    private fun requested(): List<String> =
        Shadows.shadowOf(compose.activity).lastRequestedPermission?.requestedPermissions?.toList().orEmpty()

    @Test fun settingsHasOnePlaceForAccessByPurpose() {
        start()
        compose.openSettings()
        compose.onAllNodes(androidx.compose.ui.test.hasScrollAction()).onFirst().performScrollToNode(hasText("Permissions & access"))
        compose.onAllNodes(hasText("Permissions & access")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitUntil(5_000) { allText().contains("Your notifications") }
        val t = allText()
        listOf("Your notifications", "Your phone use", "Riyo's own reminders", "Your schedule", "Important people", "Your sun", "Keep running")
            .forEach { assertTrue(it, t.contains(it)) }
        assertTrue("notification access is on in this test", t.contains("On"))
        assertFalse("purpose first, no raw Android names on the rows", t.any { it.startsWith("android.permission") })
        assertTrue("opening the list asks nothing", requested().isEmpty())
    }

    @Test fun trioNeverAsksForPermission() {
        start()
        // RiyoApp shows a blank screen until settings and the profile load; start()'s fixed step does not wait for that.
        // Wait, bounded, for the bottom navigation (its "Tio" tab) before tapping it.
        // Look 2 plan R5 P-18: the Tio slot (nav-slot-6) by tag and spoken name.
        runCatching { com.riyo.app.look2.Look2Bar.waitFor(compose, "Tio", 10_000) }
        com.riyo.app.look2.Look2Bar.tap(compose, "Tio")
        compose.mainClock.advanceTimeBy(2_000)
        runCatching { compose.waitUntil(10_000) { allText().contains("Grow your Tio") } }
        val t = allText()
        assertTrue(t.contains("Grow your Tio")); assertTrue(t.contains("Read your tree"))
        assertFalse("one action under the tree", t.any { it.startsWith("See what changed") || it.startsWith("Replay today") })
        // No controls on the tree page: its settings live in Settings → Trio, reached from Read your tree.
        assertTrue("no control icons on Tio", compose.onAllNodes(hasContentDescription("Explore your tree")).fetchSemanticsNodes().isEmpty())
        compose.onAllNodes(hasText("Read your tree")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_500)
        compose.mainClock.advanceTimeBy(1_000)
        compose.onAllNodes(hasText("What Tio uses, and its settings")).onFirst().performScrollTo().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.mainClock.advanceTimeBy(1_500)
        runCatching { compose.waitUntil(5_000) { allText().any { it.startsWith("Use my location") } } }
        assertTrue(allText().joinToString(" | "), allText().any { it.startsWith("Use my location") })
        assertTrue("Tio asked for nothing", requested().isEmpty())
        assertFalse("no score anywhere on Tio", allText().any { Regex("(?i)\\bscore\\b").containsMatchIn(it) })
    }

    /** Device session 7: Home left open kept its old state after access was revoked or restored. It must follow at once. */
    @Test fun homeLeftOpen_followsAccessLostAndRestored_withoutResume() {
        start()
        val blind = "Riyo can't see your notifications"
        assertFalse(allText().joinToString(" | "), accessOffShown())
        // Revoked in system settings: Android unbinds the listener. No resume happens; the screen stays open.
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "")
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(false)
        compose.mainClock.advanceTimeBy(1_500); compose.waitForIdle()
        // Under the full suite's load the card can take longer than the fixed step (gate 0.37.3): wait for it, bounded.
        runCatching { compose.waitUntil(5_000) { accessOffShown() } }
        assertTrue(allText().joinToString(" | "), accessOffShown())
        assertFalse(allText().any { Regex("(?i)nothing needs you").containsMatchIn(it) })
        // Restored: Android binds it again.
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "${app.packageName}/com.riyo.app.service.RiyoNotificationListener")
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(true)
        compose.mainClock.advanceTimeBy(1_500); compose.waitForIdle()
        runCatching { compose.waitUntil(5_000) { !accessOffShown() } }
        assertFalse(allText().joinToString(" | "), accessOffShown())
    }

    /** Device session 8 (OnePlus 13R): the connect/disconnect callback arrives first, the allowed-listeners setting changes after. */
    @Test fun homeLeftOpen_followsAccess_whenTheSettingChangesAfterTheCallback() {
        start()
        val off = "Riyo can't see your notifications"
        val listeners = "${app.packageName}/com.riyo.app.service.RiyoNotificationListener"
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(false)            // callback first
        compose.mainClock.advanceTimeBy(500); compose.waitForIdle()
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "")  // then the setting
        app.contentResolver.notifyChange(Settings.Secure.getUriFor("enabled_notification_listeners"), null)
        compose.mainClock.advanceTimeBy(1_500); compose.waitForIdle()
        runCatching { compose.waitUntil(5_000) { accessOffShown() } }
        assertTrue(allText().joinToString(" | "), accessOffShown())
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(true)             // reconnected first
        compose.mainClock.advanceTimeBy(500); compose.waitForIdle()
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", listeners)
        app.contentResolver.notifyChange(Settings.Secure.getUriFor("enabled_notification_listeners"), null)
        compose.mainClock.advanceTimeBy(1_500); compose.waitForIdle()
        assertFalse(allText().joinToString(" | "), accessOffShown())
    }
}
