package com.riyo.app.ui.lio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riyo.app.ui.design.riyoCardShadow
import com.riyo.app.ui.design.riyoPressable
import com.riyo.app.ui.design.Layer
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.Role
import com.riyo.app.ui.theme.RiyoTheme

/**
 * The Earth & Terracotta look inside Lio's screens (G3 designs approved by name, 27 Nov 2026; OD-17 "Shared terracotta"; the
 * owner's O-07 answer "New look inside Lio"). Lio-scoped semantic tokens, light and dark, taken from the approved designs; the
 * rest of the app, and today's bottom bar, are unchanged. Every text pair here was measured at G3 (ACCESSIBILITY.md section 2).
 */
@Immutable
data class LioLookColors(
    val page: Color, val card: Color, val cardEdge: Color, val tile: Color, val ink: Color, val text: Color, val text2: Color, val text3: Color,
    val fillTop: Color, val fillBottom: Color, val link: Color, val icon: Color, val well: Color, val danger: Color, val accent: Color,
    val outline: Color, val track: Color, val divider: Color, val dark: Boolean,
)

internal val LioLight = LioLookColors(
    page = Color(0xFFFCF1E5), card = Color(0xFFFFF9F2), cardEdge = Color(0xFFF1DCC8), tile = Color(0xFFFEF4E8), ink = Color(0xFF5A1A0C),
    text = Color(0xFF2E1A10), text2 = Color(0xFF6E5547), text3 = Color(0xFF7E6656), fillTop = Color(0xFFA65A40), fillBottom = Color(0xFF8C4A33),
    link = Color(0xFF8A4418), icon = Color(0xFF9B4C0D), well = Color(0xFFFBE6D0), danger = Color(0xFFB82A25), accent = Color(0xFFB96F55),
    outline = Color(0xFFC9A58A), track = Color(0xFFE8E4DF), divider = Color(0xFFF0E0D0), dark = false,
)

internal val LioDark = LioLookColors(
    page = Color(0xFF1B1310), card = Color(0xFF271C16), cardEdge = Color(0xFF3A2A20), tile = Color(0xFF2C2019), ink = Color(0xFFF4C9A6),
    text = Color(0xFFF3E7DC), text2 = Color(0xFFC4AE9C), text3 = Color(0xFFA38C7A), fillTop = Color(0xFFA65A40), fillBottom = Color(0xFF8C4A33),
    link = Color(0xFFE3A574), icon = Color(0xFFE3A574), well = Color(0xFF3A2A1F), danger = Color(0xFFFF8A80), accent = Color(0xFFC27150),
    outline = Color(0xFF6A5040), track = Color(0xFF4A3C33), divider = Color(0xFF3A2A20), dark = true,
)

/** Lio's look for the current light or dark theme. */
@Composable
internal fun lioLook(): LioLookColors = if (RiyoTheme.colors.isDark) LioDark else LioLight

internal val LioFill: (LioLookColors) -> Brush = { l -> Brush.verticalGradient(listOf(l.fillTop, l.fillBottom)) }

