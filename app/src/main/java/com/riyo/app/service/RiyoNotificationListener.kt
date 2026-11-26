package com.riyo.app.service

import android.app.Notification
import android.content.pm.ApplicationInfo
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.riyo.app.domain.engine.GroupSummaries
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.behaviour.HoldPolicy
import com.riyo.app.domain.behaviour.HoldProtection
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RawNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Collections

/**
 * Captures notifications after the user grants access in system settings.
 *
 * What Android allows a listener to do (and what Riyo does):
 *  - read notifications as they are posted, plus those still in the shade at connect time
 *  - learn *why* a notification left the shade (tapped, swiped, cleared by its app) → an ordinary
 *    item leaves Attention once its notification is gone (inferred HANDLED); a tap or swipe also teaches
 *  - dismiss a notification (opt-in "auto-clear noise")
 *
 * What Android does NOT allow (so Riyo does not pretend to):
 *  - read notifications posted before access was granted and already dismissed
 *  - stop the original app's sound/vibration: by the time a listener is called, the
 *    alert has already fired (only Do-Not-Disturb policy access can pre-empt alerts)
 *  - modify another app's notification content
 *  - see content the app redacted, or OTP content that Android 15+ may hide from
 *    untrusted listeners
 */
class RiyoNotificationListener : NotificationListenerService() {

