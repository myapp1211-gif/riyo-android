package com.riyo.app.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.LiveEvent
import com.riyo.app.domain.engine.Noticed
import com.riyo.app.domain.engine.NoticedKind
import com.riyo.app.domain.engine.Upcoming
import com.riyo.app.ui.AttentionMood
import com.riyo.app.ui.HomeUiState
import com.riyo.app.ui.components.formatTime
import com.riyo.app.ui.design.DayPart
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIconTile
import com.riyo.app.ui.design.RiyoSky
import com.riyo.app.ui.design.RiyoSurface
import com.riyo.app.ui.design.skyPalette
import com.riyo.app.ui.theme.RiyoMotion
import com.riyo.app.ui.theme.RiyoRadius
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme

/*
 * Phase 4C — Home, live. The sky follows the clock, events in progress move along their path, what's
 * coming up is laid out by day, and Riyo proposes (never asks you to configure) one change at a time.
 */



/** "Waiting on you": people and chats as initials; each ring fills with how long they've waited, at your own pace. */
@Composable
internal fun PeopleWaitingRow(people: List<com.riyo.app.domain.engine.PersonWaiting>, onOpen: (com.riyo.app.domain.engine.PersonWaiting) -> Unit) {
    val c = RiyoTheme.colors
    Column {
        Text("Waiting on you", style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.padding(start = 4.dp, bottom = RiyoSpacing.xs))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.m)) {
            people.forEach { p ->
                val ring = androidx.compose.ui.graphics.lerp(c.teal, c.sun, p.progress)
                val waited = com.riyo.app.domain.behaviour.SrioText.duration(p.waitedMs)
                Column(
                    Modifier.width(68.dp).clip(RoundedCornerShape(RiyoRadius.medium)).clickable { onOpen(p) }
                        .semantics(mergeDescendants = true) { contentDescription = "${p.name} on ${p.appName}, waiting $waited" }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                        androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                            val s = 3.dp.toPx()
                            drawArc(c.chartTrack, -90f, 360f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(s),
                                topLeft = androidx.compose.ui.geometry.Offset(s / 2, s / 2), size = androidx.compose.ui.geometry.Size(size.width - s, size.height - s))
                            drawArc(ring, -90f, 360f * p.progress, false, style = androidx.compose.ui.graphics.drawscope.Stroke(s, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                                topLeft = androidx.compose.ui.geometry.Offset(s / 2, s / 2), size = androidx.compose.ui.geometry.Size(size.width - s, size.height - s))
                        }
                        Box(Modifier.size(44.dp).clip(CircleShape).background(c.aquaContainer), contentAlignment = Alignment.Center) {
                            Text(p.initial, style = MaterialTheme.typography.titleMedium, color = if (c.isDark) c.cream else c.deepTeal)
                        }
                    }
                    Text(p.name, style = MaterialTheme.typography.labelMedium, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(waited, style = MaterialTheme.typography.labelSmall, color = c.textMuted, maxLines = 1)
                }
            }
        }
    }
}

private fun EventKind.glyph(): RiyoGlyph = when (this) {
    EventKind.RIDE -> RiyoGlyphs.Ride
    EventKind.TRAVEL, EventKind.STAY -> RiyoGlyphs.Travel
    EventKind.DELIVERY, EventKind.FOOD, EventKind.RETURN -> RiyoGlyphs.Delivery
    EventKind.PAYMENT, EventKind.TRANSACTION -> RiyoGlyphs.Money
    EventKind.MEETING, EventKind.SERVICE, EventKind.APPLICATION -> RiyoGlyphs.Calendar
}



