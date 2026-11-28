package com.riyo.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/*
 * Look 2 (the owner's Look 2 approval line, LOOK2_APPROVAL_LINE_PASTED.txt, sha256
 * 8d37eb6d80e8f7761aaf03aefdf5f816d386c4b814db79c02c7ae4988146e463, which approves PREVIEW_FIDELITY_LOOK2_R10_2026-11-28.md
 * sections 4.3 and D-26; built from the Look 2 plan R5, N-2): the per-domain look. Each Look 1 route has a domain (chosen
 * by ui/RiyoBarRoutes.kt's domainFor at composition time, never stored); a frozen route is TODAY, and TODAY has no
 * metrics and no domain colours, so every shared component keeps today's reads there by construction (sheet 4.5).
 */
enum class RiyoDomain { TODAY, LIO, RIO, MIO, SHARED }

/** D-26: a domain's second text and chevron colours. Each field is an existing Look 1 role, per theme; no colour literal. */
@Immutable
data class RiyoDomainColors(val secondText: Color, val chevron: Color)

/** D-26 (sheet 4.1 "in code"). TODAY returns null: frozen routes keep today's reads. */
fun riyoDomainColors(d: RiyoDomain, dark: Boolean): RiyoDomainColors? {
    val l = if (dark) Look1DarkRiyoColors else Look1LightRiyoColors
    return when (d) {
        RiyoDomain.TODAY -> null
        RiyoDomain.LIO -> RiyoDomainColors(secondText = l.textSecondary, chevron = l.textSecondary)
        RiyoDomain.RIO -> RiyoDomainColors(secondText = if (dark) l.textSecondary else l.textMuted, chevron = l.olive)
        RiyoDomain.MIO -> RiyoDomainColors(secondText = if (dark) l.olive else l.textMuted, chevron = l.olive)
        // Light never olive: as text it is under 4.5:1 on the second page tone, the muted ground and the well (R4-M2).
        RiyoDomain.SHARED -> RiyoDomainColors(secondText = if (dark) l.olive else l.textMuted, chevron = l.olive)
    }
}

/** One layer of a card shadow: a CSS box-shadow `0 y blur rgba(tint, alpha)`. */
@Immutable
data class RiyoShadowLayer(val y: Dp, val blur: Dp, val alpha: Float)

/**
 * OC-31 (a) and D-14: the card shadow. Light layers are per domain; every dark shadow is one layer `0 2 10` black at .35.
 * The tints are approved roles: Lio light `brown`; Rio, Mio and dark the scrim's colour (`#493F3A` light, black dark),
 * read from Look1MaterialRoles.scrim with its alpha set to 1, so no new value is written.
 */
@Immutable
data class RiyoShadow(val light: List<RiyoShadowLayer>, val lioTint: Boolean) {
    fun layers(dark: Boolean): List<RiyoShadowLayer> = if (dark) DARK else light
    fun tint(dark: Boolean): Color = when {
        dark -> Look1MaterialRoles.scrim.dark.copy(alpha = 1f)
        lioTint -> Look1LightRiyoColors.brown
        else -> Look1MaterialRoles.scrim.light.copy(alpha = 1f)
    }
    companion object {
        val DARK = listOf(RiyoShadowLayer(2.dp, 10.dp, 0.35f))
    }
}

/**
 * Sheet R10 section 4.3, one instance per domain (OC-28 (a)), at 1 px = 1 dp (OC-29 (a)). Text styles are Manrope with the
 * sheet's size, weight, line height and tracking; where the sheet gives no line height the style leaves it unspecified,
 * so the theme's own applies.
 */
