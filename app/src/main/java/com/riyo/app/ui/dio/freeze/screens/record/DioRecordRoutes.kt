package com.riyo.app.ui.dio.freeze.screens.record

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.riyo.app.ui.Nav

/*
 * DIO FREEZE wave 2 — RECORD stream routes (PROTOTYPE, OWNER-DIO-DESIGN-FREEZE-1015). Shared route strings: this stream
 * owns dio/w/changes, dio/w/archive, dio/w/search; it links to the detail stream's dio/w/situation/{id} and the world
 * stream's dio/w/area/{areaId} by their exact strings (no import of another stream's package).
 */
object DioRecordRoutes {
    const val CHANGES = "dio/w/changes"
    const val ARCHIVE = "dio/w/archive"
    const val SEARCH = "dio/w/search"

    /** Detail stream: id = DioSituation.id, URL-encoded. */
    fun situation(id: String) = "dio/w/situation/" + android.net.Uri.encode(id)
    /** World stream. */
    fun area(areaId: String) = "dio/w/area/" + android.net.Uri.encode(areaId)
}

/** DIO freeze wave 2 hook (owned by the record screen stream). Registered once from DioNavGraph. */
fun NavGraphBuilder.dioFreezeRecordRoutes(nav: Nav) {
    composable(DioRecordRoutes.CHANGES) { DioRecordChangesScreen(nav) }
    composable(DioRecordRoutes.ARCHIVE) { DioRecordArchiveScreen(nav) }
    composable(DioRecordRoutes.SEARCH) { DioRecordSearchScreen(nav) }
}
