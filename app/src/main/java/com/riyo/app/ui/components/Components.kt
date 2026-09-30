package com.riyo.app.ui.components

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.PriorityHigh
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.BusinessCenter
import androidx.compose.material.icons.outlined.FamilyRestroom
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PersonSearch
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.SportsSoccer
import androidx.compose.material.icons.outlined.StarOutline
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.CustomSpace
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.domain.model.SpaceIds
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.service.NotificationAccess
import com.riyo.app.ui.theme.color
import com.riyo.app.ui.theme.tint
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

// ------------------------------------------------------------------ icons

fun Category.icon(): ImageVector = when (this) {
    Category.FINANCE -> Icons.Outlined.AccountBalance
    Category.WORK -> Icons.Outlined.Work
    Category.PERSONAL -> Icons.AutoMirrored.Outlined.Chat
    Category.SOCIAL -> Icons.Outlined.Groups
    Category.SHOPPING -> Icons.Outlined.ShoppingBag
    Category.ENTERTAINMENT -> Icons.Outlined.Movie
    Category.TRAVEL_DELIVERY -> Icons.Outlined.LocalShipping
    Category.CALENDAR -> Icons.Outlined.Event
    Category.NEWS -> Icons.Outlined.Newspaper
    Category.OTHER -> Icons.Outlined.Widgets
}

val ImportantIcon: ImageVector get() = Icons.Outlined.PriorityHigh
val FilteredIcon: ImageVector get() = Icons.Outlined.FilterAlt

@Composable
fun CategoryBadge(icon: ImageVector, tint: Color, size: Dp = 40.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.32f))
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
fun CategoryBadge(category: Category, size: Dp = 40.dp) = CategoryBadge(category.icon(), category.tint(), size)

// ------------------------------------------------------------------ custom Spaces

/** Icon for a custom Space's stored icon key (see SpaceIcons). */
fun spaceIcon(key: String): ImageVector = when (key) {
    "wallet" -> Icons.Outlined.AccountBalanceWallet
    "trending" -> Icons.AutoMirrored.Outlined.TrendingUp
    "family" -> Icons.Outlined.FamilyRestroom
    "heart" -> Icons.Outlined.FavoriteBorder
    "health" -> Icons.Outlined.HealthAndSafety
    "briefcase" -> Icons.Outlined.BusinessCenter
    "search" -> Icons.Outlined.PersonSearch
    "cart" -> Icons.Outlined.ShoppingCart
    "plane" -> Icons.Outlined.Flight
    "home" -> Icons.Outlined.Home
    "school" -> Icons.Outlined.School
    "pet" -> Icons.Outlined.Pets
    "sport" -> Icons.Outlined.SportsSoccer
    else -> Icons.Outlined.StarOutline
}

/** Accent for a custom Space's stored accent key (see SpaceAccents). Mid tones that read on light and dark. */
fun spaceAccent(key: String): Color = when (key) {
    "blue" -> Color(0xFF3B6FB6)
    "green" -> Color(0xFF4C8C4A)
    "purple" -> Color(0xFF7B5EA7)
    "orange" -> Color(0xFFC2702A)
    "pink" -> Color(0xFFB5527E)
    "red" -> Color(0xFFB84A4A)
    "gray" -> Color(0xFF6E7378)
    else -> Color(0xFF2E7D74)
}

@Composable
fun CustomSpaceBadge(space: CustomSpace, size: Dp = 40.dp) = CategoryBadge(spaceIcon(space.icon), spaceAccent(space.accent), size)

/** Badge for any Space id: a default Space, or a custom one looked up in [catalog]. */
@Composable
fun SpaceBadge(spaceId: String, catalog: SpaceCatalog, size: Dp = 40.dp) {
    val custom = catalog.custom(spaceId)
    if (custom != null) CustomSpaceBadge(custom, size) else CategoryBadge(SpaceIds.defaultOf(spaceId) ?: Category.OTHER, size)
}

// ------------------------------------------------------------------ app icons (cached, on-device)

private val iconCache = ConcurrentHashMap<String, ImageBitmap>()
private val missingIcons = ConcurrentHashMap.newKeySet<String>()

private fun loadAppIcon(context: Context, pkg: String): ImageBitmap? {
    iconCache[pkg]?.let { return it }
    if (pkg in missingIcons) return null
    val bmp = runCatching {
        context.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap()
    }.getOrNull()
    if (bmp != null) iconCache[pkg] = bmp else missingIcons += pkg
    return bmp
}

@Composable
fun AppIcon(packageName: String, appName: String, size: Dp = 36.dp) {
    val context = LocalContext.current
    val bitmap = remember(packageName) { loadAppIcon(context, packageName) }
    if (bitmap != null) {
        Image(bitmap = bitmap, contentDescription = appName, modifier = Modifier.size(size).clip(CircleShape))
    } else {
        Box(
            Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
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
    contentPadding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 0.dp,
    ) {
        Column(Modifier.padding(contentPadding).animateContentSize(), content = content)
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = 20.dp, bottom = 8.dp),
    )
}

@Composable
fun PriorityDot(level: PriorityLevel, size: Dp = 8.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(level.color()))
}

@Composable
fun LevelChip(level: PriorityLevel) {
    val c = level.color()
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PriorityDot(level, 6.dp)
        Spacer(Modifier.width(6.dp))
        Text(level.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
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
                    Icon(Icons.Outlined.PushPin, null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.secondary)
                }
                Spacer(Modifier.weight(1f))
                Text(
                    formatTime(item.postedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.size(2.dp))
            if (item.title.isNotBlank()) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (item.isRead || muted) FontWeight.Normal else FontWeight.SemiBold,
                    color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (item.text.isNotBlank()) {
                Text(
                    AttentionLifecycle.displayText(item, now),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val type = item.event?.type
            if (!muted && type != null && type != com.riyo.app.domain.model.EventType.MESSAGE &&
                type != com.riyo.app.domain.model.EventType.OTP
            ) EventLine(item)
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
        AttentionState.HANDLED -> "✓ Handled"
        AttentionState.DISMISSED -> "Marked not important"
        // Captured and kept while a mode held it back; never a separate lifecycle state.
        AttentionState.OPEN -> if (item.heldByMode) "Held back in ${item.modeAtArrival.label}" else null
        else -> null
    }
}

@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondary))
        }
        Spacer(Modifier.size(8.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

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

/** Re-checks notification access whenever the screen resumes (e.g. back from Settings). */
@Composable
fun rememberNotificationAccess(): Boolean {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(NotificationAccess.isGranted(context)) }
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
    add(e.title)
    if (e.amount != null && !e.title.contains("₹")) add(com.riyo.app.domain.engine.Money.format(e.amount))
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
