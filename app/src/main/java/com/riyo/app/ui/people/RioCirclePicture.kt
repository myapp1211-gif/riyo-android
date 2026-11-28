package com.riyo.app.ui.people

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.rio.CircleCaption
import com.riyo.app.domain.rio.RioCircle
import com.riyo.app.domain.rio.RioCircleLayout
import com.riyo.app.domain.rio.RioCircleMarks
import com.riyo.app.ui.theme.RioCircleTones

/*
 * Signed RIO Amendment A: the RIO Circle card, drawn as the owner's approved R5 picture (rio_circle_picture_r5_1127, approved by
 * name, L2498 item 3), in R5's exact values (Master's recorded Q12 answer (b) for the build; plan R4 section 8a): every colour in
 * this file comes from RioCircleTones, set explicitly on every part, so nothing comes in through a shared button or an inherited
 * text colour (builder condition R4-L4 (iii)). The light or dark flag is given by the caller. Geometry in dp, 1:1 with R5's px:
 * the picture 366 x 342, place centres 1 (58, 75), 2 (183, 42), 3 (308, 75), 4 (121, 139), 5 (245, 139), 6 (183, 212); the arcs
 * centred on the emblem at (183, 292), radii 80, 165 and 250, sweep +/-43 degrees, stroke 10, round ends; on a narrower screen the
 * whole picture scales by one factor. This file draws the card only (its picture, move mode and RIO-01-NC states); the
 * more-than-six list, every other circles screen and the page around the card take the app's colours (RioCircles.kt).
 *
 * Nothing here is placed, sized or coloured by anything about a circle: every mark, edge, arc and person mark is the same for
 * every circle (A (9)); there is no count, halo, glow, pulse or motion (A (7), A (15)).
 */

/** The card's colours for one theme, every one from [RioCircleTones] (29 values; Q12 (b)). */
@Immutable
internal class CircleCardTones(val dark: Boolean) {
    val card = if (dark) RioCircleTones.cardDark else RioCircleTones.cardLight
    val heroTop = if (dark) RioCircleTones.heroTopDark else RioCircleTones.heroTopLight
    val edge = if (dark) RioCircleTones.edgeDark else RioCircleTones.edgeLight
    val outlineStrong = if (dark) RioCircleTones.outlineStrongDark else RioCircleTones.outlineStrongLight
    val canvas = if (dark) RioCircleTones.canvasDark else RioCircleTones.canvasLight
    val avatar = if (dark) RioCircleTones.avatarDark else RioCircleTones.avatarLight
    val t1 = if (dark) RioCircleTones.t1Dark else RioCircleTones.t1Light
    val t2 = if (dark) RioCircleTones.t2Dark else RioCircleTones.t2Light
    val brand = if (dark) RioCircleTones.brandDark else RioCircleTones.brandLight
    val onBrand = if (dark) RioCircleTones.onBrandDark else RioCircleTones.onBrandLight
    val tintAccent = if (dark) RioCircleTones.tintAccentDark else RioCircleTones.tintAccentLight
    val muted = if (dark) RioCircleTones.mutedDark else RioCircleTones.mutedLight
    val arc = if (dark) RioCircleTones.arcDark else RioCircleTones.arcLight
    /** R5 `--shadow` (light only; dark draws none). */
    val cardShadows: List<CssShadow> = if (dark) emptyList() else listOf(
        CssShadow(RioCircleTones.cardShadowNearLight, dy = 1.dp, blur = 3.dp), CssShadow(RioCircleTones.cardShadowFarLight, dy = 4.dp, blur = 14.dp))
    /** R5 `.cm .cd` (light only). */
    val markShadows: List<CssShadow> = if (dark) emptyList() else listOf(CssShadow(RioCircleTones.markShadowLight, dy = 1.dp, blur = 2.dp))
}

/** One CSS box-shadow layer: no x offset or spread (R5 uses none). */
@Immutable
internal data class CssShadow(val color: Color, val dy: Dp, val blur: Dp)

