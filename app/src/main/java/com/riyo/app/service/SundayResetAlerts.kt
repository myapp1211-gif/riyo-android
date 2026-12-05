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
import com.riyo.app.domain.engine.SundayReset
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.ZoneId

/**
 * Contract v2.3 #51 (a): the Sunday Reset, once a week at the day and time you picked (off by default). One alarm for the next one;
 * nothing runs in between. Its own silent channel, no badge; the lock screen shows only "Riyo". Tapping it opens Home.
 */
object SundayResetAlerts {
    const val CHANNEL = "riyo_sunday_reset"
    private const val REQUEST = 4408
    private const val NOTIFICATION_ID = 6998

    private fun intent(context: Context) = PendingIntent.getBroadcast(context, REQUEST, Intent(context, SundayResetReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(intent(context))
    }

    suspend fun schedule(context: Context, now: Long = System.currentTimeMillis()) {
        val c = (context.applicationContext as RiyoApplication).container
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(intent(context))
        val s = c.settings.current()
        if (!s.sundayReset) return
        val next = SundayReset.nextAt(now, ZoneId.systemDefault(), DayOfWeek.of(s.sundayResetDay), s.sundayResetMinute)
        am.setWindow(AlarmManager.RTC_WAKEUP, next, 10 * 60_000L, intent(context))
    }

    suspend fun fire(context: Context, now: Long = System.currentTimeMillis()) {
        val c = (context.applicationContext as RiyoApplication).container
        if (c.settings.current().sundayReset) post(context)
        schedule(context, now + 60_000L)
    }

    /** The notification itself (also used by the channel tests). Nothing is posted without the notification permission. */
    fun post(context: Context) {
        if (!Digest.canPost(context)) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Sunday Reset", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Once a week, at the time you picked. Silent."
            setShowBadge(false)
        })
        val open = PendingIntent.getActivity(context, REQUEST, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify(NOTIFICATION_ID, NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile_mode)
            .setContentTitle(SundayReset.TITLE)
            .setContentText(SundayReset.TEXT)
            .setSilent(true)
            .setAutoCancel(true)
            .setContentIntent(open)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_tile_mode)
                .setContentTitle(SundayReset.PUBLIC_TITLE).build())
            .build())
        PilotLog.event("sunday_reset", "posted")
    }
}

class SundayResetReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext as RiyoApplication
        app.container.appScope.launch { try { SundayResetAlerts.fire(context) } finally { pending.finish() } }
    }
}
