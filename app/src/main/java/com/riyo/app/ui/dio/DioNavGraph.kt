package com.riyo.app.ui.dio

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.riyo.app.ui.Nav
import com.riyo.app.ui.dio.archive.dioArchiveRoutes
import com.riyo.app.ui.dio.area.dioAreaRoutes
import com.riyo.app.ui.dio.changes.dioChangesRoutes
import com.riyo.app.ui.dio.explore.dioExploreRoutes
import com.riyo.app.ui.dio.situations.dioSituationsRoutes
import com.riyo.app.ui.dio.threads.dioThreadsRoutes
import com.riyo.app.ui.dio.busy.dioBusyRoutes
import com.riyo.app.ui.dio.freeze.dioFreezeRoutes
import com.riyo.app.ui.dio.freeze.screens.world.dioFreezeWorldRoutes
import com.riyo.app.ui.dio.freeze.screens.world.dioFreezeAreasListRoute
import com.riyo.app.ui.dio.freeze.screens.detail.dioFreezeSituationDetailRoutes
import com.riyo.app.ui.dio.freeze.screens.record.dioFreezeRecordRoutes
import com.riyo.app.ui.dio.freeze.screens.apps.dioFreezeAppsSettingsRoutes
import com.riyo.app.ui.dio.dial.dioDialRoutes
import com.riyo.app.ui.dio.centre.dioCentreRoutes
import com.riyo.app.ui.screens.SpioScreen

/*
 * Every Dio prototype route, registered once from RiyoApp's NavHost. Owned by the foundation stage: parallel streams
 * add their own sub-routes inside their own `dio…Routes()` function, in their own file, and never edit this file,
 * RiyoApp.kt or ViewModels.kt (docs/prototype/FILES.md).
 */
fun NavGraphBuilder.dioPrototypeGraph(nav: Nav) {
    composable(DioRoutes.CLASSIC) { SpioScreen(nav) }
    composable(DioRoutes.PREVIOUS_LANDING) { DioLandingScreen(nav) }
    dioExploreRoutes(nav)
    dioAreaRoutes(nav)
    dioSituationsRoutes(nav)
    dioThreadsRoutes(nav)
    dioChangesRoutes(nav)
    dioArchiveRoutes(nav)
    dioBusyRoutes(nav)
    // DIO design freeze (OWNER-DIO-DESIGN-FREEZE-1015): components gallery + wave 2 screen hooks, one per stream.
    dioFreezeRoutes(nav)
    dioFreezeWorldRoutes(nav)
    dioFreezeAreasListRoute(nav)
    dioFreezeSituationDetailRoutes(nav)
    dioFreezeRecordRoutes(nav)
    dioFreezeAppsSettingsRoutes(nav)
    // DIO day dial (PROTOTYPE): dio/dial and dio/dial/situation/{id}; the Dio tab itself shows the dial home.
    dioDialRoutes(nav)
    // RIYO CENTRE (PROTOTYPE; DIO-RC-UX-001): dio/centre/... ; Routes.CENTRE renders the same home.
    dioCentreRoutes(nav)
}
