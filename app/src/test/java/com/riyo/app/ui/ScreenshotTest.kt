package com.riyo.app.ui

import android.graphics.Bitmap
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.data.local.UsageSessionEntity
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

/**
 * Opt-in visual QA (-PriyoScreens=true): renders Riyo's real screens, fed by the real pipeline with
 * SYNTHETIC data only (demo notifications, generated usage sessions), to PNG files in
 * build/riyo-screens, light and dark. Not a pass/fail test.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun shot(name: String) {
        compose.waitForIdle()
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        val dir = File("build/riyo-screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Ten days of synthetic phone use (fixed seed): app sessions, unlocks, screen periods. */
    private suspend fun seedUsage(app: RiyoApplication) {
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val today = LocalDate.now(zone)
        val rnd = Random(7)
        val apps = listOf("com.whatsapp", "com.android.chrome", "com.google.android.youtube", "com.slack", "com.instagram.android")
        val rows = mutableListOf<UsageSessionEntity>()
        for (d in 10 downTo 0) {
            val day = today.minusDays(d.toLong())
            val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
            for (i in 0 until 60) {
                val hour = listOf(7, 8, 9, 10, 11, 13, 14, 16, 18, 20, 21, 21, 22, 22, 23).random(rnd)
                val t = start + hour * 3_600_000L + rnd.nextLong(0, 3_500_000L)
                if (t > now - 60_000) continue
                val len = if (rnd.nextInt(4) == 0) rnd.nextLong(300_000, 1_500_000) else rnd.nextLong(8_000, 90_000)
                rows += UsageSessionEntity(packageName = "", start = t - 2_000, end = t + len + 2_000, kind = "SCREEN")
                rows += UsageSessionEntity(packageName = "", start = t - 1_000, end = t - 1_000, kind = "UNLOCK")
                rows += UsageSessionEntity(packageName = apps.random(rnd), start = t, end = t + len, kind = "APP")
            }
        }
        app.container.database.usage().insertSessions(rows)
        app.container.settings.setBehaviourEnabled(true)
        app.container.settings.saveMeasurementVersion(4)                  // rebuild days and rollups from the sessions
        app.container.settings.saveProgress(now, today.minusDays(10).atStartOfDay(zone).toInstant().toEpochMilli(), now)
    }

    private fun setUp(onboarded: Boolean) {
        Assume.assumeTrue(System.getProperty("riyo.screens") == "true")
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        val app = ApplicationProvider.getApplicationContext<RiyoApplication>()
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners",
            "${app.packageName}/com.riyo.app.service.RiyoNotificationListener")
        shadowOf(app).grantPermissions(android.Manifest.permission.PACKAGE_USAGE_STATS)
        runBlocking {
            app.container.settings.setOnboardingDone(onboarded)
            if (onboarded) {
                app.container.settings.setUserName("Riyaz")
                app.container.repository.loadDemoData()
                seedUsage(app)
                app.container.behaviour.collect()
                seedPeople(app)
            }
        }
    }

    /** Life 4A: a few synthetic people and moments (no real names or dates). */
    private suspend fun seedPeople(app: RiyoApplication) {
        val p = app.container.people
        val today = LocalDate.now()
        fun say(s: String) = com.riyo.app.domain.people.MomentParser.parse(s, today) as com.riyo.app.domain.people.MomentParser.Parsed
        fun d(n: Long) = today.plusDays(n).let { "${it.dayOfMonth} ${it.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)}" }
        val F = com.riyo.app.domain.people.Relationship.FAMILY
        p.remember(say("Mom's birthday ${d(0)}"), F)
        p.remember(say("Rahul's birthday ${d(9)}"), com.riyo.app.domain.people.Relationship.CLOSE_FRIEND)
        p.remember(say("Dad's birthday ${d(52)}"), F)
        p.remember(say("Asha's birthday ${d(130)}"), com.riyo.app.domain.people.Relationship.FRIEND)
        p.remember(say("Meera's work anniversary ${d(200)} 2019"), com.riyo.app.domain.people.Relationship.MENTOR)
        p.remember(say("Nani's barsi ${d(75)}"), F)
        p.remember(say("our anniversary ${d(31)} 2014"), F)
        p.addPerson(com.riyo.app.domain.people.Person(name = "Priya", relationship = com.riyo.app.domain.people.Relationship.COLLEAGUE))
        p.people().first { it.name == "Mom" }.let { p.updatePerson(it.copy(important = true)) }
        // Lio: one synthetic café payment with a quiet stretch around it, three hours ago.
        app.container.settings.setLio(enabled = true)
        val pay = System.currentTimeMillis() - 3 * 3_600_000L
        app.container.repository.ingest(com.riyo.app.domain.model.RawNotification("lio1", "com.synthetic.bank", "Synthetic Bank", "Transaction alert", "Rs.350.00 paid to LANTERN COFFEE HOUSE via UPI.", postedAt = pay))
        app.container.database.usage().deleteSessionsFrom(pay - 90 * 60_000L)
        app.container.database.usage().insertSessions(listOf(
            UsageSessionEntity(packageName = "", start = pay - 80 * 60_000L, end = pay - 60 * 60_000L, kind = "SCREEN"),
            UsageSessionEntity(packageName = "", start = pay - 2 * 60_000L, end = pay + 60_000L, kind = "SCREEN"),
            UsageSessionEntity(packageName = "", start = pay + 70 * 60_000L, end = pay + 90 * 60_000L, kind = "SCREEN")))
        app.container.lio.scan()
    }

    private fun tab(label: String) {
        runCatching { compose.onAllNodes(hasText(label)).onLast().performClick() }
        compose.mainClock.advanceTimeBy(1_500)
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.mainClock.advanceTimeBy(1_500)
    }

    private fun scroll(times: Int = 1) = repeat(times) {
        runCatching { compose.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() } }
        compose.mainClock.advanceTimeBy(800)
    }

    private fun screens(dark: Boolean) {
        setUp(onboarded = true)
        compose.setContent { RiyoTheme(dark = dark) { RiyoApp() } }
        compose.waitUntil(15_000) { (compose.onAllNodes(hasText("All clear")).fetchSemanticsNodes() + compose.onAllNodes(hasText("Needs your attention")).fetchSemanticsNodes()).isNotEmpty() }
        compose.mainClock.advanceTimeBy(1_000)
        val t = if (dark) "dark" else "light"
        shot("home_$t"); scroll(); shot("home2_$t")
        tab("Spaces"); shot("spaces_$t")
        runCatching { compose.onAllNodes(hasText("Money")).onFirst().performClick() }
        compose.mainClock.advanceTimeBy(3_000); shot("space_money_$t")
        back()
        tab("Srio")
        runCatching { compose.waitUntil(15_000) { compose.onAllNodes(hasText("Your attention today")).fetchSemanticsNodes().isNotEmpty() } }
        shot("srio_$t"); scroll(); shot("srio2_$t"); scroll(); shot("srio3_$t")
        tab("7 Days"); shot("srio_week_$t")
        tab("Life Tree")
        runCatching { compose.waitUntil(20_000) { compose.onAllNodes(hasText("Your tree is waking up…")).fetchSemanticsNodes().isEmpty() } }
        compose.mainClock.advanceTimeBy(1_000); shot("lifetree_$t")
        runCatching { compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("People in your life")).onFirst().performClick() }; compose.mainClock.advanceTimeBy(2_000)
        runCatching { compose.waitUntil(15_000) { compose.onAllNodes(hasText("The year ahead")).fetchSemanticsNodes().isNotEmpty() } }; compose.mainClock.advanceTimeBy(500)
        shot("people_$t"); scroll(); shot("people2_$t"); scroll(2); shot("people3_$t")
        back()
        runCatching { compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Lio: real-life moments")).onFirst().performClick() }; compose.mainClock.advanceTimeBy(2_000)
        runCatching { compose.waitUntil(10_000) { compose.onAllNodes(hasText("What Lio may use")).fetchSemanticsNodes().isNotEmpty() } }
        shot("lio_$t")
        back()
        runCatching { compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Settings")).onFirst().performClick() }; compose.mainClock.advanceTimeBy(1_500)
        shot("settings_$t"); scroll(2); shot("settings2_$t")
        tab("Home"); compose.mainClock.advanceTimeBy(1_000)
        runCatching { compose.onAllNodes(hasText("new messages", substring = true)).onFirst().performClick() }
        compose.mainClock.advanceTimeBy(1_500); shot("thread_$t")
    }

    @Test fun light() = screens(false)
    @Test fun dark() = screens(true)

    @Test fun onboarding() {
        setUp(onboarded = false)
        compose.setContent { RiyoTheme(dark = false) { RiyoApp() } }
        compose.mainClock.advanceTimeBy(1_500)
        shot("onboarding_1")
        for (i in 2..4) {
            runCatching { compose.onAllNodes(hasText("Continue")).onFirst().performClick() }
            compose.mainClock.advanceTimeBy(1_500); shot("onboarding_$i")
        }
    }
}
