package com.riyo.app.ui.lio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riyo.app.domain.lio.ExperienceType
import com.riyo.app.domain.lio.LioPrompts
import com.riyo.app.domain.lio.MomentCandidate
import com.riyo.app.domain.lio.Rating
import com.riyo.app.ui.theme.RiyoTheme
import java.time.ZoneId

/** Lio's colour: a soft evening green, distinct from Life Moments' warm light. */
val LioGreen = Color(0xFF6FBF8F)

/**
 * A Lio micro-prompt: small, quiet, one tap. What was observed first ("Paid here around 7:40 PM"),
 * then the inferred question ("Was this a coffee break?").
 * Never an amount; never shown for sensitive places (they never become candidates).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LioPromptCard(
    c: MomentCandidate,
    onYes: () -> Unit, onChoose: (ExperienceType) -> Unit, onNo: () -> Unit, onIgnore: () -> Unit, onWhy: () -> Unit,
    modifier: Modifier = Modifier,
    /** On Home: no merchant name (Contract v4 Decision 10). */
    collapsed: Boolean = false,
) {
    val k = RiyoTheme.colors
    val accent = lioLook().accent
    val p = LioPrompts.of(c, ZoneId.systemDefault(), collapsed)
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
        .background(Brush.verticalGradient(listOf(accent.copy(alpha = if (k.isDark) 0.16f else 0.14f), k.surface)))
        .padding(horizontal = 18.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(accent.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                Text(c.guess?.emoji ?: "✦", fontSize = 16.sp)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(p.kicker, style = MaterialTheme.typography.labelSmall, color = k.textMuted, letterSpacing = 1.8.sp)
                Text(p.title, style = MaterialTheme.typography.titleMedium, color = k.textPrimary, fontWeight = FontWeight.SemiBold)
            }
            Text("Why?", style = MaterialTheme.typography.labelMedium, color = k.textMuted, modifier = Modifier.clip(CircleShape).clickable(onClick = onWhy).padding(8.dp))
        }
        Spacer(Modifier.height(6.dp))
        p.lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = k.textSecondary) }
        Spacer(Modifier.height(8.dp))
        Text(p.question, style = MaterialTheme.typography.titleSmall, color = k.textPrimary)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (p.yesNo) {
                LioPill("${c.guess?.emoji ?: ""} Yes".trim(), true, onClick = onYes)
                LioPill("No", false, onClick = onNo)
            } else {
                p.choices.forEach { t -> LioPill("${t.emoji} ${t.label}", false) { onChoose(t) } }
                LioPill("Just passing by", false, onClick = onNo)
            }
            LioPill("Ignore", false, quiet = true, onClick = onIgnore)
        }
    }
}

/** Right after a Yes: "How was it?", once, skippable. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LioRateCard(place: String, onRate: (Rating) -> Unit, onSkip: () -> Unit, modifier: Modifier = Modifier) {
    val k = RiyoTheme.colors
    val accent = lioLook().accent
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(accent.copy(alpha = 0.12f)).padding(horizontal = 18.dp, vertical = 14.dp)) {
        Text("Remembered: $place", style = MaterialTheme.typography.titleSmall, color = k.textPrimary)
        Text("How was it?", style = MaterialTheme.typography.bodySmall, color = k.textSecondary)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Rating.entries.forEach { r -> LioPill("${r.emoji} ${r.label}", false) { onRate(r) } }
            LioPill("Skip", false, quiet = true, onClick = onSkip)
        }
    }
}

/** The one-time invitation: what Lio does, what it never does, one tap to turn on. */
@Composable
fun LioOfferCard(onTurnOn: () -> Unit, onNotNow: () -> Unit, modifier: Modifier = Modifier) {
    val k = RiyoTheme.colors
    val accent = lioLook().accent
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(accent.copy(alpha = 0.12f)).padding(18.dp)) {
        Text("NEW · LIO", style = MaterialTheme.typography.labelSmall, color = k.textMuted, letterSpacing = 1.8.sp)
        Text("Remember real-life moments, without writing anything", style = MaterialTheme.typography.titleMedium, color = k.textPrimary)
        Spacer(Modifier.height(4.dp))
        Text("When you pay at a café or restaurant, Riyo can later ask one small question and remember it. " +
            "It never asks about health places or online shopping, never shows amounts, and nothing leaves your phone.",
            style = MaterialTheme.typography.bodySmall, color = k.textSecondary)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LioPill("Turn on", true, onClick = onTurnOn)
            LioPill("Not now", false, quiet = true, onClick = onNotNow)
        }
    }
}

@Composable
fun LioPill(text: String, primary: Boolean, quiet: Boolean = false, onClick: () -> Unit) {
    val k = RiyoTheme.colors
    val accent = lioLook().accent
    Box(Modifier.clip(CircleShape)
        .background(when { primary -> accent.copy(alpha = if (k.isDark) 0.45f else 0.35f); quiet -> Color.Transparent; else -> k.surfaceMuted })
        .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (quiet) k.textMuted else k.textPrimary)
    }
}
