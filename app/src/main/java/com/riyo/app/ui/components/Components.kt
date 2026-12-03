package com.riyo.app.ui.components

import com.riyo.app.ui.design.RiyoIcons

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.CustomSpace
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.domain.model.SpaceIds
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.service.NotificationAccess
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.design.riyoDomainCard
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIconTile
import com.riyo.app.ui.design.RiyoEmptyState
import com.riyo.app.ui.design.RiyoAttentionBadge
import com.riyo.app.ui.theme.RiyoPalette
import com.riyo.app.ui.theme.RiyoRadius
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme
import com.riyo.app.ui.theme.RiyoElevation
import com.riyo.app.ui.theme.color
import com.riyo.app.ui.theme.tint
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

// ------------------------------------------------------------------ icons (the Riyo icon family)

/** Each default Space's Riyo glyph. */
fun Category.glyph(): RiyoGlyph = when (this) {
    Category.FINANCE -> RiyoGlyphs.Money
    Category.WORK -> RiyoGlyphs.Work
    Category.PERSONAL -> RiyoGlyphs.Personal
    Category.SOCIAL -> RiyoGlyphs.Social
    Category.SHOPPING -> RiyoGlyphs.Shopping
    Category.ENTERTAINMENT -> RiyoGlyphs.Entertainment
    Category.TRAVEL_DELIVERY -> RiyoGlyphs.Travel
    Category.CALENDAR -> RiyoGlyphs.Calendar
    Category.NEWS -> RiyoGlyphs.News
    Category.OTHER -> RiyoGlyphs.Other
}

fun Category.icon(): ImageVector = glyph().vector

val ImportantIcon: ImageVector get() = RiyoIcons.Important
val FilteredIcon: ImageVector get() = RiyoIcons.Quiet

/** A Space's icon on its soft tile, in full colour. */
@Composable
fun CategoryBadge(glyph: RiyoGlyph, tint: Color, size: Dp = 40.dp) = RiyoIconTile(glyph, tint, size = size)

@Composable
fun CategoryBadge(category: Category, size: Dp = 40.dp) =
    CategoryBadge(category.glyph(), category.tint(com.riyo.app.ui.theme.LocalRiyoLook.current, RiyoTheme.colors.isDark), size)

// ------------------------------------------------------------------ custom Spaces

/** Glyph for a custom Space's stored icon key (see SpaceIcons). */
fun spaceGlyph(key: String): RiyoGlyph = when (key) {
    "wallet" -> RiyoGlyphs.Money
    "trending" -> RiyoGlyphs.Trend
    "family" -> RiyoGlyphs.Family
    "heart" -> RiyoGlyphs.Health
    "health" -> RiyoGlyphs.Health
    "briefcase" -> RiyoGlyphs.Work
    "search" -> RiyoGlyphs.Personal
    "cart" -> RiyoGlyphs.Shopping
    "plane" -> RiyoGlyphs.Travel
    "home" -> RiyoGlyphs.Home
    "school" -> RiyoGlyphs.Learning
    "pet" -> RiyoGlyphs.Family
    "sport" -> RiyoGlyphs.Entertainment
    else -> RiyoGlyphs.Important
}

fun spaceIcon(key: String): ImageVector = spaceGlyph(key).vector

/** Accent for a custom Space's stored accent key (see SpaceAccents), from the brand palette only. */
fun spaceAccent(key: String): Color = when (key) {
    "blue" -> RiyoPalette.Aqua
    "green" -> RiyoPalette.Olive
    "purple" -> RiyoPalette.DeepTeal
    "orange" -> RiyoPalette.Sun
    "pink" -> RiyoPalette.Coral
    "red" -> RiyoPalette.Terracotta
    "gray" -> RiyoPalette.Brown
    else -> RiyoPalette.Teal
}

/**
 * A custom Space's accent under a look: TODAY is exactly [spaceAccent]; LOOK1 is the earth tone the sheet's a.4.2 maps the
 * same brand colour to. The stored accent key does not change.
 */
