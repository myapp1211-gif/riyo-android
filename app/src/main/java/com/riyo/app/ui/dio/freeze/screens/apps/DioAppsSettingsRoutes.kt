package com.riyo.app.ui.dio.freeze.screens.apps

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.riyo.app.ui.Nav

/**
 * The apps stream's routes (DIO freeze wave 2). The other streams' routes are linked by their exact shared strings
 * (WAVE2_BRIEF "SHARED ROUTES"), never by importing another stream's package.
 */
object DioAppsRoutes {
    const val APPS = "dio/w/apps"
    const val APP = "dio/w/apps/{pkg}"
    fun app(pkg: String) = "dio/w/apps/" + android.net.Uri.encode(pkg)
    const val SETTINGS = "dio/w/settings"

    /** Detail stream: `dio/w/situation/{id}` (id = DioSituation.id, URL-encoded). */
    fun situation(id: String) = "dio/w/situation/" + android.net.Uri.encode(id)
}

/** DIO freeze wave 2 hook (owned by the apps screen stream). Registered once from DioNavGraph. */
fun NavGraphBuilder.dioFreezeAppsSettingsRoutes(nav: Nav) {
    composable(DioAppsRoutes.APPS) { DioAppsScreen(nav) }
    composable(DioAppsRoutes.APP, arguments = listOf(navArgument("pkg") { type = NavType.StringType })) { e ->
        DioAppDetailScreen(nav, e.arguments?.getString("pkg").orEmpty())
    }
    composable(DioAppsRoutes.SETTINGS) { DioSettingsScreen(nav) }
}
