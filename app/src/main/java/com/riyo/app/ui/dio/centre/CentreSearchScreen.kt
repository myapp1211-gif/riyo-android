package com.riyo.app.ui.dio.centre

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.CentreModel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.design.RiyoIcons
import com.riyo.app.ui.dio.freeze.DioFreezeShape
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.dio.freeze.DioFreezeTheme
import com.riyo.app.ui.dio.freeze.DioFreezeType

/*
 * RIYO CENTRE: SEARCH. Matching looks inside the stored notifications of the Centre window (app, who, title, text), but results
 * are drawn as MASKED rows (who or app, kind, time): the matched text itself is never printed. Open one to read it.
 */

@Composable
fun CentreSearchScreen(nav: Nav) {
    val vm: RiyoCentreViewModel = viewModel(factory = RiyoViewModels.Factory)
    val s by vm.state.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    CentreSearchContent(
        state = s, query = query, onQuery = { vm.query.value = it }, results = results, onBack = nav::back,
        onOpen = { n -> vm.opened(n); nav.notification(n.id) },
        isSeen = CentreModel::isSeen, needsAwareness = { n -> CentreModel.needsAwareness(n, s.now) },
    )
}

@Composable
fun CentreSearchContent(
    state: CentreState,
    query: String,
    onQuery: (String) -> Unit,
    results: List<RiyoNotification>,
    onBack: () -> Unit,
    onOpen: (RiyoNotification) -> Unit,
    modifier: Modifier = Modifier,
    isSeen: (RiyoNotification) -> Boolean = { false },
    needsAwareness: (RiyoNotification) -> Boolean = { false },
) {
    val c = DioFreezeTheme.colors
    CentreFrame(modifier) {
        centreHeader(CentreText.SEARCH, null, onBack)
        item(key = "field") {
            OutlinedTextField(
                value = query, onValueChange = onQuery, singleLine = true,
                placeholder = { Text(CentreText.SEARCH_HINT) },
                leadingIcon = { Icon(RiyoIcons.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(RiyoIcons.Close, "Clear search") } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                shape = DioFreezeShape.pill,
                modifier = Modifier.fillMaxWidth().padding(top = DioFreezeSpace.gap),
            )
        }
        if (query.isBlank()) {
            item(key = "hint") { CentreNote(CentreText.SEARCH_EMPTY) }
            return@CentreFrame
        }
        item(key = "count") {
            Text(
                if (results.isEmpty()) "No matches" else "${results.size} found", style = DioFreezeType.meta, color = c.inkSoft,
                modifier = Modifier.padding(top = DioFreezeSpace.gap),
            )
        }
        results.forEach { n ->
            item(key = "r:${n.id}") {
                CentreNotificationRow(
                    n = n, hideNames = state.hideNames, seen = isSeen(n), awareness = needsAwareness(n),
                    showDay = true, showApp = true, onOpen = { onOpen(n) }, onMarkSeen = null,
                )
            }
        }
    }
}
