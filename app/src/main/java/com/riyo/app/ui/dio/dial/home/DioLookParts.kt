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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riyo.app.domain.engine.dio.dial.DialBand
import com.riyo.app.domain.engine.dio.world.DioChange
import com.riyo.app.domain.engine.dio.world.DioChangeType
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.dio.freeze.DioChangeStyle
import com.riyo.app.ui.dio.freeze.DioFreezeShape
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.dio.freeze.DioFreezeTheme
import com.riyo.app.ui.dio.freeze.DioFreezeType
import com.riyo.app.ui.dio.freeze.DioTime
import com.riyo.app.ui.dio.freeze.DioTone
import com.riyo.app.ui.dio.freeze.dioAreaGlyph
import androidx.compose.ui.draw.shadow
import com.riyo.app.ui.dio.freeze.dioAreaHue
import com.riyo.app.ui.dio.freeze.tone
import java.time.ZoneId

/*
 * DIO LOOK, the drawing: header, the hero words, the centre orb with its floating area bubbles, the awareness rows and the
 * "What's Changing" cards. The scene itself is drawn behind the whole tab by the app shell (LiveHomeScene, Dio style).
 * What each thing shows is decided in DioLookModel (pure, tested); this file only draws it.
 *
 * SPACE: at the default font on a normal phone the whole tab is ONE screen, like the owner's mockup (about 412 x 915 dp):
 * header 48, pill row 34, stage 350 (hero and bubbles share it; every position comes from StageGeometry, which is tested for
 * overlaps), awareness card (3 rows) and What's Changing (3 cards). At a large font or a narrow window the same pieces stack
 * and the page scrolls.
 */

/** The frosted card fills over the live scene (light: milky white; dark: deep navy glass). The contrast tests hold every text on them. */
object DioLookSurface {
    fun card(dark: Boolean): Color = if (dark) Color(0xFF0F1B22).copy(alpha = 0.70f) else Color.White.copy(alpha = 0.80f)
    fun rim(dark: Boolean): Color = if (dark) Color.White.copy(alpha = 0.24f) else Color(0xFF8FB3C7).copy(alpha = 0.55f)
    fun rimSelected(dark: Boolean): Color = if (dark) Color.White.copy(alpha = 0.34f) else Color(0xFF17696A).copy(alpha = 0.55f)

    /**
     * The teal of "in motion.": the mockup's bright teal in the light theme, held at 4.5:1 by the soft light halo behind the
     * headline block ([HERO_HALO], like the mockup's light area behind it); the tests measure it against the halo-blended ground.
     */
    fun heroAccent(c: com.riyo.app.ui.dio.freeze.DioFreezeColors): Color = if (c.isDark) c.energyInk else Color(0xFF0B7371)

    /** The opacity of the white halo behind the hero block (light theme only). */
    const val HERO_HALO = 0.70f

    /** The dark theme's equivalent of the halo: a feathered deep-navy scrim behind the hero block (light ink stays well above 4.5:1). */
    const val HERO_SCRIM_DARK = 0.34f
    val HERO_SCRIM_DARK_COLOR = Color(0xFF0B1419)

    /** The eyebrow and supporting line: a step darker (light) or brighter (dark) than inkSoft, so they read without getting louder. */
    fun heroSoft(c: com.riyo.app.ui.dio.freeze.DioFreezeColors): Color =
        androidx.compose.ui.graphics.lerp(c.inkSoft, c.ink, if (c.isDark) 0.45f else 0.50f)

    /** The soft pill on a row: rose for "Needs attention", amber for "On its way", green for settled; with its text colour. */
    fun chipBg(band: DialBand, dark: Boolean): Color = when (band) {
        DialBand.NEEDS_YOU -> if (dark) Color(0xFFF28B9B).copy(alpha = 0.20f) else Color(0xFFFFE1E4)
        DialBand.ON_ITS_WAY -> if (dark) Color(0xFFF2B54A).copy(alpha = 0.20f) else Color(0xFFFFEBC7)
        DialBand.SETTLED -> if (dark) Color.White.copy(alpha = 0.10f) else Color(0xFFE3F0E6)
    }
    fun chipInk(band: DialBand, dark: Boolean): Color = when (band) {
        DialBand.NEEDS_YOU -> if (dark) Color(0xFFF6B3BD) else Color(0xFF9B2F42)
        DialBand.ON_ITS_WAY -> if (dark) Color(0xFFF5CC85) else Color(0xFF86550A)
        DialBand.SETTLED -> if (dark) Color(0xFFB8E0C6) else Color(0xFF2D6A47)
    }

    /** The honesty chip's soft amber fill (its text is coverageInk; the tests hold 4.5:1 over every scene ground). */
    fun noticeBg(dark: Boolean): Color = if (dark) Color(0xFF1A1710).copy(alpha = 0.72f) else Color(0xFFFFF1D6).copy(alpha = 0.88f)

    /** The darkest part of the orb's inner landscape wash (a purple mountain tint) and the soft scrim that keeps the words legible over it. */
    fun orbWash(dark: Boolean): Color = if (dark) Color(0xFF6E6AB8).copy(alpha = 0.30f) else Color(0xFFAFA9E8).copy(alpha = 0.50f)
    fun orbScrim(dark: Boolean): Color = if (dark) Color(0xFF0F1B22).copy(alpha = 0.55f) else Color.White.copy(alpha = 0.66f)

    /** The orb's glass: its brightest and its darkest body colour (the contrast tests use both; the specular highlight only brightens). */
    fun orbCentre(dark: Boolean): Color = if (dark) Color(0xFF1B2D36).copy(alpha = 0.86f) else Color.White.copy(alpha = 0.94f)
    fun orbEdge(dark: Boolean): Color = if (dark) Color(0xFF0F1B22).copy(alpha = 0.70f) else Color(0xFFD3E6F5).copy(alpha = 0.70f)
}

/**
 * The bright, glowing colour of an area's icon orb (the mockup's amber briefcase, rose heart, blue plane, violet document),
 * by Riyo's own area. A white glyph on each base keeps at least 3:1 (tested).
 */