/** Line icons, drawn for Riyo on its own 24-unit grid (round caps, one stroke), in the style of the approved designs. */
internal object LioIcons {
    private fun line(name: String, vararg d: String) = RiyoGlyph("lio.$name", d.map { Layer(Role.LINE, it, 1.75f) })
    private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r} ${cy}A$r $r 0 1 0 ${cx + r} ${cy}A$r $r 0 1 0 ${cx - r} ${cy}Z"
    private const val STAR = "M12 3.2L14.6 8.7L20.6 9.4L16.2 13.5L17.4 19.4L12 16.5L6.6 19.4L7.8 13.5L3.4 9.4L9.4 8.7Z"
    private const val FOLDER = "M3.5 7A1.5 1.5 0 0 1 5 5.5H9.2L11 7.5H19A1.5 1.5 0 0 1 20.5 9V17.5A1.5 1.5 0 0 1 19 19H5A1.5 1.5 0 0 1 3.5 17.5Z"
    private const val CAL = "M5 6.5H19A1.5 1.5 0 0 1 20.5 8V18.5A1.5 1.5 0 0 1 19 20H5A1.5 1.5 0 0 1 3.5 18.5V8A1.5 1.5 0 0 1 5 6.5Z"

    val Star = line("star", STAR)
    val StarFilled = RiyoGlyph("lio.star_filled", listOf(Layer(Role.DETAIL, STAR), Layer(Role.LINE, STAR, 1.75f)))
    val Folder = line("folder", FOLDER)
    val FolderPlus = line("folder_plus", FOLDER, "M12 10.5V16M9.25 13.25H14.75")
    val Plus = line("plus", "M12 5V19M5 12H19")
    val CircleMinus = line("circle_minus", circle(12f, 12f, 8.5f), "M8.5 12H15.5")
    val CirclePlus = line("circle_plus", circle(12f, 12f, 8.5f), "M12 8.5V15.5M8.5 12H15.5")
    val Sparkle = line("sparkle", "M12 3.5C12.6 8.6 15.4 11.4 20.5 12C15.4 12.6 12.6 15.4 12 20.5C11.4 15.4 8.6 12.6 3.5 12C8.6 11.4 11.4 8.6 12 3.5Z")
    val Calendar = line("calendar", CAL, "M3.5 10.5H20.5M8 4V8M16 4V8")
    val CalendarRange = line("calendar_range", CAL, "M3.5 10.5H20.5M8 4V8M16 4V8M7.5 14H11M13 16.5H16.5")
    val Globe = line("globe", circle(12f, 12f, 8.5f), "M3.5 12H20.5", "M12 3.5C14.4 6 14.4 18 12 20.5C9.6 18 9.6 6 12 3.5Z")
    /** v1.1 Moments bundle: send a postcard (a paper plane). */
    val Send = line("send", "M20.5 3.5L3.5 10.5L10.5 13.5L13.5 20.5Z", "M20.5 3.5L10.5 13.5")
    /** v1.1 Moments bundle: a Moment's photo (a frame, a hill, the sun). */
    val Photo = line("photo", "M5 4.5H19A1.5 1.5 0 0 1 20.5 6V18A1.5 1.5 0 0 1 19 19.5H5A1.5 1.5 0 0 1 3.5 18V6A1.5 1.5 0 0 1 5 4.5Z",
        "M3.5 16L8.5 11L13 15.5L15.5 13L20.5 18", circle(15.5f, 8.5f, 1.6f))
    val Book = line("book", "M12 7C10.3 5.7 7.8 5 4 5V18C7.8 18 10.3 18.7 12 20C13.7 18.7 16.2 18 20 18V5C16.2 5 13.7 5.7 12 7Z", "M12 7V20")
    val Close = line("close", "M6.5 6.5L17.5 17.5M17.5 6.5L6.5 17.5")
    val Undo = line("undo", "M9 14L4.5 9.5L9 5", "M4.5 9.5H14.5A5 5 0 0 1 14.5 19.5H11")
    val Trash = line("trash", "M4.5 7H19.5M9.5 7V4.5H14.5V7M6.5 7L7.5 20H16.5L17.5 7", "M10 11V16M14 11V16")
    val Pencil = line("pencil", "M15.5 4.5L19.5 8.5L8.5 19.5H4.5V15.5Z", "M13.5 6.5L17.5 10.5")
    val Chart = line("chart", "M4 4.5V19.5H20", "M7.5 15L11 11L13.5 13.5L18 8.5")
    val Grip = RiyoGlyph("lio.grip", listOf(9f, 15f).flatMap { x -> listOf(7f, 12f, 17f).map { y -> Layer(Role.DOT, circle(x, y, 1.3f)) } })
    val Check = RiyoGlyphs.Check
    val Chevron = RiyoGlyphs.ChevronRight
    val Back = RiyoGlyphs.Back
    val More = RiyoGlyphs.More
}

/** A line icon, tinted; decorative unless the control around it names it. */
@Composable
internal fun LioIcon(glyph: RiyoGlyph, tint: Color, size: Dp = 20.dp) =
    Icon(glyph.vector, contentDescription = null, tint = tint, modifier = Modifier.size(size))

/** The icon well of a row (38 dp, 12 dp corners). [filled] is the terracotta well of "Log a moment" and the finished period. */
@Composable
internal fun LioWell(glyph: RiyoGlyph, filled: Boolean = false, outlined: Boolean = false) {
    val l = lioLook()
    val shape = RoundedCornerShape(12.dp)
    Box(Modifier.size(38.dp).clip(shape).then(
        when {
            filled -> Modifier.background(LioFill(l))
            outlined -> Modifier.border(1.5.dp, l.outline, shape)
            else -> Modifier.background(l.well)
        }), contentAlignment = Alignment.Center) {
        LioIcon(glyph, if (filled) Color.White else if (outlined) l.text2 else l.icon, 22.dp) // Look 2 C-9 (E-14): icon 22
    }
}

/**
 * A card: 16 dp corners, a hairline edge (Lio's cardEdge, E-04, kept). Rows inside are separated by a hairline divider. Look 2
 * (plan R5 C-9; OC-31 (a), D-14): the two-layer shadow in brown, drawn behind the clip; the clip stays because rows' pressed fills
 * reach the corners (plan R5 section 3.5 rule 2).
 */