@Immutable
data class RiyoMetrics(
    val gutter: Dp,
    val blockGap: Dp,
    /** Tab-root title (E-10); null on the shared pages, which have no tab root. */
    val tabTitle: TextStyle?,
    val topBarTitle: TextStyle,
    val topBarCentred: Boolean,
    val topBarMinHeight: Dp,
    /** The top bar's icon and the box it sits in (Mio: 24 with a 10 dp pad, so a 44 box). */
    val topBarIcon: Dp,
    val topBarIconBox: Dp,
    val topBarSubtitle: TextStyle,
    val sectionTitle: TextStyle,
    /** The shared pages' section title padding (the preview's LiveScreens.kt:505-507, start 16 and top 6; F-g). */
    val sectionTitleStart: Dp,
    val sectionTitleTop: Dp,
    val sectionTitleBottom: Dp,
    val sectionLink: TextStyle?,
    val rowTitle: TextStyle,
    val rowLine: TextStyle,
    val body: TextStyle,
    val caption: TextStyle,
    val mainButtonHeight: Dp,
    val mainButtonLabel: TextStyle,
    val outlinedEdge: Dp,
    val outlinedLabel: TextStyle,
    /** Mio and the shared pages draw the outlined label in ink (main text); Lio and Rio in the accent. */
    val outlinedInk: Boolean,
    val chipMinHeight: Dp,
    val chipLabel: TextStyle,
    val chipPadVertical: Dp,
    val chipPadHorizontal: Dp,
    val chipEdge: Boolean,
    val fieldMinHeight: Dp,
    val fieldCorner: Dp,
    val fieldValue: TextStyle,
    val fieldLabel: TextStyle,
    val cardCorner: Dp,
    val cardPadVertical: Dp,
    val cardPadHorizontal: Dp,
    /** Null on the shared pages: their cards have no shadow (sheet 4.3 "16, edge, 12 × 14"). */
    val cardShadow: RiyoShadow?,
    val rowMinHeight: Dp,
    val rowPadVertical: Dp,
    val rowPadHorizontal: Dp,
    val well: Dp,
    val wellIcon: Dp,
    val wellCircle: Boolean,
    val switchWidth: Dp,
    val switchHeight: Dp,
    val minTouch: Dp = 48.dp,
)

private fun t(size: TextUnit, weight: Int, line: TextUnit = TextUnit.Unspecified, tracking: TextUnit = 0.sp) =
    TextStyle(fontFamily = Manrope, fontSize = size, fontWeight = FontWeight(weight), lineHeight = line, letterSpacing = tracking)

