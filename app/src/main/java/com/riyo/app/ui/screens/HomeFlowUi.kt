package com.riyo.app.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riyo.app.domain.engine.PulseLevel
import com.riyo.app.ui.FlowBand
import com.riyo.app.ui.FlowKind
import com.riyo.app.ui.FlowObject
import com.riyo.app.ui.FlowZone
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.design.LogoVariant
import com.riyo.app.ui.design.RiyoLogo
import com.riyo.app.ui.theme.RiyoTheme

/*
 * HOME — the header, the Riyo glyph, the Attention Flow (NOW · NEXT · LATER as three zones along one flowing line),
 * the compact signal and the life signal. Presentation of what the domain decided; nothing here ranks anything.
 */

/** Quiet header: the day and time, the mode only when it isn't Normal, and Riyo's glyph (→ Riyo Centre). */
@Composable
internal fun HomeTop(now: Long, mode: com.riyo.app.domain.model.AttentionMode, onEndMode: () -> Unit, waits: Boolean, onRiyo: () -> Unit) {
    val c = RiyoTheme.colors
    val t = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault())
    val day = t.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)
    val date = t.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM", java.util.Locale.ENGLISH))
    val time = com.riyo.app.ui.components.formatTime(now)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
            Text(day, style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
            Text("$date · $time", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
            if (mode != com.riyo.app.domain.model.AttentionMode.NORMAL) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(mode.label.uppercase(), style = MaterialTheme.typography.labelMedium, color = c.teal, letterSpacing = 1.4.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(c.teal.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 4.dp))
                TextButton(onClick = onEndMode, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Back to Normal", color = c.teal) }
            }
        }
        RiyoGlyphButton(waits, onRiyo)
    }
}

/**
 * Riyo's own glyph: the intelligence layer, one tap to the Riyo Centre. Quiet when nothing waits; a small calm dot
 * when something does. No count, no red, no motion: never a reason to feel urgency.
 */
@Composable
internal fun RiyoGlyphButton(waits: Boolean, onClick: () -> Unit) {
    val c = RiyoTheme.colors
    Box(Modifier.size(48.dp).clip(CircleShape).background(c.surface.copy(alpha = 0.7f))
        .clickable(role = Role.Button, onClickLabel = "Open Riyo Centre", onClick = onClick)
        .semantics { contentDescription = if (waits) "Riyo Centre, something is waiting" else "Riyo Centre" },
        contentAlignment = Alignment.Center) {
        RiyoLogo(LogoVariant.EMBLEM, height = 24.dp)
        if (waits) Box(Modifier.align(Alignment.TopEnd).padding(top = 9.dp, end = 9.dp).size(8.dp).clip(CircleShape).background(c.teal))
    }
}

/**
 * THE ATTENTION FLOW: one line flowing down through NOW → NEXT → LATER. Each zone is a point on the line, strongest
 * at NOW and fading toward LATER; objects hang off it at the weight of their zone. Empty zones are left out.
 */
