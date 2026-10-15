package com.riyo.app.domain.engine.dio.busy

import com.riyo.app.data.repository.NotificationRepository.Companion.DAY
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.engine.IngestPolicy
import com.riyo.app.domain.engine.LiveEvents
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.ui.dio.DioSource
import java.time.Instant
import java.time.ZoneId

/*
 * DIO PROTOTYPE — "Apps that send you the most notifications" (OWNER-DIO-REDESIGN-1015: 'high usage' = NOTIFICATION
 * VOLUME). PURE, READ-ONLY read-model over one [DioSource] snapshot. Counts only what Riyo already keeps: never screen
 * time, never usage access (signed A9), never message text. No table, no column, no log, no new engine.
 *
 * Parity with the dashboard (DioExploreModel): "kept" is every stored notification posted in the period (the same window
 * as `DioSource.within`, Today = the last 24 hours), "held quietly" is the same rule (`!needsAttention && level.isFiltered`),
 * "in progress" is the same uncapped LiveEvents + ComingUp (Home's inputs) list, attributed by package.
 * "Don't collect" apps (IngestPolicy.excludedPackages) have nothing stored; they are filtered again here so a row that
 * survives an erase in flight can never appear.
 */
data class DioBusyApp(
    val pkg: String, val label: String, val areaId: String,
    val kept: Int,            // notifications Riyo kept from this app in the period
    val heldQuietly: Int,     // of which held quietly (same rule as Explore)
    val inProgress: Int,      // live situations from this app
    val topKinds: List<String>, // up to 3 of Riyo's own kind labels (e.g. "Delivery", "News"), never message text
    val peakLabel: String?,   // e.g. "Mostly evenings" from real hourly counts, null when no window clearly leads
    val share: Float,         // kept / total kept in period (0..1)
    val sinceFirst: Long?,    // earliest kept postedAt in the period (epoch ms) or null
)

object DioBusyApps {
    /** Fewest kept notifications before a part of the day may be named ("Mostly evenings"). */
    const val PEAK_MIN = 4

    fun of(source: DioSource, period: SpioPeriod, now: Long, zone: ZoneId, max: Int = 10): List<DioBusyApp> {
        if (max <= 0) return emptyList()
        val excluded = IngestPolicy.excludedPackages(source.rules)
        val kept = source.all.filter { now - it.postedAt in 0..DAY * period.days && it.packageName !in excluded }
        if (kept.isEmpty()) return emptyList()
        val total = kept.size

        val threads = EventThreads.link(source.all)
        val progress = buildMap<String, Int> {
            LiveEvents.of(source.all, now, max = Int.MAX_VALUE).forEach { merge(it.packageName, 1, Int::plus) }
            source.inputs.comingUp(source.all, now, zone, max = Int.MAX_VALUE).forEach { merge(it.packageName, 1, Int::plus) }
        }

        return kept.groupBy { it.packageName }.map { (pkg, list) ->
            val latest = list.maxBy { it.postedAt }
            val area = list.groupBy { source.spaceOf(it) }
                .maxWith(compareBy<Map.Entry<String, List<RiyoNotification>>> { it.value.size }.thenBy { e -> e.value.maxOf { it.postedAt } }).key
            DioBusyApp(
                pkg = pkg,
                label = PrivacyPresentationPolicy.row(latest).appName,
                areaId = area,
                kept = list.size,
                heldQuietly = list.count { !it.needsAttention && it.level.isFiltered },
                inProgress = progress[pkg] ?: 0,
                topKinds = list.map { kindOf(it, threads) }.groupingBy { it }.eachCount().entries
                    .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).take(3).map { it.key },
                peakLabel = peakLabel(list.map { it.postedAt }, zone),
                share = list.size.toFloat() / total,
                sinceFirst = list.minOf { it.postedAt },
            )
        }.sortedWith(compareByDescending<DioBusyApp> { it.kept }.thenBy { it.label.lowercase() }.thenBy { it.pkg }).take(max)
    }

    /**
     * Riyo's own label for what one notification is: the real-world event it belongs to ("Package delivery"), else its
     * event type or "Message" (PrivacyPresentationPolicy.kind), else the area Riyo filed it under ("News"). Never title or text.
     */
    fun kindOf(n: RiyoNotification, threads: Map<Long, com.riyo.app.domain.engine.EventThread>): String =
        threads[n.id]?.kind?.label
            ?: PrivacyPresentationPolicy.kind(n).takeIf { it != "Notification" }
            ?: n.category.label

    /** Parts of the day, by local hour. */
    enum class DayPart(val label: String, val hours: IntRange) {
        NIGHT("Mostly at night", 0..4), MORNING("Mostly mornings", 5..11), AFTERNOON("Mostly afternoons", 12..16),
        EVENING("Mostly evenings", 17..21), LATE("Mostly at night", 22..23);
    }

    /**
     * "Mostly evenings" only when one part of the day clearly leads: at least [PEAK_MIN] notifications, that part holds at
     * least half of them and strictly more than any other part. Night wraps midnight (22:00–04:59). Else null: no claim.
     */
    fun peakLabel(times: List<Long>, zone: ZoneId): String? {
        if (times.size < PEAK_MIN) return null
        val byLabel = times.groupingBy { t ->
            val h = Instant.ofEpochMilli(t).atZone(zone).hour
            DayPart.entries.first { h in it.hours }.label
        }.eachCount().entries.sortedByDescending { it.value }
        val top = byLabel[0]
        val second = byLabel.getOrNull(1)?.value ?: 0
        return if (top.value * 2 >= times.size && top.value > second) top.key else null
    }
}