/** The four domain instances, sheet R10 section 4.3 row by row. */
object RiyoDomainMetrics {
    val LIO = RiyoMetrics(
        gutter = 16.dp, blockGap = 14.dp,
        tabTitle = t(26.sp, 800, 30.sp, (-0.3).sp),
        topBarTitle = t(18.sp, 800, tracking = (-0.1).sp), topBarCentred = false, topBarMinHeight = 56.dp,
        topBarIcon = 22.dp, topBarIconBox = 44.dp,
        topBarSubtitle = t(12.sp, 600),
        sectionTitle = t(18.sp, 800, tracking = (-0.1).sp), sectionTitleStart = 0.dp, sectionTitleTop = 24.dp, sectionTitleBottom = 8.dp,
        sectionLink = t(13.sp, 700),
        rowTitle = t(15.sp, 700), rowLine = t(12.5.sp, 500, 1.4.em),
        body = t(13.5.sp, 600), caption = t(12.5.sp, 600),
        mainButtonHeight = 48.dp, mainButtonLabel = t(16.sp, 800),
        outlinedEdge = 1.5.dp, outlinedLabel = t(16.sp, 800), outlinedInk = false,
        chipMinHeight = 34.dp, chipLabel = t(12.5.sp, 700), chipPadVertical = 7.dp, chipPadHorizontal = 12.dp, chipEdge = true,
        fieldMinHeight = 44.dp, fieldCorner = 12.dp, fieldValue = t(14.sp, 600), fieldLabel = t(13.sp, 800),
        cardCorner = 16.dp, cardPadVertical = 12.dp, cardPadHorizontal = 14.dp,
        cardShadow = RiyoShadow(listOf(RiyoShadowLayer(1.dp, 2.dp, 0.06f), RiyoShadowLayer(4.dp, 14.dp, 0.08f)), lioTint = true),
        rowMinHeight = 56.dp, rowPadVertical = 12.dp, rowPadHorizontal = 14.dp,
        well = 38.dp, wellIcon = 22.dp, wellCircle = false,
        switchWidth = 42.dp, switchHeight = 25.dp,
    )
    val RIO = RiyoMetrics(
        gutter = 16.dp, blockGap = 16.dp,
        tabTitle = t(24.sp, 800, 28.sp, (-0.4).sp),
        topBarTitle = t(19.sp, 800, 23.sp, (-0.2).sp), topBarCentred = true, topBarMinHeight = 52.dp,
        topBarIcon = 22.dp, topBarIconBox = 44.dp,
        topBarSubtitle = t(12.5.sp, 600),
        sectionTitle = t(15.sp, 800), sectionTitleStart = 0.dp, sectionTitleTop = 24.dp, sectionTitleBottom = 8.dp,
        sectionLink = t(13.sp, 700),
        rowTitle = t(15.sp, 700), rowLine = t(12.5.sp, 400, 1.4.em),
        body = t(13.5.sp, 500, 1.5.em), caption = t(11.5.sp, 500),
        mainButtonHeight = 48.dp, mainButtonLabel = t(15.5.sp, 800),
        outlinedEdge = 1.5.dp, outlinedLabel = t(15.5.sp, 800), outlinedInk = false,
        chipMinHeight = 36.dp, chipLabel = t(13.sp, 700), chipPadVertical = 0.dp, chipPadHorizontal = 14.dp, chipEdge = false,
        fieldMinHeight = 46.dp, fieldCorner = 12.dp, fieldValue = t(14.sp, 600), fieldLabel = t(13.sp, 800),
        cardCorner = 16.dp, cardPadVertical = 10.dp, cardPadHorizontal = 14.dp,
        cardShadow = RiyoShadow(listOf(RiyoShadowLayer(1.dp, 2.dp, 0.06f), RiyoShadowLayer(3.dp, 10.dp, 0.06f)), lioTint = false),
        rowMinHeight = 56.dp, rowPadVertical = 10.dp, rowPadHorizontal = 14.dp,
        well = 38.dp, wellIcon = 20.dp, wellCircle = true,
        switchWidth = 40.dp, switchHeight = 23.dp,
    )
    val MIO = RiyoMetrics(
        gutter = 16.dp, blockGap = 14.dp,
        tabTitle = t(26.sp, 800, 31.sp),
        topBarTitle = t(20.sp, 800), topBarCentred = true, topBarMinHeight = 48.dp,
        topBarIcon = 24.dp, topBarIconBox = 44.dp,
        topBarSubtitle = t(12.5.sp, 600),
        sectionTitle = t(17.sp, 800, tracking = (-0.01).em), sectionTitleStart = 0.dp, sectionTitleTop = 24.dp, sectionTitleBottom = 8.dp,
        sectionLink = t(12.5.sp, 700),
        rowTitle = t(15.sp, 700), rowLine = t(12.5.sp, 500, 1.4.em),
        body = t(13.sp, 500, 1.45.em), caption = t(12.5.sp, 500),
        mainButtonHeight = 50.dp, mainButtonLabel = t(16.sp, 800),
        outlinedEdge = 1.5.dp, outlinedLabel = t(16.sp, 800), outlinedInk = true,
        chipMinHeight = 40.dp, chipLabel = t(13.sp, 700), chipPadVertical = 0.dp, chipPadHorizontal = 16.dp, chipEdge = false,
        fieldMinHeight = 56.dp, fieldCorner = 12.dp, fieldValue = t(16.sp, 800), fieldLabel = t(12.5.sp, 600),
        cardCorner = 16.dp, cardPadVertical = 14.dp, cardPadHorizontal = 16.dp,
        cardShadow = RiyoShadow(listOf(RiyoShadowLayer(1.dp, 2.dp, 0.05f), RiyoShadowLayer(4.dp, 14.dp, 0.06f)), lioTint = false),
        rowMinHeight = 56.dp, rowPadVertical = 12.dp, rowPadHorizontal = 0.dp,
        well = 40.dp, wellIcon = 20.dp, wellCircle = true,
        switchWidth = 44.dp, switchHeight = 26.dp,
    )
    val SHARED = RiyoMetrics(
        gutter = 16.dp, blockGap = 12.dp,
        tabTitle = null,
        topBarTitle = t(19.sp, 800), topBarCentred = true, topBarMinHeight = 56.dp,
        topBarIcon = 22.dp, topBarIconBox = 48.dp,
        topBarSubtitle = t(12.5.sp, 500, 17.sp),
        // 16 / 800, padding start 16, top 6: the preview's SectionTitle (LiveScreens.kt:505-507 at 897ea51; Master's rule,
        // CHOICE_LOG section-title rows; F-g). The padding is a named departure from R10 P-03's 16 · 4 · 8 (N3-L5).
        sectionTitle = t(16.sp, 800, 20.sp), sectionTitleStart = 16.dp, sectionTitleTop = 6.dp, sectionTitleBottom = 0.dp,
        sectionLink = null,
        rowTitle = t(14.5.sp, 700, 20.sp), rowLine = t(12.5.sp, 500, 17.sp),
        body = t(14.sp, 500, 20.sp), caption = t(12.5.sp, 500),
        mainButtonHeight = 48.dp, mainButtonLabel = t(14.5.sp, 800),
        outlinedEdge = 1.dp, outlinedLabel = t(14.5.sp, 800), outlinedInk = true,
        // The preview's Chip: min 40, padding 16 horizontal and 10 vertical (LiveScreens.kt:219-223).
        chipMinHeight = 40.dp, chipLabel = t(12.5.sp, 700, 17.sp), chipPadVertical = 10.dp, chipPadHorizontal = 16.dp, chipEdge = false,
        fieldMinHeight = 48.dp, fieldCorner = 12.dp, fieldValue = t(15.sp, 600), fieldLabel = t(13.sp, 700),
        cardCorner = 16.dp, cardPadVertical = 12.dp, cardPadHorizontal = 14.dp,
        cardShadow = null,
        rowMinHeight = 56.dp, rowPadVertical = 8.dp, rowPadHorizontal = 14.dp,
        well = 40.dp, wellIcon = 20.dp, wellCircle = true,
        switchWidth = 44.dp, switchHeight = 26.dp,
    )
}