object DioLookHues {
    private val base = listOf(
        Color(0xFFD17F00), // Money: amber
        Color(0xFF2F6FDB), // Work: blue
        Color(0xFFD6406A), // Personal: rose
        Color(0xFFDB5A2B), // Shopping: coral
        Color(0xFF1F7FC4), // Travel: sky blue
        Color(0xFF2E8B57), // Social: green
        Color(0xFF7B4FD8), // Entertainment: violet
        Color(0xFF9A7432), // News: bronze
        Color(0xFF4F63D0), // Calendar: periwinkle
        Color(0xFF5E7280), // Other: slate
    )
    val all: List<Color> get() = base
    fun of(areaId: String): Color = base[dioAreaHue(areaId).ordinal.coerceIn(0, base.size - 1)]

    /** The initial-circle colours for an app that has no icon of its own. */
    val initials: List<Color> = listOf(base[1], base[5], base[6], base[2], base[0], base[4])
}

/**
 * THE TYPE of the one-screen page, in sp at font scale 1.0, measured against the owner's mockup (845 x 1860 px = 411 dp wide,
 * 2.056 px per dp). The mockup's secondary text is about 8.5 to 9 sp and its primary text about 10 sp; those are below the
 * accessibility floors, so every size here is the mockup's size raised to the floor: [SECONDARY_MIN] 11 sp for secondary text
 * and [PRIMARY_MIN] 12 sp for primary text (the tests hold every style to its floor). Where a size is above the mockup's, that
 * is the trade-off for readability.
 */
object DioLookType {
    const val SECONDARY_MIN = 11f
    const val PRIMARY_MIN = 12f
    /** The mockup's headline is a wider serif; ours is Instrument Serif (owner approved), sized to the same cap height. */
    val headline = DioFreezeType.serifDialHeadline.copy(fontSize = 25.sp, lineHeight = 25.sp).dense()
    val eyebrow = DioFreezeType.sectionLabel.copy(fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 2.sp).dense()
    val subline = DioFreezeType.body.copy(fontSize = 11.sp, lineHeight = 14.sp).dense()
    val tagline = DioFreezeType.meta.copy(fontSize = 11.sp, lineHeight = 13.sp).dense()
    val pill = DioFreezeType.chip.copy(fontSize = 12.sp, lineHeight = 15.sp)
    val notice = DioFreezeType.meta.copy(fontSize = 11.sp, lineHeight = 13.sp).dense()
    val orbLabel = DioFreezeType.rowTitle.copy(fontSize = 12.sp, lineHeight = 15.sp)
    val orbSmall = DioFreezeType.meta.copy(fontSize = 11.sp, lineHeight = 13.sp)
    val bubbleTitle = DioFreezeType.rowTitle.copy(fontSize = 12.sp, lineHeight = 15.sp).dense()
    val bubbleLine = DioFreezeType.meta.copy(fontSize = 11.sp, lineHeight = 13.sp).dense()
    val rowTitle = DioFreezeType.rowTitle.copy(fontSize = 12.sp, lineHeight = 15.sp).dense()
    val rowLine = DioFreezeType.body.copy(fontSize = 11.sp, lineHeight = 14.sp).dense()
    val chip = DioFreezeType.meta.copy(fontSize = 11.sp, lineHeight = 14.sp).dense()
    val changeTitle = DioFreezeType.rowTitle.copy(fontSize = 12.sp, lineHeight = 15.sp).dense()
    val changeLine = DioFreezeType.meta.copy(fontSize = 11.sp, lineHeight = 13.sp).dense()
    val sectionTitle = DioFreezeType.title.copy(fontSize = 15.sp, lineHeight = 19.sp)
    val viewAll = DioFreezeType.chip.copy(fontSize = 12.sp, lineHeight = 15.sp)

    /** Every style with its kind, for the floor test: true = primary (12 sp floor), false = secondary (11 sp floor). */
    val all: List<Triple<String, androidx.compose.ui.text.TextStyle, Boolean>> get() = listOf(
        Triple("eyebrow", eyebrow, false), Triple("subline", subline, false), Triple("tagline", tagline, false), Triple("pill", pill, true),
        Triple("notice", notice, false), Triple("orbLabel", orbLabel, true), Triple("orbSmall", orbSmall, false),
        Triple("bubbleTitle", bubbleTitle, true), Triple("bubbleLine", bubbleLine, false), Triple("rowTitle", rowTitle, true),
        Triple("rowLine", rowLine, false), Triple("chip", chip, false), Triple("changeTitle", changeTitle, true),
        Triple("changeLine", changeLine, false), Triple("sectionTitle", sectionTitle, true), Triple("viewAll", viewAll, true),
    )
}

private val Card = RoundedCornerShape(22.dp)

/** A frosted card surface. */
@Composable
internal fun lookCard(modifier: Modifier = Modifier, selected: Boolean = false, shape: androidx.compose.ui.graphics.Shape = Card): Modifier {
    val dark = DioFreezeTheme.colors.isDark
    return modifier.shadow(if (dark) 3.dp else 2.dp, shape, clip = false, ambientColor = Color(0xFF0B2A3A).copy(alpha = if (dark) 0.55f else 0.30f), spotColor = Color(0xFF0B2A3A).copy(alpha = if (dark) 0.55f else 0.30f))
        .clip(shape).background(DioLookSurface.card(dark))
        .background(Brush.verticalGradient(0f to Color.White.copy(alpha = if (dark) 0.07f else 0.40f), 0.55f to Color.Transparent))
        .border(1.dp, if (selected) DioLookSurface.rimSelected(dark) else DioLookSurface.rim(dark), shape)
}

const val COMPACT_FONT_SCALE = 1.15f

/** No extra font padding above and below the text: the one-screen page counts every dp. */
internal fun androidx.compose.ui.text.TextStyle.dense(): androidx.compose.ui.text.TextStyle =
    copy(platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false))

/** True at the default font: the dense, one-screen sizes. */
@Composable
internal fun normalFont(): Boolean = LocalDensity.current.fontScale < COMPACT_FONT_SCALE

// ------------------------------------------------------------------------------------------------ icons