    // A failed catch-up or capture step (storage unavailable, for example) is logged and contained, never an uncaught
    // failure: the same policy as the app scope. Without it, a failing database write (the catch-up's retention) escaped.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, e ->
        android.util.Log.w("Riyo", "Notification listener task failed", e)
    })
    private val container get() = (application as RiyoApplication).container

    // Keys Riyo itself removed (tidied or relayed) live in [OwnRemovals], shared and time-limited, so a removal Android
    // delivers twice is still attributed to Riyo.
    private var seenWatch: kotlinx.coroutines.Job? = null
    private var heartbeat: kotlinx.coroutines.Job? = null

    /** Decision 9: a persisted sign of life while bound, so a silent stop is found later as an unobserved interval. */
    private fun heartbeat() = scope.launch {
        while (true) {
            evidence()
            // Phase 2A: queued evidence work (and units deferred to a window's end) never waits for the next notification.
            // A permission change Android did not report while Riyo was asleep is still found within one heartbeat.
            if (container.storageProblem == null) runCatching { container.evidence.checkPermissions(); container.evidence.processDue() }
            // PM-12: the Pull mode dashboard drops what expired or was seen elsewhere (it re-posts only when a count changes).
            if (container.storageUsable()) runCatching { container.relay.refreshDashboard() }      // S3: not while storage can't be read
            kotlinx.coroutines.delay(com.riyo.app.domain.engine.Visibility.HEARTBEAT_MS)
        }
    }

    /**
     * A sign of life. If Riyo had none for longer than the contract's staleness limit, the gap is recorded (unexplained,
     * never healthy) and what is in the shade now is reconciled: anything still showing that Riyo missed is captured
     * (dedupe makes this idempotent). Notifications removed during the gap can't be known, and nothing claims they were.
     */
    internal suspend fun evidence() {
        val now = System.currentTimeMillis()
        lastAliveAt = now
        // M-1 (owner, 26 Nov 2026): while storage can't be read (or opened) capture is paused, so no sign of life is saved. The
        // saved one stays at the last before the pause. M-1 R2: the pause itself is the open period from the failure time
        // (VisibilityRepository.onStorageReadFailed), which the next good start closes.
        if (!container.storageUsable()) return
        val gap = runCatching { container.visibility.alive(now) }.getOrNull()
        val slept = container.visibility.takeSleepWake()
        if (gap == null) { if (slept > 0L) sleepReconcile(slept); return }          // a recorded gap reconciles below; never both
        val active = runCatching { activeNotifications }.getOrNull().orEmpty().filter { it.packageName != packageName }
        val inGap = active.count { it.postTime in gap.start..now }
        active.forEach { runCatching { handle(it) } }
        PilotLog.event("gap_reconciled", "${(now - gap.start) / 60_000L}m shade=${active.size} postedInGap=$inGap")   // counts only
    }

    /**
     * 0.57.2 safety net: a long suspend in this live process records no gap, so the shade is re-read once here (the same
     * idempotent read the gap path does), at most once per wake and once per 10 minutes, never while paused/locked or
     * without access. Records no gap; one content-free line (minutes only).
     */
    internal suspend fun sleepReconcile(suspendedMs: Long, nowElapsed: Long = android.os.SystemClock.elapsedRealtime()) {
        val st = runCatching { container.settings.current() }.getOrNull() ?: return
        val paused = com.riyo.app.domain.engine.CaptureClassifier.isPaused(st.processingEnabled, st.captureLocked)
        if (!com.riyo.app.domain.engine.SleepReconcile.due(suspendedMs, nowElapsed, lastSleepReconcile, paused, NotificationAccess.isGranted(this))) return
        val active = runCatching { activeNotifications }.getOrNull() ?: return      // read failed: nothing re-read, nothing claimed
        lastSleepReconcile = nowElapsed
        active.filter { it.packageName != packageName }.forEach { runCatching { handle(it) } }
        LivenessLog.sleepReconcile(suspendedMs / 60_000L, LivenessLog.processAgeMs())
        PilotLog.event("sleep_reconcile", "${suspendedMs / 60_000L}m shade=${active.size}")   // counts only
    }
    private var lastSleepReconcile: Long? = null

    override fun onListenerConnected() {
        super.onListenerConnected()
        ingestHold.reset()
        LiveDeliveries.connected()
        connected = true
        disconnectedSince = null
        live = java.lang.ref.WeakReference(this)
        PilotLog.event("listener_connected")
        RebindControl.connected()      // 0.57.2: a successful connect ends any rebind back-off
        runCatching { container.relay.requestShade(urgent = container.relay.shadeNeedsFastRefresh()) }      // 0.57.2 shade: the blind state may have ended (coalesced, never per notification)
        // Device precondition for A14 §2.2(b): which redaction mechanism works on this phone (one word; no content).
        runCatching { PilotLog.event("redaction_signal", com.riyo.app.domain.engine.RedactionSignal.mechanism(sensitiveFlagReadable(), redactionPlaceholders()?.first)) }
        seenWatch?.cancel(); seenWatch = watchSeenInApp(); registerScreenOn()
        Log.i(TAG, "Listener connected")
        val connectedAt = System.currentTimeMillis()
        // Android can report the connection twice in a row (seen on the OnePlus 13R): one catch-up at a time, the latest
        // wins. Cancelling is safe because every step is idempotent (dedupe, recovery on marks before this connection).
        catchUp?.cancel()
        catchUp = scope.launch {
            // Decision 9: the listener is confirmed bound. Close the unobserved interval (or record the one Riyo slept through).
            runCatching { TrustNotice.cancelCheck(this@RiyoNotificationListener); TrustNotice.cancelPosted(this@RiyoNotificationListener); container.visibility.onConnected() }
            // D-8 (OWNER-D8-1017): the first confirmed connect marks where the observable timeline begins (write-once, no polling).
            markObservingSince(connectedAt)
            lastAliveAt = System.currentTimeMillis()
            heartbeat?.cancel(); heartbeat = heartbeat()          // only after the gap was measured from the old sign of life
            reconcileShade(connectedAt)
            _reconciling.value = false
        }
    }

    /**
     * D-8 (OWNER-D8-1017): records, once, when Riyo first began watching notifications: the first moment the listener is
     * connected AND capture is running (not paused: [com.riyo.app.domain.engine.CaptureClassifier.isPaused], the expression
     * Visibility.state uses). A connect while paused by the user or locked before setup finishes observes nothing, so it does
     * not count; setup completion calls this through [reconcileNow]. Write-once in SettingsRepository; no polling.
     */
    private suspend fun markObservingSince(at: Long) {
        runCatching {
            val st = container.settings.current()
            val paused = com.riyo.app.domain.engine.CaptureClassifier.isPaused(st.processingEnabled, st.captureLocked)
            if (!paused) container.settings.recordObservingSince(at)
            RebindWatchdog.sync(applicationContext, paused, force = true)     // 0.57.2: bound again -> the watchdog is (re)armed unless paused/locked
        }
    }

    /**
     * Setup finished after an erase or a first install (approved option A, 2026-10-04): capture is allowed again, so
     * what is in the shade now goes through the same catch-up as a reconnect. Only what Android still shows is read;
     * nothing already removed is reconstructed. Replaces a running catch-up (every step is idempotent).
     */
    internal fun reconcileNow(): kotlinx.coroutines.Job {
        catchUp?.cancel()
        return scope.launch {
            markObservingSince(System.currentTimeMillis())
            reconcileShade(System.currentTimeMillis())
            _reconciling.value = false
        }.also { catchUp = it }
    }

    /**
     * The one catch-up of the shade, used on connect and after setup: relay recovery for marks made before [since],
     * then every active notification through [handle] (ingest dedupes by key and content; the relay never re-posts an
     * instance it already presented), then the shade tidy.
     */
    private suspend fun reconcileShade(since: Long) {
        val connectedAt = since
        run {
            container.retention.run()
            if (container.storageProblem == null) runCatching { container.evidence.runRetention() }
            // Riyo stopped between marking, posting and confirming a relay (Decision 1). An original may go only if Riyo's
            // relay carrying that exact item is showing now; otherwise it is restored and stays. This runs before the
            // backfill, on a fresh read, and judges only marks left by the previous run (session 6: a relay the backfill
            // made was restored against an older read).
            // MC-1 start-up reconciliation (OWNER-INTEGRATE-2-1012 (5)): a mark without a confirmed copy is undone while the
            // original still shows, and becomes RELAY_REMOVED (never re-posted) once the original is gone. The recovery's
            // cancel runs only while the health gate holds; otherwise the duplicate (copy + original) stays, never a loss.
            runCatching {
                val shade = activeNotifications.orEmpty()
                val r = container.repository.relayRecovery(shade.filter { it.packageName != packageName }.map { it.key },
                    RelayPoster.presentedIds(shade.toList(), packageName), markedBefore = connectedAt)
                container.relay.startupReconciled()
                if (r.clear.isNotEmpty()) {
                    val blocks = com.riyo.app.domain.engine.RelayHealth.blocks(relayHealth(rowReadBack = true, canNotify = container.relay.canNotify()))
                    if (blocks.isEmpty()) takeAway(r.clear) else PilotLog.event("relay_recovery_held", blocks.first().name)
                }
                if (r.restored.isNotEmpty()) PilotLog.event("relay_restored", r.restored.size.toString())
                if (r.removed.isNotEmpty()) PilotLog.event("relay_removed_at_start", r.removed.size.toString())
            }
            // Backfill whatever is currently in the shade (dedupe makes this idempotent).
            val active = runCatching { activeNotifications }.getOrNull().orEmpty()
            val started = System.currentTimeMillis()
            val steps = LongArray(9)
            val tidyRows = CatchUpTidy(container.repository, active.minOfOrNull { it.postTime } ?: System.currentTimeMillis())
            active.forEach { handle(it, steps = steps, catchUp = tidyRows) }
            // Device sessions 6–10: this took 2–5 min. Counts and durations only, to find out why before changing it.
            PilotLog.event("backfill", "${active.size} in ${(System.currentTimeMillis() - started) / 1000}s")
            PilotLog.event("backfill_steps", listOf("read", "ingest", "relay", "window", "rows", "link", "decide", "dismiss", "hold")
                .zip(steps.toList()).joinToString(" ") { (k, ns) -> "$k=${ns / 1_000_000}ms" } +
                " windowLoads=${tidyRows.loads} windowRows=${tidyRows.rows}")
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        connected = false
        disconnectedSince = System.currentTimeMillis()
        live = null
        seenWatch?.cancel(); seenWatch = null; unregisterScreenOn()
        heartbeat?.cancel(); heartbeat = null
        // Decision 9: an unobserved interval starts now (never inferred from silence). The 30-minute check is scheduled.
        val ctx = applicationContext
        runCatching { (application as RiyoApplication).container.appScope.launch {
            val p = (application as RiyoApplication).container.visibility.onDisconnected()
            TrustNotice.scheduleCheck(ctx, p.start)
        } }
        PilotLog.event("listener_disconnected")
        // 0.57.2 shade: show the blind-now action now, and again once 10 minutes unobserved make it a prompt (the heartbeat stops with the binding).
        runCatching { (application as RiyoApplication).container.let { c -> c.appScope.launch { c.relay.requestShade(urgent = true); kotlinx.coroutines.delay(com.riyo.app.domain.engine.Visibility.NOTICE_AFTER_MS + 5_000L); c.relay.requestShade(urgent = true) } } }
        // 0.57.2: ask Android to bind again at once (guarded: access still granted, capture not paused, back-off in RebindControl).
        runCatching { (application as RiyoApplication).container.appScope.launch { rebindIfWarranted(ctx) } }
        ActiveNotificationCache.clear()
        Log.i(TAG, "Listener disconnected")
    }

    /**
     * 0.57.2 "keep Riyo watching": Android unbound the listener without Riyo's doing (access revoked, system housekeeping).
     * If Riyo should still be watching, ask to be bound again; never when access is gone or capture is paused/locked
     * (erase locks capture). Content-free log lines only; gap measurement is untouched.
     */
    private suspend fun rebindIfWarranted(ctx: android.content.Context) {
        val st = runCatching { container.settings.current() }.getOrNull() ?: return
        val why = com.riyo.app.domain.engine.RebindPolicy.refusal(NotificationAccess.isGranted(ctx), st.processingEnabled, st.captureLocked)
        if (why != null) return
        if (RebindControl.rebindOnDisconnect) RebindControl.request(ctx, "disconnected")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn ?: return
        // Posted again under the same key: whatever Riyo removed before, this one is new and its removal is not Riyo's.
        // Riyo's own notifications are excluded: Riyo does not tidy or relay them.
        // A summary is the exception (re-review, residual risk 3): an app re-posting it while Riyo is cancelling it must not
        // erase Riyo's mark, or Riyo's own cancel would read as the app's clear and take its items off Home. A summary is never
        // stored, so a stale mark can only make a later swipe of the group record nothing (the items stay visible).
        // F-R3: a summary posted well after Riyo's mark (beyond the grace) is a new message group: the mark goes.
        if (notification.packageName != packageName) {
            if ((notification.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0) OwnRemovals.repostedAt(notification.key, notification.postTime)
            else OwnRemovals.summaryRepostedAt(notification.key, notification.postTime)
        }
        // MC-5 rehearsal D3: after an upgrade Android can hold two bindings to this listener and deliver every post twice. The
        // same post (same key and post time) delivered again within moments is handled once; one content-free line per
        // connection records that it happened. Review N2: if the two deliveries read different text (D4: one binding may read it
        // redacted), one more content-free line per connection says so; the first delivery still wins.
        val extras = notification.notification.extras
        val fp = LiveDeliveries.fingerprint(extras?.getCharSequence(Notification.EXTRA_TITLE), extras?.getCharSequence(Notification.EXTRA_TEXT))
        val delivery = LiveDeliveries.check(notification.key, notification.postTime, System.currentTimeMillis(), fp)
        if (delivery != LiveDeliveries.Delivery.FIRST) {
            if (LiveDeliveries.reportOnce()) PilotLog.event("post_delivered_twice")
            if (delivery == LiveDeliveries.Delivery.DUPLICATE_TEXT_DIFFERS && LiveDeliveries.reportTextDiffersOnce()) PilotLog.event("post_delivered_twice_text_differs")
            return
        }
        scope.launch {
            // A callback is evidence of life too (at most once a minute).
            if (System.currentTimeMillis() - (lastAliveAt ?: 0L) > EVIDENCE_EVERY_MS) runCatching { evidence() }
            handle(notification, live = true)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?, rankingMap: RankingMap?, reason: Int) {
        val removed = sbn ?: return
        ActiveNotificationCache.remove(removed.key)
        runCatching { container.repository.forgetCapturePost(removed.key) }   // S1: a later post under this key is a new post
        val own = OwnRemovals.of(removed.key)
        if (own == OwnRemovals.By.RELAY) return
        // Riyo's own relay was tapped (it opened the source directly): the items it carried were opened via relay (Decision 2).
        if (removed.packageName == packageName) {
            if (reason == REASON_CLICK && removed.tag?.let { it.startsWith(RelayPoster.ALERT_PREFIX) || it.startsWith(RelayPoster.BUNDLE_PREFIX) } == true) {
                val pkg = removed.notification.extras.getString(RelayPoster.EXTRA_PKG)
                val ids = removed.notification.extras.getLongArray(RelayPoster.EXTRA_IDS)?.toList().orEmpty()
                if (pkg != null) scope.launch { runCatching { container.repository.reactedToRelay(pkg, ids, com.riyo.app.domain.model.ShadeReaction.OPENED) } }
            }
            return
        }
        // Riyo tidied it (switch on): recorded as Riyo's, never as you handling it, never an event finishing.
        if (own == OwnRemovals.By.TIDY) {
            // F2: Riyo cancelled a summary it found empty. An item Android takes with it (posted in that same moment, phone E7)
            // is not your clear: remembered so that item is recorded as nothing at all.
            if ((removed.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) GroupRemovals.summaryRemoved(removed.groupKey, removed.packageName, GroupRemovals.BY_RIYO)
            scope.launch { runCatching { container.repository.recordSourceRemoved(removed.key, com.riyo.app.domain.model.ShadeReaction.CLEARED_BY_RIYO) } }
            return
        }
        // OWNER-P0-ANSWERS-2-1012 (1): a summary of another app left (by you, its app or another listener; never Riyo's own,
        // returned above): its items follow in the same moment with REASON_GROUP_SUMMARY_CANCELED and take this reason.
        if ((removed.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0 && reason != REASON_GROUP_SUMMARY_CANCELED &&
            com.riyo.app.domain.engine.SourceRemoval.observe(reason) != null) GroupRemovals.summaryRemoved(removed.groupKey, removed.packageName, reason)
        // Tapped, swiped, cleared in bulk, or cleared by its app once you saw the chat there. Snoozed
        // (Riyo's own holds come back), timed out, uninstalled...: says nothing about you, ignored.
        val summaryReason = if (reason == REASON_GROUP_SUMMARY_CANCELED) GroupRemovals.reasonFor(removed.groupKey, removed.packageName) else null
        // F2: taken out with Riyo's own summary cancel. Nothing is recorded: it never "left the shade" by you, so the relay
        // may still deliver it (it would otherwise be lost: no copy, no original). Counts only, never content.
        if (summaryReason == GroupRemovals.BY_RIYO) { PilotLog.event("group_child_riyo"); return }
        val seen = if (reason == REASON_GROUP_SUMMARY_CANCELED)
            com.riyo.app.domain.engine.SourceRemoval.observeGroupChild(summaryReason)
        else com.riyo.app.domain.engine.SourceRemoval.observe(reason) ?: return
        // Only a tap on the item itself teaches (Decision 2); a tap on its group is recorded as opened but teaches nothing.
        val teach = reason == REASON_CLICK
        scope.launch { runCatching { container.repository.recordSourceRemoved(removed.key, seen, removed.postTime, teach) } }
    }

    override fun onDestroy() {
        if (live?.get() === this) live = null
        unregisterScreenOn()
        scope.cancel()
        super.onDestroy()
    }

    /** Riyo's own dismissal: remembered so the removal callback is recorded as Riyo's. */
    private fun dismiss(keys: Collection<String>) {
        val at = System.currentTimeMillis()
        keys.forEach { k -> OwnRemovals.mark(k, OwnRemovals.By.TIDY); runCatching { cancelNotification(k) }.onFailure { OwnRemovals.unmark(k) }.onSuccess { tidied(k, at) } }
        // The app's summary ("N new messages") would stay behind on its own: take it too once no message is left under it.
        val orphans = summariesLeft(keys.toSet(), keys.mapNotNull { GroupSummaries.pkgOf(it) }.toSet())
        orphans.forEach { k -> OwnRemovals.mark(k, OwnRemovals.By.TIDY); runCatching { cancelNotification(k) }.onFailure { OwnRemovals.unmark(k) } }
        PilotLog.event("shade_tidied", (keys.size + orphans.size).toString())
    }

    /**
     * NOTE 2 (Phase 2 review, 2026-10-12): Riyo's tidy is also recorded in storage, not only in [OwnRemovals] (in memory, 2
     * minutes), so a removal callback that comes later, or after a restart, is never read as the app's clear. The relay's
     * own mark is already stored before it cancels ([NotificationRepository.markRelayed]).
     */
    private fun tidied(key: String, at: Long) {
        scope.launch { runCatching { container.repository.recordRiyoTidied(key, at) } }
    }


    /**
     * RIYO RELAY (docs/RIYO_RELAY_ALGORITHM.md §4; MC-1, Contract V4 Decision 1): decide → health gate → post Riyo's own
     * notification carrying this item → confirm the copy carries it → mark → only then take the original away. If any
     * step fails, nothing is marked and the original stays (never a loss). True = the original was relayed.
     */
    private suspend fun relay(sbn: StatusBarNotification, id: Long): Boolean {
        val repo = container.repository
        if (!repo.relayCovers(sbn.packageName)) return false
        val poster = container.relay
        val canNotify = poster.canNotify()
        val note = sbn.notification
        val flags = note?.flags ?: 0
        val (n, decision) = repo.relayDecision(id, note?.category, sbn.isOngoing, canNotify, poster::limits,
            nonClearable = (flags and Notification.FLAG_NO_CLEAR) != 0,
            foregroundService = (flags and Notification.FLAG_FOREGROUND_SERVICE) != 0,
            // A14 §2.2(c): the buttons, read here and passed on; never stored.
            actions = note?.actions.orEmpty().map { a ->
                com.riyo.app.domain.engine.RelayAction(a.title?.toString().orEmpty(),
                    if (android.os.Build.VERSION.SDK_INT >= 28) a.semanticAction else 0, !a.remoteInputs.isNullOrEmpty())
            },
            contentHidden = contentHidden(sbn),
            media = isMedia(note), progress = hasProgress(note),
            callStyle = note?.extras?.containsKey("android.callType") == true,
            fullScreenIntent = note?.fullScreenIntent != null) ?: return false
        PilotLog.event("relay", decision.kind.name)                       // the kind only, never content
        if (decision.kind == com.riyo.app.domain.engine.RelayKind.KEEP_ON_PHONE) {
            // MC-5 rehearsal D2: every KEEP says which signed A14 clause kept it, as a fixed code ("2.2a_code"); never content.
            PilotLog.event("relay_keep", decision.clause.ifBlank { "unspecified" })
            return false
        }
        // You already tapped, swiped or cleared it (it can happen before Riyo got here): never deliver it again.
        if (repo.leftShade(sbn.key)) { PilotLog.event("relay_skipped", "left_shade"); return false }
        // MC-1 health gate: an original is taken away only while Riyo can vouch for it. Otherwise it stays on the phone.
        val blocks = com.riyo.app.domain.engine.RelayHealth.blocks(relayHealth(rowReadBack = repo.get(id)?.key == sbn.key, canNotify = canNotify))
        if (blocks.isNotEmpty()) { PilotLog.event("relay_held", blocks.first().name); return false }
        sbn.notification.contentIntent?.let { ActiveNotificationCache.retain(sbn.key, it) }
        // Post first: the copy is built with this item; the mark is made only once the copy is confirmed to carry it.
        var marked = emptyList<Long>()
        val alreadyRelayed = decision.kind == com.riyo.app.domain.engine.RelayKind.ALREADY_RELAYED
        var keptWhy: String? = null
        val posted = runCatching {
            // A19-6: an ALERT for someone the user chose in Contacts only does not count against the hourly limit.
            poster.deliver(n, decision.kind, kept = { keptWhy = it }, countsTowardHourly = decision.clause != com.riyo.app.domain.engine.RelayPolicy.CLAUSE_CONTACTS_ALLOWED) {
                marked = repo.markRelayed(sbn.key, alert = decision.kind == com.riyo.app.domain.engine.RelayKind.ALERT)
                marked.isNotEmpty() || alreadyRelayed
            }
        }.getOrDefault(false)
        PilotLog.event(if (posted) "relay_posted" else "relay_kept", decision.kind.name)          // outcome only, never content
        // MC-5 rehearsal D1: which step kept the original (a fixed word from the poster: not_presentable, not_confirmed, ...).
        if (!posted) keptWhy?.let { PilotLog.event("relay_kept_why", it) }
        if (!posted) { if (marked.isNotEmpty()) repo.unmarkRelayed(marked); return false }
        seenNudge.trySend(Unit)                                         // a copy now waits: the seen-check may speed up
        takeAway(listOf(sbn.key))
        return true
    }

    /**
     * A14 §2.2(b): Android 15+ replaces redacted words and button labels with its own strings, in the phone's language;
     * Riyo compares with those strings as the system has them now ([com.riyo.app.domain.engine.RedactionSignal]).
     * Nothing is stored.
     */
    private fun contentHidden(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification ?: return true
        val e = n.extras
        val texts = listOfNotNull(e?.getCharSequence(Notification.EXTRA_TITLE), e?.getCharSequence(Notification.EXTRA_TEXT),
            e?.getCharSequence(Notification.EXTRA_BIG_TEXT)).map { it.toString() }
        val labels = n.actions.orEmpty().mapNotNull { it.title?.toString() }
        val p = redactionPlaceholders()
        return com.riyo.app.domain.engine.RedactionSignal.hidden(android.os.Build.VERSION.SDK_INT, sensitiveFlag(sbn), p?.first, p?.second, texts, labels)
    }

    /** A14 §2.2(d), Phase 2 C3: media (a media session, or the MediaStyle templates), playing or paused. */
    private fun isMedia(n: Notification?): Boolean {
        val e = n?.extras ?: return false
        val template = e.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        return e.containsKey(Notification.EXTRA_MEDIA_SESSION) || template.endsWith("\$MediaStyle") || template.endsWith("\$DecoratedMediaCustomViewStyle")
    }

    /** A14 §2.2(d), Phase 2 C3: a progress or download bar, whatever its category. */
    private fun hasProgress(n: Notification?): Boolean {
        val e = n?.extras ?: return false
        return e.getInt(Notification.EXTRA_PROGRESS_MAX, 0) > 0 || e.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
    }

    /** Device precondition: whether `Ranking.hasSensitiveContent()` can be called here (content-free; reads no notification). */
    private fun sensitiveFlagReadable(): Boolean =
        android.os.Build.VERSION.SDK_INT >= com.riyo.app.domain.engine.RedactionSignal.REDACTING_SDK &&
            runCatching { Ranking::class.java.getMethod("hasSensitiveContent"); true }.getOrDefault(false)

    /**
     * Android 15+: the ranking's `hasSensitiveContent()`. It is not in the public SDK stubs Riyo compiles against (android-35,
     * android-37), so it is looked up at run time; null when Android doesn't offer it to Riyo (then the strings decide).
     */
    private fun sensitiveFlag(sbn: StatusBarNotification): Boolean? {
        if (android.os.Build.VERSION.SDK_INT < com.riyo.app.domain.engine.RedactionSignal.REDACTING_SDK) return null
        return runCatching {
            val r = Ranking()
            if (currentRanking?.getRanking(sbn.key, r) != true) return null
            Ranking::class.java.getMethod("hasSensitiveContent").invoke(r) as? Boolean
        }.getOrNull()
    }

    /**
     * The system's own redaction strings in the current language (cached per language): (message strings, action-label
     * strings); null when the message string can't be read.
     */
    private fun redactionPlaceholders(): Pair<Set<String>, Set<String>>? {
        val locale = android.content.res.Resources.getSystem().configuration.locales[0]?.toLanguageTag()
        placeholderCache?.let { (l, v) -> if (l == locale) return v }
        return readPlaceholders().also { placeholderCache = locale to it }
    }
    @Volatile private var placeholderCache: Pair<String?, Pair<Set<String>, Set<String>>?>? = null

    private fun readPlaceholders(): Pair<Set<String>, Set<String>>? = runCatching {
        val res = android.content.res.Resources.getSystem()
        fun read(name: String): String? {
            @Suppress("DiscouragedApi") val id = res.getIdentifier(name, "string", "android")
            return if (id == 0) null else res.getString(id)
        }
        val message = read("redacted_notification_message") ?: return@runCatching null
        setOf(message) to setOfNotNull(read("redacted_notification_action_title"))
    }.getOrNull()

    /** MC-1 health gate, S1: a failed save holds relays until three saves land and read back (or the next connect). */
    private val ingestHold = com.riyo.app.domain.engine.IngestHold()

    /** Content-free pilot lines when relays are held or released by a save failure (S1). */
    private fun ingestHoldChanged(change: com.riyo.app.domain.engine.IngestHold.Change?) {
        when (change) {
            com.riyo.app.domain.engine.IngestHold.Change.HELD -> PilotLog.event("relay_hold", "ingest_failed")
            com.riyo.app.domain.engine.IngestHold.Change.RELEASED -> PilotLog.event("relay_release", "saves_ok=${com.riyo.app.domain.engine.IngestHold.RELEASE_AFTER}")
            null -> Unit
        }
    }

    /** The facts the MC-1 health gate judges ([com.riyo.app.domain.engine.RelayHealth]). */
    private suspend fun relayHealth(rowReadBack: Boolean, canNotify: Boolean): com.riyo.app.domain.engine.RelayHealth.Input {
        val s = container.settings.current()
        val visibility = com.riyo.app.domain.engine.Visibility.state(paused = !s.processingEnabled || s.captureLocked,
            accessGranted = NotificationAccess.isGranted(this), connected = connected, lastAliveAt = lastAliveAt,
            now = System.currentTimeMillis(), reconciling = reconciling.value, disconnectedSince = disconnectedSince)
        return com.riyo.app.domain.engine.RelayHealth.Input(listenerConnected = connected == true, visibility = visibility,
            storageHealthy = container.storageUsable(), ingestHeld = ingestHold.holding,      // S3: a failed storage read holds relays too
            rowReadBack = rowReadBack, canNotify = canNotify)
    }

    /** Tests only: a failed save since the last connect (the health gate then keeps originals on the phone). */
    internal fun ingestFailedForTests() { ingestHoldChanged(ingestHold.failed()) }

    /** Wakes the seen-check early: a relay copy was posted, or the screen came on (OWNER-P0-ANSWERS-2-1012 (2)). */
    private val seenNudge = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)
    private val screenOn = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) { seenNudge.trySend(Unit) }
    }
    private var screenOnRegistered = false

    /**
     * §5 S2 without waiting for the next notification: while the screen is on, usage access is granted and something
     * relayed still waits, Riyo checks every [SeenWatch.FAST_MS] whether you left an app, so leaving it clears its relay
     * copy within seconds ([SeenWatch]). Otherwise no usage is read.
     */
    private fun watchSeenInApp() = scope.launch {
        val power = getSystemService(android.os.PowerManager::class.java)
        val watch = SeenWatch(
            interactive = { power?.isInteractive == true },
            access = { container.behaviour.hasAccess() },
            newestCopyAt = { container.repository.newestRelayWaitingAt() },
            leftBetween = { from, to -> container.behaviour.appLeftBetween(from, to) },
            clearSeen = {
                container.behaviour.collectIfDue(SeenWatch.FAST_MS - 1_000L)
                val now = System.currentTimeMillis()
                container.repository.reconcileSeenInApp(container.behaviour.sessions(now - 2 * 86_400_000L, now), now)
            },
        )
        while (true) {
            val wait = runCatching { watch.step() }.getOrDefault(SeenWatch.IDLE_MS)
            kotlinx.coroutines.withTimeoutOrNull(wait) { seenNudge.receive() }
        }
    }

    private fun registerScreenOn() {
        if (screenOnRegistered) return
        screenOnRegistered = runCatching {
            androidx.core.content.ContextCompat.registerReceiver(this, screenOn, android.content.IntentFilter(Intent.ACTION_SCREEN_ON),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        }.isSuccess
    }

    private fun unregisterScreenOn() {
        if (screenOnRegistered) runCatching { unregisterReceiver(screenOn) }
        screenOnRegistered = false
    }

    /** Take relayed originals out of the shade (already recorded as RELAYED_BY_RIYO), and any summary left empty. */
    private fun takeAway(keys: List<String>) {
        keys.forEach { k -> OwnRemovals.mark(k, OwnRemovals.By.RELAY); runCatching { cancelNotification(k) }.onFailure { OwnRemovals.unmark(k) } }
        val orphans = summariesLeft(keys.toSet(), keys.mapNotNull { GroupSummaries.pkgOf(it) }.toSet())
        if (orphans.isNotEmpty()) dismiss(orphans)
    }

    /** Summaries of [pkgs] with no message left under them once [removing] is gone. Identity only. */
    private fun summariesLeft(removing: Set<String>, pkgs: Set<String>): List<String> {
        if (pkgs.isEmpty()) return emptyList()
        val active = runCatching { activeNotifications }.getOrNull() ?: return emptyList()
        return GroupSummaries.orphans(active.map {
            GroupSummaries.Shade(it.key, it.packageName, it.groupKey, (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0)
        }, removing, pkgs)
    }

    /** [live] = a new post (counted for validation); false = the reconnect backfill (not re-counted). */
    private suspend fun handle(sbn: StatusBarNotification, live: Boolean = false, steps: LongArray? = null, catchUp: CatchUpTidy? = null) {
        var mark = System.nanoTime()
        fun lap(i: Int) { if (steps != null) { val t = System.nanoTime(); steps[i] += t - mark; mark = t } }
        val raw = if (shouldCapture(sbn)) toRaw(sbn) else null
        lap(0)
        if (raw == null) {
            // A summary re-posted by an app you send straight to Riyo, with no message left under it: it goes too.
            if ((sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0 && runCatching { container.repository.relayCovers(sbn.packageName) }.getOrDefault(false))
                summariesLeft(emptySet(), setOf(sbn.packageName)).takeIf { it.isNotEmpty() }?.let { dismiss(it) }
            // S1: a live post skipped here is tallied by class (Don't collect: "Ignored by policy" only). Backfill: nothing.
            if (live && sbn.packageName != packageName) runCatching {
                val verdict = container.repository.recordSkippedPost(sbn.packageName, sbn.key, sbn.postTime, packageName) { captureInput(sbn) }
                // A14 §2.11: one more update of an ongoing channel, counted in memory only (package + channel id + time; no content).
                if (verdict.ignoreReason == null && com.riyo.app.domain.engine.NoisyChannelGuide.isOngoingKind(sbn.isOngoing, sbn.notification.flags) &&
                    com.riyo.app.domain.engine.NoisyChannelGuide.isCountable(verdict.captureClass))
                    sbn.notification.channelId?.let { OngoingChannelCounts.record(sbn.packageName, it, System.currentTimeMillis()) }
            }
            return
        }

        sbn.notification.contentIntent?.let { ActiveNotificationCache.put(sbn.key, it) }
        if (originalIsSecret(sbn)) ActiveNotificationCache.markSecret(sbn.key)
        // Does this app still ping? (Its importance, from Android's ranking.) Shown for apps sent straight to Riyo.
        runCatching {
            val r = Ranking()
            if (currentRanking?.getRanking(sbn.key, r) == true) AppLoudness.record(sbn.packageName, r.importance >= android.app.NotificationManager.IMPORTANCE_DEFAULT)
        }

        // Behaviour: Riyo is awake anyway, so catch up on usage (at most every 30 min; nothing if it's off).
        if (live) runCatching {
            container.behaviour.collectIfDue()
            // Riyo-only apps: anything you already saw in the app leaves Attention.
            val now = System.currentTimeMillis()
            container.repository.reconcileSeenInApp(container.behaviour.sessions(now - 2 * 86_400_000L, now), now)
        }

        val result = runCatching { container.repository.ingest(raw, live) }
            .onFailure { e ->
                Log.w(TAG, "Ingest failed for ${sbn.packageName}", e)
                // Completeness (F2): count the failed attempt outside the encrypted database (often what failed) and
                // log only the error's type: no content, app or key. A cancelled catch-up is not a failure.
                if (e !is kotlinx.coroutines.CancellationException) {
                    ingestHoldChanged(ingestHold.failed())
                    runCatching { container.settings.recordIngestFailure() }
                    PilotLog.event("ingest_failed", e.javaClass.simpleName)
                }
            }
            .getOrNull() ?: return
        // S1: while relays are held by a failed save, each save that reads back counts towards the release.
        if (ingestHold.holding) ingestHoldChanged(
            if (runCatching { container.repository.get(result.id)?.key == sbn.key }.getOrDefault(false)) ingestHold.succeeded() else ingestHold.failed())
        lap(1)
        val relayed = runCatching { relay(sbn, result.id) }.onFailure { e ->
            Log.w(TAG, "Relay failed", e)
            // OWNER-MC1-FLAKE-DATEFIX-1015 (2): a failed relay step is visible in diagnostics, content-free (the error's type
            // only: no content, app or key), as ingest_failed. The original stays on the phone. A cancelled catch-up is not one.
            if (e !is kotlinx.coroutines.CancellationException) PilotLog.event("relay_failed", failureType(e))
        }.getOrDefault(false)
        lap(2)

        // Tidy the shade (only with the user's switch on): this one if Riyo is done with it, and the earlier
        // notifications of an event it just finished. Protected and uncertain ones always stay.
        // The catch-up shares one load of the stored rows; a new row or a relay (which changes reactions) reloads it.
        val window = catchUp?.let { c -> runCatching { c.windowFor(result.id, relayed) }.getOrNull() }
        lap(3)
        val inside = if (steps != null) LongArray(3) else null
        val tidy = runCatching { container.repository.tidyKeysFor(result.id, sbn.notification?.category, window, inside) }.getOrDefault(emptyList())
            .filter { !relayed || it != sbn.key }
        if (steps != null && inside != null) { for (i in 0..2) steps[4 + i] += inside[i]; mark = System.nanoTime() }
        if (tidy.isNotEmpty()) dismiss(tidy)
        lap(7)
        if (!relayed && sbn.key !in tidy) runCatching {
            val held = holdIfApproved(sbn, result.id, result.level)
            if (!held) flowGuard(sbn, result.id, result.level)
        }
        lap(8)
    }

    /**
     * Phase 3C: during an experiment the user approved (and only with "Riyo may hold notifications"
     * on), a new notification Riyo rated Low or Noise is snoozed until the window ends; Android shows
     * it again then. Protected items (calls, alarms, codes, money, security, pinned) are never held.
     * Android has already played its sound by now: this keeps the shade calm, it doesn't silence.
     */
    private suspend fun holdIfApproved(sbn: StatusBarNotification, id: Long, level: PriorityLevel): Boolean {
        val change = container.change
        if (change.holding.isEmpty()) return false
        val n = container.repository.get(id) ?: return false
        val allowed = container.settings.current().behaviour.allowHold
        val protected = HoldProtection.isProtected(n, sbn.notification?.category)
        val now = System.currentTimeMillis()
        val ms = HoldPolicy.holdFor(level, protected, allowed, change.holding, now, java.time.ZoneId.systemDefault()) ?: return false
        val experiment = change.holding.firstOrNull { e ->
            val t = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault())
            e.holdsAt(t.toLocalDate(), t.hour)
        } ?: return false
        snoozeNotification(sbn.key, ms)
        change.countHeld(experiment.id)
        return true
    }

    /**
     * Phase 5D, FLOW GUARD (only when the user turned it on, and with Usage access): while the user has
     * been in one app for a while with the screen on, a new Low/Noise notification from ANOTHER app
     * is moved out of the shade for [FLOW_HOLD_MS]; Android shows it again then. Protected items are
     * never held. Android already played its sound: this keeps the shade calm, it doesn't silence.
     */
    private suspend fun flowGuard(sbn: StatusBarNotification, id: Long, level: PriorityLevel) {
        if (!level.isFiltered || !container.settings.current().flowGuard || !container.behaviour.hasAccess()) return
        val n = container.repository.get(id) ?: return
        val usm = getSystemService(android.app.usage.UsageStatsManager::class.java) ?: return
        val now = System.currentTimeMillis()
        val events = ArrayList<com.riyo.app.domain.engine.FlowEvent>()
        runCatching {
            val q = usm.queryEvents(now - 2 * 3_600_000L, now)
            val e = android.app.usage.UsageEvents.Event()
            while (q.hasNextEvent()) { q.getNextEvent(e); events += com.riyo.app.domain.engine.FlowEvent(e.timeStamp, e.eventType, e.packageName ?: "") }
        }
        val launcher = runCatching {
            packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName
        }.getOrNull()
        val ignore = setOfNotNull(packageName, launcher, "com.android.systemui")
        val stretch = com.riyo.app.domain.engine.FlowDetector.stretch(events, now, ignore)
        val protected = HoldProtection.isProtected(n, sbn.notification?.category)
        if (!com.riyo.app.domain.engine.FlowDetector.shouldHold(stretch?.first, sbn.packageName, true, protected)) return
        snoozeNotification(sbn.key, FLOW_HOLD_MS)
        container.settings.countFlowHeld(java.time.LocalDate.now().toString())
    }

    private fun shouldCapture(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification ?: return false
        if (sbn.packageName == packageName) return false
        if (sbn.isOngoing) return false                                   // music, calls, downloads
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return false // "3 new messages" wrapper
        if (n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0) return false
        if (n.category in IGNORED_CATEGORIES) return false
        return true
    }

    /** A14 §2.6: the original is hidden on the lock screen (its own visibility, or the channel's / user's override). */
    private fun originalIsSecret(sbn: StatusBarNotification): Boolean {
        if (sbn.notification.visibility == Notification.VISIBILITY_SECRET) return true
        if (android.os.Build.VERSION.SDK_INT < 31) return false
        val r = Ranking()
        return runCatching { currentRanking?.getRanking(sbn.key, r) == true && r.lockscreenVisibilityOverride == Notification.VISIBILITY_SECRET }.getOrDefault(false)
    }

    /** Tests only: one post through [handle], awaited ([live] false = the reconnect backfill). */
    internal suspend fun handleForTests(sbn: StatusBarNotification, live: Boolean) = handle(sbn, live)

    /** Tests only (S1 equivalence): whether today's listener hands [sbn] to ingest. Reads; changes nothing. */
    internal fun capturedTodayForTests(sbn: StatusBarNotification): Boolean = shouldCapture(sbn) && toRaw(sbn) != null

    /** What a notification says, read the same way for capture ([toRaw]) and for the S1 tally of skipped posts. */
    private class ReadText(val title: String, val text: String, val subText: String?, val sender: String?, val isGroup: Boolean, val messageAt: Long?)

    private fun readText(sbn: StatusBarNotification): ReadText {
        val n = sbn.notification
        val extras = n.extras
        var title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        var text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty().trim()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()

        // Chat apps: use the latest message and its real sender rather than "2 new messages".
        var sender: String? = null
        var isGroup = false
        var messageAt: Long? = null
        runCatching { NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n) }.getOrNull()?.let { style ->
            val last = style.messages.lastOrNull()
            isGroup = style.isGroupConversation
            sender = last?.person?.name?.toString()
            messageAt = last?.timestamp?.takeIf { it > 0 }
            last?.text?.toString()?.takeIf { it.isNotBlank() }?.let { text = it }
            if (isGroup) style.conversationTitle?.toString()?.let { title = it }
        }
        // DIO V1 P6: a listed pseudo-person (WhatsApp "Mentioned you") with a "<name>: " prefix stands for that member.
        PseudoSenders.resolve(sbn.packageName, sender, text).let { sender = it.sender; text = it.text }
        if (sender == null && n.category == Notification.CATEGORY_MESSAGE && title.isNotBlank()) sender = title
        // DIO V1, E3 (owner, 2026-10-08): a call notification whose title is the person ("Dad · Missed voice call") joins that
        // person's thread in the same app. Notification evidence only: no call log, no new permission. When the title is the
        // call wording itself ("Missed voice call"), nothing is a sender and the row stays on its own.
        if (sender == null && (n.category == Notification.CATEGORY_CALL || n.category == "missed_call") &&
            title.isNotBlank() && !com.riyo.app.domain.engine.RelayPolicy.isCallWording(title)) sender = title
        return ReadText(title, text, subText, sender, isGroup, messageAt)
    }

    /** S1: the classified fields of a post the listener skipped (in memory only; nothing here is stored). */
    private fun captureInput(sbn: StatusBarNotification): com.riyo.app.domain.engine.CaptureInput {
        val n = sbn.notification
        val r = readText(sbn)
        val appInfo: ApplicationInfo? = runCatching { packageManager.getApplicationInfo(sbn.packageName, 0) }.getOrNull()
        return com.riyo.app.domain.engine.CaptureInput(
            packageName = sbn.packageName, isOngoing = sbn.isOngoing, flags = n.flags, category = n.category,
            title = r.title, text = r.text, appName = AppIdentityResolver.label(this, sbn.packageName), sender = r.sender,
            isGroupConversation = r.isGroup, appCategoryHint = appInfo?.category ?: -1, postedAt = sbn.postTime,
        )
    }

    private fun toRaw(sbn: StatusBarNotification): RawNotification? {
        val n = sbn.notification
        val r = readText(sbn)
        val title = r.title
        val text = r.text
        val subText = r.subText
        val sender = r.sender
        val isGroup = r.isGroup
        val messageAt = r.messageAt
        if (title.isBlank() && text.isBlank()) return null

        val appInfo: ApplicationInfo? = runCatching { packageManager.getApplicationInfo(sbn.packageName, 0) }.getOrNull()
        val appName = AppIdentityResolver.label(this, sbn.packageName)

        return RawNotification(
            key = sbn.key,
            packageName = sbn.packageName,
            appName = appName,
            title = title,
            text = text,
            subText = subText,
            sender = sender,
            isGroupConversation = isGroup,
            androidCategory = n.category,
            appCategoryHint = appInfo?.category ?: -1,
            postedAt = sbn.postTime,
            messageAt = messageAt,
        )
    }

    companion object {
        private const val TAG = "RiyoListener"
        /** Flow Guard holds for this long; Android shows the notification again then. */
        private const val FLOW_HOLD_MS = 25 * 60_000L
        private const val EVIDENCE_EVERY_MS = 60_000L
        /** Whether Android has this listener connected right now (null = not reported yet in this process). */
        @Volatile var connected: Boolean? = null
            private set(value) { field = value; _link.value = value }
        private val _reconciling = kotlinx.coroutines.flow.MutableStateFlow(false)
        /**
         * True from the moment setup unlocks capture until the shade has been read once (approved option A): until then
         * Riyo has not seen what is in the shade, so it may not say "Nothing needs you" (Invariant 1).
         */
        val reconciling: kotlinx.coroutines.flow.StateFlow<Boolean> = _reconciling

        /** Before capture is unlocked by setup: Home must wait for the first read of the shade. */
        fun beginSetupReconcile() { _reconciling.value = true }

        /**
         * After capture is unlocked by setup: read the shade now if Android has the listener connected. If it is not
         * connected yet, the catch-up in [onListenerConnected] does the same read when it connects and clears the flag.
         */
        fun runSetupReconcile(): kotlinx.coroutines.Job? = live?.get()?.takeIf { connected == true }?.reconcileNow()

        /** relay_failed's content-free detail: the error's class name, or "Unknown" for an anonymous class. */
        internal fun failureType(e: Throwable): String = e.javaClass.simpleName.ifBlank { "Unknown" }

        /** Tests only. */
        internal fun setReconcilingForTests(on: Boolean) { _reconciling.value = on }
        internal fun runningCatchUpForTests(): kotlinx.coroutines.Job? = catchUp

        /** The running reconnect catch-up, process-wide (a second connect replaces it). */
        @Volatile private var catchUp: kotlinx.coroutines.Job? = null
        private val _link = kotlinx.coroutines.flow.MutableStateFlow<Boolean?>(null)
        /** [connected], observable: a screen that stays open learns the moment access is lost or comes back. */
        val link: kotlinx.coroutines.flow.StateFlow<Boolean?> = _link
        /** The last confirmed sign of life in this process (Decision 9); null = none yet. */
        @Volatile var lastAliveAt: Long? = null
            private set
        /** When Android last unbound the listener in this process (null = bound, or not unbound in this process). A18: a short unbind asks for nothing. */
        @Volatile var disconnectedSince: Long? = null
            private set

        /** Tests only: Robolectric never binds a listener. */
        internal fun markObservedForTests(on: Boolean?, at: Long? = System.currentTimeMillis(), disconnectedAt: Long? = null) { connected = on; lastAliveAt = at; disconnectedSince = disconnectedAt }
        /** The running listener (Android creates it; Riyo never does). */
        @Volatile private var live: java.lang.ref.WeakReference<RiyoNotificationListener>? = null

        /** Take these notifications out of the shade, through the running listener. Nothing happens if it isn't connected. */
        fun tidy(keys: Collection<String>) { live?.get()?.dismiss(keys) }
        /** You just sent [pkg] (null: every app) to Riyo: what it already has in the shade goes through the relay too (Riyo tells you first). */
        fun adopt(pkg: String?) { live?.get()?.let { l -> l.scope.launch { runCatching { l.activeNotifications }.getOrNull().orEmpty().filter { pkg == null || it.packageName == pkg }.forEach { l.handle(it) } } } }
        private val IGNORED_CATEGORIES = setOf(
            Notification.CATEGORY_TRANSPORT,
            Notification.CATEGORY_PROGRESS,
            Notification.CATEGORY_SERVICE,
            Notification.CATEGORY_SYSTEM,
        )
    }
}

/**
 * One reconnect catch-up's view of the stored rows the shade tidy reads (device session 9: re-reading the last 7 days
 * for every shade item took 120 of 147 s). Reloaded whenever the catch-up stores a new row or relays one, so each tidy
 * decision sees the same rows it would have read itself.
 */
internal class CatchUpTidy(private val repository: com.riyo.app.data.repository.NotificationRepository, private val oldestPostedAt: Long) {
    private var window: com.riyo.app.data.repository.NotificationRepository.TidyWindow? = null
    /** Diagnostics: how many times the window was loaded, and how many rows the last load held. */
    var loads = 0; private set
    var rows = 0; private set
    suspend fun windowFor(id: Long, changed: Boolean): com.riyo.app.data.repository.NotificationRepository.TidyWindow {
        val w = window
        if (w != null && !changed && w.covers(id, Long.MAX_VALUE)) return w
        return repository.tidyWindow(oldestPostedAt).also { window = it; loads++; rows = it.rows.size }
    }
}

/**
 * DIO V1 P6 (owner OWNER-DIO-CASE4-FIX, OWNER-P6-AUTH, 2026-10-09; device Case 4). Some chat apps post a group mention with a
 * pseudo-person as the MessagingStyle sender and the real member as a "<name>: " prefix of the message text. Only when the
 * person name is on the closed list for that app AND the text starts with "<name>: ", the member becomes the sender and
 * the prefix is removed from the stored text. Nothing else is inferred; identity (KNOWN) is still decided later from this
 * sender by the contact lookup and the user's rules. Additions to [LABELS] only with device evidence (app, locale, date).
 */
internal object PseudoSenders {
    /** Closed list, per app. "\uD83D\uDCE3 Mentioned you": WhatsApp Business, Android 16, en-IN, observed 2026-10-09. */
    val LABELS: Map<String, Set<String>> = mapOf(
        "com.whatsapp" to setOf("\uD83D\uDCE3 Mentioned you"),
        "com.whatsapp.w4b" to setOf("\uD83D\uDCE3 Mentioned you"),
    )
    /** "<name>: <message>": a name without a colon or line break, one colon, one space, a non-empty message. */
    private val PREFIX = Regex("^([^:\n]+): (.+)$", RegexOption.DOT_MATCHES_ALL)

    data class Resolved(val sender: String?, val text: String)

    fun resolve(packageName: String, sender: String?, text: String): Resolved {
        if (sender == null || sender !in LABELS[packageName].orEmpty()) return Resolved(sender, text)
        val m = PREFIX.matchEntire(text) ?: return Resolved(sender, text)
        val name = m.groupValues[1]
        if (name.isBlank() || name != name.trim()) return Resolved(sender, text)
        return Resolved(name, m.groupValues[2])
    }
}