/** TODAY has no instance: frozen routes keep today's values by construction. */
val RiyoMetricsFor: (RiyoDomain) -> RiyoMetrics? = { d ->
    when (d) {
        RiyoDomain.TODAY -> null
        RiyoDomain.LIO -> RiyoDomainMetrics.LIO
        RiyoDomain.RIO -> RiyoDomainMetrics.RIO
        RiyoDomain.MIO -> RiyoDomainMetrics.MIO
        RiyoDomain.SHARED -> RiyoDomainMetrics.SHARED
    }
}

/** The domain in force; TODAY unless a Look 1 route's destination provides another (ui/RiyoLookRoutes.kt). */
val LocalRiyoDomain = staticCompositionLocalOf { RiyoDomain.TODAY }

@Composable
fun RiyoDomainScope(d: RiyoDomain, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalRiyoDomain provides d) { content() }

/** The current domain's metrics, or null on TODAY. */
object RiyoDomainLook {
    val metrics: RiyoMetrics?
        @Composable @ReadOnlyComposable get() = RiyoMetricsFor(LocalRiyoDomain.current)
    val colors: RiyoDomainColors?
        @Composable @ReadOnlyComposable get() = riyoDomainColors(LocalRiyoDomain.current, RiyoTheme.colors.isDark)
    /** C-27 (E-01): the page's side margin; today's RiyoSpacing.gutter (20) on TODAY. */
    val gutter: Dp
        @Composable @ReadOnlyComposable get() = metrics?.gutter ?: RiyoSpacing.gutter
    /** C-27 (E-02): the gap between blocks; [today] on TODAY. */
    @Composable @ReadOnlyComposable
    fun blockGap(today: Dp): Dp = metrics?.blockGap ?: today
}
