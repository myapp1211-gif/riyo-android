package com.riyo.app.service

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.riyo.app.MainActivity
import com.riyo.app.R
import com.riyo.app.RiyoApplication
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.domain.engine.RelayBundle
import com.riyo.app.domain.engine.RelayKind
import com.riyo.app.domain.engine.RelayPolicy
import com.riyo.app.domain.model.RiyoNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/*
 * RIYO RELAY — Riyo's own notifications for what it took out of the shade (docs/RIYO_RELAY_ALGORITHM.md §3, §5, §7).
 *
 *   ALERT   one notification per person or chat, on the "Priority" channel (sound and pop-up), silent when the
 *           original already pinged (no double ping). Later messages from that chat update it quietly.
 *   BUNDLE  one notification per app, on the "Bundled" channel (no sound): "Asha, Ravi and 4 others · 10 messages".
 *
 * Built only from what is still waiting (relayed, not seen, not handled), so seeing or handling something anywhere
 * takes it off, and an empty bundle disappears. Nothing here decides who is relayed: that is RelayPolicy.
 */
class RelayPoster(private val context: Context, private val repository: NotificationRepository, private val scope: CoroutineScope) {
    private val nm get() = context.getSystemService(NotificationManager::class.java)
    private val lock = Mutex()
    /** Rate limits (§7), in memory: when each chat last alerted, and the alerts of the last hour. */
    private val lastAlert = ConcurrentHashMap<String, Long>()
    private val alertTimes = java.util.ArrayDeque<Long>()

    fun ensureChannels() {
        val m = nm ?: return
        m.createNotificationChannel(NotificationChannel(CHANNEL_ALERT, "Priority (from Riyo)", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Messages from the people and chats you marked as priority, and what needs you now."
        })
        m.createNotificationChannel(NotificationChannel(CHANNEL_BUNDLE, "Bundled (from Riyo)", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Everything else Riyo keeps for you: one quiet line per app."
            setShowBadge(true)
        })
    }

