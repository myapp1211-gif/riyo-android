package com.riyo.app.ui.dio.area

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.model.SpaceIds
import com.riyo.app.ui.Nav
import com.riyo.app.ui.design.RiyoIconTile
import com.riyo.app.ui.dio.DioEmptyState
import com.riyo.app.ui.dio.DioEntryRow
import com.riyo.app.ui.dio.DioIcons
import com.riyo.app.ui.dio.DioRoutes
import com.riyo.app.ui.dio.DioScaffold
import com.riyo.app.ui.dio.DioSectionHeader
import com.riyo.app.ui.dio.DioShape
import com.riyo.app.ui.dio.DioSpace
import com.riyo.app.ui.dio.DioTheme
import com.riyo.app.ui.dio.DioType
import com.riyo.app.ui.dio.rememberDioCoverage
import com.riyo.app.ui.screens.StorageNotices

/*
 * DIO PROTOTYPE — AN AREA AS A PLACE (Track 3 + Track 6; areas + detail stream, docs/prototype/FILES.md S-AREA).
 * Landing → area (this screen) → "Everything Riyo kept here" (DioAreaKeptScreen) → one item (DioAreaItemScreen) → the
 * existing item detail / ThreadScreen. A part of the user's digital world, not a notification folder: identity, its
 * state in Riyo's own words, its rhythm, what is in progress there, the conversations in it, the changes Riyo recorded,
 * and the apps that feed it. Counts only (N-21 / AM-9): never "{n} need attention", never "needs you".
 */
fun NavGraphBuilder.dioAreaRoutes(nav: Nav) {
    composable(DioRoutes.AREA, arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
        DioAreaScreen(nav, e.arguments?.getString("id").orEmpty())
    }
    composable(DioAreaRoutes.KEPT, arguments = listOf(navArgument("id") { type = NavType.StringType }, navArgument("period") { type = NavType.StringType })) { e ->
        val period = SpioPeriod.entries.firstOrNull { it.name == e.arguments?.getString("period") } ?: SpioPeriod.TODAY
        DioAreaKeptScreen(nav, e.arguments?.getString("id").orEmpty(), period)
    }
    composable(DioAreaRoutes.ITEM, arguments = listOf(navArgument("id") { type = NavType.StringType }, navArgument("key") { type = NavType.StringType })) { e ->
        DioAreaItemScreen(nav, e.arguments?.getString("id").orEmpty(), e.arguments?.getString("key").orEmpty())
    }
}

