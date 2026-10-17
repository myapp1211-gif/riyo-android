package com.riyo.app.ui.dio.centre

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.CentreApp
import com.riyo.app.domain.engine.CentreData
import com.riyo.app.domain.engine.CentreDayGroup
import com.riyo.app.domain.engine.CentreFilter
import com.riyo.app.domain.engine.CentreModel
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.dio.freeze.DioFilter
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.dio.freeze.DioSmallCaps
import java.time.ZoneId

/*
 * RIYO CENTRE: ONE APP'S PAGE. That app's notifications, grouped by day, newest first. Each row is collapsed to who / kind / time
 * (PrivacyPresentationPolicy, honouring Hide names) and its state in words: New, Seen, Need awareness. Seen ones STAY listed.
 * Opening a row marks it seen and opens the existing notification detail, the only place the message is shown.
 * Reached from the Centre (all categories) or through a category (then only that category's notifications).
 */

/** The app as the page should count it: category-restricted when reached through a category. */
internal fun appOf(data: CentreData, pkg: String, category: Category?): CentreApp? =
    if (category == null) data.apps.firstOrNull { it.pkg == pkg }
    else data.categories.firstOrNull { it.category == category }?.apps?.firstOrNull { it.pkg == pkg }

@Composable
fun CentreAppPage(pkg: String, category: Category?, initialFilter: CentreFilter, nav: Nav) {
    val vm: RiyoCentreViewModel = viewModel(factory = RiyoViewModels.Factory)
    val s by vm.state.collectAsStateWithLifecycle()
    var filter by rememberSaveable(initialFilter) { mutableStateOf(initialFilter) }
    val zone = remember { ZoneId.systemDefault() }
    val items = remember(s.data, s.now, pkg, category, filter) { CentreModel.notificationsOf(s.data, pkg, category, filter, s.now) }
    val groups = remember(items, s.now) { CentreModel.dayGroups(items, s.now, zone) }
    CentreAppPageContent(
        state = s, pkg = pkg, category = category, groups = groups, filter = filter, onFilter = { filter = it }, onBack = nav::back,
        onOpen = { n -> vm.opened(n); nav.notification(n.id) },
        onMarkSeen = { n -> vm.clear(CentreClearScope.One(n.id)) },
        onClear = vm::clear,
        needsAwareness = { n -> CentreModel.needsAwareness(n, s.now) },
    )
}

/** Everything the page draws, with no ViewModel and no Nav. [groups] is what the filter selected, already grouped by day. */
@Composable
fun CentreAppPageContent(
    state: CentreState,
    pkg: String,
    category: Category?,
    groups: List<CentreDayGroup>,
    filter: CentreFilter,
    onFilter: (CentreFilter) -> Unit,
    onBack: () -> Unit,
    onOpen: (RiyoNotification) -> Unit,
    onMarkSeen: (RiyoNotification) -> Unit,
    onClear: (CentreClearScope) -> Unit,
    modifier: Modifier = Modifier,
    needsAwareness: (RiyoNotification) -> Boolean = { false },
) {
    var pending by remember { mutableStateOf<ClearRequest?>(null) }
    val app = appOf(state.data, pkg, category)
    val unseenIds = remember(app) { app?.unseenIds.orEmpty().toSet() }
    CentreFrame(modifier) {
        if (app == null) {
            centreHeader(category?.label ?: CentreText.TITLE, null, onBack)
            item(key = "none") { CentreNote(if (state.loaded) CentreText.EMPTY_FILTER else CentreText.LOADING) }
            return@CentreFrame
        }
        val sub = CentreText.plural(app.total, "notification") + (if (app.unseen > 0) " · ${app.unseen} unseen" else " · all seen") + (category?.let { " · in ${it.label}" } ?: "")
        centreHeader(
            app.appName, sub, onBack,
            leading = { AppIcon(app.pkg, app.appName, 48.dp) },
            trailing = {
                // Clear acts on the whole app; under a chip it is "Mark these seen" and acts on exactly the rows shown.
                if (filter == CentreFilter.ALL) {
                    if (app.unseen > 0) CentreClearButton({ pending = ClearRequest(CentreClearScope.App(app.pkg, category), app.unseen, " from ${app.appName}" + (category?.let { " in ${it.label}" } ?: "")) })
                } else {
                    val shownUnseen = groups.flatMap { g -> g.items.map { it.id } }.filter { it in unseenIds }
                    if (shownUnseen.isNotEmpty()) CentreClearButton(
                        { pending = ClearRequest(CentreClearScope.Ids(shownUnseen), shownUnseen.size, "", "Mark ${CentreText.plural(shownUnseen.size, "notification")} seen?") },
                        label = CentreText.MARK_THESE_SEEN,
                    )
                }
            },
        )
        item(key = "filters") {
            CentreChips(
                listOf(
                    DioFilter(CentreFilter.ALL.name, CentreText.filterLabel(CentreFilter.ALL), app.total),
                    DioFilter(CentreFilter.UNSEEN.name, CentreText.filterLabel(CentreFilter.UNSEEN), app.unseen),
                    DioFilter(CentreFilter.NEED_AWARENESS.name, CentreText.filterLabel(CentreFilter.NEED_AWARENESS), app.needAwareness),
                ),
                filter.name, { k -> onFilter(CentreFilter.valueOf(k)) }, Modifier.padding(top = DioFreezeSpace.gap),
            )
        }
        if (groups.isEmpty()) item(key = "empty") { CentreNote(if (state.loaded) CentreText.EMPTY_FILTER else CentreText.LOADING) }
        groups.forEach { g ->
            item(key = "day:${g.label}") { DioSmallCaps(g.label) }
            g.items.forEach { n ->
                item(key = "n:${n.id}") {
                    CentreNotificationRow(
                        n = n, hideNames = state.hideNames, seen = n.id !in unseenIds, awareness = needsAwareness(n),
                        showDay = false, showApp = false, onOpen = { onOpen(n) }, onMarkSeen = { onMarkSeen(n) },
                    )
                }
            }
        }
    }
    pending?.let { req -> CentreClearSheet(req, onConfirm = { onClear(req.scope); pending = null }, onDismiss = { pending = null }) }
}
