package com.riyo.app.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.model.AttentionMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Quick Settings tile: shows the current attention mode; a tap moves to the next one
 * (Normal → Work → Focus → Sleep → Weekend → Normal). The same switch as the Home chip: it changes how
 * Riyo treats attention, never the phone's sound or Do Not Disturb.
 */
class ModeTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val container get() = (application as RiyoApplication).container

    override fun onStartListening() {
        super.onStartListening()
        scope.launch { render(container.settings.current().mode.mode) }
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            val current = container.settings.current().mode.mode
            val next = AttentionMode.entries[(current.ordinal + 1) % AttentionMode.entries.size]
            if (container.settings.setMode(next)) container.repository.countModeChange()
            render(next)
        }
    }

    private suspend fun render(mode: AttentionMode) = withContext(Dispatchers.Main) {
        val tile = qsTile ?: return@withContext
        tile.label = "Riyo: ${mode.label}"
        if (android.os.Build.VERSION.SDK_INT >= 29) tile.subtitle = mode.label          // subtitles exist from Android 10
        tile.contentDescription = "Attention mode: ${mode.label}. Tap for the next mode."
        tile.state = if (mode == AttentionMode.NORMAL) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
