package com.riyo.app.ui.screens

import android.os.Build
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.shortcuts.Shortcuts
import com.riyo.app.domain.shortcuts.TileKnown
import com.riyo.app.domain.shortcuts.TileRequestOutcome
import com.riyo.app.domain.shortcuts.TileStatus
import com.riyo.app.domain.shortcuts.TileView
import com.riyo.app.domain.shortcuts.WidgetStatus
import com.riyo.app.domain.shortcuts.WidgetView
import com.riyo.app.service.HomeShortcuts
import com.riyo.app.ui.components.RiyoCard

/**
 * Settings → Shortcuts: the Home screen widget and the Quick Settings tile. Android's confirmation prompts open only
 * from the buttons below; status is what the launcher holds (widget) or what Android last reported (tile).
 */
@Composable
fun ShortcutsSection(tileKnown: TileKnown, onTileOutcome: (TileRequestOutcome) -> Unit) {
    val context = LocalContext.current
    var placed by remember { mutableIntStateOf(HomeShortcuts.widgetCount(context)) }
    var pinSupported by remember { mutableStateOf(HomeShortcuts.canPinWidget(context)) }
    var pinRequested by remember { mutableStateOf(false) }
    var lastTileOutcome by remember { mutableStateOf<TileRequestOutcome?>(null) }
    // The launcher's own prompt sends the user away and back: re-read what is really placed on every return.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        placed = HomeShortcuts.widgetCount(context)
        pinSupported = HomeShortcuts.canPinWidget(context)
        onPauseOrDispose { }
    }
    ShortcutsCard(
        widget = Shortcuts.widgetView(placed, pinSupported, pinRequested),
        tile = Shortcuts.tileView(Build.VERSION.SDK_INT, tileKnown, lastTileOutcome),
        onAddWidget = { pinRequested = HomeShortcuts.requestPinWidget(context) },
        onAddTile = {
            if (HomeShortcuts.canAskForTile()) {
                HomeShortcuts.requestTile(context) { outcome ->
                    lastTileOutcome = outcome
                    onTileOutcome(outcome)
                }
            }
        },
    )
}

@Composable
fun ShortcutsCard(widget: WidgetView, tile: TileView, onAddWidget: () -> Unit, onAddTile: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val bare = PaddingValues(0.dp)
    RiyoCard {
        Text("Home screen widget", style = MaterialTheme.typography.titleSmall)
        Text(
            when (widget.status) {
                WidgetStatus.PLACED -> "On your Home screen. It shows counts only, never message text."
                WidgetStatus.REQUESTED -> "Your phone should now ask where to place it. If you cancelled or nothing appeared, tap Try again " +
                    "or add it yourself."
                WidgetStatus.UNSUPPORTED -> "Your Home screen app doesn’t let Riyo add the widget for you, but you can add it yourself."
                WidgetStatus.NOT_PLACED -> "What needs you, at a glance. Counts only, never message text."
            },
            style = MaterialTheme.typography.bodyMedium, color = muted,
        )
        if (widget.ask) {
            OutlinedButton(onClick = onAddWidget) {
                Text(if (widget.status == WidgetStatus.REQUESTED) "Try again" else "Add to Home screen")
            }
        }
        if (widget.manual) {
            Text(
                "Touch and hold an empty spot on your Home screen, tap Widgets, then find Riyo. " +
                    "If your Home screen layout is locked, unlock it first in your Home screen settings.",
                style = MaterialTheme.typography.bodySmall, color = muted,
            )
        }

        Spacer(Modifier.height(16.dp))
        Text("Quick Settings tile", style = MaterialTheme.typography.titleSmall)
        Text(
            "Tapping the tile moves Riyo to the next attention mode: Normal, Work, Focus, Sleep, Weekend. " +
                "It changes how Riyo treats notifications, never your phone's sound or Do Not Disturb.",
            style = MaterialTheme.typography.bodyMedium, color = muted,
        )
        Text(
            when (tile.status) {
                TileStatus.CONFIRMED -> "Android last reported the tile as added. Riyo can’t see Quick Settings itself, " +
                    "so it goes by what Android tells it."
                TileStatus.REMOVED -> "Android last reported the tile as removed."
                TileStatus.DECLINED -> "Android hasn’t confirmed that the tile was added. You can add it yourself using the steps below."
                TileStatus.ERROR -> "Android couldn't show its prompt just now. You can add it yourself."
                TileStatus.UNKNOWN -> "Riyo can’t see Quick Settings, so it doesn’t know whether the tile is there."
            },
            style = MaterialTheme.typography.bodySmall, color = muted,
        )
        if (tile.askPrimary) {
            OutlinedButton(onClick = onAddTile) { Text("Add to Quick Settings") }
        }
        if (tile.manual) {
            Text(
                "Open Quick Settings (swipe down from the top, on most phones twice), tap Edit (often a pencil), and drag " +
                    "Riyo’s ‘Attention mode’ tile into the panel. Once added it shows ‘Riyo: Normal’ or your current mode. " +
                    "Tap it from the panel, not while editing.",
                style = MaterialTheme.typography.bodySmall, color = muted,
            )
        }
        if (tile.askAgain) {
            TextButton(onClick = onAddTile, contentPadding = bare) { Text("Ask again") }
        }
    }
}
