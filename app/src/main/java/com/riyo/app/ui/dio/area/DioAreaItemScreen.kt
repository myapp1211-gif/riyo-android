package com.riyo.app.ui.dio.area

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.design.RiyoIconTile
import com.riyo.app.ui.dio.DioEmptyState
import com.riyo.app.ui.dio.DioIcons
import com.riyo.app.ui.dio.DioScaffold
import com.riyo.app.ui.dio.DioSectionHeader
import com.riyo.app.ui.dio.DioSpace
import com.riyo.app.ui.dio.DioSurface
import com.riyo.app.ui.dio.DioTheme
import com.riyo.app.ui.dio.DioType

/*
 * DIO PROTOTYPE — ONE ITEM IN AN AREA (areas + detail stream): an event (its path and every update Riyo kept, in order)
 * or one app's notifications in the area. Riyo's labels only (kind, stage, event type, masked identity); each update
 * opens the existing item detail (`notification/{id}`, rev 2.6 "Situation Detail" mapping), which handles reveal and
 * hidden text exactly as today. Read-only: no action here changes anything.
 */
@Composable
fun DioAreaItemScreen(nav: Nav, areaId: String, key: String) {
    val vm: DioAreaItemViewModel = viewModel(key = "dio-area-item-$areaId-$key", factory = DioAreaItemViewModel.factory(areaId, key))
    val item by vm.item.collectAsStateWithLifecycle()
    val c = DioTheme.colors
    val event = item.kind == DioAreaItem.Kind.EVENT

    DioScaffold(title = item.title.ifBlank { if (event) "Event" else "App" }, nav = nav, subtitle = item.areaLabel.ifBlank { null }) {
        if (!item.loaded) { item(key = "loading") { DioAreaLoading() }; return@DioScaffold }
        if (!item.found) {
            item(key = "gone") {
                DioEmptyState("Riyo no longer keeps this here.",
                    "Notifications leave Riyo after your retention period, or this moved to another area. History has everything Riyo still keeps.",
                    modifier = Modifier.padding(top = DioSpace.gap))
            }
            return@DioScaffold
        }

        item(key = "head") {
            DioSurface(raised = true, modifier = Modifier.padding(top = DioSpace.tight)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (event) RiyoIconTile(item.eventKind?.let(DioIcons::event) ?: DioIcons.Situations, c.orange, size = 48.dp)
                    else AppIcon(item.packageName, item.appName, 48.dp)
                    Spacer(Modifier.width(DioSpace.gap))
                    Column(Modifier.weight(1f)) {
                        Text(item.subtitle, style = DioType.rowTitle, color = c.ink)
                        item.status?.let { Text(it, style = DioType.body, color = c.inkSoft) }
                    }
                }
            }
        }

        if (event && item.path.isNotEmpty()) {
            item(key = "path-h") { DioSectionHeader("Its usual path", prototype = true) }
            item(key = "path") { DioPathView(item.path) }
        }

        item(key = "entries-h") { DioSectionHeader(if (event) "Updates Riyo kept, in order" else "What Riyo keeps from ${item.appName} here", prototype = true) }
        item.entries.forEach { e ->
            item(key = "e-${e.id}") {
                DioAreaRowView(if (event) item.eventKind?.let(DioIcons::event) ?: DioIcons.Situations else DioIcons.History,
                    if (event) c.orange else c.teal, e.label, "${e.appName} · ${whenText(e.at)}", { nav.notification(e.id) })
            }
        }
        item(key = "note") {
            DioAreaTextLines(listOf("Open an update to see it as Riyo keeps it."), Modifier.padding(top = DioSpace.gap))
        }
    }
}

/** The usual path for an event's kind: done, now, ahead. Words and shape carry the state, not colour alone. */
@Composable
private fun DioPathView(steps: List<DioPathStep>) {
    val c = DioTheme.colors
    Column(Modifier.fillMaxWidth().padding(start = DioSpace.hair)) {
        steps.forEachIndexed { i, s ->
            val word = when (s.state) { DioPathStep.State.DONE -> "done"; DioPathStep.State.NOW -> "now"; DioPathStep.State.AHEAD -> "ahead" }
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "${s.label}: $word" },
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(DioSpace.touch).clearAndSetSemantics { }, horizontalAlignment = Alignment.CenterHorizontally) {
                    val dot = Modifier.size(if (s.state == DioPathStep.State.NOW) 16.dp else 10.dp).clip(CircleShape)
                    when (s.state) {
                        DioPathStep.State.DONE -> Box(dot.background(c.inkSoft))
                        DioPathStep.State.NOW -> Box(dot.background(c.live).border(3.dp, c.surface, CircleShape))
                        DioPathStep.State.AHEAD -> Box(dot.border(1.dp, c.inkFaint, CircleShape))
                    }
                    if (i < steps.lastIndex) Box(Modifier.width(2.dp).height(DioSpace.inset).background(c.hairline))
                }
                Text(
                    if (s.state == DioPathStep.State.NOW) "${s.label} · now" else s.label,
                    style = DioType.body, color = if (s.state == DioPathStep.State.AHEAD) c.inkFaint else c.ink,
                    fontWeight = if (s.state == DioPathStep.State.NOW) FontWeight.SemiBold else null,
                    modifier = Modifier.clearAndSetSemantics { },
                )
            }
        }
    }
}
