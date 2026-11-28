package com.riyo.app.ui.mio

import androidx.navigation.NavDestination
import androidx.navigation.NavGraph
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.DialogNavigator
import androidx.navigation.compose.composable
import androidx.navigation.createGraph
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.ui.LOOK1_ROUTES
import com.riyo.app.ui.Look1Registry
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.SettingsViewModel
import com.riyo.app.ui.lookFor
import com.riyo.app.ui.riyoGraph
import com.riyo.app.ui.theme.RiyoLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Mio MB-2 T-21 (plan R5 section 3, R3 N-M4, R4 R3-L2; the pattern of circles' T-X15): every Mio route is a Look 1 route AND is
 * registered as one, through Look 1's receiver (Look1Graph, Look 1 plan R3 section 2.1). NOT YET COMPILED: it needs the Look 1
 * build underneath (it runs on the navigation commit after the rebase onto circles 128).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MioRoutesAreLook1Test {
    private val mio = listOf(Routes.MIO, Routes.MIO_SUBSCRIPTIONS, Routes.MIO_AUTOPAY, Routes.MIO_RECORD, Routes.MIO_ADD, Routes.MIO_PAYMENT, Routes.MIO_EDIT)

    /** R4 (R3-L2) (a): the registry is cleared before each graph build, as Look 1's own N3 does in @Before. */
    @Before fun reset() { Look1Registry.reset() }

    private fun destinations(g: NavGraph): List<NavDestination> = g.flatMap { if (it is NavGraph) destinations(it) else listOf(it) }
    private fun controller(): NavHostController {
        val app = ApplicationProvider.getApplicationContext<RiyoApplication>()
        return NavHostController(app).apply { navigatorProvider.addNavigator(ComposeNavigator()); navigatorProvider.addNavigator(DialogNavigator()) }
    }

    @Test fun check1_everyMioRouteIsLook1_andInTheRouteTable() {
        assertEquals(7, mio.toSet().size)
        mio.forEach { r -> assertEquals(r, RiyoLook.LOOK1, lookFor(r)); assertTrue(r, r in LOOK1_ROUTES) }
    }

    @Test fun check2_theAppsOwnGraphHoldsEveryMioRoute_registeredThroughLook1() {
        mio.forEach { assertFalse("guard: $it is not registered before the build", it in Look1Registry.registered) }
        val app = ApplicationProvider.getApplicationContext<RiyoApplication>()
        val c = controller()
        val graph = c.createGraph(startDestination = Routes.HOME) { riyoGraph(Nav(c), SettingsViewModel(app.container), developerSurfaces = false) }
        val routes = destinations(graph).mapNotNull { it.route }
        mio.forEach { r ->
            assertTrue("$r is in the graph", r in routes)
            assertTrue("$r is registered through Look1Graph", r in Look1Registry.registered)
        }
    }

    @Test fun check2_negativeControl_aPlainComposableRegistrationIsNotLook1Registered() {
        Look1Registry.reset()
        assertFalse(Routes.MIO_AUTOPAY in Look1Registry.registered)
        val c = controller()
        val graph = c.createGraph(startDestination = Routes.MIO_AUTOPAY) { composable(Routes.MIO_AUTOPAY) {} }
        assertTrue(Routes.MIO_AUTOPAY in destinations(graph).mapNotNull { it.route })
        assertFalse("Navigation's own composable records nothing", Routes.MIO_AUTOPAY in Look1Registry.registered)
    }

    private val main = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }.resolve("com/riyo/app")
    private fun noComments(s: String) = s.replace(Regex("""/\*[\s\S]*?\*/"""), "").lines().map { it.substringBefore("//") }.joinToString("\n")

    /** The body of `fun <receiver>.mioGraph(`, braces matched. */
    private fun mioGraphBody(src: String): String {
        val at = src.indexOf("mioGraph(nav: Nav)")
        if (at < 0) return ""
        var i = src.indexOf('{', at); var depth = 0; val start = i
        while (i < src.length) { when (src[i]) { '{' -> depth++; '}' -> { depth--; if (depth == 0) break } }; i++ }
        return src.substring(start, minOf(i + 1, src.length))
    }

    private fun sourceChecks(screen: String, app: String): List<String> = buildList {
        if (!screen.contains("internal fun Look1Graph.mioGraph(nav: Nav)")) add("mioGraph is not declared internal on Look1Graph")
        if (screen.contains("fun NavGraphBuilder.mioGraph(")) add("mioGraph is declared on NavGraphBuilder")
        if (Regex("""\bnavigation\(""").containsMatchIn(mioGraphBody(screen))) add("mioGraph opens a nested navigation block")
        // RiyoApp calls mioGraph( only inside a look1 { } block.
        Regex("""\bmioGraph\(""").findAll(app).forEach { m ->
            val before = app.substring(0, m.range.first)
            val open = before.lastIndexOf("look1 {")
            if (open < 0 || before.substring(open).count { it == '{' } <= before.substring(open).count { it == '}' }) add("mioGraph( is called outside a look1 { } block")
        }
        if (!Regex("""\bmioGraph\(""").containsMatchIn(app)) add("RiyoApp does not call mioGraph")
    }

    @Test fun check3_theSource_mioGraphIsOnLook1sReceiver_internal_noNestedNavigation_andCalledInsideLook1() {
        val screen = noComments(main.resolve("ui/mio/recurring/MioHomeScreen.kt").readText())
        val app = noComments(main.resolve("ui/RiyoApp.kt").readText())
        assertEquals(emptyList<String>(), sourceChecks(screen, app))
        // Negative controls: a NavGraphBuilder declaration, and a nested navigation block, must each fail.
        assertTrue(sourceChecks(screen.replace("internal fun Look1Graph.mioGraph(nav: Nav)", "internal fun NavGraphBuilder.mioGraph(nav: Nav)"), app).isNotEmpty())
        val nested = screen.replace("internal fun Look1Graph.mioGraph(nav: Nav) {", "internal fun Look1Graph.mioGraph(nav: Nav) {\n    navigation(startDestination = \"x\", route = \"y\") { composable(\"x\") {} }")
        assertTrue(sourceChecks(nested, app).isNotEmpty())
        assertTrue(sourceChecks(screen, app.replace("mioGraph(nav)", "}\nmioGraph(nav)\nlook1 {")).isNotEmpty())
    }
}
