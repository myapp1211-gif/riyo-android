package com.riyo.app.service

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * A19-8(c): the one-tap guide to Android's own Do Not Disturb pages. Riyo only OPENS a Settings page on the user's tap; it never
 * changes Do Not Disturb, never requests policy access and never reads the user's choice. Which page exists differs by phone maker,
 * so a short ladder of two Settings actions is tried in order; the last is the general sound page.
 */
object DndGuide {
    /**
     * Do Not Disturb's People page, then Sound settings (always present). Never the "Do Not Disturb access" page: that is where apps are
     * granted permission to control Do Not Disturb, Riyo declares none, and the guide must never land on a permission screen.
     */
    val ACTIONS: List<String> = listOf(
        "android.settings.ZEN_MODE_PRIORITY_SETTINGS",
        Settings.ACTION_SOUND_SETTINGS,
    )

    /** The first action in [ACTIONS] some activity resolves, or null. */
    fun resolve(pm: PackageManager): Intent? = ACTIONS.map { Intent(it) }.firstOrNull { pm.resolveActivity(it, 0) != null }

    /**
     * Opens the first page that starts; false when none did (the caller shows the written steps). Starting is tried directly rather
     * than resolved first: package visibility on Android 11+ can hide a Settings page from a resolve that would still start.
     */
    fun open(context: Context): Boolean {
        for (action in ACTIONS) {
            val ok = runCatching { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
            if (ok) return true
        }
        return false
    }
}
