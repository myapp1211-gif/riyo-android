package com.riyo.app.ui.dio.freeze

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.domain.engine.dio.world.DioSituation
import com.riyo.app.domain.engine.dio.world.DioStage
import java.time.ZoneId

/*
 * DIO FREEZE — situation components: SituationCard, SituationLifecycle, the three grammar sections, ArchiveItem.
 * Each takes the contract types only; titles and status lines are Riyo's own wording (never message text).
 */

/** The colours of a tone: accent (dots, lines), ink (text) and container (fills). */
data class DioToneColors(val accent: Color, val ink: Color, val container: Color)

fun DioFreezeColors.tone(t: DioTone): DioToneColors = when (t) {
    DioTone.NEEDS -> DioToneColors(needs, needsInk, needsContainer)
    DioTone.LIVE -> DioToneColors(energy, energyInk, energyContainer)
    DioTone.SETTLED -> DioToneColors(settled, inkSoft, glass)
    DioTone.NEUTRAL -> DioToneColors(unknown, unknownInk, unknownContainer)
}

/** Resolves an app's display name from its package (on-device, cached per composition). */
@Composable
fun rememberAppLabel(): (String) -> String {
    val ctx = LocalContext.current.applicationContext
    return remember(ctx) {
        val cache = HashMap<String, String>()
        val f: (String) -> String = { pkg -> cache.getOrPut(pkg) { runCatching { com.riyo.app.service.AppIdentityResolver.label(ctx, pkg) }.getOrDefault(pkg) } }
        f
    }
}

/**
 * The display text of `s.sources[i]`. Sources are app LABELS (DioWorldModel); when the model also gave packages
 * (sourcePackages) the label is used as is, else [appLabel] resolves it (older callers passed packages as sources).
 */
fun dioSourceLabel(s: DioSituation, i: Int, appLabel: (String) -> String): String {
    val l = s.sources[i]
    return if (s.sourcePackages.isNotEmpty()) l else appLabel(l)
}

/** Spoken description of a situation row. */
fun dioSituationDescription(s: DioSituation, appLabel: (String) -> String, now: Long, zone: ZoneId): String = buildString {
    append(s.title); append(". "); append(s.statusLine); append(". ")
    if (s.sources.isNotEmpty()) append("From ${s.sources.indices.joinToString(", ") { dioSourceLabel(s, it, appLabel) }}. ")
    append("Updated ${DioTime.point(s.updatedAt, now, zone)}.")
    DioCoverageText.areaLine(s.coverage)?.let { append(" "); append(it) }
}

/**
 * One situation in a list (mockup: thumbnail scene, title, coloured status line, time, chevron). The status line takes
 * its grammar's tone; meaning is also in words (never colour alone).
 */
@Composable
fun SituationCard(
    situation: DioSituation,
    appLabel: (String) -> String,
    now: Long,
    zone: ZoneId,
    onOpen: (DioSituation) -> Unit,
    modifier: Modifier = Modifier,
    /** Optional content under the row, inside the card (a hedged line, a lifecycle preview). Part of the same button. */
    footer: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val c = DioFreezeTheme.colors
    val tone = c.tone(DioGrammarStyle.tone(situation.grammar))
    Column(
        modifier.fillMaxWidth().defaultMinSize(minHeight = DioFreezeSpace.row).clip(DioFreezeShape.row)
            .background(c.glass).border(1.dp, c.hairline, DioFreezeShape.row)
            .clickable(role = Role.Button, onClickLabel = "Open ${situation.title}") { onOpen(situation) }
            .semantics(mergeDescendants = true) { contentDescription = dioSituationDescription(situation, appLabel, now, zone) }
            .padding(DioFreezeSpace.tight),
    ) {
    Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = DioFreezeSpace.row - DioFreezeSpace.tight * 2), verticalAlignment = Alignment.CenterVertically) {
        SituationScene(situation.type, Modifier.size(52.dp).clip(DioFreezeShape.thumb), compact = true)
        Spacer(Modifier.width(DioFreezeSpace.gap))
        Column(Modifier.weight(1f)) {
            Text(situation.title, style = DioFreezeType.rowTitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(tone.accent))
                Spacer(Modifier.width(6.dp))
                Text(situation.statusLine, style = DioFreezeType.body, color = tone.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (situation.sources.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                SourceBadge(dioSourceLabel(situation, 0, appLabel), packageName = situation.packageOf(0), more = situation.sources.size - 1)
            }
        }
        Spacer(Modifier.width(DioFreezeSpace.tight))
        Column(horizontalAlignment = Alignment.End) {
            Text(DioTime.ago(situation.updatedAt, now, zone), style = DioFreezeType.meta, color = c.inkFaint, maxLines = 1)
            Spacer(Modifier.height(DioFreezeSpace.tight))
            Chevron()
        }
    }
    if (footer != null) footer()
    }
}

