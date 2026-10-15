package com.riyo.app.ui.dio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.design.RiyoIconTile
import com.riyo.app.ui.design.RiyoSegmented
import com.riyo.app.ui.screens.StorageNotices

/*
 * DIO LANDING (prototype, Track 2). "Dio — Your digital world, at a glance." Orientation first, then an invitation to
 * explore: the world (areas as places, from real counts), one honest line of Riyo's record, what is in progress, and
 * gentle ways in. Not an inbox, not notification analytics: no hero count, no chart, no "needs you" (V4:340).
 */
@Composable
fun DioLandingScreen(nav: Nav) {
    val vm: DioWorldViewModel = viewModel(factory = DioWorldViewModel.Factory)
    val world by vm.world.collectAsStateWithLifecycle()
    val period by vm.period.collectAsStateWithLifecycle()
    val coverage = rememberDioCoverage(paused = world.paused, now = world.now.takeIf { it > 0 } ?: System.currentTimeMillis())
    val c = DioTheme.colors

    // The title and subtitle are the shipped Dio strings (SpioScreen.kt:101-102), kept exactly.
    DioLandingFrame(nav, title = "Dio", subtitle = "Your digital world, at a glance.") {
        item(key = "storage") { StorageNotices() }
        // COVERAGE: what Riyo can see decides what Dio may say. Never "quiet" for missing data.
        Visibility.headline(coverage)?.let { (title, body) ->
            item(key = "coverage") {
                DioCoverageNotice(
                    title, body, paused = coverage == VisibilityState.PAUSED,
                    actionLabel = when (coverage) {
                        VisibilityState.NO_ACCESS -> "Turn on notification access"
                        VisibilityState.PAUSED -> "Open privacy settings"
                        else -> null
                    },
                    onAction = when (coverage) {
                        VisibilityState.NO_ACCESS -> ({ nav.to(Routes.ACCESS) })
                        VisibilityState.PAUSED -> ({ nav.to(Routes.PRIVACY) })
                        else -> null
                    },
                )
            }
        }
        item(key = "period") {
            RiyoSegmented(SpioPeriod.entries.map { it.label }, period.ordinal, onSelect = { vm.period.value = SpioPeriod.entries[it] },
                modifier = Modifier.padding(top = DioSpace.tight))
        }
        if (!world.loaded) {
            item(key = "loading") {
                DioEmptyState("Opening your digital world…", null, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            return@DioLandingFrame
        }

        // THE WORLD + its one line.
        item(key = "world") {
            Column(Modifier.fillMaxWidth().padding(top = DioSpace.gap)) {
                DioWorldMap(world.areas, world.period, onOpen = { nav.to(DioRoutes.area(it.id)) })
                world.line?.let { line ->
                    Text(line.text, style = DioType.worldLine, color = c.ink, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = DioSpace.gap, start = DioSpace.tight, end = DioSpace.tight)
                            .semantics { liveRegion = LiveRegionMode.Polite })
                }
                Text("Touch a place to step into it.", style = DioType.caption, color = c.inkFaint, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = DioSpace.hair))
            }
        }

        // IN PROGRESS: live events and what is coming up, in Riyo's words (kind, stage, when, app). Never message text.
        item(key = "moving-h") { DioSectionHeader("In progress", prototype = true) }
        if (world.moving.isEmpty()) {
            item(key = "moving-empty") {
                // Absence is said only while Riyo can see (Decision 9; Freeze §10). Otherwise it says why it can't.
                if (coverage == VisibilityState.OBSERVING) DioEmptyState("No live updates in Riyo right now.", "Deliveries, rides, trips and dates Riyo understands appear here.")
                else DioEmptyState("Live updates appear here while Riyo can see your notifications.", null)
            }
        } else {
            world.moving.forEach { m -> item(key = "m-${m.key}") { MovingRow(m) { nav.to(com.riyo.app.ui.dio.situations.dioSituationFor(m)) } } }
        }

        // WAYS IN: the dashboard inside DIO, then the four concepts.
        item(key = "explore-h") { DioSectionHeader("Explore", prototype = true) }
        item(key = "explore") {
            DioSurface(raised = true, onClick = { nav.to(DioRoutes.EXPLORE) }, clickLabel = "Explore your digital world") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RiyoIconTile(DioIcons.Explore, c.teal, size = 48.dp)
                    Spacer(Modifier.width(DioSpace.gap))
                    Column(Modifier.weight(1f)) {
                        Text("Explore your digital world", style = DioType.rowTitle, color = c.ink)
                        Text("Your areas, and what Riyo kept and held quietly in them.", style = DioType.body, color = c.inkSoft)
                    }
                }
            }
        }
        item(key = "concepts") {
            Column(Modifier.fillMaxWidth().padding(top = DioSpace.gap), verticalArrangement = Arrangement.spacedBy(DioSpace.gap)) {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(DioSpace.gap)) {
                    DioEntryTile(DioIcons.Situations, c.orange, "Situations", "What is in progress across your areas.",
                        onClick = { nav.to(DioRoutes.SITUATIONS) }, modifier = Modifier.weight(1f).fillMaxHeight())
                    DioEntryTile(DioIcons.Threads, c.teal, "Threads", "Conversations and events, as Riyo kept them.",
                        onClick = { nav.to(DioRoutes.THREADS) }, modifier = Modifier.weight(1f).fillMaxHeight())
                }
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(DioSpace.gap)) {
                    DioEntryTile(DioIcons.Changes, c.green, "Changes", "Updates Riyo recorded to things already in progress.",
                        onClick = { nav.to(DioRoutes.CHANGES) }, modifier = Modifier.weight(1f).fillMaxHeight())
                    DioEntryTile(DioIcons.Archive, c.inkSoft, "Archive", "Settled situations and threads, within what Riyo keeps.",
                        onClick = { nav.to(DioRoutes.ARCHIVE) }, modifier = Modifier.weight(1f).fillMaxHeight())
                }
            }
        }

        // REVIEW FOOTER: the rev 2.6 Dio screen stays one tap away for side-by-side review.
        item(key = "classic") {
            Text("Prototype for review. Open the current Dio (signed rev 2.6)",
                style = DioType.caption, color = c.teal,
                modifier = Modifier.fillMaxWidth().padding(top = DioSpace.section).defaultMinSize(minHeight = DioSpace.touch)
                    .clickable(role = Role.Button, onClickLabel = "Open the current Dio") { nav.to(DioRoutes.CLASSIC) }
                    .padding(vertical = DioSpace.gap),
                textAlign = TextAlign.Center)
        }
        // R-H1: which Home the Home tab shows in this prototype (in memory, PrototypeHome). Said in words, one button.
        item(key = "home-toggle") { HomeToggle() }
    }
}

