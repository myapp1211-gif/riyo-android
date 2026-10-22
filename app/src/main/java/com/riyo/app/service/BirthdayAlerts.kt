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
import com.riyo.app.domain.profile.BirthdayReminders
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * Contract v1.9: your own birthday, the night before (21:00) and on the day (09:00). One alarm for the next reminder;
 * nothing runs in between. Same channel as the moments you remembered. The lock screen never shows your name, and
 * nothing ever mentions an age.
 */
object BirthdayAlerts {
    private const val REQUEST = 4407
    private const val NOTIFICATION_ID = 6999

    private fun intent(context: Context) = PendingIntent.getBroadcast(context, REQUEST, Intent(context, BirthdayAlertReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(intent(context))
    }

    suspend fun schedule(context: Context, now: Long = System.currentTimeMillis()) {
        val c = (context.applicationContext as RiyoApplication).container
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(intent(context))
        val s = c.settings.current()
        if (!s.birthdayReminders) return
        val birth = c.profile.current()?.birth ?: return   // no date of birth (it is optional) = no reminder
        val next = BirthdayReminders.next(birth, now, ZoneId.systemDefault(), s.noticedDeclined) ?: return
        am.setWindow(AlarmManager.RTC_WAKEUP, maxOf(next.at, now + 30_000L), 10 * 60_000L, intent(context))
    }

    suspend fun fire(context: Context, now: Long = System.currentTimeMillis()) {
        val c = (context.applicationContext as RiyoApplication).container
        val s = c.settings.current()
        val p = if (s.birthdayReminders) c.profile.current() else null
        val due = p?.birth?.let { BirthdayReminders.due(it, now, ZoneId.systemDefault(), s.noticedDeclined) }.orEmpty()
        // Only the latest due one is shown (a phone that was off past both times sees the day's, not both).
        due.maxByOrNull { it.at }?.let { r ->
            if (Digest.canPost(context)) {
                val nm = context.getSystemService(NotificationManager::class.java)
                nm?.createNotificationChannel(NotificationChannel(MomentAlerts.CHANNEL, "Moments you remembered", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Birthdays, anniversaries and other days you asked Riyo to remember."
                    setShowBadge(false)
                })
                val words = BirthdayReminders.words(r.kind, p?.name.orEmpty())
                val open = PendingIntent.getActivity(context, REQUEST, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                nm?.notify(NOTIFICATION_ID, NotificationCompat.Builder(context, MomentAlerts.CHANNEL)
                    .setSmallIcon(R.drawable.ic_tile_mode)
                    .setContentTitle(words.title)
                    .setAutoCancel(true)
                    .setContentIntent(open)
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setPublicVersion(NotificationCompat.Builder(context, MomentAlerts.CHANNEL).setSmallIcon(R.drawable.ic_tile_mode)
                        .setContentTitle(words.publicTitle).build())
                    .build())
                PilotLog.event("birthday_alert", r.kind.name)
            }
        }
        due.forEach { c.settings.declineNoticed(it.key) }
        schedule(context, now + 60_000L)
    }
}

class BirthdayAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext as RiyoApplication
        app.container.appScope.launch { try { BirthdayAlerts.fire(context) } finally { pending.finish() } }
    }
}
