package com.riyo.app.ui.dio.freeze.screens.record

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.ui.Nav
import com.riyo.app.ui.dio.freeze.CardAction
import com.riyo.app.ui.dio.freeze.DioCalmRow
import com.riyo.app.ui.dio.freeze.DioFilter
import com.riyo.app.ui.dio.freeze.DioFogMark
import com.riyo.app.ui.dio.freeze.DioFreezeSectionHeader
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.dio.freeze.DioFreezeTheme
import com.riyo.app.ui.dio.freeze.DioFreezeType
import com.riyo.app.ui.dio.freeze.DioGrammarStyle
import com.riyo.app.ui.dio.freeze.DioIntent
import com.riyo.app.ui.dio.freeze.DioSmallCaps
import com.riyo.app.ui.dio.freeze.FilterChips
import com.riyo.app.ui.dio.freeze.GlassSurface
import com.riyo.app.ui.dio.freeze.SearchField
import com.riyo.app.ui.dio.freeze.SituationCard
import com.riyo.app.ui.dio.freeze.rememberAppLabel
import com.riyo.app.ui.dio.freeze.tone
import com.riyo.app.ui.dio.rememberDioCoverage

/*
 * dio/w/search — SEARCH (DAY DIAL language; TideSearch mockup). A quiet field; before anything is typed, four fixed
 * questions ("What needs me", "What's on its way", "What changed since I looked", "What Riyo couldn't see"), each a
 * filter or a link, never a model. Typing is deterministic word-prefix matching over situation titles, status lines and
 * source app labels only (never message text); semantic chips over DioSituationType groups. No AI, no ranking model, no
 * stored query, no recent searches. The "Or ask" rows narrow the list for this visit only.
 */
@Composable
fun DioRecordSearchScreen(nav: Nav) {
    val vm: DioRecordSearchViewModel = viewModel(factory = DioRecordSearchViewModel.Factory)
    val w by vm.world.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val chip by vm.chip.collectAsStateWithLifecycle()
    val focus by vm.focus.collectAsStateWithLifecycle()
    val fog by vm.fog.collectAsStateWithLifecycle()
    val coverage = rememberDioCoverage(paused = w.paused, now = w.now.takeIf { it > 0 } ?: System.currentTimeMillis())
    LaunchedEffect(coverage) { vm.visibility.value = coverage }
    DioSearchContent(w, query, chip, focus, fog,
        setQuery = { vm.query.value = it }, setChip = { vm.chip.value = it }, setFocus = { vm.focus.value = it }, setFog = { vm.fog.value = it },
        go = { nav.to(it) }, back = nav::back)
}

