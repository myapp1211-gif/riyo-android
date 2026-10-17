package com.riyo.app.ui.dio.freeze

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.engine.dio.world.DioChange
import com.riyo.app.domain.engine.dio.world.DioChangeType
import com.riyo.app.domain.engine.dio.world.DioSituation
import com.riyo.app.ui.design.RiyoGlyphs
import java.time.ZoneId

/*
 * DIO FREEZE — cards: ChangeCard, WhileAwayCard, UnknownCard, CoverageBanner, SearchSurface.
 */

/** The sign of a change type: a distinct SHAPE per type (never colour alone). Decorative: callers speak the label. */
@Composable
fun ChangeSign(type: DioChangeType, modifier: Modifier = Modifier, diameter: androidx.compose.ui.unit.Dp = 32.dp) {
    val c = DioFreezeTheme.colors
    val tone = c.tone(DioChangeStyle.tone(type))
    Box(modifier.size(diameter).clip(DioFreezeShape.pill).background(tone.container), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(diameter * 0.44f).clearAndSetSemantics { }) {
            val w = size.width; val h = size.height
            val st = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            when (type) {
                DioChangeType.NEEDS_YOU -> drawCircle(tone.accent, w * 0.38f, center)                       // a filled dot
                DioChangeType.PROGRESSED -> drawPath(Path().apply { moveTo(w * 0.1f, h * 0.5f); lineTo(w * 0.9f, h * 0.5f); moveTo(w * 0.55f, h * 0.15f); lineTo(w * 0.9f, h * 0.5f); lineTo(w * 0.55f, h * 0.85f) }, tone.accent, style = st)
                DioChangeType.CHANGED -> drawPath(Path().apply { moveTo(w * 0.5f, h * 0.05f); lineTo(w * 0.95f, h * 0.5f); lineTo(w * 0.5f, h * 0.95f); lineTo(w * 0.05f, h * 0.5f); close() }, tone.accent, style = st)
                DioChangeType.SETTLED -> drawPath(Path().apply { moveTo(w * 0.1f, h * 0.55f); lineTo(w * 0.4f, h * 0.85f); lineTo(w * 0.9f, h * 0.2f) }, tone.accent, style = st)
            }
        }
    }
}

/** One change since the user last looked: a calm row with the state bar, title, what changed, the label and time. */
@Composable
fun ChangeCard(change: DioChange, now: Long, zone: ZoneId, onOpen: ((DioChange) -> Unit)?, modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    val label = DioChangeStyle.label(change.type)
    val tone = c.tone(DioChangeStyle.tone(change.type))
    DioCalmRow(
        title = change.title, line = change.line,
        barColor = when (DioChangeStyle.tone(change.type)) { DioTone.NEEDS -> c.stateNeeds; DioTone.LIVE -> c.stateWay; else -> c.stateSettled },
        spoken = "$label: ${change.title}. ${change.line}. ${DioTime.point(change.at, now, zone)}.",
        modifier = modifier, onClick = onOpen?.let { f -> { f(change) } }, clickLabel = "Open ${change.title}", lineMaxLines = 1,
        trailing = { Text(DioTime.ago(change.at, now, zone), style = DioFreezeType.meta, color = c.inkFaint, maxLines = 1) },
        extra = { Text(label, style = DioFreezeType.meta, color = tone.ink, maxLines = 1) },
    )
}

/**
 * "While you were away": what changed since the user last left Dio (DioWorld.changesSince / lastLooked). Draws nothing
 * when Riyo has no lastLooked or no change (no invented reassurance).
 */
@Composable
fun WhileAwayCard(
    changes: List<DioChange>,
    lastLooked: Long?,
    now: Long,
    zone: ZoneId,
    onOpen: ((DioChange) -> Unit)?,
    onSeeAll: (() -> Unit)?,
    modifier: Modifier = Modifier,
    limit: Int = 3,
    /** Compact: headline + summary + ONE "See what changed" action (opens [onSeeAll]); no change rows. */
    compact: Boolean = false,
    /** Compact only: Riyo's headline (e.g. "5 things changed while you were away."); defaults to the card title. */
    headline: String? = null,
) {
    if (lastLooked == null || changes.isEmpty()) return
    val c = DioFreezeTheme.colors
    val ordered = dioDistinctChanges(changes).sortedWith(compareByDescending<DioChange> { it.at }.thenBy { it.situationId })
    GlassSurface(modifier.fillMaxWidth(), strong = !compact) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (compact) headline ?: "While you were away" else "While you were away",
                style = if (compact) DioFreezeType.rowTitle else DioFreezeType.title, color = c.ink, modifier = Modifier.weight(1f))
            com.riyo.app.ui.dio.PrototypeMarker()
        }
        Text("Since ${DioTime.point(lastLooked, now, zone)}", style = DioFreezeType.meta, color = c.inkFaint)
        DioChangeStyle.summary(ordered.map { it.type })?.let {
            Spacer(Modifier.height(DioFreezeSpace.hair))
            Text(it, style = DioFreezeType.body, color = c.inkSoft, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        if (compact) {
            if (onSeeAll != null) { Spacer(Modifier.height(DioFreezeSpace.tight)); ViewAllButton("See what changed", onSeeAll) }
            return@GlassSurface
        }
        Spacer(Modifier.height(DioFreezeSpace.tight))
        ordered.take(limit).forEach { ChangeCard(it, now, zone, onOpen) }
        if (onSeeAll != null && ordered.size > limit) { Spacer(Modifier.height(DioFreezeSpace.tight)); ViewAllButton("See all ${ordered.size} changes", onSeeAll) }
    }
}

/**
 * Activity Riyo can't classify (DioGrammar.UNKNOWN). Neutral cyan/grey ([UNKNOWN_CARD_TONE]), never the Needs-me style,
 * never counted anywhere as needing the user. Actions are callbacks; each is shown only when given.
 */
