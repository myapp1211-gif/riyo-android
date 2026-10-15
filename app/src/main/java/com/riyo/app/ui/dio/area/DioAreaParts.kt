package com.riyo.app.ui.dio.area

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.CustomSpace
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.components.dayLabel
import com.riyo.app.ui.components.formatTime
import com.riyo.app.ui.components.glyph
import com.riyo.app.ui.components.spaceAccent
import com.riyo.app.ui.components.spaceGlyph
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIconTile
import com.riyo.app.ui.design.RiyoSegmented
import com.riyo.app.ui.dio.DioCoverageNotice
import com.riyo.app.ui.dio.DioIcons
import com.riyo.app.ui.dio.DioMoving
import com.riyo.app.ui.dio.DioShape
import com.riyo.app.ui.dio.DioSpace
import com.riyo.app.ui.dio.DioTheme
import com.riyo.app.ui.dio.DioType
import com.riyo.app.ui.theme.tint
import kotlin.math.sqrt

/*
 * DIO PROTOTYPE — areas stream building blocks: the area's identity, its rhythm strip, rows and the review link. Only
 * DioTheme tokens and DioSurfaces conventions (≥48dp targets with a role and label; meaning never by colour alone).
 */

/** An area keeps the glyph and accent it has everywhere else in Riyo (default areas and the user's own). */
internal fun areaGlyph(category: Category?, custom: CustomSpace?): RiyoGlyph =
    custom?.let { spaceGlyph(it.icon) } ?: category?.glyph() ?: DioIcons.Explore

@Composable
internal fun areaTint(category: Category?, custom: CustomSpace?): Color =
    custom?.let { spaceAccent(it.accent) } ?: category?.tint() ?: DioTheme.colors.teal

/** "Today · 10:42" / "Yesterday · 18:05". */
internal fun whenText(at: Long): String = "${dayLabel(at)} · ${formatTime(at)}"

/** The coverage notice every area screen shows when Riyo can't fully see (the landing's rule, shipped headline text). */
internal fun LazyListScope.dioAreaCoverage(coverage: VisibilityState, nav: Nav) {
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
                modifier = Modifier.padding(bottom = DioSpace.tight),
            )
        }
    }
}

@Composable
internal fun DioPeriodSwitch(period: SpioPeriod, onSelect: (SpioPeriod) -> Unit) {
    RiyoSegmented(SpioPeriod.entries.map { it.label }, period.ordinal, onSelect = { onSelect(SpioPeriod.entries[it]) },
        modifier = Modifier.padding(top = DioSpace.tight))
}

/**
 * The area's rhythm: a soft strip of rounded marks, one per hour of today or per day of the last 7 days. Height grows
 * with what Riyo kept (sqrt, so small counts stay visible); an empty bucket is a small open ring (shape, not colour).
 * No axes, no numbers on the strip; the whole strip is read aloud with every count.
 */
