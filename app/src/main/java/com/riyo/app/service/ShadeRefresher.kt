package com.riyo.app.service

import android.content.Context
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.engine.Awareness
import com.riyo.app.domain.engine.AwarenessItem
import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.engine.ShadeSummary
import com.riyo.app.domain.engine.ShadeView
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.world.DioWorldModel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.ui.dio.DioSource
import kotlinx.coroutines.flow.first

/**
 * 0.57.2 shade: the notification's view, built from the SAME needs-you set as Home and Dio (the bands Home is built from,
 * [DioWorldModel.homeBands]) and the same visibility inputs as the widget ([summary]). It decides nothing of its own: no
 * classifier, no counting, no ordering.
 */
object ShadeRefresher {
    /** Pure: the view for one source of stored notifications and one visibility reading. */
    fun awareness(source: DioSource, isSecret: (RiyoNotification) -> Boolean = { false }): List<AwarenessItem> = computeFrom(source, isSecret).items

    /** Home's needs-you set AND the widget's glance counts from ONE pass over Home's bands (one planner run, one event link). */
    class Computed(val items: List<AwarenessItem>, val glance: com.riyo.app.domain.engine.GlanceSummary)

    fun computeFrom(source: DioSource, isSecret: (RiyoNotification) -> Boolean = { false }): Computed {
        val full = com.riyo.app.domain.engine.EventThreads.withSharedMemo { DioWorldModel.homeFull(source, source.now, source.zone) }
        val byId = source.all.associateBy { it.id }
        val now = source.now
        val items = Awareness.of(full.bands, { o -> DioWorldModel.leadOf(o)?.let(byId::get) }, source.prefs.hideNames, now, isSecret)
        // The glance counts exactly as GlanceSummary.of computes them (a test pins them equal), reusing Home's plan and live events.
        val inputs = com.riyo.app.domain.engine.AttentionInputs.of(source.all, now, source.prefs, source.reminders, source.rules)
        val plan = full.snap.plan
        val oldNeed = com.riyo.app.domain.engine.NeedsYou.count(plan, now, inputs.model)
        val waiting = (plan[com.riyo.app.domain.engine.AttentionBucket.NOW].size - oldNeed) + plan[com.riyo.app.domain.engine.AttentionBucket.TODAY].size +
            plan[com.riyo.app.domain.engine.AttentionBucket.LATER].size
        val held = source.all.count {
            !it.needsAttention && it.level.isFiltered && com.riyo.app.domain.engine.AttentionLifecycle.effectiveState(it, now) == com.riyo.app.domain.model.AttentionState.OPEN
        } + plan.heldBack.size
        val up = inputs.comingUp(source.all, now, source.zone)
        val glance = com.riyo.app.domain.engine.GlanceSummary(items.size, waiting, up.count { it.overdue || it.whenLine == "Today" }, held,
            full.ui.live.count { !it.done }, com.riyo.app.domain.engine.GlanceHealth.UNKNOWN)
        return Computed(items, glance)
    }

    fun view(source: DioSource, state: VisibilityState, holdBack: BlindPeriod?, storageProblem: Pair<String, String>?,
             isSecret: (RiyoNotification) -> Boolean = { false }): ShadeView {
        val items = awareness(source, isSecret)
        return ShadeSummary.of(items, state, holdBack, storageProblem, source.prefs.hideNames, source.now)
    }

    /**
     * 0.57.2 review: skip the recount when no input changed. [stamp] covers the stored inputs (a cheap aggregate), the visibility
     * reading, hide names, the mode and a 5-minute bucket (waiting-time ticks come only from the heartbeat). Not content.
     */
    class Memo {
        @Volatile private var stamp: String? = null
        @Volatile private var view: ShadeView? = null
        /** The last view when [now] stamp equals the last computed one, else null. */
        fun hit(now: String): ShadeView? = view?.takeIf { stamp == now }
        fun store(now: String, v: ShadeView) { stamp = now; view = v }
        fun clear() { stamp = null; view = null }
    }

    private val memo = Memo()
    /** Tests: forget the last computed view. */
    internal fun resetForTests() = memo.clear()