fun spaceAccent(key: String, look: com.riyo.app.ui.theme.RiyoLook, dark: Boolean): Color = when (look) {
    com.riyo.app.ui.theme.RiyoLook.TODAY -> spaceAccent(key)
    com.riyo.app.ui.theme.RiyoLook.LOOK1 -> when (key) {
        "blue" -> com.riyo.app.ui.theme.Look1Earth.Khaki
        "green" -> com.riyo.app.ui.theme.Look1Earth.Olive
        "purple" -> com.riyo.app.ui.theme.Look1Earth.Brick
        "orange" -> com.riyo.app.ui.theme.Look1Earth.Ochre
        "pink" -> com.riyo.app.ui.theme.Look1Earth.Clay
        "red" -> com.riyo.app.ui.theme.Look1Earth.Terracotta
        "gray" -> com.riyo.app.ui.theme.Look1Earth.Umber
        else -> com.riyo.app.ui.theme.Look1Earth.Sienna
    }.of(dark)
}

@Composable
fun CustomSpaceBadge(space: CustomSpace, size: Dp = 40.dp) =
    CategoryBadge(spaceGlyph(space.icon), spaceAccent(space.accent, com.riyo.app.ui.theme.LocalRiyoLook.current, RiyoTheme.colors.isDark), size)

/** Badge for any Space id: a default Space, or a custom one looked up in [catalog]. */
@Composable
fun SpaceBadge(spaceId: String, catalog: SpaceCatalog, size: Dp = 40.dp) {
    val custom = catalog.custom(spaceId)
    if (custom != null) CustomSpaceBadge(custom, size) else CategoryBadge(SpaceIds.defaultOf(spaceId) ?: Category.OTHER, size)
}

// ------------------------------------------------------------------ app icons (one resolver, cached, on-device)

/**
 * The source app's own icon (service/AppIdentityResolver). Decoded once, off the main thread; until then (or when the
 * app isn't installed) a quiet letter. The content description is the app's name, never "icon".
 */
@Composable
fun AppIcon(packageName: String, appName: String, size: Dp = 36.dp) {
    val context = LocalContext.current
    var bitmap by remember(packageName) { androidx.compose.runtime.mutableStateOf(com.riyo.app.service.AppIdentityResolver.cachedIcon(packageName)) }
    androidx.compose.runtime.LaunchedEffect(packageName) {
        if (bitmap == null) bitmap = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.riyo.app.service.AppIdentityResolver.icon(context.applicationContext, packageName)
        }
    }
    val b = bitmap
    if (b != null) {
        Image(bitmap = b, contentDescription = appName, modifier = Modifier.size(size).clip(CircleShape))
    } else {
        Box(
            Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer)
                .semantics { contentDescription = appName },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                appName.take(1).uppercase(),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

// ------------------------------------------------------------------ building blocks

@Composable
fun RiyoCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(RiyoSpacing.l),
    content: @Composable ColumnScope.() -> Unit,
) {
    // Look 2 (plan R5 C-3; E-03 to E-06): on Look 1 routes 16 corners, a 1 dp divider edge, the domain's shadow and padding, and no
    // clip unless the card itself is pressable (section 3.5 rule 2); TODAY is today's, below.
    val m = com.riyo.app.ui.theme.RiyoDomainLook.metrics
    if (m != null) {
        val c = RiyoTheme.colors
        val shape = RoundedCornerShape(m.cardCorner)
        Column(
            modifier.fillMaxWidth().riyoDomainCard(m, c.surface, c.divider, c.isDark)
                .then(if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier)
                // 131 fix round (Master's ruling 6, L2-T4 (d)): animateContentSize clips to its own box, so it comes before the
                // padding: the clip is the card's edge, not the content's, and a small control at the content's edge keeps its
                // 48 dp touch area inside the card's padding (run 30: the Settings theme chips lost their bottom 4 dp). Same layout.
                .animateContentSize()
                .padding(if (contentPadding == PaddingValues(RiyoSpacing.l)) PaddingValues(horizontal = m.cardPadHorizontal, vertical = m.cardPadVertical) else contentPadding),
            content = content,
        )
        return
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .shadow(if (RiyoTheme.colors.isDark) 0.dp else RiyoElevation.floating, RoundedCornerShape(RiyoRadius.large),
                ambientColor = RiyoTheme.colors.brown.copy(alpha = RiyoElevation.shadowAlpha), spotColor = RiyoTheme.colors.brown.copy(alpha = RiyoElevation.shadowAlpha))
            .clip(RoundedCornerShape(RiyoRadius.large))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(RiyoRadius.large),
        color = RiyoTheme.colors.surface,
        tonalElevation = 0.dp,
    ) {
        Column(Modifier.padding(contentPadding).animateContentSize(), content = content)
    }
}

