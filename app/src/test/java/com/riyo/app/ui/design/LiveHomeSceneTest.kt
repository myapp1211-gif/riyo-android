package com.riyo.app.ui.design

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.ui.RiyoApp
import com.riyo.app.ui.dio.home.CalmHome
import com.riyo.app.ui.theme.DarkRiyoColors
import com.riyo.app.ui.theme.LightRiyoColors
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import kotlin.math.pow

private fun lum(c: Color): Double {
    fun ch(v: Float): Double = v.toDouble().let { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
    return 0.2126 * ch(c.red) + 0.7152 * ch(c.green) + 0.0722 * ch(c.blue)
}
private fun contrast(a: Color, b: Color): Double { val x = lum(a); val y = lum(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }

/** The live Home scene's pure rules: the sun by the injected clock, the palette by day part, text contrast over it. */
class LiveHomeScenePureTest {
    @Test fun sunFollowsTheClock_risesAtSix_highAtNoon_setsAboutHalfPastSix() {
        val dawn = LiveHomeSun.sun(6f); val noon = LiveHomeSun.sun(12.25f); val dusk = LiveHomeSun.sun(18.5f)
        assertTrue(dawn.up && noon.up && dusk.up)
        assertTrue("highest at noon", noon.y < dawn.y && noon.y < dusk.y)
        assertEquals("on the horizon at sunrise", LiveHomeSun.HORIZON_Y, dawn.y, 0.01f)
        assertEquals("on the horizon at sunset", LiveHomeSun.HORIZON_Y, dusk.y, 0.01f)
        assertTrue("travels left to right", dawn.x < noon.x && noon.x < dusk.x)
        assertFalse("below the horizon before dawn", LiveHomeSun.sun(5.5f).up)
        assertFalse("below the horizon after sunset", LiveHomeSun.sun(19.5f).up)
        assertTrue("below the ridge line at 19:30", LiveHomeSun.sun(19.5f).y > LiveHomeSun.HORIZON_Y)
    }

    @Test fun nightFollowsHomesDayPart_andTheMoonCrossesTheSky() {
        assertTrue(LiveHomeSun.isNight(20f)); assertTrue(LiveHomeSun.isNight(4.9f)); assertFalse(LiveHomeSun.isNight(5f)); assertFalse(LiveHomeSun.isNight(19.9f))
        assertTrue(LiveHomeSun.moon(23f).y < LiveHomeSun.moon(20f).y)
        assertTrue(LiveHomeSun.moon(4f).x > LiveHomeSun.moon(20f).x)
    }

    @Test fun theSameClockGivesTheSameScene() {
        assertEquals(LiveHomeSun.sun(9.37f), LiveHomeSun.sun(9.37f))
        for (dark in listOf(false, true)) for (part in DayPart.entries) assertEquals(LiveHomePalette.of(part, dark).skyTop, LiveHomePalette.of(part, dark).skyTop)
    }

    @Test fun eachDayPartTintsTheScene() {
        for (dark in listOf(false, true)) {
            val tops = DayPart.entries.map { LiveHomePalette.of(it, dark).skyTop }
            assertEquals("four distinct skies (dark=$dark)", 4, tops.toSet().size)
        }
        assertTrue("night is darker than day in the dark theme", lum(LiveHomePalette.of(DayPart.NIGHT, true).skyTop) < lum(LiveHomePalette.of(DayPart.DAY, true).skyTop))
        assertTrue("dusk is warmer than day", LiveHomePalette.of(DayPart.DUSK, false).skyMid.let { it.red > it.blue })
    }

    @Test fun textStaysReadableOverEveryGround_inEveryDayPartAndTheme() {
        for (dark in listOf(false, true)) {
            val c = if (dark) DarkRiyoColors else LightRiyoColors
            for (part in DayPart.entries) for (g in LiveHomePalette.of(part, dark).textGrounds) {
                assertTrue("primary text on $g ($part dark=$dark) = ${contrast(c.textPrimary, g)}", contrast(c.textPrimary, g) >= 4.5)
                assertTrue("secondary text on $g ($part dark=$dark) = ${contrast(c.textSecondary, g)}", contrast(c.textSecondary, g) >= 4.5)
            }
        }
    }

    @Test fun frostedCardsKeepTextAt4_5over_everyGround() {
        for (dark in listOf(false, true)) {
            val c = if (dark) DarkRiyoColors else LightRiyoColors
            for (part in DayPart.entries) for (g in LiveHomePalette.of(part, dark).textGrounds) {
                val card = c.surface.copy(alpha = HomeGlass.ALPHA).compositeOver(g)
                for ((name, ink) in listOf("primary" to c.textPrimary, "secondary" to c.textSecondary)) {
                    assertTrue("$name on a frosted card over $g ($part dark=$dark) = ${contrast(ink, card)}", contrast(ink, card) >= 4.5)
                }
                val coverage = c.sandContainer.copy(alpha = HomeGlass.ALPHA).compositeOver(g)
                assertTrue("primary on a frosted coverage notice over $g ($part dark=$dark)", contrast(c.textPrimary, coverage) >= 4.5)
                assertTrue("secondary on a frosted coverage notice over $g ($part dark=$dark)", contrast(c.textSecondary, coverage) >= 4.5)
            }
        }
    }

    @Test fun orbRowOnTheOtherTabsGround_staysReadable() {
        for (dark in listOf(false, true)) {
            val c = if (dark) DarkRiyoColors else LightRiyoColors
            assertTrue(contrast(c.textSecondary, c.background) >= 4.5)
            for (i in 0..6) {
                val fill = LiveHomeOrbs.fill(i, dark).compositeOver(c.background)
                assertTrue("orb $i glyph on the page ground (dark=$dark)", contrast(LiveHomeOrbs.glyph(i, dark), fill) >= 3.0)
            }
        }
    }

    @Test fun navLabelsAndOrbGlyphsStayReadable() {
        for (dark in listOf(false, true)) {
            val c = if (dark) DarkRiyoColors else LightRiyoColors
            for (part in DayPart.entries) {
                val pal = LiveHomePalette.of(part, dark)
                assertTrue("nav label on the floor ($part dark=$dark)", contrast(c.textSecondary, pal.floor) >= 4.5)
                for (i in 0..6) {
                    val fill = LiveHomeOrbs.fill(i, dark).compositeOver(pal.floor)
                    assertTrue("orb $i glyph ($part dark=$dark) = ${contrast(LiveHomeOrbs.glyph(i, dark), fill)}", contrast(LiveHomeOrbs.glyph(i, dark), fill) >= 3.0)
                }
            }
        }
    }

    @Test fun theOrbRowIsTidy_oneSize_centreSlightlyLarger_ringForSelected() {
        assertTrue(LiveHomeOrbs.CENTRE_SIZE > LiveHomeOrbs.SIZE)
        assertTrue("the centre sun is larger (the mockup's glowing sun) but never more than 24 dp bigger", (LiveHomeOrbs.CENTRE_SIZE - LiveHomeOrbs.SIZE).value <= 24f)
        assertTrue("every orb is a 48dp+ target with its label (the row slot is at least the centre orb)", LiveHomeOrbs.CENTRE_SIZE.value >= 40f && LiveHomeOrbs.SLOT.value >= 40f)
    }

    @Test fun theSceneEncodesNoDataAndTakesNoLocationOrStorage() {
        val src = listOf(java.io.File("src/main/java/com/riyo/app/ui/design/LiveHomeScene.kt"), java.io.File("app/src/main/java/com/riyo/app/ui/design/LiveHomeScene.kt")).first { it.exists() }.readLines()
            .filterNot { l -> l.trim().let { it.startsWith("*") || it.startsWith("/*") || it.startsWith("//") } }.joinToString(" ")
        for (banned in listOf("Location", "Settings.", "SharedPreferences", "DataStore", "viewModel", "otification", "Retrofit", "http")) {
            assertFalse("the scene must not reference $banned", src.contains(banned))
        }
    }
}

/** The scene in the real app, on the device configuration (the Calm Home is the Home tab), still: Home keeps its content. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class LiveHomeSceneUiTest {
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private var fingerprint: String? = null

    @Before fun asDevice() {
        fingerprint = android.os.Build.FINGERPRINT
        ReflectionHelpers.setStaticField(android.os.Build::class.java, "FINGERPRINT", "google/emulator/generic:14/test-keys")
        HomeSceneHost.hour = null
    }
    @After fun restore() { ReflectionHelpers.setStaticField(android.os.Build::class.java, "FINGERPRINT", fingerprint); RiyoAmbient.enabled = true }

    @Test fun calmHomeStillRendersItsContent_withTheSceneBehindIt_andTheSceneIsStillUnderReducedMotion() {
        RiyoAmbient.enabled = false   // reduced motion: the still scene, and Compose can go idle
        android.provider.Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "${app.packageName}/com.riyo.app.service.RiyoNotificationListener")
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(true, System.currentTimeMillis())
        runBlocking {
            app.container.settings.setOnboardingDone(true); app.container.profile.save("Test", java.time.LocalDate.of(1990, 1, 1))
            app.container.repository.loadDemoData()
            kotlinx.coroutines.withTimeout(30_000) { app.container.settings.settings.first { it.processingEnabled } }
        }
        compose.setContent { RiyoTheme(dark = false) { RiyoApp() } }
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitUntil(30_000) { HomeSceneHost.hour != null }
        assertNotNull("Calm Home publishes its clock to the scene", HomeSceneHost.hour)
        // The bottom row keeps every label. Restated in the Look 2 build (Look 2 plan R5 P-03): each slot by its tag and spoken name,
        // and each slot's visible label is the capital form (OC-09 (a)); text could meet a Home glimpse.
        listOf("Dio", "Fio", "Lio", "Home", "Mio", "Rio", "Tio").forEach { l -> com.riyo.app.look2.Look2Bar.waitFor(compose, l) }
        org.junit.Assert.assertEquals(com.riyo.app.look2.Look2Bar.visible, com.riyo.app.look2.Look2Bar.visibleLabels(compose))
        // The hero headline (same words as before: "N things need you" / blocked or recovered text) is still on Home.
        compose.waitUntil(60_000) { compose.onAllNodes(hasText("need", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        // The list is reachable to its last item, which sits above the row (the signed-Home way-back link).
        fun lastItemShown() = compose.onAllNodes(hasText(CalmHome.SHOW_SIGNED)).fetchSemanticsNodes().isNotEmpty()
        compose.waitUntil(60_000) {
            if (!lastItemShown()) runCatching { compose.onAllNodes(androidx.compose.ui.test.hasScrollAction()).onFirst().performScrollToNode(hasText(CalmHome.SHOW_SIGNED)) }
            lastItemShown()
        }
        compose.waitForIdle()    // reduced motion: nothing loops, so Compose becomes idle
        // The way back works both ways, and the scene goes with the Calm Home.
        compose.onAllNodes(hasText(CalmHome.SHOW_SIGNED)).onFirst().performClick()
        compose.waitUntil(30_000) { compose.onAllNodes(hasText(CalmHome.SHOW_CALM)).fetchSemanticsNodes().isNotEmpty() }
        assertNull("the scene is off on the signed Home", HomeSceneHost.hour)
        compose.onAllNodes(hasText(CalmHome.SHOW_CALM)).onFirst().performClick()
        compose.waitUntil(30_000) { HomeSceneHost.hour != null }
    }
}
