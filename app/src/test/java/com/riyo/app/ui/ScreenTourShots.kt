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
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performSemanticsAction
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
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(true)          // Robolectric never binds a listener
        runBlocking { app.container.settings.setOnboardingDone(true); app.container.profile.save("Test", java.time.LocalDate.of(1990, 1, 1)); seed() }
        compose.setContent { RiyoTheme(dark = dark) { RiyoApp() } }
        compose.mainClock.advanceTimeBy(1_500)
    }

    fun tab(name: String) {
        // Look 2 plan R5 P-07: a bar tab by its tag and spoken name; anything else by its text, as before.
        if (name in com.riyo.app.look2.Look2Bar.spoken) com.riyo.app.look2.Look2Bar.tap(compose, name)
        else compose.onAllNodes(hasText(name)).onLast().performClick()
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
    }

    /** Demo notifications plus ten days of synthetic phone use (fixed seed), as ScreenshotTest does. */
    suspend fun seedLife() {
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.PACKAGE_USAGE_STATS)
        app.container.repository.loadDemoData()
        val zone = java.time.ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val today = java.time.LocalDate.now(zone)
        val rnd = kotlin.random.Random(7)
        val apps = listOf("com.whatsapp", "com.android.chrome", "com.google.android.youtube", "com.slack", "com.instagram.android")
        val rows = mutableListOf<com.riyo.app.data.local.UsageSessionEntity>()
        for (d in 10 downTo 0) {
            val start = today.minusDays(d.toLong()).atStartOfDay(zone).toInstant().toEpochMilli()
            for (i in 0 until 60) {
                val hour = listOf(7, 8, 9, 10, 10, 11, 13, 16, 18, 20, 21, 21, 22, 22, 23).random(rnd)
                val t = start + hour * 3_600_000L + rnd.nextLong(0, 3_500_000L)
                if (t > now - 60_000) continue
                val len = if (rnd.nextInt(4) == 0) rnd.nextLong(300_000, 1_500_000) else rnd.nextLong(8_000, 90_000)
                rows += com.riyo.app.data.local.UsageSessionEntity(packageName = "", start = t - 2_000, end = t + len + 2_000, kind = "SCREEN")
                rows += com.riyo.app.data.local.UsageSessionEntity(packageName = "", start = t - 1_000, end = t - 1_000, kind = "UNLOCK")
                rows += com.riyo.app.data.local.UsageSessionEntity(packageName = apps.random(rnd), start = t, end = t + len, kind = "APP")
            }
        }
        app.container.database.usage().insertSessions(rows)
        app.container.settings.setBehaviourEnabled(true)
        app.container.settings.saveMeasurementVersion(4)
        app.container.settings.saveProgress(now, today.minusDays(10).atStartOfDay(zone).toInstant().toEpochMilli(), now)
        app.container.behaviour.collect()
    }

    fun scroll(times: Int = 1) = repeat(times) {
        runCatching { compose.onAllNodes(androidx.compose.ui.test.hasScrollAction()).onFirst().performTouchInput { swipeUp() } }
        compose.mainClock.advanceTimeBy(800)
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
        tab("Tio")
        compose.mainClock.advanceTimeBy(2_000)
        runCatching { compose.waitUntil(8_000) { allText().contains("Grow your Tio") } }
        Thread.sleep(1_500); compose.mainClock.advanceTimeBy(2_000)
        val kept = runCatching { compose.waitUntil(20_000) { compose.mainClock.advanceTimeBy(500); compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("key moments you kept", substring = true)).fetchSemanticsNodes().isNotEmpty() }; true }.getOrDefault(false)
        println("TRIO-KEPT=$kept")
        shot("trio")
        compose.onAllNodes(hasText("Read your tree")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_500)
        shot("trio_reading")
    }
}

class SrioTourShots : ScreenTour() {
    @Test fun srio() {
        start { seedLife() }
        tab("Fio")
        runCatching { compose.waitUntil(20_000) { allText().contains("on screen") } }
        compose.mainClock.advanceTimeBy(2_000)
        shot("srio")
        scroll(); shot("srio2"); scroll(); shot("srio3"); scroll(); shot("srio4")
        runCatching { compose.onAllNodes(hasText("CHECKING")).onFirst().performClick() }
        compose.mainClock.advanceTimeBy(1_500); shot("srio_checking")
    }
}