@Composable
internal fun DioRhythmStrip(values: List<Int>, period: SpioPeriod, days: List<String>, hourNow: Int, tint: Color, modifier: Modifier = Modifier) {
    val c = DioTheme.colors
    val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
    val spoken = DioAreaWords.rhythmSpoken(values, period, days)
    Column(modifier.fillMaxWidth()) {
        Canvas(Modifier.fillMaxWidth().height(DioSpace.row).semantics { contentDescription = spoken }) {
            if (values.isEmpty()) return@Canvas
            val slot = size.width / values.size
            val barW = slot * if (period == SpioPeriod.TODAY) 0.56f else 0.42f
            val ring = barW.coerceAtMost(size.height * 0.18f) / 2f
            values.forEachIndexed { i, v ->
                val cx = slot * i + slot / 2f
                val current = if (period == SpioPeriod.TODAY) i == hourNow else i == values.lastIndex
                if (v == 0) {
                    drawCircle(if (current) c.ink else c.inkFaint, radius = ring, center = Offset(cx, size.height - ring - 1f),
                        style = Stroke(width = 1.dp.toPx()))
                } else {
                    val h = (size.height * (0.22f + 0.78f * sqrt(v.toFloat() / max))).coerceAtLeast(barW)
                    drawRoundRect(tint.copy(alpha = if (current) 0.95f else 0.55f), topLeft = Offset(cx - barW / 2f, size.height - h),
                        size = Size(barW, h), cornerRadius = CornerRadius(barW / 2f, barW / 2f))
                }
            }
        }
        // Soft labels, no axis: three anchors for a day, every day for a week. Decorative (the strip is read above).
        Row(Modifier.fillMaxWidth().padding(top = DioSpace.hair).clearAndSetSemantics { }) {
            if (period == SpioPeriod.TODAY) {
                listOf("Midnight", "Noon", "Midnight").forEachIndexed { i, l ->
                    Text(l, style = DioType.caption, color = c.inkFaint, modifier = Modifier.weight(1f),
                        textAlign = when (i) { 0 -> TextAlign.Start; 1 -> TextAlign.Center; else -> TextAlign.End })
                }
            } else {
                days.forEachIndexed { i, d ->
                    Text(d, style = DioType.caption, color = if (i == days.lastIndex) c.ink else c.inkFaint, maxLines = 1,
                        fontWeight = if (i == days.lastIndex) FontWeight.SemiBold else null,
                        modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** One row: a sign, Riyo's label, one line (what · app · when), a chevron. Opens one place. */
@Composable
internal fun DioAreaRowView(glyph: RiyoGlyph, tint: Color, title: String, line: String, onOpen: () -> Unit, leading: (@Composable () -> Unit)? = null) {
    val c = DioTheme.colors
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = DioSpace.row).clip(DioShape.row)
            .clickable(role = Role.Button, onClickLabel = "Open $title", onClick = onOpen)
            .padding(horizontal = DioSpace.hair, vertical = DioSpace.tight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) leading() else RiyoIconTile(glyph, tint, size = 40.dp)
        Spacer(Modifier.width(DioSpace.gap))
        Column(Modifier.weight(1f)) {
            Text(title, style = DioType.rowTitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(line, style = DioType.body, color = c.inkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(RiyoGlyphs.ChevronRight.vector, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(20.dp))
    }
}

/** A live update or something coming up in this area (Riyo's words: kind, stage or when, app). */
@Composable
internal fun DioAreaMovingRow(m: DioMoving, onOpen: () -> Unit) {
    val c = DioTheme.colors
    val live = m.kind == DioMoving.Kind.LIVE
    DioAreaRowView(m.eventKind?.let(DioIcons::event) ?: DioIcons.Ledger, if (live) c.live else c.orange, m.title,
        listOf(if (live) "Live" else "Coming up", m.detail, m.appName).joinToString(" · "), onOpen)
}

/** An app that feeds the area, with its real icon (as Riyo shows apps elsewhere). */
@Composable
internal fun DioAreaAppRow(app: DioAreaApp, period: SpioPeriod, label: String? = null, onOpen: () -> Unit) {
    DioAreaRowView(DioIcons.Explore, DioTheme.colors.teal, app.appName, label ?: (DioAreaWords.appRow(app.kept, period) + " · latest: " + whenText(app.latestAt)),
        onOpen, leading = { Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { AppIcon(app.packageName, app.appName, 36.dp) } })
}

/** The review aid: the current (rev 2.6) area page, one tap away. Would not ship. */
@Composable
internal fun DioClassicAreaLink(onOpen: () -> Unit) {
    val c = DioTheme.colors
    Text("Prototype for review. Open the current area page (signed rev 2.6)",
        style = DioType.caption, color = c.teal, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = DioSpace.section).defaultMinSize(minHeight = DioSpace.touch)
            .clickable(role = Role.Button, onClickLabel = "Open the current area page", onClick = onOpen)
            .padding(vertical = DioSpace.gap))
}

/** A loading line that never claims anything. */
@Composable
internal fun DioAreaLoading() {
    Text("Opening this area…", style = DioType.body, color = DioTheme.colors.inkSoft, modifier = Modifier.padding(top = DioSpace.gap))
}

@Composable
internal fun DioAreaTextLines(lines: List<String>, modifier: Modifier = Modifier) {
    val c = DioTheme.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(DioSpace.hair)) {
        lines.forEach { Text(it, style = DioType.body, color = c.inkSoft) }
    }
}