    /** [contactsOnly] (A19): the mode state's key, so a toggle recomputes. Empty (mode off) leaves the stamp exactly as it was. */
    fun stampOf(inputs: String, state: VisibilityState, holdBack: BlindPeriod?, storage: Boolean, hide: Boolean, mode: String, now: Long, contactsOnly: String = ""): String =
        listOf(inputs, state, holdBack?.id, holdBack?.end, storage, hide, mode, now / BUCKET_MS).joinToString("|") + if (contactsOnly.isEmpty()) "" else "|co=$contactsOnly"

    /** A19: a content-free key of the Contacts only state (off = ""), part of the stamp AND the basis a CALM view is trusted under. */
    fun modeKey(s: com.riyo.app.domain.engine.ContactsOnlyState): String = when (s) {
        com.riyo.app.domain.engine.ContactsOnlyState.Off -> ""
        is com.riyo.app.domain.engine.ContactsOnlyState.On -> "on:${s.untilAt}"
        is com.riyo.app.domain.engine.ContactsOnlyState.NotWorking -> "nw:${s.why.name}"
    }

    /** The stored inputs plus the mode: a view built under another mode state is not trusted (Phase 2C condition 1). Mode off = [inputs] unchanged. */
    fun basisOf(inputs: String, modeKey: String): String = if (modeKey.isEmpty()) inputs else "$inputs|co=$modeKey"

    /** The mode's state right now, from the stored setting, the clock and the live health. Reads fresh; cheap while the mode is off. */
    suspend fun modeNow(context: Context, state: VisibilityState? = null): com.riyo.app.domain.engine.ContactsOnlyState {
        val c = (context.applicationContext as RiyoApplication).container
        val now = System.currentTimeMillis()
        val cfg = runCatching { c.settings.current().contactsOnly }.getOrNull()
            ?: return if (contactsOnlyWasOn) com.riyo.app.domain.engine.ContactsOnlyState.NotWorking(com.riyo.app.domain.engine.ContactsOnly.Why.UNREADABLE) else com.riyo.app.domain.engine.ContactsOnlyState.Off
        contactsOnlyWasOn = cfg.isOn(now)
        if (!cfg.isOn(now)) return com.riyo.app.domain.engine.ContactsOnlyState.Off
        val prefs = c.settings.current()
        val vis = state ?: Visibility.state(paused = !prefs.processingEnabled || prefs.captureLocked,
            accessGranted = NotificationAccess.isGranted(context), connected = RiyoNotificationListener.connected,
            lastAliveAt = RiyoNotificationListener.lastAliveAt, now = now, reconciling = RiyoNotificationListener.reconciling.value,
            disconnectedSince = RiyoNotificationListener.disconnectedSince)
        val health = com.riyo.app.domain.engine.ContactsOnly.Health(relayOn = prefs.relayActive, notificationAccess = NotificationAccess.isGranted(context),
            watching = vis.observing, canNotify = c.relay.canNotify(), storageOk = c.storageUsable())   // S6: a read failure too
        return com.riyo.app.domain.engine.ContactsOnly.state(cfg, now, health)
    }

    /** The last good read said the mode was on (for the unreadable case, C-40). */
    @Volatile private var contactsOnlyWasOn = false

    const val BUCKET_MS = 5 * 60_000L

    /** True while the stored inputs are the ones [basis] was computed under (null = not tied to a stamp). Fails safe: unreadable = changed. */
    suspend fun inputsUnchanged(context: Context, basis: String?): Boolean {
        if (basis == null) return true
        val c = (context.applicationContext as RiyoApplication).container
        // A19: the basis also carries the mode state, so a toggle (or a mode that stopped working) never leaves a stale CALM view.
        return runCatching { basisOf(c.repository.inputStamp(System.currentTimeMillis()), modeKey(modeNow(context))) == basis }.getOrDefault(false)
    }

    /** What the poster re-checks every time it builds the notification: observed now AND the stored inputs unchanged since the view. */
    suspend fun calmStillTrue(context: Context, basis: String?): Boolean = fullyObservedNow(context) && inputsUnchanged(context, basis)

    /** Fully observed NOW, read fresh from the live state (the calm claim is never served from a cache). */
    suspend fun fullyObservedNow(context: Context): Boolean {
        val c = (context.applicationContext as RiyoApplication).container
        if (!c.storageUsable()) return false                          // S6: never calm while storage can't be opened or read
        val prefs = c.settings.current()
        val now = System.currentTimeMillis()
        val state = Visibility.state(paused = !prefs.processingEnabled || prefs.captureLocked,
            accessGranted = NotificationAccess.isGranted(context), connected = RiyoNotificationListener.connected,
            lastAliveAt = RiyoNotificationListener.lastAliveAt, now = now, reconciling = RiyoNotificationListener.reconciling.value,
            disconnectedSince = RiyoNotificationListener.disconnectedSince)
        return Visibility.fullyObservedNow(state, listOfNotNull(Visibility.holdBack(c.visibility.holdBackPeriods(now - 2 * 86_400_000L), now)), now)
    }

