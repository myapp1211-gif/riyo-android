package com.riyo.app.ui.design

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ripple
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riyo.app.R
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.ui.theme.RiyoElevation
import com.riyo.app.ui.theme.RiyoIconSize
import com.riyo.app.ui.theme.RiyoMotion
import com.riyo.app.ui.theme.RiyoRadius
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme
import com.riyo.app.ui.theme.RiyoType
import com.riyo.app.ui.theme.color
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import com.riyo.app.ui.theme.RiyoBarColors
import com.riyo.app.ui.theme.RiyoBarLabelKey
import com.riyo.app.ui.theme.RiyoBarPalette
import com.riyo.app.ui.theme.RiyoDomainLook
import com.riyo.app.ui.theme.RiyoMetrics

/*
 * Riyo component library (Phase 3D; docs/RIYO_COMPONENT_LIBRARY.md). Screens compose these; they
 * don't style Material directly. Every colour, size and radius comes from the tokens.
 */

// ====================================================================== brand

enum class LogoVariant { STACKED, WORDMARK, EMBLEM }

/**
 * The approved logo, from the approved asset (never redrawn or recoloured). On a dark background the
 * black wordmark would disappear, so there only the emblem is shown (brand rule, docs/RIYO_BRAND_GUIDELINES.md).
 */
@Composable
fun RiyoLogo(variant: LogoVariant, modifier: Modifier = Modifier, height: Dp = 40.dp) {
    val dark = RiyoTheme.colors.isDark
    val (res, ratio) = when {
        variant == LogoVariant.EMBLEM || dark -> R.drawable.riyo_emblem to (521f / 556f)
        variant == LogoVariant.WORDMARK -> R.drawable.riyo_wordmark to (671f / 303f)
        else -> R.drawable.riyo_logo_stacked to (724f / 883f)
    }
    Image(painterResource(res), contentDescription = "Riyo", contentScale = ContentScale.Fit,
        modifier = modifier.height(height).width(height * ratio))
}

/** Horizontal lockup: emblem + wordmark (the wordmark is dropped on dark surfaces). */
@Composable
fun RiyoBrandBar(modifier: Modifier = Modifier, height: Dp = 30.dp) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        RiyoLogo(LogoVariant.EMBLEM, height = height)
        if (!RiyoTheme.colors.isDark) {
            Spacer(Modifier.width(RiyoSpacing.xs))
            RiyoLogo(LogoVariant.WORDMARK, height = height * 0.78f)
        }
    }
}

/**
 * The Riyo landscape: layered waves under a warm sun, in the logo's language. Used sparingly:
 * the Home hero band, onboarding, empty and permission states.
 */
@Composable
fun RiyoLandscape(modifier: Modifier = Modifier, sunX: Float = 0.78f, sunY: Float = 0.3f, showSun: Boolean = true) {
    val c = RiyoTheme.colors
    Canvas(modifier.semantics { contentDescription = "" }) {
        val w = size.width; val h = size.height
        fun wave(y0: Float, amp: Float, phase: Float): Path = Path().apply {
            moveTo(0f, h * y0)
            val steps = 48
            for (i in 1..steps) {
                val x = w * i / steps
                val y = h * y0 + amp * h * kotlin.math.sin((i.toFloat() / steps * 2.2f + phase) * Math.PI.toFloat())
                lineTo(x, y)
            }
            lineTo(w, h); lineTo(0f, h); close()
        }
        if (showSun) {
            val r = h * 0.16f
            drawCircle(Brush.radialGradient(listOf(c.sun.copy(alpha = 0.35f), Color.Transparent), center = Offset(w * sunX, h * sunY), radius = r * 2.4f),
                radius = r * 2.4f, center = Offset(w * sunX, h * sunY))
            drawCircle(Brush.verticalGradient(listOf(lerp(c.sun, Color.White, 0.25f), c.sun), startY = h * sunY - r, endY = h * sunY + r),
                radius = r, center = Offset(w * sunX, h * sunY))
        }
        if (c.isDark) {
            // Night: the same landscape, lower in tone (never glowing aqua on a dark screen).
            drawPath(wave(0.52f, 0.06f, 0.1f), c.sand.copy(alpha = 0.10f))
            drawPath(wave(0.62f, 0.07f, 0.9f), Brush.verticalGradient(listOf(c.teal.copy(alpha = 0.30f), c.teal.copy(alpha = 0.12f)), startY = h * 0.55f, endY = h))
            drawPath(wave(0.74f, 0.06f, 1.6f), Brush.verticalGradient(listOf(c.aquaContainer, c.backgroundSecondary), startY = h * 0.68f, endY = h))
        } else {
            drawPath(wave(0.52f, 0.06f, 0.1f), c.sand.copy(alpha = 0.55f))
            drawPath(wave(0.62f, 0.07f, 0.9f), Brush.verticalGradient(listOf(c.aqua.copy(alpha = 0.55f), c.aqua.copy(alpha = 0.25f)), startY = h * 0.55f, endY = h))
            drawPath(wave(0.74f, 0.06f, 1.6f), Brush.verticalGradient(listOf(c.teal.copy(alpha = 0.75f), c.deepTeal.copy(alpha = 0.85f)), startY = h * 0.68f, endY = h))
        }
    }
}

