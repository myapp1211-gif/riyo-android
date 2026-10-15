package com.riyo.app.service

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.access.AccessKind
import com.riyo.app.domain.access.AccessPolicy
import com.riyo.app.domain.access.AccessStatus

/**
 * Reads where every [AccessKind] stands right now (Android is the source of truth; Riyo only adds
 * whether it already asked, so "refused" and "blocked" can be told apart). Opening Android's screens
 * lives here too, so only the Riyo access screen ever does it.
 */
object AccessReader {
    /** Asked with Android's dialog on this phone (else it's granted in Android's settings, or at install). */
    fun runtime(kind: AccessKind): Boolean = kind.permission != null && Build.VERSION.SDK_INT >= kind.sinceSdk

    fun granted(context: Context, kind: AccessKind): Boolean = when (kind) {
        AccessKind.NOTIFICATIONS -> NotificationAccess.isGranted(context)
        // Health Connect answers asynchronously; the access list refreshes this before it reads it.
        AccessKind.HEALTH -> com.riyo.app.data.repository.AndroidHealthData.lastGranted.orEmpty().isNotEmpty()
        AccessKind.PHONE_USAGE -> (context.applicationContext as? RiyoApplication)?.container?.behaviour?.hasAccess() == true
        AccessKind.ALERTS -> NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 33 || has(context, kind.permission!!))
        AccessKind.STEPS -> StepTracker.permitted(context)
        AccessKind.BATTERY -> context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true
        else -> has(context, kind.permission!!)
    }

    fun applicable(context: Context, kind: AccessKind): Boolean = when (kind) {
        AccessKind.STEPS -> StepTracker.available(context)
        AccessKind.HEALTH -> com.riyo.app.data.repository.AndroidHealthData(context).availability() != com.riyo.app.data.repository.HealthAvailability.NOT_ON_THIS_PHONE
        else -> true
    }

    fun status(context: Context, kind: AccessKind, asked: Set<String>): AccessStatus {
        val runtime = runtime(kind)
        val activity = context.findActivity()
        val canAskAgain = !runtime || activity == null || AccessPolicy.askedKey(kind) !in asked ||
            ActivityCompat.shouldShowRequestPermissionRationale(activity, kind.permission!!)
        return AccessPolicy.status(granted(context, kind), applicable(context, kind), AccessPolicy.askedKey(kind) in asked, canAskAgain, runtime)
    }

    fun all(context: Context, asked: Set<String>): Map<AccessKind, AccessStatus> = AccessKind.entries.associateWith { status(context, it, asked) }

    /** Android's own screen for a special access (or the app's page when a permission is blocked). */
    fun openSettings(context: Context, kind: AccessKind, blocked: Boolean) {
        if (blocked) return openAppDetails(context)
        val intent = when (kind) {
            AccessKind.NOTIFICATIONS -> return NotificationAccess.openSettings(context)
            AccessKind.HEALTH -> return openHealthConnect(context)
            AccessKind.PHONE_USAGE -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            AccessKind.BATTERY -> Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            AccessKind.ALERTS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            else -> return openAppDetails(context)
        }
        if (runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure) openAppDetails(context)
    }

    /** Health Connect's own screen to manage Riyo's access, or its store page when it needs installing. */
    /** Another app's own notification settings (to make it Silent when you send it straight to Riyo). */
    /** A14 §2.10 / §2.11: the Android page of one notification channel ([pkg]'s [channelId]); falls back to the app page if a phone ignores the id. */
    fun channelSettingsIntent(pkg: String, channelId: String): android.content.Intent =
        android.content.Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, pkg).putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, channelId)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Opens it on the user's tap only (never by itself); the app page if the channel page can't open. */
    fun openChannelSettings(context: Context, pkg: String, channelId: String) {
        if (runCatching { context.startActivity(channelSettingsIntent(pkg, channelId)) }.isFailure) openAppNotificationSettings(context, pkg)
    }

    fun openAppNotificationSettings(context: Context, pkg: String) {
        runCatching {
            context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, pkg).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun openHealthConnect(context: Context) {
        val h = com.riyo.app.data.repository.AndroidHealthData(context)
        val intent = if (h.availability() == com.riyo.app.data.repository.HealthAvailability.NEEDS_INSTALL)
            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.apps.healthdata&url=healthconnect%3A%2F%2Fonboarding"))
        else androidx.health.connect.client.HealthConnectClient.getHealthConnectManageDataIntent(context)
        if (runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure) openAppDetails(context)
    }

    private fun openAppDetails(context: Context) {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun has(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
