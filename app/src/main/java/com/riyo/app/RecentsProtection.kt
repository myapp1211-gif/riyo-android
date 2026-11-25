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

    /** What one Riyo window carries: `FLAG_SECURE` (no screenshot, no screen recording, no Recents picture) and/or a hidden Recents picture. */
    data class Protection(val secureFlag: Boolean, val hideThumbnail: Boolean)

    /**
     * Core Amendment D (app lock), added to D-8 without changing it:
     *  - clause (9), D4 a and D-Q5 yes: the screenshot switch (default off) puts `FLAG_SECURE` on every Riyo screen, on every
     *    API level, whether or not the app lock is on, and in debug builds too (Q-D2 yes);
     *  - Q-D3 yes: while the app lock is on, the Recents picture is hidden in every build: on API 33+ with
     *    `setRecentsScreenshotEnabled(false)` (screenshots keep working, as D-8 option C), on API 26-32 with `FLAG_SECURE`, the
     *    only tool there (this also blocks screenshots there while the lock is on, which release builds already do under D-8);
     *  - with the switch off and the lock off, exactly [modeFor] (D-8 option C unchanged). [hardeningD8] false: a window D-8
     *    never covered (the Health Connect page) gets only the lock's rules.
     */
    fun protectionFor(sdk: Int, debuggable: Boolean, screenshotBlock: Boolean, lockOn: Boolean, hardeningD8: Boolean = true): Protection {
        val base = if (hardeningD8) modeFor(sdk, debuggable) else Mode.NONE
        val modern = sdk >= Build.VERSION_CODES.TIRAMISU
        return Protection(
            secureFlag = screenshotBlock || base == Mode.SECURE_FLAG || (lockOn && !modern),
            hideThumbnail = modern && (base == Mode.HIDE_RECENTS_THUMBNAIL || lockOn),
        )
    }

    /** The same for the app's own window, from the lock's current view. Unknown switches (still loading, unreadable) count as the lock on. */
    fun protectionFor(view: com.riyo.app.service.LockView, hardeningD8: Boolean = true, sdk: Int = Build.VERSION.SDK_INT,
                      debuggable: Boolean = com.riyo.app.service.AppLockScreens.debuggable): Protection =
        protectionFor(sdk, debuggable, screenshotBlock = view.prefs?.screenshotBlock == true, lockOn = view.prefs?.lockOn ?: true, hardeningD8 = hardeningD8)

    /** Puts [p] on [activity]'s window (called whenever the switches change). If hiding the picture is refused, protect more. */
    fun update(activity: Activity, p: Protection, sdk: Int = Build.VERSION.SDK_INT, setThumbnailHidden: (Activity, Boolean) -> Unit = ::setThumbnailHiddenApi33): Protection {
        var secure = p.secureFlag
        if (sdk >= Build.VERSION_CODES.TIRAMISU) runCatching { setThumbnailHidden(activity, p.hideThumbnail) }.onFailure { if (p.hideThumbnail) secure = true }
        if (secure) activity.window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        return p.copy(secureFlag = secure)
    }

    private fun setThumbnailHiddenApi33(activity: Activity, hidden: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) activity.setRecentsScreenshotEnabled(!hidden)
    }
}
