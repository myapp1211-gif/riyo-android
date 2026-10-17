package com.riyo.app.ui.dio.centre

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.CentreCategoryEntry
import com.riyo.app.domain.model.Category
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.dio.freeze.DioCalmRow
import com.riyo.app.ui.dio.freeze.DioFreezeTheme
import com.riyo.app.ui.dio.freeze.area

/*
 * RIYO CENTRE: CATEGORIES. The ten canonical categories with their real names (Money, Work, Personal, Social, Shopping,
 * Entertainment, Travel, Calendar, News, Other), in Category.entries order; only the ones that have notifications. Tap one for
 * its apps. The category is RiyoNotification.category as the user's own moves already set it.
 */

/** "12 notifications, 3 unseen, 2 apps". */
internal fun categorySpoken(e: CentreCategoryEntry): String =
    "${e.category.label}, ${CentreText.plural(e.total, "notification")}, " + (if (e.unseen > 0) "${e.unseen} unseen" else "all seen") + ", ${CentreText.plural(e.apps.size, "app")}"

/** The category rows (also drawn inside the home's Categories tab). */
@Composable
internal fun CategoryRowItem(e: CentreCategoryEntry, onOpen: (Category) -> Unit) {
    val c = DioFreezeTheme.colors
    val line = CentreText.plural(e.total, "notification") + (if (e.unseen > 0) " · ${e.unseen} new" else "") + " · " + CentreText.plural(e.apps.size, "app")
    DioCalmRow(
        title = e.category.label, line = line, barColor = c.area(e.category.name), spoken = categorySpoken(e),
        onClick = { onOpen(e.category) }, clickLabel = "Open ${e.category.label}", lineMaxLines = 2,
    )
}

internal fun LazyListScope.categoryRows(categories: List<CentreCategoryEntry>, onOpen: (Category) -> Unit) {
    categories.forEach { e -> item(key = "cat:${e.category.name}") { CategoryRowItem(e, onOpen) } }
}

@Composable
fun CentreCategoriesScreen(nav: Nav) {
    val vm: RiyoCentreViewModel = viewModel(factory = RiyoViewModels.Factory)
    val s by vm.state.collectAsStateWithLifecycle()
    CentreCategoriesContent(s, onBack = nav::back, onOpenCategory = { nav.to(CentreRoutes.category(it)) })
}

@Composable
fun CentreCategoriesContent(state: CentreState, onBack: () -> Unit, onOpenCategory: (Category) -> Unit, modifier: Modifier = Modifier) {
    CentreFrame(modifier) {
        centreHeader(CentreText.CATEGORIES, "Notifications by category. Tap one to see its apps.", onBack)
        when {
            !state.loaded -> item(key = "loading") { CentreNote(CentreText.LOADING) }
            state.data.categories.isEmpty() -> item(key = "empty") { CentreNote(CentreText.EMPTY) }
            else -> categoryRows(state.data.categories, onOpenCategory)
        }
    }
}
