package com.riyo.app.look1

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.navigation.NavDestination
import androidx.navigation.NavGraph
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.DialogNavigator
import androidx.navigation.createGraph
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.ui.LOOK1_ROUTES
import com.riyo.app.ui.Look1Registry
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.SettingsViewModel
import com.riyo.app.ui.design.RiyoAmbient
import com.riyo.app.ui.lookFor
import com.riyo.app.ui.riyoGraph
import com.riyo.app.ui.theme.RiyoLook
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * N3 (plan R3; sheet e.2, M5; section 2.1 points 6 and 7): every destination of the app's graph is tied to lookFor(route).
 * Layer 1 builds the app's own graph (riyoGraph) with createGraph on a controller, composing no screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Look1NavGraphWalkTest {
    @Before fun reset() { Look1Registry.reset() }

    private fun destinations(g: NavGraph): List<NavDestination> = g.flatMap { if (it is NavGraph) destinations(it) else listOf(it) }

    private fun graph(developerSurfaces: Boolean): NavGraph {
        val app = ApplicationProvider.getApplicationContext<RiyoApplication>()
        val controller = NavHostController(app).apply {
            navigatorProvider.addNavigator(ComposeNavigator()); navigatorProvider.addNavigator(DialogNavigator())
        }
        val vm = SettingsViewModel(app.container)
        return controller.createGraph(startDestination = Routes.HOME) { riyoGraph(Nav(controller), vm, developerSurfaces) }
    }

    private fun check(developerSurfaces: Boolean) {
        val all = destinations(graph(developerSurfaces))
        val registered = Look1Registry.registered
        all.forEach { d ->
            val r = d.route!!
            assertEquals("$r: registered through Look1Graph exactly when lookFor says LOOK1", lookFor(r) == RiyoLook.LOOK1, r in registered)
            assertTrue("$r is classified (Look 1, frozen or dio/)", r in LOOK1_ROUTES || r in FROZEN_ROUTES || r.startsWith("dio/"))
        }
        assertTrue("every registered route is in the graph", registered.all { r -> all.any { it.route == r } })
        val routes = all.map { it.route!! }
        val expectedLook1 = if (developerSurfaces) LOOK1_ROUTES else LOOK1_ROUTES - Routes.DIAGNOSTICS
        assertEquals(expectedLook1, registered)
        assertTrue("every frozen Routes registration is in the graph", FROZEN_ROUTES.all { it in routes })
        println("Look1 N3 layer 1 (developerSurfaces=$developerSurfaces): ${all.size} destinations, ${registered.size} Look 1, " +
            "${routes.count { it in FROZEN_ROUTES }} frozen Routes, ${routes.count { it.startsWith("dio/") }} dio/")
    }

    @Test fun everyDestination_isTiedToLookFor_withDeveloperSurfaces() = check(true)
    @Test fun everyDestination_isTiedToLookFor_releaseShape() = check(false)
}

/** N3 layer 2: composed looks, a sample, in the real RiyoApp (light); the same walk runs dark in Look1GroundTest (N4). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look1ComposedSampleTest {
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    private val tz = java.util.TimeZone.getDefault()
    @Before fun before() { RiyoAmbient.enabled = false; java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC")) }
    @After fun after() { RiyoAmbient.enabled = true; java.util.TimeZone.setDefault(tz) }

    @Test fun everyLook1RouteIsLook1_andEveryFrozenRouteHasNoScope_light() {
        Look1App.start(compose, dark = false)
        val (l, f) = Look1App.walk(compose, dark = false)
        assertTrue(l >= 25 && f == 14)
    }
}
