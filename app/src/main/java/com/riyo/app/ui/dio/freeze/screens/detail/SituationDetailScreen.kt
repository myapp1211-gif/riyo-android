package com.riyo.app.ui.dio.freeze.screens.detail

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.dio.world.DioChangeType
import com.riyo.app.domain.engine.dio.world.DioStage
import com.riyo.app.service.ActiveNotificationCache
import com.riyo.app.ui.Nav
import com.riyo.app.ui.design.RiyoIcons
import com.riyo.app.ui.dio.PrototypeMarker
import com.riyo.app.ui.dio.dioViewModelFactory
import com.riyo.app.ui.dio.freeze.DioChangeStyle
import com.riyo.app.ui.dio.freeze.DioFreezePage
import com.riyo.app.ui.dio.freeze.DioFreezeSectionHeader
import com.riyo.app.ui.dio.freeze.DioFreezeShape
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.dio.freeze.DioFreezeTheme
import com.riyo.app.ui.dio.freeze.DioFreezeType
import com.riyo.app.ui.dio.freeze.DioTime
import com.riyo.app.ui.dio.freeze.GlassDivider
import com.riyo.app.ui.dio.freeze.GlassSurface
import com.riyo.app.ui.dio.freeze.SituationLifecycle
import com.riyo.app.ui.dio.freeze.SituationLifecycleRules
import com.riyo.app.ui.dio.freeze.SituationScene
import com.riyo.app.ui.dio.freeze.SourceBadge
import com.riyo.app.ui.dio.freeze.StageMark
import com.riyo.app.ui.dio.freeze.UnknownCard
import com.riyo.app.ui.dio.freeze.area
import com.riyo.app.ui.dio.freeze.tone
import com.riyo.app.ui.dio.rememberDioCoverage
import java.time.ZoneId

/*
 * DIO FREEZE — SITUATION DETAIL (`dio/w/situation/{id}`, PROTOTYPE). One story screen for every situation type
 * (mockups 3 and 4 show a delivery and a trip; the same code draws a ride, a bill or a conversation): the type's scene in
 * the area's colour, the grammar pill, title and status, "Next: {stage}" only when real, the lifecycle, ONE
 * interpretation line, the latest change, Details (source, started, updated, evidence, coverage, confidence in words) and
 * only the actions Riyo can perform. Never message text, ETAs, distances, typing or "awaiting your reply".
 */

@Composable
fun SituationDetailScreen(id: String, nav: Nav) {
    val vm: SituationDetailViewModel = viewModel(key = "dio-w-situation:$id", factory = dioViewModelFactory { SituationDetailViewModel(it, id) })
    val state by vm.state.collectAsStateWithLifecycle()
    val ready = state as? SituationDetailState.Ready
    // Visibility is Compose-side state (notification access, listener connection): handed to the ViewModel's model.
    val visibility = rememberDioCoverage(paused = ready?.paused ?: false, now = ready?.now ?: System.currentTimeMillis())
    LaunchedEffect(visibility) { vm.visibility.value = visibility }

    DioFreezePage {
        when (val s = state) {
            SituationDetailState.Loading -> TopBar(onBack = nav::back, Modifier.statusBarsPadding())
            is SituationDetailState.NotFound -> NotFound(onBack = nav::back)
            is SituationDetailState.Ready -> Story(s.model, s.now, s.zone, nav, vm)
        }
    }
}

// ------------------------------------------------------------------------------------------------ the story

