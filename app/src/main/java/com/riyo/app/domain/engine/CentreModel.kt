package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.ShadeReaction
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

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
 * Pure and deterministic: no clock, no I/O, no Android types (the zone and "now" are arguments).
 *
 * SEEN RULE (the facts the repository writes): [RiyoNotification.isRead] (markOpened and markAllSeen write isRead = 1) OR
 * shadeReaction in {OPENED, RELAY_DISMISSED, SEEN_IN_APP} (reactedToRelay writes OPENED or RELAY_DISMISSED via markSeenById,
 * which does NOT set isRead; reconcileSeenInApp writes SEEN_IN_APP). Other reactions (DISMISSED, CLEARED_*, RELAYED_BY_RIYO,
 * NONE) are not "seen": Android's own shade events say nothing about Riyo's Centre.
 */
object CentreModel {
    private const val DAY = 86_400_000L
    private val SEEN_REACTIONS = setOf(ShadeReaction.OPENED, ShadeReaction.RELAY_DISMISSED, ShadeReaction.SEEN_IN_APP)
    private val NEWEST_FIRST = compareByDescending<RiyoNotification> { it.postedAt }.thenByDescending { it.id }

    /** Builds the Centre from the stored notifications: not demo, posted within [retentionDays] of [now]. */
    fun of(items: List<RiyoNotification>, now: Long, retentionDays: Int): CentreData {
        val from = now - retentionDays.toLong() * DAY
        val inWindow = items.filter { !it.isDemo && it.postedAt >= from }.sortedWith(NEWEST_FIRST)
        val apps = appsOf(inWindow, now)
        val categories = Category.entries.mapNotNull { cat ->
            val subset = inWindow.filter { it.category == cat }
            if (subset.isEmpty()) null
            else CentreCategoryEntry(cat, subset.size, subset.count { !isSeen(it) }, appsOf(subset, now))
        }
        val dashboard = CentreDashboard(
            total = inWindow.size,
            unseen = inWindow.count { !isSeen(it) },
            appCount = apps.size,
            categoryCount = categories.size,
            needAwareness = inWindow.count { needsAwareness(it, now) },
        )
        return CentreData(apps, categories, dashboard, inWindow, retentionDays)
    }

    /** [sorted] is newest first. */
    private fun appsOf(sorted: List<RiyoNotification>, now: Long): List<CentreApp> =
        sorted.groupBy { it.packageName }.map { (pkg, list) ->
            val unseen = list.filter { !isSeen(it) }
            CentreApp(
                pkg = pkg,
                appName = list.first().appName,
                total = list.size,
                unseen = unseen.size,
                needAwareness = list.count { needsAwareness(it, now) },
                latestAt = list.first().postedAt,
                ids = list.map { it.id },
                unseenIds = unseen.map { it.id },
            )
        }.sortedWith(compareByDescending<CentreApp> { it.latestAt }.thenBy { it.pkg })

    /** Seen in Riyo: read, opened, or retired from the relay (same facts markOpened/markAllSeen/reactedToRelay write). */
    fun isSeen(n: RiyoNotification): Boolean = n.isRead || n.reaction in SEEN_REACTIONS

    /** The Attention Engine's own verdict, nothing new: still open and its stored level needs attention. */
    fun needsAwareness(n: RiyoNotification, now: Long): Boolean =
        AttentionLifecycle.effectiveState(n, now) == AttentionState.OPEN && n.level.needsAttention

    /** One app's notifications (optionally limited to a category and a filter), newest first. */
    fun notificationsOf(data: CentreData, pkg: String, category: Category? = null, filter: CentreFilter = CentreFilter.ALL, now: Long = 0L): List<RiyoNotification> =
        data.items.asSequence()
            .filter { it.packageName == pkg }
            .filter { category == null || it.category == category }
            .filter {
                when (filter) {
                    CentreFilter.ALL -> true
                    CentreFilter.UNSEEN -> !isSeen(it)
                    CentreFilter.NEED_AWARENESS -> needsAwareness(it, now)
                }
            }
            .sortedWith(NEWEST_FIRST)
            .toList()

    /** Whether [n] belongs to [filter] (ALL, still unseen, or the Attention Engine's own "needs awareness"). */
    fun matches(n: RiyoNotification, filter: CentreFilter, now: Long): Boolean = when (filter) {
        CentreFilter.ALL -> true
        CentreFilter.UNSEEN -> !isSeen(n)
        CentreFilter.NEED_AWARENESS -> needsAwareness(n, now)
    }

    /** Every item in the window that belongs to [filter], newest first. */
    fun itemsFor(data: CentreData, filter: CentreFilter, now: Long): List<RiyoNotification> =
        if (filter == CentreFilter.ALL) data.items else data.items.filter { matches(it, filter, now) }

    /**
     * The apps that have items in [filter], each counted over ONLY those items (total = items in the filter, unseen = the
     * unseen among them), so a tile's count equals the rows on its page under the same filter. ALL returns [CentreData.apps].
     */
    fun appsFor(data: CentreData, filter: CentreFilter, now: Long): List<CentreApp> =
        if (filter == CentreFilter.ALL) data.apps else appsOf(itemsFor(data, filter, now), now)

    /** The categories that have items in [filter], with filtered counts and filtered apps (same rule as [appsFor]). */
    fun categoriesFor(data: CentreData, filter: CentreFilter, now: Long): List<CentreCategoryEntry> =
        if (filter == CentreFilter.ALL) data.categories
        else itemsFor(data, filter, now).let { f ->
            Category.entries.mapNotNull { cat ->
                val subset = f.filter { it.category == cat }
                if (subset.isEmpty()) null else CentreCategoryEntry(cat, subset.size, subset.count { !isSeen(it) }, appsOf(subset, now))
            }
        }

    /** Groups newest-first items under Today / Yesterday / "17 Oct" headings in [zone] (calendar dates, so DST-safe). */
    fun dayGroups(items: List<RiyoNotification>, now: Long, zone: ZoneId): List<CentreDayGroup> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val fmt = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
        return items.sortedWith(NEWEST_FIRST)
            .groupBy { Instant.ofEpochMilli(it.postedAt).atZone(zone).toLocalDate() }
            .map { (date, list) ->
                val label = when (date) {
                    today -> "Today"
                    today.minusDays(1) -> "Yesterday"
                    else -> date.format(fmt)
                }
                CentreDayGroup(label, list)
            }
    }

    /** Search inside the Centre window: app name, who, title or text (History.select matching). Results newest first, capped. */
    fun search(data: CentreData, query: String, now: Long): List<RiyoNotification> =
        if (query.isBlank()) emptyList()
        else History.select(data.items, HistoryFilter.ALL, query, now).sortedWith(NEWEST_FIRST).take(NotificationCentre.RESULTS_MAX)
}