/** "Coming up": dues and appointments by day. No amounts on Home. */
@Composable
internal fun ComingUpCard(items: List<Upcoming>, onOpen: (Upcoming) -> Unit) {
    val c = RiyoTheme.colors
    RiyoSurface(padding = PaddingValues(vertical = RiyoSpacing.s)) {
        Column {
            Text("Coming up", style = MaterialTheme.typography.titleMedium, color = c.textPrimary,
                modifier = Modifier.padding(horizontal = RiyoSpacing.l, vertical = RiyoSpacing.xs))
            items.forEach { u ->
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(u) }.padding(horizontal = RiyoSpacing.l, vertical = RiyoSpacing.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val chip = if (u.overdue || u.whenLine == "Today") c.sandContainer else c.aquaContainer
                    val ink = if (u.overdue) c.attention else if (c.isDark) c.cream else c.deepTeal
                    Box(Modifier.width(84.dp).clip(CircleShape).background(chip).padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                        Text(u.whenLine, style = MaterialTheme.typography.labelMedium, color = ink, maxLines = 1)
                    }
                    Spacer(Modifier.width(RiyoSpacing.s))
                    Column(Modifier.weight(1f)) {
                        Text(u.label, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
                        Text(u.appName, style = MaterialTheme.typography.bodySmall, color = c.textMuted, maxLines = 1)
                    }
                    Icon(RiyoGlyphs.ChevronRight.vector, null, tint = c.textMuted, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

/** One proposal from what the user did. One tap does it; "Not now" means Riyo won't ask again. */
@Composable
internal fun NoticedCard(n: Noticed, onAccept: () -> Unit, onDecline: () -> Unit) {
    val c = RiyoTheme.colors
    RiyoSurface(color = c.aquaContainer.copy(alpha = if (c.isDark) 0.6f else 0.7f)) {
        Row(verticalAlignment = Alignment.Top) {
            RiyoIconTile(if (n.kind == NoticedKind.ALWAYS_THROUGH) RiyoGlyphs.Important else RiyoGlyphs.Quiet, c.teal, size = 40.dp)
            Spacer(Modifier.width(RiyoSpacing.s))
            Column(Modifier.weight(1f)) {
                Text(n.title, style = MaterialTheme.typography.labelMedium, color = c.textMuted)
                Text(n.line, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                Row {
                    TextButton(onClick = onAccept, contentPadding = PaddingValues(horizontal = 0.dp)) { Text(n.action) }
                    Spacer(Modifier.width(RiyoSpacing.m))
                    TextButton(onClick = onDecline, contentPadding = PaddingValues(horizontal = 0.dp)) { Text("Not now", color = c.textSecondary) }
                }
            }
        }
    }
}

/**
 * Swipe a thread card: right = Handled, left = Not important (both undoable from the snackbar). The
 * card springs back; the list update removes it, so an undo brings it back intact. The same actions
 * are offered to TalkBack as custom actions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SwipeThread(onHandled: () -> Unit, onNotImportant: () -> Unit, content: @Composable () -> Unit) {
    val c = RiyoTheme.colors
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
        when (v) {
            SwipeToDismissBoxValue.StartToEnd -> onHandled()
            SwipeToDismissBoxValue.EndToStart -> onNotImportant()
            SwipeToDismissBoxValue.Settled -> {}
        }
        false
    }, positionalThreshold = { it * 0.35f })
    SwipeToDismissBox(
        state = state,
        modifier = Modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction("Handled") { onHandled(); true },
                CustomAccessibilityAction("Not important") { onNotImportant(); true },
            )
        },
        backgroundContent = {
            val toRight = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            val bg = if (toRight) c.aquaContainer else c.sandContainer
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(RiyoRadius.large)).background(bg).padding(horizontal = RiyoSpacing.xl),
                contentAlignment = if (toRight) Alignment.CenterStart else Alignment.CenterEnd) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon((if (toRight) RiyoGlyphs.Handled else RiyoGlyphs.NotImportant).vector, null, tint = if (c.isDark) c.cream else c.deepTeal)
                    Spacer(Modifier.width(RiyoSpacing.xs))
                    Text(if (toRight) "Handled" else "Not important", style = MaterialTheme.typography.labelLarge, color = if (c.isDark) c.cream else c.deepTeal)
                }
            }
        },
    ) { content() }
}

/**
 * Whether Riyo may post its own notifications right now. Never asks: asking happens only on the Riyo
 * access screen, so turning something on never pops a permission dialog.
 */
@Composable
internal fun rememberCanPost(): () -> Boolean {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    return { com.riyo.app.service.Digest.canPost(ctx) }
}

/** "A calm summary instead of checking?" at the times the user already picks up the phone. */
@Composable
internal fun DigestOfferCard(hours: List<Int>, onTurnOn: () -> Unit, onNotNow: () -> Unit) {
    val c = RiyoTheme.colors
    RiyoSurface(color = c.sandContainer) {
        Row(verticalAlignment = Alignment.Top) {
            RiyoIconTile(RiyoGlyphs.Notification, c.terracotta, size = 40.dp)
            Spacer(Modifier.width(RiyoSpacing.s))
            Column(Modifier.weight(1f)) {
                Text("A calm summary instead of checking?", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Text("Riyo can tell you what needs you at ${com.riyo.app.domain.engine.DigestTimes.label(hours)}, when you usually pick up your phone anyway. " +
                    "Silent, counts only, and only when there's something to say.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                Row {
                    TextButton(onClick = onTurnOn, contentPadding = PaddingValues(horizontal = 0.dp)) { Text("Turn on") }
                    Spacer(Modifier.width(RiyoSpacing.m))
                    TextButton(onClick = onNotNow, contentPadding = PaddingValues(horizontal = 0.dp)) { Text("Not now", color = c.textSecondary) }
                }
            }
        }
    }
}

/** "2 people asked you for something": who, where, how long ago. Never the words; tap to open the chat. */
@Composable
internal fun OpenAsksCard(asks: List<com.riyo.app.domain.engine.Ask>, now: Long, onOpen: (com.riyo.app.domain.engine.Ask) -> Unit,
                          onDone: (com.riyo.app.domain.engine.Ask) -> Unit) {
    val c = RiyoTheme.colors
    RiyoSurface(padding = PaddingValues(vertical = RiyoSpacing.s)) {
        Column {
            Text("Open asks", style = MaterialTheme.typography.titleMedium, color = c.textPrimary,
                modifier = Modifier.padding(start = RiyoSpacing.l, end = RiyoSpacing.l, top = RiyoSpacing.xs))
            com.riyo.app.domain.engine.OpenAsks.headline(asks, now)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(horizontal = RiyoSpacing.l))
            }
            asks.forEach { a ->
                Row(Modifier.fillMaxWidth().clickable { onOpen(a) }.padding(start = RiyoSpacing.l, end = RiyoSpacing.s, top = RiyoSpacing.xs, bottom = RiyoSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(36.dp).clip(CircleShape).background(c.sandContainer), contentAlignment = Alignment.Center) {
                        Text(a.name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "•", style = MaterialTheme.typography.titleSmall,
                            color = if (c.isDark) c.cream else c.brown)
                    }
                    Spacer(Modifier.width(RiyoSpacing.s))
                    Column(Modifier.weight(1f)) {
                        Text(a.name, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${a.appName} · asked ${com.riyo.app.domain.engine.OpenAsks.age(now - a.askedAt)} ago" + if (a.count > 1) " · ${a.count} asks" else "",
                            style = MaterialTheme.typography.bodySmall, color = c.textMuted, maxLines = 1)
                    }
                    TextButton(onClick = { onDone(a) }) { Text("Done") }
                }
            }
        }
    }
}
