package com.riyo.app.ui.dio.centre

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.CentreApp
import com.riyo.app.domain.engine.CentreFilter
import com.riyo.app.domain.model.Category
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.dio.PrototypeMarker
import com.riyo.app.ui.dio.freeze.DioFilter
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.dio.freeze.DioFreezeTheme
import com.riyo.app.ui.dio.freeze.DioFreezeType
import com.riyo.app.domain.engine.CentreModel
import com.riyo.app.ui.design.RiyoGlyphs

/*
 * RIYO CENTRE HOME (PROTOTYPE; DIO-owned notification surface, task DIO-RC-UX-001). Reached by Routes.CENTRE (the Riyo glyph on
 * every tab, Riyo's own relay notification, old deep links) and by dio/centre: the SAME screen. Real app icons are the anchors;
 * each tile says how many notifications and how many are unseen, and when the latest came. No title or body text appears here.
 * Header doors: Search, Dashboard, Suggestions (with a count of what is waiting) and More.
 */

enum class CentreTab { APPS, CATEGORIES }

@Composable
fun CentreHome(nav: Nav, initialFilter: CentreFilter = CentreFilter.ALL) {
    val vm: RiyoCentreViewModel = viewModel(factory = RiyoViewModels.Factory)
    val s by vm.state.collectAsStateWithLifecycle()
    val suggestions = rememberSuggestionCount()
    var filter by rememberSaveable(initialFilter) { mutableStateOf(initialFilter) }
    var tab by rememberSaveable { mutableStateOf(CentreTab.APPS) }
    CentreHomeContent(
        state = s, suggestionCount = suggestions, filter = filter, onFilter = { filter = it }, tab = tab, onTab = { tab = it },
        onBack = nav::back,
        onOpenApp = { a -> nav.to(CentreRoutes.app(a.pkg, null, filter)) },
        onOpenCategory = { nav.to(CentreRoutes.category(it, filter)) },
        onNavigate = nav::to,
        onClear = vm::clear,
    )
}

/** Everything the home draws, with no ViewModel and no Nav: tests feed it a [CentreState] and read the calls it makes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CentreHomeContent(
    state: CentreState,
    suggestionCount: Int,
    filter: CentreFilter,
    onFilter: (CentreFilter) -> Unit,
    tab: CentreTab,
    onTab: (CentreTab) -> Unit,
    onBack: () -> Unit,
    onOpenApp: (CentreApp) -> Unit,
    onOpenCategory: (Category) -> Unit,
    onNavigate: (String) -> Unit,
    onClear: (CentreClearScope) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = DioFreezeTheme.colors
    val showChip = com.riyo.app.ui.dio.prototypeMarkersShown()
    var pending by remember { mutableStateOf<ClearRequest?>(null) }
    val d = state.data.dashboard
    val columns = tileColumns()
    // Under a chip the grid shows only the apps that have items in it, each counted over those items (same as its page).
    val apps = CentreModel.appsFor(state.data, filter, state.now)
    val categories = CentreModel.categoriesFor(state.data, filter, state.now)
    val filteredTotal = apps.sumOf { it.total }
    val filteredUnseenIds = apps.flatMap { it.unseenIds }
    CentreFrame(modifier) {
        centreHeader(CentreText.TITLE, CentreText.HOME_SUB, onBack)
        if (showChip) item(key = "marker") { PrototypeMarker(Modifier.padding(top = DioFreezeSpace.tight)) }
        item(key = "doors") {
            CentreDoors(
                listOf(
                    CentreDoor(CentreText.SEARCH, RiyoGlyphs.Search) { onNavigate(CentreRoutes.SEARCH) },
                    CentreDoor(CentreText.DASHBOARD, RiyoGlyphs.Insight) { onNavigate(CentreRoutes.DASHBOARD) },
                    CentreDoor(CentreText.SUGGESTIONS, RiyoGlyphs.Notification, suggestionCount) { onNavigate(CentreRoutes.SUGGESTIONS) },
                    CentreDoor(CentreText.MORE, RiyoGlyphs.More) { onNavigate(CentreRoutes.MORE) },
                ),
                Modifier.padding(top = DioFreezeSpace.gap),
            )
        }
        item(key = "tabs") {
            CentreChips(
                listOf(DioFilter(CentreTab.APPS.name, CentreText.APPS, d.appCount), DioFilter(CentreTab.CATEGORIES.name, CentreText.CATEGORIES, d.categoryCount)),
                tab.name, { k -> onTab(CentreTab.valueOf(k)) }, Modifier.padding(top = DioFreezeSpace.gap),
            )
        }
        if (!state.loaded) { item(key = "loading") { CentreNote(CentreText.LOADING) }; return@CentreFrame }
        item(key = "filters") {
            CentreChips(
                listOf(
                    DioFilter(CentreFilter.ALL.name, CentreText.filterLabel(CentreFilter.ALL), d.total),
                    DioFilter(CentreFilter.UNSEEN.name, CentreText.filterLabel(CentreFilter.UNSEEN), d.unseen),
                    DioFilter(CentreFilter.NEED_AWARENESS.name, CentreText.filterLabel(CentreFilter.NEED_AWARENESS), d.needAwareness),
                ),
                filter.name, { k -> onFilter(CentreFilter.valueOf(k)) }, Modifier.padding(top = DioFreezeSpace.tight),
            )
        }
        // "Clear all" ALWAYS means the whole Centre, so it shows only under All. Under a chip the button acts on exactly what is shown.
        item(key = "summary") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                if (filter != CentreFilter.ALL) androidx.compose.material3.Text(
                    CentreText.plural(filteredTotal, "notification") + " in " + CentreText.plural(apps.size, "app"),
                    style = DioFreezeType.meta, color = c.inkSoft, modifier = Modifier.weight(1f),
                ) else androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                if (filter == CentreFilter.ALL && d.unseen > 0) CentreClearButton({ pending = ClearRequest(CentreClearScope.All, d.unseen, "") }, label = "Clear all")
                if (filter != CentreFilter.ALL && filteredUnseenIds.isNotEmpty()) CentreClearButton(
                    { pending = ClearRequest(CentreClearScope.Ids(filteredUnseenIds), filteredUnseenIds.size, "", "Mark ${CentreText.plural(filteredUnseenIds.size, "notification")} seen?") },
                    label = CentreText.MARK_THESE_SEEN,
                )
            }
        }
        if (tab == CentreTab.CATEGORIES) {
            if (state.data.categories.isEmpty()) item(key = "empty") { CentreNote(CentreText.EMPTY) }
            else if (categories.isEmpty()) item(key = "empty-filter") { CentreNote(CentreText.EMPTY_FILTER) }
            else categoryRows(categories, onOpenCategory)
        } else {
            if (state.data.apps.isEmpty()) item(key = "empty") { CentreNote(CentreText.EMPTY) }
            else if (apps.isEmpty()) item(key = "empty-filter") { CentreNote(CentreText.EMPTY_FILTER) }
            else appTileRows(apps, columns, onOpenApp)
            item(key = "kept") {
                androidx.compose.material3.Text(CentreText.KEPT_NOTE, style = DioFreezeType.meta, color = c.inkFaint, modifier = Modifier.padding(top = DioFreezeSpace.section))
            }
        }
    }
    pending?.let { req -> CentreClearSheet(req, onConfirm = { onClear(req.scope); pending = null }, onDismiss = { pending = null }) }
}
