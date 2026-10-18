package com.riyo.app.ui.dio.dial.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riyo.app.domain.engine.dio.dial.DialBand
import com.riyo.app.domain.engine.dio.world.DioChange
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.dio.freeze.ChangeSign
import com.riyo.app.ui.dio.freeze.DioChangeStyle
import com.riyo.app.ui.dio.freeze.DioFreezePalette
import com.riyo.app.ui.dio.freeze.DioFreezeShape
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.dio.freeze.DioFreezeTheme
import com.riyo.app.ui.dio.freeze.DioFreezeType
import com.riyo.app.ui.dio.freeze.DioTime
import com.riyo.app.ui.dio.freeze.DioTone
import com.riyo.app.ui.dio.freeze.area
import com.riyo.app.ui.dio.freeze.dioAreaGlyph
import com.riyo.app.ui.dio.freeze.tone
import com.riyo.app.ui.theme.RiyoSerif
import java.time.ZoneId

/*
 * DIO LOOK, the drawing: header, the hero words, the centre orb with its floating area bubbles, the awareness rows and the
 * "What's Changing" cards. The scene itself is drawn behind the whole tab by the app shell (LiveHomeScene, Dio style).
 * What each thing shows is decided in DioLookModel (pure, tested); this file only draws it.
 */

/** The frosted card fills over the live scene (light: milky white; dark: deep navy glass). The contrast tests hold every text on them. */
object DioLookSurface {
    fun card(dark: Boolean): Color = if (dark) Color(0xFF0F1B22).copy(alpha = 0.62f) else Color.White.copy(alpha = 0.72f)
    fun rim(dark: Boolean): Color = if (dark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.90f)
    fun rimSelected(dark: Boolean): Color = if (dark) Color.White.copy(alpha = 0.34f) else Color(0xFF17696A).copy(alpha = 0.55f)

    /** The teal of "in motion.": deeper than energyInk in light so it holds 4.5:1 on every pastel ground it can sit on. */
    fun heroAccent(c: com.riyo.app.ui.dio.freeze.DioFreezeColors): Color = if (c.isDark) c.energyInk else Color(0xFF0F5A5C)

    /** The orb's face: the lightest and the darkest of its radial fill (the contrast tests use both). */
    fun orbCentre(dark: Boolean): Color = if (dark) Color(0xFF1B2D36).copy(alpha = 0.86f) else Color.White.copy(alpha = 0.92f)
    fun orbEdge(dark: Boolean): Color = if (dark) Color(0xFF0F1B22).copy(alpha = 0.70f) else Color.White.copy(alpha = 0.58f)
}

private val Card = RoundedCornerShape(22.dp)

/** A frosted card surface. */
@Composable
internal fun lookCard(modifier: Modifier = Modifier, selected: Boolean = false, shape: androidx.compose.ui.graphics.Shape = Card): Modifier {
    val dark = DioFreezeTheme.colors.isDark
    return modifier.clip(shape).background(DioLookSurface.card(dark))
        .border(1.dp, if (selected) DioLookSurface.rimSelected(dark) else DioLookSurface.rim(dark), shape)
}

// ------------------------------------------------------------------------------------------------ header