// ====================================================================== layout primitives

/** A calm surface. Tone separates it from the background; only a whisper of warm shadow. */
@Composable
fun RiyoSurface(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = RiyoTheme.colors.surface,
    radius: Dp = RiyoRadius.large,
    padding: PaddingValues = PaddingValues(RiyoSpacing.l),
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    val c = RiyoTheme.colors
    Box(
        modifier.fillMaxWidth()
            .shadow(if (c.isDark) 0.dp else RiyoElevation.floating, shape, ambientColor = c.brown.copy(alpha = RiyoElevation.shadowAlpha),
                spotColor = c.brown.copy(alpha = RiyoElevation.shadowAlpha))
            .clip(shape).background(color)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
    ) { content() }
}

/** "Now  (3)": a section title with an optional count, as on the reference Home. */
@Composable
fun RiyoSectionHeader(title: String, modifier: Modifier = Modifier, count: Int? = null, trailing: (@Composable () -> Unit)? = null) {
    // Look 2 (plan R5 C-1c; E-11, P-03, R-02, L-04): the domain's section title on Look 1 routes; TODAY is today's, below.
    RiyoDomainLook.metrics?.let { m -> RiyoDomainSectionHeader(title, m, modifier, count, trailing); return }
    val c = RiyoTheme.colors
    Row(modifier.fillMaxWidth().padding(top = RiyoSpacing.xl, bottom = RiyoSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        if (count != null && count > 0) {
            Spacer(Modifier.width(RiyoSpacing.xs))
            Box(Modifier.clip(CircleShape).background(c.aquaContainer).padding(horizontal = 8.dp, vertical = 2.dp)) {
                Text("$count", style = RiyoType.numeric, color = if (c.isDark) c.cream else c.deepTeal)
            }
        }
        Spacer(Modifier.weight(1f))
        trailing?.invoke()
    }
}

// ====================================================================== numbers

/** A number with its label ("74 / checks"). */
@Composable
fun RiyoStat(value: String, label: String, modifier: Modifier = Modifier, align: Alignment.Horizontal = Alignment.CenterHorizontally) {
    val c = RiyoTheme.colors
    Column(modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = align) {
        AnimatedContent(value, transitionSpec = { fadeIn(tween(RiyoMotion.MEDIUM)) togetherWith fadeOut(tween(RiyoMotion.SHORT)) }, label = "stat") { v ->
            Text(v, style = RiyoType.stat, color = c.textPrimary)
        }
        Text(label, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, textAlign = if (align == Alignment.CenterHorizontally) TextAlign.Center else TextAlign.Start)
    }
}

/** A small tinted pill for a change against your usual ("↓ 12% vs your usual"). */
@Composable
fun RiyoDeltaPill(text: String, modifier: Modifier = Modifier) {
    val c = RiyoTheme.colors
    Box(modifier.clip(CircleShape).background(c.aquaContainer).padding(horizontal = 10.dp, vertical = 4.dp)) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = if (c.isDark) c.cream else c.deepTeal)
    }
}

// ====================================================================== attention

/** An attention level as a quiet dot + word (never a loud badge). */
@Composable
fun RiyoAttentionBadge(level: PriorityLevel, modifier: Modifier = Modifier, label: String = level.label) {
    val c = RiyoTheme.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(level.color()))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
    }
}

// ====================================================================== buttons & chips