/** Orientation of [SituationLifecycle]: a horizontal track, or a vertical path (narrow widths, large font). */
enum class DioLifecycleOrientation { HORIZONTAL, VERTICAL }

/**
 * The lifecycle path of any situation type (mockup: Ordered → Packed → Shipped → Out for delivery → Delivered).
 * DONE = filled node + solid line; CURRENT = energy ring + bold label; AHEAD = hollow node + dashed line.
 * Three shape cues, never colour alone. Draws nothing for a type without stages.
 */
@Composable
fun SituationLifecycle(
    stages: List<DioStage>, zone: ZoneId, modifier: Modifier = Modifier,
    orientation: DioLifecycleOrientation = DioLifecycleOrientation.HORIZONTAL,
) {
    if (stages.isEmpty()) return
    if (orientation == DioLifecycleOrientation.VERTICAL) { VerticalLifecycle(stages, zone, modifier); return }
    val c = DioFreezeTheme.colors
    val marks = SituationLifecycleRules.marks(stages)
    Column(modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = SituationLifecycleRules.description(stages) }) {
        Canvas(Modifier.fillMaxWidth().height(28.dp).clearAndSetSemantics { }) {
            val n = stages.size
            val step = if (n == 1) 0f else size.width * (1f - 1f / n) / (n - 1)
            val x0 = size.width / (2f * n)
            val cy = size.height / 2f
            for (i in 0 until n - 1) {
                val solid = marks[i + 1] != StageMark.AHEAD
                drawLine(if (solid) c.energy else c.hairlineStrong, Offset(x0 + step * i, cy), Offset(x0 + step * (i + 1), cy),
                    strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round,
                    pathEffect = if (solid) null else PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
            }
            for (i in 0 until n) {
                val p = Offset(x0 + step * i, cy)
                when (marks[i]) {
                    StageMark.DONE -> { drawCircle(c.energy, 7.dp.toPx(), p); drawCircle(c.canvas, 2.5.dp.toPx(), p) }
                    StageMark.CURRENT -> {
                        drawCircle(c.energy.copy(alpha = 0.25f), 12.dp.toPx(), p)
                        drawCircle(c.energy, 8.dp.toPx(), p)
                        drawCircle(c.canvas, 8.dp.toPx(), p, style = Stroke(2.dp.toPx()))
                    }
                    StageMark.AHEAD -> { drawCircle(c.canvas, 7.dp.toPx(), p); drawCircle(c.hairlineStrong, 7.dp.toPx(), p, style = Stroke(1.5.dp.toPx())) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
            stages.forEachIndexed { i, s ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    val cur = marks[i] == StageMark.CURRENT
                    Text(s.label, style = if (cur) DioFreezeType.meta.copy(fontWeight = DioFreezeType.rowTitle.fontWeight) else DioFreezeType.meta,
                        color = when (marks[i]) { StageMark.AHEAD -> c.inkFaint; StageMark.CURRENT -> c.energyInk; StageMark.DONE -> c.inkSoft },
                        textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (s.at != null && marks[i] != StageMark.AHEAD) Text(DioTime.date(s.at, zone), style = DioFreezeType.meta, color = c.inkFaint, textAlign = TextAlign.Center, maxLines = 1)
                }
            }
        }
    }
}

/** The vertical path: one row per stage (node, connector, label, date); same three shape cues as the track. */
@Composable
private fun VerticalLifecycle(stages: List<DioStage>, zone: ZoneId, modifier: Modifier) {
    val c = DioFreezeTheme.colors
    val marks = SituationLifecycleRules.marks(stages)
    Column(modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = SituationLifecycleRules.description(stages) }) {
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

/** A grammar section: header (count; Prototype marker on Needs me), up to [limit] cards, "View all" when more. */
@Composable
private fun GrammarSection(
    grammar: DioGrammar,
    situations: List<DioSituation>,
    appLabel: (String) -> String,
    now: Long, zone: ZoneId,
    onOpen: (DioSituation) -> Unit,
    modifier: Modifier,
    limit: Int,
    onViewAll: (() -> Unit)?,
    emptyLine: String?,
    footer: (@Composable ColumnScope.(DioSituation) -> Unit)? = null,
) {
    val items = DioGrammarStyle.sectionItems(grammar, situations)
    if (items.isEmpty() && emptyLine == null) return
    val c = DioFreezeTheme.colors
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(DioFreezeSpace.tight)) {
        DioFreezeSectionHeader(DioGrammarStyle.title(grammar), count = items.size, prototype = DioGrammarStyle.prototypeMarked(grammar),
            accent = c.tone(DioGrammarStyle.tone(grammar)).accent)
        if (items.isEmpty()) Text(emptyLine!!, style = DioFreezeType.body, color = c.inkSoft)
        items.take(limit).forEach { s -> SituationCard(s, appLabel, now, zone, onOpen, footer = footer?.let { f -> { f(s) } }) }
        if (items.size > limit && onViewAll != null) ViewAllButton("View all ${items.size}", onViewAll)
    }
}

/** Needs me (prototype; outside signed rev 2.6, see docs/prototype/conflicts/freeze-ui.md). Never contains UNKNOWN. */
@Composable
fun NeedsMeSection(situations: List<DioSituation>, appLabel: (String) -> String, now: Long, zone: ZoneId, onOpen: (DioSituation) -> Unit,
                   modifier: Modifier = Modifier, limit: Int = 3, onViewAll: (() -> Unit)? = null, emptyLine: String? = null,
                   footer: (@Composable ColumnScope.(DioSituation) -> Unit)? = null) =
    GrammarSection(DioGrammar.NEEDS_ME, situations, appLabel, now, zone, onOpen, modifier, limit, onViewAll, emptyLine, footer)

@Composable
fun HappeningSection(situations: List<DioSituation>, appLabel: (String) -> String, now: Long, zone: ZoneId, onOpen: (DioSituation) -> Unit,
                     modifier: Modifier = Modifier, limit: Int = 5, onViewAll: (() -> Unit)? = null, emptyLine: String? = null,
                     footer: (@Composable ColumnScope.(DioSituation) -> Unit)? = null) =
    GrammarSection(DioGrammar.HAPPENING, situations, appLabel, now, zone, onOpen, modifier, limit, onViewAll, emptyLine, footer)

@Composable
fun SettledSection(situations: List<DioSituation>, appLabel: (String) -> String, now: Long, zone: ZoneId, onOpen: (DioSituation) -> Unit,
                   modifier: Modifier = Modifier, limit: Int = 3, onViewAll: (() -> Unit)? = null, emptyLine: String? = null,
                   footer: (@Composable ColumnScope.(DioSituation) -> Unit)? = null) =
    GrammarSection(DioGrammar.SETTLED, situations, appLabel, now, zone, onOpen, modifier, limit, onViewAll, emptyLine, footer)

/** One settled situation in the Archive (mockup: icon scene, title, "Delivered · 16 Oct"). Quieter than a card. */
@Composable
fun ArchiveItem(situation: DioSituation, appLabel: (String) -> String, zone: ZoneId, onOpen: (DioSituation) -> Unit, modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    val line = "${situation.statusLine} · ${DioTime.date(situation.updatedAt, zone)}"
    Row(
        modifier.fillMaxWidth().defaultMinSize(minHeight = DioFreezeSpace.touch + 8.dp).clip(DioFreezeShape.row)
            .clickable(role = Role.Button, onClickLabel = "Open ${situation.title}") { onOpen(situation) }
            .semantics(mergeDescendants = true) {
                contentDescription = "${situation.title}. $line." + (if (situation.sources.isNotEmpty()) " From ${dioSourceLabel(situation, 0, appLabel)}." else "")
            }
            .padding(horizontal = DioFreezeSpace.hair, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SituationScene(situation.type, Modifier.size(36.dp).clip(DioFreezeShape.pill), compact = true)
        Spacer(Modifier.width(DioFreezeSpace.gap))
        Text(situation.title, style = DioFreezeType.rowTitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(DioFreezeSpace.tight))
        Text(line, style = DioFreezeType.meta, color = c.inkSoft, maxLines = 1, modifier = Modifier.widthIn(max = 160.dp), overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(DioFreezeSpace.tight))
        Chevron()
    }
}

/** A quiet glass button ("View all", "Review coverage"), ≥48dp. */
@Composable
internal fun ViewAllButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    Box(
        modifier.fillMaxWidth().defaultMinSize(minHeight = DioFreezeSpace.touch).clip(DioFreezeShape.pill)
            .background(c.glass).border(1.dp, c.hairline, DioFreezeShape.pill)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = DioFreezeType.chip, color = c.energyInk) }
}

/** A text action inside a card, ≥48dp tall. */
@Composable
internal fun CardAction(label: String, onClick: () -> Unit, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.defaultMinSize(minHeight = DioFreezeSpace.touch).clip(DioFreezeShape.pill)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
        Text(label, style = DioFreezeType.chip, color = color, maxLines = 1)
    }
}
