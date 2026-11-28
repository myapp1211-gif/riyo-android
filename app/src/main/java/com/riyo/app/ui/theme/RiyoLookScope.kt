package com.riyo.app.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics

/**
 * Look 1 (the owner's f.1 line): re-provides [RiyoTheme] with the current light or dark flag and [look], and the look's main
 * text as the content colour, so a page placed straight in the app Scaffold never falls back to a colour the frozen scheme
 * cannot match. Frozen routes are never wrapped: nothing here is composed on them.
 */
@Composable
fun RiyoLookScope(look: RiyoLook, content: @Composable () -> Unit) {
    RiyoTheme(dark = RiyoTheme.colors.isDark, look = look) {
        CompositionLocalProvider(LocalContentColor provides RiyoTheme.colors.textPrimary) { content() }
    }
}

/** Where a probe sits, so a test reads the node it means (re-check L-1): the root Box, the Scaffold, the NavHost, the bar, a page. */
enum class RiyoProbeSite { ROOT, SCAFFOLD, NAVHOST, BAR, DESTINATION }

/*
 * Test-only semantics hook (sheet e.2): custom keys that carry no words and nothing a person sees or hears. A probe is a
 * semantics-only modifier (no size, padding, draw or layout), chained only onto nodes that already exist, or onto a page's one
 * layout-neutral box.
 */
val RiyoProbeSiteKey = SemanticsPropertyKey<RiyoProbeSite>("RiyoProbeSite")
val RiyoLookKey = SemanticsPropertyKey<RiyoLook>("RiyoLook")
val RiyoGroundKey = SemanticsPropertyKey<Color>("RiyoGround")
val RiyoContentColorKey = SemanticsPropertyKey<Color>("RiyoContentColor")

/*
 * Look 2 (plan R5, C-7): three more test-only keys of the same kind. The domain a destination composes (RiyoDomainKey), the
 * bar palette the Look 1 bar draws (RiyoBarColorsKey), and each bar label's visible text (RiyoBarLabelKey, set inside the
 * label's cleared semantics, so it is never spoken). None carries a word a person typed.
 */
val RiyoDomainKey = SemanticsPropertyKey<RiyoDomain>("RiyoDomain")
val RiyoBarColorsKey = SemanticsPropertyKey<RiyoBarColors>("RiyoBarColors")
val RiyoBarLabelKey = SemanticsPropertyKey<String>("RiyoBarLabel")

/** The probe: [look], [ground], [content], [domain] and [bar] are recorded only when given. */
fun Modifier.riyoLookProbe(site: RiyoProbeSite, look: RiyoLook? = null, ground: Color? = null, content: Color? = null,
                           domain: RiyoDomain? = null, bar: RiyoBarColors? = null): Modifier =
    semantics {
        this[RiyoProbeSiteKey] = site
        if (look != null) this[RiyoLookKey] = look
        if (ground != null) this[RiyoGroundKey] = ground
        if (content != null) this[RiyoContentColorKey] = content
        if (domain != null) this[RiyoDomainKey] = domain
        if (bar != null) this[RiyoBarColorsKey] = bar
    }