@Composable
fun RiyoPrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, glyph: RiyoGlyph? = null) {
    RiyoDomainLook.metrics?.let { m -> RiyoDomainButton(text, onClick, modifier, enabled, glyph, m, outlined = false); return } // Look 2 C-1d (E-16)
    val c = RiyoTheme.colors
    Button(onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 48.dp), shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = c.primary, contentColor = c.onPrimary),
        contentPadding = PaddingValues(horizontal = RiyoSpacing.l, vertical = RiyoSpacing.s)) {
        if (glyph != null) { androidx.compose.material3.Icon(glyph.vector, null, Modifier.size(RiyoIconSize.inline)); Spacer(Modifier.width(RiyoSpacing.xs)) }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun RiyoSecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, glyph: RiyoGlyph? = null) {
    RiyoDomainLook.metrics?.let { m -> RiyoDomainButton(text, onClick, modifier, enabled, glyph, m, outlined = true); return } // Look 2 C-1d (E-17)
    val c = RiyoTheme.colors
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 48.dp), shape = CircleShape,
        colors = ButtonDefaults.outlinedButtonColors(containerColor = c.surfaceElevated, contentColor = c.textPrimary),
        border = androidx.compose.foundation.BorderStroke(1.dp, c.divider),
        contentPadding = PaddingValues(horizontal = RiyoSpacing.l, vertical = RiyoSpacing.s)) {
        if (glyph != null) { androidx.compose.material3.Icon(glyph.vector, null, Modifier.size(RiyoIconSize.inline)); Spacer(Modifier.width(RiyoSpacing.xs)) }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun RiyoTertiaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    RiyoDomainLook.metrics?.let { m -> RiyoDomainButton(text, onClick, modifier, enabled, null, m, outlined = true); return } // Look 2 C-1d (E-17)
    val c = RiyoTheme.colors
    Button(onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 48.dp), shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = c.sandContainer, contentColor = if (c.isDark) c.cream else c.brown),
        elevation = null, contentPadding = PaddingValues(horizontal = RiyoSpacing.l, vertical = RiyoSpacing.s)) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** A chip: selected = deep teal fill with a check; unselected = soft mist. */
@Composable
fun RiyoChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, glyph: RiyoGlyph? = null) {
    RiyoDomainLook.metrics?.let { m -> RiyoDomainChip(text, selected, onClick, modifier, glyph, m); return } // Look 2 C-1e (E-18)
    val c = RiyoTheme.colors
    val bg by animateColorAsState(if (selected) (if (c.isDark) c.aquaContainer else c.deepTeal) else c.surfaceMuted, tween(RiyoMotion.SHORT), label = "chip")
    val fg = if (selected) (if (c.isDark) c.cream else Color.White) else c.textPrimary
    Row(
        modifier.heightIn(min = 36.dp).clip(CircleShape).background(bg)
            .selectable(selected, onClick = onClick, role = Role.Checkbox)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val icon = if (selected) RiyoGlyphs.Check else glyph
        if (icon != null) { androidx.compose.material3.Icon(icon.vector, null, Modifier.size(16.dp), tint = fg); Spacer(Modifier.width(6.dp)) }
        // Always one line at its natural width; a row of chips scrolls rather than squeezing a word apart.
        Text(text, style = MaterialTheme.typography.labelMedium, color = fg, maxLines = 1, softWrap = false)
    }
}

/** A pill segmented control ("Today · 7 Days · 30 Days"). */
@Composable
fun RiyoSegmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    RiyoDomainLook.metrics?.let { m -> RiyoDomainSegmented(options, selected, onSelect, modifier, m); return } // Look 2 C-1e (E-19)
    val c = RiyoTheme.colors
    Row(modifier.fillMaxWidth().clip(CircleShape).background(c.surfaceMuted).padding(4.dp)) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            val bg by animateColorAsState(if (on) (if (c.isDark) c.aquaContainer else c.deepTeal) else Color.Transparent, tween(RiyoMotion.MEDIUM), label = "seg")
            Box(
                Modifier.weight(1f).heightIn(min = 40.dp).clip(CircleShape).background(bg)
                    .selectable(on, onClick = { onSelect(i) }, role = Role.Tab),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1,
                    color = if (on) (if (c.isDark) c.cream else Color.White) else c.textSecondary)
            }
        }
    }
}

// ====================================================================== privacy

/**
 * "Message content is hidden." An intentional, elegant gate in front of private text. Collapsed UI
 * never takes content at all; this is only used in detail screens.
 */