@Composable
internal fun AttentionFlow(
    bands: List<FlowBand>,
    pulse: PulseLevel,
    onOpen: (FlowObject) -> Unit,
    actions: @Composable (FlowObject) -> Unit,
    expanded: Set<FlowZone>,
    onExpand: (FlowZone) -> Unit,
    waitingObject: @Composable (FlowObject) -> Unit,
    /** Invitations keep their own card and real actions (a moment: call or message; Lio: a one-tap yes). */
    invite: @Composable (FlowObject) -> Unit = {},
) {
    val c = RiyoTheme.colors
    val nodes = remember { mutableStateMapOf<FlowZone, Float>() }
    val visible = bands.filter { it.objects.isNotEmpty() }
    val warm = when (pulse) { PulseLevel.STRONG, PulseLevel.PRESENT -> c.sun; PulseLevel.GENTLE -> c.teal; PulseLevel.STILL -> c.aqua }
    Column(Modifier.fillMaxWidth()
        .drawBehind {
            // The flow: an organic line through the zone points, fading as it goes further ahead.
            val ys = visible.mapNotNull { b -> nodes[b.zone]?.let { b.zone to it } }
            if (ys.isEmpty()) return@drawBehind
            val x0 = 14.dp.toPx()
            val top = ys.first().second
            val bottom = size.height - 8.dp.toPx()
            val path = Path().apply {
                moveTo(x0, top)
                var y = top
                var k = 0
                while (y < bottom) {
                    val ny = (y + 120.dp.toPx()).coerceAtMost(bottom)
                    val sway = (if (k % 2 == 0) 1 else -1) * 7.dp.toPx()
                    cubicTo(x0 + sway, y + (ny - y) / 3, x0 - sway, y + 2 * (ny - y) / 3, x0, ny)
                    y = ny; k++
                }
            }
            drawPath(path, Brush.verticalGradient(listOf(warm.copy(alpha = 0.7f), c.teal.copy(alpha = 0.45f), c.textMuted.copy(alpha = 0.15f)), startY = top, endY = bottom),
                style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            ys.forEach { (z, y) ->
                val (r, col) = when (z) { FlowZone.NOW -> 7.dp.toPx() to warm; FlowZone.NEXT -> 5.5.dp.toPx() to c.teal; FlowZone.LATER -> 4.5.dp.toPx() to c.textMuted }
                drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.35f), Color.Transparent), center = Offset(x0, y), radius = r * 3f), r * 3f, Offset(x0, y))
                drawCircle(col, r, Offset(x0, y))
            }
        }
        .semantics(mergeDescendants = false) {}) {
        visible.forEach { band ->
            val open = band.zone in expanded
            Column(Modifier.fillMaxWidth().padding(start = 36.dp, bottom = 18.dp).animateContentSize()) {
                ZoneLabel(band, Modifier.onGloballyPositioned { nodes[band.zone] = it.positionInParent().y + it.size.height / 2f })
                (if (open) band.objects else band.shown).forEach { o ->
                    when (o.kind) {
                        FlowKind.WAITING -> waitingObject(o)
                        FlowKind.INVITE -> Box(Modifier.padding(bottom = 8.dp)) { invite(o) }
                        else -> FlowObjectRow(o, onOpen = { onOpen(o) }, actions = { actions(o) })
                    }
                }
                if (band.more > 0) TextButton(onClick = { onExpand(band.zone) }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                    Text(if (open) "Show less" else "+ ${band.more} more", color = c.teal)
                }
            }
        }
    }
}

@Composable
private fun ZoneLabel(band: FlowBand, modifier: Modifier) {
    val c = RiyoTheme.colors
    val tone = when (band.zone) { FlowZone.NOW -> c.sun; FlowZone.NEXT -> c.teal; FlowZone.LATER -> c.textMuted }
    val hint = when (band.zone) { FlowZone.NOW -> "Needs you now"; FlowZone.NEXT -> "Coming up"; FlowZone.LATER -> "Further ahead" }
    Row(modifier.padding(bottom = 8.dp).semantics(mergeDescendants = true) { heading(); contentDescription = "${band.zone.label}, ${band.objects.size}, $hint" },
        verticalAlignment = Alignment.CenterVertically) {
        Text(band.zone.name, style = MaterialTheme.typography.labelLarge, color = tone, letterSpacing = 1.6.sp, fontWeight = FontWeight.SemiBold)
        Text("  ${band.objects.size}", style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
        Text("  ·  $hint", style = MaterialTheme.typography.labelMedium, color = c.textMuted)
    }
}

/**
 * One object in the flow: SOURCE (the app's own icon and name) · EVENT or WHO in Riyo's words · WHEN. NOW objects carry
 * the strongest weight and their real actions; NEXT is lighter; LATER is quietest. Never the message text.
 */
@Composable
internal fun FlowObjectRow(o: FlowObject, onOpen: () -> Unit, actions: @Composable () -> Unit) {
    val c = RiyoTheme.colors
    val strong = o.zone == FlowZone.NOW
    val iconSize = when (o.zone) { FlowZone.NOW -> 40.dp; FlowZone.NEXT -> 34.dp; FlowZone.LATER -> 30.dp }
    val bg = when (o.zone) { FlowZone.NOW -> c.surface.copy(alpha = 0.6f); FlowZone.NEXT -> c.surface.copy(alpha = 0.32f); FlowZone.LATER -> Color.Transparent }
    val accent = if (o.needsYou) c.sun else c.teal
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(20.dp)).background(bg)) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open", onClick = onOpen)
            .semantics(mergeDescendants = true) {
                contentDescription = listOfNotNull(o.appName, o.title, o.detail, o.meta, if (o.predicted) "Riyo noticed, a pattern, not a plan" else null).joinToString(", ")
            }
            .padding(horizontal = if (o.zone == FlowZone.LATER) 4.dp else 14.dp, vertical = if (strong) 12.dp else 9.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (o.packageName != null) AppIcon(o.packageName, o.appName ?: "", iconSize)
            else Box(Modifier.size(iconSize).clip(CircleShape).background(c.olive.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                RiyoLogo(LogoVariant.EMBLEM, height = iconSize * 0.55f)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    o.appName?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)) }
                    if (o.predicted) Text("RIYO NOTICED", style = MaterialTheme.typography.labelSmall, color = c.olive, letterSpacing = 1.sp,
                        modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(8.dp)).background(c.olive.copy(alpha = 0.14f)).padding(horizontal = 6.dp, vertical = 2.dp))
                }
                Text(o.title, style = if (strong) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                    color = if (o.predicted) c.textSecondary else if (strong && o.needsYou) c.textPrimary else c.textPrimary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                o.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            Spacer(Modifier.width(8.dp))
            Text(o.meta, style = MaterialTheme.typography.labelSmall, color = if (strong && o.needsYou) accent else c.textMuted, textAlign = TextAlign.End, maxLines = 1)
        }
        if (strong) Box(Modifier.padding(start = 66.dp, end = 8.dp, bottom = 4.dp)) { actions() }
    }
}