/**
 * An app's own icon, or, when the app has none of its own (not installed, or only Android's default robot), a coloured
 * circle with its initial. Never the default robot.
 */
@Composable
internal fun LookAppIcon(packageName: String, label: String, size: Dp) {
    val ctx = LocalContext.current
    val own = remember(packageName) {
        runCatching { ctx.packageManager.getApplicationInfo(packageName, 0).icon != 0 }.getOrDefault(false)
    }
    if (own) AppIcon(packageName, label, size) else {
        val colour = DioLookHues.initials[Math.floorMod(packageName.hashCode(), DioLookHues.initials.size)]
        Box(
            Modifier.size(size).clip(CircleShape)
                .background(Brush.linearGradient(listOf(androidx.compose.ui.graphics.lerp(colour, Color.White, 0.2f), colour)))
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label.trim().take(1).uppercase().ifEmpty { "?" }, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1,
                style = DioFreezeType.rowTitle.copy(fontSize = (size.value * 0.46f).sp, lineHeight = (size.value * 0.5f).sp).dense(),
            )
        }
    }
}

/** The mockup's small waveform before "Needs Your Awareness": five bars. Decoration. */
@Composable
private fun Waveform(tint: Color, size: Dp) {
    Canvas(Modifier.size(size).clearAndSetSemantics { }) {
        val w = this.size.width; val h = this.size.height
        val hs = floatArrayOf(0.35f, 0.7f, 1f, 0.55f, 0.3f)
        val st = Stroke(w * 0.11f, cap = StrokeCap.Round)
        for (i in hs.indices) {
            val x = w * (0.10f + 0.20f * i)
            drawLine(tint, Offset(x, h * (0.5f - hs[i] * 0.45f)), Offset(x, h * (0.5f + hs[i] * 0.45f)), strokeWidth = st.width, cap = StrokeCap.Round)
        }
    }
}

/** A four-point sparkle (the mockup's star on the "How Dio works" pill). Decoration. */
@Composable
private fun Sparkle(tint: Color, size: Dp) {
    Canvas(Modifier.size(size).clearAndSetSemantics { }) {
        val w = this.size.width; val c = w / 2f; val t = w * 0.14f
        val star = Path().apply {
            moveTo(c, 0f); quadraticBezierTo(c + t, c - t, w, c); quadraticBezierTo(c + t, c + t, c, w)
            quadraticBezierTo(c - t, c + t, 0f, c); quadraticBezierTo(c - t, c - t, c, 0f); close()
        }
        drawPath(star, tint)
    }
}

