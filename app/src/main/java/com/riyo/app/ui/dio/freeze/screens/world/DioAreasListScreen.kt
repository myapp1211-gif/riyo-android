package com.riyo.app.ui.dio.freeze.screens.world

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.world.DioAreaSummary
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.domain.engine.dio.world.DioSituation
import com.riyo.app.domain.engine.dio.world.DioWorld
import com.riyo.app.ui.Nav
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.dio.PrototypeMarker
import com.riyo.app.ui.dio.freeze.DioCalmRow
import com.riyo.app.ui.dio.freeze.DioCoverageText
import com.riyo.app.ui.dio.freeze.DioFogMark
import com.riyo.app.ui.dio.freeze.DioFogSwatch
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.dio.freeze.DioFreezeTheme
import com.riyo.app.ui.dio.freeze.DioFreezeType
import com.riyo.app.ui.dio.freeze.DioHeroHeader
import com.riyo.app.ui.dio.freeze.DioIconButton
import com.riyo.app.ui.dio.freeze.DioStateDots
import com.riyo.app.ui.dio.freeze.DioStateLegend
import com.riyo.app.ui.dio.freeze.DioTime
import com.riyo.app.ui.dio.freeze.area
import java.time.ZoneId

/*
 * dio/w/areas — AREAS (DAY DIAL language; TideAreas mockup). Every area Riyo has (the ten default ones, plus the user's
 * own) as one calm row: the area's name, one line from its real open situations, and one dot per situation in the three
 * states (needs me = amber, happening = teal ring, settled = faint sand). Rows are ordered by what needs the user, never
 * by volume. A hatched fog mark on a row and a fog note at the foot say where Riyo couldn't see: a short row is not a
 * quiet one. Counts are the model's (DioAreaSummary); nothing is invented.
 *
 * WIRING (Master): the route string is [DioAreasRoutes.AREAS]; register it with `dioFreezeAreasListRoute(nav)` next to
 * dioFreezeWorldRoutes. This stream does not edit DioWorldRoutes.kt / DioNavGraph.kt / the home.
 */
object DioAreasRoutes {
    const val AREAS = "dio/w/areas"
}

/** Registers dio/w/areas. Called once from the nav graph by Master. */
fun NavGraphBuilder.dioFreezeAreasListRoute(nav: Nav) {
    composable(DioAreasRoutes.AREAS) { DioAreasListScreen(nav) }
}

object DioAreasText {
    const val TITLE = "Areas"
    const val SUBTITLE = "Your digital life, by the part of life it belongs to."
    const val LOADING = "Opening your areas…"
    const val EMPTY = "Riyo has no areas to show right now."
    const val NO_OPEN_SEEN = "Nothing open that Riyo could see."
    const val NO_OPEN_PARTLY = "Nothing open in the part Riyo could see."
    const val NEVER_QUIET = "A short row is not a quiet one."
    /** Spoken and drawn on a row Riyo did not fully observe. */
    const val ROW_FOG = "Partly unseen"

    /** What needs the user first, then what is happening, then what settled, then the latest change, then the name. */
    fun order(areas: List<DioAreaSummary>): List<DioAreaSummary> =
        areas.sortedWith(
            compareByDescending<DioAreaSummary> { it.needsMeCount }.thenByDescending { it.happening }
                .thenByDescending { it.settledRecentCount }.thenByDescending { it.lastChanged ?: Long.MIN_VALUE }
                .thenBy { it.label.lowercase() }.thenBy { it.areaId },
        )

    private val OPEN_ORDER = listOf(DioGrammar.NEEDS_ME, DioGrammar.HAPPENING, DioGrammar.UNKNOWN)

    private fun open(world: DioWorld, areaId: String): List<DioSituation> =
        OPEN_ORDER.flatMap { g ->
            world.situations.filter { it.areaId == areaId && it.grammar == g }
                .sortedWith(compareByDescending<DioSituation> { it.updatedAt }.thenBy { it.id })
        }

    /**
     * One line from the area's real open situations: the leading one's title and status, "+ n more" when there are more.
     * With nothing open: the settled count, or that nothing was open in what Riyo could see (never a bare "nothing"
     * for an area it did not fully observe).
     */
    fun rowLine(world: DioWorld, a: DioAreaSummary): String {
        val mine = open(world, a.areaId)
        val lead = mine.firstOrNull()
        if (lead != null) {
            val more = mine.size - 1
            return "${lead.title} · ${lead.statusLine}" + if (more > 0) " · +$more more" else ""
        }
        if (a.settledRecentCount > 0) return "${a.settledRecentCount} settled recently"
        return if (a.coverage == DioCoverage.COVERED) NO_OPEN_SEEN else NO_OPEN_PARTLY
    }