@Composable
private fun Story(m: SituationDetailScreenModel, now: Long, zone: ZoneId, nav: Nav, vm: SituationDetailViewModel) {
    val c = DioFreezeTheme.colors
    val context = LocalContext.current
    var opened by remember(m.id) { mutableStateOf<String?>(null) }
    var useful by rememberSaveable(m.id) { mutableStateOf(false) }
    val openSource: (DetailAction.OpenSource) -> Unit = { a ->
        opened = when (ActiveNotificationCache.open(context, a.notificationKey, a.packageName)) {
            ActiveNotificationCache.OpenResult.OPENED_ORIGINAL -> null
            ActiveNotificationCache.OpenResult.OPENED_APP -> "Opened the app. The exact screen isn't available once a notification leaves the shade."
            ActiveNotificationCache.OpenResult.UNAVAILABLE -> "That app can't be opened from here."
        }
    }
    val gutter = Modifier.padding(horizontal = DioFreezeSpace.gutter)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = DioFreezeSpace.section)) {
        item(key = "header") { Header(m, onBack = nav::back) }

        if (m.unknown) item(key = "unknown") {
            Column(gutter.padding(top = DioFreezeSpace.inset)) {
                UnknownCard(m.situation, { it }, now, zone,
                    onOpenSource = m.unknownOpenSource?.let { a -> { openSource(a) } },
                    onUseful = { useful = true })     // a callback only: nothing is stored
                if (useful) Text(SituationDetailMapper.USEFUL_ACK, style = DioFreezeType.meta, color = c.inkSoft,
                    modifier = Modifier.padding(top = DioFreezeSpace.tight).semantics { liveRegion = LiveRegionMode.Polite })
            }
        }

        if (m.stages.isNotEmpty()) item(key = "lifecycle") {
            Box(gutter.padding(top = DioFreezeSpace.section)) { AdaptiveLifecycle(m.stages, zone) }
        }

        m.interpretation?.let { line ->
            item(key = "interpretation") {
                GlassSurface(gutter.fillMaxWidth().padding(top = DioFreezeSpace.section), strong = true) {
                    Text(line, style = DioFreezeType.title, color = c.ink)
                }
            }
        }

        m.callout?.let { co -> item(key = "callout") { Callout(co, now, zone, gutter.padding(top = DioFreezeSpace.gap)) } }

        item(key = "details") { Details(m, gutter) }

        if (m.actions.isNotEmpty()) item(key = "actions") {
            Column(gutter.padding(top = DioFreezeSpace.section), verticalArrangement = Arrangement.spacedBy(DioFreezeSpace.tight)) {
                m.actions.forEach { a ->
                    ActionButton(a.label, primary = a is DetailAction.OpenSource) {
                        when (a) {
                            is DetailAction.OpenSource -> openSource(a)
                            is DetailAction.OpenInRiyo -> when (val t = a.target) {
                                is RiyoTarget.Thread -> nav.thread(t.threadId)
                                is RiyoTarget.Item -> nav.notification(t.notificationId)
                            }
                            // The item detail's own semantics: Handled closes the view, Not important stays.
                            is DetailAction.Handled -> { vm.handled(a.notificationId); nav.back() }
                            is DetailAction.NotImportant -> vm.notImportant(a.notificationId)
                        }
                    }
                }
            }
        }
        opened?.let { msg ->
            item(key = "opened") {
                Text(msg, style = DioFreezeType.meta, color = c.inkSoft,
                    modifier = gutter.padding(top = DioFreezeSpace.tight).semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
        item(key = "foot") { Spacer(Modifier.navigationBarsPadding()) }
    }
}

@Composable
private fun Header(m: SituationDetailScreenModel, onBack: () -> Unit) {
    val c = DioFreezeTheme.colors
    val areaHue = c.area(m.areaId)
    Box(Modifier.fillMaxWidth().heightIn(min = 320.dp)) {
        SituationScene(m.type, Modifier.matchParentSize())
        // The area's colour washes the sky (identity, not meaning: the pill says the state in words).
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to areaHue.copy(alpha = if (c.isDark) 0.30f else 0.22f), 0.6f to Color.Transparent)))
        TopBar(onBack, Modifier.statusBarsPadding())
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth()
                // A scrim under the text so it keeps contrast at any font size, over any scene.
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.35f to c.canvas.copy(alpha = 0.78f), 1f to c.canvas))
                .padding(start = DioFreezeSpace.gutter, end = DioFreezeSpace.gutter, top = DioFreezeSpace.section, bottom = DioFreezeSpace.inset)
                .semantics(mergeDescendants = true) { contentDescription = m.headerDescription; heading() },
        ) {
            StatusPill(m)
            Spacer(Modifier.height(DioFreezeSpace.gap))
            Text(m.title, style = DioFreezeType.headline, color = c.ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(DioFreezeSpace.hair))
            Text(m.statusLine, style = DioFreezeType.tagline, color = c.inkSoft)
            m.next?.let {
                Spacer(Modifier.height(DioFreezeSpace.hair))
                Text(it, style = DioFreezeType.chip, color = c.energyInk)
            }
        }
    }
}

@Composable
private fun TopBar(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    Row(modifier.fillMaxWidth().padding(horizontal = DioFreezeSpace.inset, vertical = DioFreezeSpace.tight), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(DioFreezeSpace.touch).clip(CircleShape).background(c.glassStrong).border(1.dp, c.hairline, CircleShape)
                .clickable(role = Role.Button, onClickLabel = "Go back") { onBack() }
                .semantics { contentDescription = "Back" },
            contentAlignment = Alignment.Center,
        ) { Icon(RiyoIcons.Back, null, tint = c.ink, modifier = Modifier.size(22.dp)) }
        Spacer(Modifier.weight(1f))
        PrototypeMarker()
    }
}

