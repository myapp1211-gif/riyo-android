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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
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
import java.time.ZoneId

/*
 * DIO LOOK, the drawing: header, the hero words, the centre orb with its floating area bubbles, the awareness rows and the
 * "What's Changing" cards. The scene itself is drawn behind the whole tab by the app shell (LiveHomeScene, Dio style).
 * What each thing shows is decided in DioLookModel (pure, tested); this file only draws it.
 *
 * SPACE: at the default font on a normal phone the whole tab is ONE screen, like the owner's mockup (about 412 x 915 dp):
 * header 48, pill row 30, stage 360 (hero and bubbles share it), awareness card (3 rows) and What's Changing (3 cards).
 * At a large font or a narrow window the same pieces stack and the page scrolls.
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

const val COMPACT_FONT_SCALE = 1.15f

/** No extra font padding above and below the text: the one-screen page counts every dp. */
internal fun androidx.compose.ui.text.TextStyle.dense(): androidx.compose.ui.text.TextStyle =
    copy(platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false))

/** True at the default font: the dense, one-screen sizes. */
@Composable
internal fun normalFont(): Boolean = LocalDensity.current.fontScale < COMPACT_FONT_SCALE

// ------------------------------------------------------------------------------------------------ header

/**
 * Leaf orb, "Dio" with its tagline, search, archive (calendar) and the overflow menu; under it one row: the thin honesty
 * [notice] on the left (tappable when [onNotice] is given) and the "How Dio works" pill on the right. When there is no notice
 * the row is the pill alone: nothing moves.
 */