/** Test tags (no words). */
internal fun circleMarkTag(uid: String) = "rio-circle-mark-$uid"
internal fun freePlaceTag(place: Int) = "rio-circle-free-$place"
internal const val CIRCLE_PICTURE_TAG = "rio-circle-picture"
internal const val CIRCLE_EMBLEM_TAG = "rio-circle-emblem"
internal const val SHOW_LIST_DRAWN_TAG = "rio-circle-show-list-drawn"
internal const val MAKE_CIRCLE_DRAWN_TAG = "rio-circle-make-drawn"
internal const val MOVE_CANCEL_DRAWN_TAG = "rio-circle-cancel-drawn"
internal const val MOVE_DONE_DRAWN_TAG = "rio-circle-done-drawn"

private const val PICTURE_W = 366f
private const val PICTURE_H = 342f
private val EMBLEM_CENTRE = Offset(183f, 292f)
/** R5's place centres, by place number. */
private val PLACE_CENTRES: Map<Int, Offset> = mapOf(1 to Offset(58f, 75f), 2 to Offset(183f, 42f), 3 to Offset(308f, 75f),
    4 to Offset(121f, 139f), 5 to Offset(245f, 139f), 6 to Offset(183f, 212f))
private val ARC_RADII = listOf(80f, 165f, 250f)
private const val ARC_HALF_SWEEP = 43f
private val MARK = 58.dp

/**
 * The RIO Circle card (RIO-01, and RIO-07 in move mode) for one to six circles. [moving]: the circle being moved (move mode);
 * [target]: the free place you tapped, shown as where the circle would go until Done saves it or Cancel drops it.
 */
@Composable
internal fun RioCircleCard(
    dark: Boolean,
    circles: List<RioCircle>,
    shownOf: (RioCircle) -> List<Person>,
    moving: RioCircle?,
    target: Int?,
    onOpen: (RioCircle) -> Unit,
    onShowList: () -> Unit,
    onFreePlace: (Int) -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = remember(dark) { CircleCardTones(dark) }
    // While moving, the picture shows where the circle would go; nothing is stored until Done.
    val shownCircles = if (moving != null && target != null) circles.map { if (it.uid == moving.uid) it.copy(place = target) else it } else circles
    val placed = RioCircleLayout.placed(shownCircles)
    val free = if (moving != null) RioCircleLayout.freePlaces(shownCircles) else emptyList()
    val placedByYou = RioCircleLayout.caption(circles) == CircleCaption.WHERE_YOU_PUT_THEM
    val names = RioCircleLayout.aToZ(circles).map { it.name }
    CircleCardFrame(t, modifier) {
        if (moving != null) MoveBar(t, moving.name)
        // The marks are written A to Z, whatever their places (focus order, R5 ACCESSIBILITY section 1), then the free places.
        val slots = ArrayList<PictureSlot>()
        var next = 0
        RioCircleLayout.aToZ(circles).forEach { c ->
            val entry = placed.entries.firstOrNull { it.value.uid == c.uid } ?: return@forEach
            val shown = entry.value
            val order = next++
            slots += PictureSlot(PLACE_CENTRES.getValue(entry.key)) {
                CircleMarkSlot(t, shown, RioCircleMarks.of(shownOf(shown)), ringed = shown.uid == moving?.uid, order = order) { onOpen(c) }
            }
        }
        free.forEach { place ->
            val order = next++
            slots += PictureSlot(PLACE_CENTRES.getValue(place)) { FreePlaceSlot(t, place, order = order) { onFreePlace(place) } }
        }
        PicturePane(t, RioCircleWords.group(names, placedByYou), slots)
        val caption = when {
            moving != null -> RioCircleWords.MOVE_BAR_LINE
            placedByYou -> RioCircleWords.PLACED_WHERE_YOU_PUT_THEM
            else -> RioCircleWords.PLACED_A_TO_Z
        }
        CaptionRow(t, caption, showList = if (moving == null) onShowList else null)
        if (moving != null) {
            // R4-L2: Cancel and Done in their own row below the caption, as R5 draws them (margin 4 14 12, gap 10), equal halves across
            // the card (R5 `.btns .btn{flex:1}`; M-7). Each tap area is 48 tall around its 44-tall drawn button, so the row's own padding
            // gives up the 2 dp above and below (R4, R3-L6).
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CardButton(RioCircleWords.CANCEL, ground = t.muted, ink = t.t1, drawnTag = MOVE_CANCEL_DRAWN_TAG, onClick = onCancel, modifier = Modifier.weight(1f))
                CardButton(RioCircleWords.DONE, ground = t.brand, ink = t.onBrand, drawnTag = MOVE_DONE_DRAWN_TAG, onClick = onDone, modifier = Modifier.weight(1f))
            }
        }
    }
}

