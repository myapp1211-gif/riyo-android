package com.riyo.app.service

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import com.riyo.app.domain.engine.RebindPolicy

/**
 * 0.57.2: asks Android to bind the notification listener again (on disconnect, and from [RebindWatchdog]). It only asks;
 * it reads no storage and no content, and it never changes how a gap is measured.
 */
object RebindControl {
    @Volatile internal var policy = RebindPolicy { SystemClock.elapsedRealtime() }
    /** Test seam only (instrumentation drives the watchdog without the immediate rebind). Always true in the app. */
    @Volatile internal var rebindOnDisconnect = true
    @Volatile internal var requester: (Context) -> Unit = { c ->
        NotificationListenerService.requestRebind(ComponentName(c, RiyoNotificationListener::class.java))
    }

    fun connected() = policy.connected()

    /** Asks Android to bind the listener again, unless the back-off says wait. Logs the reason and attempt count only. */
    fun request(context: Context, reason: String): Boolean {
        val attempt = policy.tryRequest() ?: return false
        PilotLog.event("rebind_requested", "$reason n=$attempt")
        runCatching { requester(context.applicationContext) }
        return true
    }
}
