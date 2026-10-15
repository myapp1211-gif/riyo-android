package com.riyo.app.ui.dio

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.riyo.app.domain.engine.AreaNode
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.ui.design.MomentGlyphs
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.screens.glyph
import com.riyo.app.ui.screens.tint

/*
 * DIO PROTOTYPE ICONS. Only Riyo's own hand-authored glyph family (ui/design/RiyoIcons.kt); no new icon set, no new
 * dependency. Areas keep the icons and accents they already have everywhere else in Riyo, so an area looks the same in
 * Dio, Home and the area page.
 */
object DioIcons {
    val Explore: RiyoGlyph get() = MomentGlyphs.Explore
    val Situations: RiyoGlyph get() = RiyoGlyphs.Insight
    val Threads: RiyoGlyph get() = RiyoGlyphs.Thread
    val Changes: RiyoGlyph get() = RiyoGlyphs.Trend
    val Archive: RiyoGlyph get() = RiyoGlyphs.History
    val HeldQuietly: RiyoGlyph get() = RiyoGlyphs.Quiet
    val Ledger: RiyoGlyph get() = RiyoGlyphs.Calendar
    val History: RiyoGlyph get() = RiyoGlyphs.History
    val WorthIt: RiyoGlyph get() = RiyoGlyphs.Pattern
    val Coverage: RiyoGlyph get() = RiyoGlyphs.Offline
    val Paused: RiyoGlyph get() = RiyoGlyphs.Pause
    val Prototype: RiyoGlyph get() = RiyoGlyphs.Experiment

    /** A real-world event's sign (live updates, situations). */
    fun event(kind: EventKind): RiyoGlyph = when (kind) {
        EventKind.RIDE -> RiyoGlyphs.Ride
        EventKind.FOOD, EventKind.DELIVERY, EventKind.RETURN -> RiyoGlyphs.Delivery
        EventKind.TRAVEL, EventKind.STAY -> RiyoGlyphs.Travel
        EventKind.PAYMENT, EventKind.TRANSACTION -> RiyoGlyphs.Money
        else -> RiyoGlyphs.Calendar
    }
}

/** An area's own glyph and accent (default areas and the user's own areas). */
fun AreaNode.dioGlyph(): RiyoGlyph = lens.glyph()

@Composable
fun AreaNode.dioTint(): Color = lens.tint()