@Composable
internal fun LookHeader(
    onCentre: () -> Unit, onSearch: () -> Unit, onArchive: () -> Unit, onInfo: () -> Unit,
    menu: List<Pair<String, () -> Unit>>,
) {
    val c = DioFreezeTheme.colors
    Column(Modifier.fillMaxWidth().padding(top = DioFreezeSpace.tight)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The leaf orb: Dio's mark. One tap to the Riyo Centre, as the Riyo glyph on every other tab.
            Box(
                Modifier.size(52.dp).clip(CircleShape)
                    .background(Brush.radialGradient(listOf(Color.White.copy(alpha = if (c.isDark) 0.22f else 0.95f), (if (c.isDark) Color(0xFF0F1B22) else Color(0xFFD8F1EC)).copy(alpha = 0.8f))))
                    .border(1.dp, DioLookSurface.rim(c.isDark), CircleShape)
                    .clickable(role = Role.Button, onClickLabel = "Open Riyo Centre", onClick = onCentre)
                    .semantics { contentDescription = "Riyo Centre" },
                contentAlignment = Alignment.Center,
            ) { Icon(RiyoGlyphs.Spaces.vector, contentDescription = null, tint = c.energyInk, modifier = Modifier.size(28.dp)) }
            Spacer(Modifier.width(DioFreezeSpace.gap))
            Column(Modifier.weight(1f)) {
                Text("Dio", style = DioFreezeType.display.copy(fontSize = 30.sp, lineHeight = 34.sp, letterSpacing = (-0.8).sp), color = c.ink, modifier = Modifier.semantics { heading() })
                Text(DioLookCopy.TAGLINE, style = DioFreezeType.body, color = c.inkSoft)
            }
            LookRoundButton(RiyoGlyphs.Search, "Search your digital world", onSearch)
            Spacer(Modifier.width(6.dp))
            LookRoundButton(RiyoGlyphs.Calendar, "Archive", onArchive)
            Spacer(Modifier.width(6.dp))
            Box {
                var open by remember { mutableStateOf(false) }
                LookRoundButton(RiyoGlyphs.More, "More Dio options", { open = true })
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    menu.forEach { (label, go) -> DropdownMenuItem(text = { Text(label, style = DioFreezeType.rowTitle) }, onClick = { open = false; go() }) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.End) {
            Row(
                lookCard(Modifier.defaultMinSize(minHeight = DioFreezeSpace.touch), shape = DioFreezeShape.pill)
                    .clickable(role = Role.Button, onClickLabel = "Open the guide to reading the dial", onClick = onInfo)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(DialText.INFO_LABEL, style = DioFreezeType.chip, color = c.energyInk, maxLines = 1)
            }
        }
    }
}

@Composable
private fun LookRoundButton(glyph: RiyoGlyph, label: String, onClick: () -> Unit) {
    val c = DioFreezeTheme.colors
    Box(
        lookCard(Modifier.size(DioFreezeSpace.touch), shape = CircleShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(glyph.vector, contentDescription = null, tint = c.ink, modifier = Modifier.size(22.dp)) }
}

// ------------------------------------------------------------------------------------------------ the stage

/** The eyebrow, the big serif line and the subline: the owner's mockup copy (DioLookCopy). */
@Composable
internal fun LookHero(modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    val headline: AnnotatedString = buildAnnotatedString {
        append(DioLookCopy.HEADLINE_LEAD); append("\n")
        withStyle(SpanStyle(color = DioLookSurface.heroAccent(c))) { append(DioLookCopy.HEADLINE_ACCENT) }
    }
    Column(modifier.semantics(mergeDescendants = true) { heading(); contentDescription = DioLookModel.heroSpoken() + " " + DioLookCopy.SUBLINE }) {
        Text(DioLookCopy.EYEBROW, style = DioFreezeType.sectionLabel.copy(letterSpacing = 3.sp), color = c.inkSoft)
        Text(headline, style = DioFreezeType.serifDialHeadline.copy(fontSize = 36.sp, lineHeight = 38.sp), color = c.ink, modifier = Modifier.padding(top = 6.dp))
        Text(DioLookCopy.SUBLINE, style = DioFreezeType.body, color = c.inkSoft, modifier = Modifier.padding(top = 8.dp))
    }
}

/**
 * The hero, the centre orb and up to four floating area bubbles. Wide layout (the mockup): the bubbles float around the orb.
 * At a large font or a narrow screen they would collide, so the same pieces stack: hero, orb, then the bubbles two across.
 */
@Composable
internal fun LookStage(face: OrbFace, bubbles: List<AreaBubble>, onOrb: () -> Unit, onBubble: (AreaBubble) -> Unit) {
    val scale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = DioFreezeSpace.gap)) {
        if (scale >= COMPACT_FONT_SCALE || maxWidth < 340.dp) CompactStage(face, bubbles, onOrb, onBubble)
        else WideStage(maxWidth, face, bubbles, onOrb, onBubble)
    }
}

const val COMPACT_FONT_SCALE = 1.15f

