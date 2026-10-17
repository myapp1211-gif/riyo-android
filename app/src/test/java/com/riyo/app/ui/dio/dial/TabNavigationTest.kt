package com.riyo.app.ui.dio.dial

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * C1: tapping the Home tab must land on Home, from every other tab, with or without a sub-screen opened on the way and
 * with saved screen state (scroll / expanded) in the tab being left. Real NavHost and the real Nav.tab; the destinations
 * are placeholders that keep a rememberSaveable counter, like the dial home's selection and "settled" state.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TabNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private lateinit var controller: NavHostController
    private lateinit var nav: Nav

    private fun route() = controller.currentBackStackEntry?.destination?.route
    private fun stack() = controller.currentBackStack.value.mapNotNull { it.destination.route }

    private fun start() {
        compose.setContent {
            controller = rememberNavController()
            nav = remember(controller) { Nav(controller) }
            NavHost(controller, startDestination = Routes.HOME) {
                listOf(Routes.HOME, Routes.SPIO, Routes.SRIO, Routes.LIO, Routes.MIO, Routes.RIO, Routes.TRIO, "dio/w").forEach { r ->
                    composable(r) {
                        var kept by rememberSaveable { mutableIntStateOf(0) }
                        kept += 0
                        Text("screen:$r")
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun tab(r: String) { compose.runOnUiThread { nav.tab(r) }; compose.waitForIdle() }
    private fun to(r: String) { compose.runOnUiThread { nav.to(r) }; compose.waitForIdle() }

    @Test fun homeFromEveryTabLandsOnHome() {
        start()
        listOf(Routes.SPIO, Routes.SRIO, Routes.LIO, Routes.MIO, Routes.RIO, Routes.TRIO).forEach { other ->
            tab(other); assertEquals(other, route())
            tab(Routes.HOME); assertEquals("Home from $other (stack ${stack()})", Routes.HOME, route())
        }
    }

    @Test fun homeAfterTabHoppingLandsOnHome() {
        start()
        tab(Routes.SPIO); tab(Routes.SRIO); tab(Routes.LIO); tab(Routes.HOME)
        assertEquals(Routes.HOME, route())
        tab(Routes.SPIO); tab(Routes.MIO); tab(Routes.HOME)
        assertEquals(Routes.HOME, route())
    }

    @Test fun homeAfterOpeningASubScreenInDioLandsOnHome() {
        start()
        tab(Routes.SPIO); to("dio/w"); compose.runOnUiThread { nav.back() }; compose.waitForIdle()
        tab(Routes.SRIO); tab(Routes.HOME)
        assertEquals(Routes.HOME, route())
    }

    @Test fun dioTabIsRestoredWhenSelectedAgain() {
        start()
        tab(Routes.SPIO); tab(Routes.HOME); tab(Routes.SPIO)
        assertEquals(Routes.SPIO, route())
    }

    /**
     * Screens open tabs with nav.to (Home's "Open Fio", Home's Lio entry, Fio's links), so the stack can hold two tab
     * destinations at once. A tab tap must still land on that tab, not on the one above it in a restored stack.
     */
    @Test fun tabTapsLandOnTheirOwnTabAfterTabsWereStackedWithNavTo() {
        start()
        to(Routes.SRIO); to(Routes.LIO)                       // [home, srio, lio]
        assertEquals(Routes.LIO, route())
        tab(Routes.SRIO); assertEquals("Fio from [home, srio, lio] (stack ${stack()})", Routes.SRIO, route())
        tab(Routes.HOME); assertEquals("Home (stack ${stack()})", Routes.HOME, route())
        tab(Routes.SRIO); assertEquals("Fio again (stack ${stack()})", Routes.SRIO, route())
        tab(Routes.LIO); assertEquals("Lio (stack ${stack()})", Routes.LIO, route())
        tab(Routes.SRIO); assertEquals("Fio after Lio (stack ${stack()})", Routes.SRIO, route())
        tab(Routes.HOME); assertEquals("Home last (stack ${stack()})", Routes.HOME, route())
    }
}