@Composable
fun UnknownCard(
    situation: DioSituation,
    appLabel: (String) -> String,
    now: Long,
    zone: ZoneId,
    onOpenSource: (() -> Unit)?,
    onUseful: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    /** Opens the situation's detail page; the header row becomes one button when given. */
    onOpen: (() -> Unit)? = null,
) {
    val c = DioFreezeTheme.colors
    val tone = c.tone(UNKNOWN_CARD_TONE)
    val src = situation.sources.firstOrNull()?.let { dioSourceLabel(situation, 0, appLabel) }
    val evidence = "Based on ${situation.evidenceCount} notification${if (situation.evidenceCount == 1) "" else "s"}"
    GlassSurface(modifier.fillMaxWidth(), tint = tone.container) {
        Row(verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .then(if (onOpen != null) Modifier.defaultMinSize(minHeight = DioFreezeSpace.touch).clip(DioFreezeShape.row)
                    .clickable(role = Role.Button, onClickLabel = "Open details", onClick = onOpen) else Modifier)
                .semantics(mergeDescendants = true) {
                    contentDescription = "$UNKNOWN_TITLE. " + (src?.let { "From $it. " } ?: "") + "$evidence. ${DioTime.point(situation.updatedAt, now, zone)}."
                }) {
            Box(Modifier.size(36.dp).clip(DioFreezeShape.pill).border(1.dp, tone.accent, DioFreezeShape.pill), contentAlignment = Alignment.Center) {
                Text("?", style = DioFreezeType.title, color = tone.ink)
            }
            Spacer(Modifier.width(DioFreezeSpace.gap))
            Column(Modifier.weight(1f)) {
                Text(UNKNOWN_TITLE, style = DioFreezeType.rowTitle, color = c.ink)
                Text("$evidence · ${DioTime.ago(situation.updatedAt, now, zone)}", style = DioFreezeType.meta, color = tone.ink)
                if (src != null) { Spacer(Modifier.height(4.dp)); SourceBadge(src, packageName = situation.packageOf(0), more = situation.sources.size - 1) }
            }
            if (onOpen != null) { Spacer(Modifier.width(DioFreezeSpace.tight)); Chevron() }
        }
        if (onOpenSource != null || onUseful != null) {
            Spacer(Modifier.height(DioFreezeSpace.tight))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DioFreezeSpace.hair)) {
                if (onOpenSource != null) CardAction("Open source", onOpenSource, c.energyInk)
                Spacer(Modifier.weight(1f))
                if (onUseful != null) {
                    Text("Was this useful?", style = DioFreezeType.meta, color = c.inkSoft)
                    CardAction("Yes", { onUseful(true) }, tone.ink)
                    CardAction("No", { onUseful(false) }, tone.ink)
                }
            }
        }
    }
}

const val UNKNOWN_TITLE = "Riyo isn't sure what this means yet"

/** An observation interruption in the period: a fog mark (hatched), the exact window, and a way to review coverage. */
@Composable
fun CoverageBanner(gap: LongRange, now: Long, zone: ZoneId, onReview: (() -> Unit)?, modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    val text = DioCoverageText.banner(gap, now, zone)
    DioFogMark(
        title = DioCoverageText.TITLE,
        body = text.removePrefix(DioCoverageText.TITLE).trim(),
        modifier = modifier,
        action = if (onReview != null) ({ CardAction(DioCoverageText.ACTION, onReview, c.coverageInk, Modifier.padding(start = 22.dp)) }) else null,
    )
}

/** The search field alone (DAY DIAL language: a quiet outlined pill). Nothing typed is stored by this component. */
@Composable
fun SearchField(query: String, onQueryChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    Row(
        modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp).clip(DioFreezeShape.pill).background(c.glass)
            .border(1.dp, c.hairlineStrong, DioFreezeShape.pill).padding(horizontal = DioFreezeSpace.inset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(RiyoGlyphs.Search.vector, contentDescription = null, tint = c.inkSoft, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(DioFreezeSpace.gap))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text(DioSearchIntents.PLACEHOLDER, style = DioFreezeType.body, color = c.inkFaint, modifier = Modifier.clearAndSetSemantics { })
            BasicTextField(
                value = query, onValueChange = onQueryChange, singleLine = true,
                textStyle = DioFreezeType.body.copy(color = c.ink), cursorBrush = SolidColor(c.energy),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = DioSearchIntents.PLACEHOLDER },
            )
        }
    }
}

/**
 * Search: the field and deterministic intent rows (DioSearchIntents). Nothing is stored; no recent searches.
 */
@Composable
fun SearchSurface(
    query: String,
    onQueryChange: (String) -> Unit,
    intents: List<DioIntent>,
    onIntent: (DioIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(DioFreezeSpace.tight)) {
        SearchField(query, onQueryChange)
        Column { intents.forEach { i -> IntentRow(i) { onIntent(i) } } }
    }
}

@Composable
private fun IntentRow(intent: DioIntent, onClick: () -> Unit) {
    val c = DioFreezeTheme.colors
    val kind = when (intent.kind) {
        DioIntentKind.GRAMMAR -> "Section"; DioIntentKind.TYPE -> "Kind"; DioIntentKind.AREA -> "Area"
        DioIntentKind.APP -> "App"; DioIntentKind.SITUATION -> "Situation"
    }
    DioCalmRow(
        title = intent.label, line = null, barColor = null, spoken = "$kind: ${intent.label}, ${intent.count}",
        onClick = onClick, clickLabel = "Show ${intent.label}",
        trailing = { Text("$kind · ${intent.count}", style = DioFreezeType.meta, color = c.inkSoft, maxLines = 1) },
    )
}