@Composable
fun DioAreaScreen(nav: Nav, areaId: String) {
    val vm: DioAreaViewModel = viewModel(key = "dio-area-$areaId", factory = DioAreaViewModel.factory(areaId))
    val page by vm.page.collectAsStateWithLifecycle()
    val period by vm.period.collectAsStateWithLifecycle()
    val coverage = rememberDioCoverage(paused = page.paused, now = page.now.takeIf { it > 0 } ?: System.currentTimeMillis())
    val observing = coverage == VisibilityState.OBSERVING
    val c = DioTheme.colors
    val title = page.label.ifBlank { SpaceIds.defaultOf(areaId)?.label ?: "Your area" }
    val tint = areaTint(page.category, page.custom)
    val glyph = areaGlyph(page.category, page.custom)
    val span = DioAreaWords.span(period)

    DioScaffold(title = title, nav = nav, subtitle = page.description) {
        item(key = "storage") { StorageNotices() }
        dioAreaCoverage(coverage, nav)
        item(key = "period") { DioPeriodSwitch(period) { vm.period.value = it } }
        if (!page.loaded) { item(key = "loading") { DioAreaLoading() }; return@DioScaffold }
        if (!page.exists) {
            item(key = "gone") {
                DioEmptyState("This area is no longer in Riyo.", "Notifications Riyo kept here before are still in History.",
                    modifier = Modifier.padding(top = DioSpace.gap))
            }
            return@DioScaffold
        }

        // THE PLACE: identity + state in Riyo's own words (kept, held quietly, in progress; Today vs 7 Days).
        item(key = "place") {
            Column(
                Modifier.fillMaxWidth().padding(top = DioSpace.gap).clip(DioShape.world)
                    .background(Brush.verticalGradient(listOf(c.worldTop, c.worldBottom)))
                    .border(1.dp, c.hairline, DioShape.world)
                    .padding(DioSpace.gutter),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RiyoIconTile(glyph, tint, size = 56.dp)
                    Spacer(Modifier.width(DioSpace.gap))
                    Text(DioAreaWords.state(page.label, page.kept, period, observing), style = DioType.worldLine, color = c.ink,
                        modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
                }
                DioAreaTextLines(
                    listOfNotNull(
                        DioAreaWords.stats(page.stats),
                        DioAreaWords.held(page.heldQuietly, page.kept, period),
                        DioAreaWords.inProgress(page.live.size, page.comingUp.size),
                        DioAreaWords.week(page.keptWeek, period),
                    ),
                    Modifier.padding(top = DioSpace.gap),
                )
            }
        }

        // RHYTHM: when Riyo kept things here (real posting times), no chart axes.
        item(key = "rhythm-h") { DioSectionHeader(if (period == SpioPeriod.TODAY) "Rhythm today" else "Rhythm, last 7 days", prototype = true) }
        item(key = "rhythm") {
            Column(Modifier.fillMaxWidth()) {
                DioRhythmStrip(page.rhythm, period, page.days, page.hourNow, tint)
                DioAreaWords.rhythm(page.rhythm, period, page.peak, page.days)?.let {
                    Text(it, style = DioType.body, color = c.inkSoft, modifier = Modifier.padding(top = DioSpace.tight))
                }
            }
        }

        // IN PROGRESS HERE: live events and what is coming up, Home's own inputs (DUETODAY parity). → existing item detail.
        item(key = "moving-h") { DioSectionHeader("In progress here", prototype = true) }
        val moving = page.live + page.comingUp
        if (moving.isEmpty()) {
            item(key = "moving-empty") {
                if (observing) DioEmptyState("No live updates here right now.", "Deliveries, rides, trips and dates Riyo understands in ${page.label} appear here.")
                else DioEmptyState("Live updates appear here while Riyo can see your notifications.", null)
            }
        } else {
            moving.forEach { m -> item(key = "m-${m.key}") { DioAreaMovingRow(m) { nav.to(com.riyo.app.ui.dio.situations.dioSituationFor(m)) } } }
        }

        if (page.kept == 0) {
            // Nothing kept in the period: say so once, plainly; offer the week when it has something.
            item(key = "none") {
                DioEmptyState(
                    if (observing) "Riyo kept no notifications in ${page.label} $span." else "What Riyo keeps in ${page.label} appears here once it can see your notifications.",
                    if (observing) "Conversations, changes and the apps that feed this area appear here when Riyo keeps notifications in it." else null,
                    modifier = Modifier.padding(top = DioSpace.section),
                )
            }
            if (period == SpioPeriod.TODAY && page.keptWeek > 0) {
                item(key = "try-week") {
                    DioEntryRow(DioIcons.Ledger, c.teal, "See the last 7 days", DioAreaWords.week(page.keptWeek, period),
                        modifier = Modifier.padding(top = DioSpace.tight)) { vm.period.value = SpioPeriod.WEEK }
                }
            }
        } else {
            // CONVERSATIONS: communication threads in this area (masked identity, as the area page shows). → ThreadScreen.
            if (page.conversations.isNotEmpty()) {
                item(key = "conv-h") { DioSectionHeader("Conversations", prototype = true) }
                page.conversations.forEach { r ->
                    item(key = "c-${r.key}") {
                        DioAreaRowView(DioIcons.Threads, tint, r.title, "${r.body} · ${r.appName} · ${whenText(r.at)}", { nav.thread(r.ref) })
                    }
                }
            }

            // CHANGES: what moved on here, from stored stages and instance ends within retention. Read-only.
            item(key = "changes-h") { DioSectionHeader("Changes here", prototype = true) }
            if (page.changes.isEmpty()) {
                item(key = "changes-empty") {
                    DioEmptyState("Riyo recorded no changes here $span.",
                        "When a delivery, trip or bill Riyo follows in ${page.label} moves on, the change appears here.")
                }
            } else {
                page.changes.forEach { ch ->
                    item(key = "ch-${ch.key}") {
                        DioAreaRowView(ch.eventKind?.let(DioIcons::event) ?: DioIcons.Changes, c.green, ch.title,
                            "${ch.what} · ${ch.appName} · ${whenText(ch.at)}", {
                                when (ch.open) {
                                    DioAreaOpen.ITEM -> nav.to(DioAreaRoutes.item(areaId, ch.ref))
                                    DioAreaOpen.NOTIFICATION -> ch.ref.toLongOrNull()?.let(nav::notification)
                                    DioAreaOpen.THREAD -> nav.thread(ch.ref)
                                }
                            })
                    }
                }
            }
            item(key = "changes-all") {
                DioEntryRow(DioIcons.Changes, c.green, "Changes across your areas", "Every change Riyo recorded, in one place.", prototype = true) {
                    nav.to(DioRoutes.CHANGES)
                }
            }

            // THE APPS THAT FEED IT, as Riyo shows apps elsewhere (icon, name, how many kept). → that app's items here.
            item(key = "apps-h") { DioSectionHeader("Apps that feed ${page.label}", prototype = true) }
            page.apps.forEach { a ->
                item(key = "a-${a.packageName}") { DioAreaAppRow(a, period) { nav.to(DioAreaRoutes.item(areaId, DioAreaModel.appKey(a.packageName))) } }
            }

            // DEEPER: everything Riyo kept here in the period.
            item(key = "deeper-h") { DioSectionHeader("Go deeper", prototype = true) }
            item(key = "deeper") {
                DioEntryRow(DioIcons.History, tint, "Everything Riyo kept here", "Conversations, events and apps in ${page.label}, $span.") {
                    nav.to(DioAreaRoutes.kept(areaId, period))
                }
            }
        }

        item(key = "classic") { DioClassicAreaLink { nav.space(areaId) } }
    }
}