@Composable
internal fun LookHeader(
    onCentre: () -> Unit, onSearch: () -> Unit, onArchive: () -> Unit, onInfo: () -> Unit,
    menu: List<Pair<String, () -> Unit>>,
    notice: String? = null, onNotice: (() -> Unit)? = null,
) {
    val c = DioFreezeTheme.colors
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).defaultMinSize(minHeight = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            // The leaf orb: Dio's mark. One tap to the Riyo Centre, as the Riyo glyph on every other tab.
            Box(
                Modifier.size(40.dp).clip(CircleShape)
                    .background(Brush.radialGradient(listOf(Color.White.copy(alpha = if (c.isDark) 0.22f else 0.95f), (if (c.isDark) Color(0xFF0F1B22) else Color(0xFFD8F1EC)).copy(alpha = 0.8f))))
                    .border(1.dp, DioLookSurface.rim(c.isDark), CircleShape)
                    .clickable(role = Role.Button, onClickLabel = "Open Riyo Centre", onClick = onCentre)
                    .semantics { contentDescription = "Riyo Centre" },
                contentAlignment = Alignment.Center,
            ) { Icon(RiyoGlyphs.Spaces.vector, contentDescription = null, tint = c.energyInk, modifier = Modifier.size(22.dp)) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Dio", style = DioFreezeType.title.copy(fontSize = 22.sp, lineHeight = 26.sp), color = c.ink, modifier = Modifier.semantics { heading() })
                Text(DioLookCopy.TAGLINE, style = DioFreezeType.meta, color = c.inkSoft)
            }
            LookRoundButton(RiyoGlyphs.Search, "Search your digital world", onSearch)
            LookRoundButton(RiyoGlyphs.Calendar, "Archive", onArchive)
            Box {
                var open by remember { mutableStateOf(false) }
                LookRoundButton(RiyoGlyphs.More, "More Dio options", { open = true })
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    menu.forEach { (label, go) -> DropdownMenuItem(text = { Text(label, style = DioFreezeType.rowTitle) }, onClick = { open = false; go() }) }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (notice != null) {
                Row(
                    Modifier.weight(1f).padding(end = 8.dp)
                        .then(if (onNotice != null) Modifier.clickable(role = Role.Button, onClickLabel = DialText.FOG_ACTION, onClick = onNotice) else Modifier),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(RiyoGlyphs.Offline.vector, contentDescription = null, tint = c.coverageInk, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(notice, style = DioFreezeType.meta.copy(fontSize = 11.sp, lineHeight = 13.sp), color = c.coverageInk, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            } else Spacer(Modifier.weight(1f))
            Row(
                lookCard(Modifier.defaultMinSize(minHeight = 26.dp), shape = DioFreezeShape.pill)
                    .clickable(role = Role.Button, onClickLabel = "Open the guide to Dio", onClick = onInfo)
                    .padding(horizontal = 14.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(RiyoGlyphs.Insight.vector, contentDescription = null, tint = c.energyInk, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text(DialText.INFO_LABEL, style = DioFreezeType.chip.copy(fontSize = 12.sp, lineHeight = 15.sp), color = c.energyInk, maxLines = 1)
            }
        }
    }
}

/** A 36dp glass circle inside a 48dp touch target. */
@Composable
private fun LookRoundButton(glyph: RiyoGlyph, label: String, onClick: () -> Unit) {
    val c = DioFreezeTheme.colors
    Box(
        Modifier.size(DioFreezeSpace.touch).clickable(role = Role.Button, onClickLabel = label, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(lookCard(Modifier.size(36.dp), shape = CircleShape), contentAlignment = Alignment.Center) {
            Icon(glyph.vector, contentDescription = null, tint = c.ink, modifier = Modifier.size(18.dp))
        }
    }
}

// ------------------------------------------------------------------------------------------------ the stage

/** The eyebrow, the big serif line and the subline: the owner's mockup copy (DioLookCopy). [tight] = the dense default-font sizes. */
@Composable
internal fun LookHero(modifier: Modifier = Modifier, tight: Boolean = false) {
    val c = DioFreezeTheme.colors
    val headline: AnnotatedString = buildAnnotatedString {
        if (tight) append("Your\ndigital life,\n") else { append(DioLookCopy.HEADLINE_LEAD); append("\n") }
        withStyle(SpanStyle(color = DioLookSurface.heroAccent(c))) { append(DioLookCopy.HEADLINE_ACCENT) }
    }
    Column(modifier.semantics(mergeDescendants = true) { heading(); contentDescription = DioLookModel.heroSpoken() + " " + DioLookCopy.SUBLINE }) {
        Text(DioLookCopy.EYEBROW, style = DioFreezeType.sectionLabel.copy(letterSpacing = 3.sp, fontSize = if (tight) 10.sp else 11.sp), color = c.inkSoft)
        Text(
            headline, style = DioFreezeType.serifDialHeadline.copy(fontSize = if (tight) 26.sp else 36.sp, lineHeight = if (tight) 27.sp else 38.sp),
            color = c.ink, modifier = Modifier.padding(top = if (tight) 2.dp else 6.dp),
        )
        Text(
            DioLookCopy.SUBLINE, style = DioFreezeType.body.copy(fontSize = if (tight) 12.sp else 14.sp, lineHeight = if (tight) 15.sp else 20.sp),
            color = c.inkSoft, modifier = Modifier.padding(top = if (tight) 4.dp else 8.dp),
        )
    }
}

/** The stage's height at the default font: the hero and the bubbles share it (measured on the mockup, 412 x 915 dp). */
val STAGE_HEIGHT = 350.dp

/**
 * The hero, the centre orb and up to four floating area bubbles. Wide layout (the mockup, one screen): the bubbles orbit
 * the orb and the hero sits at the top left beside them. At a large font or a narrow screen they would collide, so the same
 * pieces stack: hero, orb, then the bubbles two across.
 */
@Composable
internal fun LookStage(face: OrbFace, bubbles: List<AreaBubble>, onOrb: () -> Unit, onBubble: (AreaBubble) -> Unit) {
    val normal = normalFont()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (normal && maxWidth >= 340.dp) WideStage(maxWidth, face, bubbles, onOrb, onBubble)
        else CompactStage(face, bubbles, onOrb, onBubble)
    }
}

private enum class BubbleAnchor { LEFT, TOP_CENTER, TOP_START }

private class Slot(val x: Float, val y: Int, val w: Float, val anchor: BubbleAnchor)

/** Where the four bubbles sit around the orb (x, width as shares of the screen width; y in dp from the top of the stage), as in the mockup. */
private val SLOTS = listOf(
    Slot(0.50f, 18, 0.40f, BubbleAnchor.LEFT),          // top right, circle at its left
    Slot(0.045f, 163, 0.28f, BubbleAnchor.TOP_CENTER),  // left, circle centred above
    Slot(0.71f, 196, 0.275f, BubbleAnchor.TOP_CENTER),  // right, circle centred above
    Slot(0.436f, 250, 0.39f, BubbleAnchor.TOP_START),   // bottom, circle at its left
)

@Composable
private fun WideStage(w: Dp, face: OrbFace, bubbles: List<AreaBubble>, onOrb: () -> Unit, onBubble: (AreaBubble) -> Unit) {
    val orb = 146.dp
    Box(Modifier.fillMaxWidth().height(STAGE_HEIGHT)) {
        Satellites(w)
        LookHero(Modifier.padding(start = 24.dp).widthIn(max = w * 0.42f), tight = true)
        bubbles.take(SLOTS.size).forEachIndexed { i, b ->
            val s = SLOTS[i]
            Bubble(b, onBubble, s.anchor, Modifier.offset(x = w * s.x, y = s.y.dp).width(w * s.w))
        }
        // The orb is drawn last so its words are never covered by a bubble.
        Orb(face, orb, onOrb, Modifier.offset(x = w * 0.367f, y = 121.dp), tight = true)
    }
}

@Composable
private fun CompactStage(face: OrbFace, bubbles: List<AreaBubble>, onOrb: () -> Unit, onBubble: (AreaBubble) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = DioFreezeSpace.gutter), horizontalAlignment = Alignment.CenterHorizontally) {
        LookHero(Modifier.fillMaxWidth())
        Orb(face, 194.dp, onOrb, Modifier.padding(top = DioFreezeSpace.section))
        if (bubbles.isNotEmpty()) @OptIn(ExperimentalLayoutApi::class) FlowRow(
            Modifier.fillMaxWidth().padding(top = DioFreezeSpace.gap),
            horizontalArrangement = Arrangement.spacedBy(DioFreezeSpace.tight),
            verticalArrangement = Arrangement.spacedBy(DioFreezeSpace.tight),
            maxItemsInEachRow = 2,
        ) { bubbles.forEach { b -> Bubble(b, onBubble, BubbleAnchor.TOP_CENTER, Modifier.weight(1f)) } }
    }
}

/** The glass orb: "N Active Situations", how many need your awareness, or the calm (or honest) empty face. One button: it opens the situations list. */
@Composable
private fun Orb(face: OrbFace, size: Dp, onClick: () -> Unit, modifier: Modifier = Modifier, tight: Boolean = false) {
    val c = DioFreezeTheme.colors
    val dark = c.isDark
    Box(
        modifier.size(size).clip(CircleShape)
            .background(Brush.radialGradient(listOf(DioLookSurface.orbCentre(dark), DioLookSurface.orbEdge(dark))))
            .border(2.dp, Brush.sweepGradient(listOf(Color(0xFFF7B2C8), Color(0xFF9FE3F0), Color(0xFFC6B6F5), Color(0xFFF7B2C8))), CircleShape)
            .clickable(role = Role.Button, onClickLabel = "Open active situations", onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = face.spoken },
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = if (tight) 18.dp else 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (face.active != null) {
                Text("${face.active}", style = DioFreezeType.display.copy(fontSize = if (tight) 32.sp else 42.sp, lineHeight = if (tight) 34.sp else 44.sp, letterSpacing = (-1).sp), color = c.ink)
                Text(face.label, style = DioFreezeType.rowTitle.copy(fontSize = if (tight) 12.5.sp else 15.sp, lineHeight = if (tight) 15.sp else 20.sp), color = c.ink, textAlign = TextAlign.Center)
                val small = DioFreezeType.meta.copy(fontSize = if (tight) 10.5.sp else 12.sp, lineHeight = if (tight) 13.sp else 16.sp)
                face.line?.let { Text(it, style = small, color = c.inkSoft, textAlign = TextAlign.Center) }
                face.hedge?.let { Text(it, style = small, color = c.inkSoft, textAlign = TextAlign.Center) }
            } else {
                Text(face.label, style = DioFreezeType.rowTitle.copy(fontSize = if (tight) 13.sp else 16.sp, lineHeight = if (tight) 17.sp else 21.sp), color = c.ink, textAlign = TextAlign.Center)
            }
        }
        // The mockup's small arrow: part of the orb button, decoration (the orb says what it does).
        Box(
            Modifier.align(Alignment.BottomCenter).padding(bottom = if (tight) 9.dp else 14.dp).size(if (tight) 20.dp else 26.dp).clip(CircleShape)
                .background(c.ink.copy(alpha = 0.06f)).clearAndSetSemantics { },
            contentAlignment = Alignment.Center,
        ) { Icon(RiyoGlyphs.ChevronRight.vector, contentDescription = null, tint = c.inkSoft, modifier = Modifier.size(14.dp)) }
    }
}

/**
 * One floating area bubble: Riyo's own area glyph on its hue, the title (the area's name today; a future approved topic title
 * is this one field), the real "8h . 4 apps" line, the real app icons. One button, spoken as [AreaBubble.spoken].
 */
@Composable
private fun Bubble(b: AreaBubble, onOpen: (AreaBubble) -> Unit, anchor: BubbleAnchor, modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    // Deep hues (Dawn) in both themes so the white glyph keeps its contrast.
    val hue = DioFreezePalette.Dawn.area(b.areaId)
    val circle = 44.dp
    val cardTop = if (anchor == BubbleAnchor.LEFT) 0.dp else 32.dp
    val cardStart = when (anchor) { BubbleAnchor.LEFT -> 22.dp; BubbleAnchor.TOP_START -> 41.dp; else -> 0.dp }
    Box(modifier.clickable(role = Role.Button, onClickLabel = "Open ${b.title}") { onOpen(b) }.semantics(mergeDescendants = true) { contentDescription = b.spoken }) {
        Column(
            Modifier.fillMaxWidth().padding(top = cardTop, start = cardStart).then(lookCard(Modifier, shape = RoundedCornerShape(16.dp)))
                .padding(start = if (anchor == BubbleAnchor.LEFT) 28.dp else 10.dp, end = 8.dp, top = if (anchor == BubbleAnchor.LEFT) 6.dp else 13.dp, bottom = 5.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(b.title, style = DioFreezeType.rowTitle.copy(fontSize = 12.5.sp, lineHeight = 15.sp).dense(), color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Icon(RiyoGlyphs.ChevronRight.vector, contentDescription = null, tint = c.inkSoft, modifier = Modifier.size(13.dp))
            }
            b.line?.let { Text(it, style = DioFreezeType.meta.copy(fontSize = 11.sp, lineHeight = 13.sp).dense(), color = c.inkSoft, maxLines = 1) }
            if (b.apps.isNotEmpty()) Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                b.apps.forEach { a -> AppIcon(a.packageName, a.label, 16.dp) }
            }
        }
        val circleMod = when (anchor) {
            BubbleAnchor.LEFT -> Modifier.align(Alignment.CenterStart)
            BubbleAnchor.TOP_CENTER -> Modifier.align(Alignment.TopCenter)
            BubbleAnchor.TOP_START -> Modifier.align(Alignment.TopStart)
        }
        Box(
            circleMod.size(circle).clip(CircleShape)
                .background(Brush.linearGradient(listOf(androidx.compose.ui.graphics.lerp(hue, Color.White, 0.25f), hue)))
                .border(1.5.dp, Color.White.copy(alpha = 0.7f), CircleShape).clearAndSetSemantics { },
            contentAlignment = Alignment.Center,
        ) { Icon(dioAreaGlyph(b.areaId).vector, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp)) }
    }
}

