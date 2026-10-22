package com.riyo.app.ui.dio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIconTile
import com.riyo.app.ui.screens.RiyoGlyphButton
import com.riyo.app.ui.screens.RiyoScaffold

/*
 * DIO PROTOTYPE SURFACES — the shared building blocks every Dio prototype screen uses (landing, dashboard, areas,
 * situations, threads, changes, archive). Soft rounded surfaces separated by tone, never shadow or blur.
 * Every tappable element is at least 48dp, has a role and a label; meaning is never carried by colour alone.
 */

/**
 * 0.56.1: the "Prototype ·" chips are review aids, not part of a shipped screen. They are drawn only where this is true:
 * the sample galleries provide true; tests that check a chip set [PrototypeMarkers.shownByDefault].
 */
object PrototypeMarkers { @Volatile var shownByDefault: Boolean = false }
/** null = follow [PrototypeMarkers.shownByDefault] (read each time, so tests can switch it); the galleries provide true. */
val LocalPrototypeMarkers = androidx.compose.runtime.compositionLocalOf<Boolean?> { null }
@Composable fun prototypeMarkersShown(): Boolean = LocalPrototypeMarkers.current ?: PrototypeMarkers.shownByDefault

/** The visible marker for anything outside signed rev 2.6 (docs/prototype/PROTOTYPE_CONFLICTS.md); hidden unless [LocalPrototypeMarkers]. */
@Composable
fun PrototypeMarker(modifier: Modifier = Modifier, label: String = "Prototype") {
    if (!prototypeMarkersShown()) return
    val c = DioTheme.colors
    Text(
        label, style = DioType.marker, color = c.markerInk, maxLines = 1, softWrap = false,
        modifier = modifier.clip(DioShape.pill).border(1.dp, c.markerOutline, DioShape.pill)
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .semantics { contentDescription = "$label: proposed, not part of the signed DIO V1 specification" },
    )
}

/** A soft rounded surface. Tappable when [onClick] is set (then it reads as one button with [clickLabel]). */
@Composable
fun DioSurface(
    modifier: Modifier = Modifier,
    raised: Boolean = false,
    onClick: (() -> Unit)? = null,
    clickLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = DioTheme.colors
    Column(
        modifier.fillMaxWidth().clip(DioShape.surface)
            .background((if (raised) c.surfaceRaised else c.surface).copy(alpha = com.riyo.app.ui.design.LocalHomeGlass.current))
            .border(1.dp, c.hairline, DioShape.surface)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = clickLabel, onClick = onClick) else Modifier)
            .padding(DioSpace.inset),
        content = content,
    )
}

/** A section header: quiet uppercase label, optional Prototype marker. Read as a heading. */
@Composable
fun DioSectionHeader(title: String, modifier: Modifier = Modifier, prototype: Boolean = false, trailing: (@Composable () -> Unit)? = null) {
    val c = DioTheme.colors
    Row(modifier.fillMaxWidth().padding(top = DioSpace.section, bottom = DioSpace.tight, start = DioSpace.hair),
        verticalAlignment = Alignment.CenterVertically) {
        // Integration fix (emulator pass): a long title wraps in its own space and the marker never breaks mid-word.
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(title.uppercase(), style = DioType.section, color = c.inkSoft, modifier = Modifier.weight(1f, fill = false).semantics { heading() })
            if (prototype) { Spacer(Modifier.width(DioSpace.tight)); PrototypeMarker() }
        }
        trailing?.invoke()
    }
}

