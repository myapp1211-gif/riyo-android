package com.riyo.app.ui.dio.dial.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.dio.dial.DialSpec
import com.riyo.app.service.ActiveNotificationCache
import com.riyo.app.ui.Nav
import com.riyo.app.ui.design.RiyoIcons
import com.riyo.app.ui.dio.PrototypeMarker
import com.riyo.app.ui.dio.dial.DayDial
import com.riyo.app.ui.dio.dial.home.DialText
import com.riyo.app.ui.dio.dioViewModelFactory
import com.riyo.app.ui.dio.freeze.DioFreezePage
import com.riyo.app.ui.dio.freeze.DioFreezeSectionHeader
import com.riyo.app.ui.dio.freeze.DioFreezeShape
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.dio.freeze.DioFreezeTheme
import com.riyo.app.ui.dio.freeze.DioFreezeType
import com.riyo.app.ui.dio.freeze.GlassDivider
import com.riyo.app.ui.dio.freeze.GlassSurface
import com.riyo.app.ui.dio.freeze.SituationLifecycleRules
import com.riyo.app.ui.dio.freeze.StageMark
import com.riyo.app.ui.dio.freeze.SourceBadge
import com.riyo.app.ui.dio.freeze.UnknownCard
import com.riyo.app.ui.dio.freeze.screens.detail.DetailAction
import com.riyo.app.ui.dio.freeze.screens.detail.RiyoTarget
import com.riyo.app.ui.dio.freeze.screens.detail.SituationDetailMapper
import com.riyo.app.ui.dio.freeze.screens.detail.SituationDetailScreenModel
import com.riyo.app.ui.dio.freeze.screens.detail.SituationDetailState
import com.riyo.app.ui.dio.rememberDioCoverage
import java.time.ZoneId

/*
 * DIO DAY DIAL, ONE SITUATION (PROTOTYPE ONLY). The situation's own story (the existing SituationDetailModel: stages, "how
 * Riyo knows", only the actions Riyo can perform) under a dial hero: the same DayDial with spec.copy(arcs = listOf(thisArc)),
 * so fog, now and the last-look wedge stay exactly as honest as on the home. No message text, no ETA, no guesses.
 */

@Composable
fun DialSituationScreen(id: String, nav: Nav) {
    val vm: DialSituationViewModel = viewModel(key = "dio-dial-situation:$id", factory = dioViewModelFactory { DialSituationViewModel(it, id) })
    val ui by vm.ui.collectAsStateWithLifecycle()
    val ready = ui.state as? SituationDetailState.Ready
    val visibility = rememberDioCoverage(paused = ready?.paused ?: false, now = ready?.now ?: System.currentTimeMillis())
    LaunchedEffect(visibility) { vm.visibility.value = visibility }

    val context = LocalContext.current
    var opened by remember(id) { mutableStateOf<String?>(null) }
    DialSituationContent(
        state = ui.state, spec = ui.spec, opened = opened, onBack = nav::back,
        onAction = { a ->
            when (a) {
                is DetailAction.OpenSource -> opened = when (ActiveNotificationCache.open(context, a.notificationKey, a.packageName)) {
                    ActiveNotificationCache.OpenResult.OPENED_ORIGINAL -> null
                    ActiveNotificationCache.OpenResult.OPENED_APP -> "Opened the app. The exact screen isn't available once a notification leaves the shade."
                    ActiveNotificationCache.OpenResult.UNAVAILABLE -> "That app can't be opened from here."
                }
                is DetailAction.OpenInRiyo -> when (val t = a.target) {
                    is RiyoTarget.Thread -> nav.thread(t.threadId)
                    is RiyoTarget.Item -> nav.notification(t.notificationId)
                }
                // The item detail's own semantics: Handled closes the view, Not important stays.
                is DetailAction.Handled -> { vm.handled(a.notificationId); nav.back() }
                is DetailAction.NotImportant -> vm.notImportant(a.notificationId)
            }
        },
    )
}

