package com.riyo.app.service

import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import com.riyo.app.R
import com.riyo.app.domain.shortcuts.Shortcuts
import com.riyo.app.domain.shortcuts.TileRequestOutcome

/**
 * Android's own confirmation flows for adding Riyo's widget and tile. Every call here is made only from a user's tap
 * in Settings; nothing prompts on Riyo's initiative. No permission is needed and no PendingIntent is created (the
 * widget request passes none: placement is read back from the launcher, not from a callback).
 */
object HomeShortcuts {
    private fun widget(context: Context) = ComponentName(context, RiyoWidget::class.java)

    /** How many Riyo widgets the launcher holds for this user: the only evidence of placement. */
    fun widgetCount(context: Context): Int =
        runCatching { AppWidgetManager.getInstance(context).getAppWidgetIds(widget(context)).size }.getOrDefault(0)

    /** Whether the current launcher accepts pin requests (API 26+, which is Riyo's minimum). */
    fun canPinWidget(context: Context): Boolean =
        runCatching { AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported }.getOrDefault(false)

    /**
     * Asks the launcher to show its "add widget" confirmation. True means only that the request was accepted for
     * display; the user may still cancel, and Android does not report a failure, so placement is re-read afterwards.
     */
    fun requestPinWidget(context: Context): Boolean =
        runCatching { AppWidgetManager.getInstance(context).requestPinAppWidget(widget(context), null, null) }.getOrDefault(false)

    /** This device can show Android's add-tile prompt (the rule itself lives in [Shortcuts.tileRequestSupported]). */
    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.TIRAMISU)
    fun canAskForTile(): Boolean = Shortcuts.tileRequestSupported(Build.VERSION.SDK_INT)

    /**
     * Shows Android's "add tile" prompt for [ModeTileService] (Android 13+). Android may stop showing it for a tile the
     * user has refused several times; that arrives here as NOT_ADDED and is handled like any refusal.
     */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun requestTile(context: Context, onOutcome: (TileRequestOutcome) -> Unit) {
        val bar = context.getSystemService(StatusBarManager::class.java)
        if (bar == null) {
            onOutcome(TileRequestOutcome.ERROR)
            return
        }
        runCatching {
            bar.requestAddTileService(
                ComponentName(context, ModeTileService::class.java),
                context.getString(R.string.tile_label),
                Icon.createWithResource(context, R.drawable.ic_tile_mode),
                context.mainExecutor,
            ) { code -> onOutcome(TileRequestOutcome.of(code)) }
        }.onFailure { onOutcome(TileRequestOutcome.ERROR) }
    }
}
