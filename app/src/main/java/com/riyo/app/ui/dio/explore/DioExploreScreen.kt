package com.riyo.app.ui.dio.explore

import androidx.compose.foundation.layout.Column
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.compose.runtime.Composable
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.VirtualCategory
import com.riyo.app.ui.dio.DioEntryRow
import com.riyo.app.ui.dio.DioIcons
import com.riyo.app.ui.dio.DioRoutes
import com.riyo.app.ui.dio.DioScaffold
import com.riyo.app.ui.dio.DioSectionHeader
import com.riyo.app.ui.dio.DioTheme
import com.riyo.app.ui.dio.dioStubBody

/*
 * STUB — owned by the DASHBOARD stream (docs/prototype/FILES.md). Replace the body with the deep dashboard inside DIO.
 * Until then it keeps rev 2.6's Explore destinations reachable (Held quietly, Your signal, Worth it, Life ledger,
 * History), with the Phase 3 wording review's candidate subtitles (W-06, W-22, W-07, W-08, W-09; not yet approved).
 * Add any sub-route inside [dioExploreRoutes]; do not edit DioNavGraph.kt, RiyoApp.kt or ViewModels.kt.
 */
fun NavGraphBuilder.dioExploreRoutes(nav: Nav) {
    composable(DioRoutes.EXPLORE) { DioExploreScreen(nav) }
}

@Composable
fun DioExploreScreen(nav: Nav) {
    val c = DioTheme.colors
    DioScaffold(title = "Your digital world", nav = nav, subtitle = "Explore what Riyo kept across your areas.") {
        dioStubBody("The dashboard inside Dio is not built yet.", "dashboard")
        item(key = "existing-h") { DioSectionHeader("Already in Dio") }
        item(key = "existing") {
            Column {
                DioEntryRow(DioIcons.HeldQuietly, c.inkSoft, "Held quietly", "Notifications Riyo kept out of your attention.") { nav.space(VirtualCategory.FILTERED) }
                DioEntryRow(DioIcons.Changes, c.teal, "Your signal", "What Riyo saw and kept, and what it did with it.") { nav.to(Routes.SPIO_SIGNAL) }
                DioEntryRow(DioIcons.WorthIt, c.green, "Worth it", "Per source: how many notifications came, and what you told Riyo about them.") { nav.to(Routes.WORTH) }
                DioEntryRow(DioIcons.Ledger, c.orange, "Life ledger", "Real-world events Riyo understood from your notifications.") { nav.to(Routes.LEDGER) }
                DioEntryRow(DioIcons.History, c.inkSoft, "History", "Everything Riyo kept, including what you've handled.") { nav.to(Routes.HISTORY) }
            }
        }
    }
}
