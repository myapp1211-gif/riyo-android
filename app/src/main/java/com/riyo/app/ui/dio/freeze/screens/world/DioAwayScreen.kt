package com.riyo.app.ui.dio.freeze.screens.world

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.dio.PrototypeMarker
import com.riyo.app.ui.dio.freeze.ChangeCard
import com.riyo.app.ui.dio.freeze.CoverageBanner
import com.riyo.app.ui.dio.freeze.DioFreezeSectionHeader
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.dio.freeze.DioFreezeTheme
import com.riyo.app.ui.dio.freeze.DioFreezeType
import com.riyo.app.ui.dio.freeze.DioTime
import com.riyo.app.ui.dio.freeze.DioFogMark
import com.riyo.app.ui.dio.freeze.DioHeroHeader
import com.riyo.app.ui.dio.freeze.DioStateLegend
import com.riyo.app.ui.dio.freeze.tone
import com.riyo.app.ui.dio.freeze.DioChangeStyle

/*
 * dio/w/away — WHILE YOU WERE AWAY (P0). A greeting, how many things changed since the user last left Dio, then the four
 * groups (Needs me · Progressed · Changed · Settled) of real DioWorld.changesSince only. "Everything else is quiet." is
 * said ONLY when Riyo observed the whole away period (no gap, observing now, within retention); otherwise the page says
 * what Riyo couldn't see. No lastLooked → an honest first-visit line, no changes. Never opens by itself.
 * This page does NOT mark lastLooked (only the home does).
 */
@Composable
fun DioAwayScreen(nav: Nav, sinceArg: String?) {
    val since = DioWorldRoutes.parseSince(sinceArg)
    val vm: DioAwayViewModel = viewModel(factory = DioAwayViewModel.factory(since))
    val ui by vm.ui.collectAsStateWithLifecycle()
    val visibility = PushVisibility(vm, ui)
    // Came from the home (it passes `since`): go back to it; otherwise open it.
    val enter: () -> Unit = if (since != null) ({ nav.back() }) else ({ nav.to(DioWorldRoutes.HOME) })
    DioAwayContent(ui, visibility, go = { nav.to(it) }, back = nav::back, enter = enter)
}

/** The away page for a given state (the screen without its ViewModel and NavController: shown by tests). */
@Composable
internal fun DioAwayContent(ui: DioWorldUi, visibility: VisibilityState, go: (String) -> Unit, back: () -> Unit, enter: () -> Unit) {
    val c = DioFreezeTheme.colors
    WorldPage {
        val world = ui.world
        if (!ui.loaded || world == null) {
            item(key = "top") { DioHeroHeader(DioAwayText.TITLE, null, back, trailing = { PrototypeMarker() }) }
            item(key = "loading") {
                Text(DioWorldHomeText.LOADING, style = DioFreezeType.body, color = c.inkSoft,
                    modifier = Modifier.padding(top = DioFreezeSpace.section).semantics { liveRegion = LiveRegionMode.Polite })
            }
            return@WorldPage
        }
        val lastLooked = world.lastLooked
        if (lastLooked == null) {
            item(key = "top") { DioHeroHeader(DioAwayText.greeting(ui.now, ui.zone), DioAwayText.FIRST_VISIT, back, trailing = { PrototypeMarker() }) }
            item(key = "first") { Text(DioAwayText.FIRST_VISIT_DETAIL, style = DioFreezeType.body, color = c.inkSoft, modifier = Modifier.padding(top = DioFreezeSpace.gap)) }
            if (visibility != VisibilityState.OBSERVING) item(key = "visibility") { VisibilityNotice(visibility, go, Modifier.padding(top = DioFreezeSpace.gap)) }
        } else {
            val coverage = DioAwayText.coverage(lastLooked, ui.now, world.coverageGaps, ui.visibility, ui.retentionDays)
            val n = world.changesSince.size
            item(key = "top") {
                DioHeroHeader(DioAwayText.headline(n, coverage), "Since you left Dio at ${DioTime.point(lastLooked, ui.now, ui.zone)}", back,
                    trailing = { PrototypeMarker() },
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            item(key = "legend") { DioStateLegend("Needs me", "Moved or changed", "Settled", Modifier.padding(top = DioFreezeSpace.gap)) }
            if (visibility != VisibilityState.OBSERVING) item(key = "visibility") { VisibilityNotice(visibility, go, Modifier.padding(top = DioFreezeSpace.gap)) }
            coverage.gaps.forEachIndexed { i, gap ->
                item(key = "gap-$i-${gap.first}") { CoverageBanner(gap, ui.now, ui.zone, onReview = { go(Routes.ACCESS) }, Modifier.padding(top = DioFreezeSpace.tight)) }
            }
            // The Visibility notice above already says Riyo isn't observing now; don't say it twice.
            DioAwayText.limits(if (visibility != VisibilityState.OBSERVING) coverage.copy(notObservingNow = false) else coverage, ui.retentionDays).forEachIndexed { i, line ->
                item(key = "limit-$i") { DioFogMark(line, null, Modifier.padding(top = DioFreezeSpace.tight)) }
            }
            DioAwayText.groups(world.changesSince).forEach { g ->
                item(key = "h-${g.type}") {
                    DioFreezeSectionHeader(g.title, count = g.changes.size, prototype = g.prototype, accent = c.tone(DioChangeStyle.tone(g.type)).accent)
                }
                g.changes.forEach { ch ->
                    item(key = "c-${g.type}-${ch.situationId}-${ch.at}") {
                        ChangeCard(ch, ui.now, ui.zone, onOpen = { go(DioWorldRoutes.situation(it.situationId)) })
                    }
                }
            }
            DioAwayText.quietLine(n, coverage)?.let { q ->
                item(key = "quiet") { Text(q, style = DioFreezeType.body, color = c.inkSoft, modifier = Modifier.padding(top = DioFreezeSpace.section)) }
            }
            // The honest closing line, said only when Riyo observed the whole away period (the same rule as the quiet line).
            if (coverage.full) item(key = "whole") { Text(DioAwayText.WHOLE_WINDOW, style = DioFreezeType.meta, color = c.inkFaint, modifier = Modifier.padding(top = DioFreezeSpace.tight)) }
        }
        item(key = "enter") { com.riyo.app.ui.dio.freeze.DioPrimaryButton(DioAwayText.ENTER, enter, Modifier.padding(top = DioFreezeSpace.section)) }
    }
}
