package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.ShadeReaction

/*
 * THE NOTIFICATION CENTRE — one place for everything Riyo took out of your phone's shade (the relay), so nothing
 * it moved is ever out of reach, plus today's notifications and a search across everything Riyo keeps.
 *
 *   IN RIYO    moved out of the shade and not yet seen: grouped by app, newest first (the same items Riyo's own
 *              notifications carry, plus the quiet ones it didn't ping you about)
 *   TODAY      everything that arrived in the last 24 hours, newest first
 *   SEARCH     who, app, title or text, across everything stored (results show who and when; text only on open)
 */
data class CentreGroup(val pkg: String, val appName: String, val items: List<RiyoNotification>) {
    val latestAt: Long get() = items.maxOf { it.postedAt }
}

/**
 * @param today the newest [NotificationCentre.TODAY_MAX] of the last 24 hours (what the screen lists).
 * @param todayTotal everything stored in the last 24 hours, counted before that cap, so the screen never understates it.
 */
data class CentreView(val inRiyo: List<CentreGroup>, val today: List<RiyoNotification>, val todayTotal: Int = today.size) {
    val inRiyoCount: Int get() = inRiyo.sumOf { it.items.size }
    /** More arrived in the last 24 hours than the list shows. */
    val todayCapped: Boolean get() = todayTotal > today.size
}

object NotificationCentre {
    private const val DAY = 86_400_000L
    const val TODAY_MAX = 60
    const val RESULTS_MAX = 100

    /** Moved out of the shade by the relay, still open, not yet opened or seen. */
    fun waitingInRiyo(n: RiyoNotification, now: Long): Boolean =
        n.reaction == ShadeReaction.RELAYED_BY_RIYO && !n.isDemo && !n.isRead && AttentionLifecycle.effectiveState(n, now) == AttentionState.OPEN

    fun of(items: List<RiyoNotification>, now: Long): CentreView {
        val inRiyo = items.filter { waitingInRiyo(it, now) }.groupBy { it.packageName }
            .map { (pkg, list) -> CentreGroup(pkg, list.first().appName, list.sortedByDescending { it.postedAt }) }
            .sortedByDescending { it.latestAt }
        val lastDay = items.filter { now - it.postedAt in 0..DAY }
        val today = lastDay.sortedByDescending { it.postedAt }.take(TODAY_MAX)
        return CentreView(inRiyo, today, todayTotal = lastDay.size)
    }

    /** Search everything stored: who, app, title or text (the same matching as History). */
    fun search(items: List<RiyoNotification>, query: String, now: Long): List<RiyoNotification> =
        if (query.isBlank()) emptyList()
        else History.select(items, HistoryFilter.ALL, query, now).sortedByDescending { it.postedAt }.take(RESULTS_MAX)
}
