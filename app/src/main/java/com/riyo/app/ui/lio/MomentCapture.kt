package com.riyo.app.ui.lio

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.riyo.app.data.repository.LioRepository
import com.riyo.app.domain.life.TrioView
import com.riyo.app.domain.lio.ExperienceType
import com.riyo.app.domain.lio.LioMemory
import com.riyo.app.domain.lio.MomentMeaning
import com.riyo.app.domain.lio.RepeatIntent
import com.riyo.app.ui.design.MomentGlyphs
import com.riyo.app.ui.design.RiyoChip
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIcon
import com.riyo.app.ui.design.RiyoIconButton
import com.riyo.app.ui.design.RiyoPrimaryButton
import com.riyo.app.ui.design.reducedMotion
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * LOG A MOMENT — "What part of my life is worth remembering?", answered in a few seconds. Not a post,
 * not a journal entry: pick what it was, optionally a few words and whether you'd do it again, and
 * Remember. It is USER_CONFIRMED, stays on this phone, and becomes a small light on Trio.
 */

/** One icon language for every moment, logged or answered. */
fun MomentMeaning.glyph(): RiyoGlyph = when (this) {
    MomentMeaning.PAUSE -> MomentGlyphs.Pause
    MomentMeaning.CONNECTION -> MomentGlyphs.Connection
    MomentMeaning.FAMILY -> MomentGlyphs.Family
    MomentMeaning.JOY -> MomentGlyphs.Joy
    MomentMeaning.HEALTH -> MomentGlyphs.Health
    MomentMeaning.LEARNING -> MomentGlyphs.Learning
    MomentMeaning.ACHIEVEMENT -> MomentGlyphs.Achievement
    MomentMeaning.EXPLORE -> MomentGlyphs.Explore
    MomentMeaning.CREATE -> MomentGlyphs.Create
    MomentMeaning.WORK -> MomentGlyphs.Work
    MomentMeaning.PEACE -> MomentGlyphs.Peace
    MomentMeaning.OTHER -> MomentGlyphs.Other
}

/** A moment Lio asked about is drawn with the nearest meaning's icon (its words stay its own). */
fun LioMemory.glyph(): RiyoGlyph = meaning?.glyph() ?: when (experienceType) {
    ExperienceType.COFFEE -> MomentGlyphs.Pause
    ExperienceType.FOOD, ExperienceType.MOVIE -> MomentGlyphs.Joy
    ExperienceType.MEETING, ExperienceType.SOCIAL -> MomentGlyphs.Connection
    ExperienceType.WORK -> MomentGlyphs.Work
    ExperienceType.WORKOUT -> MomentGlyphs.Health
    ExperienceType.OUTDOOR -> MomentGlyphs.Peace
    ExperienceType.TRAVEL -> MomentGlyphs.Explore
    ExperienceType.SHOPPING, ExperienceType.OTHER -> MomentGlyphs.Other
}

/** "Would you do this again?": three plain answers. */
internal val againLabels = listOf(RepeatIntent.DEFINITELY to "Yes", RepeatIntent.MAYBE to "Maybe", RepeatIntent.NO to "No")

/** The invitation on Lio. Inviting, never demanding. */
@Composable
fun LogMomentInvite(firstTime: Boolean, onClick: () -> Unit) {
    val c = RiyoTheme.colors
    Column(Modifier.fillMaxWidth()) {
        if (firstTime) Text("Your life is just getting started here.", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary,
            modifier = Modifier.padding(start = 4.dp, bottom = RiyoSpacing.s))
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(32.dp))
            .background(Brush.horizontalGradient(listOf(LioGreen.copy(alpha = 0.20f), LioGreen.copy(alpha = 0.06f))))
            .border(1.dp, LioGreen.copy(alpha = 0.35f), RoundedCornerShape(32.dp))
            .clickable(role = Role.Button, onClickLabel = "Log a moment", onClick = onClick).padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(LioGreen.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                RiyoIcon(MomentGlyphs.Other, LioGreen, size = 22.dp)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Log a moment", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                Text("Capture something from your life", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
        }
    }
}

/**
 * The capture surface. Full screen, Riyo's atmosphere, one decision required (what it was).
 * [onRemember] stores it; this surface then says "Remembered." and closes by itself.
 */
