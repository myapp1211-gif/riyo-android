package com.riyo.app.service

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.riyo.app.MainActivity
import com.riyo.app.R
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.engine.Visibility
import kotlinx.coroutines.launch

/**
 * THE TRUST NOTIFICATION (Contract v4, Decisions 1 and 9): the only notification Riyo originates about itself. At most one
 * per material loss of visibility (30 minutes or more), posted live or on recovery; never repeated, never for recovery,
 * no call to action. Tapping it opens Home, which states what Riyo can't see.
 */
object TrustNotice {
    const val CHANNEL = "riyo_trust_v1"
    private const val NOTIFICATION_ID = 7101
    private const val REQUEST = 7102

    fun post(context: Context, p: BlindPeriod) {
        if (!Digest.canPost(context)) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Riyo's visibility", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Only when Riyo loses sight of your notifications for 30 minutes or more. Once per loss."
            setShowBadge(false)
        })
        val time = { t: Long -> com.riyo.app.ui.components.formatTime(t) }
        val (title, text) = if (p.end == null) "Riyo can't see your notifications" to "Notification access was turned off or interrupted. Riyo may miss important activity."
            else "Riyo couldn't see your notifications" to Visibility.noticeText(p, time)
        val open = PendingIntent.getActivity(context, REQUEST, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify(NOTIFICATION_ID, NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile_mode)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)          // content-free: times only
            .build())
    }

    /** The live 30-minute check for a loss still in progress (inexact; no exact-alarm permission). */
    fun scheduleCheck(context: Context, lossStart: Long) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.setWindow(AlarmManager.RTC_WAKEUP, lossStart + Visibility.NOTIFY_AFTER_MS, 5 * 60_000L, alarm(context))
    }

    fun cancelCheck(context: Context) { context.getSystemService(AlarmManager::class.java)?.cancel(alarm(context)) }

    fun cancelPosted(context: Context) { context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID) }

    private fun alarm(context: Context) = PendingIntent.getBroadcast(context, REQUEST + 1, Intent(context, TrustCheckReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}

class TrustCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val c = (context.applicationContext as RiyoApplication).container
        c.appScope.launch { try { c.visibility.checkTrust() } finally { pending.finish() } }
    }
}

/** Whether the user is in Riyo right now (an activity started and not stopped). */
object AppForeground {
    @Volatile var visible: Boolean = false
}
