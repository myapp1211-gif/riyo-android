package com.riyo.app.ui.dio.freeze

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riyo.app.ui.design.RiyoGlyphs

/*
 * DIO DAY DIAL LANGUAGE (restyle stream): the few shared parts every secondary screen speaks with. Additive: nothing here
 * changes an existing component. Dark teal ground, a serif hero line, spaced small-caps labels, calm list rows with a
 * colour bar per state, and a hatched "fog" mark wherever Riyo couldn't see. States use shape AND words, never colour alone:
 * needs me = filled amber dot, happening = teal ring, settled = faint filled sand dot.
 */

/** The three states a row can be in. (Unknown / unfamiliar is neutral and has no dot of its own.) */
enum class DioDot { NEEDS, WAY, SETTLED }

/** The colour of a state (dots and bars). */
fun DioFreezeColors.dot(d: DioDot): Color = when (d) { DioDot.NEEDS -> stateNeeds; DioDot.WAY -> stateWay; DioDot.SETTLED -> stateSettled }

/** One state dot, decorative: callers speak the state in words. */
@Composable
fun DioStateDot(kind: DioDot, modifier: Modifier = Modifier, size: Dp = 10.dp) {
    val c = DioFreezeTheme.colors
    val base = modifier.size(size).clearAndSetSemantics { }
    when (kind) {
        DioDot.WAY -> Box(base.border(1.5.dp, c.stateWay, CircleShape))
        else -> Box(base.clip(CircleShape).background(c.dot(kind)))
    }
}

/** How many dots a row of counts draws (each state capped so a busy area does not grow wider than a row). */
fun dioDotsFor(needs: Int, way: Int, settled: Int, max: Int = 6): List<DioDot> {
    val cap = max.coerceAtLeast(1)
    return List(needs.coerceIn(0, cap)) { DioDot.NEEDS } + List(way.coerceIn(0, cap)) { DioDot.WAY } + List(settled.coerceIn(0, cap)) { DioDot.SETTLED }
}

/** A row of state dots, one per situation (capped). Decorative: the row's own words carry the counts. */
@Composable
fun DioStateDots(needs: Int, way: Int, settled: Int, modifier: Modifier = Modifier, max: Int = 6) {
    val dots = dioDotsFor(needs, way, settled, max)
    Row(modifier.clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        dots.forEach { DioStateDot(it) }
    }
}

/** The legend of the three states, in words. */
@Composable
fun DioStateLegend(needs: String, way: String, settled: String, modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    Row(modifier.semantics(mergeDescendants = true) { contentDescription = "Legend: $needs, $way, $settled" },
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(DioDot.NEEDS to needs, DioDot.WAY to way, DioDot.SETTLED to settled).forEach { (d, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                DioStateDot(d, size = 8.dp)
                Spacer(Modifier.width(6.dp))
                Text(label, style = DioFreezeType.meta, color = c.inkSoft)
            }
        }
    }
}

/** The fog fill: a faint wash with fine diagonal hatching ("Riyo couldn't see"). */
fun Modifier.dioFogHatch(spacing: Dp = 5.dp): Modifier = composed {
    val c = DioFreezeTheme.colors
    drawBehind {
        drawRect(c.fogFill)
        val step = spacing.toPx()
        val w = size.width; val h = size.height
        clipRect {
            var x = -h
            while (x < w) {
                drawLine(c.fogHatch, Offset(x, h), Offset(x + h, 0f), strokeWidth = 1.dp.toPx())
                x += step
            }
        }
    }
}

/** The small hatched swatch used by legends and fog marks. */
@Composable
fun DioFogSwatch(modifier: Modifier = Modifier, width: Dp = 14.dp, height: Dp = 14.dp) {
    val c = DioFreezeTheme.colors
    val shape = RoundedCornerShape(3.dp)
    Box(modifier.size(width, height).clip(shape).dioFogHatch(4.dp).border(1.dp, c.fogHatch, shape).clearAndSetSemantics { })
}