@Composable
fun MomentCapture(onBack: () -> Unit, onRemember: (MomentMeaning, String?, RepeatIntent?) -> Unit) {
    val c = RiyoTheme.colors
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var picked by rememberSaveable { mutableStateOf<MomentMeaning?>(null) }
    var words by rememberSaveable { mutableStateOf("") }
    var again by rememberSaveable { mutableStateOf<RepeatIntent?>(null) }
    var saved by rememberSaveable { mutableStateOf<MomentMeaning?>(null) }
    BackHandler(onBack = onBack)

    Box(Modifier.fillMaxSize().background(c.background)
        .background(Brush.radialGradient(listOf(LioGreen.copy(alpha = if (c.isDark) 0.16f else 0.12f), Color.Transparent), center = Offset(540f, 0f), radius = 1400f))
        // Swallow taps so nothing underneath reacts.
        .clickable(enabled = true, onClickLabel = null, indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {}) {
        val s = saved
        if (s != null) { Remembered(s, onDone = onBack); return@Box }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding()
            .padding(top = top).padding(horizontal = RiyoSpacing.gutter)) {
            RiyoIconButton(RiyoGlyphs.Back, "Back", onClick = onBack)
            Text("Capture a moment", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary,
                modifier = Modifier.padding(start = 4.dp, top = RiyoSpacing.xs).semantics { heading() })
            Text("Some moments are worth keeping.", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(start = 4.dp, top = 2.dp))

            Label("What was this?")
            MomentMeaning.entries.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { m -> MeaningTile(m, picked == m, Modifier.weight(1f)) { picked = if (picked == m) null else m } }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
                Spacer(Modifier.height(6.dp))
            }

            // Everything after the choice is optional and appears only once there is a moment.
            AnimatedVisibility(picked != null, enter = fadeIn(tween(220)) + expandVertically(tween(260))) {
                Column {
                    Label("What do you want to remember?", optional = true)
                    OutlinedTextField(words, { words = it.take(LioRepository.MAX_WORDS) }, modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Coffee with Dad after a long week.", color = c.textMuted) }, maxLines = 3,
                        shape = RoundedCornerShape(18.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = LioGreen, unfocusedBorderColor = c.divider,
                            focusedContainerColor = c.surface.copy(alpha = 0.5f), unfocusedContainerColor = c.surface.copy(alpha = 0.35f)))
                    Label("Would you do this again?", optional = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        againLabels.forEach { (r, l) -> RiyoChip(l, again == r, onClick = { again = if (again == r) null else r }) }
                    }
                }
            }
            Spacer(Modifier.height(RiyoSpacing.l))
            RiyoPrimaryButton("Remember this", {
                // Once only: a second tap before the surface changes must not log the moment twice.
                if (saved == null) picked?.let { m -> saved = m; onRemember(m, words.ifBlank { null }, again) }
            }, Modifier.fillMaxWidth(), enabled = picked != null)
            Text("Only on this phone. Never shared, never posted.", style = MaterialTheme.typography.bodySmall, color = c.textMuted,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = RiyoSpacing.s, bottom = RiyoSpacing.xl))
        }
    }
}

@Composable
private fun Label(t: String, optional: Boolean = false) {
    val c = RiyoTheme.colors
    Row(Modifier.padding(start = 4.dp, top = RiyoSpacing.l, bottom = RiyoSpacing.s), verticalAlignment = Alignment.Bottom) {
        Text(t, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
        if (optional) Text("  optional", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
    }
}

/** One meaning: a quiet line icon that gently lights when chosen. Selection is also a ring and bold text, never colour alone. */
@Composable
private fun MeaningTile(m: MomentMeaning, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = RiyoTheme.colors
    val lit by animateFloatAsState(if (selected) 1f else 0f, tween(260, easing = FastOutSlowInEasing), label = "lit")
    val tint by animateColorAsState(if (selected) LioGreen else c.textSecondary, tween(260), label = "tint")
    Column(modifier.heightIn(min = 84.dp).clip(RoundedCornerShape(18.dp))
        .selectable(selected, role = Role.RadioButton, onClick = onClick)
        .semantics { contentDescription = "${m.label}, ${m.hint}" }
        .padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(56.dp)) {
                if (lit > 0f) drawCircle(Brush.radialGradient(listOf(LioGreen.copy(alpha = 0.35f * lit), Color.Transparent)), radius = size.minDimension / 2)
                drawCircle(if (selected) LioGreen.copy(alpha = 0.9f) else c.divider, radius = size.minDimension / 2 - 6.dp.toPx(), style = Stroke(width = (1f + lit).dp.toPx()))
            }
            RiyoIcon(m.glyph(), tint, size = 24.dp)
        }
        Text(m.label.substringBefore(' ').let { if (m == MomentMeaning.OTHER) "Other" else it }, style = MaterialTheme.typography.labelMedium,
            color = if (selected) c.textPrimary else c.textSecondary, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
    }
}

/**
 * "Remembered." A single light gathers and rises toward the tree: the moment joining Trio. Quiet,
 * about a second and a half, then the surface closes. Still for reduced motion.
 */
@Composable
private fun Remembered(m: MomentMeaning, onDone: () -> Unit) {
    val c = RiyoTheme.colors
    val still = reducedMotion()
    val grow = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!still) grow.animateTo(1f, tween(1100, easing = FastOutSlowInEasing))
        kotlinx.coroutines.delay(if (still) 1600 else 900)
        onDone()
    }
    val branch = TrioView.kindOf(m).label.lowercase()
    Column(Modifier.fillMaxSize().clickable(onClickLabel = "Close", onClick = onDone).padding(horizontal = RiyoSpacing.gutter),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(140.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(140.dp)) {
                val g = grow.value
                val center = Offset(size.width / 2, size.height * (0.62f - 0.22f * g))
                drawCircle(Brush.radialGradient(listOf(LioGreen.copy(alpha = 0.45f * g), Color.Transparent), center = center, radius = size.minDimension * 0.42f),
                    radius = size.minDimension * 0.42f, center = center)
                drawCircle(Color.White.copy(alpha = 0.9f * g), radius = 3.dp.toPx() + 3.dp.toPx() * g, center = center)
                // A thin stem of light where it came from.
                drawLine(LioGreen.copy(alpha = 0.35f * g), Offset(size.width / 2, size.height * 0.92f), center, strokeWidth = 1.2.dp.toPx())
            }
        }
        Text("Remembered.", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Text("${m.label}: a small light on your Trio, on its $branch branch.", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
    }
}