@Composable
private fun WideStage(w: Dp, face: OrbFace, bubbles: List<AreaBubble>, onOrb: () -> Unit, onBubble: (AreaBubble) -> Unit) {
    val orb = 160.dp
    Box(Modifier.fillMaxWidth().height(560.dp)) {
        Satellites(w)
        LookHero(Modifier.widthIn(max = w * 0.47f))
        Orb(face, orb, onOrb, Modifier.offset(x = (w - orb) / 2, y = 240.dp))
        // (x as a share of the width, y in dp, width as a share): top right, left, lower right, bottom.
        val slots = listOf(Triple(0.49f, 8.dp, 0.51f), Triple(0f, 262.dp, 0.33f), Triple(0.66f, 292.dp, 0.34f), Triple(0.38f, 420.dp, 0.52f))
        bubbles.take(slots.size).forEachIndexed { i, b ->
            val (fx, y, fw) = slots[i]
            Bubble(b, onBubble, Modifier.offset(x = w * fx, y = y).width(w * fw))
        }
    }
}

@Composable
private fun CompactStage(face: OrbFace, bubbles: List<AreaBubble>, onOrb: () -> Unit, onBubble: (AreaBubble) -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        LookHero(Modifier.fillMaxWidth())
        Orb(face, 168.dp, onOrb, Modifier.padding(top = DioFreezeSpace.section))
        if (bubbles.isNotEmpty()) @OptIn(ExperimentalLayoutApi::class) FlowRow(
            Modifier.fillMaxWidth().padding(top = DioFreezeSpace.gap),
            horizontalArrangement = Arrangement.spacedBy(DioFreezeSpace.tight),
            verticalArrangement = Arrangement.spacedBy(DioFreezeSpace.tight),
            maxItemsInEachRow = 2,
        ) { bubbles.forEach { b -> Bubble(b, onBubble, Modifier.weight(1f)) } }
    }
}

/** The glass orb: the real count and its words, or the calm (or honest) empty face. One button: it takes you to the list. */
@Composable
private fun Orb(face: OrbFace, size: Dp, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    val dark = c.isDark
    Box(
        modifier.size(size).clip(CircleShape)
            .background(Brush.radialGradient(listOf(DioLookSurface.orbCentre(dark), DioLookSurface.orbEdge(dark))))
            .border(2.dp, Brush.sweepGradient(listOf(Color(0xFFF7B2C8), Color(0xFF9FE3F0), Color(0xFFC6B6F5), Color(0xFFF7B2C8))), CircleShape)
            .clickable(role = Role.Button, onClickLabel = "Show what needs you", onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = face.spoken },
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.padding(horizontal = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (face.count != null) {
                Text("${face.count}", style = DioFreezeType.display.copy(fontSize = 44.sp, lineHeight = 46.sp, letterSpacing = (-1).sp), color = c.ink)
                Text(face.label, style = DioFreezeType.rowTitle, color = c.ink, textAlign = TextAlign.Center)
                face.hedge?.let { Text(it, style = DioFreezeType.meta, color = c.inkSoft, textAlign = TextAlign.Center) }
            } else {
                Text(face.label, style = DioFreezeType.rowTitle.copy(fontSize = 16.sp, lineHeight = 21.sp), color = c.ink, textAlign = TextAlign.Center)
            }
        }
    }
}

/** One floating area bubble: Riyo's own area glyph on its hue, the area's name, the real "8h . 4 apps" line, the real app icons. */
@Composable
private fun Bubble(b: AreaBubble, onOpen: (AreaBubble) -> Unit, modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    // Deep hues (Dawn) in both themes so the white glyph keeps its contrast.
    val hue = DioFreezePalette.Dawn.area(b.areaId)
    Box(modifier.semantics(mergeDescendants = true) { contentDescription = b.spoken }) {
        Column(
            lookCard(Modifier.fillMaxWidth().padding(top = 22.dp))
                .clickable(role = Role.Button, onClickLabel = "Open ${b.label}") { onOpen(b) }
                .padding(start = 12.dp, end = 10.dp, top = 28.dp, bottom = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(b.label, style = DioFreezeType.rowTitle, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Icon(RiyoGlyphs.ChevronRight.vector, contentDescription = null, tint = c.inkSoft, modifier = Modifier.size(16.dp))
            }
            b.line?.let { Text(it, style = DioFreezeType.meta, color = c.inkSoft, maxLines = 1) }
            if (b.apps.isNotEmpty()) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                b.apps.forEach { a -> AppIcon(a.packageName, a.label, 22.dp) }
            }
        }
        Box(
            Modifier.padding(start = 10.dp).size(46.dp).clip(CircleShape)
                .background(Brush.linearGradient(listOf(androidx.compose.ui.graphics.lerp(hue, Color.White, 0.25f), hue)))
                .border(1.5.dp, Color.White.copy(alpha = 0.7f), CircleShape).clearAndSetSemantics { },
            contentAlignment = Alignment.Center,
        ) { Icon(dioAreaGlyph(b.areaId).vector, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp)) }
    }
}

