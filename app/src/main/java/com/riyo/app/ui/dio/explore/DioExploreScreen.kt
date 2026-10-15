package com.riyo.app.ui.dio.explore

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.riyo.app.domain.engine.NotificationSignal
import com.riyo.app.domain.engine.SignalCounts
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.explore.DioExploreRhythm
import com.riyo.app.domain.engine.dio.explore.DioRhythm
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.VirtualCategory
import com.riyo.app.ui.components.formatTime
import com.riyo.app.ui.design.RiyoIconTile
import com.riyo.app.ui.design.RiyoSegmented
import com.riyo.app.ui.dio.DioCoverageNotice
import com.riyo.app.ui.dio.DioEmptyState
import com.riyo.app.ui.dio.DioEntryRow
import com.riyo.app.ui.dio.DioEntryTile
import com.riyo.app.ui.dio.DioIcons
import com.riyo.app.ui.dio.DioMoving
import com.riyo.app.ui.dio.DioRoutes
import com.riyo.app.ui.dio.DioScaffold
import com.riyo.app.ui.dio.DioSectionHeader
import com.riyo.app.ui.dio.DioShape
import com.riyo.app.ui.dio.DioSpace
import com.riyo.app.ui.dio.DioSurface
import com.riyo.app.ui.dio.DioTheme
import com.riyo.app.ui.dio.DioType
import com.riyo.app.ui.dio.dioGlyph
import com.riyo.app.ui.dio.dioTint
import com.riyo.app.ui.dio.rememberDioCoverage
import com.riyo.app.ui.screens.StorageNotices
import com.riyo.app.ui.screens.dayAndTime
import java.time.ZoneId

/*
 * DIO PROTOTYPE — the dashboard inside DIO (dashboard stream, OWNER-DIO-PROTOTYPE-1015). Entered deliberately from the
 * landing ("Explore your digital world"), so richer information may live here; it stays calm and Riyo-like: soft
 * rounded surfaces, prose first, a few meaningful numbers, no charts, no tables, no scores, no "needs you" (V4:340).
 * Every number is real (DioExploreModel). Absence is said only as Riyo's record, and coverage is always in view.
 * Every new string is prototype copy (docs/prototype/conflicts/dashboard.md, M-b).
 */
fun NavGraphBuilder.dioExploreRoutes(nav: Nav) {
    composable(DioRoutes.EXPLORE) { DioExploreScreen(nav) }
}

private const val IN_PROGRESS_PREVIEW = 5