/**
 * RIO-01-NC as R4.3 draws it: people but no circle. The same card holding only the emblem, drawn alone at 56 with no ground
 * disc, no "RIO Circle" label and no arcs, hidden from screen readers, and "Make a circle" (R4.3's secondary button, `muted`
 * ground with `t1` words and plus).
 */
@Composable
internal fun RioCircleEmptyCard(dark: Boolean, onMakeCircle: () -> Unit, modifier: Modifier = Modifier) {
    val t = remember(dark) { CircleCardTones(dark) }
    CircleCardFrame(t, modifier) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(24.dp))
            Canvas(Modifier.size(56.dp).testTag(CIRCLE_EMBLEM_TAG).clearAndSetSemantics { }) { drawEmblem(t, center, scale = 1.4f) }
            // 16 to the button as drawn; its 48 tap area takes 2 of them (and 2 of the 12 below).
            Spacer(Modifier.height(14.dp))
            CardButton(RioCircleWords.MAKE_A_CIRCLE, ground = t.muted, ink = t.t1, drawnTag = MAKE_CIRCLE_DRAWN_TAG, plus = true, onClick = onMakeCircle)
            Spacer(Modifier.height(10.dp))
        }
    }
}

/** R5 `.heroCard`: 12 from the screen's edges, 24 corners, a 1 hairline edge, the top tone to the card tone at 70 %, R5's shadow. */
@Composable
private fun CircleCardFrame(t: CircleCardTones, modifier: Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    // Every word in the card names its colour; this content colour only reaches a press ripple.
    CompositionLocalProvider(LocalContentColor provides t.t1) {
        Column(modifier.heroBleed().fillMaxWidth().cssShadows(t.cardShadows, 24.dp, t.card).clip(shape)
            .background(Brush.verticalGradient(0f to t.heroTop, 0.7f to t.card, 1f to t.card)).border(1.dp, t.edge, shape)) { content() }
    }
}

/**
 * R5 draws the card 12 from each edge; the Rio tab's list keeps the app's 20. The card takes 8 more on each side so it sits where
 * R5 puts it. R5 also draws it 10 below the page head, where the Rio tab's list spaces its items 16 apart: the card is drawn 6
 * higher and takes 6 less room, so it sits 10 below the item above it and the next item still follows its foot by 16 (L-8).
 * Nothing else on the page moves.
 */
private fun Modifier.heroBleed(): Modifier = layout { measurable, constraints ->
    if (!constraints.hasBoundedWidth) {
        val p = measurable.measure(constraints)
        return@layout layout(p.width, p.height) { p.place(0, 0) }
    }
    val extra = 16.dp.roundToPx()
    val lift = 6.dp.roundToPx()
    val wide = constraints.maxWidth + extra
    val p = measurable.measure(constraints.copy(minWidth = wide, maxWidth = wide))
    layout(constraints.maxWidth, (p.height - lift).coerceAtLeast(0)) { p.place(-extra / 2, -lift) }
}

/** R5 `.movebar`: the info glyph and "Moving {circle}. Tap a free place." on the `tintAccent` ground. */
@Composable
private fun MoveBar(t: CircleCardTones, circle: String) {
    Row(Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(t.tintAccent)
        .padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CircleStrokeGlyph(CircleGlyphs.INFO, t.t1, Modifier.size(20.dp))
        Text(RioCircleWords.moving(circle), Modifier.weight(1f), style = cardText(14, 20, FontWeight.Bold, t.t1))
    }
}

/**
 * The 366 x 342 picture: the arcs, the emblem on its ground disc, the "RIO Circle" label, and the [slots] placed by their centres.
 * One spoken group (W-C05 / W-C06); on a narrower screen everything inside scales by one factor (the density), so the drawing
 * and its spacing stay R5's.
 */
