package com.riyo.app.ui

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.lio.Evidence
import com.riyo.app.domain.lio.MomentMeaning
import com.riyo.app.domain.lio.RepeatIntent
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Log a moment in the real app: Lio → Log a moment → Connection → words → Yes → Remember this → Remembered, and cancel keeps nothing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class MomentCaptureUiTest {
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

    private fun openCapture() {
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "${app.packageName}/com.riyo.app.service.RiyoNotificationListener")
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(true)          // Robolectric never binds a listener
        runBlocking { app.container.settings.setOnboardingDone(true); app.container.profile.save("Test", java.time.LocalDate.of(1990, 1, 1), "test@example.com") }
        compose.setContent { RiyoTheme(dark = true) { RiyoApp() } }
        compose.mainClock.advanceTimeBy(1_500)
        // The first frame is blank until settings and the profile load on real background threads; on a cold or busy
        // run that takes longer than the virtual 1.5 s above. Wait for the bottom bar instead of assuming it is there.
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Lio")).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(hasText("Lio")).onLast().performClick()
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitUntil(8_000) { allText().contains("Log a moment") }
        assertTrue("an inviting empty state", allText().contains("Your life is just getting started here."))
        compose.onAllNodes(hasText("Log a moment")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(800)
        compose.waitUntil(5_000) { allText().contains("Capture a moment") }
    }

    @Test fun logAMomentWithWordsAndAgain() {
        openCapture()
        val t = allText()
        assertTrue(t.contains("What was this?")); assertTrue(t.contains("Some moments are worth keeping."))
        listOf("like", "comment", "share", "follower", "post", "public").forEach { w -> assertFalse("no '$w' on capture", t.any { Regex("(?i)\\b$w\\b").containsMatchIn(it) }) }
        compose.onAllNodes(hasText("Remember this")).onFirst().assertIsNotEnabled()
        compose.onAllNodes(hasContentDescription("Connection, time with someone")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(600)
        compose.onAllNodes(hasContentDescription("Connection, time with someone")).onFirst().assertIsSelected()
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Coffee with Dad after a long week.")
        compose.onAllNodes(hasText("Yes")).onFirst().performClick()
        compose.onAllNodes(hasText("Remember this")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitUntil(5_000) { allText().contains("Remembered.") }
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitUntil(5_000) { runBlocking { app.container.lio.memories() }.isNotEmpty() }
        val m = runBlocking { app.container.lio.memories() }.single()
        assertEquals(MomentMeaning.CONNECTION, m.meaning); assertEquals("Coffee with Dad after a long week.", m.notes)
        assertEquals(RepeatIntent.DEFINITELY, m.repeatIntent); assertEquals(Evidence.USER_CONFIRMED, m.evidence); assertTrue(m.createdFromManualLog)
        // Back on Lio, it is in Moments.
        compose.waitUntil(5_000) { allText().contains("Moments") }
        assertTrue(allText().contains("Coffee with Dad after a long week."))
    }

    @Test fun backKeepsNothing() {
        openCapture()
        compose.onAllNodes(hasContentDescription("Peace, a quiet, settled moment")).onFirst().performClick()
        compose.onAllNodes(hasContentDescription("Back")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(800)
        compose.waitUntil(5_000) { allText().contains("Log a moment") && !allText().contains("Capture a moment") }
        assertTrue("cancel saves nothing", runBlocking { app.container.lio.memories() }.isEmpty())
        // The privacy controls are still there and still work as before.
        // Lio is moments only: its controls live in Settings → Lio, linked from here.
        assertFalse(allText().contains("What Lio may use")); assertFalse(allText().contains("Forget all Lio moments"))
    }
}
