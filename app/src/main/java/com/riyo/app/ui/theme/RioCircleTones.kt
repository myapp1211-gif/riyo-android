package com.riyo.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * The RIO Circle card's own colours (circles phase 0 R4, F-20, under Master's recorded Q12 answer (b) for the build: R5's exact
 * values for the card only). Each value is the R5 picture kit's token (rio_circle_picture_r5_1127, RIO_CIRCLE_PICTURE_R5.html,
 * the `.phone` light tokens at :12 and the `.phone.dark` tokens at :15; sha256 486c2018...), as the owner approved the R5 picture
 * by name (L2498 item 3: "as the picture circles are built with") and as the owner's typed direction asks ("exactly like in the
 * preview, each and each bit"). Every text and control pair passes the contrast rules as computed (plan section 8a), so the
 * closest-passing rule replaced none. Dark draws no shadow (R5 `--shadow:none`), so there are no dark shadow entries.
 *
 * Read only by ui/people/RioCirclePicture.kt (RioCirclesScanTest T-X12 pins this shape, its 29 entries and its one reader). Every
 * other circles screen, and the page around the card, takes the app's colours (RiyoTheme.colors). The entry names are engineering
 * names, not words; nothing shows them. Q12 is an owner question still open in the batch: under (a) this file goes, under (c) it
 * keeps only the arc and avatar entries.
 */
internal object RioCircleTones {
    // The card's fill, every circle mark's fill, the emblem's ground disc and the "RIO Circle" label's pill (`card`).
    val cardLight: Color = Color(0xFFFBF7F1)
    val cardDark: Color = Color(0xFF2A221E)
    // The card's top tone: the fill runs from it at the top to `card` at 70 % of the card's height (`heroTop`).
    val heroTopLight: Color = Color(0xFFF3E8DA)
    val heroTopDark: Color = Color(0xFF2F2621)
    // The card's 1 dp hairline edge (`edge` = `divider`).
    val edgeLight: Color = Color(0xFFE8DCCD)
    val edgeDark: Color = Color(0xFF3E332D)
    // The circle mark's 1.5 dp edge and the free place's 2 dp dotted edge (`outlineStrong`).
    val outlineStrongLight: Color = Color(0xFF8C7B6F)
    val outlineStrongDark: Color = Color(0xFF8F7E72)
    // The free place's fill (`canvas`).
    val canvasLight: Color = Color(0xFFF6F0E8)
    val canvasDark: Color = Color(0xFF1C1714)
    // The 19 dp person marks' ground (`avatar`).
    val avatarLight: Color = Color(0xFFEBD5C6)
    val avatarDark: Color = Color(0xFF4A3A31)
    // Initials, circle names, "RIO Circle", the move bar's words and icon, Cancel's words, "Make a circle"'s words and plus (`t1`).
    val t1Light: Color = Color(0xFF493F3A)
    val t1Dark: Color = Color(0xFFF6F0E8)
    // The captions and the "Free place" label (`t2`).
    val t2Light: Color = Color(0xFF625650)
    val t2Dark: Color = Color(0xFFCBB9A8)
    // The "+", the moving ring, "Show as a list", the focus ring, the emblem's disc and Done's fill (`brand`).
    val brandLight: Color = Color(0xFF9E5A42)
    val brandDark: Color = Color(0xFFD98C6E)
    // The emblem's ring and centre dot, and Done's words (`onBrand`).
    val onBrandLight: Color = Color(0xFFFFFFFF)
    val onBrandDark: Color = Color(0xFF1C1714)
    // The move bar's ground (`tintAccent`).
    val tintAccentLight: Color = Color(0xFFFAF0EA)
    val tintAccentDark: Color = Color(0xFF42291F)
    // Cancel's ground in move mode and "Make a circle"'s ground in RIO-01-NC (`muted`, `.btn.sec2`).
    val mutedLight: Color = Color(0xFFE5D3BF)
    val mutedDark: Color = Color(0xFF3B302A)
    // The three arcs (`arc`; decorative, the owner's Q-12).
    val arcLight: Color = Color(0xFFD2AB86)
    val arcDark: Color = Color(0xFF7E5D47)
    // R5's card shadow (`--shadow`), light only: `0 1px 3px` at 7 % and `0 4px 14px` at 6 %, in #3B2F1E.
    val cardShadowNearLight: Color = Color(0xFF3B2F1E).copy(alpha = 0.07f)
    val cardShadowFarLight: Color = Color(0xFF3B2F1E).copy(alpha = 0.06f)
    // The shadow under each circle mark (`.cm .cd`), light only: `0 1px 2px` at 10 %.
    val markShadowLight: Color = Color(0xFF3B2F1E).copy(alpha = 0.10f)
}
