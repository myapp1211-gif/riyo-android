package com.riyo.app.ui.dio.freeze.screens.detail

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.riyo.app.ui.Nav

/** The detail stream's shared route (other streams link to it by this exact string). PROTOTYPE. */
object DioSituationDetailRoutes {
    const val ARG = "id"
    const val ROUTE = "dio/w/situation/{id}"
    /** [id] = DioSituation.id ("e:…", "c:…", "d:…", "h:…"), URL-encoded. */
    fun situation(id: String) = "dio/w/situation/" + android.net.Uri.encode(id)
}

/** DIO freeze wave 2 hook (owned by the detail screen stream). Registered once from DioNavGraph. */
fun NavGraphBuilder.dioFreezeSituationDetailRoutes(nav: Nav) {
    composable(DioSituationDetailRoutes.ROUTE, arguments = listOf(navArgument(DioSituationDetailRoutes.ARG) { type = NavType.StringType })) { entry ->
        SituationDetailScreen(entry.arguments?.getString(DioSituationDetailRoutes.ARG).orEmpty(), nav)
    }
}