/**
 * A fog mark: Riyo couldn't see this time. A hatched swatch, a title and one honest line; spoken as one piece. Used in
 * lists (Archive, Changes, Away) and as the closing note of a list (Areas).
 */
@Composable
fun DioFogMark(title: String, body: String?, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    val c = DioFreezeTheme.colors
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).dioFogHatch()
                .padding(horizontal = DioFreezeSpace.inset, vertical = DioFreezeSpace.gap)
                .semantics(mergeDescendants = true) { contentDescription = title + (body?.let { ". $it" } ?: "") },
            verticalAlignment = Alignment.Top,
        ) {
            DioFogSwatch(Modifier.padding(top = 3.dp))
            Spacer(Modifier.width(DioFreezeSpace.gap))
            Column(Modifier.weight(1f)) {
                Text(title, style = DioFreezeType.rowTitle, color = c.ink)
                if (body != null) Text(body, style = DioFreezeType.body, color = c.inkSoft)
            }
        }
        action?.invoke()
    }
}

/**
 * The hero of a sub-screen: a round 48dp back button, an optional trailing slot, then a serif hero line and a quiet
 * subtitle. The title is read as a heading.
 */
@Composable
fun DioHeroHeader(
    title: String,
    subtitle: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    backLabel: String = "Back",
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val c = DioFreezeTheme.colors
    Column(modifier.fillMaxWidth().padding(top = DioFreezeSpace.tight)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            DioIconButton(RiyoGlyphs.Back, backLabel, onBack)
            Spacer(Modifier.weight(1f))
            trailing?.invoke(this)
        }
        Spacer(Modifier.height(DioFreezeSpace.gap))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) { leading(); Spacer(Modifier.width(DioFreezeSpace.gap)) }
            Text(title, style = DioFreezeType.serifHero, color = c.ink, maxLines = 3, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).semantics { heading() })
        }
        if (subtitle != null) Text(subtitle, style = DioFreezeType.body, color = c.inkSoft, modifier = Modifier.padding(top = 4.dp))
    }
}

/**
 * A calm list row: a hairline above, a colour bar for the state, a title and one line, an optional trailing slot and a
 * chevron when it opens something. At least 48dp tall. Spoken as one piece ([spoken]).
 */
@Composable
fun DioCalmRow(
    title: String,
    line: String?,
    barColor: Color?,
    spoken: String,
    modifier: Modifier = Modifier,
    lineColor: Color = DioFreezeTheme.colors.inkSoft,
    onClick: (() -> Unit)? = null,
    clickLabel: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    lineMaxLines: Int = 2,
    extra: (@Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit)? = null,
) {
    val c = DioFreezeTheme.colors
    Row(
        modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp)
            .drawBehind { drawLine(c.hairline, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1.dp.toPx()) }
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = clickLabel ?: "Open $title", onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .padding(vertical = DioFreezeSpace.tight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(3.dp).height(28.dp).clip(DioFreezeShape.pill).background(barColor ?: Color.Transparent))
        Spacer(Modifier.width(DioFreezeSpace.gap))
        if (leading != null) { leading(); Spacer(Modifier.width(DioFreezeSpace.gap)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = DioFreezeType.rowTitle, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (line != null) Text(line, style = DioFreezeType.body, color = lineColor, maxLines = lineMaxLines, overflow = TextOverflow.Ellipsis)
            extra?.invoke(this)
        }
        if (trailing != null) { Spacer(Modifier.width(DioFreezeSpace.tight)); trailing() }
        if (onClick != null) { Spacer(Modifier.width(DioFreezeSpace.tight)); Chevron() }
    }
}

/** A small-caps label above a group ("EARLIER THIS WEEK"), read as a heading. */
@Composable
fun DioSmallCaps(text: String, modifier: Modifier = Modifier, color: Color = DioFreezeTheme.colors.inkSoft) {
    Text(text.uppercase(), style = DioFreezeType.sectionLabel, color = color,
        modifier = modifier.padding(top = DioFreezeSpace.section, bottom = DioFreezeSpace.tight).semantics { heading() })
}

