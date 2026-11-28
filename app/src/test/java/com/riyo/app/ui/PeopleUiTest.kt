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
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.MomentParser
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Life 4A in the real app: a remembered moment surfaces under the sky, Later puts it away, People opens from Life Tree. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class PeopleUiTest {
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

    @Test fun aLifeMomentSurfacesAndPeopleOpens() {
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "${app.packageName}/com.riyo.app.service.RiyoNotificationListener")
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(true)          // Robolectric never binds a listener
        val today = LocalDate.now()
        runBlocking {
            app.container.settings.setOnboardingDone(true); app.container.settings.setHideNames(false); app.container.profile.save("Test", java.time.LocalDate.of(1990, 1, 1))
            app.container.people.remember(MomentParser.Parsed("Mom", MomentKind.BIRTHDAY, today.monthValue, today.dayOfMonth, 1960, true, null))
        }
        compose.setContent { RiyoTheme(dark = false) { RiyoApp() } }
        compose.waitUntil(15_000) { allText().any { it == "SOMEONE IN YOUR WORLD HAS A MOMENT TODAY" } }
        val shown = allText()
        assertTrue(shown.contains("Mom")); assertTrue(shown.contains("Birthday · Today"))
        assertFalse("Home never shows an age", shown.any { it.contains("66") || it.contains("1960") })
        compose.onAllNodes(hasText("Later")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitUntil(5_000) { allText().none { it == "SOMEONE IN YOUR WORLD HAS A MOMENT TODAY" } }
        com.riyo.app.look2.Look2Bar.tap(compose, "Tio") // Look 2 plan R5 P-21: nav-slot-6 by tag and spoken name
        compose.mainClock.advanceTimeBy(1_500)
        // People is reached from Read your tree (the tree page has no control icons).
        compose.onAllNodes(hasText("Read your tree")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("People in your life")).fetchSemanticsNodes().isNotEmpty() }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onAllNodes(hasText("People in your life") and androidx.compose.ui.test.hasClickAction()).onFirst()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.mainClock.advanceTimeBy(1_500)
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitUntil(8_000) { allText().any { it == "The year ahead" } }
        assertTrue(allText().contains("The year ahead"))
    }
}
