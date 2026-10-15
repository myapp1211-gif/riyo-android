package com.riyo.app.ui.dio.threads

import androidx.compose.runtime.Composable
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.riyo.app.ui.Nav
import com.riyo.app.ui.dio.DioRoutes
import com.riyo.app.ui.dio.DioScaffold
import com.riyo.app.ui.dio.dioStubBody

/*
 * STUB — owned by the SITUATIONS / THREADS / CHANGES / ARCHIVE stream (docs/prototype/FILES.md). "Threads" is an
 * owner-approved PROTOTYPE name (OWNER-DIO-PROTOTYPE-1015), still PROPOSED for production (rev 2.6 :457-458, :673).
 * Replace the body; add sub-routes only inside [dioThreadsRoutes]; read data through ui/dio/DioPrototypeData.kt's
 * dioSourceFlow with your own adapter in this package.
 */
fun NavGraphBuilder.dioThreadsRoutes(nav: Nav) {
    composable(DioRoutes.THREADS) { DioThreadsScreen(nav) }
}

@Composable
fun DioThreadsScreen(nav: Nav) {
    DioScaffold(title = "Threads", nav = nav, subtitle = "Conversations and events, as Riyo kept them.") {
        dioStubBody("Threads is not built yet.", "situations, threads, changes and archive")
    }
}