@Composable
private fun PicturePane(t: CircleCardTones, groupLabel: String, slots: List<PictureSlot>) {
    BoxWithConstraints(Modifier.fillMaxWidth().semantics { contentDescription = groupLabel; isTraversalGroup = true }.testTag(CIRCLE_PICTURE_TAG),
        contentAlignment = Alignment.TopCenter) {
        val s = minOf(1f, maxWidth.value / PICTURE_W)
        val outer = LocalDensity.current
        Box(Modifier.size((PICTURE_W * s).dp, (PICTURE_H * s).dp)) {
            CompositionLocalProvider(LocalDensity provides Density(outer.density * s, outer.fontScale)) {
                Layout(content = {
                    Canvas(Modifier.size(PICTURE_W.dp, PICTURE_H.dp).clearAndSetSemantics { }) { drawArcsAndEmblem(t) }
                    // "RIO Circle" under the emblem, its top at 316, on a card-tone pill (R5 `.centreLbl`).
                    Text(RioCircleWords.RIO_CIRCLE, Modifier.clip(CircleShape).background(t.card).padding(horizontal = 8.dp, vertical = 1.dp),
                        style = cardText(14, 18, FontWeight.ExtraBold, t.t1))
                    slots.forEach { it.content() }
                }, modifier = Modifier.size(PICTURE_W.dp, PICTURE_H.dp)) { measurables, constraints ->
                    val loose = constraints.copy(minWidth = 0, minHeight = 0)
                    val placeables = measurables.map { it.measure(loose) }
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeables[0].place(0, 0)
                        placeables[1].place(183.dp.roundToPx() - placeables[1].width / 2, 316.dp.roundToPx())
                        placeables.drop(2).forEachIndexed { i, p ->
                            val a = slots.getOrNull(i)?.centre ?: return@forEachIndexed
                            // A mark's centre is its place; its 58 round mark is the top of the slot (R5 `translate(-50%, -29px)`).
                            p.place(a.x.dp.roundToPx() - p.width / 2, (a.y.dp - MARK / 2).roundToPx())
                        }
                    }
                }
            }
        }
    }
}

/** One thing placed in the picture by its centre (a circle mark or a free place), in the order it is written. */
private class PictureSlot(val centre: Offset, val content: @Composable () -> Unit)

/**
 * One circle mark (R5 `.cm`): the 58 round mark (the card tone, a 1.5 `outlineStrong` edge, R5's light shadow) with the first two
 * shown members' initials and the plain "+", and the name under it, 13 extra bold, 3 below, on one line at most 96 wide, cut with
 * an ellipsis (Q11 (a)). One button, spoken W-C07 to W-C10. The tap area is the mark's 58 width and the slot's full height
 * (R5 ACCESSIBILITY section 4: each tap area kept to its own mark), so a long name never overlaps another circle's tap area.
 */
@Composable
private fun CircleMarkSlot(t: CircleCardTones, circle: RioCircle, marks: RioCircleMarks, ringed: Boolean, order: Int, onTap: () -> Unit) {
    val spoken = RioCircleWords.mark(circle.name, marks.first.map { it.name }, marks.more)
    Box(Modifier.width(MARK).testTag(circleMarkTag(circle.uid)).clearAndSetSemantics {
        contentDescription = spoken; role = Role.Button; traversalIndex = order.toFloat(); onClick { onTap(); true }
    }) {
        Column(Modifier.width(MARK).clickable(onClick = onTap), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(MARK)
                .drawBehind { if (ringed) drawCircle(t.brand, radius = size.minDimension / 2 + 3.dp.toPx()) }
                .cssShadows(if (ringed) emptyList() else t.markShadows, MARK / 2, t.card).clip(CircleShape).background(t.card).border(1.5.dp, t.outlineStrong, CircleShape),
                contentAlignment = Alignment.Center) {
                Row(horizontalArrangement = Arrangement.spacedBy(1.dp), verticalAlignment = Alignment.CenterVertically) {
                    marks.first.forEach { p -> PersonToken(t, p.initial) }
                    if (marks.more) Text(RioCircleWords.PLUS, Modifier.padding(start = 1.dp), style = cardText(14, 14, FontWeight.ExtraBold, t.brand))
                }
            }
            Text(circle.name, Modifier.padding(top = 3.dp).wrapContentWidth(unbounded = true).widthIn(max = 96.dp), maxLines = 1,
                overflow = TextOverflow.Ellipsis, softWrap = false, style = cardText(13, 16, FontWeight.ExtraBold, t.t1))
        }
    }
}

