package com.riyo.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.riyo.app.MainActivity
import com.riyo.app.R
import com.riyo.app.RiyoApplication
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.engine.RelayBundle
import com.riyo.app.domain.engine.RelayKind
import com.riyo.app.domain.model.RiyoNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/*
 * RIYO RELAY — delegated delivery (Contract v4, Decision 1). For apps the user enabled, Riyo presents what it relayed:
 *
 *   ALERT   one per chat, for what Riyo surfaces as NOW or at the safety floor (silent if the app already sounded)
 *   BUNDLE  one quiet line per app for everything else relayed
 *
 * Content follows PrivacyPresentationPolicy (who and how many, never the message), private on the lock screen, no call
 * to action. A tap opens the source itself: the app's own target if Riyo kept it, else the app, else Riyo's item. No
 * launcher badges: channels have badges off and nothing sets a number. A relay is confirmed showing before the original
 * is cleared, and an instance whose relay was removed is never presented again.
 */
class RelayPoster(private val context: Context, private val repository: NotificationRepository, private val scope: CoroutineScope) {
    private val nm get() = context.getSystemService(NotificationManager::class.java)
    private val lock = Mutex()
    /** Rate limits, in memory: when each chat last alerted, and the alerts of the last hour. */
    private val lastAlert = ConcurrentHashMap<String, Long>()
    private val alertTimes = java.util.ArrayDeque<Long>()

    /** Erase everything: forget the in-memory rate limits. */
    fun reset() { lastAlert.clear(); synchronized(alertTimes) { alertTimes.clear() } }

    fun ensureChannels() {
        val m = nm ?: return
        RETIRED.forEach { runCatching { m.deleteNotificationChannel(it) } }
        m.createNotificationChannel(NotificationChannel(CHANNEL_ALERT, "Relayed: needs you now", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "From apps you chose: what Riyo has in Now, or a safety matter. Once per chat."
            setShowBadge(false)
        })
        m.createNotificationChannel(NotificationChannel(CHANNEL_BUNDLE, "Relayed: everything else", NotificationManager.IMPORTANCE_LOW).apply {
            description = "From apps you chose: one quiet line per app."
            setShowBadge(false)
        })
    }

