package com.riyo.app.ui.dio.freeze.screens.world

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.domain.engine.dio.world.DioWorld
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.dio.DioIcons
import com.riyo.app.ui.dio.DioRoutes
import com.riyo.app.ui.dio.PrototypeMarker
import com.riyo.app.ui.dio.freeze.CoverageBanner
import com.riyo.app.ui.dio.freeze.DigitalWorld
import com.riyo.app.ui.dio.freeze.DioChangeStyle
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.dio.freeze.DioFreezeTheme
import com.riyo.app.ui.dio.freeze.DioFreezeType
import com.riyo.app.ui.dio.freeze.GlassSurface
import com.riyo.app.ui.dio.freeze.DioIconButton
import com.riyo.app.ui.dio.freeze.WhileAwayCard
import com.riyo.app.ui.screens.StorageNotices

/*
 * dio/w — THE DIGITAL WORLD HOME (mockup screen 1). "Dio · Your digital world, in flow." The tree is the hero: a leaf
 * per area, badge = needsMeCount only, glow = activityLevel, dim = nothing kept or open, breath only for HAPPENING
 * (all inside DigitalWorld). Below: ONE calm line from real activity, a compact "while you were away" entry when
 * something changed since lastLooked, and four small ways in (Changes, Archive, Search, Apps). Not a dashboard.
 *
 * lastLooked: leaving this screen (ON_STOP or dispose) marks the user as having left (DioLastLooked.markLeft). The away
 * page NEVER opens by itself: the entry is the way in (decision documented in docs/prototype/freeze/screens/world.md).
 */

/** The Digital World home, for the Dio tab (Master: point Routes.SPIO at this) and for the route dio/w. */
@Composable
fun DioWorldHome(nav: Nav) {
    val vm: DioWorldHomeViewModel = viewModel(factory = DioWorldHomeViewModel.Factory)
    val ui by vm.ui.collectAsStateWithLifecycle()
    val visibility = PushVisibility(vm, ui)

    // lastLooked: leaving marks the moment; the anchor keeps what this page showed (for the area and away pages).
    val owner = LocalLifecycleOwner.current
    val current by rememberUpdatedState(ui)
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> if (current.loaded) DioWorldAnchor.record(current.world?.lastLooked)
                Lifecycle.Event.ON_STOP -> vm.markLeft()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs); vm.markLeft() }
    }
    LaunchedEffect(ui.loaded, ui.world?.lastLooked) {
        if (ui.loaded && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) DioWorldAnchor.record(ui.world?.lastLooked)
    }

    WorldPage { homeBody(nav, ui, visibility) }
}

private fun androidx.compose.foundation.lazy.LazyListScope.homeBody(nav: Nav, ui: DioWorldUi, visibility: VisibilityState) {
    item(key = "header") { HomeHeader(nav) }
    item(key = "storage") { StorageNotices() }
    if (visibility != VisibilityState.OBSERVING) item(key = "visibility") { VisibilityNotice(visibility, nav, Modifier.padding(top = DioFreezeSpace.tight)) }
    val world = ui.world
    if (!ui.loaded || world == null) {
        item(key = "loading") {
            Text(DioWorldHomeText.LOADING, style = DioFreezeType.body, color = DioFreezeTheme.colors.inkSoft,
                modifier = Modifier.padding(top = DioFreezeSpace.section).semantics { liveRegion = LiveRegionMode.Polite })
        }
        return
    }
    DioWorldHomeText.treeGap(world, ui.now)?.let { gap ->
        item(key = "gap") { CoverageBanner(gap, ui.now, ui.zone, onReview = { nav.to(Routes.ACCESS) }, Modifier.padding(top = DioFreezeSpace.tight)) }
    }
    item(key = "tree") {
        Column(Modifier.fillMaxWidth().padding(top = DioFreezeSpace.gap)) {
            DigitalWorld(world.areas, onOpen = { a, _ -> nav.to(DioWorldRoutes.area(a.areaId)) },
                coverageIncomplete = DioWorldHomeText.coverageIncomplete(world, ui.now))
            Text(DioWorldHomeText.TOUCH, style = DioFreezeType.meta, color = DioFreezeTheme.colors.inkFaint, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = DioFreezeSpace.hair))
        }
    }
    item(key = "line") { HomeLineCard(world, visibility, nav) }
    DioWorldHomeText.awayEntry(world)?.let { headline ->
        item(key = "away") {
            WhileAwayCard(world.changesSince, world.lastLooked, ui.now, ui.zone, onOpen = null,
                onSeeAll = { nav.to(DioWorldRoutes.away(world.lastLooked)) }, modifier = Modifier.padding(top = DioFreezeSpace.gap),
                compact = true, headline = headline)
        }
    }
    item(key = "entries") { Entries(nav) }
    item(key = "classic") { ReviewFooter(nav) }
}