@Composable
private fun HomeToggle() {
    val c = DioTheme.colors
    var calm by remember { mutableStateOf(com.riyo.app.ui.dio.home.PrototypeHome.isCalm()) }
    val label = if (calm) "Home tab shows the prototype Home (Now only). Show the signed Home instead"
        else "Home tab shows the signed Home (rev 2.6). Show the prototype Home instead"
    Text(label, style = DioType.caption, color = c.teal, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = DioSpace.touch)
            .clickable(role = Role.Button, onClickLabel = if (calm) "Show the signed Home" else "Show the prototype Home") {
                calm = !calm
                com.riyo.app.ui.dio.home.PrototypeHome.setCalm(calm)
            }
            .padding(vertical = DioSpace.gap))
}

@Composable
private fun MovingRow(m: DioMoving, onOpen: () -> Unit) {
    val c = DioTheme.colors
    val tint = if (m.kind == DioMoving.Kind.LIVE) c.teal else c.orange
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = DioSpace.row).padding(vertical = 2.dp)
            .clickable(role = Role.Button, onClickLabel = "Open ${m.title}", onClick = onOpen)
            .padding(horizontal = DioSpace.hair, vertical = DioSpace.tight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RiyoIconTile(m.eventKind?.let(DioIcons::event) ?: DioIcons.Ledger, tint, size = 40.dp)
        Spacer(Modifier.width(DioSpace.gap))
        Column(Modifier.weight(1f)) {
            Text(m.title, style = DioType.rowTitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(m.detail, m.appName, m.areaLabel).joinToString(" · "), style = DioType.body, color = c.inkSoft,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
