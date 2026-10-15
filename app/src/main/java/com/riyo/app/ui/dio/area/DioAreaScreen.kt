package com.riyo.app.ui.dio.area

import androidx.compose.runtime.Composable
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.riyo.app.domain.model.SpaceIds
import com.riyo.app.ui.Nav
import com.riyo.app.ui.dio.DioEntryRow
import com.riyo.app.ui.dio.DioIcons
import com.riyo.app.ui.dio.DioRoutes
import com.riyo.app.ui.dio.DioScaffold
import com.riyo.app.ui.dio.DioTheme
import com.riyo.app.ui.dio.dioStubBody

/*
 * STUB — owned by the AREAS + DETAIL stream (docs/prototype/FILES.md). Replace with the area as a place in the user's
 * digital world (and its detail flow). Until then it links to the existing area page (rev 2.6 SpaceDetailScreen).
 * Add sub-routes (e.g. an area's situation detail) inside [dioAreaRoutes] only.
 */
fun NavGraphBuilder.dioAreaRoutes(nav: Nav) {
    composable(DioRoutes.AREA, arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
        DioAreaScreen(nav, e.arguments?.getString("id").orEmpty())
    }
}

@Composable
fun DioAreaScreen(nav: Nav, areaId: String) {
    val c = DioTheme.colors
    val title = SpaceIds.defaultOf(areaId)?.label ?: "Your area"
    DioScaffold(title = title, nav = nav) {
        dioStubBody("This area's page in the new Dio is not built yet.", "areas")
        item(key = "current") {
            DioEntryRow(DioIcons.History, c.teal, "Open the current area page", "Everything Riyo keeps for this area, as Dio shows it today.") { nav.space(areaId) }
        }
    }
}