/** A section title in the reference board's hierarchy (quiet, title-case, never shouting). */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    // Look 2 (plan R5 C-3; F-g): on Look 1 routes the domain's section title (the shared pages: 16 / 800, start 16, top 6, the preview's).
    com.riyo.app.ui.theme.RiyoDomainLook.metrics?.let { m ->
        Text(text, style = m.sectionTitle, color = RiyoTheme.colors.textPrimary,
            modifier = modifier.padding(start = m.sectionTitleStart, top = m.sectionTitleTop, bottom = m.sectionTitleBottom))
        return
    }
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = RiyoTheme.colors.textPrimary,
        modifier = modifier.padding(top = RiyoSpacing.xl, bottom = RiyoSpacing.xs),
    )
}

@Composable
fun PriorityDot(level: PriorityLevel, size: Dp = 8.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(level.color()))
}

@Composable
fun LevelChip(level: PriorityLevel, label: String = level.label) {
    Box(Modifier.clip(RoundedCornerShape(RiyoRadius.pill)).background(RiyoTheme.colors.surfaceMuted).padding(horizontal = 10.dp, vertical = 4.dp)) {
        RiyoAttentionBadge(level, label = label)
    }
}

/** A single notification in a list. Calm by default; weight only for things that matter. */
@Composable
fun NotificationRow(
    item: RiyoNotification,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    now: Long = System.currentTimeMillis(),
    trailing: @Composable (() -> Unit)? = null,
) {
    val muted = item.level.isFiltered && !item.isPinned
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box {
            AppIcon(item.packageName, item.appName)
            Box(Modifier.align(Alignment.BottomEnd)) { PriorityDot(item.level, 10.dp) }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.appName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.isPinned) {
                    Spacer(Modifier.width(6.dp))
                    Icon(RiyoIcons.Pin, null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.secondary)
                }
                Spacer(Modifier.weight(1f))
                Text(
                    formatTime(item.postedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.size(2.dp))
            // Collapsed = shoulder-safe: who and what kind, never the title or text (open it to read).
            val safe = com.riyo.app.domain.engine.PrivacyPresentationPolicy.row(item)
            Text(
                safe.identity ?: safe.kind,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (item.isRead || muted) FontWeight.Normal else FontWeight.SemiBold,
                color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (safe.identity != null) {
                Text(safe.kind, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            stateLabel(item, now)?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp))
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(4.dp))
            trailing()
        }
    }
}

/** A quiet lifecycle note under a row: codes show their validity; resolved items say so. */
fun stateLabel(item: RiyoNotification, now: Long): String? {
    val state = AttentionLifecycle.effectiveState(item, now)
    if (AttentionLifecycle.isOtp(item)) {
        val left = ((item.postedAt + AttentionLifecycle.OTP_WINDOW - now) / 60_000L).coerceAtLeast(1)
        return if (state == AttentionState.EXPIRED) "Code expired" else "One-time code · about $left min left"
    }
    return when (state) {
        AttentionState.HANDLED -> "Handled"
        // Ended by itself (Decision 4): a newer meaningful update, or its event finished.
        AttentionState.EXPIRED -> item.instanceEnd?.label
        AttentionState.DISMISSED -> "Marked not important"
        // Captured and kept while a mode held it back; never a separate lifecycle state.
        // What happened to the original, as a fact (Decision 2): "Opened in App", "Cleared in notification shade".
        AttentionState.OPEN -> AttentionLifecycle.disposition(item).label ?: if (item.heldByMode) "Held back in ${item.modeAtArrival.label}" else null
        else -> null
    }
}