@Composable
fun RiyoPrivacyReveal(revealed: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, hiddenText: String = "Message content is hidden.") {
    val c = RiyoTheme.colors
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(RiyoRadius.medium)).background(c.surfaceMuted)
            .toggleable(revealed, onValueChange = { onToggle() }, role = Role.Switch)
            .padding(horizontal = RiyoSpacing.m, vertical = RiyoSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RiyoIcon(RiyoGlyphs.Privacy, c.teal, size = 22.dp)
        Spacer(Modifier.width(RiyoSpacing.s))
        Text(if (revealed) "Messages are showing" else hiddenText, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary, modifier = Modifier.weight(1f))
        Text(if (revealed) "Hide" else "Reveal", style = MaterialTheme.typography.labelLarge, color = if (c.isDark) c.aqua else c.primary)
    }
}

// ====================================================================== states

/** An empty state with a small landscape: calm, never an error. */
@Composable
fun RiyoEmptyState(title: String, body: String, modifier: Modifier = Modifier, showSun: Boolean = true) {
    RiyoDomainLook.colors?.let { d -> RiyoDomainEmptyState(title, body, d.secondText, modifier); return } // Look 2 C-1f (E-23)
    val c = RiyoTheme.colors
    Column(modifier.fillMaxWidth().padding(vertical = RiyoSpacing.xl), horizontalAlignment = Alignment.CenterHorizontally) {
        RiyoLandscape(Modifier.width(180.dp).height(96.dp).clip(RoundedCornerShape(RiyoRadius.large)).background(c.backgroundSecondary),
            sunX = 0.7f, sunY = 0.34f, showSun = showSun)
        Spacer(Modifier.height(RiyoSpacing.m))
        Text(title, style = MaterialTheme.typography.titleMedium, color = c.textPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(RiyoSpacing.xxs))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 320.dp))
    }
}

/** A permission, explained before it's asked for ("why" first; no pressure). */
@Composable
fun RiyoPermissionCard(title: String, why: String, action: String, onAction: () -> Unit, modifier: Modifier = Modifier, glyph: RiyoGlyph = RiyoGlyphs.Notification,
                       secondary: String? = null, onSecondary: (() -> Unit)? = null) {
    val c = RiyoTheme.colors
    RiyoSurface(modifier) {
        Column {
            RiyoIconTile(glyph, c.teal)
            Spacer(Modifier.height(RiyoSpacing.s))
            Text(title, style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
            Spacer(Modifier.height(RiyoSpacing.xxs))
            Text(why, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
            Spacer(Modifier.height(RiyoSpacing.m))
            Row(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.s)) {
                RiyoPrimaryButton(action, onAction)
                if (secondary != null && onSecondary != null) RiyoSecondaryButton(secondary, onSecondary)
            }
        }
    }
}

/** A calm loading placeholder (soft shimmer), shaped like the content that's coming. */
@Composable
fun RiyoSkeleton(modifier: Modifier = Modifier, height: Dp = 72.dp) {
    val c = RiyoTheme.colors
    val t = rememberInfiniteTransition(label = "skeleton")
    val a by t.animateFloat(0.45f, 0.85f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "a")
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(RiyoRadius.large)).background(c.surfaceMuted.copy(alpha = a)))
}

/** A human error, with a way forward. Never an exception message. */
@Composable
fun RiyoErrorState(onRetry: (() -> Unit)?, modifier: Modifier = Modifier, text: String = "Riyo couldn't load this right now.") {
    val c = RiyoTheme.colors
    Column(modifier.fillMaxWidth().padding(RiyoSpacing.xl), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary, textAlign = TextAlign.Center)
        if (onRetry != null) { Spacer(Modifier.height(RiyoSpacing.s)); RiyoSecondaryButton("Try again", onRetry) }
    }
}

// ====================================================================== settings rows

/** A settings row: icon tile, title, one line of explanation, chevron. */
@Composable
fun RiyoSettingsRow(glyph: RiyoGlyph, tint: Color, title: String, body: String?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    RiyoDomainLook.metrics?.let { m -> RiyoDomainSettingsRow(glyph, tint, title, body, modifier, m, onClick); return } // Look 2 C-1f (P-02)
    val c = RiyoTheme.colors
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(RiyoRadius.medium)).clickable(onClick = onClick)
            .padding(horizontal = RiyoSpacing.s, vertical = RiyoSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RiyoIconTile(glyph, tint, size = 44.dp)
        Spacer(Modifier.width(RiyoSpacing.m))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            if (body != null) Text(body, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
        androidx.compose.material3.Icon(RiyoIcons.ChevronRight, null, tint = c.textMuted, modifier = Modifier.size(RiyoIconSize.inline))
    }
}

