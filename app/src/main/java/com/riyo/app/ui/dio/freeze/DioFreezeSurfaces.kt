package com.riyo.app.ui.dio.freeze

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.dio.PrototypeMarker

/*
 * DIO FREEZE — shared surfaces: GlassSurface, OrganicBackground, SourceBadge, FilterChips, section header, AppProvenanceRow.
 * Glass = a translucent fill + hairline border + a faint top sheen. Never real blur, never shadow.
 */

/** A glass surface. Tappable when [onClick] is set (one button, labelled [clickLabel]). */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = DioFreezeShape.card,
    strong: Boolean = false,
    tint: Color? = null,
    onClick: (() -> Unit)? = null,
    clickLabel: String? = null,
    padding: Dp = DioFreezeSpace.inset,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = DioFreezeTheme.colors
    Column(
        modifier.clip(shape)
            .background(if (strong) c.glassStrong else c.glass)
            .then(if (tint != null) Modifier.background(tint) else Modifier)
            .background(Brush.verticalGradient(0f to c.glassSheen, 0.45f to Color.Transparent))
            .border(1.dp, if (strong) c.hairlineStrong else c.hairline, shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = clickLabel, onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/**
 * The organic canvas behind every freeze screen: a navy (night) / cream (dawn) vertical gradient, two very soft glows
 * (cool top-left, warm bottom-right) and a faint fern of leaf strokes at the bottom. Static: drawn once per size.
 */
@Composable
fun OrganicBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit = {}) {
    val c = DioFreezeTheme.colors
    Box(
        modifier.background(c.canvas).drawBehind {
            val w = size.width; val h = size.height
            drawRect(Brush.verticalGradient(listOf(c.canvasTop, c.canvas), endY = h * 0.6f))
            drawCircle(Brush.radialGradient(listOf(c.glowCool, Color.Transparent), center = Offset(w * 0.15f, h * 0.12f), radius = w * 0.9f),
                radius = w * 0.9f, center = Offset(w * 0.15f, h * 0.12f))
            drawCircle(Brush.radialGradient(listOf(c.glowWarm, Color.Transparent), center = Offset(w * 0.95f, h * 0.92f), radius = w * 0.8f),
                radius = w * 0.8f, center = Offset(w * 0.95f, h * 0.92f))
            // A faint fern at the foot of the page: three curved fronds.
            val fern = c.barkLit.copy(alpha = if (c.isDark) 0.10f else 0.14f)
            for (i in 0 until 3) {
                val bx = w * (0.06f + 0.05f * i); val by = h
                val tip = Offset(bx + w * (0.10f + 0.04f * i), h * (0.80f - 0.04f * i))
                val p = Path().apply {
                    moveTo(bx, by)
                    quadraticTo(bx - w * 0.02f, (by + tip.y) / 2f, tip.x, tip.y)
                    quadraticTo(bx + w * 0.06f, (by + tip.y) / 2f, bx + w * 0.02f, by)
                    close()
                }
                drawPath(p, fern)
            }
        },
        content = content,
    )
}

/** A full-bleed freeze page: organic background + content column. */
@Composable
fun DioFreezePage(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) =
    OrganicBackground(modifier.fillMaxSize(), content)

/** A grammar / section header: quiet overline, optional count and Prototype marker. Read as a heading. */
@Composable
fun DioFreezeSectionHeader(title: String, modifier: Modifier = Modifier, count: Int? = null, prototype: Boolean = false, accent: Color? = null) {
    val c = DioFreezeTheme.colors
    Row(
        modifier.fillMaxWidth().padding(top = DioFreezeSpace.section, bottom = DioFreezeSpace.tight)
            .semantics(mergeDescendants = true) { heading() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (accent != null) { Box(Modifier.size(8.dp).clip(CircleShape).background(accent)); Spacer(Modifier.width(DioFreezeSpace.tight)) }
        Text(title.uppercase(), style = DioFreezeType.overline, color = c.inkSoft)
        if (count != null) { Spacer(Modifier.width(6.dp)); Text("$count", style = DioFreezeType.overline, color = c.inkFaint) }
        if (prototype) { Spacer(Modifier.width(DioFreezeSpace.tight)); PrototypeMarker() }
    }
}

/**
 * Provenance chip: the app a situation was observed from. [label] is the app's display name; the package name (if
 * given) only resolves the icon. Spoken as "From {label}".
 */
@Composable
fun SourceBadge(label: String, modifier: Modifier = Modifier, packageName: String? = null, more: Int = 0) {
    val c = DioFreezeTheme.colors
    val spoken = "From $label" + if (more > 0) " and $more other app${if (more == 1) "" else "s"}" else ""
    Row(
        modifier.clip(DioFreezeShape.pill).background(c.glass).border(1.dp, c.hairline, DioFreezeShape.pill)
            .padding(start = if (packageName != null) 3.dp else 8.dp, end = 8.dp, top = 2.dp, bottom = 2.dp)
            .clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (packageName != null) { AppIcon(packageName, label, size = 16.dp); Spacer(Modifier.width(4.dp)) }
        Text(label, style = DioFreezeType.meta, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (more > 0) Text(" +$more", style = DioFreezeType.meta, color = c.inkFaint, maxLines = 1)
    }
}

/** One option of [FilterChips]. */
data class DioFilter(val key: String, val label: String, val count: Int? = null)

/** Pill tabs (mockup: All · Apps · Areas …). Selected = cyan energy fill + border + bold; a role Tab, ≥48dp tall. */
@Composable
fun FilterChips(options: List<DioFilter>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(DioFreezeSpace.tight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { o ->
            val on = o.key == selected
            Box(
                Modifier.defaultMinSize(minHeight = DioFreezeSpace.touch)
                    .selectable(selected = on, role = Role.Tab, onClick = { onSelect(o.key) }),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    Modifier.clip(DioFreezeShape.pill)
                        .background(if (on) c.energyContainer else c.glass)
                        .border(1.dp, if (on) c.energy else c.hairline, DioFreezeShape.pill)
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(o.label, style = DioFreezeType.chip.copy(fontWeight = if (on) DioFreezeType.rowTitle.fontWeight else DioFreezeType.body.fontWeight),
                        color = if (on) c.energyInk else c.inkSoft, maxLines = 1)
                    if (o.count != null) { Spacer(Modifier.width(6.dp)); Text("${o.count}", style = DioFreezeType.meta, color = if (on) c.energyInk else c.inkFaint) }
                }
            }
        }
    }
}

/** One app as provenance (mockup "Apps"): icon, name, and how many situations Riyo built from it. */
@Composable
fun AppProvenanceRow(item: DioAppProvenance.Item, label: String, onOpen: (() -> Unit)?, modifier: Modifier = Modifier, line: String? = null) {
    val c = DioFreezeTheme.colors
    val line = line ?: DioAppProvenance.line(item)
    Row(
        modifier.fillMaxWidth().defaultMinSize(minHeight = DioFreezeSpace.touch + 8.dp).clip(DioFreezeShape.row)
            .then(if (onOpen != null) Modifier.clickable(role = Role.Button, onClickLabel = "Open $label", onClick = onOpen) else Modifier)
            .semantics(mergeDescendants = true) { contentDescription = "$label. $line" }
            .padding(horizontal = DioFreezeSpace.hair, vertical = DioFreezeSpace.tight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(item.pkg, label, size = 32.dp)
        Spacer(Modifier.width(DioFreezeSpace.gap))
        Text(label, style = DioFreezeType.rowTitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(DioFreezeSpace.tight))
        Text(line, style = DioFreezeType.meta, color = if (item.needsMe > 0) c.needsInk else c.inkSoft, maxLines = 1)
        if (onOpen != null) { Spacer(Modifier.width(DioFreezeSpace.tight)); Chevron() }
    }
}

/** A small chevron (decorative). */
@Composable
internal fun Chevron(tint: Color = DioFreezeTheme.colors.inkFaint) {
    Canvas(Modifier.size(width = 8.dp, height = 14.dp).clearAndSetSemantics { }) {
        val p = Path().apply { moveTo(size.width * 0.2f, size.height * 0.15f); lineTo(size.width * 0.8f, size.height * 0.5f); lineTo(size.width * 0.2f, size.height * 0.85f) }
        drawPath(p, tint, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
}

/** A hairline divider for glass lists. */
@Composable
internal fun GlassDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(DioFreezeTheme.colors.hairline))
}

/** The one primary action of a page: a cyan energy pill, 52dp tall, labelled by its text. */
@Composable
fun DioPrimaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    Box(
        modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp).clip(DioFreezeShape.pill).background(c.energyContainer)
            .border(1.dp, c.energy, DioFreezeShape.pill).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = DioFreezeSpace.inset),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = DioFreezeType.rowTitle, color = c.energyInk, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
}

/** A round glass icon button, 48dp, spoken as [label] (back, search, settings). */
@Composable
fun DioIconButton(glyph: com.riyo.app.ui.design.RiyoGlyph, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, strong: Boolean = false) {
    val c = DioFreezeTheme.colors
    Box(
        modifier.size(DioFreezeSpace.touch).clip(DioFreezeShape.pill).background(if (strong) c.glassStrong else c.glass)
            .border(1.dp, c.hairline, DioFreezeShape.pill)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { androidx.compose.material3.Icon(glyph.vector, contentDescription = null, tint = if (strong) c.ink else c.inkSoft, modifier = Modifier.size(22.dp)) }
}
