package com.riyo.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.ui.HomeThread
import com.riyo.app.ui.HomeViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.design.DayPart
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIconButton
import com.riyo.app.ui.design.RiyoIconTile
import com.riyo.app.ui.design.RiyoPrimaryButton
import com.riyo.app.ui.design.RiyoSecondaryButton
import com.riyo.app.ui.design.RiyoSky
import com.riyo.app.ui.design.RiyoSurface
import com.riyo.app.ui.design.skyPalette
import com.riyo.app.ui.theme.RiyoRadius
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme

/**
 * CATCH UP. Everything waiting, one thread at a time, most valuable first: swipe right (Handled),
 * swipe left (Not important), or "Later" to leave it as it is. It ends on a clear sky. No streaks or
 * scores; it's done when it's done.
 */
@Composable
fun CatchUpScreen(nav: Nav) {
    val vm: HomeViewModel = viewModel(factory = RiyoViewModels.Factory)
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = RiyoTheme.colors
    // The queue is fixed when Catch up starts, so acting on one card never reshuffles the rest.
    val queue = remember { mutableStateListOf<HomeThread>() }
    var started by remember { androidx.compose.runtime.mutableStateOf(false) }
    if (!started && ui.loaded) { queue.addAll(ui.catchUp); started = true }
    var index by remember { mutableIntStateOf(0) }
    var handled by remember { mutableIntStateOf(0) }
    var dismissed by remember { mutableIntStateOf(0) }
    var later by remember { mutableIntStateOf(0) }
    val pad = WindowInsets.systemBars.asPaddingValues()
    val progress by animateFloatAsState(if (queue.isEmpty()) 0f else index / queue.size.toFloat(), tween(300), label = "progress")

    Column(Modifier.fillMaxSize().background(c.background).padding(pad).padding(horizontal = RiyoSpacing.gutter)) {
        Row(Modifier.fillMaxWidth().padding(vertical = RiyoSpacing.s), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Catch up", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                if (started && index < queue.size) Text("${index + 1} of ${queue.size}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
            RiyoIconButton(RiyoGlyphs.Close, "Close Catch up") { nav.back() }
        }
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
            color = c.teal, trackColor = c.chartTrack, drawStopIndicator = {})
        Spacer(Modifier.height(RiyoSpacing.xl))

        if (!started) return@Column
        AnimatedContent(index, transitionSpec = { (slideInHorizontally { it / 3 } + fadeIn()) togetherWith fadeOut() }, label = "card",
            modifier = Modifier.weight(1f)) { i ->
            if (i >= queue.size) Finished(handled, dismissed, later) { nav.back() }
            else {
                val h = queue[i]
                fun next() { index = i + 1 }
                Column(Modifier.fillMaxSize()) {
                    SwipeThread(onHandled = { vm.doneThread(h.thread); handled++; next() },
                        onNotImportant = { vm.notImportantThread(h.thread); dismissed++; next() }) {
                        BigThreadCard(h) { if (h.thread.count > 1 || h.thread.isConversation) nav.thread(h.thread.id) else nav.notification(h.lead.id) }
                    }
                    Spacer(Modifier.height(RiyoSpacing.l))
                    Text("Swipe right when it's handled, left if it didn't matter.", style = MaterialTheme.typography.bodySmall,
                        color = c.textMuted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.weight(1f))
                    Row(Modifier.fillMaxWidth().padding(bottom = RiyoSpacing.l), horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.s)) {
                        RiyoSecondaryButton("Not important", { vm.notImportantThread(h.thread); dismissed++; next() }, Modifier.weight(1f))
                        RiyoSecondaryButton("Later", { later++; next() }, Modifier.weight(0.7f))
                        RiyoPrimaryButton("Handled", { vm.doneThread(h.thread); handled++; next() }, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun BigThreadCard(h: HomeThread, onOpen: () -> Unit) {
    val c = RiyoTheme.colors
    val s = h.summary
    RiyoSurface(onClick = onOpen, color = c.surfaceElevated, padding = androidx.compose.foundation.layout.PaddingValues(RiyoSpacing.xl)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RiyoIconTile(if (h.thread.isConversation) RiyoGlyphs.Thread else RiyoGlyphs.Notification, c.teal, size = 48.dp)
                Spacer(Modifier.width(RiyoSpacing.s))
                Column {
                    Text(s.appName, style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
                    Text(s.levelLabel, style = MaterialTheme.typography.labelMedium, color = c.textMuted)
                }
            }
            Spacer(Modifier.height(RiyoSpacing.l))
            Text(s.title, style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
            s.countLine?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = c.textSecondary) }
            Spacer(Modifier.height(RiyoSpacing.s))
            Box(Modifier.clip(RoundedCornerShape(RiyoRadius.small)).background(c.aquaContainer).padding(horizontal = 10.dp, vertical = 6.dp)) {
                Text(s.why, style = MaterialTheme.typography.labelLarge, color = if (c.isDark) c.cream else c.deepTeal)
            }
            Spacer(Modifier.height(RiyoSpacing.s))
            Text(s.timeLine, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            TextButton(onClick = onOpen, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("Open to read") }
        }
    }
}

@Composable
private fun Finished(handled: Int, dismissed: Int, later: Int, onDone: () -> Unit) {
    val c = RiyoTheme.colors
    val local = java.time.LocalTime.now()
    val hour = local.hour + local.minute / 60f
    val sky = skyPalette(DayPart.of(hour), c)
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(320.dp).clip(RoundedCornerShape(RiyoRadius.hero))) {
            RiyoSky(hour, active = false, modifier = Modifier.fillMaxSize())
            Column(Modifier.padding(RiyoSpacing.xl)) {
                Text("All clear", style = MaterialTheme.typography.labelLarge, color = sky.textMuted)
                Text("You're caught up.", style = MaterialTheme.typography.headlineMedium, color = sky.text)
            }
        }
        Spacer(Modifier.height(RiyoSpacing.l))
        val parts = listOfNotNull(
            if (handled > 0) "$handled handled" else null,
            if (dismissed > 0) "$dismissed didn't matter" else null,
            if (later > 0) "$later left for later" else null,
        )
        if (parts.isNotEmpty()) Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
        Text("If something important arrives, it will be on Home. No need to keep checking.", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        Spacer(Modifier.weight(1f))
        RiyoPrimaryButton("Done", onDone, Modifier.fillMaxWidth().padding(bottom = RiyoSpacing.l))
    }
}