    /** Riyo may take a notification away only when it can present it: permission on, channels not blocked. */
    fun canNotify(): Boolean = runCatching {
        if (!Digest.canPost(context) || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        ensureChannels()
        val m = nm ?: return false
        listOf(CHANNEL_ALERT, CHANNEL_BUNDLE).all { (m.getNotificationChannel(it)?.importance ?: NotificationManager.IMPORTANCE_NONE) != NotificationManager.IMPORTANCE_NONE }
    }.getOrDefault(false)

    /** (alerts in the last hour, when this item's chat last alerted) for RelayPolicy. */
    fun limits(n: RiyoNotification): Pair<Int, Long?> {
        val now = System.currentTimeMillis()
        val count = synchronized(alertTimes) { while (alertTimes.isNotEmpty() && now - alertTimes.first() > HOUR) alertTimes.removeFirst(); alertTimes.size }
        return count to lastAlert[chatId(n.packageName, RelayBundle.source(n))]
    }

    /**
     * Post (or refresh) the relay for [n], already marked as relayed, then confirm it is showing. True = the original may
     * be cleared. ALREADY_RELAYED needs no new post (the instance was presented before). False = keep the original.
     */
    suspend fun deliver(n: RiyoNotification, kind: RelayKind): Boolean = lock.withLock {
        if (kind == RelayKind.KEEP_ON_PHONE) return false
        // The same instance, already presented: no new post; the relay that shows it catches up silently (Decision 4).
        if (kind == RelayKind.ALREADY_RELAYED) { runCatching { refreshLocked(n.packageName) }; return true }
        if (!canNotify()) return false
        runCatching {
            val tag = if (kind == RelayKind.ALERT) {
                val source = RelayBundle.source(n)
                val items = repository.relayWaiting(n.packageName).filter { RelayBundle.source(it) == source }.ifEmpty { listOf(n) }
                val silent = AppLoudness.of(n.packageName) == true                 // no double ping
                val t = alertTag(n.packageName, source)
                nm?.notify(t, ID, alert(n.packageName, source, items, silent, update = false))
                val now = System.currentTimeMillis()
                lastAlert[chatId(n.packageName, source)] = now
                synchronized(alertTimes) { alertTimes.addLast(now) }
                t
            } else null
            refreshLocked(n.packageName, justAlerted = if (kind == RelayKind.ALERT) RelayBundle.source(n) else null)
            confirmed(tag ?: bundleTag(n.packageName))
        }.getOrDefault(false)
    }

    /** Confirmation before the original is cleared: the relay is actually showing. */
    private suspend fun confirmed(tag: String): Boolean {
        repeat(CONFIRM_TRIES) {
            if (runCatching { nm?.activeNotifications?.any { it.tag == tag } == true }.getOrDefault(false)) return true
            delay(CONFIRM_STEP_MS)
        }
        return false
    }

    /** Something was seen or handled: the relays for [pkgs] show only what still waits. */
    fun refreshLater(pkgs: Set<String>) { scope.launch { pkgs.forEach { p -> runCatching { lock.withLock { refreshLocked(p) } } } } }

    private suspend fun refreshLocked(pkg: String, justAlerted: String? = null) {
        val m = nm ?: return
        val waiting = repository.relayWaiting(pkg)
        val bySource = waiting.groupBy(RelayBundle::source)
        val mine = runCatching { m.activeNotifications.toList() }.getOrDefault(emptyList())
        val alerted = HashSet<String>().apply { justAlerted?.takeIf { bySource.containsKey(it) }?.let { add(it) } }
        mine.filter { it.tag?.startsWith("$ALERT_PREFIX$pkg:") == true }.forEach { sbn ->
            val source = sbn.notification.extras.getString(EXTRA_SOURCE)
            val items = source?.let { bySource[it] }
            if (items.isNullOrEmpty()) m.cancel(sbn.tag, ID)
            else { alerted += source; m.notify(sbn.tag, ID, alert(pkg, source, items, silent = true, update = true)) }
        }
        val rest = waiting.filter { RelayBundle.source(it) !in alerted }
        val view = RelayBundle.of(pkg, rest)
        if (view == null) m.cancel(bundleTag(pkg), ID) else m.notify(bundleTag(pkg), ID, bundle(view, rest))
    }

    private fun alert(pkg: String, source: String, items: List<RiyoNotification>, silent: Boolean, update: Boolean): android.app.Notification {
        val latest = items.maxBy { it.postedAt }
        val count = items.size
        val chat = latest.conversation != null || latest.sender != null
        val what = if (chat) (if (count == 1) "1 new message" else "$count new messages") else PrivacyPresentationPolicy.kind(latest)
        val public = NotificationCompat.Builder(context, CHANNEL_ALERT).setSmallIcon(R.drawable.ic_tile_mode)
            .setContentTitle(latest.appName).setContentText(what).build()
        return NotificationCompat.Builder(context, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_tile_mode)
            .setContentTitle(RelayBundle.label(latest))
            .setContentText(what)
            .setSubText(latest.appName)
            .setWhen(latest.postedAt).setShowWhen(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSilent(silent)
            .setOnlyAlertOnce(update)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setContentIntent(open(pkg, latest, "a:" + alertTag(pkg, source)))
            .setDeleteIntent(swiped(alertTag(pkg, source), pkg, items.map { it.id }))
            .addExtras(Bundle().apply { putString(EXTRA_SOURCE, source); putString(EXTRA_PKG, pkg); putLongArray(EXTRA_IDS, items.map { it.id }.toLongArray()) })
            .build()
    }

    private fun bundle(v: com.riyo.app.domain.engine.RelayBundleView, items: List<RiyoNotification>): android.app.Notification {
        val public = NotificationCompat.Builder(context, CHANNEL_BUNDLE).setSmallIcon(R.drawable.ic_tile_mode)
            .setContentTitle(v.appName).setContentText(v.publicText).build()
        val style = NotificationCompat.InboxStyle().setSummaryText(v.text).also { s -> v.lines.forEach { s.addLine(it) } }
        val ids = items.map { it.id }
        return NotificationCompat.Builder(context, CHANNEL_BUNDLE)
            .setSmallIcon(R.drawable.ic_tile_mode)
            .setContentTitle(v.title)
            .setContentText(v.text)
            .setStyle(style)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setContentIntent(open(v.pkg, items.maxByOrNull { it.postedAt }, "b:" + bundleTag(v.pkg), launcherFirst = true))
            .setDeleteIntent(swiped(bundleTag(v.pkg), v.pkg, ids))
            .addExtras(Bundle().apply { putString(EXTRA_PKG, v.pkg); putLongArray(EXTRA_IDS, ids.toLongArray()) })
            .build()
    }

    /**
     * Tap → the source: the app's own target for this item if Riyo kept it, else the app's launcher, else Riyo's item
     * detail. No Riyo screen is put between the user and the source when the source can be opened.
     */
    private fun open(pkg: String, item: RiyoNotification?, action: String, launcherFirst: Boolean = false): PendingIntent {
        val own = if (launcherFirst) null else item?.let { ActiveNotificationCache.intentFor(it.key) }
        if (own != null) return own
        context.packageManager.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { launch ->
            return PendingIntent.getActivity(context, action.hashCode(), launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val detail = Intent(context, MainActivity::class.java).setAction("riyo.relay.$action").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(com.riyo.app.ui.LaunchRoute.EXTRA, item?.let { com.riyo.app.ui.Routes.notification(it.id) } ?: com.riyo.app.ui.Routes.CENTRE)
        return PendingIntent.getActivity(context, 0, detail, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** Swiped away: RELAY_DISMISSED for what it carried; it never comes back. */
    private fun swiped(tag: String, pkg: String, ids: List<Long>): PendingIntent =
        PendingIntent.getBroadcast(context, 0,
            Intent(context, RelaySwipeReceiver::class.java).setAction("riyo.relay.swiped:$tag")
                .putExtra(EXTRA_PKG, pkg).putExtra(EXTRA_IDS, ids.toLongArray()),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    companion object {
        /** Contract v4: new channel ids (Android can't turn badges off on an existing channel). */
        const val CHANNEL_ALERT = "relay_now_v2"
        const val CHANNEL_BUNDLE = "relay_bundle_v2"
        /** Channels from before Contract v4 (badges on): removed. */
        val RETIRED = listOf("relay_priority", "relay_bundle")
        const val EXTRA_PKG = "riyo.relay.pkg"
        const val EXTRA_SOURCE = "riyo.relay.source"
        const val EXTRA_IDS = "riyo.relay.ids"
        private const val ID = 5501
        /** The ids carried by Riyo's relays among [active] (its own notifications only). */
        fun presentedIds(active: List<android.service.notification.StatusBarNotification>, ownPackage: String): Set<Long> = active
            .filter { it.packageName == ownPackage && it.tag?.let { t -> t.startsWith(ALERT_PREFIX) || t.startsWith(BUNDLE_PREFIX) } == true }
            .flatMap { it.notification.extras.getLongArray(EXTRA_IDS)?.toList().orEmpty() }.toSet()
        const val ALERT_PREFIX = "relay-alert:"
        const val BUNDLE_PREFIX = "relay-bundle:"
        private const val HOUR = 3_600_000L
        private const val CONFIRM_TRIES = 10
        private const val CONFIRM_STEP_MS = 50L
        private fun chatId(pkg: String, source: String) = "$pkg:${source.hashCode()}"
        private fun alertTag(pkg: String, source: String) = ALERT_PREFIX + chatId(pkg, source)
        private fun bundleTag(pkg: String) = BUNDLE_PREFIX + pkg
    }
}

/** Riyo's relay swiped away: the items it carried are RELAY_DISMISSED (a fact; nothing is learned). */
class RelaySwipeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pkg = intent.getStringExtra(RelayPoster.EXTRA_PKG) ?: return
        val ids = intent.getLongArrayExtra(RelayPoster.EXTRA_IDS)?.toList().orEmpty()
        val pending = goAsync()
        val c = (context.applicationContext as RiyoApplication).container
        c.appScope.launch {
            try { c.repository.reactedToRelay(pkg, ids, com.riyo.app.domain.model.ShadeReaction.DISMISSED) } finally { pending.finish() }
        }
    }
}