/** A switch row with its explanation. */
@Composable
fun RiyoToggleRow(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    RiyoDomainLook.metrics?.let { m -> RiyoDomainToggleRow(title, body, checked, onChange, modifier, m); return } // Look 2 section 3.5 rule 3 (E-21)
    val c = RiyoTheme.colors
    Row(
        modifier.fillMaxWidth().toggleable(checked, onValueChange = onChange, role = Role.Switch).padding(vertical = RiyoSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            Text(body, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
        Spacer(Modifier.width(RiyoSpacing.m))
        Switch(checked, onCheckedChange = null, colors = SwitchDefaults.colors(
            checkedThumbColor = if (com.riyo.app.ui.theme.LocalRiyoLook.current == com.riyo.app.ui.theme.RiyoLook.LOOK1) c.onPrimary else Color.White, checkedTrackColor = c.primary, checkedBorderColor = c.primary,
            uncheckedThumbColor = c.textMuted, uncheckedTrackColor = c.surfaceMuted, uncheckedBorderColor = c.outline,
        ))
    }
}

// ====================================================================== navigation

/**
 * One bar slot (Look 2; the owner's Look 2 approval line, sha256 8d37eb6d80e8f7761aaf03aefdf5f816d386c4b814db79c02c7ae4988146e463):
 * its route, its visible label (DIO, FIO, LIO, Home, MIO, RIO, TIO; OC-09 (a)), its Lucide icon (OC-11 (a)) and its spoken name
 * (Dio … Tio, Home; OC-10 (a)).
 */
class RiyoNavItem(val route: String, val label: String, val icon: ImageVector, val spoken: String = label) {
    /** Today's form (a glyph), kept so callers that pass a glyph compile unchanged (plan R5 C-1a); spoken = the label. */
    constructor(route: String, label: String, glyph: RiyoGlyph) : this(route, label, glyph.vector, label)
}

/**
 * Riyo's bottom navigation, the Look 2 bar (sheet R10 section 4.1; plan R5 section 3.3): seven equal slots, 24 dp Lucide icons,
 * 12 sp labels, a 40 dp Home disc, an 18 x 2 dp underline on the selected slot, a 48 x 34 dp pressed pill and no ripple; 70 dp
 * plus the navigation-bar inset, growing only as large text needs (Master's Q-N3 (a)). Over the Home and Dio live scenes
 * ([overScene]) it lies on today's fade and wave (OC-13 (a)); elsewhere on the tab's own page colour, with the tab's divider as
 * a 1 dp hairline inside its top (OC-03 (a)). [colors] are the bar's accents (RiyoBarPalette.look2, OC-02 (a)).
 */
@Composable
fun RiyoBottomNav(items: List<RiyoNavItem>, selectedRoute: String?, onSelect: (String) -> Unit, modifier: Modifier = Modifier, overScene: Boolean = false,
                  colors: RiyoBarColors = RiyoBarPalette.look2(RiyoTheme.colors.isDark)) {
    val c = RiyoTheme.colors
    // Over the scene the list scrolls behind the row, so the row sits on a soft fade (clear at the top, nearly the page colour
    // where the labels are): text passing behind never collides with an orb or a label.
    val fade = Brush.verticalGradient(0f to Color.Transparent, 0.30f to c.background.copy(alpha = 0.94f), 1f to c.background.copy(alpha = 0.99f))
    // Over the scene the row also lies on a soft blue wave (the mockup's), drawn behind the orbs.
    val wave = if (c.isDark) Color(0xFF2A4658) else Color(0xFFBFD8F2)
    Column(
        modifier.fillMaxWidth().then(
            if (overScene) Modifier.background(fade).drawBehind {
                val w = size.width; val h = size.height
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(0f, h * 0.42f)
                    cubicTo(w * 0.25f, h * 0.18f, w * 0.40f, h * 0.55f, w * 0.60f, h * 0.30f)
                    cubicTo(w * 0.78f, h * 0.10f, w * 0.90f, h * 0.35f, w, h * 0.22f)
                    lineTo(w, h); lineTo(0f, h); close()
                }
                drawPath(path, Brush.verticalGradient(listOf(wave.copy(alpha = if (c.isDark) 0.42f else 0.55f), Color.Transparent), startY = h * 0.1f, endY = h))
            }.padding(top = 20.dp) else Modifier.background(c.background),
        ),
    ) {
        RiyoBarRow(items, selectedRoute, onSelect, colors, hairline = if (overScene) null else c.divider)
    }
}

/**
 * The row of seven slots (the preview's BottomBar, PreviewApp.kt:411-468 at 897ea51, with the owner's sizes). Each slot is one
 * merged node: Role.Tab, its selected state and its spoken name; the visible label's own semantics are cleared, so the name is
 * read once (R10:876, B-19). The whole slot is the target (B-20).
 */
@Composable
private fun RiyoBarRow(items: List<RiyoNavItem>, selectedRoute: String?, onSelect: (String) -> Unit, colors: RiyoBarColors, hairline: Color?) {
    Row(
        Modifier.fillMaxWidth().testTag("nav-row")
            .drawBehind { if (hairline != null) drawRect(hairline, size = Size(size.width, 1.dp.toPx())) }
            // D-04 and Master's Q-N3 (a): exactly 70 dp at font scale 1, taller only as larger text needs, never the whole host.
            .navigationBarsPadding().heightIn(min = 70.dp).height(IntrinsicSize.Min),
    ) {
        items.forEachIndexed { i, item ->
            val on = item.route == selectedRoute
            val home = i == 3
            val press = remember { MutableInteractionSource() }
            val pressed by press.collectIsPressedAsState()
            val tint = if (on) colors.selected else colors.unselected // one tint for icon and label (OC-04 (a))
            Column(
                Modifier.weight(1f).fillMaxHeight().testTag("nav-slot-$i")
                    .selectable(on, interactionSource = press, indication = null, role = Role.Tab) { onSelect(item.route) }
                    .semantics(mergeDescendants = true) { contentDescription = item.spoken },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.padding(top = 6.dp).height(40.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (home) Box(
                        Modifier.testTag("nav-disc").size(40.dp).background(if (pressed) colors.pressedDisc else colors.disc, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        androidx.compose.material3.Icon(item.icon, null, tint = if (pressed) colors.pressedHouse else colors.house,
                            modifier = Modifier.testTag("nav-icon-$i").size(24.dp))
                    } else Box(
                        Modifier.testTag("nav-pill-$i").size(48.dp, 34.dp)
                            .background(if (pressed) colors.pressedPill else Color.Transparent, RoundedCornerShape(17.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        androidx.compose.material3.Icon(item.icon, null, tint = tint, modifier = Modifier.testTag("nav-icon-$i").size(24.dp))
                    }
                }
                Spacer(Modifier.height(2.dp))
                // The label sits on its 15 sp line (R10 section 4.1): the line box is exactly the line height, and the glyphs are centred
                // in it, as the preview's CSS line box does. The label's own semantics are cleared (read once); its tag and visible
                // text ride on test-only properties.
                val line = with(androidx.compose.ui.platform.LocalDensity.current) { RiyoType.navLabel.lineHeight.toDp() }
                Box(Modifier.height(line).clearAndSetSemantics { testTag = "nav-label-$i"; this[RiyoBarLabelKey] = item.label }, contentAlignment = Alignment.Center) {
                    Text(item.label, style = RiyoType.navLabel.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.Medium),
                        color = if (home && !on) colors.homeLabel else tint, maxLines = 1, softWrap = false, textAlign = TextAlign.Center,
                        modifier = Modifier.wrapContentHeight(unbounded = true))
                }
                Box(Modifier.padding(top = 3.dp).size(18.dp, 2.dp).testTag("nav-underline-$i")
                    .background(if (on) colors.underline else Color.Transparent, RoundedCornerShape(1.dp)))
            }
        }
    }
}

/** A round 48dp icon button (back, search, more) in the Riyo style. */
@Composable
fun RiyoIconButton(glyph: RiyoGlyph, contentDescription: String, modifier: Modifier = Modifier, tint: Color? = null, onClick: () -> Unit) {
    // Look 2 (plan R5 C-1b; E-09): on Look 1 routes a bare icon; TODAY is today's, below.
    RiyoDomainLook.metrics?.let { m -> RiyoBareIconButton(glyph.vector, contentDescription, m, modifier, tint, onClick = onClick); return }
    val c = RiyoTheme.colors
    Box(
        modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick, role = Role.Button)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(c.surfaceElevated).border(1.dp, c.divider, CircleShape), contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(glyph.vector, null, tint = tint ?: c.textPrimary, modifier = Modifier.size(RiyoIconSize.inline))
        }
    }
}

@Suppress("unused")
private fun RowScope.unused() = Unit

// ====================================================================== Look 2, the domain forms (plan R5 C-1b to C-1g)

/** C-1b: the Lucide form of the icon button. On Look 1 routes bare (E-09); on TODAY today's disc with the vector inside. */
@Composable
fun RiyoIconButton(icon: ImageVector, contentDescription: String, modifier: Modifier = Modifier, tint: Color? = null, onClick: () -> Unit) {
    val m = RiyoDomainLook.metrics
    if (m != null) { RiyoBareIconButton(icon, contentDescription, m, modifier, tint, onClick = onClick); return }
    val c = RiyoTheme.colors
    Box(
        modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick, role = Role.Button)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(c.surfaceElevated).border(1.dp, c.divider, CircleShape), contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(icon, null, tint = tint ?: c.textPrimary, modifier = Modifier.size(RiyoIconSize.inline))
        }
    }
}

