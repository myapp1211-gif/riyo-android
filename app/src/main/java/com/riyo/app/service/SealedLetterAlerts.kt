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
import com.riyo.app.data.repository.SealedLetters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

/**
 * Contract v2.3 #51 (b): on the day a sealed letter opens, one private notification at 9 AM, if you asked for it on that letter
 * and the global switch is on. It names nothing from the letter: no words, no person. The lock screen shows only "Riyo". One alarm
 * for the next one; nothing runs in between. Each letter's notification is shown once (its key joins the "noticed" list).
 */
object SealedLetterAlerts {
    const val CHANNEL = "riyo_letters"
    private const val REQUEST = 4409
    private const val NOTIFICATION_ID = 6997

    /** DRAFT wording, not yet approved by name. */
    const val TITLE = "A letter is ready to open"
    const val TEXT = "One you sealed is ready to read in Lio."
    const val PUBLIC_TITLE = "Riyo"

    private fun intent(context: Context) = PendingIntent.getBroadcast(context, REQUEST, Intent(context, SealedLetterReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun cancel(context: Context) { context.getSystemService(AlarmManager::class.java)?.cancel(intent(context)) }

    suspend fun schedule(context: Context, now: Long = System.currentTimeMillis()) {
        val c = (context.applicationContext as RiyoApplication).container
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(intent(context))
        val s = c.settings.current()
        if (!s.letterAlerts) return
        val letters = withContext(Dispatchers.IO) { c.sealedLetters.read().letters }
        val next = SealedLetters.nextAlertAt(letters, s.noticedDeclined, ZoneId.systemDefault()) ?: return
        am.setWindow(AlarmManager.RTC_WAKEUP, maxOf(next, now + 30_000L), 10 * 60_000L, intent(context))
    }

    suspend fun fire(context: Context, now: Long = System.currentTimeMillis()) {
        val c = (context.applicationContext as RiyoApplication).container
        val s = c.settings.current()
        val due = if (!s.letterAlerts) emptyList() else
            SealedLetters.alertsDue(withContext(Dispatchers.IO) { c.sealedLetters.read().letters }, s.noticedDeclined, now, ZoneId.systemDefault())
        if (due.isNotEmpty()) post(context)
        due.forEach { c.settings.declineNoticed(SealedLetters.alertKey(it.uid)) }
        schedule(context, now + 60_000L)
    }

    /** One notification, however many letters open the same day (it names none of them). */
    fun post(context: Context) {
        if (!Digest.canPost(context)) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Sealed letters", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "On the day a letter you sealed opens, if you asked. Never its words."
            setShowBadge(false)
        })
        val open = PendingIntent.getActivity(context, REQUEST, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify(NOTIFICATION_ID, NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile_mode)
            .setContentTitle(TITLE)
            .setContentText(TEXT)
            .setAutoCancel(true)
            .setContentIntent(open)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_tile_mode).setContentTitle(PUBLIC_TITLE).build())
            .build())
        PilotLog.event("letter_alert", "posted")
    }
}

class SealedLetterReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext as RiyoApplication
        app.container.appScope.launch { try { SealedLetterAlerts.fire(context) } finally { pending.finish() } }
    }
}
