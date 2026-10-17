package com.riyo.app.domain.engine

import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.RiyoNotification
import java.time.ZoneId

/*
 * RIYO CENTRE MODEL (task DIO-RC-UX-001; owner-approved plan RIYO_CENTRE_IMPLEMENTATION_PLAN_2026-10-17.md and the owner's
 * two clarifications of 17 Oct). THE CONTRACT BETWEEN THE TWO BUILD STREAMS: change it only with Master.
 *
 * The Centre is DIO's notification surface: APP -> notifications -> notification detail. It is NOT an intelligence dashboard.
 *  - SCOPE (O1): comprehensive. Every stored notification within the retention window (default 7 days, SettingsRepository
 *    retentionDays) from apps Riyo collects (not demo rows). Seen notifications STAY in the Centre (they are only counted as
 *    seen); History remains the long-term archive.
 *  - SEEN: marking seen = existing Riyo semantics (NotificationRepository.markOpened / markAllSeen, plus reactedToRelay for
 *    rows the relay is holding). It deletes nothing, teaches nothing (Decision 3) and does not touch Android's shade.
 *  - NEED AWARENESS (O2): NO new scoring or ranking. It consumes only the Attention Engine's existing output:
 *    the item is still open (AttentionLifecycle.effectiveState == OPEN) and its stored PriorityLevel.needsAttention.
 *  - CATEGORY: RiyoNotification.category (already override-aware). The ten canonical Categories only; Other only when non-empty.
 *  - PRIVACY: collapsed rows show only PrivacyPresentationPolicy.identity / kind / time. Nothing here carries title/body text
 *    to a collapsed surface (items keep the full RiyoNotification because the DETAIL route loads by id; screens must not print
 *    title/text in lists).
 */
data class CentreApp(
    val pkg: String,
    val appName: String,
    /** All stored notifications of this app in the window. */
    val total: Int,
    /** Not yet seen. */
    val unseen: Int,
    /** Open and flagged by the Attention Engine (needsAttention). */
    val needAwareness: Int,
    val latestAt: Long,
    /** Newest first. */
    val ids: List<Long>,
    val unseenIds: List<Long>,
)

/** One canonical category with its totals and the apps that have notifications in it (counts restricted to this category). */
data class CentreCategoryEntry(
    val category: Category,
    val total: Int,
    val unseen: Int,
    val apps: List<CentreApp>,
)

/** Facts only, no scores. */
data class CentreDashboard(
    val total: Int,
    val unseen: Int,
    val appCount: Int,
    val categoryCount: Int,
    val needAwareness: Int,
)

data class CentreData(
    /** Ordered by latest notification, newest first. */
    val apps: List<CentreApp>,
    /** In Category.entries order; categories with no notifications are omitted. */
    val categories: List<CentreCategoryEntry>,
    val dashboard: CentreDashboard,
    /** Every item in the window, newest first. */
    val items: List<RiyoNotification>,
    val retentionDays: Int,
) {
    companion object {
        val EMPTY = CentreData(emptyList(), emptyList(), CentreDashboard(0, 0, 0, 0, 0), emptyList(), 7)
    }
}

enum class CentreFilter { ALL, UNSEEN, NEED_AWARENESS }

/** A day heading and its items (for the app page): "Today", "Yesterday", or a date. Items newest first. */
data class CentreDayGroup(val label: String, val items: List<RiyoNotification>)

/**
 * STREAM R1 OWNS THIS (stub on the base branch). Pure and deterministic: no clock, no I/O, no Android types
 * (the zone and "now" are arguments).
 */
object CentreModel {
    /** Builds the Centre from the stored notifications. */
    fun of(items: List<RiyoNotification>, now: Long, retentionDays: Int): CentreData = CentreData.EMPTY

    /** Seen in Riyo: read, opened, or retired from the relay (same facts markOpened/markAllSeen/reactedToRelay write). */
    fun isSeen(n: RiyoNotification): Boolean = false

    /** The Attention Engine's own verdict, nothing new. */
    fun needsAwareness(n: RiyoNotification, now: Long): Boolean = false

    /** One app's notifications (optionally limited to a category and a filter), newest first. */
    fun notificationsOf(data: CentreData, pkg: String, category: Category? = null, filter: CentreFilter = CentreFilter.ALL, now: Long = 0L): List<RiyoNotification> = emptyList()

    /** Groups newest-first items under Today / Yesterday / "17 Oct" headings in [zone]. */
    fun dayGroups(items: List<RiyoNotification>, now: Long, zone: ZoneId): List<CentreDayGroup> = emptyList()

    /** Search inside the Centre window: app name, who, title or text (same matching as History.select). Results newest first, capped. */
    fun search(data: CentreData, query: String, now: Long): List<RiyoNotification> = emptyList()
}