/** C-1c: the domain's section header (title per section 4.3, the shared pages' start 16 and top 6), with the count pill kept (OC-21 (a)). */
@Composable
private fun RiyoDomainSectionHeader(title: String, m: RiyoMetrics, modifier: Modifier, count: Int?, trailing: (@Composable () -> Unit)?) {
    val c = RiyoTheme.colors
    Row(modifier.fillMaxWidth().padding(start = m.sectionTitleStart, top = m.sectionTitleTop, bottom = m.sectionTitleBottom), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = m.sectionTitle, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        if (count != null && count > 0) {
            Spacer(Modifier.width(RiyoSpacing.xs))
            Box(Modifier.background(c.aquaContainer, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp)) {
                Text("$count", style = (m.sectionLink ?: m.caption).copy(fontFeatureSettings = "tnum"), color = c.primary)
            }
        }
        Spacer(Modifier.weight(1f))
        trailing?.invoke()
    }
}

/** C-1d (E-16, E-17): the domain's main and outlined pills; no clip, so the 48 dp widening is whole. */
@Composable
private fun RiyoDomainButton(text: String, onClick: () -> Unit, modifier: Modifier, enabled: Boolean, glyph: RiyoGlyph?, m: RiyoMetrics, outlined: Boolean) {
    val c = RiyoTheme.colors
    val shape = CircleShape
    val fill = if (outlined) c.surface else c.primary
    val ink = when { !outlined -> c.onPrimary; m.outlinedInk -> c.textPrimary; else -> c.primary }
    Row(
        modifier.heightIn(min = m.mainButtonHeight).background(fill.copy(alpha = if (enabled) 1f else 0.38f), shape)
            .then(if (outlined) Modifier.border(m.outlinedEdge, c.outline, shape) else Modifier)
            .riyoPressable(Role.Button, onClick, shape, if (c.isDark) c.surfaceMuted else c.aquaContainer, "domain-button", enabled = enabled)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (glyph != null) { androidx.compose.material3.Icon(glyph.vector, null, Modifier.size(18.dp), tint = ink); Spacer(Modifier.width(RiyoSpacing.xs)) }
        Text(text, style = if (outlined) m.outlinedLabel else m.mainButtonLabel, color = ink.copy(alpha = if (enabled) 1f else 0.6f), maxLines = 1)
    }
}