/**
 * The thread's words. PROTOTYPE copy, every string new copy for M-b. Riyo's record only: plain counts, never a verdict
 * about an app ("too many", "spammy", "noisy" and the Explore bans are tested), never screen time.
 */
object DioBusyWords {
    const val TITLE = "Apps that send the most"
    fun span(p: SpioPeriod): String = if (p == SpioPeriod.TODAY) "today" else "in the last 7 days"
    private fun notes(n: Int) = if (n == 1) "1 notification" else "$n notifications"

    fun subtitle(p: SpioPeriod): String = "Notifications Riyo kept, by app, ${span(p)}"

    /** One sentence over the whole list. */
    fun summary(apps: List<DioBusyApp>, p: SpioPeriod): String? {
        val top = apps.firstOrNull() ?: return null
        val total = (top.kept / top.share).let { kotlin.math.round(it).toInt() }
        return "Riyo kept ${notes(total)} ${span(p)}. ${top.label} sent ${top.kept} of them."
    }

    /** The counts line for a row: "12 kept · 4 held quietly · 1 in progress". */
    fun counts(a: DioBusyApp): String = buildList {
        add("${a.kept} kept")
        if (a.heldQuietly > 0) add("${a.heldQuietly} held quietly")
        if (a.inProgress > 0) add("${a.inProgress} in progress")
    }.joinToString(" · ")

    /** The second line: share, Riyo's kinds, the part of the day. */
    fun detail(a: DioBusyApp): String = buildList {
        add("${percent(a.share)}% of what Riyo kept")
        if (a.topKinds.isNotEmpty()) add(a.topKinds.joinToString(", "))
        a.peakLabel?.let(::add)
    }.joinToString(" · ")

    fun percent(share: Float): Int = kotlin.math.round(share * 100).toInt().coerceIn(0, 100)

    fun emptyTitle(p: SpioPeriod, observing: Boolean): String =
        if (observing) "Riyo kept no notifications ${span(p)}."
        else "Riyo can't fully see your notifications right now, so this may be incomplete."

    const val EMPTY_BODY = "Apps that send you notifications appear here, with how many Riyo kept from each."
    const val SCOPE = "Riyo counts notifications only. It does not read how long you use apps."
    const val NOT_COLLECTED = "Riyo stores nothing from apps you chose not to collect, so they are not listed."
    fun retention(days: Int): String = "Riyo keeps notifications for $days day${if (days == 1) "" else "s"}. Nothing older is counted here."

    /** Every fixed string (for tests). */
    val fixed: List<String> get() = listOf(TITLE, EMPTY_BODY, SCOPE, NOT_COLLECTED)
}
