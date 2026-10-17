package com.riyo.app.ui.dio.centre

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.CentreFilter
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.dio.freeze.DioFreezeShape
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.dio.freeze.DioFreezeTheme
import com.riyo.app.ui.dio.freeze.DioFreezeType

/*
 * RIYO CENTRE: DASHBOARD. A lightweight map of state, for navigation only: tiles with plain counts (All notifications, Unseen,
 * Apps, Categories, Need awareness). No chart, no graph, no ranking, no score, no analytics. A tile opens the list it counts.
 * "Need awareness" is only the existing Attention Engine verdict, carried by the model.
 */

@Composable
fun CentreDashboardScreen(nav: Nav) {
    val vm: RiyoCentreViewModel = viewModel(factory = RiyoViewModels.Factory)
    val s by vm.state.collectAsStateWithLifecycle()
    CentreDashboardContent(s, onBack = nav::back, onNavigate = nav::to)
}

private data class DashTile(val label: String, val count: Int, val route: String)

@Composable
fun CentreDashboardContent(state: CentreState, onBack: () -> Unit, onNavigate: (String) -> Unit, modifier: Modifier = Modifier) {
    val d = state.data.dashboard
    val tiles = listOf(
        DashTile(CentreText.ALL_NOTIFICATIONS, d.total, CentreRoutes.home(CentreFilter.ALL)),
        DashTile(CentreText.UNSEEN, d.unseen, CentreRoutes.home(CentreFilter.UNSEEN)),
        DashTile(CentreText.APPS, d.appCount, CentreRoutes.home(CentreFilter.ALL)),
        DashTile(CentreText.CATEGORIES, d.categoryCount, CentreRoutes.CATEGORIES),
        DashTile(CentreText.NEED_AWARENESS, d.needAwareness, CentreRoutes.home(CentreFilter.NEED_AWARENESS)),
    )
    CentreFrame(modifier) {
        centreHeader(CentreText.DASHBOARD, CentreText.DASHBOARD_SUB, onBack)
        if (!state.loaded) item(key = "loading") { CentreNote(CentreText.LOADING) }
        tiles.chunked(2).forEachIndexed { i, pair ->
            item(key = "dash:$i") {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max).padding(top = DioFreezeSpace.tight), horizontalArrangement = Arrangement.spacedBy(DioFreezeSpace.tight)) {
                    pair.forEach { t -> DashboardTile(t, { onNavigate(t.route) }, Modifier.weight(1f).fillMaxSize()) }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun DashboardTile(t: DashTile, onClick: () -> Unit, modifier: Modifier) {
    val c = DioFreezeTheme.colors
    Column(
        modifier.defaultMinSize(minHeight = 96.dp).clip(DioFreezeShape.card).background(c.glass).border(1.dp, c.hairline, DioFreezeShape.card)
            .clickable(role = Role.Button, onClickLabel = "Open ${t.label}", onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "${t.label}, ${t.count}" }
            .padding(DioFreezeSpace.inset),
    ) {
        Text("${t.count}", style = DioFreezeType.serifHero, color = c.ink, maxLines = 1)
        Text(t.label, style = DioFreezeType.rowTitle, color = c.inkSoft, maxLines = 2)
    }
}