/** The change kind's coloured circle: amber (now needs me), blue (moved forward), violet (changed), green (settled), each with a distinct white shape. */
@Composable
private fun ChangeBadge(type: DioChangeType, diameter: Dp) {
    val base = when (type) {
        DioChangeType.NEEDS_YOU -> Color(0xFFD9652B)
        DioChangeType.PROGRESSED -> Color(0xFF2F6FDB)
        DioChangeType.CHANGED -> Color(0xFF7B4FD8)
        DioChangeType.SETTLED -> Color(0xFF2E8B57)
    }
    Box(
        Modifier.size(diameter).clip(CircleShape).background(Brush.linearGradient(listOf(androidx.compose.ui.graphics.lerp(base, Color.White, 0.22f), base)))
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(diameter * 0.46f)) {
            val w = size.width; val h = size.height
            val st = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            when (type) {
                DioChangeType.NEEDS_YOU -> drawCircle(Color.White, w * 0.36f, Offset(w / 2f, h / 2f))
                DioChangeType.PROGRESSED -> drawPath(Path().apply { moveTo(w * 0.05f, h * 0.5f); lineTo(w * 0.9f, h * 0.5f); moveTo(w * 0.55f, h * 0.12f); lineTo(w * 0.92f, h * 0.5f); lineTo(w * 0.55f, h * 0.88f) }, Color.White, style = st)
                DioChangeType.CHANGED -> drawPath(Path().apply { moveTo(w * 0.5f, h * 0.02f); lineTo(w * 0.98f, h * 0.5f); lineTo(w * 0.5f, h * 0.98f); lineTo(w * 0.02f, h * 0.5f); close() }, Color.White, style = st)
                DioChangeType.SETTLED -> drawPath(Path().apply { moveTo(w * 0.05f, h * 0.55f); lineTo(w * 0.38f, h * 0.88f); lineTo(w * 0.95f, h * 0.15f) }, Color.White, style = st)
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ header

/**
 * Leaf orb, "Dio" with its tagline, search, archive (calendar) and the overflow menu; under it one row: the thin honesty
 * [notice] on the left (tappable when [onNotice] is given, up to two lines) and the "How Dio works" pill on the right. With
 * no notice the row is the pill alone: nothing moves. The pill is 34 dp tall; every tappable here is at least 48 dp to touch
 * (Compose widens the hit area of anything smaller to the minimum touch target).
 */
@Composable
internal fun LookHeader(
    onCentre: () -> Unit, onSearch: () -> Unit, onArchive: () -> Unit, onInfo: () -> Unit,
    menu: List<Pair<String, () -> Unit>>,
    onDioCentre: (() -> Unit)? = null,
    notice: DioLookModel.NoticeChip? = null, onNotice: (() -> Unit)? = null,
) {
    val c = DioFreezeTheme.colors
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            // The leaf orb: Dio's mark. One tap to the Riyo Centre, as the Riyo glyph on every other tab.
            // B10 (Slice 0b): the touch area is 48 dp; the 38 dp orb keeps its place at the start of it.
            Box(
                Modifier.size(48.dp).clickable(role = Role.Button, onClickLabel = "Open Riyo Centre", onClick = onCentre)
                    .semantics { contentDescription = "Riyo Centre" },
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    Modifier.size(38.dp)
                        .drawBehind { drawCircle(Brush.radialGradient(listOf(Color(0xFF3FD0C0).copy(alpha = if (c.isDark) 0.40f else 0.50f), Color.Transparent), center = center, radius = this.size.width * 0.95f), radius = this.size.width * 0.95f) }
                        .clip(CircleShape)
                        .background(Brush.radialGradient(listOf(Color.White.copy(alpha = if (c.isDark) 0.22f else 0.95f), (if (c.isDark) Color(0xFF0F1B22) else Color(0xFFCDEFE9)).copy(alpha = 0.85f))))
                        .border(1.dp, DioLookSurface.rim(c.isDark), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(RiyoGlyphs.Spaces.vector, contentDescription = null, tint = c.energyInk, modifier = Modifier.size(21.dp)) }
            }
            Spacer(Modifier.width(4.dp))
            Column(Modifier.weight(1f)) {
                Text("Dio", style = DioFreezeType.title.copy(fontSize = 22.sp, lineHeight = 24.sp).dense(), color = c.ink, modifier = Modifier.semantics { heading() })
                Text(DioLookCopy.TAGLINE, style = DioLookType.tagline, color = c.inkSoft)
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
        // The pill row is 28 dp (the mockup's pill is about 22 dp). The honesty chip lives in it, left of the pill, so it never
        // pushes a block down.
        Row(Modifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically) {
            if (notice != null) {
                // One line: a small icon and the shortest honest words; the full text is the spoken description and the tap target.
                Row(
                    Modifier.weight(1f).padding(end = 8.dp).height(24.dp).clip(DioFreezeShape.pill)
                        .background(DioLookSurface.noticeBg(c.isDark))
                        .then(if (onNotice != null) Modifier.clickable(role = Role.Button, onClickLabel = DialText.ACCESS_ACTION, onClick = onNotice) else Modifier)
                        .semantics(mergeDescendants = true) { contentDescription = notice.full }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(RiyoGlyphs.Offline.vector, contentDescription = null, tint = c.coverageInk, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(notice.short, style = DioLookType.notice, color = c.coverageInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else Spacer(Modifier.weight(1f))
            // DIO V2: the visible entry to the Dio Centre (EN-01, approved wording). It is 28 dp drawn and 48 dp to touch.
            if (onDioCentre != null) {
                Row(
                    lookCard(Modifier.height(28.dp), shape = DioFreezeShape.pill)
                        .clickable(role = Role.Button, onClickLabel = "Open the Dio Centre", onClick = onDioCentre)   // spoken label: APPROVED wording (OWNER-DIOV2-FOLLOWUPS-1029, 29 Oct)
                        .semantics { contentDescription = "Dio Centre" }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) { Text("Dio Centre", style = DioLookType.pill, color = c.energyInk, maxLines = 1) }
                Spacer(Modifier.width(6.dp))
            }
            Row(
                lookCard(Modifier.height(28.dp), shape = DioFreezeShape.pill)
                    .clickable(role = Role.Button, onClickLabel = "Open the guide to Dio", onClick = onInfo)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Sparkle(Color(0xFFE0A21B), 13.dp)
                Spacer(Modifier.width(5.dp))
                Text(DialText.INFO_LABEL, style = DioLookType.pill, color = c.energyInk, maxLines = 1)
            }
        }
    }
}

/** A 36dp glass circle inside a 48dp touch target. */
@Composable
private fun LookRoundButton(glyph: RiyoGlyph, label: String, onClick: () -> Unit) {
    val c = DioFreezeTheme.colors
    Box(
        Modifier.size(48.dp).clickable(role = Role.Button, onClickLabel = label, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            lookCard(Modifier.size(34.dp).shadow(3.dp, CircleShape, clip = false, ambientColor = Color(0x22000000), spotColor = Color(0x33000000)), shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(glyph.vector, contentDescription = null, tint = c.ink, modifier = Modifier.size(17.dp))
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
    Column(
        modifier.then(if (tight) Modifier.drawBehind {
            // A soft light halo behind the headline block (the mockup's pale area): six stacked, growing rounded rects, so the edge
            // feathers out; under the text all six overlap, which is HERO_HALO (the tests measure the teal against it).
            val a = 1f - Math.pow((1f - (if (c.isDark) DioLookSurface.HERO_SCRIM_DARK else DioLookSurface.HERO_HALO)).toDouble(), 1.0 / 6.0).toFloat()
            val haloColor = if (c.isDark) DioLookSurface.HERO_SCRIM_DARK_COLOR else Color.White
            for (i in 0 until 6) {
                val g = (4 + (5 - i) * 5).dp.toPx()
                drawRoundRect(haloColor.copy(alpha = a), Offset(-g, -g), Size(size.width + 2 * g, size.height + 2 * g), androidx.compose.ui.geometry.CornerRadius((16 + (5 - i) * 4).dp.toPx()))
            }
        } else Modifier).semantics(mergeDescendants = true) { heading(); contentDescription = DioLookModel.heroSpoken() + " " + DioLookCopy.SUBLINE },
    ) {
        Text(DioLookCopy.EYEBROW, style = if (tight) DioLookType.eyebrow else DioLookType.eyebrow.copy(fontSize = 12.sp, letterSpacing = 3.sp), color = DioLookSurface.heroSoft(c))
        Text(
            headline, style = if (tight) DioLookType.headline else DioLookType.headline.copy(fontSize = 36.sp, lineHeight = 38.sp),
            color = c.ink, modifier = Modifier.padding(top = if (tight) 2.dp else 6.dp),
        )
        Text(
            DioLookCopy.SUBLINE, style = if (tight) DioLookType.subline else DioFreezeType.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
            color = DioLookSurface.heroSoft(c), modifier = Modifier.padding(top = if (tight) 0.dp else 8.dp),
        )
    }
}

/** The stage's height at the default font (StageGeometry.HEIGHT). */
val STAGE_HEIGHT = StageGeometry.HEIGHT.dp

/**
 * The hero, the centre orb and up to four floating area bubbles. Wide layout (the mockup, one screen): the bubbles sit around
 * the orb and the hero at the top left beside them, every position from StageGeometry. At a large font or a narrow screen they
 * would collide, so the same pieces stack: hero, orb, then the bubbles two across.
 */
@Composable
internal fun LookStage(face: OrbFace, bubbles: List<AreaBubble>, onOrb: () -> Unit, onBubble: (AreaBubble) -> Unit) {
    val normal = normalFont()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (normal && maxWidth >= 340.dp) WideStage(maxWidth, face, bubbles, onOrb, onBubble)
        else CompactStage(face, bubbles, onOrb, onBubble)
    }
}

@Composable
private fun WideStage(w: Dp, face: OrbFace, bubbles: List<AreaBubble>, onOrb: () -> Unit, onBubble: (AreaBubble) -> Unit) {
    val wf = w.value
    val orb = StageGeometry.orb(wf)
    Box(Modifier.fillMaxWidth().height(STAGE_HEIGHT)) {
        Satellites(w, orb, StageGeometry.slots(wf).take(bubbles.size))
        LookHero(Modifier.padding(start = 24.dp, top = 2.dp).width(StageGeometry.heroWidth(wf).dp), tight = true)
        val slots = StageGeometry.slots(wf)
        bubbles.take(slots.size).forEachIndexed { i, b -> Bubble(b, onBubble, slots[i]) }
        // The orb is drawn last so its words are never covered by a bubble.
        Orb(face, (orb.r * 2f).dp, onOrb, Modifier.offset(x = (orb.cx - orb.r).dp, y = (orb.cy - orb.r).dp), tight = true)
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
        ) { bubbles.forEach { b -> StackedBubble(b, onBubble, Modifier.weight(1f)) } }
    }
}

/**
 * The glass orb, a glossy sphere: a radial body, an inner glow toward the rim, a specular highlight at the top left, a thin
 * iridescent rim. Its words are the real count: "N Active Situations", how many need your awareness, the hedge, or the calm
 * (or honest) empty face. One button: it opens the situations list.
 */
@Composable
private fun Orb(face: OrbFace, size: Dp, onClick: () -> Unit, modifier: Modifier = Modifier, tight: Boolean = false) {
    val c = DioFreezeTheme.colors
    val dark = c.isDark
    Box(
        modifier.size(size).clip(CircleShape)
            .background(Brush.radialGradient(listOf(DioLookSurface.orbCentre(dark), DioLookSurface.orbEdge(dark)), center = Offset(size.value * 0.5f, size.value * 0.42f), radius = size.value * 0.62f))
            .drawBehind {
                val s = this.size.width
                val wa = if (dark) 0.5f else 1f
                // the inside: a wash of sky, peach, far purple mountains and green valley (blurred shapes clipped to the sphere)
                drawCircle(Brush.radialGradient(listOf(Color(0xFF8ECFF5).copy(alpha = 0.55f * wa), Color.Transparent), center = Offset(s * 0.35f, s * 0.22f), radius = s * 0.55f), radius = s * 0.6f, center = Offset(s * 0.35f, s * 0.22f))
                drawCircle(Brush.radialGradient(listOf(Color(0xFFFFC9A6).copy(alpha = 0.55f * wa), Color.Transparent), center = Offset(s * 0.78f, s * 0.42f), radius = s * 0.5f), radius = s * 0.5f, center = Offset(s * 0.78f, s * 0.42f))
                drawOval(Brush.radialGradient(listOf(DioLookSurface.orbWash(dark), Color.Transparent), center = Offset(s * 0.5f, s * 0.74f), radius = s * 0.55f), Offset(s * 0.02f, s * 0.52f), Size(s * 0.96f, s * 0.5f))
                drawOval(Brush.radialGradient(listOf(Color(0xFF9EDDB8).copy(alpha = 0.55f * wa), Color.Transparent), center = Offset(s * 0.5f, s * 0.92f), radius = s * 0.5f), Offset(-s * 0.1f, s * 0.74f), Size(s * 1.2f, s * 0.4f))
                // inner glow: cyan then pink toward the rim
                drawCircle(Brush.radialGradient(0.55f to Color.Transparent, 0.88f to Color(0xFF8FE3F2).copy(alpha = if (dark) 0.18f else 0.34f), 1f to Color(0xFFF7B2D0).copy(alpha = if (dark) 0.20f else 0.38f), center = center, radius = s * 0.5f))
                // a soft scrim behind the words (they stay 4.5:1 over the wash)
                drawCircle(Brush.radialGradient(listOf(DioLookSurface.orbScrim(dark), Color.Transparent), center = Offset(s * 0.5f, s * 0.52f), radius = s * 0.40f), radius = s * 0.40f, center = Offset(s * 0.5f, s * 0.52f))
                // specular highlight, top left, and a small second one
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = if (dark) 0.40f else 0.98f), Color.Transparent), center = Offset(s * 0.29f, s * 0.19f), radius = s * 0.20f), radius = s * 0.20f, center = Offset(s * 0.29f, s * 0.19f))
                drawOval(Color.White.copy(alpha = if (dark) 0.30f else 0.85f), Offset(s * 0.20f, s * 0.12f), Size(s * 0.15f, s * 0.07f))
                drawCircle(Color.White.copy(alpha = if (dark) 0.22f else 0.75f), radius = s * 0.025f, center = Offset(s * 0.74f, s * 0.80f))
                // the inner white rim of the double rim
                drawCircle(Color.White.copy(alpha = if (dark) 0.35f else 0.90f), radius = s / 2f - 5.dp.toPx(), style = Stroke(1.4.dp.toPx()))
            }
            .border(2.dp, Brush.sweepGradient(listOf(Color(0xFFF7B2C8), Color(0xFF9FE3F0), Color(0xFFC6B6F5), Color(0xFFFFD2A8), Color(0xFFF7B2C8))), CircleShape)
            .clickable(role = Role.Button, onClickLabel = "Open active situations", onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = face.spoken },
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.padding(start = 8.dp, end = 8.dp, top = if (tight) 6.dp else 0.dp, bottom = if (tight) 18.dp else 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (face.active != null) {
                Text("${face.active}", style = DioFreezeType.display.copy(fontSize = if (tight) 28.sp else 37.sp, lineHeight = if (tight) 30.sp else 39.sp, letterSpacing = (-1).sp), color = c.ink)
                Text(face.label, style = if (tight) DioLookType.orbLabel else DioFreezeType.rowTitle.copy(fontSize = 15.sp, lineHeight = 20.sp), color = c.ink, textAlign = TextAlign.Center)
                val small = if (tight) DioLookType.orbSmall else DioFreezeType.meta.copy(fontSize = 12.sp, lineHeight = 16.sp)
                face.line?.let { Text(it, style = small, color = c.inkSoft, textAlign = TextAlign.Center) }
            } else {
                Text(face.label, style = DioFreezeType.rowTitle.copy(fontSize = if (tight) 13.sp else 16.sp, lineHeight = if (tight) 17.sp else 21.sp), color = c.ink, textAlign = TextAlign.Center)
            }
        }
        // The mockup's small arrow: part of the orb button, decoration (the orb says what it does).
        Box(
            Modifier.align(Alignment.BottomCenter).padding(bottom = if (tight) 9.dp else 14.dp).size(if (tight) 20.dp else 26.dp).clip(CircleShape)
                .background(c.ink.copy(alpha = 0.07f)).clearAndSetSemantics { },
            contentAlignment = Alignment.Center,
        ) { Icon(RiyoGlyphs.ChevronRight.vector, contentDescription = null, tint = c.inkSoft, modifier = Modifier.size(14.dp)) }
    }
}

/** The area's glowing icon orb: a gradient fill in the area's bright hue, a soft outer glow, a white glyph. */
@Composable
private fun AreaOrb(areaId: String, modifier: Modifier = Modifier, size: Dp = StageGeometry.ICON.dp) {
    val hue = DioLookHues.of(areaId)
    Box(
        modifier.size(size)
            .drawBehind { drawCircle(Brush.radialGradient(listOf(hue.copy(alpha = 0.42f), Color.Transparent), center = center, radius = this.size.width * 0.82f), radius = this.size.width * 0.82f) }
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(androidx.compose.ui.graphics.lerp(hue, Color.White, 0.24f), hue)))
            .border(1.5.dp, Color.White.copy(alpha = 0.75f), CircleShape).clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) { Icon(dioAreaGlyph(areaId).vector, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.5f)) }
}

/**
 * One floating area bubble in its [slot] (StageGeometry): the frosted card with the title (the area's name today; a future
 * approved topic title is this one field), the real "8h . 4 apps" line and the real app icons, and the glowing area orb. One
 * button, spoken as [AreaBubble.spoken]. A card too narrow for the icon row drops it rather than overlap anything.
 */
@Composable
private fun Bubble(b: AreaBubble, onOpen: (AreaBubble) -> Unit, slot: StageSlot) {
    val c = DioFreezeTheme.colors
    val box = slot.box; val card = slot.card
    val leftAnchor = slot.anchor == BubbleAnchor.LEFT
    Box(
        Modifier.offset(x = box.x.dp, y = box.y.dp).size(box.w.dp, box.h.dp)
            .clickable(role = Role.Button, onClickLabel = "Open ${b.title}") { onOpen(b) }
            .semantics(mergeDescendants = true) { contentDescription = b.spoken },
    ) {
        Column(
            Modifier.offset(x = (card.x - box.x).dp, y = (card.y - box.y).dp).size(card.w.dp, card.h.dp)
                .then(lookCard(Modifier, shape = RoundedCornerShape(16.dp)))
                .padding(
                    start = if (leftAnchor) 28.dp else 10.dp, end = 8.dp,
                    top = (if (leftAnchor) StageGeometry.CARD_PAD_TOP_LEFT else StageGeometry.CARD_PAD_TOP_BELOW_ORB).dp,
                    bottom = StageGeometry.CARD_PAD_BOTTOM.dp,
                ),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(b.title, style = DioLookType.bubbleTitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Icon(RiyoGlyphs.ChevronRight.vector, contentDescription = null, tint = c.inkSoft, modifier = Modifier.size(13.dp))
            }
            b.line?.let { Text(it, style = DioLookType.bubbleLine, color = c.inkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis) }   // two lines: the approved words are not cut on a 393 dp phone
            if (b.apps.isNotEmpty() && card.w >= 88f) Row(Modifier.padding(top = StageGeometry.ICON_ROW_GAP.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                b.apps.take(if (card.w >= 110f) 3 else 2).forEach { a -> LookAppIcon(a.packageName, a.label, StageGeometry.APP_ICON.dp) }
            }
        }
        AreaOrb(b.areaId, Modifier.offset(x = (slot.circle.cx - slot.circle.r - box.x).dp, y = (slot.circle.cy - slot.circle.r - box.y).dp))
    }
}

/** A bubble in the stacked (large font) layout: the same content, laid out in a flow row. */
@Composable
private fun StackedBubble(b: AreaBubble, onOpen: (AreaBubble) -> Unit, modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    Box(modifier.clickable(role = Role.Button, onClickLabel = "Open ${b.title}") { onOpen(b) }.semantics(mergeDescendants = true) { contentDescription = b.spoken }) {
        Column(
            Modifier.fillMaxWidth().padding(top = 32.dp).then(lookCard(Modifier, shape = RoundedCornerShape(16.dp)))
                .padding(start = 10.dp, end = 8.dp, top = 24.dp, bottom = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(b.title, style = DioFreezeType.rowTitle, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Icon(RiyoGlyphs.ChevronRight.vector, contentDescription = null, tint = c.inkSoft, modifier = Modifier.size(16.dp))
            }
            b.line?.let { Text(it, style = DioFreezeType.meta, color = c.inkSoft, maxLines = 1) }
            if (b.apps.isNotEmpty()) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                b.apps.forEach { a -> LookAppIcon(a.packageName, a.label, 22.dp) }
            }
        }
        AreaOrb(b.areaId, Modifier.align(Alignment.TopCenter), 46.dp)
    }
}

/**
 * Luminous swirl arcs around the orb, soft curves across the stage and small glass icons: DECORATION ONLY. They encode nothing
 * (not a count, an app, an area or a time), they are the same generic signs every time, and screen readers skip them.
 */
@Composable
private fun Satellites(w: Dp, orb: StageCircle, slots: List<StageSlot>) {
    val c = DioFreezeTheme.colors
    val swirl = if (c.isDark) Color(0xFF9FE3F0).copy(alpha = 0.34f) else Color.White.copy(alpha = 0.85f)
    val swirl2 = if (c.isDark) Color(0xFFC6B6F5).copy(alpha = 0.30f) else Color(0xFFB9A8F0).copy(alpha = 0.55f)
    val glowCyan = if (c.isDark) Color(0xFF9FE3F0).copy(alpha = 0.55f) else Color(0xFF7FD6EA).copy(alpha = 0.85f)
    val glowPink = if (c.isDark) Color(0xFFF7B2D0).copy(alpha = 0.50f) else Color(0xFFF59CC0).copy(alpha = 0.80f)
    Box(Modifier.fillMaxWidth().height(STAGE_HEIGHT).clearAndSetSemantics { }) {
        // Paths, tapered segments and brushes are built once per size/colour (drawWithCache); drawing is static, so there is no
        // per-frame work and no animator here (still by construction, which is also the reduced-motion rendering).
        Box(Modifier.fillMaxWidth().height(STAGE_HEIGHT).drawWithCache {
            val wpx = size.width
            val dpx = 1.dp.toPx()
            val oc = Offset(orb.cx.dp.toPx(), orb.cy.dp.toPx())
            val orbR = orb.r.dp.toPx()
            val glow = Brush.radialGradient(listOf(glowCyan.copy(alpha = glowCyan.alpha * 0.55f), glowPink.copy(alpha = glowPink.alpha * 0.30f), Color.Transparent), center = oc, radius = orbR * 1.7f)
            fun cubic(cv: StageCurve) = Path().apply {
                moveTo(cv.x0.dp.toPx(), cv.y0.dp.toPx())
                cubicTo(cv.x1.dp.toPx(), cv.y1.dp.toPx(), cv.x2.dp.toPx(), cv.y2.dp.toPx(), cv.x3.dp.toPx(), cv.y3.dp.toPx())
            }
            fun curve(color: Color, wd: Float, vararg p: Float) = Path().apply {
                moveTo(wpx * p[0], p[1].dp.toPx())
                cubicTo(wpx * p[2], p[3].dp.toPx(), wpx * p[4], p[5].dp.toPx(), wpx * p[6], p[7].dp.toPx())
            }
            val sweep1 = curve(swirl, 1.2f, 0.46f, 4f, 0.60f, 36f, 0.82f, 120f, 0.60f, 190f)
            val sweep2 = curve(swirl2, 1.0f, 0.06f, 300f, 0.16f, 346f, 0.38f, 352f, 0.50f, 320f)
            // The ribbons run from each bubble's icon (start) to the orb's rim (end), thick at the icon and thinning toward the orb.
            val flows = StageFlow.ribbons(wpx / dpx, slots.size)
            val widths = floatArrayOf(2.0f, 1.5f, 1.0f)
            class Ribbon(val glow: Path, val parts: List<Path>, val brush: Brush, val secondary: Boolean)
            val ribbons = flows.mapIndexed { i, cv ->
                val full = cubic(cv)
                val pm = androidx.compose.ui.graphics.PathMeasure().apply { setPath(full, false) }
                val total = pm.length
                val secondary = i % StageFlow.PER_BUBBLE == 1
                val parts = (0 until 3).map { k -> Path().also { pm.getSegment(total * k / 3f, total * (k + 1) / 3f, it, true) } }
                // pink at the orb, cyan mid-way, white toward the icon: the gradient runs rim -> icon like the original ribbon
                Ribbon(full, parts, Brush.linearGradient(listOf(glowPink, glowCyan, swirl), Offset(cv.x3.dp.toPx(), cv.y3.dp.toPx()), Offset(cv.x0.dp.toPx(), cv.y0.dp.toPx())), secondary)
            }
            val textZones = Path().apply {
                (StageGeometry.hero(wpx / dpx) + slots.map { it.card }).forEach { rc ->
                    addRect(androidx.compose.ui.geometry.Rect(rc.x.dp.toPx(), rc.y.dp.toPx(), (rc.x + rc.w).dp.toPx(), (rc.y + rc.h).dp.toPx()))
                }
            }
            val nodes = StageFlow.nodes(wpx / dpx, slots.size).map { Offset(it.cx.dp.toPx(), it.cy.dp.toPx()) }
            val nodeCore = if (c.isDark) Color(0xFFCFF3FA).copy(alpha = 0.80f) else Color.White.copy(alpha = 0.95f)
            val nodeHalo = glowCyan.copy(alpha = glowCyan.alpha * 0.40f)
            onDrawBehind {
                drawCircle(glow, radius = orbR * 1.7f, center = oc)
                drawPath(sweep1, swirl, style = Stroke(1.2f * dpx, cap = StrokeCap.Round))
                drawPath(sweep2, swirl2, style = Stroke(1.0f * dpx, cap = StrokeCap.Round))
                // Background intelligence: where a ribbon would run behind important text (the hero, a bubble's card) it is drawn at
                // 30% strength; elsewhere at a strength that keeps the whole set no brighter than 0.57.0's single ribbons.
                fun drawRibbons(m: Float) = ribbons.forEach { r ->
                    val k = (if (r.secondary) 0.35f else 0.8f) * m
                    drawPath(r.glow, glowCyan.copy(alpha = glowCyan.alpha * (if (r.secondary) 0.14f else 0.10f) * m), style = Stroke((if (r.secondary) 3f else 7f) * dpx, cap = StrokeCap.Round))
                    r.parts.forEachIndexed { j, part ->
                        // parts run icon -> orb, so the first is the thickest
                        drawPath(part, r.brush, alpha = k, style = Stroke(widths[j] * (if (r.secondary) 0.6f else 1f) * dpx, cap = StrokeCap.Butt))
                    }
                }
                clipPath(textZones, androidx.compose.ui.graphics.ClipOp.Difference) { drawRibbons(1f) }
                clipPath(textZones, androidx.compose.ui.graphics.ClipOp.Intersect) { drawRibbons(0.3f) }
                nodes.forEach { n -> drawCircle(nodeHalo, 4.5f * dpx, n); drawCircle(nodeCore, 1.7f * dpx, n) }
                // luminous arcs hugging the orb (the two pairs the look always had, then a few fainter ones)
                fun arc(rMul: Float, start: Float, sweep: Float, color: Color, wd: Float) {
                    val r = orbR * rMul
                    drawArc(color, start, sweep, false, Offset(oc.x - r, oc.y - r), Size(r * 2f, r * 2f), style = Stroke(wd * dpx, cap = StrokeCap.Round))
                }
                arc(1.14f, 200f, 110f, glowCyan, 1.6f)
                arc(1.14f, 20f, 70f, glowPink, 1.6f)
                arc(1.26f, 120f, 80f, swirl2, 1.2f)
                arc(1.26f, 290f, 60f, swirl, 1.2f)
                StageFlow.ORB_ARCS.forEachIndexed { i, (m, st, sw) -> arc(m, st, sw, if (i % 2 == 0) swirl2.copy(alpha = swirl2.alpha * 0.45f) else glowCyan.copy(alpha = glowCyan.alpha * 0.35f), 0.9f) }
            }
        })
        listOf(
            Triple(0.455f, 2.dp, RiyoGlyphs.Thread), Triple(0.645f, 92.dp, RiyoGlyphs.Calendar), Triple(0.88f, 112.dp, RiyoGlyphs.Phone),
            Triple(0.76f, 150.dp, RiyoGlyphs.Personal), Triple(0.07f, 318.dp, RiyoGlyphs.Phone), Triple(0.92f, 330.dp, RiyoGlyphs.Notification),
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
        Modifier.fillMaxWidth().padding(top = if (inCard) 0.dp else DioFreezeSpace.section, bottom = if (tight) 0.dp else DioFreezeSpace.tight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.CenterVertically) {
            Waveform(if (c.isDark) c.energyInk else Color(0xFF17A39C), if (tight) 18.dp else 22.dp)
            Spacer(Modifier.width(DioFreezeSpace.tight))
            Text(title, style = if (tight) DioLookType.sectionTitle else DioFreezeType.title, color = c.ink)
            if (dot) { Spacer(Modifier.width(6.dp)); Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFFE5484D)).clearAndSetSemantics { }) }
            Spacer(Modifier.width(6.dp))
            Text("$count", style = DioFreezeType.meta, color = c.inkSoft)
        }
        if (canExpand) Row(
            Modifier.defaultMinSize(minHeight = if (tight) 30.dp else DioFreezeSpace.touch).clip(DioFreezeShape.pill)
                .clickable(role = Role.Button, onClickLabel = if (expanded) "Show fewer" else "View all $count", onClick = onToggle)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (expanded) DioLookCopy.SHOW_FEWER else DioLookCopy.VIEW_ALL, style = if (tight) DioLookType.viewAll else DioFreezeType.chip.copy(fontSize = 13.sp), color = c.ink)
            Icon((if (expanded) RiyoGlyphs.ChevronUp else RiyoGlyphs.ChevronRight).vector, contentDescription = null, tint = c.ink, modifier = Modifier.size(16.dp))
        }
    }
}

