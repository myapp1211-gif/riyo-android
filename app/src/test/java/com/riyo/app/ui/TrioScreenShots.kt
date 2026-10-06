package com.riyo.app.ui

import android.graphics.Bitmap
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Opt-in visual QA (-PriyoScreens=true): the whole Trio screen in the real app, on a labelled SYNTHETIC demo week. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
open class TrioScreenShots {
    open val dark = true
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)

    private fun shot(name: String) {
        compose.waitForIdle()
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        File(File("build/riyo-screens").apply { mkdirs() }, "screen_$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun trioScreen() {
        Assume.assumeTrue(System.getProperty("riyo.screens") == "true")
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        val app = ApplicationProvider.getApplicationContext<RiyoApplication>()
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "${app.packageName}/com.riyo.app.service.RiyoNotificationListener")
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(true)          // Robolectric never binds a listener
        runBlocking { app.container.settings.setOnboardingDone(true); app.container.profile.save("Test", java.time.LocalDate.of(1990, 1, 1), "test@example.com") }
        compose.setContent { RiyoTheme(dark = dark) { RiyoApp() } }
        compose.mainClock.advanceTimeBy(1_500)
        compose.onAllNodes(hasText("Tio")).onLast().performClick()
        compose.mainClock.advanceTimeBy(2_000)
        shot("trio_empty_" + if (dark) "dark" else "light")
        compose.onAllNodes(hasText("Read your tree")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_500)
        compose.onAllNodes(hasText("A restorative week")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(3_000)
        runCatching { compose.waitUntil(5_000) { compose.onAllNodes(hasText("Back to my tree")).fetchSemanticsNodes().isNotEmpty() } }
        runCatching { compose.waitUntil(8_000) { compose.onAllNodes(hasText("Grow your Tio")).fetchSemanticsNodes().isNotEmpty() } }
        compose.mainClock.advanceTimeBy(1_500)
        shot("trio_demo_month_" + if (dark) "dark" else "light")
        compose.onAllNodes(hasContentDescription("How Tio works")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_000)
        shot("trio_how_it_works_" + if (dark) "dark" else "light")
    }
}

/** The same screen in the app's light theme (its own class: one app per test class keeps Robolectric clean). */
class TrioScreenShotsLight : TrioScreenShots() { override val dark = false }