/** "481 notifications · 37 surfaced · 444 kept out of your way": Riyo's work in one quiet line (→ Spio). */
@Composable
internal fun SignalLine(received: Int, surfaced: Int, kept: Int, onOpen: () -> Unit) {
    val c = RiyoTheme.colors
    val parts = listOfNotNull("${com.riyo.app.domain.engine.NotificationSignal.compact(received)} notifications",
        "$surfaced surfaced", kept.takeIf { it > 0 }?.let { "${com.riyo.app.domain.engine.NotificationSignal.compact(it)} kept out of your way" })
    Text(parts.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = c.textSecondary, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClickLabel = "Open Spio", onClick = onOpen)
            .padding(vertical = 10.dp, horizontal = 8.dp).semantics { contentDescription = "Today in your digital world: " + parts.joinToString(", ") + ". Opens Spio." })
}

/**
 * THE LIFE SIGNAL: Spio · Srio · Lio · Trio as one connected strip (not four dashboards). Each part opens its world;
 * a world without data is left out.
 */
@Composable
internal fun LifeSignal(g: com.riyo.app.domain.engine.HomeGlimpsesView, onOpen: (com.riyo.app.domain.engine.GlimpseKind) -> Unit) {
    val c = RiyoTheme.colors
    if (g.glimpses.isEmpty()) return
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.surface.copy(alpha = 0.45f)).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        g.glimpses.forEachIndexed { i, gl ->
            if (i > 0) Box(Modifier.size(width = 14.dp, height = 1.5.dp).background(c.divider))
            val tone = when (gl.kind) {
                com.riyo.app.domain.engine.GlimpseKind.SPIO -> c.terracotta
                com.riyo.app.domain.engine.GlimpseKind.SRIO -> c.teal
                com.riyo.app.domain.engine.GlimpseKind.LIO -> c.sun
                com.riyo.app.domain.engine.GlimpseKind.TRIO -> c.olive
            }
            Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClickLabel = "Open ${gl.kind.label}") { onOpen(gl.kind) }
                .semantics(mergeDescendants = true) { contentDescription = "${gl.kind.label}: ${gl.value}, ${gl.line}" }
                .padding(vertical = 10.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(tone))
                    Spacer(Modifier.width(5.dp))
                    Text(gl.kind.label.uppercase(), style = MaterialTheme.typography.labelSmall, color = c.textMuted, letterSpacing = 1.1.sp, maxLines = 1)
                }
                Text(gl.value, style = MaterialTheme.typography.titleMedium, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                Text(gl.short, style = MaterialTheme.typography.labelSmall, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** At most one observation: a mirror from your own evidence, never advice. */
@Composable
internal fun ObservationLine(text: String) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Text("RIYO NOTICED", style = MaterialTheme.typography.labelSmall, color = c.olive, letterSpacing = 1.sp, modifier = Modifier.padding(top = 2.dp, end = 10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
    }
}