/** The leading icon of a row: the source app's own icon, or a coloured circle with its initial; the band's sign when the app is not known. */
@Composable
internal fun RowLeading(app: BubbleApp?, band: DialBand, size: Dp = 48.dp) {
    val c = DioFreezeTheme.colors
    if (app != null) { LookAppIcon(app.packageName, app.label, size); return }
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
internal fun RowTrailing(band: DialBand, time: String?, inline: Boolean = false, topPad: Dp = 6.dp) {
    val c = DioFreezeTheme.colors
    val chip: @Composable () -> Unit = {
        Text(
            DioLookModel.chip(band), style = DioLookType.chip, color = DioLookSurface.chipInk(band, c.isDark), maxLines = 1,
            modifier = Modifier.clip(DioFreezeShape.pill).background(DioLookSurface.chipBg(band, c.isDark)).padding(horizontal = 9.dp, vertical = 3.dp),
        )
    }
    if (inline) {
        // Large font: the chip and the time sit under the row's own lines so the words keep their width.
        Row(Modifier.padding(top = topPad), verticalAlignment = Alignment.CenterVertically) {
            chip()
            if (time != null) Text(time, style = DioFreezeType.meta, color = c.inkSoft, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
        }
    } else Column(horizontalAlignment = Alignment.End) {
        chip()
        if (time != null) Text(time, style = DioLookType.chip, color = c.inkSoft, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
    }
}

/** "What's Changing": real changes as small cards, three across (a sideways row at a large font), with "View all". */
@Composable
internal fun LookChanges(changes: List<DioChange>, now: Long, zone: ZoneId, onOpen: (DioChange) -> Unit, onViewAll: () -> Unit) {
    val c = DioFreezeTheme.colors
    val large = !normalFont()
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(top = if (large) DioFreezeSpace.section else 2.dp, bottom = if (large) DioFreezeSpace.tight else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.CenterVertically) {
                Sparkle(Color(0xFFE0A21B), if (large) 22.dp else 19.dp)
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
                val ago = DioTime.ago(ch.at, now, zone)
                Column(
                    lookCard(if (large) Modifier.width(200.dp) else Modifier.weight(1f).fillMaxHeight(), shape = RoundedCornerShape(16.dp))
                        .clickable(role = Role.Button, onClickLabel = "Open ${ch.title}") { onOpen(ch) }
                        .semantics(mergeDescendants = true) { contentDescription = "$label: ${ch.title}. ${ch.line}. ${DioTime.point(ch.at, now, zone)}." }
                        .padding(if (large) 10.dp else 6.dp),
                ) {
                    // The mockup's card: the coloured badge at the left of the title; under it the kind and when; then the real line.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ChangeBadge(ch.type, if (large) 30.dp else 20.dp)
                        Spacer(Modifier.width(5.dp))
                        Text(ch.title, style = (if (large) DioFreezeType.rowTitle else DioLookType.changeTitle).copy(fontWeight = FontWeight.Bold), color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    }
                    Text("$label \u00B7 $ago", style = if (large) DioFreezeType.meta else DioLookType.changeLine, color = tone.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                    Text(ch.line, style = if (large) DioFreezeType.meta else DioLookType.changeLine, color = c.inkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (!large) repeat(3 - changes.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
