package com.riyo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.engine.SpaceLens
import com.riyo.app.domain.engine.SpaceVolume
import com.riyo.app.ui.components.glyph
import com.riyo.app.ui.components.spaceAccent
import com.riyo.app.ui.components.spaceGlyph
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.design.RiyoIconTile
import com.riyo.app.ui.design.RiyoSegmented
import com.riyo.app.ui.design.RiyoSurface
import com.riyo.app.ui.theme.RiyoRadius
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme
import com.riyo.app.ui.theme.tint

/*
 * Phase 4D — Spaces, as lenses. Spaces that need you are large and first; calm ones sit two by two;
 * silent ones fold into one row. Each card leads with its own answer, not a counter.
 */

internal fun SpaceLens.glyph(): RiyoGlyph = summary.custom?.let { spaceGlyph(it.icon) } ?: summary.space!!.glyph()
@Composable internal fun SpaceLens.tint(): Color = summary.custom?.let { spaceAccent(it.accent) } ?: summary.space!!.tint()

/** Seven days as seven small bars (today last, solid). Activity only. */
@Composable
internal fun SpacePulse(pulse: List<Int>, tint: Color, modifier: Modifier = Modifier, height: Int = 28) {
    val c = RiyoTheme.colors
    val max = (pulse.maxOrNull() ?: 0).coerceAtLeast(1)
    Row(modifier.height(height.dp).semantics { contentDescription = "Last 7 days: ${pulse.joinToString(", ")} notifications" },
        horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        pulse.forEachIndexed { i, v ->
            val h = if (v == 0) 3f else 4f + (height - 4f) * v / max
            Box(Modifier.width(6.dp).height(h.dp).clip(RoundedCornerShape(3.dp))
                .background(if (i == pulse.lastIndex) tint else if (v == 0) c.chartTrack else tint.copy(alpha = 0.35f)))
        }
    }
}