/** The whole screen with no ViewModel or Nav, so it can be composed from a state and a spec. */
@Composable
fun DialSituationContent(
    state: SituationDetailState,
    spec: DialSpec,
    opened: String?,
    onBack: () -> Unit,
    onAction: (DetailAction) -> Unit,
) {
    DioFreezePage {
        when (state) {
            SituationDetailState.Loading -> TopBar(onBack, Modifier.statusBarsPadding())
            is SituationDetailState.NotFound -> NotFound(onBack)
            is SituationDetailState.Ready -> Story(state.model, state.now, state.zone, spec, opened, onBack, onAction)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Story(
    m: SituationDetailScreenModel, now: Long, zone: ZoneId, spec: DialSpec, opened: String?,
    onBack: () -> Unit, onAction: (DetailAction) -> Unit,
) {
    val c = DioFreezeTheme.colors
    var useful by rememberSaveable(m.id) { mutableStateOf(false) }
    val gutter = Modifier.padding(horizontal = DioFreezeSpace.gutter)
    val arc = spec.arcs.firstOrNull { it.id == m.id }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = DioFreezeSpace.section)) {
        item(key = "top") { TopBar(onBack, Modifier.statusBarsPadding()) }
        item(key = "title") {
            Column(gutter.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = m.headerDescription; heading() }) {
                if (m.sources.isNotEmpty()) Text(m.sources.joinToString(" · ").uppercase(), style = DioFreezeType.overline, color = c.inkSoft)
                Text(m.title, color = c.ink, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    style = DioFreezeType.display.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, fontSize = 32.sp, lineHeight = 36.sp, letterSpacing = (-0.4).sp),
                    modifier = Modifier.padding(top = DioFreezeSpace.hair))
                Text(m.statusLine, style = DioFreezeType.tagline, color = c.inkSoft, modifier = Modifier.padding(top = DioFreezeSpace.hair))
            }
        }
        // The dial hero: only this situation, with the day's fog, now and last look untouched.
        if (arc != null) item(key = "dial") {
            DayDial(
                spec = spec.copy(arcs = listOf(arc)), selectedId = arc.id, onSelect = {},
                contentDescription = DialText.describeOne(arc, spec),
                modifier = gutter.fillMaxWidth().padding(top = DioFreezeSpace.gap),
            )
        }
        if (arc != null && spec.fog.isNotEmpty()) item(key = "fog") {
            Text(DialText.FOG_LEGEND + ". " + DialText.fogSentence(spec.fog), style = DioFreezeType.meta, color = c.coverageInk,
                modifier = gutter.padding(top = DioFreezeSpace.tight))
        }

        if (m.unknown) item(key = "unknown") {
            Column(gutter.padding(top = DioFreezeSpace.inset)) {
                UnknownCard(m.situation, { it }, now, zone,
                    onOpenSource = m.unknownOpenSource?.let { a -> { onAction(a) } },
                    onUseful = { useful = true })
                if (useful) Text(SituationDetailMapper.USEFUL_ACK, style = DioFreezeType.meta, color = c.inkSoft,
                    modifier = Modifier.padding(top = DioFreezeSpace.tight).semantics { liveRegion = LiveRegionMode.Polite })
            }
        }

        if (m.stages.isNotEmpty()) item(key = "stages") {
            Column(gutter) {
                DioFreezeSectionHeader("Its day so far")
                DialStages(m.stages, now, zone)
            }
        }

        m.interpretation?.let { line ->
            item(key = "interpretation") {
                GlassSurface(gutter.fillMaxWidth().padding(top = DioFreezeSpace.section), strong = true) {
                    Text(line, style = DioFreezeType.title, color = c.ink)
                }
            }
        }

        item(key = "how") {
            Column(gutter) {
                DioFreezeSectionHeader("How Riyo knows")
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
                        // Label above value: a long label ("Confidence") wraps on word boundaries at any font scale, never mid-word.
                        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "${f.label}: ${f.value}" }) {
                            Text(f.label, style = DioFreezeType.meta, color = c.inkFaint)
                            Text(f.value, style = DioFreezeType.body, color = if (warn) c.coverageInk else c.ink)
                        }
                    }
                }
            }
        }

        if (m.actions.isNotEmpty()) item(key = "actions") {
            Column(gutter.padding(top = DioFreezeSpace.section), verticalArrangement = Arrangement.spacedBy(DioFreezeSpace.tight)) {
                m.actions.forEach { a -> ActionButton(a.label, primary = a is DetailAction.OpenSource) { onAction(a) } }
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
private fun TopBar(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    Row(modifier.fillMaxWidth().padding(horizontal = DioFreezeSpace.gutter, vertical = DioFreezeSpace.tight), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(DioFreezeSpace.touch).clip(CircleShape).background(c.glassStrong).border(1.dp, c.hairline, CircleShape)
                .clickable(role = Role.Button, onClickLabel = "Go back") { onBack() }
                .semantics { contentDescription = "Back" },
            contentAlignment = Alignment.Center,
        ) { Icon(RiyoIcons.Back, null, tint = c.ink, modifier = Modifier.size(22.dp)) }
        Spacer(Modifier.weight(1f))
        PrototypeMarker(label = DialText.PROTOTYPE_LABEL)
    }
}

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

// ------------------------------------------------------------------------------------------------ its day so far

/** What a stage line says about when. Presentation only: the model's reached / current / at are unchanged. */
internal object DialStageText {
    const val INDIRECT = "Not seen directly"
    private val dayMonthClock = java.time.format.DateTimeFormatter.ofPattern("d MMM, h:mm a", java.util.Locale.ENGLISH)
    private val clock = java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.ENGLISH)

    /** "9:02 am" for a stage seen today, "16 Oct, 9:02 am" otherwise, [INDIRECT] for a reached or current stage with no time, null for one ahead. */
    fun whenText(stage: com.riyo.app.domain.engine.dio.world.DioStage, mark: StageMark, now: Long, zone: ZoneId): String? {
        if (mark == StageMark.AHEAD) return null
        val at = stage.at ?: return INDIRECT
        val seen = java.time.Instant.ofEpochMilli(at).atZone(zone)
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return if (seen.toLocalDate() == today) clock.format(seen).lowercase() else dayMonthClock.format(seen).replace("AM", "am").replace("PM", "pm")
    }

    fun description(stages: List<com.riyo.app.domain.engine.dio.world.DioStage>, now: Long, zone: ZoneId): String {
        val marks = SituationLifecycleRules.marks(stages)
        return stages.mapIndexed { i, s ->
            val state = when (marks[i]) { StageMark.CURRENT -> "now"; StageMark.DONE -> "reached"; StageMark.AHEAD -> "ahead" }
            val w = whenText(s, marks[i], now, zone)
            "${s.label}, $state" + (w?.let { ", $it" } ?: "") + "."
        }.joinToString(" ")
    }
}