/**
 * The day ribbon: today as one slim 24-hour bar. Solid where Riyo observed, hatched where it could not, a small tick at
 * now, the hours after now left as a plain track (no claim about them). Built only from the coverage gaps the screen
 * already holds: no new data, no animation. [gaps] == null means the screen could not read them: the bar is drawn all
 * hatched and says so (never calm). Spoken and captioned by [DioDayRibbonRules.describe].
 */
object DioDayRibbonRules {
    private const val DAY = 86_400_000L
    /** The least width (a fraction of the 24-hour bar) a gap is drawn with: 1.5%, about 3.6 degrees on the dial. */
    const val MIN_FRACTION = 0.015f

    data class Layout(val dayStart: Long, val nowFraction: Float, val gaps: List<ClosedFloatingPointRange<Float>>, val unknown: Boolean)

    fun dayStart(now: Long, zone: java.time.ZoneId): Long =
        java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()

    /** The gaps clipped to [start of today, now] as fractions of the 24-hour day (an open gap ends at now). */
    fun layout(gaps: List<LongRange>?, now: Long, zone: java.time.ZoneId, observingSince: Long? = NOT_GIVEN): Layout {
        val start = dayStart(now, zone)
        // D-8: Riyo can only speak for the time since observing_since. Unknown start = nothing claimed (all hatched); a start
        // inside today makes the hours before it fog. Never inferred, never written.
        if (observingSince == null && gaps != null) return Layout(start, ((now - start) / DAY.toFloat()).coerceIn(0f, 1f), emptyList(), unknown = true)
        val since = sinceToday(observingSince, now, zone)
        val all = if (since != null && gaps != null) gaps + listOf(start..since) else gaps
        val end = java.time.Instant.ofEpochMilli(start).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val len = (end - start).coerceAtLeast(1L).toFloat()
        val frac = all.orEmpty().mapNotNull { g ->
            val a = maxOf(g.first, start); val b = minOf(g.last, now)
            if (b > a) {
                // The dial's own rule (DialGeometry.fogSpanOnBar): wide windows unchanged, narrow ones widened to a minimum,
                // a window that has already ended anchored at its end, never past now.
                val nowH = ((now - start) / len) * 24f
                val (lo, hi) = com.riyo.app.ui.dio.dial.DialGeometry.fogSpanOnBar(
                    ((a - start) / len) * 24f, ((b - start) / len) * 24f, nowH, MIN_FRACTION)
                lo.coerceAtLeast(0f)..hi
            } else null
        }.sortedBy { it.start }
        return Layout(start, ((now - start) / len).coerceIn(0f, 1f), frac, unknown = all == null)
    }

    /** Marker for callers that pass no start of watching (tests of the plain geometry only). */
    const val NOT_GIVEN: Long = Long.MIN_VALUE

    /** observing_since when it falls inside today (after midnight, not after now); otherwise null (no fog from it). */
    fun sinceToday(observingSince: Long?, now: Long, zone: java.time.ZoneId): Long? {
        val start = dayStart(now, zone)
        return observingSince?.takeIf { it != NOT_GIVEN && it in (start + 1)..now }
    }

    /** Overlapping or touching ranges joined, so the same stretch is never named twice. */
    fun merged(ranges: List<LongRange>): List<LongRange> =
        ranges.sortedBy { it.first }.fold(mutableListOf<LongRange>()) { acc, r ->
            val last = acc.lastOrNull()
            if (last != null && r.first <= last.last) acc[acc.lastIndex] = last.first..maxOf(last.last, r.last) else acc.add(r)
            acc
        }

    /** The clipped gaps as real clock ranges (for words). */
    fun todaysGaps(gaps: List<LongRange>?, now: Long, zone: java.time.ZoneId): List<LongRange> {
        val start = dayStart(now, zone)
        return gaps.orEmpty().mapNotNull { g -> val a = maxOf(g.first, start); val b = minOf(g.last, now); if (b > a) a..b else null }.sortedBy { it.first }
    }