@Composable
private fun StatusPill(m: SituationDetailScreenModel) {
    val c = DioFreezeTheme.colors
    val tone = c.tone(m.pillTone)
    Row(
        Modifier.clip(DioFreezeShape.pill).background(c.glassStrong).background(tone.container)
            .border(1.dp, if (m.unknown) tone.accent.copy(alpha = 0.6f) else c.hairline, DioFreezeShape.pill)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(tone.accent))
        Spacer(Modifier.width(6.dp))
        Text(m.pill, style = DioFreezeType.chip, color = tone.ink, maxLines = 1)
    }
}

// ------------------------------------------------------------------------------------------------ lifecycle

/**
 * The SituationLifecycle component (horizontal track) when each stage has room; a vertical path on narrow widths or
 * large font (a private wrapper: the component has no vertical orientation, REQUEST in docs).
 */
@Composable
private fun AdaptiveLifecycle(stages: List<DioStage>, zone: ZoneId) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val fontScale = LocalDensity.current.fontScale
        val vertical = SituationDetailLayout.verticalLifecycle(maxWidth.value, stages.size, fontScale)
        if (vertical) VerticalLifecycle(stages, zone) else SituationLifecycle(stages, zone)
    }
}

@Composable
private fun VerticalLifecycle(stages: List<DioStage>, zone: ZoneId) {
    val c = DioFreezeTheme.colors
    val marks = SituationLifecycleRules.marks(stages)
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = SituationLifecycleRules.description(stages) }) {
        stages.forEachIndexed { i, s ->
            Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 44.dp).clearAndSetSemantics { }, verticalAlignment = Alignment.Top) {
                Canvas(Modifier.width(24.dp).height(44.dp)) {
                    val cx = size.width / 2f; val cy = 11.dp.toPx()
                    if (i < stages.lastIndex) {
                        val solid = marks[i + 1] != StageMark.AHEAD
                        drawLine(if (solid) c.energy else c.hairlineStrong, Offset(cx, cy), Offset(cx, size.height + cy),
                            strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round,
                            pathEffect = if (solid) null else PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
                    }
                    val p = Offset(cx, cy)
                    when (marks[i]) {
                        StageMark.DONE -> { drawCircle(c.energy, 7.dp.toPx(), p); drawCircle(c.canvas, 2.5.dp.toPx(), p) }
                        StageMark.CURRENT -> { drawCircle(c.energy.copy(alpha = 0.25f), 11.dp.toPx(), p); drawCircle(c.energy, 7.dp.toPx(), p) }
                        StageMark.AHEAD -> { drawCircle(c.canvas, 7.dp.toPx(), p); drawCircle(c.hairlineStrong, 7.dp.toPx(), p, style = Stroke(1.5.dp.toPx())) }
                    }
                }
                Spacer(Modifier.width(DioFreezeSpace.gap))
                Column(Modifier.weight(1f).padding(top = 2.dp)) {
                    val cur = marks[i] == StageMark.CURRENT
                    Text(s.label, style = if (cur) DioFreezeType.rowTitle else DioFreezeType.body,
                        color = when (marks[i]) { StageMark.AHEAD -> c.inkFaint; StageMark.CURRENT -> c.energyInk; StageMark.DONE -> c.inkSoft })
                    if (s.at != null && marks[i] != StageMark.AHEAD) Text(DioTime.date(s.at, zone), style = DioFreezeType.meta, color = c.inkFaint)
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ change callout

@Composable
private fun Callout(co: DetailCallout, now: Long, zone: ZoneId, modifier: Modifier) {
    val c = DioFreezeTheme.colors
    val tone = c.tone(DioChangeStyle.tone(co.type))
    val whenText = co.at?.let { DioTime.ago(it, now, zone) }
    GlassSurface(modifier.fillMaxWidth(), tint = tone.container) {
        Row(verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.semantics(mergeDescendants = true) {
                contentDescription = "${co.label}: ${co.line}." + (co.at?.let { " ${DioTime.point(it, now, zone)}." } ?: "")
            }) {
            ChangeShape(co.type, tone.accent)
            Spacer(Modifier.width(DioFreezeSpace.gap))
            Column(Modifier.weight(1f)) {
                Text(co.label.uppercase(), style = DioFreezeType.overline, color = tone.ink)
                Text(co.line, style = DioFreezeType.rowTitle, color = c.ink)
            }
            whenText?.let { Text(it, style = DioFreezeType.meta, color = c.inkFaint) }
        }
    }
}

/** The change's shape (ChangeCard's vocabulary: arrow, diamond, check). Private: ChangeSign is private (REQUEST). */
@Composable
private fun ChangeShape(type: DioChangeType, color: Color) {
    Canvas(Modifier.size(20.dp).clearAndSetSemantics { }) {
        val w = size.width; val h = size.height
        val st = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (type) {
            DioChangeType.NEEDS_YOU -> drawCircle(color, w * 0.38f, center)
            DioChangeType.PROGRESSED -> drawPath(Path().apply { moveTo(w * 0.1f, h * 0.5f); lineTo(w * 0.9f, h * 0.5f); moveTo(w * 0.55f, h * 0.15f); lineTo(w * 0.9f, h * 0.5f); lineTo(w * 0.55f, h * 0.85f) }, color, style = st)
            DioChangeType.CHANGED -> drawPath(Path().apply { moveTo(w * 0.5f, h * 0.05f); lineTo(w * 0.95f, h * 0.5f); lineTo(w * 0.5f, h * 0.95f); lineTo(w * 0.05f, h * 0.5f); close() }, color, style = st)
            DioChangeType.SETTLED -> drawPath(Path().apply { moveTo(w * 0.1f, h * 0.55f); lineTo(w * 0.4f, h * 0.85f); lineTo(w * 0.9f, h * 0.2f) }, color, style = st)
        }
    }
}

// ------------------------------------------------------------------------------------------------ details

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Details(m: SituationDetailScreenModel, modifier: Modifier) {
    val c = DioFreezeTheme.colors
    Column(modifier) {
        DioFreezeSectionHeader("Details")
        GlassSurface(Modifier.fillMaxWidth()) {
            Column(Modifier.semantics(mergeDescendants = true) {
                contentDescription = "${SituationDetailMapper.SOURCE}: " + m.sources.joinToString(", ").ifEmpty { "not known" }
            }) {
                Text(SituationDetailMapper.SOURCE, style = DioFreezeType.meta, color = c.inkFaint)
                Spacer(Modifier.height(DioFreezeSpace.hair))
                if (m.sources.isEmpty()) Text("Not known", style = DioFreezeType.body, color = c.inkSoft)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(DioFreezeSpace.tight), verticalArrangement = Arrangement.spacedBy(DioFreezeSpace.hair)) {
                    m.sources.forEach { SourceBadge(it, packageName = m.sourcePackages[it]) }
                }
            }
            m.facts.forEach { f ->
                Spacer(Modifier.height(DioFreezeSpace.tight)); GlassDivider(); Spacer(Modifier.height(DioFreezeSpace.tight))
                val warn = f.label == SituationDetailMapper.COVERAGE && m.coverage != com.riyo.app.domain.engine.dio.world.DioCoverage.COVERED
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "${f.label}: ${f.value}" }, verticalAlignment = Alignment.Top) {
                    Text(f.label, style = DioFreezeType.meta, color = c.inkFaint, modifier = Modifier.width(96.dp).padding(top = 2.dp))
                    Text(f.value, style = DioFreezeType.body, color = if (warn) c.coverageInk else c.ink, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ actions + states

@Composable
private fun ActionButton(label: String, primary: Boolean, onClick: () -> Unit) {
    val c = DioFreezeTheme.colors
    Box(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = DioFreezeSpace.touch).clip(DioFreezeShape.pill)
            .background(if (primary) c.energyContainer else c.glass)
            .border(1.dp, if (primary) c.energy.copy(alpha = 0.6f) else c.hairline, DioFreezeShape.pill)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = DioFreezeSpace.inset, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = DioFreezeType.chip, color = if (primary) c.energyInk else c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

@Composable
private fun NotFound(onBack: () -> Unit) {
    val c = DioFreezeTheme.colors
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        TopBar(onBack)
        GlassSurface(Modifier.padding(horizontal = DioFreezeSpace.gutter, vertical = DioFreezeSpace.section).fillMaxWidth(), strong = true) {
            Text(SituationDetailMapper.NOT_FOUND_TITLE, style = DioFreezeType.title, color = c.ink, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(DioFreezeSpace.tight))
            Text(SituationDetailMapper.NOT_FOUND_BODY, style = DioFreezeType.body, color = c.inkSoft)
            Spacer(Modifier.height(DioFreezeSpace.inset))
            ActionButton("Back", primary = true, onClick = onBack)
        }
    }
}
