package com.riyo.app.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/*
 * COMMERCIAL UX V2 KIT (DIO V2, 25 Oct 2026). Three small reusable pieces for the four layers of the directive, so Dio,
 * Fio, Lio, Mio and Rio say the same things the same way:
 *
 *  - GlanceCard    GLANCE: one title and one sentence (and at most one action). The honest state card ("Riyo needs
 *                  notification access", "Paused") is one of these.
 *  - AwarenessRow  EXPLORE: a row that says what it is, its state in words, and opens something. 48 dp minimum.
 *  - EvidenceSheet EVIDENCE: "why am I seeing this", in a sentence, with optional lines of evidence one level down.
 *
 * Colours come in as [GlanceColors] (defaults from Material), so a domain with its own theme passes its tokens. Every piece
 * has one merged spoken sentence and meets the 48 dp touch rule; none draws a number the caller did not hand it.
 */

/** The five colours the kit needs. */
data class GlanceColors(val ink: Color, val soft: Color, val surface: Color, val outline: Color, val accent: Color)

@Composable
fun materialGlanceColors(): GlanceColors {
    val s = MaterialTheme.colorScheme
    return GlanceColors(ink = s.onSurface, soft = s.onSurfaceVariant, surface = s.surfaceVariant.copy(alpha = 0.6f), outline = s.outlineVariant, accent = s.primary)
}

/** A button-like text action, at least 48 dp tall and wide. */
@Composable
fun GlanceAction(label: String, onClick: () -> Unit, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier.defaultMinSize(minHeight = 48.dp, minWidth = 48.dp).clip(RoundedCornerShape(24.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) { Text(label, style = MaterialTheme.typography.labelLarge, color = color) }
}

/**
 * GLANCE. [title] and [sentence] read as one phrase. [action] (label, onClick) is optional. [announce] makes it a polite
 * live region (a state that can change while the page is open: access off, paused).
 */
@Composable
fun GlanceCard(
    title: String,
    sentence: String?,
    modifier: Modifier = Modifier,
    colors: GlanceColors = materialGlanceColors(),
    action: Pair<String, () -> Unit>? = null,
    announce: Boolean = false,
) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(colors.surface)
            .border(1.dp, colors.outline, RoundedCornerShape(20.dp))
            .semantics(mergeDescendants = true) {
                contentDescription = listOfNotNull(title, sentence).joinToString(". ").let { if (it.endsWith(".")) it else "$it." }
                if (announce) liveRegion = LiveRegionMode.Polite
            }
            .padding(16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = colors.ink, modifier = Modifier.semantics { heading() })
        if (sentence != null) Text(sentence, style = MaterialTheme.typography.bodyMedium, color = colors.soft, modifier = Modifier.padding(top = 4.dp))
        if (action != null) GlanceAction(action.first, action.second, colors.accent, Modifier.padding(top = 4.dp))
    }
}

/**
 * EXPLORE. A row: [title], an optional [line], an optional state [chip] in words and an optional [leading] icon. One
 * merged spoken sentence ([spoken], else title, line and chip); the whole row is the 48 dp target when [onClick] is given.
 */
@Composable
fun AwarenessRow(
    title: String,
    modifier: Modifier = Modifier,
    line: String? = null,
    chip: String? = null,
    colors: GlanceColors = materialGlanceColors(),
    leading: (@Composable () -> Unit)? = null,
    spoken: String? = null,
    clickLabel: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val said = spoken ?: listOfNotNull(title, line, chip).joinToString(". ").let { "$it." }
    Row(
        modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = clickLabel, onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) { contentDescription = said }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) { leading(); Spacer(Modifier.width(12.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (line != null) Text(line, style = MaterialTheme.typography.bodyMedium, color = colors.soft, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (chip != null) {
            Spacer(Modifier.width(8.dp))
            Text(chip, style = MaterialTheme.typography.labelMedium, color = colors.accent, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 120.dp))
        }
    }
}

/**
 * EVIDENCE. A bottom sheet: [title], one plain [why] sentence, then [lines] (the evidence, if any), then a 48 dp [doneLabel]
 * button. It is the one place a count may appear, because the user asked for it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EvidenceSheet(
    title: String,
    why: String,
    onDismiss: () -> Unit,
    doneLabel: String,
    modifier: Modifier = Modifier,
    lines: List<String> = emptyList(),
    colors: GlanceColors = materialGlanceColors(),
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), modifier = modifier) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = colors.ink, modifier = Modifier.semantics { heading() })
            Text(why, style = MaterialTheme.typography.bodyMedium, color = colors.soft)
            lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.ink) }
            GlanceAction(doneLabel, onDismiss, colors.accent)
        }
    }
}