@Composable
internal fun LioCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val l = lioLook()
    val shape = RoundedCornerShape(16.dp)
    Column(modifier.fillMaxWidth().riyoCardShadow(shape, com.riyo.app.ui.theme.RiyoDomainMetrics.LIO.cardShadow, l.dark)
        .clip(shape).background(l.card).border(1.dp, l.cardEdge, shape), content = content)
}

@Composable
internal fun LioDivider() = HorizontalDivider(color = lioLook().divider, thickness = 1.dp)

/** The inside of a row: optional leading slot, a title and an optional line under it, an optional trailing slot. */
@Composable
internal fun LioRowContent(title: String, modifier: Modifier = Modifier, sub: String? = null, titleColor: Color? = null,
                           leading: (@Composable () -> Unit)? = null, trailing: (@Composable RowScope.() -> Unit)? = null) {
    val l = lioLook()
    // Look 2 (plan R5 C-9; L-10, section 4.3): rows 12 x 14, the line 12.5 / 500 at line height 1.4.
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (leading != null) { leading(); Spacer(Modifier.width(12.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, color = titleColor ?: l.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, lineHeight = 20.sp)
            if (sub != null) Text(sub, color = l.text2, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, lineHeight = 17.5.sp)
        }
        if (trailing != null) { Spacer(Modifier.width(8.dp)); trailing() }
    }
}

/** A section title inside Lio (18 sp, ink), a heading for screen readers. */
@Composable
internal fun LioSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, color = lioLook().ink, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.1).sp, // Look 2 C-9 (E-11)
        modifier = modifier.padding(start = 2.dp).semanticsHeading())
}

internal fun Modifier.semanticsHeading(): Modifier = this.semantics { heading() }

/** A month heading with its hairline (G3 "September 2026"), a level-3 heading. No count (EB-Q7d). */
@Composable
internal fun LioMonthHeading(text: String) {
    val l = lioLook()
    Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = l.text2, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(start = 2.dp).semanticsHeading())
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f).height(1.dp).background(l.divider))
    }
}

/**
 * The decorative landscape at the top of Lio (G3: "Keep it"): a sunrise over hills, no people, not a photo; hidden from
 * screen readers. Dark mode dims it, as drawn. It spans the screen's full width.
 */
@Composable
internal fun LioHero(gutter: Dp, line: String) {
    val l = lioLook()
    Box(Modifier.fillMaxWidth().layout { m, c ->
        val extra = (gutter * 2).roundToPx()
        val p = m.measure(c.copy(minWidth = c.maxWidth + extra, maxWidth = c.maxWidth + extra))
        layout(c.maxWidth, p.height) { p.place(-extra / 2, 0) }
    }.height(196.dp).clip(RoundedCornerShape(16.dp))) { // Look 2 (plan R5 C-9; L-02, LY-04): 196 dp, 16 dp corners
        Canvas(Modifier.fillMaxSize().clearAndSetSemantics { }) {
            val w = size.width; val h = size.height
            val sx = w / 400f; val sy = h / 240f
            val s = maxOf(sx, sy); val ox = (w - 400f * s) / 2f; val oy = (h - 240f * s) / 2f
            fun p(x: Float, y: Float) = Offset(ox + x * s, oy + y * s)
            drawRect(Brush.verticalGradient(listOf(Color(0xFFF7D9A6), Color(0xFFF6B86A), Color(0xFFF0923F), Color(0xFFE47A35))))
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF6D6), Color(0xB3FFDFA0), Color(0x00FFC880)), center = p(252f, 134f), radius = 95f * s), 95f * s, p(252f, 134f))
            drawCircle(Color(0xFFFFEFC2), 24f * s, p(252f, 134f))
            fun wave(y: Float, amp: Float, freq: Float, phase: Float, c: Color, alpha: Float) {
                val path = Path().apply {
                    moveTo(p(0f, 240f).x, p(0f, 240f).y)
                    var x = 0f
                    while (x <= 400f) {
                        val yy = y + amp * kotlin.math.sin(x / freq + phase) + amp * 0.45f * kotlin.math.sin(x / (freq * 0.43f) + phase * 1.7f)
                        val q = p(x, yy); lineTo(q.x, q.y); x += 8f
                    }
                    val e = p(400f, 240f); lineTo(e.x, e.y); close()
                }
                drawPath(path, c, alpha)
            }
            wave(150f, 8f, 60f, 1.0f, Color(0xFFE59A62), 0.85f)
            wave(168f, 9f, 45f, 2.2f, Color(0xFFC9733F), 0.95f)
            wave(188f, 10f, 55f, 0.3f, Color(0xFF97492A), 1f)
            wave(210f, 8f, 70f, 1.4f, Color(0xFF5E2614), 1f)
            val base = Path().apply {
                val a = p(0f, 240f); moveTo(a.x, a.y); val b = p(0f, 214f); lineTo(b.x, b.y)
                val c1 = p(110f, 200f); val c2 = p(260f, 198f); val e = p(400f, 208f); cubicTo(c1.x, c1.y, c2.x, c2.y, e.x, e.y)
                val f = p(400f, 240f); lineTo(f.x, f.y); close()
            }
            drawPath(base, Color(0xFF4C1D0E))
            if (l.dark) drawRect(Color.Black.copy(alpha = 0.2f))
            drawRect(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color(0x9E280F05)))
        }
        // Today's line, read as text after the "Lio" heading (G3 ACCESSIBILITY.md, change (6)).
        // Look 2 (OC-18 (a)): today's line in the 14 / 600 style, at left 18; bottom 16, as no top-navigation row shows (OC-17).
        Text(line, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp,
            style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color(0x99280F05), Offset(0f, 1f), 6f)),
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 18.dp, end = 18.dp, bottom = 16.dp))
    }
}

