package com.riyo.app.data.repository

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import com.riyo.app.domain.behaviour.RawUsageEvent
import com.riyo.app.domain.behaviour.SessionBuilder
import com.riyo.app.domain.behaviour.UsageKind

/**
 * Android's own usage records (UsageStatsManager), read with the user's Usage access. Only
 * foreground changes, screen on/off, unlocks and restarts are read: package names and times, never
 * what was on screen. Android keeps these records itself (about a week, OEM-dependent).
 */
class AndroidUsageSource(private val context: Context) : UsageSource {

    override fun hasAccess(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return if (mode == AppOpsManager.MODE_DEFAULT) {
            context.checkCallingOrSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
        } else mode == AppOpsManager.MODE_ALLOWED
    }

    override fun events(from: Long, to: Long): List<RawUsageEvent> {
        // A platform that cannot answer is not "no activity": it throws (an empty list means Android answered).
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: throw UsageSourceUnavailable("usage service missing")
        val answer: UsageEvents? = try {
            usm.queryEvents(from, to)
        } catch (e: SecurityException) {
            throw UsageSourceUnavailable("usage access refused", e)
        }
        val events = answer ?: throw UsageSourceUnavailable("usage query returned nothing")
        val out = ArrayList<RawUsageEvent>()
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val kind = when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> UsageKind.RESUMED
                UsageEvents.Event.ACTIVITY_PAUSED -> UsageKind.PAUSED
                STOPPED -> UsageKind.STOPPED
                SCREEN_ON -> UsageKind.SCREEN_ON
                SCREEN_OFF -> UsageKind.SCREEN_OFF
                UNLOCKED -> UsageKind.UNLOCK
                SHUTDOWN -> UsageKind.SHUTDOWN
                STARTUP -> UsageKind.STARTUP
                else -> null
            } ?: continue
            out += RawUsageEvent(e.timeStamp, e.packageName.orEmpty(), kind, e.className)
        }
        // F-2: with Usage access gone, the platform may answer "nothing" instead of refusing. So access is checked a second
        // time, after the read: "nothing" while access is off is a read that failed, never zero use or a quiet period.
        if (out.isEmpty() && !hasAccess()) throw UsageSourceUnavailable("usage access off, empty answer")
        return out
    }

    /** The home screen app(s), System UI and Android itself are not "app use". */
    override fun excludedPackages(): Set<String> {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val launchers = runCatching {
            context.packageManager.queryIntentActivities(home, PackageManager.MATCH_DEFAULT_ONLY).map { it.activityInfo.packageName }
        }.getOrDefault(emptyList())
        return SessionBuilder.SYSTEM_EXCLUDED + launchers
    }

    private companion object {
        // Constants added after API 26 (minSdk), by value, so older SDK stubs don't matter.
        const val SCREEN_ON = 15        // SCREEN_INTERACTIVE, API 28
        const val SCREEN_OFF = 16       // SCREEN_NON_INTERACTIVE, API 28
        const val UNLOCKED = 18         // KEYGUARD_HIDDEN, API 28
        const val STOPPED = 23          // ACTIVITY_STOPPED, API 29
        const val SHUTDOWN = 26         // DEVICE_SHUTDOWN, API 29
        const val STARTUP = 27          // DEVICE_STARTUP, API 29
    }
}