// ---------------------------------------------------------------- the constellation

private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM · h:mm a", Locale.ENGLISH)

/**
 * Moments, as a private constellation: grouped by when, each a small star on one thread of light with
 * its icon and your words. Not a feed: no images, no counts of reactions, nothing infinite.
 */
@Composable
fun MomentConstellation(memories: List<LioMemory>, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault(), onOpen: (LioMemory) -> Unit) {
    val c = RiyoTheme.colors
    val groups = remember(memories, today) { MomentGroups.of(memories, today, zone) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 4.dp, top = RiyoSpacing.l), verticalAlignment = Alignment.CenterVertically) {
            Text("Moments", style = MaterialTheme.typography.titleLarge, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        }
        MomentGroups.recurring(memories)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(start = 4.dp, top = 2.dp)) }
        groups.forEach { (title, list) ->
            Text(title, style = MaterialTheme.typography.labelMedium, color = c.textMuted, modifier = Modifier.padding(start = 4.dp, top = RiyoSpacing.m, bottom = 2.dp))
            list.forEachIndexed { i, m -> StarRow(m, first = i == 0, last = i == list.lastIndex, zone = zone) { onOpen(m) } }
        }
    }
}

@Composable
private fun StarRow(m: LioMemory, first: Boolean, last: Boolean, zone: ZoneId, onClick: () -> Unit) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(14.dp)).clickable(onClickLabel = "Open moment", onClick = onClick)
        .semantics { contentDescription = "${m.heading}${m.notes?.let { ", $it" } ?: ""}, ${m.provenance}" },
        verticalAlignment = Alignment.CenterVertically) {
        // The thread: one line through every star of the group, the star itself a soft light.
        Canvas(Modifier.width(36.dp).height(56.dp)) {
            val x = size.width / 2; val y = size.height / 2
            val line = LioGreen.copy(alpha = 0.28f)
            if (!first) drawLine(line, Offset(x, 0f), Offset(x, y), strokeWidth = 1.dp.toPx())
            if (!last) drawLine(line, Offset(x, y), Offset(x, size.height), strokeWidth = 1.dp.toPx())
            drawCircle(Brush.radialGradient(listOf(LioGreen.copy(alpha = 0.45f), Color.Transparent), center = Offset(x, y), radius = 12.dp.toPx()), radius = 12.dp.toPx(), center = Offset(x, y))
            drawCircle(if (c.isDark) Color.White.copy(alpha = 0.9f) else LioGreen, radius = 2.6.dp.toPx(), center = Offset(x, y))
        }
        RiyoIcon(m.glyph(), LioGreen, size = 20.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(m.heading, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            // Provenance by creation source (B4); Riyo's suggested place is not shown here as if it were fact.
            Text(m.notes ?: listOf(m.provenance.replaceFirstChar { it.uppercase() }, Instant.ofEpochMilli(m.start).atZone(zone).format(dayFmt)).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 2)
        }
    }
}

/** Grouping and the one factual line about what recurs. Pure, so it is tested without a screen. */
object MomentGroups {
    fun of(memories: List<LioMemory>, today: LocalDate, zone: ZoneId): List<Pair<String, List<LioMemory>>> {
        fun day(m: LioMemory) = Instant.ofEpochMilli(m.start).atZone(zone).toLocalDate()
        return memories.sortedByDescending { it.start }.groupBy { m ->
            val d = day(m)
            when {
                d == today -> "Today"
                !d.isBefore(today.minusDays(6)) -> "This week"
                !d.isBefore(today.minusDays(30)) -> "This month"
                else -> d.year.let { if (it == today.year) "Earlier this year" else "$it" }
            }
        }.toList()
    }

    /** "Connection comes up most." only when one meaning clearly recurs. Never a count to beat. */
    fun recurring(memories: List<LioMemory>): String? {
        if (memories.size < 3) return null
        val top = memories.mapNotNull { it.meaning }.filter { it != MomentMeaning.OTHER }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
        val first = top.firstOrNull() ?: return null
        if (first.value < 2 || (top.getOrNull(1)?.value ?: 0) == first.value) return null
        return "${first.key.label} comes up most in what you remember."
    }
}
