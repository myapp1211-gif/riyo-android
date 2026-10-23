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
    fun awareness(source: DioSource, isSecret: (RiyoNotification) -> Boolean = { false }): List<AwarenessItem> {
        val bands = DioWorldModel.homeBands(source, source.now, source.zone)
        val byId = source.all.associateBy { it.id }
        return Awareness.of(bands, { o -> DioWorldModel.leadOf(o)?.let(byId::get) }, source.prefs.hideNames, source.now, isSecret)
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

    fun stampOf(inputs: String, state: VisibilityState, holdBack: BlindPeriod?, storage: Boolean, hide: Boolean, mode: String, now: Long): String =
        listOf(inputs, state, holdBack?.id, holdBack?.end, storage, hide, mode, now / BUCKET_MS).joinToString("|")

    const val BUCKET_MS = 5 * 60_000L

    /** Reads (the same reads the widget does) and builds the view; skips everything but a few aggregates when nothing changed. Called by the coalescer, outside the relay lock. */
    suspend fun compute(context: Context): ShadeView {
        val t0 = System.nanoTime()
        val c = (context.applicationContext as RiyoApplication).container
        val prefs = c.settings.current()
        val now = System.currentTimeMillis()
        PrivacyPresentationPolicy.hideNames = prefs.hideNames       // Decision 10, before any card is built (as Home does)
        val state = Visibility.state(paused = !prefs.processingEnabled || prefs.captureLocked,
            accessGranted = NotificationAccess.isGranted(context), connected = RiyoNotificationListener.connected,
            lastAliveAt = RiyoNotificationListener.lastAliveAt, now = now, reconciling = RiyoNotificationListener.reconciling.value,
            disconnectedSince = RiyoNotificationListener.disconnectedSince)
        val holdBack = Visibility.holdBack(c.visibility.periods(now - 2 * 86_400_000L), now)
        val storage = c.storageProblem?.let { com.riyo.app.storageWords(it.kind) }
        val stamp = stampOf(c.repository.inputStamp(), state, holdBack, storage != null, prefs.hideNames, prefs.mode.toString(), now)
        memo.hit(stamp)?.let { PilotLog.event("shade_ms", "ms=${(System.nanoTime() - t0) / 1_000_000} skipped=1 items=${it.itemCount}"); return it }
        val source = DioSource(c.repository.observeAll().first(), SpaceCatalog(c.repository.observeCustomSpaces().first()), now,
            c.repository.observeRules().first(), prefs, c.repository.observeReminders().first())
        return view(source, state, holdBack, storage) { n -> ActiveNotificationCache.isSecret(n.key) }.also {
            memo.store(stamp, it)
            // Numbers only: how long the recount took and how many rows / items it handled. Never content.
            PilotLog.event("shade_ms", "ms=${(System.nanoTime() - t0) / 1_000_000} skipped=0 rows=${source.all.size} items=${it.itemCount}")
        }
    }
}