@Composable
fun DioExploreScreen(nav: Nav) {
    val vm: DioExploreViewModel = viewModel(factory = DioExploreViewModel.Factory)
    val e by vm.state.collectAsStateWithLifecycle()
    val period by vm.period.collectAsStateWithLifecycle()
    val coverage = rememberDioCoverage(paused = e.paused, now = e.now.takeIf { it > 0 } ?: System.currentTimeMillis())
    val observing = coverage == VisibilityState.OBSERVING
    var showAll by rememberSaveable { mutableStateOf(false) }
    val c = DioTheme.colors
    val zone = ZoneId.systemDefault()

    DioScaffold(title = "Your digital world", nav = nav, subtitle = "Explore what Riyo kept across your areas.") {
        item(key = "storage") { StorageNotices() }
        // Coverage first when Riyo can't fully see: every number below is read in that light.
        Visibility.headline(coverage)?.let { (title, body) ->
            item(key = "coverage-top") { CoverageNotice(nav, coverage, title, body) }
        }
        item(key = "period") {
            RiyoSegmented(SpioPeriod.entries.map { it.label }, period.ordinal, onSelect = { vm.period.value = SpioPeriod.entries[it] },
                modifier = Modifier.padding(top = DioSpace.tight))
        }
        if (!e.loaded) {
            item(key = "loading") {
                DioEmptyState("Opening your digital world…", null,
                    modifier = Modifier.padding(top = DioSpace.gap).semantics { liveRegion = LiveRegionMode.Polite })
            }
            return@DioScaffold
        }
        val sig = e.signal ?: SignalCounts(0, 0, 0, 0, emptyList())

        // 1. YOUR RHYTHM: the signal in one sentence, three numbers, and a soft strip of when Riyo kept them.
        item(key = "rhythm-h") { DioSectionHeader("Your rhythm", prototype = true) }
        item(key = "rhythm") {
            DioSurface {
                Text(DioExploreModel.signalLine(sig, e.period, observing), style = DioType.worldLine, color = c.ink,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                Row(Modifier.fillMaxWidth().padding(top = DioSpace.gap), horizontalArrangement = Arrangement.spacedBy(DioSpace.gap)) {
                    Figure(sig.received, "kept", Modifier.weight(1f))
                    Figure(sig.surfaced, "surfaced", Modifier.weight(1f))
                    Figure(sig.heldQuietly, "held quietly", Modifier.weight(1f))
                }
                e.rhythm?.let { r ->
                    RhythmStrip(r, zone, Modifier.padding(top = DioSpace.inset))
                    DioExploreRhythm.peakLine(r, zone, ::formatTime)?.let {
                        Text(it, style = DioType.body, color = c.inkSoft, modifier = Modifier.padding(top = DioSpace.tight))
                    }
                }
            }
        }
        item(key = "rhythm-more") {
            DioEntryRow(DioIcons.Changes, c.teal, "Your signal", "Day by day for 30 days, and where it came from.") { nav.to(Routes.SPIO_SIGNAL) }
        }

        // 2. IN PROGRESS across the world (uncapped here; the landing shows the first few).
        item(key = "progress-h") { DioSectionHeader("In progress", prototype = true) }
        if (e.inProgress.isEmpty()) {
            item(key = "progress-empty") {
                // Absence is said only while Riyo can see (Decision 9); otherwise it says why it can't.
                if (observing) DioEmptyState("No live updates in Riyo right now.", "Deliveries, rides, trips and dates Riyo understands appear here.")
                else DioEmptyState("Live updates appear here while Riyo can see your notifications.", null)
            }
        } else {
            DioExploreModel.inProgressLine(e)?.let { line ->
                item(key = "progress-line") {
                    Text(line, style = DioType.body, color = c.inkSoft, modifier = Modifier.padding(horizontal = DioSpace.hair))
                }
            }
            val shown = if (showAll) e.inProgress else e.inProgress.take(IN_PROGRESS_PREVIEW)
            shown.forEach { m -> item(key = "p-${m.key}") { ProgressRow(m) { nav.to(com.riyo.app.ui.dio.situations.dioSituationFor(m)) } } }
            if (e.inProgress.size > IN_PROGRESS_PREVIEW) {
                item(key = "progress-more") {
                    TextAction(if (showAll) "Show fewer" else "Show all ${e.inProgress.size}") { showAll = !showAll }
                }
            }
        }

        // 3. YOUR AREAS: each area's real record in the period, into its own page (areas stream).
        item(key = "areas-h") { DioSectionHeader("Your areas", prototype = true) }
        e.areas.chunked(2).forEachIndexed { i, pair ->
            item(key = "areas-$i") {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(bottom = DioSpace.gap), horizontalArrangement = Arrangement.spacedBy(DioSpace.gap)) {
                    pair.forEach { a ->
                        val body = listOfNotNull(DioExploreModel.areaLine(a, e.period), a.stats).joinToString("\n")
                        DioEntryTile(a.node.dioGlyph(), a.node.dioTint(), a.label, body,
                            onClick = { nav.to(DioRoutes.area(a.id)) }, modifier = Modifier.weight(1f).fillMaxHeight())
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        // 4. HELD QUIETLY: what Riyo kept out of the way, and the ways into it (existing screens, unchanged).
        item(key = "held-h") { DioSectionHeader("Held quietly", prototype = true) }
        item(key = "held") {
            DioSurface {
                Text(DioExploreModel.heldLine(sig, e.period), style = DioType.body, color = c.ink)
                DioExploreModel.notImportantLine(sig)?.let {
                    Text(it, style = DioType.body, color = c.inkSoft, modifier = Modifier.padding(top = DioSpace.hair))
                }
                Column(Modifier.padding(top = DioSpace.tight)) {
                    DioEntryRow(DioIcons.HeldQuietly, c.inkSoft, "Held quietly", "Notifications Riyo kept out of your attention.") { nav.space(VirtualCategory.FILTERED) }
                    DioEntryRow(DioIcons.History, c.inkSoft, "History", "Everything Riyo kept, including what you've handled.") { nav.to(Routes.HISTORY) }
                }
            }
        }

        // 5. LOOK CLOSER: the four concepts (built by the concepts stream; this screen only links).
        item(key = "concepts-h") { DioSectionHeader("Look closer", prototype = true) }
        item(key = "concepts") {
            Column(verticalArrangement = Arrangement.spacedBy(DioSpace.gap)) {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(DioSpace.gap)) {
                    DioEntryTile(DioIcons.Situations, c.orange, "Situations", DioExploreModel.situationsLine(e.inProgress.size),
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

        // 6. WHAT RIYO CAN SEE: the honest coverage state, gaps in the period, and how far back Riyo keeps.
        item(key = "seeing-h") { DioSectionHeader("What Riyo can see", prototype = true) }
        item(key = "seeing") {
            DioSurface {
                val headline = Visibility.headline(coverage)
                if (headline == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RiyoIconTile(DioIcons.Explore, c.teal, size = DioSpace.touch)
                        Spacer(Modifier.width(DioSpace.gap))
                        Text("Riyo can see your notifications right now.", style = DioType.rowTitle, color = c.ink)
                    }
                } else {
                    CoverageNotice(nav, coverage, headline.first, headline.second)
                }
                if (e.gaps.isEmpty()) {
                    Text(DioExploreModel.gapsNone(e.period), style = DioType.body, color = c.inkSoft, modifier = Modifier.padding(top = DioSpace.gap))
                } else {
                    e.gaps.take(3).forEach { p ->
                        Text(Visibility.noticeText(p, ::dayAndTime), style = DioType.body, color = c.inkSoft, modifier = Modifier.padding(top = DioSpace.gap))
                    }
                    Column(Modifier.padding(top = DioSpace.tight)) {
                        DioEntryRow(DioIcons.Coverage, c.coverage, "When Riyo couldn't see", "Every gap of 30 minutes or more, in the Notification centre.") { nav.to(Routes.CENTRE) }
                    }
                }
                Text(DioExploreModel.retentionLine(e.retentionDays), style = DioType.caption, color = c.inkSoft, modifier = Modifier.padding(top = DioSpace.gap))
            }
        }

        // 7. MORE IN DIO: the rest of rev 2.6's Explore destinations (Held quietly, Your signal, History are above).
        item(key = "more-h") { DioSectionHeader("More in Dio") }
        item(key = "more") {
            Column {
                DioEntryRow(DioIcons.WorthIt, c.green, "Worth it", "Per source: how many notifications came, and what you told Riyo about them.") { nav.to(Routes.WORTH) }
                DioEntryRow(DioIcons.Ledger, c.orange, "Life ledger", "Real-world events Riyo understood from your notifications.") { nav.to(Routes.LEDGER) }
            }
        }
        item(key = "end") { Spacer(Modifier.height(DioSpace.section)) }
    }
}

@Composable
private fun CoverageNotice(nav: Nav, coverage: VisibilityState, title: String, body: String) {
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

/** One meaningful number with its plain name ("12 kept"), read as one phrase. */
@Composable
private fun Figure(n: Int, label: String, modifier: Modifier = Modifier) {
    val c = DioTheme.colors
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(NotificationSignal.compact(n), style = DioType.worldLine, color = c.ink)
        Text(label, style = DioType.caption, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * A soft strip of cells, oldest first: an outlined cell where Riyo kept nothing (shape, not only tone), a deeper tone
 * where it kept more. Not a chart: no axis, no bars, no values drawn; TalkBack reads every real count.
 */
@Composable
private fun RhythmStrip(r: DioRhythm, zone: ZoneId, modifier: Modifier = Modifier) {
    val c = DioTheme.colors
    val description = DioExploreRhythm.describe(r, zone, ::formatTime)
    Column(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description }) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (r.hourly) DioSpace.hair / 2 else DioSpace.tight)) {
            r.cells.forEach { cell ->
                val level = r.level(cell)
                Box(
                    Modifier.weight(1f).height(DioSpace.section).clip(DioShape.pill)
                        .then(if (level == 0) Modifier.border(1.dp, c.hairline, DioShape.pill) else Modifier.background(c.teal.copy(alpha = 0.25f + 0.25f * level))),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = DioSpace.hair)) {
            if (r.hourly) {
                Text(formatTime(r.cells.first().start), style = DioType.caption, color = c.inkSoft, modifier = Modifier.weight(1f))
                Text("Now", style = DioType.caption, color = c.inkSoft, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            } else {
                r.cells.forEachIndexed { i, cell ->
                    Text(if (i == r.cells.lastIndex) "Today" else DioExploreRhythm.shortDay(cell.start, zone),
                        style = DioType.caption, color = c.inkSoft, textAlign = TextAlign.Center, maxLines = 1,
                        modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ProgressRow(m: DioMoving, onOpen: () -> Unit) {
    val c = DioTheme.colors
    val tint = if (m.kind == DioMoving.Kind.LIVE) c.teal else c.orange
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = DioSpace.row).clip(DioShape.row)
            .clickable(role = Role.Button, onClickLabel = "Open ${m.title}", onClick = onOpen)
            .padding(horizontal = DioSpace.hair, vertical = DioSpace.tight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RiyoIconTile(m.eventKind?.let(DioIcons::event) ?: DioIcons.Ledger, tint, size = DioSpace.touch)
        Spacer(Modifier.width(DioSpace.gap))
        Column(Modifier.weight(1f)) {
            Text(m.title, style = DioType.rowTitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(m.detail, m.appName, m.areaLabel).joinToString(" · "), style = DioType.body, color = c.inkSoft,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TextAction(label: String, onClick: () -> Unit) {
    val c = DioTheme.colors
    Text(label, style = DioType.rowTitle, color = c.teal, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = DioSpace.touch).clip(DioShape.row)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .padding(vertical = DioSpace.gap))
}
