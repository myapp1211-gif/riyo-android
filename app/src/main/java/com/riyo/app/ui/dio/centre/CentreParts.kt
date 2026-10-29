package com.riyo.app.ui.dio.centre

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.dio.freeze.DioFilter
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.engine.CentreApp
import com.riyo.app.domain.engine.CentreFilter
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.components.formatTime
import com.riyo.app.ui.dio.freeze.CardAction
import com.riyo.app.ui.dio.freeze.DioFreezePage
import com.riyo.app.ui.dio.freeze.DioFreezeShape
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.dio.freeze.DioFreezeTheme
import com.riyo.app.ui.dio.freeze.DioFreezeType
import com.riyo.app.ui.dio.freeze.DioHeroHeader
import com.riyo.app.ui.dio.freeze.DioPrimaryButton
import com.riyo.app.ui.screens.dayAndTime
import com.riyo.app.ui.screens.latestTime

/*
 * RIYO CENTRE: the parts every Centre screen shares. Calm, DIO language (DioFreezeTheme tokens). Collapsed rows and tiles
 * carry NO title or body text: only the app, PrivacyPresentationPolicy.identity / kind and the time.
 */

/** Every user-visible string of the Centre's own screens in one place (the banned-word test reads this and the screens). */
object CentreText {
    /** EN-07 (approved): the notification Centre is presented as the Dio Centre, never "Riyo Centre". The route string stays "centre". */
    const val TITLE = "Dio Centre"
    const val HOME_SUB = "Your notifications, app by app."
    const val SEARCH = "Search"
    const val DASHBOARD = "Dashboard"
    const val SUGGESTIONS = "Suggestions"
    const val MORE = "More"
    const val APPS = "Apps"
    const val CATEGORIES = "Categories"
    const val CLEAR = "Clear"
    const val MARK_THESE_SEEN = "Mark these seen"
    const val CLEAR_CONFIRM = "Mark them seen"
    const val CANCEL = "Cancel"
    const val MARK_SEEN = "Mark seen"
    const val CLEAR_BODY = "This marks them seen in Riyo and removes Riyo's own notifications for them. They stay in History. Your phone's own notifications aren't touched."
    const val LOADING = "Loading your notifications."
    const val EMPTY = "No notifications to show yet. When apps send some, they appear here."
    const val EMPTY_FILTER = "Nothing matches this filter."
    // APPROVED wording (OWNER-DIOV2-WORDING-1029) (DV-10): was "New"
    const val NEW = "Unseen"
    const val SEEN = "Seen"
    // APPROVED wording (OWNER-DIOV2-WORDING-1029) (one name for one idea, DV-05): was "Need awareness"
    const val NEED_AWARENESS = "Needs awareness"
    const val ALL_NOTIFICATIONS = "All notifications"
    const val UNSEEN = "Unseen"
    const val KEPT_NOTE = "Seen notifications stay listed here, and in History, for the days you keep them."
    const val SEARCH_HINT = "Search people, apps or words"
    const val SEARCH_EMPTY = "Type a name, an app or a word. Results show who, the kind and when; open one to read it."
    const val SUGGESTIONS_SUB = "Things Riyo would change for you. Nothing changes unless you say so."
    const val SUGGESTIONS_EMPTY = "Nothing to suggest right now."
    // APPROVED wording (OWNER-DIOV2-WORDING-1029) (DV-15): was "History, your week, what Riyo learned, rules, modes and settings."
    const val MORE_SUB = "Apps and chats, rules, history and delivery."
    const val DASHBOARD_SUB = "Where things stand. Tap a tile to open the list."
    // APPROVED wording (OWNER-DIOV2-WORDING-1029) (DV-17)
    const val GROUP_DIO = "Dio"
    const val GROUP_ACROSS = "Across Riyo"
    // APPROVED wording (OWNER-DIOV2-WORDING-1029) (DV-16)
    const val DELIVERY = "Delivery"
    const val DELIVERY_LINE = "How Riyo brings notifications to you"
    /** RR-01 and RR-14 (approved). */
    const val APPS_AND_CHATS = "Apps and chats"
    const val APPS_AND_CHATS_LINE = "Set how Riyo treats each app, person and group"
    /** RC-22 sub-line (approved); the row title stays "Settings" until the Riyo Centre exists. */
    const val SETTINGS_LINE = "Controls that apply to all of Riyo"
    /** DC-02 (approved): only while Riyo is observing. */
    const val NOTHING_WAITING = "Nothing is waiting in the Centre."