/**
 * Small glass icons and a few soft swirls around the orb. DECORATION ONLY: they encode nothing (not a count, an app, an
 * area or a time), they are the same six generic signs every time, and screen readers skip them.
 */
@Composable
private fun Satellites(w: Dp) {
    val c = DioFreezeTheme.colors
    val swirl = if (c.isDark) Color(0xFF9FE3F0).copy(alpha = 0.30f) else Color.White.copy(alpha = 0.80f)
    val swirl2 = if (c.isDark) Color(0xFFC6B6F5).copy(alpha = 0.28f) else Color(0xFFB9A8F0).copy(alpha = 0.45f)
    Box(Modifier.fillMaxWidth().height(560.dp).clearAndSetSemantics { }) {
        Canvas(Modifier.fillMaxWidth().height(560.dp)) {
            val wpx = size.width
            fun curve(color: Color, wd: Float, vararg p: Float) {
                val path = Path().apply {
                    moveTo(wpx * p[0], p[1].dp.toPx())
                    cubicTo(wpx * p[2], p[3].dp.toPx(), wpx * p[4], p[5].dp.toPx(), wpx * p[6], p[7].dp.toPx())
                }
                drawPath(path, color, style = Stroke(wd.dp.toPx(), cap = StrokeCap.Round))
            }
            curve(swirl, 1.4f, 0.30f, 30f, 0.60f, 70f, 0.78f, 215f, 0.52f, 300f)
            curve(swirl2, 1.2f, 0.10f, 290f, 0.20f, 390f, 0.45f, 430f, 0.55f, 400f)
            curve(swirl, 1.0f, 0.95f, 360f, 0.90f, 450f, 0.70f, 490f, 0.60f, 420f)
        }
        listOf(
            Triple(0.70f, 170.dp, RiyoGlyphs.Calendar), Triple(0.90f, 160.dp, RiyoGlyphs.Phone), Triple(0.16f, 405.dp, RiyoGlyphs.Social),
            Triple(0.92f, 470.dp, RiyoGlyphs.Notification), Triple(0.08f, 520.dp, RiyoGlyphs.Personal),
        ).forEach { (fx, y, g) ->
            Box(
                lookCard(Modifier.offset(x = w * fx, y = y).size(28.dp), shape = CircleShape).clearAndSetSemantics { },
                contentAlignment = Alignment.Center,
            ) { Icon(g.vector, contentDescription = null, tint = c.energyInk, modifier = Modifier.size(15.dp)) }
        }
    }
}

// ------------------------------------------------------------------------------------------------ lists

/** "Needs Your Awareness" title with a dot when something needs the user and "View all" when there are more rows than shown. */
@Composable
internal fun LookSectionHeader(title: String, count: Int, dot: Boolean, canExpand: Boolean, expanded: Boolean, onToggle: () -> Unit) {
    val c = DioFreezeTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(top = DioFreezeSpace.section, bottom = DioFreezeSpace.tight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.CenterVertically) {
            Icon(RiyoGlyphs.Notification.vector, contentDescription = null, tint = c.energyInk, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(DioFreezeSpace.tight))
            Text(title, style = DioFreezeType.title, color = c.ink)
            if (dot) { Spacer(Modifier.width(6.dp)); Box(Modifier.size(8.dp).clip(CircleShape).background(c.stateNeeds).clearAndSetSemantics { }) }
            Spacer(Modifier.width(6.dp))
            Text("$count", style = DioFreezeType.meta, color = c.inkSoft)
        }
        if (canExpand) Row(
            Modifier.defaultMinSize(minHeight = DioFreezeSpace.touch).clip(DioFreezeShape.pill)
                .clickable(role = Role.Button, onClickLabel = if (expanded) "Show fewer" else "View all $count", onClick = onToggle)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (expanded) DioLookCopy.SHOW_FEWER else DioLookCopy.VIEW_ALL, style = DioFreezeType.chip, color = c.ink)
            Icon((if (expanded) RiyoGlyphs.ChevronUp else RiyoGlyphs.ChevronRight).vector, contentDescription = null, tint = c.ink, modifier = Modifier.size(18.dp))
        }
    }
}

