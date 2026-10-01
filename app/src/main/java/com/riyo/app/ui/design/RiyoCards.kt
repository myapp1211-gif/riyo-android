package com.riyo.app.ui.design

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.engine.ThreadSummary
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.theme.RiyoElevation
import com.riyo.app.ui.theme.RiyoIconSize
import com.riyo.app.ui.theme.RiyoRadius
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme
import com.riyo.app.ui.theme.RiyoType

/**
 * A thread on Home. It can ONLY show what [ThreadSummary] carries (app, who or what, how many, when,
 * how important, why): there is no parameter through which message text could reach it.
 */
@Composable
fun RiyoThreadCard(
    summary: ThreadSummary,
    packageName: String,
    level: PriorityLevel,
    count: Int,
    onOpen: () -> Unit,
    onNotImportant: () -> Unit,
    onHandled: () -> Unit,
    modifier: Modifier = Modifier,
    reminderLine: String? = null,
    menu: (@Composable () -> Unit)? = null,
) {
    val c = RiyoTheme.colors
    val shape = RoundedCornerShape(RiyoRadius.large)
    Column(
        modifier.fillMaxWidth()
            .shadow(if (c.isDark) 0.dp else RiyoElevation.floating, shape, ambientColor = c.brown.copy(alpha = RiyoElevation.shadowAlpha), spotColor = c.brown.copy(alpha = RiyoElevation.shadowAlpha))
            .clip(shape).background(c.surface)
            .clickable(onClick = onOpen)
            .padding(start = RiyoSpacing.m, top = RiyoSpacing.m, end = RiyoSpacing.xs, bottom = 0.dp)
            .animateContentSize()
            .semantics(mergeDescendants = false) { },
    ) {
        Row(verticalAlignment = Alignment.Top) {
            AppIcon(packageName, summary.appName, 44.dp)
            Spacer(Modifier.width(RiyoSpacing.s))
            Column(Modifier.weight(1f)) {
                Text(summary.title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(summary.appName.takeIf { it != summary.title }, summary.countLine).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = RiyoSpacing.xxs), verticalAlignment = Alignment.CenterVertically) {
                    RiyoAttentionBadge(level, label = summary.levelLabel)
                    Text(" · ${summary.timeLine.removePrefix("Latest activity · ")}", style = MaterialTheme.typography.labelMedium, color = c.textMuted, maxLines = 1)
                }
                reminderLine?.let {
                    Row(Modifier.padding(top = RiyoSpacing.xxs), verticalAlignment = Alignment.CenterVertically) {
                        Icon(RiyoIcons.Later, null, tint = c.attention, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(it, style = MaterialTheme.typography.labelMedium, color = c.attention)
                    }
                }
                if (summary.why.isNotBlank()) Text(summary.why, style = MaterialTheme.typography.labelMedium, color = if (c.isDark) c.aqua else c.teal,
                    modifier = Modifier.padding(top = RiyoSpacing.xxs), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (count > 1) {
                Box(Modifier.padding(end = RiyoSpacing.xs).size(26.dp).clip(CircleShape).background(if (c.isDark) c.aquaContainer else c.deepTeal),
                    contentAlignment = Alignment.Center) {
                    Text("$count", style = RiyoType.numeric, color = if (c.isDark) c.cream else Color.White)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            menu?.invoke()
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onNotImportant, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Not important", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
            }
            TextButton(onClick = onHandled, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(RiyoIcons.Check, null, Modifier.size(18.dp), tint = if (c.isDark) c.aqua else c.primary)
                Spacer(Modifier.width(4.dp))
                Text("Handled", style = MaterialTheme.typography.labelMedium, color = if (c.isDark) c.aqua else c.primary)
            }
        }
    }
}

/** "14 notifications": the number carries the colour, the words stay quiet. */
@Composable
fun RiyoStatLine(
    line: String,
    modifier: Modifier = Modifier,
    numberColor: Color = RiyoTheme.colors.teal,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodySmall,
    color: Color = RiyoTheme.colors.textSecondary,
    /** Lines reserved and allowed (a fixed slot, so cards in a grid keep one height). */
    lines: Int = 1,
) {
    // Every count in "18 conversations · 18 people" carries the colour, not only the first.
    val counts = Regex("""(?<=^|· )\d[\d,]*""")
    Text(
        buildAnnotatedString {
            var at = 0
            counts.findAll(line).forEach { m ->
                append(line.substring(at, m.range.first))
                withStyle(SpanStyle(color = numberColor, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)) { append(m.value) }
                at = m.range.last + 1
            }
            append(line.substring(at))
        },
        style = style, color = color, minLines = lines, maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = modifier,
    )
}

/**
 * A Space at a glance: its icon, its name, and activity as statistics (never content), with the
 * attention line in terracotta when something needs you.
 */
@Composable
fun RiyoSpaceCard(
    glyph: RiyoGlyph,
    tint: Color,
    label: String,
    lines: List<String>,
    attentionLine: String?,
    needsAttention: Boolean,
    latest: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = RiyoTheme.colors
    RiyoSurface(modifier.semantics(mergeDescendants = true) {}, onClick = onClick, padding = PaddingValues(RiyoSpacing.m)) {
        Column(Modifier.heightIn(min = 132.dp)) {
            RiyoIcon(glyph, tint, size = 36.dp)
            Spacer(Modifier.height(RiyoSpacing.s))
            Text(label, style = MaterialTheme.typography.titleSmall, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(RiyoSpacing.xxs))
            lines.forEach { RiyoStatLine(it) }
            if (attentionLine != null) RiyoStatLine(attentionLine, numberColor = if (needsAttention) c.attention else c.teal)
            if (latest != null) {
                Spacer(Modifier.height(RiyoSpacing.xxs))
                Text(latest, style = MaterialTheme.typography.labelSmall, color = c.textMuted, maxLines = 1)
            }
        }
    }
}

@Suppress("unused") private val keepIconSize = RiyoIconSize.inline
@Suppress("unused") private val keepArrangement = Arrangement.Start
@Suppress("unused") private fun Modifier.describe(s: String) = semantics { contentDescription = s }