/** The Search page for a given state (the screen without its ViewModel and NavController: shown by tests). */
@Composable
internal fun DioSearchContent(
    w: DioRecordWorld, query: String, chip: DioSearchChip, focus: DioSearchFocus?, fog: Boolean,
    setQuery: (String) -> Unit, setChip: (DioSearchChip) -> Unit, setFocus: (DioSearchFocus?) -> Unit, setFog: (Boolean) -> Unit,
    go: (String) -> Unit, back: () -> Unit,
) {
    val appLabel = rememberAppLabel()
    val world = w.world
    val view = remember(world, query, chip, focus) { world?.let { DioRecordSearch.view(it, query, chip, focus, appLabel) } }

    RecordPage {
        // A Needs-me group header carries the Prototype marker; the page header must not repeat it.
        recordHeader(back, DioRecordWords.SEARCH_TITLE, DioRecordWords.SEARCH_SUBTITLE, marker = view?.groups?.none { it.first == DioGrammar.NEEDS_ME } ?: true)
        if (!w.loaded || view == null || world == null) { recordLoading(); return@RecordPage }

        item(key = "search") { SearchField(query, { setQuery(it); if (fog) setFog(false) }) }

        val asking = query.isBlank() && focus == null && !fog
        if (asking) {
            item(key = "ask-h") { DioSmallCaps(DioRecordSearch.OR_ASK) }
            DioAsk.entries.forEach { a ->
                item(key = "ask:${a.name}") {
                    val count = when (a) {
                        DioAsk.NEEDS -> world.situations.count { it.grammar == DioGrammar.NEEDS_ME }
                        DioAsk.WAY -> world.situations.count { it.grammar == DioGrammar.HAPPENING }
                        DioAsk.CHANGED -> if (w.lastLooked == null) null else com.riyo.app.ui.dio.freeze.dioDistinctChanges(world.changesSince).size
                        DioAsk.FOG -> w.gaps?.size
                    }
                    DioCalmRow(
                        title = a.label, line = null, barColor = null, spoken = a.label + (count?.let { ", $it" } ?: ""),
                        onClick = {
                            when (a) {
                                DioAsk.CHANGED -> go(DioRecordRoutes.CHANGES)
                                DioAsk.FOG -> setFog(true)
                                else -> setFocus(DioRecordSearch.askFocus(a))
                            }
                        },
                        clickLabel = "Show ${a.label}",
                        trailing = { if (count != null) Text("$count", style = DioFreezeType.meta, color = DioFreezeTheme.colors.inkSoft) },
                    )
                }
            }
        } else if (query.isNotBlank() && focus == null) {
            // Typing: the deterministic suggestions (areas, apps, kinds, situations), not the fixed asks.
            view.intents.forEach { i ->
                item(key = "intent:${i.target}") { IntentLine(i) { onIntent(i, setFocus, setQuery, go) } }
            }
        }
        if (!fog) item(key = "chips") {
            FilterChips(DioSearchChip.entries.map { c -> DioFilter(c.name, c.label, DioRecordSearch.chipCount(world, query, focus, c, appLabel)) }, chip.name,
                { setChip(DioSearchChip.valueOf(it)) })
        }
        focus?.let { f ->
            item(key = "focus") {
                val c = DioFreezeTheme.colors
                GlassSurface(Modifier.fillMaxWidth(), padding = DioFreezeSpace.tight) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${DioRecordWords.SHOWING}: ${f.label}", style = DioFreezeType.rowTitle, color = c.ink,
                            modifier = Modifier.weight(1f).padding(start = DioFreezeSpace.tight))
                        CardAction(DioRecordWords.CLEAR, { setFocus(null) }, c.energyInk)
                    }
                }
            }
        }
        if (fog) {
            item(key = "fog-head") {
                val c = DioFreezeTheme.colors
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(DioAsk.FOG.label, style = DioFreezeType.serifTitle, color = c.ink, modifier = Modifier.weight(1f))
                    CardAction(DioRecordWords.CLEAR, { setFog(false) }, c.energyInk)
                }
            }
            val line = DioRecordSearch.fogLine(w.gaps, w.state, w.retentionDays)
            if (line != null) item(key = "fog-line") { RecordEmpty(line) }
            else recordGaps(w.gaps.orEmpty(), w.now, w.zone, go)
        }
        recordObservingNotice(w.state, go)

        if (view.searching && view.count == 0) {
            item(key = "empty") { RecordEmpty(DioRecordSearch.emptyForChip(query, focus, chip, DioRecordSearch.chipCount(world, query, focus, DioSearchChip.ALL, appLabel))) }
        }
        view.groups.forEach { (g, list) ->
            item(key = "h:${g.name}") {
                DioFreezeSectionHeader(DioRecordSearch.groupTitle(g), count = list.size, prototype = DioGrammarStyle.prototypeMarked(g),
                    accent = DioFreezeTheme.colors.tone(DioGrammarStyle.tone(g)).accent,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            list.forEach { s ->
                item(key = "s:${g.name}:${s.id}") {
                    SituationCard(s, appLabel, w.now, w.zone, onOpen = { go(DioRecordRoutes.situation(it.id)) })
                }
            }
        }
        // Nothing typed and no ask chosen: the narrowing chips alone would show nothing, so the scope line is the footer.
        item(key = "scope") { RecordCaption(DioRecordWords.SEARCH_SCOPE, Modifier.padding(top = DioFreezeSpace.gap)) }
    }
}

private fun onIntent(i: DioIntent, setFocus: (DioSearchFocus?) -> Unit, setQuery: (String) -> Unit, go: (String) -> Unit) {
    when {
        DioRecordSearch.narrows(i) -> { setFocus(DioSearchFocus(i.label, i.target)); setQuery("") }
        i.target.startsWith("area:") -> go(DioRecordRoutes.area(i.target.removePrefix("area:")))
        i.target.startsWith("situation:") -> go(DioRecordRoutes.situation(i.target.removePrefix("situation:")))
        else -> Unit
    }
}

@Composable
private fun IntentLine(intent: DioIntent, onClick: () -> Unit) {
    val c = DioFreezeTheme.colors
    val kind = when (intent.kind) {
        com.riyo.app.ui.dio.freeze.DioIntentKind.GRAMMAR -> "Section"; com.riyo.app.ui.dio.freeze.DioIntentKind.TYPE -> "Kind"
        com.riyo.app.ui.dio.freeze.DioIntentKind.AREA -> "Area"; com.riyo.app.ui.dio.freeze.DioIntentKind.APP -> "App"
        com.riyo.app.ui.dio.freeze.DioIntentKind.SITUATION -> "Situation"
    }
    DioCalmRow(
        title = intent.label, line = null, barColor = null, spoken = "$kind: ${intent.label}, ${intent.count}",
        onClick = onClick, clickLabel = "Show ${intent.label}",
        trailing = { Text("$kind · ${intent.count}", style = DioFreezeType.meta, color = c.inkSoft, maxLines = 1) },
    )
}