/** A 19 round person mark with an initial only (RIO-Q04: initials first, drawings later). */
@Composable
private fun PersonToken(t: CircleCardTones, initial: String) {
    Box(Modifier.size(19.dp).clip(CircleShape).background(t.avatar), contentAlignment = Alignment.Center) {
        Text(initial, style = cardText(13, 19, FontWeight.ExtraBold, t.t1), maxLines = 1)
    }
}

/** A free place in move mode (R5 `.cm.free`): a round place the size of a mark, a 2 dotted edge, the canvas fill, "Free place". */
@Composable
private fun FreePlaceSlot(t: CircleCardTones, place: Int, order: Int, onTap: () -> Unit) {
    Box(Modifier.width(MARK).testTag(freePlaceTag(place)).clearAndSetSemantics {
        contentDescription = RioCircleWords.FREE_PLACE; role = Role.Button; traversalIndex = order.toFloat(); onClick { onTap(); true }
    }) {
        Column(Modifier.width(MARK).clickable(onClick = onTap), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(MARK).clip(CircleShape).background(t.canvas).drawBehind {
                val w = 2.dp.toPx()
                drawCircle(t.outlineStrong, radius = size.minDimension / 2 - w / 2,
                    style = Stroke(width = w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(w, w))))
            })
            Text(RioCircleWords.FREE_PLACE, Modifier.padding(top = 3.dp).wrapContentWidth(unbounded = true), maxLines = 1, softWrap = false,
                style = cardText(13, 16, FontWeight.Bold, t.t2))
        }
    }
}

/** R5 `.herocap`: the caption, and "Show as a list" (R5 `.lnk`, 44 tall as drawn, in a 48 tap area) outside move mode. */
@Composable
private fun CaptionRow(t: CircleCardTones, caption: String, showList: (() -> Unit)?) {
    // 4 above and below as drawn; beside the link's 48 tap area the row gives up 2 of each.
    val v = if (showList != null) 2.dp else 4.dp
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = v), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(caption, Modifier.weight(1f), style = cardText(13, 18, FontWeight.Normal, t.t2))
        if (showList != null) {
            val interaction = remember { MutableInteractionSource() }
            Box(Modifier.heightIn(min = 48.dp).clickable(interaction, indication = null, role = Role.Button, onClick = showList),
                contentAlignment = Alignment.Center) {
                Box(Modifier.height(44.dp).testTag(SHOW_LIST_DRAWN_TAG).indication(interaction, LocalIndication.current), contentAlignment = Alignment.Center) {
                    Text(RioCircleWords.SHOW_AS_A_LIST, style = cardText(14, 20, FontWeight.Bold, t.brand), maxLines = 1)
                }
            }
        }
    }
}

/**
 * R5's `.btn.sm`: fully round, 44 tall as drawn, 15 text at weight 700, 18 side padding; [plus]: R4.3's 18 plus icon, 2.2 stroke,
 * 8 before the words, in the words' colour (R4-L4 (i), currentColor). The tap area is at least 48 x 48 around it; the look is unchanged.
 * Given a width through [modifier] (move mode's equal halves, M-7), the drawn button fills it with the words centred.
 */
@Composable
private fun CardButton(words: String, ground: Color, ink: Color, drawnTag: String, plus: Boolean = false, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val filling = modifier != Modifier
    Box(modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).clickable(interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center) {
        Row((if (filling) Modifier.fillMaxWidth() else Modifier).height(44.dp).testTag(drawnTag).clip(CircleShape).background(ground)
            .indication(interaction, LocalIndication.current).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            if (plus) CircleStrokeGlyph(CircleGlyphs.PLUS, ink, Modifier.size(18.dp))
            Text(words, style = cardText(15, 20, FontWeight.Bold, ink), maxLines = 1)
        }
    }
}

/** The card's one text style: the app's type, with R5's size, line height and weight, and the colour named. */
@Composable
private fun cardText(size: Int, lineHeight: Int, weight: FontWeight, color: Color): TextStyle =
    MaterialTheme.typography.labelLarge.copy(fontSize = size.sp, lineHeight = lineHeight.sp, fontWeight = weight, color = color, letterSpacing = 0.sp)

// ------------------------------------------------------------------ drawing

