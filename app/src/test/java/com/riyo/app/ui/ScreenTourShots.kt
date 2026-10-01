package com.riyo.app.ui

import android.graphics.Bitmap
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
import com.riyo.app.domain.lio.MomentMeaning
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

/**
 * Opt-in visual QA (-PriyoScreens=true) of the redesigned screens in the real app, on SYNTHETIC data
 * only. One screen per class: one app per test class keeps Robolectric clean.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
abstract class ScreenTour {
    open val dark = true
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()

    fun allText(): List<String> = compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().flatMap { root ->
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
            (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()) + n.children.flatMap(::walk)
        walk(root)
    }

    fun start(seed: suspend () -> Unit = {}) {
        Assume.assumeTrue(System.getProperty("riyo.screens") == "true")
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "${app.packageName}/com.riyo.app.service.RiyoNotificationListener")
        runBlocking { app.container.settings.setOnboardingDone(true); seed() }
        compose.setContent { RiyoTheme(dark = dark) { RiyoApp() } }
        compose.mainClock.advanceTimeBy(1_500)
    }

    fun tab(name: String) {
        compose.onAllNodes(hasText(name)).onLast().performClick()
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
    }

    fun shot(name: String) {
        compose.waitForIdle()
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        File(File("build/riyo-screens").apply { mkdirs() }, "tour_${name}_${if (dark) "dark" else "light"}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

class LioTourShots : ScreenTour() {
    @Test fun lio() {
        start()
        tab("Lio")
        shot("lio_empty")
        compose.onAllNodes(hasText("Log a moment")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(800)
        shot("lio_capture")
        compose.onAllNodes(hasContentDescription("Connection, time with someone")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(600)
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Coffee with Dad after a long week.")
        compose.onAllNodes(hasText("Yes")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(400)
        shot("lio_capture_picked")
        compose.onAllNodes(hasText("Remember this")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_000)
        shot("lio_remembered")
        compose.mainClock.advanceTimeBy(3_000)
        runBlocking {
            val l = app.container.lio
            val day = 86_400_000L; val now = System.currentTimeMillis()
            l.log(MomentMeaning.PEACE, "Evening walk by the lake", now = now - 2 * day)
            l.log(MomentMeaning.LEARNING, "Finished the course", now = now - 4 * day)
            l.log(MomentMeaning.CONNECTION, "Dinner with friends", now = now - 12 * day)
            l.log(MomentMeaning.EXPLORE, null, now = now - 20 * day)
        }
        compose.mainClock.advanceTimeBy(2_000)
        shot("lio_moments")
    }
}

class LioTourShotsLight : ScreenTour() {
    override val dark = false
    @Test fun lio() {
        start { app.container.lio.log(MomentMeaning.FAMILY, "Sunday lunch at home") }
        tab("Lio")
        shot("lio_moments")
        compose.onAllNodes(hasText("Log a moment")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(800)
        compose.onAllNodes(hasContentDescription("Peace, a quiet, settled moment")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(600)
        shot("lio_capture_picked")
    }
}

class TrioTourShots : ScreenTour() {
    @Test fun trio() {
        start { app.container.lio.log(MomentMeaning.CONNECTION, "Coffee with Dad") }
        tab("Trio")
        compose.mainClock.advanceTimeBy(2_000)
        runCatching { compose.waitUntil(8_000) { allText().contains("Grow your Trio") } }
        Thread.sleep(1_500); compose.mainClock.advanceTimeBy(2_000)
        val kept = runCatching { compose.waitUntil(20_000) { compose.mainClock.advanceTimeBy(500); compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("key moments you kept", substring = true)).fetchSemanticsNodes().isNotEmpty() }; true }.getOrDefault(false)
        println("TRIO-KEPT=$kept")
        shot("trio")
        compose.onAllNodes(hasText("Read your tree")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_500)
        shot("trio_reading")
    }
}
