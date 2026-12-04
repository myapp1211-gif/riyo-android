package com.riyo.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * The Look 2 bar's colours (Look 2 plan R5, N-1; sheet R10 section 4.1). Every value is an existing approved role, so this
 * file holds no colour literal (test Look2BarColoursTest).
 */
@Immutable
data class RiyoBarColors(
    val selected: Color,
    val unselected: Color,
    val homeLabel: Color,
    val underline: Color,
    val disc: Color,
    val house: Color,
    val pressedPill: Color,
    val pressedDisc: Color,
    val pressedHouse: Color,
)

object RiyoBarPalette {
    /**
     * Sheet R10 section 4.1, on the Lio, Rio and Mio tabs, and on Dio, Fio, Tio and Home under the owner's own clause
     * OC-02 (a) ("the same colours as on the Lio, Rio and Mio tabs"; LOOK2_APPROVAL_LINE_PASTED.txt, sha256
     * 8d37eb6d80e8f7761aaf03aefdf5f816d386c4b814db79c02c7ae4988146e463). The ground and hairline are not here: they follow
     * the tab (OC-03 (a)). The ratios are WCAG 2.x on the Look 1 bar ground, then the frozen ground.
     */
    fun look2(dark: Boolean): RiyoBarColors = if (!dark) RiyoBarColors(
        // APPROVED by name on 3 Dec (Look2LightBarApproved; owner dialog 3 Dec 13:44 "Darken just enough"; MP-L2-7): the light
        // selected, unselected, underline and disc. Before: row 27 #9A5238 (5.18 / 5.23), row 28 #7A6C64 (4.54 / 4.58) and aqua #B96F55 (3.45 / 3.48),
        // which failed over the light scene floors (worst Home dusk #F8DCC6: 4.41, 3.86, 2.93).
        selected = Look2LightBarApproved.selected,         // #975138, 5.31 / 5.36; scene floors >= 4.52
        unselected = Look2LightBarApproved.unselected,     // #6E625B, 5.29 / 5.34; scene floors >= 4.51
        homeLabel = Look1LightRiyoColors.textSecondary,      // #6E5547, 6.17 / 6.23 (OC-05 (a))
        underline = Look2LightBarApproved.mark,            // #B76D54, 3.54 / 3.57; scene floors >= 3.01
        disc = Look2LightBarApproved.mark,                 // #B76D54
        house = Look1LightRiyoColors.onPrimary,              // #FFFFFF, 3.94 on the disc
        pressedPill = Look1LightRiyoColors.aquaContainer,    // #F1E2D5
        pressedDisc = Look1LightRiyoColors.terracotta,       // #A9603F, white 4.74
        pressedHouse = Look1LightRiyoColors.onPrimary,       // #FFFFFF
    ) else RiyoBarColors(
        selected = Look1DarkRiyoColors.navSelected,          // #E0A286 (= dark terracotta), 8.44 / 8.12
        unselected = Look1DarkRiyoColors.navUnselected,      // #C3B2A4 (= dark olive), 8.91 / 8.58
        homeLabel = Look1DarkRiyoColors.textPrimary,         // #F3E7DC, 15.06 / 14.49 (OC-05 (a))
        underline = Look1LightRiyoColors.aqua,               // #B96F55 in dark too (OC-06 (a)), 4.77 / 4.59
        disc = Look1LightRiyoColors.aqua,                    // #B96F55
        house = Look1LightRiyoColors.onPrimary,              // white, 3.84
        pressedPill = Look1DarkRiyoColors.surfaceMuted,      // #342B26 (OC-07 (a))
        pressedDisc = Look1DarkRiyoColors.terracotta,        // #E0A286
        pressedHouse = Look1DarkRiyoColors.background,       // #1B1310 while pressed, 8.44 (OC-08 (a))
    )
    // OC-02 (b)'s frozen-set palette is not written: the owner typed OC-02 (a) (plan R5 section 3.7).
}