/** A Space that needs you, or has something live or due soon: full width, its answer first. */
@Composable
internal fun ActiveSpaceCard(l: SpaceLens, onOpen: () -> Unit, onQuiet: () -> Unit, onDecline: () -> Unit) {
    val c = RiyoTheme.colors
    val tint = l.tint()
    RiyoSurface(onClick = onOpen, padding = PaddingValues(RiyoSpacing.l)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RiyoIconTile(l.glyph(), tint, size = 44.dp)
                Spacer(Modifier.width(RiyoSpacing.s))
                Column(Modifier.weight(1f)) {
                    Text(l.label, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    if (l.summary.needsAttention > 0) Text("${l.summary.needsAttention} need${if (l.summary.needsAttention == 1) "s" else ""} you",
                        style = MaterialTheme.typography.labelMedium, color = c.attention)
                    else Text(l.summary.notificationsLine, style = MaterialTheme.typography.labelMedium, color = c.textMuted)
                }
                SpacePulse(l.pulse, tint)
            }
            l.lens?.let {
                Spacer(Modifier.height(RiyoSpacing.s))
                Text(it, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            VolumeNote(l)
            if (l.suggestQuiet) QuietSuggestion(l, onQuiet, onDecline)
        }
    }
}

/** A calm Space (activity, nothing for you): compact, two by two. */
@Composable
internal fun CalmSpaceCard(l: SpaceLens, modifier: Modifier, onOpen: () -> Unit) {
    val c = RiyoTheme.colors
    val tint = l.tint()
    RiyoSurface(modifier, onClick = onOpen, padding = PaddingValues(RiyoSpacing.m)) {
        Column {
            Row(verticalAlignment = Alignment.Top) {
                RiyoIconTile(l.glyph(), tint, size = 36.dp)
                Spacer(Modifier.weight(1f))
                SpacePulse(l.pulse, tint, height = 22)
            }
            Spacer(Modifier.height(RiyoSpacing.s))
            Text(l.label, style = MaterialTheme.typography.titleSmall, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(l.lens ?: l.summary.notificationsLine, style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (l.volume != SpaceVolume.SMART) Text(l.volume.label, style = MaterialTheme.typography.labelSmall, color = c.teal)
        }
    }
}

/** Every silent Space in one row. */
@Composable
internal fun QuietSpacesRow(quiet: List<SpaceLens>, onOpen: (SpaceLens) -> Unit) {
    val c = RiyoTheme.colors
    RiyoSurface(padding = PaddingValues(vertical = RiyoSpacing.m)) {
        Column {
            Text("Quiet today", style = MaterialTheme.typography.labelMedium, color = c.textMuted, modifier = Modifier.padding(horizontal = RiyoSpacing.l))
            Spacer(Modifier.height(RiyoSpacing.xs))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = RiyoSpacing.m),
                horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
                quiet.forEach { l ->
                    Row(Modifier.clip(CircleShape).background(c.surfaceMuted).clickable { onOpen(l) }.padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        RiyoIconTile(l.glyph(), l.tint(), size = 24.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(l.label, style = MaterialTheme.typography.labelLarge, color = c.textPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun VolumeNote(l: SpaceLens) {
    if (l.volume == SpaceVolume.SMART) return
    Text(l.volume.detail, style = MaterialTheme.typography.labelMedium, color = RiyoTheme.colors.teal,
        modifier = Modifier.padding(top = RiyoSpacing.xs))
}

/** "Mostly offers this week. Hold quietly?": one tap; "Not now" means not asked again. */
@Composable
internal fun QuietSuggestion(l: SpaceLens, onQuiet: () -> Unit, onDecline: () -> Unit) {
    val c = RiyoTheme.colors
    Column(Modifier.padding(top = RiyoSpacing.s).fillMaxWidth().clip(RoundedCornerShape(RiyoRadius.medium)).background(c.aquaContainer.copy(alpha = 0.6f))
        .padding(horizontal = RiyoSpacing.m, vertical = RiyoSpacing.s)) {
        Text("${l.noisePercent}% of ${l.label} was low priority this week. Hold it quietly? Real updates still come through.",
            style = MaterialTheme.typography.bodySmall, color = c.textPrimary)
        Row {
            TextButton(onClick = onQuiet, contentPadding = PaddingValues(horizontal = 0.dp)) { Text("Hold quietly") }
            Spacer(Modifier.width(RiyoSpacing.m))
            TextButton(onClick = onDecline, contentPadding = PaddingValues(horizontal = 0.dp)) { Text("Not now", color = c.textSecondary) }
        }
    }
}

/** The dial on a Space's own page: Always through / Smart / Quiet. */
@Composable
internal fun VolumeDial(volume: SpaceVolume, onPick: (SpaceVolume) -> Unit) {
    val c = RiyoTheme.colors
    Column {
        RiyoSegmented(SpaceVolume.entries.map { it.short }, SpaceVolume.entries.indexOf(volume), { onPick(SpaceVolume.entries[it]) })
        Text(volume.detail, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
    }
}

/** The top of a Space's page: its answer, its week, and its dial. Replaces the counts card. */
@Composable
internal fun SpaceLensHeader(l: SpaceLens, onVolume: (SpaceVolume) -> Unit, onQuiet: () -> Unit, onDecline: () -> Unit) {
    val c = RiyoTheme.colors
    val tint = l.tint()
    RiyoSurface {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RiyoIconTile(l.glyph(), tint, size = 52.dp)
                Spacer(Modifier.width(RiyoSpacing.m))
                Column(Modifier.weight(1f)) {
                    Text("Today", style = MaterialTheme.typography.labelMedium, color = c.textMuted)
                    l.statLines().forEachIndexed { i, line ->
                        com.riyo.app.ui.design.RiyoStatLine(line, numberColor = if (i == l.statLines().lastIndex && l.summary.needsAttention > 0) c.attention else c.teal)
                    }
                    l.lens?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp)) }
                }
            }
            Spacer(Modifier.height(RiyoSpacing.m))
            Row(verticalAlignment = Alignment.Bottom) {
                Text("This week", style = MaterialTheme.typography.labelMedium, color = c.textMuted, modifier = Modifier.weight(1f))
                SpacePulse(l.pulse, tint, height = 34)
            }
            Spacer(Modifier.height(RiyoSpacing.m))
            VolumeDial(l.volume, onVolume)
            if (l.suggestQuiet) QuietSuggestion(l, onQuiet, onDecline)
        }
    }
}

/** The real stats for a Space, most telling first (contract §30): activity, then what needs attention. */
internal fun SpaceLens.statLines(): List<String> =
    listOf(summary.notificationsLine) + summary.stats.map { it.text } +
        listOfNotNull(summary.attentionLine.takeIf { summary.needsAttention > 0 })

/**
 * A Space card, STATS FIRST (contract §29–30): real counts lead; the Space's own headline is a quiet
 * secondary line; the 7-day pulse shows its rhythm. Activity, never message content.
 */
@Composable
internal fun SpaceStatsCard(l: SpaceLens, modifier: Modifier, onOpen: () -> Unit) {
    val c = RiyoTheme.colors
    val tint = l.tint()
    RiyoSurface(modifier, onClick = onOpen, padding = PaddingValues(RiyoSpacing.m)) {
        Column {
            Row(verticalAlignment = Alignment.Top) {
                RiyoIconTile(l.glyph(), tint, size = 36.dp)
                Spacer(Modifier.weight(1f))
                SpacePulse(l.pulse, tint, height = 22)
            }
            Spacer(Modifier.height(RiyoSpacing.s))
            Text(l.label, style = MaterialTheme.typography.titleSmall, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            l.statLines().forEachIndexed { i, line ->
                com.riyo.app.ui.design.RiyoStatLine(line, numberColor = if (i == l.statLines().lastIndex && l.summary.needsAttention > 0) c.attention else c.teal)
            }
            l.lens?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp)) }
            if (l.volume != SpaceVolume.SMART) Text(l.volume.label, style = MaterialTheme.typography.labelSmall, color = c.teal, modifier = Modifier.padding(top = 2.dp))
        }
    }
}
