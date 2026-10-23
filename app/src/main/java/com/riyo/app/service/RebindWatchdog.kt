package com.riyo.app.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.riyo.app.domain.engine.WatchdogLogic

/**
 * 0.57.2: keeps the notification listener bound. Two parts, both only asking Android to bind the listener again:
 * [RebindControl] (on disconnect, and from the watchdog) and [RebindWatchdog] (an inexact alarm about every 15 minutes, so
 * something runs even when the listener is not bound and the app process is gone). Inexact alarms only: no exact-alarm
 * permission, no foreground service, no worker. The receiver does nothing heavy: no storage, no shade, no content.
 */
object RebindWatchdog {
    private const val REQUEST_TICK = 7121
    private const val REQUEST_CONFIRM = 7122
    internal const val ACTION_CONFIRM = "com.riyo.app.WATCHDOG_CONFIRM"
    /** Test seams (default = production values). */
    @Volatile internal var periodMs = WatchdogLogic.PERIOD_MS
    @Volatile internal var confirmMs = WatchdogLogic.CONFIRM_MS

    private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    private fun tick(context: Context, flags: Int = FLAGS) =
        PendingIntent.getBroadcast(context, REQUEST_TICK, Intent(context, RebindWatchdogReceiver::class.java), flags)

    private fun confirm(context: Context, flags: Int = FLAGS) =
        PendingIntent.getBroadcast(context, REQUEST_CONFIRM, Intent(context, RebindWatchdogReceiver::class.java).setAction(ACTION_CONFIRM), flags)

    /** Keeps the watchdog armed while Riyo should be watching, and removes it while paused, locked or erased. Idempotent and cheap. */
    fun sync(context: Context, paused: Boolean, force: Boolean = false) {
        // No access, nothing to rebind: no alarm (a connect re-arms it, since a connect means access is granted).
        if (paused || !NotificationAccess.isGranted(context)) cancel(context) else arm(context, force)
    }

    /** Arms the next tick if none is waiting (so repeated calls never push it back). */
    fun arm(context: Context, force: Boolean = false) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        if (!force && tick(context, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE) != null) return
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + periodMs, tick(context))
    }

    internal fun scheduleConfirm(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + confirmMs, confirm(context))
    }

    fun cancel(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        // Cancel the PendingIntents too: arm() uses FLAG_NO_CREATE to know whether one is waiting.
        tick(context).let { am.cancel(it); it.cancel() }; confirm(context).let { am.cancel(it); it.cancel() }
    }

    /** One tick or confirmation. Also called directly by tests. */
    internal fun onAlarm(context: Context, confirmation: Boolean, accessGranted: Boolean = NotificationAccess.isGranted(context),
                         bound: Boolean = RiyoNotificationListener.connected == true) {
        when (WatchdogLogic.decide(accessGranted, bound, confirmation)) {
            WatchdogLogic.Action.CANCEL -> cancel(context)
            WatchdogLogic.Action.REARM_ONLY -> if (!confirmation) arm(context, force = true)
            WatchdogLogic.Action.CHECK_AGAIN_SOON -> { arm(context, force = true); scheduleConfirm(context) }
            WatchdogLogic.Action.REQUEST_REBIND -> RebindControl.request(context, "watchdog")
        }
    }
}

/** The watchdog alarm. Everything it does is a few system calls; there is no goAsync, no storage and no shade read. */
class RebindWatchdogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        RebindWatchdog.onAlarm(context.applicationContext, confirmation = intent.action == RebindWatchdog.ACTION_CONFIRM)
    }
}