/** C-1e (E-18): the domain's chip; no check icon (the selected state is spoken as today); Lio's has an edge; no clip. */
@Composable
private fun RiyoDomainChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier, glyph: RiyoGlyph?, m: RiyoMetrics) {
    val c = RiyoTheme.colors
    val bg by animateColorAsState(if (selected) c.primary else c.surfaceMuted, tween(RiyoMotion.SHORT), label = "chip")
    val fg = if (selected) c.onPrimary else c.textPrimary
    Row(
        modifier.heightIn(min = m.chipMinHeight).background(bg, CircleShape)
            .then(if (m.chipEdge && !selected) Modifier.border(1.dp, c.divider, CircleShape) else Modifier)
            .selectable(selected, onClick = onClick, role = Role.Checkbox)
            .padding(horizontal = m.chipPadHorizontal, vertical = m.chipPadVertical),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyph != null) { androidx.compose.material3.Icon(glyph.vector, null, Modifier.size(16.dp), tint = fg); Spacer(Modifier.width(6.dp)) }
        Text(text, style = m.chipLabel, color = fg, maxLines = 1, softWrap = false)
    }
}

/** C-1e (E-19): the domain's segmented pill; each segment selectable with no clip. */
@Composable
private fun RiyoDomainSegmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier, m: RiyoMetrics) {
    val c = RiyoTheme.colors
    Row(modifier.fillMaxWidth().background(c.surfaceMuted, CircleShape).padding(4.dp)) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            val bg by animateColorAsState(if (on) c.primary else Color.Transparent, tween(RiyoMotion.MEDIUM), label = "seg")
            Box(
                Modifier.weight(1f).heightIn(min = m.chipMinHeight).background(bg, CircleShape)
                    .selectable(on, onClick = { onSelect(i) }, role = Role.Tab),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = m.chipLabel, maxLines = 1, color = if (on) c.onPrimary else c.textSecondary)
            }
        }
    }
}