/**
 * Small glass icons and a few soft swirls around the orb. DECORATION ONLY: they encode nothing (not a count, an app, an
 * area or a time), they are the same generic signs every time, and screen readers skip them. Wide stage only.
 */
@Composable
private fun Satellites(w: Dp) {
    val c = DioFreezeTheme.colors
    val swirl = if (c.isDark) Color(0xFF9FE3F0).copy(alpha = 0.30f) else Color.White.copy(alpha = 0.80f)
    val swirl2 = if (c.isDark) Color(0xFFC6B6F5).copy(alpha = 0.28f) else Color(0xFFB9A8F0).copy(alpha = 0.45f)
    Box(Modifier.fillMaxWidth().height(STAGE_HEIGHT).clearAndSetSemantics { }) {
        Canvas(Modifier.fillMaxWidth().height(STAGE_HEIGHT)) {
            val wpx = size.width
            fun curve(color: Color, wd: Float, vararg p: Float) {
                val path = Path().apply {
                    moveTo(wpx * p[0], p[1].dp.toPx())
                    cubicTo(wpx * p[2], p[3].dp.toPx(), wpx * p[4], p[5].dp.toPx(), wpx * p[6], p[7].dp.toPx())
                }
                drawPath(path, color, style = Stroke(wd.dp.toPx(), cap = StrokeCap.Round))
            }
            curve(swirl, 1.4f, 0.46f, 6f, 0.60f, 40f, 0.80f, 130f, 0.55f, 215f)
            curve(swirl2, 1.2f, 0.12f, 250f, 0.20f, 300f, 0.42f, 330f, 0.56f, 290f)
            curve(swirl, 1.0f, 0.96f, 230f, 0.90f, 300f, 0.72f, 330f, 0.62f, 270f)
        }
        listOf(
            Triple(0.455f, 2.dp, RiyoGlyphs.Thread), Triple(0.645f, 86.dp, RiyoGlyphs.Calendar), Triple(0.88f, 114.dp, RiyoGlyphs.Phone),
            Triple(0.75f, 152.dp, RiyoGlyphs.Personal), Triple(0.30f, 250.dp, RiyoGlyphs.Social),
            Triple(0.53f, 330.dp, RiyoGlyphs.Thread), Triple(0.07f, 290.dp, RiyoGlyphs.Phone),
        ).forEach { (fx, y, g) ->
            Box(
                lookCard(Modifier.offset(x = w * fx, y = y).size(24.dp), shape = CircleShape).clearAndSetSemantics { },
                contentAlignment = Alignment.Center,
            ) { Icon(g.vector, contentDescription = null, tint = c.energyInk, modifier = Modifier.size(13.dp)) }
        }
    }
}

