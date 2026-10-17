package com.riyo.app.ui.dio.centre

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.CentreApp
import com.riyo.app.domain.engine.CentreFilter
import com.riyo.app.domain.engine.CentreModel
import com.riyo.app.domain.model.Category
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels

/** RIYO CENTRE: ONE CATEGORY. Its apps (counts restricted to this category); an app opens its page filtered to this category. */
@Composable
fun CentreCategoryAppsScreen(category: Category?, filter: CentreFilter, nav: Nav) {
    val vm: RiyoCentreViewModel = viewModel(factory = RiyoViewModels.Factory)
    val s by vm.state.collectAsStateWithLifecycle()
    CentreCategoryAppsContent(
        state = s, category = category, onBack = nav::back,
        onOpenApp = { a -> category?.let { nav.to(CentreRoutes.app(a.pkg, it, filter)) } },
        onClear = vm::clear, filter = filter,
    )
}

@Composable
fun CentreCategoryAppsContent(
    state: CentreState, category: Category?, onBack: () -> Unit, onOpenApp: (CentreApp) -> Unit, onClear: (CentreClearScope) -> Unit,
    modifier: Modifier = Modifier, filter: CentreFilter = CentreFilter.ALL,
) {
    var pending by remember { mutableStateOf<ClearRequest?>(null) }
    // Under a filter the category and its apps are counted over the filtered items only (same as their pages).
    val entry = CentreModel.categoriesFor(state.data, filter, state.now).firstOrNull { it.category == category }
    val columns = tileColumns()
    CentreFrame(modifier) {
        centreHeader(
            category?.label ?: CentreText.CATEGORIES,
            entry?.let { CentreText.plural(it.total, "notification") + (if (it.unseen > 0) ", ${it.unseen} unseen" else ", all seen") + " in " + CentreText.plural(it.apps.size, "app") },
            onBack,
            trailing = {
                if (category != null && entry != null && entry.unseen > 0) {
                    if (filter == CentreFilter.ALL) CentreClearButton({ pending = ClearRequest(CentreClearScope.CategoryScope(category), entry.unseen, " in ${category.label}") })
                    else entry.apps.flatMap { it.unseenIds }.let { ids ->
                        CentreClearButton({ pending = ClearRequest(CentreClearScope.Ids(ids), ids.size, "", "Mark ${CentreText.plural(ids.size, "notification")} seen?") }, label = CentreText.MARK_THESE_SEEN)
                    }
                }
            },
        )
        when {
            !state.loaded -> item(key = "loading") { CentreNote(CentreText.LOADING) }
            entry == null || entry.apps.isEmpty() -> item(key = "empty") { CentreNote(CentreText.EMPTY_FILTER) }
            else -> appTileRows(entry.apps, columns, onOpenApp)
        }
    }
    pending?.let { req -> CentreClearSheet(req, onConfirm = { onClear(req.scope); pending = null }, onDismiss = { pending = null }) }
}