class SrioTourShotsHour : ScreenTour() {
    @Test fun hour() {
        start { seedLife() }
        tab("Fio")
        runCatching { compose.waitUntil(20_000) { allText().contains("on screen") } }
        compose.mainClock.advanceTimeBy(2_000)
        // Open 10 AM on the orbit through its accessibility action (the same path TalkBack uses).
        repeat(11) {
            runCatching {
                val node = compose.onAllNodes(hasContentDescription("Your day as an orbit", substring = true)).onFirst().fetchSemanticsNode()
                compose.runOnIdle { node.config[androidx.compose.ui.semantics.SemanticsActions.CustomActions].first { a -> a.label == "Next hour" }.action() }
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        shot("srio_hour")
    }
}

class SpioTourShots : ScreenTour() {
    @Test fun spio() {
        start { seedLife() }
        tab("Dio")
        compose.mainClock.advanceTimeBy(2_000)
        shot("spio")
        runCatching { compose.onAllNodes(hasContentDescription("Money,", substring = true) and androidx.compose.ui.test.hasClickAction()).onFirst().performClick() }
        compose.mainClock.advanceTimeBy(1_000)
        shot("spio_focus")
        scroll(); shot("spio2"); scroll(); shot("spio3"); scroll(2); shot("spio4")
    }
}

class SpioTourShotsLight : ScreenTour() {
    override val dark = false
    @Test fun spio() { start { seedLife() }; tab("Dio"); compose.mainClock.advanceTimeBy(2_000); shot("spio") }
}

class HomeTourShots : ScreenTour() {
    @Test fun home() {
        start { seedLife() }
        runCatching { compose.waitUntil(15_000) { allText().any { it == "NOW" } } }
        compose.mainClock.advanceTimeBy(2_000)
        shot("home")
        runCatching { compose.onAllNodes(hasText("NEXT")).onFirst().performClick() }
        compose.mainClock.advanceTimeBy(1_000); shot("home_next")
        runCatching { compose.onAllNodes(hasText("LATER")).onFirst().performClick() }
        compose.mainClock.advanceTimeBy(1_000); shot("home_later")
        runCatching { compose.onAllNodes(hasText("NOW")).onFirst().performClick() }
        compose.mainClock.advanceTimeBy(1_000); scroll(); shot("home2")
    }
}

class HomeTourShotsQuiet : ScreenTour() {
    @Test fun quiet() {
        start()
        runCatching { compose.waitUntil(15_000) { allText().any { it == "NOW" } } }
        compose.mainClock.advanceTimeBy(2_000)
        shot("home_quiet")
    }
}

class HomeTourShotsLight : ScreenTour() {
    override val dark = false
    @Test fun home() {
        start { seedLife() }
        runCatching { compose.waitUntil(15_000) { allText().any { it == "NOW" } } }
        compose.mainClock.advanceTimeBy(2_000); shot("home")
    }
}

class SrioTourShotsLight : ScreenTour() {
    override val dark = false
    @Test fun srio() {
        start { seedLife() }
        tab("Fio")
        runCatching { compose.waitUntil(20_000) { allText().contains("on screen") } }
        compose.mainClock.advanceTimeBy(2_000); shot("srio"); scroll(); shot("srio2")
    }
}

class TrioTourShotsLight : ScreenTour() {
    override val dark = false
    @Test fun trio() {
        start { seedLife(); app.container.lio.log(com.riyo.app.domain.lio.MomentMeaning.CONNECTION, "Coffee with Dad") }
        tab("Tio")
        runCatching { compose.waitUntil(20_000) { compose.mainClock.advanceTimeBy(500); compose.onAllNodes(hasContentDescription("key moments you kept", substring = true)).fetchSemanticsNodes().isNotEmpty() } }
        compose.mainClock.advanceTimeBy(2_000); shot("trio_seeded")
        compose.onAllNodes(hasText("Read your tree")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_500); shot("trio_reading")
    }
}
