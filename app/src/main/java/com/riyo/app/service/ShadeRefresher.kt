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

    /** Reads once (the same reads the widget does) and builds the view. Called by the coalescer, outside the relay lock. */
    suspend fun compute(context: Context): ShadeView {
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
        val source = DioSource(c.repository.observeAll().first(), SpaceCatalog(c.repository.observeCustomSpaces().first()), now,
            c.repository.observeRules().first(), prefs, c.repository.observeReminders().first())
        return view(source, state, holdBack, storage) { n -> ActiveNotificationCache.isSecret(n.key) }
    }
}
