package com.riyo.app.service

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.concurrent.ConcurrentHashMap

/**
 * Holds the original tap action (contentIntent) of notifications that are STILL in the shade.
 *
 * Android limitation: a PendingIntent cannot be persisted to disk. Once the user dismisses
 * the notification, or the Riyo process is killed, the exact deep link is gone. In that case
 * Riyo can only open the app's launcher screen, not the specific chat/transaction.
 */
object ActiveNotificationCache {
    private val intents = ConcurrentHashMap<String, PendingIntent>()

    /** Tap actions of notifications Riyo relayed (the original left the shade; Riyo's alert still opens the chat). Newest kept. */
    private val relayed = object : java.util.LinkedHashMap<String, PendingIntent>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PendingIntent>?) = size > 300
    }

    /** A14 §2.6: originals hidden on the lock screen (VISIBILITY_SECRET), by key, in memory only (newest kept). */
    private val secret = java.util.Collections.newSetFromMap(object : java.util.LinkedHashMap<String, Boolean>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?) = size > 500
    })

    fun markSecret(key: String) { synchronized(secret) { secret.add(key) } }
    fun isSecret(key: String): Boolean = synchronized(secret) { key in secret }

    fun put(key: String, intent: PendingIntent) { intents[key] = intent }
    /** Keep [key]'s tap action after its notification leaves the shade (Riyo relayed it). */
    fun retain(key: String, intent: PendingIntent) { synchronized(relayed) { relayed[key] = intent } }
    /** The source's own tap action for [key], if Riyo kept it (live or relayed). */
    fun intentFor(key: String): PendingIntent? = intents[key] ?: synchronized(relayed) { relayed[key] }
    fun remove(key: String) { intents.remove(key) }
    fun clear() = intents.clear()
    /** Erase everything: every kept tap action, including relayed ones. */
    fun clearAll() { intents.clear(); synchronized(relayed) { relayed.clear() }; synchronized(secret) { secret.clear() } }

    enum class OpenResult { OPENED_ORIGINAL, OPENED_APP, UNAVAILABLE }

    fun open(context: Context, key: String, packageName: String): OpenResult {
        (intents[key] ?: synchronized(relayed) { relayed[key] })?.let { pi ->
            val sent = runCatching {
                val options = if (Build.VERSION.SDK_INT >= 34) {
                    // Android 14+: the sender must explicitly allow the target to start an activity.
                    ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                        .toBundle()
                } else null
                pi.send(context, 0, null, null, null, null, options)
            }.isSuccess
            if (sent) return OpenResult.OPENED_ORIGINAL
            intents.remove(key); synchronized(relayed) { relayed.remove(key) }
        }
        val launch = context.packageManager.getLaunchIntentForPackage(packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?: return OpenResult.UNAVAILABLE
        return if (runCatching { context.startActivity(launch) }.isSuccess) OpenResult.OPENED_APP else OpenResult.UNAVAILABLE
    }
}
