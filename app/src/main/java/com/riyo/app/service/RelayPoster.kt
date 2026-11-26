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
import com.riyo.app.domain.engine.ShadeCopy
import com.riyo.app.domain.engine.ShadeLayout
import com.riyo.app.domain.engine.ShadeTone
import com.riyo.app.domain.engine.ShadeView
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
class RelayPoster(
    private val context: Context,
    private val repository: NotificationRepository,
    private val scope: CoroutineScope,
    /**
     * MC-1: the app's poster waits for the listener's start-up reconciliation ([startupReconciled]). Until then a refresh
     * only shrinks Riyo's copies: it never presents a relayed row that no showing copy carries (an earlier run's mark
     * without a confirmed copy is never re-posted, V4 D1). A poster made directly (tests) starts reconciled.
     */
    awaitsStartupReconciliation: Boolean = false,
    /**
     * OWNER-RELAY-EXPIRY-REFRESH-1015: after every refresh, the one pending alarm is set to the next copy expiry
     * ([NotificationRepository.relayNextExpiry]), or cleared (null). The app passes [RelayExpiryClock.schedule].
     */
    private val expiryAlarm: (Long?) -> Unit = {},
    /**
     * 0.57.2 shade: computes the awareness view from the same model as Home and Dio (see ShadeRefresher). Null (tests, or no
     * model) = the notification uses the no-claim words. Always called outside the relay lock.
     */
    private val shadeProvider: (suspend () -> ShadeView)? = null,
    /**
     * 0.57.4: whether a cached CALM view still holds: Riyo is fully observed NOW (Visibility.fullyObservedNow, evaluated when the
     * notification is built, never cached) AND the stored inputs are unchanged since the view's [ShadeView.basis] (a notification that
     * arrived since the last recount could need you). Otherwise the no-claim words until the next recount. Null (tests) = trust the view.
     */
    private val calmStillTrue: (suspend (basis: String?) -> Boolean)? = null,
    /** Content-free health log (kind, numbers). The app writes to the pilot health.log; tests pass a recorder. */
    private val healthLog: (kind: String, detail: String) -> Unit = { k, d -> PilotLog.event(k, d) },
    /**
     * S3 and S6 (owner, 26 Nov 2026): true while a storage read has failed in this process. The relay then pauses: no copy is
     * posted, refreshed or re-presented, no row is read or marked for it and no original is taken away; the one summary only
     * shows the storage words (the shade view). The app passes its storage-read state; tests default to false.
     */
    private val readsFailed: () -> Boolean = { false },
) {
    @Volatile private var reconciled = !awaitsStartupReconciliation

    /** The listener's start-up reconciliation ran: earlier marks without a copy are RELAY_REMOVED, refreshes may present. */
    fun startupReconciled() { reconciled = true; requestShade() }

    private val nm get() = context.getSystemService(NotificationManager::class.java)
    internal val lock = Mutex()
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
        // Contract V4 Decision 1-A: Pull mode's one silent dashboard (app icons and counts only).
        m.createNotificationChannel(NotificationChannel(CHANNEL_DASHBOARD, "Riyo dashboard", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Pull mode: what needs your awareness, and when Riyo needs notification access. Silent."
            setShowBadge(false)
        })
    }

    private fun dashboardChannelOn(): Boolean = runCatching {
        (nm?.getNotificationChannel(CHANNEL_DASHBOARD)?.importance ?: NotificationManager.IMPORTANCE_NONE) != NotificationManager.IMPORTANCE_NONE
    }.getOrDefault(false)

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
     * MC-1 post first (Contract V4 Decision 1: "Riyo posts the relay and confirms it first, then clears the original"):
     * the copy is built WITH [n] while nothing is marked yet, then it must be showing AND carry [n]'s id
     * ([confirmedCarrying]); only then [commit] runs (the caller marks the row RELAYED_BY_RIYO), still under the lock so no
     * refresh can drop [n] in between. True = the original may be cleared. False = nothing was committed, [n] is dropped
     * from the copy again, the original stays. ALREADY_RELAYED posts nothing new: the copy that presents the instance
     * catches up silently (Decision 4) and must carry it, unless you removed that instance's relay (it is never presented
     * again, V4 D1, and the original goes as before); a removal Riyo made itself keeps the original on the phone (B1).
     *
     * Death after the post and before [commit]: a copy carries an unmarked item while the original still shows. That is a
     * duplicate, never a loss; the next catch-up relays the original again ([RiyoNotificationListener]).
     *
     * [kept] hears why a delivery returned false, as a fixed content-free word (MC-5 rehearsal D1: "relay_kept" said nothing).
     * MC-5 rehearsal D3: a second ALERT delivery of an item already committed as an alert and carried by a showing alert copy
     * (the same post delivered by two listener bindings, decided before the first committed) posts nothing again: no second
     * alert, no second ping. (A duplicate BUNDLE only refreshes the silent summary and fails its commit.)
     */
    suspend fun deliver(n: RiyoNotification, kind: RelayKind, kept: (String) -> Unit = {},
                        /** A19-6: an ALERT for someone the user chose in Contacts only is not counted against the hourly limit. */
                        countsTowardHourly: Boolean = true, commit: suspend () -> Boolean = { true }): Boolean = lock.withLock {
        if (kind == RelayKind.KEEP_ON_PHONE) return false
        if (readsFailed()) { kept("storage_unreadable"); return false }                // S3: the relay is paused; the original stays
        if (kind == RelayKind.ALREADY_RELAYED) return runCatching { alreadyRelayedLocked(n, commit) }.getOrDefault(false).also { if (!it) kept("already_relayed_not_confirmed") }
        if (!canNotify()) { kept("cannot_notify"); return false }
        val pull = runCatching { repository.pullMode() }.getOrDefault(false)
        // Pull mode presents everything but ALERTs on the dashboard: never take an original away if it can't show.
        if (pull && kind != RelayKind.ALERT && !dashboardChannelOn()) { kept("summary_channel_off"); return false }
        val pending = runCatching { repository.relayPending(n) }.getOrDefault(emptyList())
        if (pending.none { it.id == n.id }) { kept("not_presentable"); return false }   // nothing to present: the original stays
        if (kind == RelayKind.ALERT && runCatching { repository.relayStateOf(n.id) == NotificationRepository.RELAY_ALERT &&
                n.id in presentedIds(nm?.activeNotifications?.filter { it.tag?.startsWith(ALERT_PREFIX) == true }.orEmpty(), context.packageName) }.getOrDefault(false)) {
            kept("already_presented"); return false
        }
        var why = "not_confirmed"
        val ok = runCatching {
            if (kind == RelayKind.ALERT) {
                val source = RelayBundle.source(n)
                val items = waitingLocked(n.packageName, pending).filter { RelayBundle.source(it) == source }
                // Relay §1.3, no double ping: silent if the app already sounded, except A14 §2.4(iii) (fraud, card, failed payment).
                val silent = AppLoudness.of(n.packageName) == true && !com.riyo.app.domain.engine.RelayPolicy.financialSecurityAlert(n)
                nm?.notify(alertTag(n.packageName, source), ID, alert(n.packageName, source, items, silent, update = false))
                val now = System.currentTimeMillis()
                lastAlert[chatId(n.packageName, source)] = now
                if (countsTowardHourly) synchronized(alertTimes) { alertTimes.addLast(now) }
            }
            refreshLocked(n.packageName, justAlerted = if (kind == RelayKind.ALERT) RelayBundle.source(n) else null, pending = pending)
            confirmedCarrying(setOf(n.id)) && (commit() || run { why = "commit_failed"; false })
        }.onFailure { why = "error_" + it.javaClass.simpleName.ifBlank { "Unknown" } }.getOrDefault(false)
        if (!ok) { kept(why); runCatching { refreshLocked(n.packageName) } }  // [n] is not marked: no copy keeps it
        ok
    }

    private suspend fun alreadyRelayedLocked(n: RiyoNotification, commit: suspend () -> Boolean): Boolean {
        val pending = repository.relayPending(n)
        refreshLocked(n.packageName, pending = pending)
        val inst = repository.relayInstance(n.id)
        val carried = inst.presented + pending.map { it.id }
        // Cleared without a copy only when YOU removed this instance's relay (V4 D1/D4, unchanged). A removal Riyo made
        // itself (start-up reconciliation after a reboot, crash or force-stop) never clears the original that reappears,
        // and is never re-posted either: the original stays on the phone (B1).
        val ok = (carried.isNotEmpty() && confirmedCarrying(carried)) ||
            (inst.presented.isEmpty() && inst.removedByYou && !inst.removedOtherwise)
        if (ok && commit()) return true
        refreshLocked(n.packageName)
        return false
    }

    /**
     * Confirmation before the original is cleared: one of Riyo's relay copies (alert, bundle or dashboard) is showing AND
     * carries one of [ids]. A visible copy that does not carry the item (stale, or for something else) never counts.
     */
    private suspend fun confirmedCarrying(ids: Set<Long>): Boolean {
        repeat(CONFIRM_TRIES) {
            val shown = runCatching { presentedIds(nm?.activeNotifications?.toList().orEmpty(), context.packageName) }.getOrDefault(emptySet())
            if (ids.any { it in shown }) return true
            delay(CONFIRM_STEP_MS)
        }
        return false
    }

    /**
     * What a copy for [pkg] may present: what waits in Riyo plus [pending] (post first). Before the start-up
     * reconciliation, only what a showing copy already carries, or [pending]: a refresh never re-presents a mark left
     * without a confirmed copy.
     */
    private suspend fun waitingLocked(pkg: String, pending: List<RiyoNotification> = emptyList(),
                                      active: List<android.service.notification.StatusBarNotification>? = null): List<RiyoNotification> {
        val mine = pending.filter { it.packageName == pkg }
        val all = (repository.relayWaiting(pkg) + mine).distinctBy { it.id }
        val shown = if (reconciled) null
            else presentedIds(active ?: runCatching { nm?.activeNotifications?.toList() }.getOrNull().orEmpty(), context.packageName)
        val pendingIds = mine.map { it.id }.toSet()
        return all.filter { shown == null || it.id in shown || it.id in pendingIds }.sortedByDescending { it.postedAt }
    }

    /** Something was seen or handled: the relays for [pkgs] show only what still waits. */
    fun refreshLater(pkgs: Set<String>) { scope.launch { if (readsFailed()) return@launch; pkgs.forEach { p -> runCatching { lock.withLock { refreshLocked(p) } } } } }

    /** Pull mode switched: every relayed app is presented again the new way (dashboard, or one line per app). */
    fun refreshAll() { scope.launch { runCatching { represent() } } }

    /** Pull mode: recount the dashboard only (expired, seen elsewhere, "All seen"); alerts are left as they are. */
    internal suspend fun refreshDashboard() { if (repository.pullMode()) lock.withLock { refreshDashboardLocked(); if (!readsFailed()) rescheduleExpiry() } }

    /**
     * Every copy and the summary shown again from what still waits. Also what the expiry alarm runs
     * (OWNER-RELAY-EXPIRY-REFRESH-1015): a quiet re-evaluation, nothing new is posted for anyone and nothing alerts (copies are
     * updated with onlyAlertOnce; the summary is silent).
     */
    internal suspend fun represent() {
        if (readsFailed()) return                                                     // S3: the relay is paused while storage can't be read
        val t0 = System.nanoTime()
        val rows0 = repository.relayRowsDecoded.get()
        val st = RepresentStats()
        var acquired = false; var completed = false
        try {
            lock.withLock {
                st.lockWaitMs = msSince(t0); acquired = true; runStats = st
                try { representLocked(st) } finally { runStats = null }
            }
            completed = true
        } finally {
            val total = msSince(t0)
            if (!acquired) st.lockWaitMs = total
            // A run that is slow, or was cut short (the expiry receiver's bound cancels it), leaves one numbers-only line.
            if (!completed || total > slowRunMs) runCatching {
                healthLog("relay_represent_ms", "total_ms=$total lock_ms=${st.lockWaitMs} next_expiry_ms=${st.nextExpiryMs} dashboard_ms=${st.dashboardMs} " +
                    "dashboard_runs=${st.dashboardRuns} rows=${repository.relayRowsDecoded.get() - rows0} pkgs=${st.pkgs} cut=${if (completed) 0 else 1}")
            }
        }
    }

    /** Numbers for one [represent] run (the health line). Written under the poster lock. */
    internal class RepresentStats { var lockWaitMs = 0L; var nextExpiryMs = 0L; var dashboardMs = 0L; var dashboardRuns = 0; var pkgs = 0 }
    @Volatile private var runStats: RepresentStats? = null
    /** A run longer than this leaves a relay_represent_ms line. */
    @Volatile internal var slowRunMs = 3_000L
    private fun msSince(t0: Long) = (System.nanoTime() - t0) / 1_000_000

    private suspend fun representLocked(st: RepresentStats) {
        val pkgs = repository.relayPostedPackages()
        st.pkgs = pkgs.size
        // A19: while Contacts only is on, the one notification stands on its own even with nothing relayed: refresh it instead of cancelling.
        if (pkgs.isEmpty()) { if (shade?.modeLine != null && repository.pullMode()) refreshDashboardLocked() else nm?.cancel(DASHBOARD_TAG, ID) }
        // P0 HOTFIX 0.56.3 (RelayExpiryReceiver ANR): read the shade ONCE for the whole run, not once per package. A
        // binder getActiveNotifications per relayed package was a major cost in the receiver's budget. This is identical:
        // a package's refreshLocked only inspects and updates its OWN relay tags from this snapshot, and (the poster is
        // reconciled when represent runs) waitingLocked does not consult the shade at all. The Pull dashboard still reads
        // the shade fresh inside refreshDashboardLocked, so its "N need you" count reflects alerts cancelled during the run.
        val active = runCatching { nm?.activeNotifications?.toList() }.getOrNull().orEmpty()
        // P0 HOTFIX 0.56.3: reschedule the expiry alarm ONCE at the end, not inside every refreshLocked. Each
        // rescheduleExpiry() does a full load+decode of every relay_posted row through SQLCipher (relayNextExpiry), and
        // running it per package made represent() do (N+1) full-table decodes per run — a heavy contributor to the
        // receiver ANR. Only the last reschedule's alarm survives (the clock replaces, never stacks), so computing it
        // once is identical. relayNextExpiry itself is a pure read; skipping the intermediate calls changes nothing shown.
        // Measured (relay_represent_ms, 40 apps / 1000 rows: 6.4 s, 95% in the summary rebuild): in Pull mode every package's
        // refreshLocked rebuilt the whole summary, which re-reads every app's rows, so a run cost apps x rows. The summary is
        // rebuilt once, after the last copy has been brought up to date; it is idempotent (an unchanged summary is not re-posted)
        // and, built last, counts exactly what is left, so what is shown is unchanged.
        pkgs.forEach { refreshLocked(it, active = active, reschedule = false, dashboard = false) }
        if (pkgs.isNotEmpty() && repository.pullMode()) refreshDashboardLocked()
        rescheduleExpiry()
    }

    /** OWNER-RELAY-EXPIRY-REFRESH-1015: the one pending alarm moves to the next copy expiry (or is cleared). */
    private suspend fun rescheduleExpiry() {
        // A19-7(c): also an inexact refresh when Contacts only ends, so the mode line goes on time (heartbeat and tile reads are the backstop).
        val t0 = System.nanoTime()
        runCatching { expiryAlarm(listOfNotNull(repository.relayNextExpiry(), repository.contactsOnlyEnd()).minOrNull()) }
        runStats?.let { it.nextExpiryMs += msSince(t0) }
    }

    private suspend fun refreshLocked(pkg: String, justAlerted: String? = null, pending: List<RiyoNotification> = emptyList(),
                                      active: List<android.service.notification.StatusBarNotification>? = null,
                                      reschedule: Boolean = true, dashboard: Boolean = true) {
        val m = nm ?: return
        // P0 HOTFIX 0.56.3: use the run-wide shade snapshot when represent() supplies one (one binder call per run, not
        // per package); other callers (deliver, refreshLater) pass none and read once here, exactly as before.
        val mine = active ?: runCatching { m.activeNotifications.toList() }.getOrDefault(emptyList())
        val waiting = waitingLocked(pkg, pending, mine)
        val bySource = waiting.groupBy(RelayBundle::source)
        val alerted = HashSet<String>().apply { justAlerted?.takeIf { bySource.containsKey(it) }?.let { add(it) } }
        mine.filter { it.tag?.startsWith("$ALERT_PREFIX$pkg:") == true }.forEach { sbn ->
            val source = sbn.notification.extras.getString(EXTRA_SOURCE)
            val items = source?.let { bySource[it] }
            if (items.isNullOrEmpty()) m.cancel(sbn.tag, ID)
            // An update never sounds again (onlyAlertOnce); signed A14 §2.4(iii) copies keep their alerting setting.
            else { alerted += source; m.notify(sbn.tag, ID, alert(pkg, source, items, silent = items.none { com.riyo.app.domain.engine.RelayPolicy.financialSecurityAlert(it) }, update = true)) }
        }
        if (repository.pullMode()) {
            // Decision 1-A: no per-app line; everything but ALERTs is counted on the one dashboard.
            m.cancel(bundleTag(pkg), ID)
            if (!dashboard) return                                           // the caller rebuilds the summary once, after all apps
            refreshDashboardLocked(pending)
            if (reschedule) rescheduleExpiry()
            return
        }
        m.cancel(DASHBOARD_TAG, ID)                                          // Pull mode off: no dashboard
        val rest = waiting.filter { RelayBundle.source(it) !in alerted }
        val view = RelayBundle.of(pkg, rest)
        if (view == null) m.cancel(bundleTag(pkg), ID) else m.notify(bundleTag(pkg), ID, bundle(view, rest))
        if (reschedule) rescheduleExpiry()
    }

    /**
     * 0.57.2 (shade spec, Q1-Q12): the one silent notification is an awareness surface, not a counter. Its words come from
     * [shade], the last view computed from the SAME model as Home and Dio ([ShadeCoalescer], outside this lock). The held
     * count decides only whether it stands (Q8: gone when nothing is held and nothing needs awareness) and which items it
     * carries for relay confirmation; it is never shown (Q7). Swiping it away dismisses nothing; it returns when what it
     * carries changes (PM-4). [recompute] false = called with a fresh view, do not ask for another.
     */
    private suspend fun refreshDashboardLocked(pending: List<RiyoNotification> = emptyList(), recompute: Boolean = true) {
        val t0 = System.nanoTime()
        try { refreshDashboardBody(pending, recompute) } finally { runStats?.let { it.dashboardMs += msSince(t0); it.dashboardRuns++ } }
    }

    private suspend fun refreshDashboardBody(pending: List<RiyoNotification>, recompute: Boolean) {
        val m = nm ?: return
        if (recompute) requestShade()
        val active = runCatching { m.activeNotifications.toList() }.getOrDefault(emptyList())
        val alertsShowing = active.filter { it.tag?.startsWith(ALERT_PREFIX) == true }
        val alertedByPkg = alertsShowing.groupBy({ it.notification.extras.getString(EXTRA_PKG) }, { it.notification.extras.getString(EXTRA_SOURCE) })
        val ids = ArrayList<Long>()
        // S3 + S6: while a storage read has failed, nothing is read or marked for the relay; the summary carries no item and shows the shade view.
        val apps = if (readsFailed()) emptyList<com.riyo.app.domain.engine.DashboardApp>() else (repository.relayPostedPackages() + pending.map { it.packageName }).distinct().mapNotNull { p ->
            val alerted = alertedByPkg[p].orEmpty().toSet()
            val rest = waitingLocked(p, pending, active).filter { RelayBundle.source(it) !in alerted }
            if (rest.isEmpty()) return@mapNotNull null
            ids += rest.map { it.id }
            com.riyo.app.domain.engine.DashboardApp(p, rest.first().appName, rest.size)
        }
        val held = com.riyo.app.domain.engine.PullDashboard.of(apps, needYou = 0)?.waiting ?: 0
        var s = shade ?: NO_SHADE
        s = s.withoutExpiredMode(System.currentTimeMillis())          // A19-7(d): an expired mode is never shown as on
        if (s.tone == ShadeTone.CALM && calmStillTrue != null && !runCatching { calmStillTrue!!.invoke(s.basis) }.getOrDefault(false)) s = NO_SHADE
        if (!s.standsAlone && held == 0) { lastDashboard = null; m.cancel(DASHBOARD_TAG, ID); return }
        // Nothing changed: leave it as it is. Only the words of a still-showing notification may change on their own (a waiting
        // time ticking on); a swiped-away one returns only when what it stands for changes (PM-4).
        val key = DashKey(s.identityKey, s.textKey, held > 0, ids.toList(), apps.map { it.pkg to it.count })
        val prev = lastDashboard
        if (key == prev) return
        val onlyWords = prev != null && prev.identity == key.identity && prev.held == key.held && prev.ids == key.ids && prev.apps == key.apps
        lastDashboard = key
        if (onlyWords && active.none { it.tag == DASHBOARD_TAG }) return
        m.notify(DASHBOARD_TAG, ID, dashboard(s, ids, held))
    }

    /** A19: the mode was switched, changed or ended. The cached view may carry the old mode line: drop it and recompute at once. */
    fun contactsOnlyChanged() { shade = null; lastDashboard = null; requestShade(urgent = true) }

    /** [apps]: what waits per app, so a change in what is held brings back a swiped summary as before (PM-4). Never shown. */
    private data class DashKey(val identity: String, val text: String, val held: Boolean, val ids: List<Long>, val apps: List<Pair<String, Int>>)

    @Volatile private var lastDashboard: DashKey? = null
    /** The last shade view computed (null until the first run: the no-claim words are used meanwhile). */
    @Volatile internal var shade: ShadeView? = null

    private val coalescer = ShadeCoalescer(scope, { System.currentTimeMillis() }) {
        val v = shadeProvider?.invoke() ?: return@ShadeCoalescer       // last known good stays when nothing can be computed
        shade = v
        // S6: after a storage read failed, a summary already showing takes the storage words even when the settings can't say whether Pull mode is on.
        if (runCatching { repository.pullMode() }.getOrDefault(false) || (readsFailed() && dashboardShowing())) lock.withLock { refreshDashboardLocked(recompute = false) }
    }

    /** The one summary is in the shade now (asked only after a read failure; never a stored value). */
    private fun dashboardShowing(): Boolean = runCatching { nm?.activeNotifications?.any { it.tag == DASHBOARD_TAG } == true }.getOrDefault(false)

    /** Ask for a recompute of the shade view (coalesced; safe to call from anywhere, any number of times). */
    fun requestShade(urgent: Boolean = false) { if (shadeProvider != null) coalescer.request(urgent) }

    /** Drops a pending recompute (tests: a finished test's poster must not recount into the next test's shade). */
    internal fun cancelPendingShade() { coalescer.cancel() }

    /** The shade is showing a state Riyo's own recovery ends (blind, storage): a connect should refresh it without waiting for the floor. */
    fun shadeNeedsFastRefresh(): Boolean = shade?.tone.let { it == ShadeTone.BLIND || it == ShadeTone.STORAGE }

    /**
     * A14 section 2.5 / 2.6 and 0.57.2 Q2/Q10: the one quiet summary. PRIVATE; its lock-screen version has no name, no app and no
     * number. No app-icon row and no "All seen" button (Q9). Standard title/text with an inbox style, so it scales with the
     * system font.
     */
    private fun dashboard(v: ShadeView, ids: List<Long>, held: Int = 0): android.app.Notification {
        // A19-9: without the mode this is exactly the layout it always was; with it the mode line is the first line, and the lock-screen
        // version carries it too (no name, app, number or count). "N held in Riyo" is an expanded line only, from the same counter.
        val text = ShadeLayout.of(v, held)
        val public = NotificationCompat.Builder(context, CHANNEL_DASHBOARD).setSmallIcon(R.drawable.ic_tile_mode)
            .setContentTitle(text.publicTitle).setContentText(v.publicText).build()
        val open = if (v.tapOpensAccess) accessIntent()
        else PendingIntent.getActivity(context, DASHBOARD_TAG.hashCode(),
            Intent(context, MainActivity::class.java).setAction("riyo.dashboard").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(com.riyo.app.ui.LaunchRoute.EXTRA, com.riyo.app.ui.Routes.CENTRE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val style = NotificationCompat.InboxStyle().also { st ->
            if (v.modeLine != null) st.setBigContentTitle(text.expandedTitle)
            text.expandedLines.forEach { st.addLine(it) }
            if (v.moreExpanded > 0) st.setSummaryText(ShadeCopy.more(v.moreExpanded))
        }
        return NotificationCompat.Builder(context, CHANNEL_DASHBOARD)
            .setSmallIcon(R.drawable.ic_tile_mode)
            .setContentTitle(if (v.modeLine == null) v.headline else text.title)
            .setContentText(text.collapsedText)
            .setSubText(v.subText)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setAutoCancel(false)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setContentIntent(open)
            .addExtras(Bundle().apply { putLongArray(EXTRA_IDS, ids.toLongArray()) })
            .build()
    }

    /** Blind now (access off, disconnected): the tap goes to Android's notification access screen, where the user can fix it. */
    private fun accessIntent(): PendingIntent {
        val detail = if (android.os.Build.VERSION.SDK_INT >= 30) Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
            android.provider.Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, android.content.ComponentName(context, RiyoNotificationListener::class.java).flattenToString()) else null
        val intent = (detail ?: Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(context, DASHBOARD_TAG.hashCode() + 1, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /**
     * A14 §2.6 (V4:39, AD-13, AC-R5): every copy's lock-screen version is the app and a count, never a type line or a
     * reason. A copy is never less private than its original: if any original it carries was hidden on the lock screen
     * (VISIBILITY_SECRET, remembered in memory), or the copy already showing is, the copy is SECRET too.
     */
    private fun lockScreen(channel: String, appName: String, pkg: String, items: List<RiyoNotification>): android.app.Notification =
        NotificationCompat.Builder(context, channel).setSmallIcon(R.drawable.ic_tile_mode)
            .setContentTitle(appName).setContentText(RelayBundle.of(pkg, items)?.publicText ?: "").build()

    private fun visibility(items: List<RiyoNotification>, tag: String): Int {
        val secret = items.any { ActiveNotificationCache.isSecret(it.key) } || runCatching {
            nm?.activeNotifications?.any { it.tag == tag && it.notification.visibility == android.app.Notification.VISIBILITY_SECRET } == true
        }.getOrDefault(false)
        return if (secret) NotificationCompat.VISIBILITY_SECRET else NotificationCompat.VISIBILITY_PRIVATE
    }

    private fun alert(pkg: String, source: String, items: List<RiyoNotification>, silent: Boolean, update: Boolean): android.app.Notification {
        val latest = items.maxBy { it.postedAt }
        val count = items.size
        val chat = latest.conversation != null || latest.sender != null
        val what = if (chat) (if (count == 1) "1 new message" else "$count new messages") else PrivacyPresentationPolicy.kind(latest)
        val public = lockScreen(CHANNEL_ALERT, latest.appName, pkg, items)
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
            .setVisibility(visibility(items, alertTag(pkg, source)))
            .setPublicVersion(public)
            .setContentIntent(open(pkg, latest, "a:" + alertTag(pkg, source)))
            .setDeleteIntent(swiped(alertTag(pkg, source), pkg, items.map { it.id }))
            .addExtras(Bundle().apply { putString(EXTRA_SOURCE, source); putString(EXTRA_PKG, pkg); putLongArray(EXTRA_IDS, items.map { it.id }.toLongArray()) })
            .build()
    }

    private fun bundle(v: com.riyo.app.domain.engine.RelayBundleView, items: List<RiyoNotification>): android.app.Notification {
        val public = lockScreen(CHANNEL_BUNDLE, v.appName, v.pkg, items)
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
            .setVisibility(visibility(items, bundleTag(v.pkg)))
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
            .filter { it.packageName == ownPackage && it.tag?.let { t -> t.startsWith(ALERT_PREFIX) || t.startsWith(BUNDLE_PREFIX) || t == DASHBOARD_TAG } == true }
            .flatMap { it.notification.extras.getLongArray(EXTRA_IDS)?.toList().orEmpty() }.toSet()
        const val ALERT_PREFIX = "relay-alert:"
        const val BUNDLE_PREFIX = "relay-bundle:"
        /** Contract V4 Decision 1-A: the Pull mode dashboard (one, for every app). */
        const val CHANNEL_DASHBOARD = "riyo_dashboard_v1"
        const val DASHBOARD_TAG = "riyo-dashboard"
        /** Before the first shade view exists: no claim. */
        private val NO_SHADE = ShadeView(ShadeTone.NO_CLAIM, ShadeCopy.NO_CLAIM_HEADLINE, listOf(ShadeCopy.NO_CLAIM_LINE), 0, 0, null, null,
            ShadeCopy.NO_CLAIM_HEADLINE, "none", 0, tapOpensAccess = false, standsAlone = false)
        private const val HOUR = 3_600_000L
        private const val CONFIRM_TRIES = 10
        private const val CONFIRM_STEP_MS = 50L
        private fun chatId(pkg: String, source: String) = "$pkg:${source.hashCode()}"
        private fun alertTag(pkg: String, source: String) = ALERT_PREFIX + chatId(pkg, source)
        private fun bundleTag(pkg: String) = BUNDLE_PREFIX + pkg
    }
}

/** PM-11 "All seen" on the dashboard: what it counted is read in Riyo, so the counts go down. Items that arrived later stay. */
class DashboardSeenReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ids = intent.getLongArrayExtra(RelayPoster.EXTRA_IDS)?.toList().orEmpty()
        val pending = goAsync()
        val c = (context.applicationContext as RiyoApplication).container
        c.appScope.launch {
            try { c.repository.markAllSeen(ids); c.relay.refreshDashboard() } finally { pending.finish() }
        }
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

/**
 * OWNER-RELAY-EXPIRY-REFRESH-1015: one pending alarm at the next copy expiry, so an expired item leaves the shade on time
 * even when nothing else happens. RTC, not a wake-up: the shade is only seen when the phone is awake, and the alarm runs as
 * soon as it wakes. Same mechanism as [WidgetClock].
 */
object RelayExpiryClock {
    private const val REQUEST = 4410
    private const val WINDOW = 60_000L

    /**
     * P0 HOTFIX (0.56.3, RelayExpiryReceiver ANR storm): the next expiry alarm is never armed sooner than this floor from
     * now. [NotificationRepository.relayNextExpiry] returns `nextExpiry + 1`, which is at or just past now the instant an
     * item is expiring; and [represent] can run longer than the gap to the next expiry on a phone with many relayed rows,
     * so the alarm it re-arms is already due and AlarmManager fires it at once — a tight loop that ANRs the receiver every
     * few minutes. The floor guarantees at least [REARM_FLOOR_MS] between self-scheduled refreshes however far [represent]
     * falls behind, without changing WHICH copies are posted, kept or retired (that is [represent]'s own, unchanged logic)
     * or when an item expires. An already-expired row is still retired on the very next [represent] run (triggered by this
     * alarm or by any other event); the floor only bounds how often the refresh alarm may re-fire. The existing 60 s
     * [WINDOW] already lets an expired copy linger that long, so a 30 s floor is within the established tolerance.
     */
    const val REARM_FLOOR_MS = 30_000L

    /**
     * The instant to actually arm the alarm for a requested time [at], given [now]: never sooner than [now] +
     * [REARM_FLOOR_MS]. Null stays null (nothing to arm). Pure, so the floor is testable without AlarmManager.
     */
    fun flooredAt(at: Long?, now: Long): Long? = at?.let { maxOf(it, now + REARM_FLOOR_MS) }

    private fun intent(context: Context) = PendingIntent.getBroadcast(context, REQUEST, Intent(context, RelayExpiryReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Replace the schedule with one alarm at [at] (floored so it never re-fires immediately), or none when [at] is null. */
    fun schedule(context: Context, at: Long?, now: Long = System.currentTimeMillis()) {
        val am = context.getSystemService(android.app.AlarmManager::class.java) ?: return
        am.cancel(intent(context))
        val fire = flooredAt(at, now) ?: return
        am.setWindow(android.app.AlarmManager.RTC, fire, WINDOW, intent(context))
    }
}

/**
 * The expiry alarm: Riyo's copies and summary are shown again from what still waits (quietly), and the next alarm is set.
 * The system must never see a hung broadcast (24 Oct ANR storm): the work is bounded by [TIMEOUT_MS]; at the bound the
 * broadcast is finished, the work cancelled (its lock released), and a retry alarm armed so no refresh is lost. The refresh is
 * idempotent and quiet (onlyAlertOnce, silent summary), so a cancelled run followed by a fresh one posts nothing twice.
 */
class RelayExpiryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val c = (context.applicationContext as RiyoApplication).container
        // appScope is a never-cancelled SupervisorJob (not reachable today). Were it cancelled before this coroutine started,
        // neither the work nor its finally would run and finish() would not be called; the system's own broadcast limit would then apply.
        runBounded(c.appScope, TIMEOUT_MS, work = { if (c.storageUsable()) c.relay.represent(); succeeded() },      // S3: not while storage can't be read
            onTimeout = { timedOut(arm = { at -> runCatching { RelayExpiryClock.schedule(context, at) } }, log = { k -> PilotLog.event(k) }) },
            finish = { pending.finish() })
    }

    companion object {
        const val TIMEOUT_MS = 8_000L
        const val TIMEOUT_TAG = "relay_expiry_timeout"

        /** Consecutive timeouts since the last completed run. Memory only: a process restart starts again at the 30 s floor. */
        private val consecutive = java.util.concurrent.atomic.AtomicInteger()
        internal fun consecutiveTimeouts() = consecutive.get()
        internal fun resetBackoff() = consecutive.set(0)

        /** Re-arm delay after the n-th consecutive timeout: 30 s, then 2 min, then 5 min. */
        internal fun backoffMs(n: Int): Long = when { n <= 1 -> RelayExpiryClock.REARM_FLOOR_MS; n == 2 -> 120_000L; else -> 300_000L }

        /** A completed run ends the streak. */
        internal fun succeeded() = consecutive.set(0)

        /** A timeout: one content-free health-log tag (no payload) and a retry alarm further out each time. */
        internal fun timedOut(arm: (Long) -> Unit, log: (String) -> Unit, now: Long = System.currentTimeMillis()) {
            val n = consecutive.incrementAndGet()
            runCatching { log(TIMEOUT_TAG) }
            arm(now + backoffMs(n))
        }

        /**
         * Runs [work] on [scope]; [finish] is called exactly once, when the work ends (done, failed or cancelled) or at
         * [timeoutMs], whichever is first. On timeout [onTimeout] runs first (retry alarm), then [finish], then the work is
         * cancelled. Never throws.
         */
        internal fun runBounded(scope: kotlinx.coroutines.CoroutineScope, timeoutMs: Long, work: suspend () -> Unit,
                                onTimeout: () -> Unit, finish: () -> Unit): kotlinx.coroutines.Job {
            val done = java.util.concurrent.atomic.AtomicBoolean(false)
            fun finishOnce() { if (done.compareAndSet(false, true)) runCatching { finish() } }
            val job = scope.launch { try { work() } finally { finishOnce() } }
            val watchdog = scope.launch {
                kotlinx.coroutines.delay(timeoutMs)
                if (!done.get()) { runCatching { onTimeout() }; finishOnce(); job.cancel() }
            }
            job.invokeOnCompletion { watchdog.cancel() }
            return job
        }
    }
}
