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
            people.take(com.riyo.app.domain.engine.HomeMoments.SHOWN).forEach { p ->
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
            val more = people.size - com.riyo.app.domain.engine.HomeMoments.SHOWN
            if (more > 0) Box(Modifier.height(56.dp), contentAlignment = Alignment.Center) {
                Text("+$more more", style = MaterialTheme.typography.labelMedium, color = c.textMuted)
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
internal fun DigestOfferCard(hours: List<Int>, onTurnOn: () -> Unit, onNotNow: () -> Unit, basisDays: Int = 0) {
    val c = RiyoTheme.colors
    RiyoSurface(color = c.sandContainer) {
        Row(verticalAlignment = Alignment.Top) {
            RiyoIconTile(RiyoGlyphs.Notification, c.terracotta, size = 40.dp)
            Spacer(Modifier.width(RiyoSpacing.s))
            Column(Modifier.weight(1f)) {
                Text("A calm summary instead of checking?", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                // Invariant 8: "when you usually pick up your phone" only when that was measured; otherwise they are defaults.
                val why = if (basisDays > 0) ", the hours you unlocked your phone most over your last $basisDays measured days (inferred; it can be wrong). "
                    else ". These are Riyo's default times: it doesn't know your routine yet. "
                Text("Riyo can tell you what needs you at ${com.riyo.app.domain.engine.DigestTimes.label(hours)}$why" +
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