    /** S6: the storage state's view for a read failure. Only the Contacts only line is added, as the mode reads (it says "can't work" now). */
    private suspend fun readFailureView(context: Context): ShadeView {
        val mode = runCatching { modeNow(context) }.getOrDefault(com.riyo.app.domain.engine.ContactsOnlyState.Off)
        return ShadeSummary.of(emptyList(), VisibilityState.UNKNOWN, null, com.riyo.app.storageReadWords(), PrivacyPresentationPolicy.hideNames,
            System.currentTimeMillis(), mode, java.time.ZoneId.systemDefault())
    }

    /** Reads (the same reads the widget does) and builds the view; skips everything but a few aggregates when nothing changed. Called by the coalescer, outside the relay lock. */
    suspend fun compute(context: Context): ShadeView {
        val t0 = System.nanoTime()
        val c = (context.applicationContext as RiyoApplication).container
        // S6 (owner, 26 Nov 2026): after a storage read failed, the summary says so (W-1 and W-4 + W-5, PROPOSED on this surface),
        // reading nothing more from storage: never counts, calm or "nothing" from storage Riyo can't read.
        if (c.storageProblem == null && c.reads.problem.value != null) return readFailureView(context)
        val prefs = c.settings.current()
        val now = System.currentTimeMillis()
        PrivacyPresentationPolicy.hideNames = prefs.hideNames       // Decision 10, before any card is built (as Home does)
        val state = Visibility.state(paused = !prefs.processingEnabled || prefs.captureLocked,
            accessGranted = NotificationAccess.isGranted(context), connected = RiyoNotificationListener.connected,
            lastAliveAt = RiyoNotificationListener.lastAliveAt, now = now, reconciling = RiyoNotificationListener.reconciling.value,
            disconnectedSince = RiyoNotificationListener.disconnectedSince)
        val holdBack = Visibility.holdBack(c.visibility.holdBackPeriods(now - 2 * 86_400_000L), now)
        val storage = c.storageProblem?.let { com.riyo.app.storageWords(it.kind) }
        // A19: keep the allowed set fresh (off the main thread, outside the relay lock, at most every 15 minutes) and notice a revoked
        // contacts permission; only while the mode is on. Then the mode state is part of the stamp and of the basis.
        if (prefs.contactsOnly.isOn(now)) { c.allowed.noticeRevocation(); c.allowed.ensureFresh(prefs.allowedContacts, prefs.contactsOnly.includeStarred) }
        val mode = modeNow(context, state)
        val stamp = stampOf(c.repository.inputStamp(now), state, holdBack, storage != null, prefs.hideNames, prefs.mode.toString(), now, modeKey(mode))
        val t1 = System.nanoTime()
        memo.hit(stamp)?.let { PilotLog.event("shade_ms", "ms=${(t1 - t0) / 1_000_000} skipped=1 items=${it.itemCount}"); return it }
        // The needs-you set comes from the shared snapshot (also the widget's): computed once per input stamp, decoding only what the bands need.
        val (snap, fresh) = HomeSnapshot.get(context)
        val t2 = System.nanoTime()
        val v0 = ShadeSummary.of(snap.items, state, holdBack, storage, prefs.hideNames, now, mode, java.time.ZoneId.systemDefault())
        val v = v0.copy(basis = basisOf(snap.inputs, modeKey(mode)))
        memo.store(stamp, v)
        // Numbers only (never content): total, stamp, load, bands, rows decoded of rows stored, items; fresh=0 = the widget had already computed it.
        PilotLog.event("shade_ms", "ms=${(System.nanoTime() - t0) / 1_000_000} skipped=0 fresh=${if (fresh) 1 else 0} stampMs=${(t1 - t0) / 1_000_000} " +
            "snapMs=${(t2 - t1) / 1_000_000} loadMs=${snap.loadMs} bandsMs=${snap.bandsMs} rows=${snap.decoded} stored=${snap.stored} items=${v.itemCount}")
        return v
    }
}