/** One entry into a deeper place: sign, title, one line of what is there, a chevron. */
@Composable
fun DioEntryRow(
    glyph: RiyoGlyph, tint: Color, title: String, body: String?,
    modifier: Modifier = Modifier, prototype: Boolean = false, onClick: () -> Unit,
) {
    val c = DioTheme.colors
    Row(
        modifier.fillMaxWidth().defaultMinSize(minHeight = DioSpace.row).clip(DioShape.row)
            .clickable(role = Role.Button, onClickLabel = "Open $title", onClick = onClick)
            .padding(horizontal = DioSpace.hair, vertical = DioSpace.tight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RiyoIconTile(glyph, tint, size = 44.dp)
        Spacer(Modifier.width(DioSpace.gap))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = DioType.rowTitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (prototype) { Spacer(Modifier.width(DioSpace.tight)); PrototypeMarker() }
            }
            if (body != null) Text(body, style = DioType.body, color = c.inkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(RiyoGlyphs.ChevronRight.vector, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(20.dp))
    }
}

/** A tile for a 2-column grid of entries (Situations, Threads, Changes, Archive). */
@Composable
fun DioEntryTile(glyph: RiyoGlyph, tint: Color, title: String, body: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = DioTheme.colors
    Column(
        modifier.defaultMinSize(minHeight = 112.dp).clip(DioShape.tile).background(c.surface).border(1.dp, c.hairline, DioShape.tile)
            .clickable(role = Role.Button, onClickLabel = "Open $title", onClick = onClick)
            .padding(DioSpace.inset),
        verticalArrangement = Arrangement.spacedBy(DioSpace.tight),
    ) {
        RiyoIconTile(glyph, tint, size = 36.dp)
        Text(title, style = DioType.rowTitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(body, style = DioType.caption, color = c.inkSoft, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * An honest empty state. Describes Riyo's own record ("Riyo kept…", "appears here"), never "quiet", "nothing happened"
 * or "arrived" (Phase 3 wording review §C).
 */
@Composable
fun DioEmptyState(title: String, body: String?, modifier: Modifier = Modifier, glyph: RiyoGlyph? = null) {
    val c = DioTheme.colors
    Column(modifier.fillMaxWidth().clip(DioShape.surface).background(c.surfaceSunk.copy(alpha = 0.5f)).padding(DioSpace.inset),
        verticalArrangement = Arrangement.spacedBy(DioSpace.hair)) {
        if (glyph != null) RiyoIconTile(glyph, c.inkFaint, size = 36.dp)
        Text(title, style = DioType.rowTitle, color = c.ink)
        if (body != null) Text(body, style = DioType.body, color = c.inkSoft)
    }
}

/** Riyo cannot fully see (coverage). Always words plus a sign, and an action when there is one. */
@Composable
fun DioCoverageNotice(title: String, body: String, modifier: Modifier = Modifier, paused: Boolean = false,
                      actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    val c = DioTheme.colors
    Row(
        modifier.fillMaxWidth().clip(DioShape.surface).background(c.coverageContainer.copy(alpha = com.riyo.app.ui.design.LocalHomeGlass.current))
            .then(if (onAction != null) Modifier.clickable(role = Role.Button, onClickLabel = actionLabel, onClick = onAction) else Modifier)
            .padding(DioSpace.inset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RiyoIconTile(if (paused) DioIcons.Paused else DioIcons.Coverage, c.coverage, size = 40.dp)
        Spacer(Modifier.width(DioSpace.gap))
        Column(Modifier.weight(1f)) {
            Text(title, style = DioType.rowTitle, color = c.ink)
            Text(body, style = DioType.body, color = c.inkSoft)
            if (actionLabel != null && onAction != null) Text(actionLabel, style = DioType.rowTitle, color = c.teal, modifier = Modifier.padding(top = DioSpace.hair))
        }
    }
}

/**
 * The shared Dio page frame for every prototype screen except the landing: Riyo's scaffold (back, title, subtitle)
 * with the Prototype marker under the title when [prototype].
 */
@Composable
fun DioScaffold(
    title: String,
    nav: Nav,
    subtitle: String? = null,
    prototype: Boolean = true,
    content: LazyListScope.() -> Unit,
) {
    RiyoScaffold(
        title = title, onBack = nav::back, subtitle = subtitle,
        top = if (prototype) ({ PrototypeMarker(Modifier.padding(bottom = DioSpace.tight)) }) else null,
        content = content,
    )
}

/** The landing's frame: tab root (no back), Riyo's glyph to the Centre, the Prototype marker. */
@Composable
internal fun DioLandingFrame(nav: Nav, title: String, subtitle: String, content: LazyListScope.() -> Unit) {
    RiyoScaffold(
        title = title, onBack = null, subtitle = subtitle,
        actions = { RiyoGlyphButton(false) { nav.to(Routes.CENTRE) } },
        top = { PrototypeMarker(Modifier.padding(bottom = DioSpace.tight), label = "Prototype · D4 design") },
        content = content,
    )
}

/**
 * Placeholder body for a route another stage fills. Says plainly what is not built yet; shows no invented data.
 * [owner] names the stream (docs/prototype/FILES.md).
 */
fun LazyListScope.dioStubBody(what: String, owner: String, more: (@Composable ColumnScope.() -> Unit)? = null) {
    item(key = "dio-stub") {
        DioEmptyState("Not built yet", "$what This prototype surface is built by the $owner stream.", glyph = DioIcons.Prototype)
    }
    if (more != null) item(key = "dio-stub-more") { Column(Modifier.fillMaxWidth().padding(top = DioSpace.gap), content = more) }
}

/** A small spacer box used between landing sections. */
@Composable
internal fun DioGap() = Box(Modifier.size(DioSpace.tight))