/** The leading app icon of a row (the source app), or the colour bar's neighbour: the band's own sign when the app is not known. */
@Composable
internal fun RowLeading(app: BubbleApp?, band: DialBand) {
    val c = DioFreezeTheme.colors
    if (app != null) { AppIcon(app.packageName, app.label, 44.dp); return }
    val t = c.tone(bandTone(band))
    Box(Modifier.size(44.dp).clip(CircleShape).background(t.container).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Icon(RiyoGlyphs.Insight.vector, contentDescription = null, tint = t.ink, modifier = Modifier.size(22.dp))
    }
}

internal fun bandTone(b: DialBand): DioTone = when (b) {
    DialBand.NEEDS_YOU -> DioTone.NEEDS
    DialBand.ON_ITS_WAY -> DioTone.LIVE
    DialBand.SETTLED -> DioTone.SETTLED
}

/** The small band chip on a row ("Needs you", "On its way", "Settled") and the time of its latest moment. */
@Composable
internal fun RowTrailing(band: DialBand, time: String?) {
    val c = DioFreezeTheme.colors
    val t = c.tone(bandTone(band))
    Column(horizontalAlignment = Alignment.End) {
        Text(
            DialText.bandLabel(band), style = DioFreezeType.meta, color = t.ink, maxLines = 1,
            modifier = Modifier.clip(DioFreezeShape.pill).background(t.container).padding(horizontal = 8.dp, vertical = 2.dp),
        )
        if (time != null) Text(time, style = DioFreezeType.meta, color = c.inkSoft, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
    }
}

/** "What's Changing": real changes as small cards in a sideways row, with "View all". */
@Composable
internal fun LookChanges(changes: List<DioChange>, now: Long, zone: ZoneId, onOpen: (DioChange) -> Unit, onViewAll: () -> Unit) {
    val c = DioFreezeTheme.colors
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(top = DioFreezeSpace.section, bottom = DioFreezeSpace.tight), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.CenterVertically) {
                Icon(RiyoGlyphs.Trend.vector, contentDescription = null, tint = c.energyInk, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(DioFreezeSpace.tight))
                Text(DioLookCopy.CHANGING, style = DioFreezeType.title, color = c.ink)
            }
            Row(
                Modifier.defaultMinSize(minHeight = DioFreezeSpace.touch).clip(DioFreezeShape.pill)
                    .clickable(role = Role.Button, onClickLabel = "View all changes", onClick = onViewAll).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(DioLookCopy.VIEW_ALL, style = DioFreezeType.chip, color = c.ink)
                Icon(RiyoGlyphs.ChevronRight.vector, contentDescription = null, tint = c.ink, modifier = Modifier.size(18.dp))
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(DioFreezeSpace.tight)) {
            changes.forEach { ch ->
                val label = DioChangeStyle.label(ch.type)
                val tone = c.tone(DioChangeStyle.tone(ch.type))
                Column(
                    lookCard(Modifier.width(200.dp))
                        .clickable(role = Role.Button, onClickLabel = "Open ${ch.title}") { onOpen(ch) }
                        .semantics(mergeDescendants = true) { contentDescription = "$label: ${ch.title}. ${ch.line}. ${DioTime.point(ch.at, now, zone)}." }
                        .padding(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ChangeSign(ch.type, diameter = 32.dp)
                        Spacer(Modifier.width(DioFreezeSpace.tight))
                        Text(label, style = DioFreezeType.meta, color = tone.ink, maxLines = 1, modifier = Modifier.weight(1f))
                    }
                    Text(ch.title, style = DioFreezeType.rowTitle, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                    Text(ch.line, style = DioFreezeType.meta, color = c.inkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(DioTime.ago(ch.at, now, zone), style = DioFreezeType.meta, color = c.inkSoft, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}