/** The vertical path. A stage with a time is a solid node; reached or current without a time is a dashed ring and says so. */
@Composable
private fun DialStages(stages: List<com.riyo.app.domain.engine.dio.world.DioStage>, now: Long, zone: ZoneId) {
    val c = DioFreezeTheme.colors
    val marks = SituationLifecycleRules.marks(stages)
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = DialStageText.description(stages, now, zone) }) {
        stages.forEachIndexed { i, s ->
            val mark = marks[i]
            val direct = s.at != null
            Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).clearAndSetSemantics { }, verticalAlignment = Alignment.Top) {
                androidx.compose.foundation.Canvas(Modifier.width(24.dp).height(48.dp)) {
                    val cx = size.width / 2f; val cy = 11.dp.toPx()
                    if (i < stages.lastIndex) {
                        val solid = marks[i + 1] != StageMark.AHEAD
                        drawLine(if (solid) c.energy else c.hairlineStrong, androidx.compose.ui.geometry.Offset(cx, cy), androidx.compose.ui.geometry.Offset(cx, size.height + cy),
                            strokeWidth = 2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round,
                            pathEffect = if (solid) null else androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
                    }
                    val p = androidx.compose.ui.geometry.Offset(cx, cy)
                    val ring = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())))
                    when {
                        mark == StageMark.AHEAD -> { drawCircle(c.canvas, 7.dp.toPx(), p); drawCircle(c.hairlineStrong, 7.dp.toPx(), p, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx())) }
                        !direct -> { drawCircle(c.canvas, 7.dp.toPx(), p); drawCircle(if (mark == StageMark.CURRENT) c.energy else c.inkFaint, 7.dp.toPx(), p, style = ring) }
                        mark == StageMark.CURRENT -> { drawCircle(c.energy.copy(alpha = 0.25f), 11.dp.toPx(), p); drawCircle(c.energy, 7.dp.toPx(), p) }
                        else -> { drawCircle(c.energy, 7.dp.toPx(), p); drawCircle(c.canvas, 2.5.dp.toPx(), p) }
                    }
                }
                Spacer(Modifier.width(DioFreezeSpace.gap))
                Column(Modifier.weight(1f).padding(top = 2.dp)) {
                    Text(s.label, style = if (mark == StageMark.CURRENT) DioFreezeType.rowTitle else DioFreezeType.body,
                        color = when (mark) { StageMark.AHEAD -> c.inkFaint; StageMark.CURRENT -> c.energyInk; StageMark.DONE -> c.inkSoft })
                    DialStageText.whenText(s, mark, now, zone)?.let { Text(it, style = DioFreezeType.meta, color = c.inkFaint) }
                }
            }
        }
    }
}