    /**
     * "Today: Riyo could not see 5:13 to 6:55 am." / "Today: Riyo has been watching since 9:41 am." / unreadable,
     * not-observing and unknown-start variants. [observingSince] null = Riyo can't say how much of today it saw.
     */
    fun describe(gaps: List<LongRange>?, observing: Boolean, now: Long, zone: java.time.ZoneId, observingSince: Long? = NOT_GIVEN): String {
        if (gaps == null) return "Today: Riyo can't say what it saw."
        if (observingSince == null) return "Today: Riyo can't say how much of today it saw."
        val since = sinceToday(observingSince, now, zone)
        val today0 = todaysGaps(gaps, now, zone).mapNotNull { g -> if (since == null) g else maxOf(g.first, since).let { a -> if (g.last > a) a..g.last else null } }
        val today = merged(today0)
        val from = since?.let { "Riyo has been watching since ${DioTime.point(it, now, zone)}" }
        if (today.isEmpty()) {
            return if (observing) (if (from != null) "Today: $from." else "Today: Riyo saw all of it so far.")
            else (if (from != null) "Today: $from, but can't confirm it is observing now." else "Today: no gap recorded, but Riyo can't confirm it is observing now.")
        }
        val shown = today.take(2).joinToString(" and ") { "${DioTime.point(it.first, now, zone)} to ${DioTime.point(it.last, now, zone)}" }
        val more = today.size - 2
        val cannot = "Riyo could not see $shown" + (if (more > 0) " and $more more time${if (more == 1) "" else "s"}" else "") + "."
        return if (from != null) "Today: $from. $cannot" else "Today: $cannot"
    }
}

@Composable
fun DioDayRibbon(gaps: List<LongRange>?, now: Long, zone: java.time.ZoneId, modifier: Modifier = Modifier, observing: Boolean = true, observingSince: Long?) {
    val c = DioFreezeTheme.colors
    val text = DioDayRibbonRules.describe(gaps, observing, now, zone, observingSince)
    val layout = DioDayRibbonRules.layout(gaps, now, zone, observingSince)
    Column(modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = text }) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(14.dp).clearAndSetSemantics { }) {
            val w = size.width; val h = size.height; val barTop = h * 0.3f; val barH = h * 0.4f
            val round = androidx.compose.ui.geometry.CornerRadius(barH / 2f)
            // The whole day as a faint track (the hours after now make no claim).
            drawRoundRect(c.hairline, Offset(0f, barTop), androidx.compose.ui.geometry.Size(w, barH), round)
            val seenTo = w * layout.nowFraction
            // The now tick is drawn FIRST (under), then the fog, so the tick never hides a gap.
            drawLine(c.ink, Offset(seenTo, 0f), Offset(seenTo, h), strokeWidth = 2.dp.toPx())
            if (layout.unknown) {
                hatch(c.fogHatch, 0f, seenTo, barTop, barH)
            } else {
                drawRoundRect(c.stateWay.copy(alpha = 0.55f), Offset(0f, barTop), androidx.compose.ui.geometry.Size(seenTo, barH), round)
                layout.gaps.forEach { g ->
                    val x0 = w * g.start; val x1 = w * g.endInclusive
                    drawRect(c.canvas, Offset(x0, barTop), androidx.compose.ui.geometry.Size(x1 - x0, barH))
                    drawRect(c.fogFill, Offset(x0, barTop), androidx.compose.ui.geometry.Size(x1 - x0, barH))
                    hatch(c.fogHatch, x0, x1, barTop, barH)
                }
            }
        }
        Text(text, style = DioFreezeType.meta, color = c.inkSoft, modifier = Modifier.padding(top = 2.dp))
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.hatch(color: Color, x0: Float, x1: Float, top: Float, height: Float) {
    clipRect(x0, top, x1, top + height) {
        var x = x0 - height
        val step = 4.dp.toPx()
        while (x < x1) { drawLine(color, Offset(x, top + height), Offset(x + height, top), strokeWidth = 1.dp.toPx()); x += step }
    }
}