@Composable
private fun HomeHeader(nav: Nav) {
    val c = DioFreezeTheme.colors
    Column(Modifier.fillMaxWidth().padding(top = DioFreezeSpace.gap)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(DioWorldHomeText.TITLE, style = DioFreezeType.display, color = c.ink, modifier = Modifier.semantics { heading() })
                Text(DioWorldHomeText.TAGLINE, style = DioFreezeType.tagline, color = c.inkSoft)
            }
            DioIconButton(RiyoGlyphs.Search, "Search your digital world", { nav.to(DioWorldRoutes.SEARCH) })
            Spacer(Modifier.width(DioFreezeSpace.tight))
            DioIconButton(RiyoGlyphs.Settings, "Dio settings", { nav.to(DioWorldRoutes.SETTINGS) })
        }
        // The badges on the tree are "Needs me" counts (outside signed rev 2.6): the page carries the Prototype marker.
        PrototypeMarker(Modifier.padding(top = DioFreezeSpace.tight), label = "Prototype · DIO design freeze")
    }
}

/** The one calm Riyo line under the tree (mockup: "Personal is most active today."). Opens the leading area. */
@Composable
private fun HomeLineCard(world: DioWorld, visibility: VisibilityState, nav: Nav) {
    val c = DioFreezeTheme.colors
    val line = DioWorldHomeText.line(world, visibility)
    val top = world.areas.maxByOrNull { it.activityLevel }?.takeIf { it.activityLevel > 0f && world.areas.count { a -> a.activityLevel == it.activityLevel } == 1 }
    GlassSurface(
        Modifier.fillMaxWidth().padding(top = DioFreezeSpace.gap), strong = true,
        onClick = top?.let { a -> { nav.to(DioWorldRoutes.area(a.areaId)) } }, clickLabel = top?.let { "Open ${it.label}" },
    ) {
        Text(line.text, style = DioFreezeType.title, color = c.ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        line.detail?.let { Text(it, style = DioFreezeType.body, color = c.inkSoft) }
        if (top != null && top.coverage != DioCoverage.COVERED) com.riyo.app.ui.dio.freeze.DioCoverageText.areaLine(top.coverage)?.let {
            Text(it, style = DioFreezeType.meta, color = c.coverageInk)
        }
    }
}

/**
 * Review footer (prototype only): the signed rev 2.6 Dio, the previous prototype landing and the component gallery, so
 * the reviewer can compare. Quiet text links, each >= 48dp.
 */
@Composable
private fun ReviewFooter(nav: Nav) {
    val c = DioFreezeTheme.colors
    Column(Modifier.fillMaxWidth().padding(top = DioFreezeSpace.section), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Prototype for review", style = DioFreezeType.meta, color = c.inkFaint, textAlign = TextAlign.Center)
        listOf(
            Triple("Open the current Dio (signed rev 2.6)", "Open the current Dio", DioRoutes.CLASSIC),
            Triple("Open the previous prototype landing", "Open the previous prototype landing", DioRoutes.PREVIOUS_LANDING),
            Triple("Open the component gallery", "Open the component gallery", com.riyo.app.ui.dio.freeze.DioFreezeRoutes.GALLERY),
        ).forEach { (text, label, route) ->
            Text(text, style = DioFreezeType.meta, color = c.energyInk, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = DioFreezeSpace.touch)
                    .clickable(role = Role.Button, onClickLabel = label) { nav.to(route) }
                    .padding(vertical = DioFreezeSpace.gap))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Entries(nav: Nav) {
    FlowRow(
        Modifier.fillMaxWidth().padding(top = DioFreezeSpace.gap),
        horizontalArrangement = Arrangement.spacedBy(DioFreezeSpace.tight),
        verticalArrangement = Arrangement.spacedBy(DioFreezeSpace.tight),
    ) {
        EntryPill(DioIcons.Changes, "Changes", { nav.to(DioWorldRoutes.CHANGES) })
        EntryPill(DioIcons.Archive, "Archive", { nav.to(DioWorldRoutes.ARCHIVE) })
        EntryPill(RiyoGlyphs.Search, "Search", { nav.to(DioWorldRoutes.SEARCH) })
        EntryPill(RiyoGlyphs.Phone, "Apps", { nav.to(DioWorldRoutes.APPS) })
    }
}