// ------------------------------------------------------------------------------------------------ lists

/** "Needs Your Awareness" title with a dot when something needs the user and "View all" when there are more rows than shown. */
@Composable
internal fun LookSectionHeader(title: String, count: Int, dot: Boolean, canExpand: Boolean, expanded: Boolean, onToggle: () -> Unit, inCard: Boolean = false) {
    val c = DioFreezeTheme.colors
    val tight = normalFont() && inCard
    Row(
        Modifier.fillMaxWidth().padding(top = if (inCard) 0.dp else DioFreezeSpace.section, bottom = if (tight) 2.dp else DioFreezeSpace.tight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.CenterVertically) {
            Icon(RiyoGlyphs.Notification.vector, contentDescription = null, tint = c.energyInk, modifier = Modifier.size(if (tight) 18.dp else 22.dp))
            Spacer(Modifier.width(DioFreezeSpace.tight))
            Text(title, style = if (tight) DioFreezeType.title.copy(fontSize = 15.sp, lineHeight = 19.sp) else DioFreezeType.title, color = c.ink)
            if (dot) { Spacer(Modifier.width(6.dp)); Box(Modifier.size(7.dp).clip(CircleShape).background(c.stateNeeds).clearAndSetSemantics { }) }
            Spacer(Modifier.width(6.dp))
            Text("$count", style = DioFreezeType.meta, color = c.inkSoft)
        }
        if (canExpand) Row(
            Modifier.defaultMinSize(minHeight = if (tight) 32.dp else DioFreezeSpace.touch).clip(DioFreezeShape.pill)
                .clickable(role = Role.Button, onClickLabel = if (expanded) "Show fewer" else "View all $count", onClick = onToggle)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (expanded) DioLookCopy.SHOW_FEWER else DioLookCopy.VIEW_ALL, style = DioFreezeType.chip.copy(fontSize = if (tight) 12.sp else 13.sp), color = c.ink)
            Icon((if (expanded) RiyoGlyphs.ChevronUp else RiyoGlyphs.ChevronRight).vector, contentDescription = null, tint = c.ink, modifier = Modifier.size(16.dp))
        }
    }
}

