package com.riyo.app.ui.dio.situations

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.situations.DioPlace
import com.riyo.app.domain.engine.dio.situations.DioSituation
import com.riyo.app.domain.engine.dio.situations.DioSituationKind
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIconTile
import com.riyo.app.ui.dio.DioCoverageNotice
import com.riyo.app.ui.dio.DioIcons
import com.riyo.app.ui.dio.DioShape
import com.riyo.app.ui.dio.DioSource
import com.riyo.app.ui.dio.DioSpace
import com.riyo.app.ui.dio.DioSurface
import com.riyo.app.ui.dio.DioTheme
import com.riyo.app.ui.dio.DioType

/*
 * Shared parts for the stca stream's screens (Situations, Threads, Changes, Archive). Foundation tokens and surfaces
 * only; no colour, radius or spacing of their own. Owned by the stca stream (docs/prototype/FILES.md).
 */

/** The area a notification lives in, from the shared snapshot (the same resolution as the rev 2.6 Dio tab). */
fun DioSource.placeOf(): (RiyoNotification) -> DioPlace? = { n -> spaceOf(n).let { DioPlace(it, areaLabel(it)) } }

/** Coverage first, as on the landing: what Riyo can see decides what these screens may say about absence. */
fun LazyListScope.stcaCoverage(coverage: VisibilityState, nav: Nav) {
    Visibility.headline(coverage)?.let { (title, body) ->
        item(key = "coverage") {
            DioCoverageNotice(
                title, body, paused = coverage == VisibilityState.PAUSED,
                actionLabel = when (coverage) {
                    VisibilityState.NO_ACCESS -> "Turn on notification access"
                    VisibilityState.PAUSED -> "Open privacy settings"
                    else -> null
                },
                onAction = when (coverage) {
                    VisibilityState.NO_ACCESS -> ({ nav.to(Routes.ACCESS) })
                    VisibilityState.PAUSED -> ({ nav.to(Routes.PRIVACY) })
                    else -> null
                },
                modifier = Modifier.padding(bottom = DioSpace.tight),
            )
        }
    }
}

/** A situation's sign. */
fun DioSituation.glyph(): RiyoGlyph = when (kind) {
    DioSituationKind.EVENT -> eventKind?.let(DioIcons::event) ?: DioIcons.Situations
    DioSituationKind.CONVERSATION -> RiyoGlyphs.Thread
    DioSituationKind.DATED -> if (title == "Appointment") RiyoGlyphs.Calendar else RiyoGlyphs.Money
}

@Composable
fun DioSituation.tint(): Color {
    val c = DioTheme.colors
    return when (kind) {
        DioSituationKind.EVENT -> c.teal
        DioSituationKind.CONVERSATION -> c.aqua
        DioSituationKind.DATED -> c.orange
    }
}

/** A soft card for one situation: sign, Riyo's words for what and where it stands, then when · app · area. */
@Composable
fun DioSituationCard(s: DioSituation, showPlace: Boolean = true, onOpen: () -> Unit) {
    val c = DioTheme.colors
    DioSurface(onClick = onOpen, clickLabel = "Open ${s.title}", modifier = Modifier.padding(bottom = DioSpace.tight)) {
        Row(verticalAlignment = Alignment.Top) {
            RiyoIconTile(s.glyph(), s.tint(), size = DioSpace.touch - DioSpace.tight)
            Spacer(Modifier.width(DioSpace.gap))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(DioSpace.hair)) {
                Text(s.title, style = DioType.rowTitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(s.stage, style = DioType.body, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (s.planChange) DioTag("Change to plans")
                s.note?.let { Text(it, style = DioType.body, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                if (s.path.isNotEmpty() && s.pathIndex != null) DioStepDots(s.path, s.pathIndex)
                val meta = listOfNotNull(s.whenLine.takeIf { it != s.stage }, s.appName, s.place?.label?.takeIf { showPlace })
                Text(meta.joinToString(" · "), style = DioType.caption, color = c.inkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** A word tag (never colour alone): an outlined pill in the foundation's marker style. */
@Composable
fun DioTag(text: String) {
    val c = DioTheme.colors
    Text(text, style = DioType.marker, color = c.ink,
        modifier = Modifier.clip(DioShape.pill).border(DioSpace.hair / 4, c.hairline, DioShape.pill)
            .background(c.surfaceSunk).padding(horizontal = DioSpace.tight, vertical = DioSpace.hair / 2))
}

/**
 * Where an event is on its usual path: filled dots up to the current stage, outlined after it. Spoken as words
 * ("Stage 3 of 5: In transit"), and the stage is always written out too, so meaning never rests on the dots.
 */
@Composable
fun DioStepDots(path: List<String>, index: Int) {
    val c = DioTheme.colors
    Row(
        Modifier.padding(vertical = DioSpace.hair).clearAndSetSemantics { contentDescription = "Stage ${index + 1} of ${path.size}: ${path[index]}" },
        horizontalArrangement = Arrangement.spacedBy(DioSpace.hair),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        path.indices.forEach { i -> DioDot(i <= index) }
    }
}

/** One dot: filled (reached) or outlined (not yet). Decorative; the words beside it carry the meaning. */
@Composable
fun DioDot(filled: Boolean) {
    val c = DioTheme.colors
    val dot = Modifier.size(DioSpace.tight).clip(DioShape.pill)
    Box(if (filled) dot.background(c.teal) else dot.border(DioSpace.hair / 4, c.inkFaint, DioShape.pill))
}

/** A quiet caption line under a section (Riyo's reading notes, retention). */
@Composable
fun DioCaption(text: String, modifier: Modifier = Modifier) {
    Text(text, style = DioType.caption, color = DioTheme.colors.inkSoft, modifier = modifier.fillMaxWidth().padding(horizontal = DioSpace.hair, vertical = DioSpace.hair))
}

/** A "Show all n" / "Show fewer" toggle row, 48dp, a button. */
@Composable
fun DioShowMore(expanded: Boolean, total: Int, onToggle: () -> Unit) {
    val c = DioTheme.colors
    val label = if (expanded) "Show fewer" else "Show all $total"
    Text(label, style = DioType.rowTitle.copy(fontWeight = FontWeight.SemiBold), color = c.teal,
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = DioSpace.touch)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onToggle)
            .padding(horizontal = DioSpace.hair, vertical = DioSpace.gap)
            .semantics { contentDescription = label })
}

/** D6: stages are parsed from notifications, never confirmed facts. Shown wherever stages are listed. */
const val DIO_READING_NOTE = "Stages are Riyo's reading of each notification, not a confirmation from the app."
