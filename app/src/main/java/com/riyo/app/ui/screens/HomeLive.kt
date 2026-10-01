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

/** The Attention Center on the living sky. */
@Composable
internal fun SkyCenter(ui: HomeUiState, onCatchUp: () -> Unit) {
    val c = RiyoTheme.colors
    val active = ui.mood == AttentionMood.ACTIVE
    val sky = skyPalette(DayPart.of(ui.hour), c)
    val accent by animateColorAsState(if (active) c.sun else c.aqua, tween(RiyoMotion.LONG), label = "accent")
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(RiyoRadius.hero)).semantics(mergeDescendants = true) {}) {
        RiyoSky(ui.hour, active, Modifier.matchParentSize())
        Column(Modifier.padding(start = RiyoSpacing.l, end = RiyoSpacing.l, top = RiyoSpacing.l, bottom = RiyoSpacing.huge * 2 + RiyoSpacing.s)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
                Spacer(Modifier.width(RiyoSpacing.xs))
                Text(ui.since ?: if (active) "Needs your attention" else "All clear", style = MaterialTheme.typography.labelMedium,
                    color = sky.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = RiyoSpacing.huge * 2))
            }
            Spacer(Modifier.height(RiyoSpacing.xs))
            Crossfade(ui.headline, label = "headline") { h ->
                Text(h, style = MaterialTheme.typography.headlineSmall, color = sky.text, modifier = Modifier.padding(end = RiyoSpacing.huge * 2))
            }
            ui.subline?.let {
                Spacer(Modifier.height(RiyoSpacing.xxs))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = sky.textMuted, modifier = Modifier.padding(end = RiyoSpacing.xxxl))
            }
            if (ui.catchUp.size >= 2) {
                Spacer(Modifier.height(RiyoSpacing.s))
                Row(
                    Modifier.clip(CircleShape).background(sky.text.copy(alpha = 0.12f)).clickable(onClick = onCatchUp)
                        .padding(horizontal = RiyoSpacing.m, vertical = RiyoSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(RiyoGlyphs.Handled.vector, null, tint = sky.text, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Catch up · ${ui.catchUp.size}", style = MaterialTheme.typography.labelLarge, color = sky.text)
                }
            }
        }
    }
}

private fun EventKind.glyph(): RiyoGlyph = when (this) {
    EventKind.RIDE, EventKind.TRAVEL -> RiyoGlyphs.Travel
    EventKind.DELIVERY -> RiyoGlyphs.Delivery
    EventKind.PAYMENT, EventKind.TRANSACTION -> RiyoGlyphs.Money
    EventKind.MEETING -> RiyoGlyphs.Calendar
}

/** "Happening now": events in progress as small tracks that fill as each update arrives. */
@Composable
internal fun HappeningNow(live: List<LiveEvent>, onOpen: (LiveEvent) -> Unit) {
    val c = RiyoTheme.colors
    Column {
        Text("Happening now", style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.padding(start = 4.dp, bottom = RiyoSpacing.xs))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.s)) {
            live.forEach { e ->
                val tone = when { e.done -> c.success; e.alert -> c.attention; else -> c.teal }
                RiyoSurface(Modifier.width(232.dp), onClick = { onOpen(e) }, padding = PaddingValues(RiyoSpacing.m)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RiyoIconTile(e.kind.glyph(), tone, size = 36.dp)
                            Spacer(Modifier.width(RiyoSpacing.s))
                            Column(Modifier.weight(1f)) {
                                Text(e.title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(e.stage.label, style = MaterialTheme.typography.labelMedium, color = tone, maxLines = 1)
                            }
                        }
                        Spacer(Modifier.height(RiyoSpacing.s))
                        if (e.steps.isNotEmpty()) StageTrack(e.steps.size, e.stepIndex ?: -1, if (e.done) e.steps.size - 1 else null, tone)
                        Spacer(Modifier.height(RiyoSpacing.xs))
                        Text("${e.appName} · ${formatTime(e.updatedAt)}" + if (e.updates > 1) " · ${e.updates} updates" else "",
                            style = MaterialTheme.typography.bodySmall, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** A path of [steps] segments, filled up to [index]. */
@Composable
private fun StageTrack(steps: Int, index: Int, doneIndex: Int?, tone: Color) {
    val c = RiyoTheme.colors
    val reached = doneIndex ?: index
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(steps) { i ->
            Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(if (i <= reached) tone else c.chartTrack))
        }
    }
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

/** Ask for permission to post (Android 13+) only when the user turns the calm summary on. */
@Composable
internal fun rememberNotifyPermission(onResult: (Boolean) -> Unit): () -> Unit {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { onResult(it) }
    return {
        if (android.os.Build.VERSION.SDK_INT >= 33 && !com.riyo.app.service.Digest.canPost(ctx)) launcher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        else onResult(true)
    }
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
