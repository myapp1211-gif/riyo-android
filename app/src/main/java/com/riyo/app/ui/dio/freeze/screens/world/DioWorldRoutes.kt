package com.riyo.app.ui.dio.freeze.screens.world

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.riyo.app.ui.Nav

/**
 * DIO freeze wave 2 hook (owned by the world screen stream). Registered once from DioNavGraph.
 * dio/w (Digital World home), dio/w/away[?since=] (While you were away), dio/w/area/{areaId} (one area).
 * Route strings: [DioWorldRoutes] (DioWorldLogic.kt).
 */
fun NavGraphBuilder.dioFreezeWorldRoutes(nav: Nav) {
    composable(DioWorldRoutes.HOME) { DioWorldHome(nav) }
    composable(
        DioWorldRoutes.AWAY_PATTERN,
        arguments = listOf(navArgument("since") { type = NavType.StringType; nullable = true; defaultValue = null }),
    ) { entry -> DioAwayScreen(nav, entry.arguments?.getString("since")) }
    composable(DioWorldRoutes.AREA, arguments = listOf(navArgument("areaId") { type = NavType.StringType })) { entry ->
        DioAreaWorldScreen(nav, entry.arguments?.getString("areaId").orEmpty())
    }
}