/** The leading app icon of a row (the source app), or the band's own sign when the app is not known. */
@Composable
internal fun RowLeading(app: BubbleApp?, band: DialBand, size: Dp = 48.dp) {
    val c = DioFreezeTheme.colors
    if (app != null) { AppIcon(app.packageName, app.label, size); return }
    val t = c.tone(bandTone(band))
    Box(Modifier.size(size).clip(CircleShape).background(t.container).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Icon(RiyoGlyphs.Insight.vector, contentDescription = null, tint = t.ink, modifier = Modifier.size(size / 2))
    }
}

internal fun bandTone(b: DialBand): DioTone = when (b) {
    DialBand.NEEDS_YOU -> DioTone.NEEDS
    DialBand.ON_ITS_WAY -> DioTone.LIVE
    DialBand.SETTLED -> DioTone.SETTLED
}

/** The small band chip on a row ("Needs attention", "On its way", "Settled") and the time of its latest moment. */
@Composable
internal fun RowTrailing(band: DialBand, time: String?, inline: Boolean = false) {
    val c = DioFreezeTheme.colors
    val t = c.tone(bandTone(band))
    val chip: @Composable () -> Unit = {
        Text(
            DioLookModel.chip(band), style = DioFreezeType.meta.copy(fontSize = 11.sp, lineHeight = 14.sp).dense(), color = t.ink, maxLines = 1,
            modifier = Modifier.clip(DioFreezeShape.pill).background(t.container).padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
    if (inline) {
        // Large font: the chip and the time sit under the row's own lines so the words keep their width.
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            chip()
            if (time != null) Text(time, style = DioFreezeType.meta, color = c.inkSoft, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
        }
    } else Column(horizontalAlignment = Alignment.End) {
        chip()
        if (time != null) Text(time, style = DioFreezeType.meta.copy(fontSize = 11.sp, lineHeight = 14.sp).dense(), color = c.inkSoft, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
    }
}

/** "What's Changing": real changes as small cards, three across (a sideways row at a large font), with "View all". */
@Composable
internal fun LookChanges(changes: List<DioChange>, now: Long, zone: ZoneId, onOpen: (DioChange) -> Unit, onViewAll: () -> Unit) {
    val c = DioFreezeTheme.colors
    val large = !normalFont()
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(top = if (large) DioFreezeSpace.section else 6.dp, bottom = if (large) DioFreezeSpace.tight else 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.CenterVertically) {
                Icon(RiyoGlyphs.Trend.vector, contentDescription = null, tint = c.energyInk, modifier = Modifier.size(if (large) 22.dp else 18.dp))
                Spacer(Modifier.width(DioFreezeSpace.tight))
                Text(DioLookCopy.CHANGING, style = if (large) DioFreezeType.title else DioFreezeType.title.copy(fontSize = 15.sp, lineHeight = 19.sp), color = c.ink)
            }
            Row(
                Modifier.defaultMinSize(minHeight = if (large) DioFreezeSpace.touch else 28.dp).clip(DioFreezeShape.pill)
                    .clickable(role = Role.Button, onClickLabel = "View all changes", onClick = onViewAll).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(DioLookCopy.VIEW_ALL, style = DioFreezeType.chip.copy(fontSize = if (large) 13.sp else 12.sp), color = c.ink)
                Icon(RiyoGlyphs.ChevronRight.vector, contentDescription = null, tint = c.ink, modifier = Modifier.size(16.dp))
            }
        }
        val rowMod = if (large) Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()) else Modifier.fillMaxWidth().height(IntrinsicSize.Max)
        Row(rowMod, horizontalArrangement = Arrangement.spacedBy(DioFreezeSpace.tight)) {
            changes.forEach { ch ->
                val label = DioChangeStyle.label(ch.type)
                val tone = c.tone(DioChangeStyle.tone(ch.type))
                Column(
                    lookCard(if (large) Modifier.width(200.dp) else Modifier.weight(1f).fillMaxHeight(), shape = RoundedCornerShape(16.dp))
                        .clickable(role = Role.Button, onClickLabel = "Open ${ch.title}") { onOpen(ch) }
                        .semantics(mergeDescendants = true) { contentDescription = "$label: ${ch.title}. ${ch.line}. ${DioTime.point(ch.at, now, zone)}." }
                        .padding(if (large) 10.dp else 7.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ChangeSign(ch.type, diameter = if (large) 30.dp else 22.dp)
                        Spacer(Modifier.weight(1f))
                        Text(DioTime.ago(ch.at, now, zone), style = DioFreezeType.meta.copy(fontSize = 10.5.sp, lineHeight = 13.sp).dense(), color = c.inkSoft, maxLines = 1)
                    }
                    Text(ch.title, style = DioFreezeType.rowTitle.copy(fontSize = 12.sp, lineHeight = 15.sp).dense(), color = c.ink, maxLines = if (large) 2 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                    Text(label, style = DioFreezeType.meta.copy(fontSize = 10.5.sp, lineHeight = 13.sp).dense(), color = tone.ink, maxLines = if (large) 2 else 1, overflow = TextOverflow.Ellipsis)
                    Text(ch.line, style = DioFreezeType.meta.copy(fontSize = 10.5.sp, lineHeight = 13.sp).dense(), color = c.inkSoft, maxLines = if (large) 2 else 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (!large) repeat(3 - changes.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