    fun rowSpoken(world: DioWorld, a: DioAreaSummary): String = buildString {
        append(a.label); append(". "); append(rowLine(world, a)); append(". ")
        append("${a.needsMeCount} needs me, ${a.happening} happening, ${a.settledRecentCount} settled.")
        DioCoverageText.areaLine(a.coverage)?.let { append(" "); append(it) }
    }

    /**
     * The fog note at the foot: the latest gap in the last 24 hours with its exact window, else (some area or Riyo itself
     * not fully observing) a plain statement. Null only when Riyo saw everything it is asked about.
     */
    fun fogNote(world: DioWorld, now: Long, zone: ZoneId, observing: Boolean): String? {
        val gap = DioWorldHomeText.treeGap(world, now)
        return when {
            gap != null ->
                "Riyo couldn't see notifications from ${DioTime.point(gap.first, now, zone)} to ${DioTime.point(gap.last, now, zone)}, so these rows may be missing something. $NEVER_QUIET"
            !observing -> "Riyo can't confirm it is seeing your notifications right now, so these rows may be missing something. $NEVER_QUIET"
            world.areas.any { it.coverage != DioCoverage.COVERED } ->
                "Riyo couldn't see all of every area, so the rows marked ${ROW_FOG.lowercase()} may be missing something. $NEVER_QUIET"
            else -> null
        }
    }
}

@Composable
fun DioAreasListScreen(nav: Nav) {
    val vm: DioAreaWorldViewModel = viewModel(factory = DioAreaWorldViewModel.Factory)
    val ui by vm.ui.collectAsStateWithLifecycle()
    val visibility = pushVisibility(vm, ui)
    DioAreasListContent(ui, observing = visibility == VisibilityState.OBSERVING, go = { nav.to(it) }, back = nav::back)
}

/** The Areas page for a given state (shown by tests without a ViewModel or NavController). */
@Composable
internal fun DioAreasListContent(ui: DioWorldUi, observing: Boolean, go: (String) -> Unit, back: () -> Unit, modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    WorldPage(modifier) {
        item(key = "top") {
            DioHeroHeader(DioAreasText.TITLE, DioAreasText.SUBTITLE, back, trailing = {
                PrototypeMarker(); Spacer(Modifier.width(DioFreezeSpace.tight))
                DioIconButton(RiyoGlyphs.Search, "Search your digital world", { go(DioWorldRoutes.SEARCH) })
            })
        }
        val world = ui.world
        if (!ui.loaded || world == null) {
            item(key = "loading") { Text(DioAreasText.LOADING, style = DioFreezeType.body, color = c.inkSoft, modifier = Modifier.padding(top = DioFreezeSpace.section)) }
            return@WorldPage
        }
        item(key = "ribbon") { com.riyo.app.ui.dio.freeze.DioDayRibbon(world.coverageGaps, ui.now, ui.zone, Modifier.padding(top = DioFreezeSpace.gap), observing, world.observingSince) }
        item(key = "legend") { DioStateLegend("Needs me", "Happening", "Settled", Modifier.padding(top = DioFreezeSpace.gap, bottom = DioFreezeSpace.tight)) }
        if (world.areas.isEmpty()) {
            item(key = "empty") { Text(DioAreasText.EMPTY, style = DioFreezeType.body, color = c.inkSoft) }
        }
        DioAreasText.order(world.areas).forEach { a ->
            item(key = "area-${a.areaId}") {
                DioCalmRow(
                    title = a.label, line = DioAreasText.rowLine(world, a),
                    lineColor = if (a.needsMeCount > 0) c.needsInk else c.inkSoft,
                    barColor = c.area(a.areaId),
                    spoken = DioAreasText.rowSpoken(world, a),
                    onClick = { go(DioWorldRoutes.area(a.areaId)) }, clickLabel = "Open ${a.label}",
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (a.coverage != DioCoverage.COVERED) { DioFogSwatch(); Spacer(Modifier.width(DioFreezeSpace.tight)) }
                            DioStateDots(a.needsMeCount, a.happening, a.settledRecentCount, max = 4)
                        }
                    },
                )
            }
        }
        DioAreasText.fogNote(world, ui.now, ui.zone, observing)?.let { note ->
            item(key = "fog") { DioFogMark("Riyo couldn't see everything", note, Modifier.padding(top = DioFreezeSpace.section)) }
        }
    }
}
