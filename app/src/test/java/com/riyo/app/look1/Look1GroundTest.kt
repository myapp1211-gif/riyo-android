package com.riyo.app.look1

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.ui.Routes
import com.riyo.app.ui.design.HomeSceneHost
import com.riyo.app.ui.design.RiyoAmbient
import com.riyo.app.ui.theme.DarkRiyoColors
import com.riyo.app.ui.theme.LightRiyoColors
import com.riyo.app.ui.theme.RiyoProbeSite
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

/**
 * N4 (plan R3; sheet e.3, M5): the ground at ui/RiyoApp.kt's root Box and Scaffold, and the Scaffold's content colour read at the
 * NavHost's probe (re-check L-1). The route walk (N3's sample, both looks) runs dark here and light in Look1ComposedSampleTest,
 * with the same assertions (Look1App.checkShown); the tabs off the scene are walked in Look1BarFollowsTabTest (N8), light and
 * dark. Over the scene (the forced device flag) only hook values and alpha are checked (R2, M1).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look1GroundTest {
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    private val tz = java.util.TimeZone.getDefault()
    private var fingerprint: String? = null
    @Before fun before() {
        RiyoAmbient.enabled = false; java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"))
        fingerprint = android.os.Build.FINGERPRINT; HomeSceneHost.hour = null; HomeSceneHost.dioHour = null
    }
    @After fun after() {
        ReflectionHelpers.setStaticField(android.os.Build::class.java, "FINGERPRINT", fingerprint)
        com.riyo.app.ui.dio.home.PrototypeHome.reset()
        RiyoAmbient.enabled = true; java.util.TimeZone.setDefault(tz)
    }

    @Test fun everyRouteOfTheSample_groundsAndContentColour_dark() {
        Look1App.start(compose, dark = true)
        Look1App.walk(compose, dark = true)
        // A ground pixel off the scene, located from a named node: History (frozen) and Settings (Look 1).
        for ((route, page, colour) in listOf(Triple(Routes.HISTORY, "history", DarkRiyoColors.background.value), Triple(Routes.SETTINGS, "settings", com.riyo.app.ui.theme.Look1DarkRiyoColors.background.value))) {
            val p = Look1Pages.frozen.plus(Look1Pages.look1).first { it.name == page }
            Look1App.open(compose, route) { p.known.shown(compose) && (if (page == "settings") Look1App.look1Shown(compose) else Look1App.frozenShown(compose)) }
            val b = Look1Pixels.capture(compose)
            val pt = p.ground!!.place.at(p.ground.node.find(compose)!!.boundsInWindow, 3f)
            assertEquals("$page ground pixel", Look1Pixels.argb((colour shr 32).toInt()), Look1Pixels.argb(b.getPixel(pt.first, pt.second)))
        }
    }

    /** Home and Dio over the scene, with the forced device flag (per test): hook values and alpha only, no pixel. */
    private fun overTheScene(dark: Boolean) {
        ReflectionHelpers.setStaticField(android.os.Build::class.java, "FINGERPRINT", "google/emulator/generic:14/test-keys")
        Look1App.start(compose, dark)
        val today = if (dark) DarkRiyoColors else LightRiyoColors
        fun checkScene(what: String) {
            compose.look1Resume()
            compose.mainClock.autoAdvance = false; compose.mainClock.advanceTimeBy(400); compose.waitForIdle()
            assertTrue("$what: no RiyoLookScope on the page", compose.probes(RiyoProbeSite.DESTINATION).isEmpty())
            assertTrue("$what: no RiyoLookScope on the bar", compose.probes(RiyoProbeSite.BAR).isEmpty())
            assertEquals("$what: the root ground is today's", today.background, compose.probes(RiyoProbeSite.ROOT).single().groundKey())
            val container = compose.probes(RiyoProbeSite.SCAFFOLD).single().groundKey()!!
            assertEquals("$what: the container is clear over the scene (1 - sceneAlpha)", 0f, container.alpha, 0f)
            assertEquals("$what: the container is today's ground", today.background.copy(alpha = 1f), container.copy(alpha = 1f))
            compose.look1Resume()
        }
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitUntil(30_000) { HomeSceneHost.hour != null }
        assertNotNull(HomeSceneHost.hour)
        checkScene("Calm Home")
        compose.onNodeWithTag("nav-slot-0").performClick()
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitUntil(30_000) { HomeSceneHost.dioHour != null }
        checkScene("Day Dial")
    }

    @Test fun overTheScene_light() = overTheScene(false)
    @Test fun overTheScene_dark() = overTheScene(true)
}