    fun plural(n: Int, one: String, many: String = one + "s") = "$n " + if (n == 1) one else many

    /** DV-11 (PROPOSED): "WhatsApp, 3 unseen, needs awareness" or "WhatsApp, all seen" (the icon tile's spoken form; no total). */
    fun appSpoken(a: CentreApp): String =
        "${a.appName}, " + (if (a.unseen > 0) "${a.unseen} unseen" else "all seen") + (if (a.needAwareness > 0) ", needs awareness" else "")

    fun filterLabel(f: CentreFilter) = when (f) { CentreFilter.ALL -> "All"; CentreFilter.UNSEEN -> NEW; CentreFilter.NEED_AWARENESS -> NEED_AWARENESS }
}

/** A Clear the user asked for and has not confirmed yet. [where] reads after the count: " from WhatsApp", " in Money" or "". */
internal data class ClearRequest(val scope: CentreClearScope, val count: Int, val where: String, val title: String? = null)

/** The widest the Centre's list gets (dp); wider windows centre it. */
internal val CENTRE_MAX_WIDTH = 640.dp

/** The page behind every Centre screen: organic background and one scrolling column. */
@Composable
internal fun CentreFrame(
    modifier: Modifier = Modifier,
    overlay: @Composable BoxScope.() -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    DioFreezePage(modifier) {
        // DIO V2: on a wide window (landscape, tablet, foldable) the page background stays full bleed and the list is a centred
        // column of at most 640 dp, so the screen is never a narrow strip against an empty block.
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.fillMaxHeight().widthIn(max = CENTRE_MAX_WIDTH).fillMaxWidth().statusBarsPadding().navigationBarsPadding(),
                contentPadding = PaddingValues(start = DioFreezeSpace.gutter, end = DioFreezeSpace.gutter, bottom = DioFreezeSpace.section * 2),
                content = content,
            )
        }
        overlay()
    }
}

internal fun LazyListScope.centreHeader(
    title: String, subtitle: String?, onBack: () -> Unit,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    item(key = "header") { DioHeroHeader(title = title, subtitle = subtitle, onBack = onBack, leading = leading, trailing = trailing) }
}

/** A quiet sentence (empty, loading, a note). */
@Composable
internal fun CentreNote(text: String, modifier: Modifier = Modifier) {
    Text(text, style = DioFreezeType.body, color = DioFreezeTheme.colors.inkSoft, modifier = modifier.padding(top = DioFreezeSpace.gap))
}

/** A pill button (Search, Dashboard, Suggestions with a count, More). At least 48dp tall. */
@Composable
internal fun CentrePill(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, count: Int? = null) {
    val c = DioFreezeTheme.colors
    Row(
        modifier.defaultMinSize(minHeight = DioFreezeSpace.touch).clip(DioFreezeShape.pill).background(c.glass)
            .border(1.dp, c.hairline, DioFreezeShape.pill)
            .clickable(role = Role.Button, onClickLabel = "Open $label", onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = DioFreezeType.chip, color = c.ink, maxLines = 1)
        if (count != null && count > 0) {
            Spacer(Modifier.width(8.dp))
            Box(Modifier.clip(DioFreezeShape.pill).background(c.badge).padding(horizontal = 7.dp, vertical = 2.dp)) {
                Text(if (count > 99) "99+" else "$count", style = DioFreezeType.badge, color = c.onBadge, maxLines = 1)
            }
        }
    }
}

/** A quiet "Clear" door: opens the confirmation (never clears by itself). */
@Composable
internal fun CentreClearButton(onClick: () -> Unit, modifier: Modifier = Modifier, label: String = CentreText.CLEAR) {
    val c = DioFreezeTheme.colors
    Box(
        modifier.defaultMinSize(minHeight = DioFreezeSpace.touch, minWidth = DioFreezeSpace.touch).clip(DioFreezeShape.pill)
            .clickable(role = Role.Button, onClickLabel = "Clear, with a confirmation", onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = DioFreezeType.chip, color = c.energyInk, maxLines = 1) }
}

