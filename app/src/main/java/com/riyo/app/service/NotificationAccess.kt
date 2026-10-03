package com.riyo.app.service

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

object NotificationAccess {

    /** The secure setting Android keeps the allowed listeners in (what [isGranted] reads). */
    const val LISTENERS_SETTING = "enabled_notification_listeners"

    /** True if the user has granted Riyo notification access in system settings. */
    fun isGranted(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    /**
     * Opens the system screen where the user grants access. Apps cannot grant this to
     * themselves; the user must flip the switch. Tries the per-app detail page first
     * (Android 11+, not supported by every OEM), then the general list.
     */
    fun openSettings(context: Context) {
        val detail = if (Build.VERSION.SDK_INT >= 30) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                ComponentName(context, RiyoNotificationListener::class.java).flattenToString(),
            )
        } else null
        val general = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        for (intent in listOfNotNull(detail, general)) {
            val ok = runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
            if (ok) return
        }
    }

    /**
     * Android 13+ blocks notification access for apps installed outside an app store
     * ("Restricted setting"). The user must allow it from App info > ⋮ > Allow restricted settings.
     */
    fun openAppInfo(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }
}