/** A round icon button (44 dp) with its spoken label. */
@Composable
internal fun LioIconButton(glyph: RiyoGlyph, label: String, tint: Color, onClick: () -> Unit, size: Dp = 22.dp, background: Color = Color.Transparent) {
    // Look 2 (plan R5 C-9; LY-07, E-09): the 44 dp box stays, its pointer node has no clip, so Compose widens it to 48 dp; the
    // pressed circle is aquaContainer light, surfaceMuted dark.
    val c = com.riyo.app.ui.theme.RiyoTheme.colors
    Box(Modifier.size(44.dp).background(background, CircleShape)
        .riyoPressable(androidx.compose.ui.semantics.Role.Button, onClick, CircleShape, if (c.isDark) c.surfaceMuted else c.aquaContainer, "lio-icon-button")
        .semantics { contentDescription = label },
        contentAlignment = Alignment.Center) { LioIcon(glyph, tint, size) }
}

/** An outlined pill (G3 "New collection", "Bring back", "Delete"). */
@Composable
internal fun LioOutlinePill(text: String, color: Color, onClick: () -> Unit, modifier: Modifier = Modifier, glyph: RiyoGlyph? = null, small: Boolean = false) {
    val l = lioLook()
    val shape = RoundedCornerShape(999.dp)
    val c = com.riyo.app.ui.theme.RiyoTheme.colors
    // Look 2 (plan R5 C-9; L-08): no clip, so the small form's 40 dp keeps a 48 dp touch area; the pressed fill inside the pill.
    Row(modifier.heightIn(min = if (small) 40.dp else 48.dp).background(l.card, shape).border(1.5.dp, l.outline, shape)
        .riyoPressable(androidx.compose.ui.semantics.Role.Button, onClick, shape, if (c.isDark) c.surfaceMuted else c.aquaContainer, "lio-outline-pill")
        .padding(horizontal = if (small) 12.dp else 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        if (glyph != null) { LioIcon(glyph, color, if (small) 16.dp else 18.dp); Spacer(Modifier.width(6.dp)) }
        Text(text, color = color, fontSize = if (small) 13.5.sp else 16.sp, fontWeight = FontWeight.ExtraBold)
    }
}

/** A filled terracotta button (G3 "Save", the selection bar's "Add to collection"). */
@Composable
internal fun LioFilledButton(text: String, enabled: Boolean = true, glyph: RiyoGlyph? = null, onClick: () -> Unit) {
    val l = lioLook()
    val shape = RoundedCornerShape(999.dp)
    Row(Modifier.heightIn(min = 48.dp).then(if (enabled) Modifier.riyoCardShadow(shape, LIO_BUTTON_SHADOW, l.dark) else Modifier)
        .clip(shape).then(if (enabled) Modifier.background(LioFill(l)) else Modifier.background(l.tile))
        .clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
        .padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        if (glyph != null) { LioIcon(glyph, if (enabled) Color.White else l.text3, 18.dp); Spacer(Modifier.width(6.dp)) }
        Text(text, color = if (enabled) Color.White else l.text3, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
    }
}

/** D-14: Lio's filled-button shadow, `0 4 10` in brown at .22 (the preview's core.py:194); one dark layer in dark. */
private val LIO_BUTTON_SHADOW = com.riyo.app.ui.theme.RiyoShadow(listOf(com.riyo.app.ui.theme.RiyoShadowLayer(4.dp, 10.dp, 0.22f)), lioTint = true)