/** One app as an icon tile: the real app icon, the name, the notification count, the latest time, and an unseen badge. */
@Composable
internal fun CentreAppTile(app: CentreApp, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    Column(
        modifier.defaultMinSize(minHeight = DioFreezeSpace.touch).clip(DioFreezeShape.card).background(c.glass)
            .border(1.dp, c.hairline, DioFreezeShape.card)
            .clickable(role = Role.Button, onClickLabel = "Open ${app.appName}", onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = CentreText.appSpoken(app) }
            .padding(horizontal = DioFreezeSpace.tight, vertical = DioFreezeSpace.gap),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.clearAndSetSemantics { }) {
            AppIcon(app.pkg, app.appName, 48.dp)
            if (app.unseen > 0) Box(
                Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-4).dp).clip(DioFreezeShape.pill).background(c.badge)
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            ) { Text(if (app.unseen > 99) "99+" else "${app.unseen}", style = DioFreezeType.badge, color = c.onBadge, maxLines = 1) }
        }
        Spacer(Modifier.height(DioFreezeSpace.tight))
        Text(app.appName, style = DioFreezeType.rowTitle, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        // DIO V2: no "12 notifications" on the tile; the unseen badge is the awareness state, the time says how fresh it is.
        Text(latestTime(app.latestAt), style = DioFreezeType.meta, color = c.inkFaint, textAlign = TextAlign.Center)
    }
}

