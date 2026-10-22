package com.riyo.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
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

/** Hardening D-1: there is no registration gate. A first run goes straight to onboarding; the profile is optional and has no email. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class ProfileGateUiTest {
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

    @Test fun newInstall_goesStraightToOnboarding_withNoRegistrationAndNoProfile() {
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        runBlocking { app.container.settings.setOnboardingDone(false) }
        compose.setContent { RiyoTheme(dark = false) { RiyoApp() } }
        runCatching { compose.waitUntil(10_000) { allText().contains("Skip intro") } }
        val first = allText()
        assertTrue(first.joinToString(" | "), first.contains("Skip intro"))
        assertFalse("no registration screen", first.contains("Welcome to Riyo"))
        assertFalse("no email field anywhere", first.any { it.contains("email", ignoreCase = true) })
        assertFalse(first.contains("Enter your name"))
        assertEquals("nothing was asked for, nothing is stored", null, runBlocking { app.container.profile.current() })
    }

    @Test fun settings_yourProfile_showsSavedDetails_andTheRemindersSwitch() {
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        runBlocking {
            app.container.settings.setOnboardingDone(true)
            app.container.profile.save("Riyaz", java.time.LocalDate.of(1990, 3, 12))
        }
        compose.setContent { RiyoTheme(dark = false) { YourProfileEditScreen(Nav(androidx.navigation.compose.rememberNavController())) } }
        runCatching { compose.waitUntil(10_000) { allText().contains("12 March 1990") } }
        val t = allText()
        assertTrue(t.joinToString(" | "), t.contains("12 March 1990"))
        assertTrue(t.contains("Birthday reminders"))
        assertFalse("email is gone", t.any { it.contains("email", ignoreCase = true) })
        assertTrue("optional", t.any { it.contains("Both are optional") })
        assertEquals("the title is said once", 1, t.count { it == "Your profile" })
        // Gate C: sharing explains itself first, and the year is never part of it.
        runCatching { compose.waitUntil(5_000) { allText().any { it.startsWith("Riyo makes a card") } } }
        val card = allText()
        assertTrue(card.joinToString(" | "), card.any { it.startsWith("Riyo makes a card") && it.contains("never the year") })
        assertTrue(card.contains("Read a birthday card someone sent you"))
        assertFalse("never an age", t.any { Regex("\\b(3[0-9]|years old)\\b").containsMatchIn(it) })
    }
}