/** C-1f (P-02): the settings row as Rio's `irow`: a 36 dp well, title per section 4.3, one line, an 18 dp chevron in the domain's chevron colour. */
@Composable
private fun RiyoDomainSettingsRow(glyph: RiyoGlyph, tint: Color, title: String, body: String?, modifier: Modifier, m: RiyoMetrics, onClick: () -> Unit) {
    val c = RiyoTheme.colors
    val d = RiyoDomainLook.colors!!
    Row(
        modifier.fillMaxWidth().heightIn(min = m.rowMinHeight).clickable(onClick = onClick).padding(horizontal = m.rowPadHorizontal, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).background(tint.copy(alpha = if (c.isDark) 0.22f else 0.16f), CircleShape), contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(glyph.vector, null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = m.rowTitle, color = c.textPrimary)
            if (body != null) Text(body, style = m.rowLine, color = d.secondText)
        }
        androidx.compose.material3.Icon(RiyoLucide.ChevronRight, null, tint = d.chevron, modifier = Modifier.size(18.dp))
    }
}

/** Section 3.5 rule 3 (E-21): the switch row with the domain's custom switch; the row is the toggleable node (48 dp and more). */
@Composable
private fun RiyoDomainToggleRow(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier, m: RiyoMetrics) {
    val c = RiyoTheme.colors
    val d = RiyoDomainLook.colors!!
    Row(
        modifier.fillMaxWidth().heightIn(min = m.rowMinHeight).toggleable(checked, onValueChange = onChange, role = Role.Switch).padding(vertical = RiyoSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = m.rowTitle, color = c.textPrimary)
            Text(body, style = m.rowLine, color = d.secondText)
        }
        Spacer(Modifier.width(RiyoSpacing.m))
        RiyoSwitch(checked, onChange = null, domain = com.riyo.app.ui.theme.LocalRiyoDomain.current)
    }
}

/**
 * C-1g (OC-20 (a); D-17): the Riyo emblem bare in a 48 dp box, with the same spoken label and click label as the frozen
 * RiyoGlyphButton (ui/screens/HomeFlowUi.kt, not edited; the frozen tabs keep it). One tap to the Riyo Centre.
 */
@Composable
fun RiyoGlyphButtonBare(waits: Boolean, onClick: () -> Unit) {
    val c = RiyoTheme.colors
    Box(Modifier.size(48.dp)
        .riyoPressable(Role.Button, onClick, CircleShape, if (c.isDark) c.surfaceMuted else c.aquaContainer, "riyo-glyph", onClickLabel = "Open Riyo Centre")
        .semantics { contentDescription = if (waits) "Riyo Centre, something is waiting" else "Riyo Centre" },
        contentAlignment = Alignment.Center) {
        RiyoLogo(LogoVariant.EMBLEM, height = 24.dp)
        if (waits) Box(Modifier.align(Alignment.TopEnd).padding(top = 9.dp, end = 9.dp).size(8.dp).background(c.teal, CircleShape))
    }
}