/** Icon tiles in rows of [columns]; the last row is padded so tiles keep one width. */
internal fun LazyListScope.appTileRows(apps: List<CentreApp>, columns: Int, onOpen: (CentreApp) -> Unit) {
    apps.chunked(columns).forEachIndexed { i, rowApps ->
        item(key = "tiles:$i:${rowApps.first().pkg}") {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max).padding(top = DioFreezeSpace.tight), horizontalArrangement = Arrangement.spacedBy(DioFreezeSpace.tight)) {
                rowApps.forEach { a -> CentreAppTile(a, onClick = { onOpen(a) }, modifier = Modifier.weight(1f).fillMaxSize()) }
                repeat(columns - rowApps.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Three columns normally, two when the user's text is large (names and counts need the width). */
@Composable
internal fun tileColumns(): Int = if (LocalDensity.current.fontScale > 1.3f) 2 else 3

/**
 * A notification, collapsed. NEVER the title or the text: those exist only in the detail screen.
 *  - On an app page ([showApp] false) the app is already the header, so the row leads with the KIND, adds the person or group
 *    only when it differs from the app (and Hide names is off), and carries the time at the right.
 *  - In search and cross-app lists ([showApp] true) it leads with who (or the app) and says "App · kind".
 * [onMarkSeen] shows a quiet "Mark seen" at the end of an unseen row.
 */
@Composable
internal fun CentreNotificationRow(
    n: RiyoNotification,
    hideNames: Boolean,
    seen: Boolean,
    awareness: Boolean,
    showDay: Boolean,
    showApp: Boolean,
    onOpen: () -> Unit,
    onMarkSeen: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val c = DioFreezeTheme.colors
    val who = PrivacyPresentationPolicy.identity(n, hideNames)
    val kind = PrivacyPresentationPolicy.kind(n)
    val whenText = if (showDay) dayAndTime(n.postedAt) else formatTime(n.postedAt)
    val state = listOfNotNull(if (seen) CentreText.SEEN else CentreText.NEW, if (awareness) CentreText.NEED_AWARENESS else null).joinToString(" · ")
    val personDiffers = who != n.appName
    val title = if (showApp) who else kind
    val line = if (showApp) "${n.appName} · $kind" else if (personDiffers) who else null
    val spoken = if (showApp) "$who, ${n.appName}, $kind, $whenText, $state" else "$kind, ${if (personDiffers) "$who, " else ""}$whenText, $state"
    Row(modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).defaultMinSize(minHeight = 56.dp)
                .clickable(role = Role.Button, onClickLabel = "Open this notification", onClick = onOpen)
                .semantics(mergeDescendants = true) { contentDescription = spoken }
                .padding(vertical = DioFreezeSpace.tight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showApp) { Box(Modifier.clearAndSetSemantics { }) { AppIcon(n.packageName, n.appName, 32.dp) }; Spacer(Modifier.width(DioFreezeSpace.gap)) }
            Column(Modifier.weight(1f)) {
                Text(title, style = DioFreezeType.rowTitle.copy(fontWeight = if (seen) FontWeight.Normal else FontWeight.SemiBold), color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (line != null) Text(line, style = DioFreezeType.body, color = c.inkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(state, style = DioFreezeType.meta, color = if (awareness) c.needsInk else if (seen) c.inkFaint else c.energyInk)
            }
            Spacer(Modifier.width(DioFreezeSpace.tight))
            Text(whenText, style = DioFreezeType.meta, color = c.inkSoft, textAlign = TextAlign.End)
        }
        if (!seen && onMarkSeen != null) Box(
            Modifier.defaultMinSize(minHeight = DioFreezeSpace.touch, minWidth = DioFreezeSpace.touch).clip(DioFreezeShape.pill)
                .clickable(role = Role.Button, onClickLabel = "Mark this one seen", onClick = onMarkSeen).padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) { Text(CentreText.MARK_SEEN, style = DioFreezeType.chip, color = c.inkSoft, maxLines = 1) }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))
}

/** Filter or tab chips that WRAP onto a second line when the text is large: nothing is cut off. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CentreChips(options: List<DioFilter>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(DioFreezeSpace.tight)) {
        options.forEach { o ->
            val on = o.key == selected
            Box(Modifier.defaultMinSize(minHeight = DioFreezeSpace.touch, minWidth = DioFreezeSpace.touch).selectable(selected = on, role = Role.Tab, onClick = { onSelect(o.key) }), contentAlignment = Alignment.Center) {
                Row(
                    Modifier.clip(DioFreezeShape.pill).background(if (on) c.energyContainer else c.glass)
                        .border(1.dp, if (on) c.energy else c.hairline, DioFreezeShape.pill).padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(o.label, style = DioFreezeType.chip.copy(fontWeight = if (on) DioFreezeType.rowTitle.fontWeight else DioFreezeType.body.fontWeight), color = if (on) c.energyInk else c.inkSoft)
                    if (o.count != null) { Spacer(Modifier.width(6.dp)); Text("${o.count}", style = DioFreezeType.meta, color = if (on) c.energyInk else c.inkFaint) }
                }
            }
        }
    }
}

internal data class CentreDoor(val label: String, val glyph: RiyoGlyph, val count: Int = 0, val onClick: () -> Unit)

/**
 * The header doors in ONE tidy row: a round icon with its label below. They keep a minimum width, and when the text is large the
 * row scrolls sideways with a fade at the edge that says there is more (never wraps onto a second line, never cuts without a cue).
 */
@Composable
internal fun CentreDoors(doors: List<CentreDoor>, modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    val scroll = rememberScrollState()
    Box(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(DioFreezeSpace.tight)) {
            doors.forEach { d ->
                Column(
                    Modifier.widthIn(min = 76.dp).clip(DioFreezeShape.row)
                        .clickable(role = Role.Button, onClickLabel = "Open ${d.label}", onClick = d.onClick)
                        .semantics(mergeDescendants = true) { contentDescription = d.label + (if (d.count > 0) ", ${d.count} waiting" else "") }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box {
                        Box(Modifier.size(DioFreezeSpace.touch).clip(CircleShape).background(c.glass).border(1.dp, c.hairline, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(d.glyph.vector, contentDescription = null, tint = c.energyInk, modifier = Modifier.size(22.dp))
                        }
                        if (d.count > 0) Box(Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-4).dp).clip(DioFreezeShape.pill).background(c.badge).padding(horizontal = 6.dp, vertical = 1.dp)) {
                            Text(if (d.count > 99) "99+" else "${d.count}", style = DioFreezeType.badge, color = c.onBadge, maxLines = 1)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(d.label, style = DioFreezeType.meta, color = c.ink, maxLines = 1, softWrap = false)
                }
            }
        }
        if (scroll.canScrollForward) Box(Modifier.align(Alignment.CenterEnd).width(28.dp).height(DioFreezeSpace.touch).clearAndSetSemantics { }
            .background(Brush.horizontalGradient(listOf(Color.Transparent, c.canvas))))
    }
}

/** The Clear confirmation: names the scope, says what it does and does not do. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CentreClearSheet(req: ClearRequest, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val c = DioFreezeTheme.colors
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = DioFreezeSpace.gutter).padding(bottom = DioFreezeSpace.section)) {
            Text(
                req.title ?: "Clear ${CentreText.plural(req.count, "unseen notification")}${req.where}?", color = c.ink,
                style = DioFreezeType.serifSheetTitle,
                modifier = Modifier.semantics { heading() },
            )
            Text(CentreText.CLEAR_BODY, style = DioFreezeType.body, color = c.inkSoft, modifier = Modifier.padding(top = DioFreezeSpace.tight))
            DioPrimaryButton(CentreText.CLEAR_CONFIRM, onConfirm, Modifier.padding(top = DioFreezeSpace.inset))
            CardAction(CentreText.CANCEL, onDismiss, c.inkSoft, Modifier.fillMaxWidth())
        }
    }
}