/** The three arcs, the emblem's radius-21 ground disc (the card tone) and the 36 emblem (R5 `svg.arcs`). */
private fun DrawScope.drawArcsAndEmblem(t: CircleCardTones) {
    val u = size.width / PICTURE_W
    val c = Offset(EMBLEM_CENTRE.x * u, EMBLEM_CENTRE.y * u)
    ARC_RADII.forEach { r0 ->
        val r = r0 * u
        drawArc(t.arc, startAngle = 270f - ARC_HALF_SWEEP, sweepAngle = 2 * ARC_HALF_SWEEP, useCenter = false,
            topLeft = Offset(c.x - r, c.y - r), size = Size(2 * r, 2 * r), style = Stroke(width = 10f * u, cap = StrokeCap.Round))
    }
    drawCircle(t.card, radius = 21f * u, center = c)
    drawEmblem(t, c, scale = 0.9f)
}

/**
 * The Rio emblem (RIO-ART-12): the 40-unit drawing, a `brand` disc of radius 18 with an `onBrand` ring of radius 8.6 and stroke
 * 2.6 and an `onBrand` centre dot of radius 3, at [scale] dp per unit (0.9 in the picture's 36 box, 1.4 in RIO-01-NC's 56).
 */
private fun DrawScope.drawEmblem(t: CircleCardTones, centre: Offset, scale: Float) {
    val k = scale * density
    drawCircle(t.brand, radius = 18f * k, center = centre)
    drawCircle(t.onBrand, radius = 8.6f * k, center = centre, style = Stroke(width = 2.6f * k))
    drawCircle(t.onBrand, radius = 3f * k, center = centre)
}

/**
 * R5's CSS box-shadows, drawn under a round-cornered shape with Android's own blurred shadow layer. CSS blur B is a Gaussian of
 * sigma B/2; Android's layer radius r gives sigma 0.57735 r + 0.5, so r = (B/2 - 0.5) / 0.57735. [fill] is the shape's own tone
 * (covered by the shape itself). Light only; dark passes no layers.
 */
private fun Modifier.cssShadows(layers: List<CssShadow>, corner: Dp, fill: Color): Modifier =
    if (layers.isEmpty()) this else drawBehind {
        val r = corner.toPx()
        layers.forEach { s ->
            drawIntoCanvas { canvas ->
                val paint = Paint()
                val fp = paint.asFrameworkPaint()
                fp.isAntiAlias = true
                fp.color = fill.toArgb()
                val radius = ((s.blur.toPx() / 2f - 0.5f) / 0.57735f).coerceAtLeast(0.1f)
                fp.setShadowLayer(radius, 0f, s.dy.toPx(), s.color.toArgb())
                canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, fp)
            }
        }
    }

/** R4.3's stroke glyphs (24-unit drawings), drawn in the colour given. */
internal enum class CircleGlyphs(val paths: List<String>, val stroke: Float, val dots: List<Triple<Float, Float, Float>> = emptyList()) {
    /** R5's move bar and R4.3's notices: a circle with an "i". */
    INFO(listOf("M20.5 12a8.5 8.5 0 1 1-17 0a8.5 8.5 0 1 1 17 0", "M12 11v5.5M12 7.8v.4"), 1.75f),
    /** "Make a circle"'s plus (R4.3 `stroke-width 2.2`). */
    PLUS(listOf("M12 5v14M5 12h14"), 2.2f),
    /** R4.3's circle tile on RIO-05 and RIO-06: three arcs and a dot. */
    CIRCLES(listOf("M3.8 10.2a11.6 11.6 0 0 1 16.4 0", "M6.9 13.4a7.2 7.2 0 0 1 10.2 0", "M9.9 16.5a3 3 0 0 1 4.2 0"), 1.75f, listOf(Triple(12f, 19.6f, 1.3f))),
}

/** Draws [glyph] in [color], round ends and joins, scaled from its 24-unit box; hidden from screen readers. */
@Composable
internal fun CircleStrokeGlyph(glyph: CircleGlyphs, color: Color, modifier: Modifier) {
    val paths = remember(glyph) { glyph.paths.map { PathParser().parsePathString(it).toPath() } }
    Canvas(modifier.clearAndSetSemantics { }) {
        val k = size.minDimension / 24f
        scale(k, k, pivot = Offset.Zero) {
            paths.forEach { drawPath(it, color, style = Stroke(width = glyph.stroke, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)) }
            glyph.dots.forEach { (x, y, r) -> drawCircle(color, radius = r, center = Offset(x, y)) }
        }
    }
}