    /** R2: Riyo may take a notification away only when it can tell you about it: permission on, channels not blocked. */
    fun canNotify(): Boolean = runCatching {
        if (!Digest.canPost(context) || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        ensureChannels()
        val m = nm ?: return false
        listOf(CHANNEL_ALERT, CHANNEL_BUNDLE).all { (m.getNotificationChannel(it)?.importance ?: NotificationManager.IMPORTANCE_NONE) != NotificationManager.IMPORTANCE_NONE }
    }.getOrDefault(false)

    /** (alerts in the last hour, when this item's chat last alerted) for [RelayPolicy]. */
    fun limits(n: RiyoNotification): Pair<Int, Long?> {
        val now = System.currentTimeMillis()
        val count = synchronized(alertTimes) { while (alertTimes.isNotEmpty() && now - alertTimes.first() > HOUR) alertTimes.removeFirst(); alertTimes.size }
        return count to lastAlert[chatId(n.packageName, RelayBundle.source(n))]
    }

    /**
     * §4 step 3: post (or refresh) Riyo's notification for [n], already marked as relayed. True = Riyo's notification
     * carries it now (or, QUIET, needs none), so the original may go. False = keep the original.
     */
    suspend fun deliver(n: RiyoNotification, kind: RelayKind): Boolean = lock.withLock {
        if (kind == RelayKind.KEEP_ON_PHONE) return false
        if (kind == RelayKind.QUIET) return true
        if (!canNotify()) return false
        runCatching {
            if (kind == RelayKind.ALERT) {
                val source = RelayBundle.source(n)
                val items = repository.relayWaiting(n.packageName).filter { RelayBundle.source(it) == source }.ifEmpty { listOf(n) }
                // No double ping: if the app already sounded, Riyo's alert arrives silently.
                val silent = AppLoudness.of(n.packageName) == true
                nm?.notify(alertTag(n.packageName, source), ID, alert(n.packageName, source, items, silent, update = false))
                val now = System.currentTimeMillis()
                lastAlert[chatId(n.packageName, source)] = now
                synchronized(alertTimes) { alertTimes.addLast(now) }
            }
            // Android may not list the alert as active yet: tell the refresh, so that chat isn't in the bundle too.
            refreshLocked(n.packageName, justAlerted = if (kind == RelayKind.ALERT) RelayBundle.source(n) else null)
            true
        }.getOrDefault(false)
    }

    /** §5: something was seen or handled: Riyo's notifications for [pkgs] show only what still waits. */
    fun refreshLater(pkgs: Set<String>) { scope.launch { pkgs.forEach { p -> runCatching { lock.withLock { refreshLocked(p) } } } } }

    private suspend fun refreshLocked(pkg: String, justAlerted: String? = null) {
        val m = nm ?: return
        val waiting = repository.relayWaiting(pkg)
        val bySource = waiting.groupBy(RelayBundle::source)
        val mine = runCatching { m.activeNotifications.toList() }.getOrDefault(emptyList())
        // Alerts: updated quietly with their chat's latest, or gone once nothing from it waits.
        val alerted = HashSet<String>().apply { justAlerted?.takeIf { bySource.containsKey(it) }?.let { add(it) } }
        mine.filter { it.tag?.startsWith("$ALERT_PREFIX$pkg:") == true }.forEach { sbn ->
            val source = sbn.notification.extras.getString(EXTRA_SOURCE)
            val items = source?.let { bySource[it] }
            if (items.isNullOrEmpty()) m.cancel(sbn.tag, ID)
            else { alerted += source; m.notify(sbn.tag, ID, alert(pkg, source, items, silent = true, update = true)) }
        }
        // The bundle: everything else that waits, one line per chat. None left → no bundle.
        val rest = waiting.filter { RelayBundle.source(it) !in alerted }
        val view = RelayBundle.of(pkg, rest)
        if (view == null) m.cancel(bundleTag(pkg), ID) else m.notify(bundleTag(pkg), ID, bundle(view, rest.map { it.id }))
    }

    private fun alert(pkg: String, source: String, items: List<RiyoNotification>, silent: Boolean, update: Boolean): android.app.Notification {
        val latest = items.maxBy { it.postedAt }
        val style = NotificationCompat.InboxStyle().also { s -> items.sortedBy { it.postedAt }.takeLast(RelayBundle.MAX_LINES).forEach { s.addLine(line(it)) } }
        val count = items.size
        val public = NotificationCompat.Builder(context, CHANNEL_ALERT).setSmallIcon(R.drawable.ic_tile_mode)
            .setContentTitle(latest.appName).setContentText(if (count == 1) "1 message" else "$count messages").build()
        return NotificationCompat.Builder(context, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_tile_mode)
            .setContentTitle(source)
            .setContentText(line(latest))
            .setSubText(latest.appName)
            .setStyle(style)
            .setNumber(count)
            .setWhen(latest.postedAt).setShowWhen(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSilent(silent)
            .setOnlyAlertOnce(update)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setContentIntent(open(pkg, source, latest.key, items.map { it.id }))
            .setDeleteIntent(swiped(alertTag(pkg, source), pkg, items.map { it.id }))
            .addExtras(Bundle().apply { putString(EXTRA_SOURCE, source) })
            .build()
    }

    private fun bundle(v: com.riyo.app.domain.engine.RelayBundleView, ids: List<Long>): android.app.Notification {
        val public = NotificationCompat.Builder(context, CHANNEL_BUNDLE).setSmallIcon(R.drawable.ic_tile_mode)
            .setContentTitle(v.appName).setContentText(v.publicText).build()
        val style = NotificationCompat.InboxStyle().setSummaryText(v.text).also { s -> v.lines.forEach { s.addLine(it) } }
        val home = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).setAction("riyo.relay.centre:${v.pkg}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(com.riyo.app.ui.LaunchRoute.EXTRA, com.riyo.app.ui.Routes.CENTRE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(context, CHANNEL_BUNDLE)
            .setSmallIcon(R.drawable.ic_tile_mode)
            .setContentTitle(v.title)
            .setContentText(v.text)
            .setStyle(style)
            .setNumber(v.count)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setContentIntent(home)
            .setDeleteIntent(swiped(bundleTag(v.pkg), v.pkg, ids))
            .build()
    }

    /** Tap → the chat in its app (through the app's own tap action, kept when the original left), else the app, else Riyo. */
    private fun open(pkg: String, source: String, key: String, ids: List<Long>): PendingIntent =
        PendingIntent.getActivity(context, 0,
            Intent(context, RelayOpenActivity::class.java).setAction("riyo.relay.open:" + alertTag(pkg, source)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(EXTRA_PKG, pkg).putExtra(EXTRA_KEY, key).putExtra(EXTRA_IDS, ids.toLongArray()),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Swiped away → like swiping the originals: what it carried leaves Attention (inferred), and doesn't come back in the bundle. */
    private fun swiped(tag: String, pkg: String, ids: List<Long>): PendingIntent =
        PendingIntent.getBroadcast(context, 0,
            Intent(context, RelaySwipeReceiver::class.java).setAction("riyo.relay.swiped:$tag")
                .putExtra(EXTRA_PKG, pkg).putExtra(EXTRA_IDS, ids.toLongArray()),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun line(n: RiyoNotification): String {
        val who = n.sender?.takeIf { n.conversation?.isGroup == true }
        val text = n.text.ifBlank { n.title }
        return if (who != null) "$who: $text" else text
    }

    companion object {
        const val CHANNEL_ALERT = "relay_priority"
        const val CHANNEL_BUNDLE = "relay_bundle"
        const val EXTRA_PKG = "riyo.relay.pkg"
        const val EXTRA_SOURCE = "riyo.relay.source"
        const val EXTRA_KEY = "riyo.relay.key"
        const val EXTRA_IDS = "riyo.relay.ids"
        private const val ID = 5501
        private const val ALERT_PREFIX = "relay-alert:"
        private const val HOUR = 3_600_000L
        private fun chatId(pkg: String, source: String) = "$pkg:${source.hashCode()}"
        private fun alertTag(pkg: String, source: String) = ALERT_PREFIX + chatId(pkg, source)
        private fun bundleTag(pkg: String) = "relay-bundle:$pkg"
    }
}

/**
 * A tap on Riyo's alert: opens the chat through the app's own tap action (Riyo kept it when the original left the
 * shade), or the app, or Riyo. What the alert carried is then opened, like tapping the originals. Never shown.
 */
class RelayOpenActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pkg = intent.getStringExtra(RelayPoster.EXTRA_PKG)
        val key = intent.getStringExtra(RelayPoster.EXTRA_KEY)
        val ids = intent.getLongArrayExtra(RelayPoster.EXTRA_IDS)?.toList().orEmpty()
        if (pkg != null) {
            val opened = key != null && ActiveNotificationCache.open(this, key, pkg) != ActiveNotificationCache.OpenResult.UNAVAILABLE
            if (!opened) runCatching { startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            val c = (application as RiyoApplication).container
            c.appScope.launch { c.repository.reactedToRelay(pkg, ids, com.riyo.app.domain.model.ShadeReaction.OPENED) }
        }
        finish()
    }
}

/** Riyo's alert or bundle swiped away: like swiping the originals (inferred handled; nothing is learned). */
class RelaySwipeReceiver : android.content.BroadcastReceiver() {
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
