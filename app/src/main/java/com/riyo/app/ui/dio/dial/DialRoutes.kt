package com.riyo.app.ui.dio.dial

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.riyo.app.ui.Nav
import com.riyo.app.ui.dio.dial.detail.DialSituationScreen
import com.riyo.app.ui.dio.dial.home.DialHome

/** DIO DAY DIAL routes (PROTOTYPE ONLY). The Dio tab itself shows [DialHome]; these routes keep it and its detail reachable by name. */
object DialRoutes {
    const val HOME = "dio/dial"
    const val ARG = "id"
    const val SITUATION = "dio/dial/situation/{id}"
    /** [id] = DioSituation.id (= DialArc.id), URL-encoded. */
    fun situation(id: String) = "dio/dial/situation/" + android.net.Uri.encode(id)
}

/** Registered once from DioNavGraph. */
fun NavGraphBuilder.dioDialRoutes(nav: Nav) {
    composable(DialRoutes.HOME) { DialHome(nav) }
    composable(DialRoutes.SITUATION, arguments = listOf(navArgument(DialRoutes.ARG) { type = NavType.StringType })) { entry ->
        DialSituationScreen(entry.arguments?.getString(DialRoutes.ARG).orEmpty(), nav)
    }
}
