package com.riyo.app

import android.app.Activity
import android.content.pm.ApplicationInfo
import android.os.Build
import android.view.WindowManager

/**
 * Hardening D-8, option C (owner, 2026-10-22): Riyo's picture must not sit in the phone's app switcher (Recents), where it
 * would show notification-derived content.
 *
 *  - Android 13+ (API 33): the app switcher thumbnail is hidden with `setRecentsScreenshotEnabled(false)`. Screenshots and
 *    screen recording of Riyo still work.
 *  - Android 8 to 12: the only tool is `FLAG_SECURE`, which also blocks screenshots and screen recording of Riyo.
 *  - DEBUG builds (the app is debuggable): nothing is applied, so developers can still take screenshots.
 *
 * One call from MainActivity; the decision is a pure function so it is tested for every SDK.
 */
object RecentsProtection {
    enum class Mode { NONE, HIDE_RECENTS_THUMBNAIL, SECURE_FLAG }

    fun modeFor(sdk: Int, debuggable: Boolean): Mode = when {
        debuggable -> Mode.NONE
        sdk >= Build.VERSION_CODES.TIRAMISU -> Mode.HIDE_RECENTS_THUMBNAIL
        else -> Mode.SECURE_FLAG
    }

    fun apply(
        activity: Activity,
        sdk: Int = Build.VERSION.SDK_INT,
        debuggable: Boolean = (activity.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0,
        hideThumbnail: (Activity) -> Unit = ::hideThumbnailApi33,
    ): Mode {
        val mode = modeFor(sdk, debuggable)
        when (mode) {
            Mode.NONE -> Unit
            Mode.SECURE_FLAG -> activity.window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
            // If the API is somehow refused, protect more rather than less.
            Mode.HIDE_RECENTS_THUMBNAIL -> runCatching { hideThumbnail(activity) }.onFailure {
                activity.window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
        return mode
    }

    private fun hideThumbnailApi33(activity: Activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) activity.setRecentsScreenshotEnabled(false)
    }
}
