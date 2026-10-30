package com.riyo.app.ui.dio.centre

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.ui.Routes
import com.riyo.app.ui.design.GlanceCard
import com.riyo.app.ui.design.GlanceColors
import com.riyo.app.ui.dio.freeze.DioFreezeTheme

/*
 * DIO V2: the honest states of the Dio Centre (the Centre had none before this build: a user who revoked access saw a calm,
 * stale list). The words are the existing `Visibility.headline` ones (A18, unchanged) and the existing fix actions; the card
 * is the shared GlanceKit card. While Riyo is blind the page never says "nothing is waiting".
 */

/** True when Riyo cannot read notifications right now (access off, paused, reconnect): the states that need a card. */
internal fun VisibilityState.blindNow(): Boolean = Visibility.headline(this) != null

/** The Dio colours for the shared kit's state card (the coverage tint, as the Dio tab's own state card uses). */
@Composable
internal fun dioStateColors(): GlanceColors {
    val c = DioFreezeTheme.colors
    return GlanceColors(ink = c.ink, soft = c.inkSoft, surface = c.coverageContainer, outline = c.hairline, accent = c.coverageInk)
}

/** The state card: title and sentence from [Visibility.headline], one fix button where Riyo has a screen for it. */
@Composable
internal fun CentreStateCard(state: VisibilityState, fix: (String) -> Unit, modifier: Modifier = Modifier) {
    val (title, body) = Visibility.headline(state) ?: return
    val action: Pair<String, String>? = when (state) {
        VisibilityState.NO_ACCESS -> "Turn on notification access" to Routes.ACCESS
        VisibilityState.PAUSED -> "Open privacy settings" to Routes.PRIVACY
        else -> null
    }
    GlanceCard(title, body, modifier, dioStateColors(), action = action?.let { (label, route) -> label to { fix(route) } }, announce = true)
}

/**
 * The empty list. DC-02 ("Nothing is waiting in the Centre.") is a calm claim, so it is said only while Riyo is observing;
 * when Riyo is blind or just starting there is no calm sentence (the state card above says what is true).
 */
@Composable
internal fun CentreEmpty(state: VisibilityState) {
    if (state == VisibilityState.OBSERVING) CentreNote(CentreText.NOTHING_WAITING)
}
