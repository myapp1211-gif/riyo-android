package com.riyo.app.ui.dio.situations

import androidx.compose.runtime.Composable
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.riyo.app.ui.Nav
import com.riyo.app.ui.dio.DioRoutes
import com.riyo.app.ui.dio.DioScaffold
import com.riyo.app.ui.dio.dioStubBody

/*
 * STUB — owned by the SITUATIONS / THREADS / CHANGES / ARCHIVE stream (docs/prototype/FILES.md). "Situations" is an
 * owner-approved PROTOTYPE name (OWNER-DIO-PROTOTYPE-1015), still PROPOSED for production (rev 2.6 :457-458, :673).
 * Replace the body; add sub-routes only inside [dioSituationsRoutes]; read data through ui/dio/DioPrototypeData.kt's
 * dioSourceFlow with your own adapter in this package.
 */
fun NavGraphBuilder.dioSituationsRoutes(nav: Nav) {
    composable(DioRoutes.SITUATIONS) { DioSituationsScreen(nav) }
}

@Composable
fun DioSituationsScreen(nav: Nav) {
    DioScaffold(title = "Situations", nav = nav, subtitle = "What is in progress across your areas.") {
        dioStubBody("Situations is not built yet.", "situations, threads, changes and archive")
    }
}