@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier) = RiyoEmptyState(title, body, modifier)

// ------------------------------------------------------------------ time helpers

private val timeFmt = DateTimeFormatter.ofPattern("h:mm a")
private val dayFmt = DateTimeFormatter.ofPattern("EEE, d MMM")

fun formatTime(ts: Long): String = Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).format(timeFmt)

fun formatRelative(ts: Long): String =
    DateUtils.getRelativeTimeSpanString(ts, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

fun dayLabel(ts: Long): String {
    val date = Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    return when (date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> date.format(dayFmt)
    }
}

fun startOfToday(): Long = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

// ------------------------------------------------------------------ access state

/**
 * Re-checks notification access whenever the screen resumes (e.g. back from Settings), whenever Android connects or
 * disconnects the listener, and whenever the system's list of allowed listeners changes, so a screen left open never
 * keeps showing a state that is no longer true. (On the OnePlus 13R the connect/disconnect callbacks arrive before that
 * list is updated, so the callback alone reads the old answer.)
 */
@Composable
fun rememberNotificationAccess(): Boolean {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(NotificationAccess.isGranted(context)) }
    val link by com.riyo.app.service.RiyoNotificationListener.link.collectAsState()
    androidx.compose.runtime.LaunchedEffect(link) { granted = NotificationAccess.isGranted(context) }
    DisposableEffect(context) {
        val listeners = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { granted = NotificationAccess.isGranted(context) }
        }
        context.contentResolver.registerContentObserver(android.provider.Settings.Secure.getUriFor(NotificationAccess.LISTENERS_SETTING), false, listeners)
        onDispose { context.contentResolver.unregisterContentObserver(listeners) }
    }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) granted = NotificationAccess.isGranted(context)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return granted
}

// ------------------------------------------------------------------ events (v0.2)

/** "due today", "due tomorrow", "due 3 Oct", "overdue" — relative to now. */
fun dueLabel(dueAt: Long, now: Long = System.currentTimeMillis()): String {
    val zone = ZoneId.systemDefault()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val at = Instant.ofEpochMilli(dueAt).atZone(zone)
    val days = java.time.temporal.ChronoUnit.DAYS.between(today, at.toLocalDate())
    val hasTime = !(at.hour == 23 && at.minute == 59)
    val time = if (hasTime) " · " + at.format(timeFmt) else ""
    return when {
        dueAt < now && days < 0 -> "overdue"
        days == 0L -> "today$time"
        days == 1L -> "tomorrow$time"
        else -> at.format(DateTimeFormatter.ofPattern("d MMM")) + time
    }
}

/** One quiet line describing what Riyo understood: "Credit card payment · ₹12,480 · due tomorrow". */
fun eventSummary(e: com.riyo.app.domain.model.ExtractedEvent): String = buildList {
    val label = com.riyo.app.domain.engine.EventLabel.of(e)       // A20: never the stored clip of the source title
    add(label)
    if (e.amount != null && !label.contains("₹")) add(com.riyo.app.domain.engine.Money.format(e.amount))
    e.dueAt?.let { add((if (e.type.isDue) "due " else "") + dueLabel(it)) }
}.joinToString(" · ")

@Composable
fun EventLine(item: RiyoNotification, modifier: Modifier = Modifier) {
    val e = item.event ?: return
    Row(modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f))
                .padding(horizontal = 8.dp, vertical = 2.dp)
        ) {
            Text(
                eventSummary(e),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
