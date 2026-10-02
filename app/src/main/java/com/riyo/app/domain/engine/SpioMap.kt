package com.riyo.app.domain.engine

import com.riyo.app.domain.model.RiyoNotification
import java.time.Instant
import java.time.ZoneId

/*
 * SPIO, AS A MAP — "What is happening across my digital life?" Each area becomes a node with a state
 * (needs you, active, steady, quiet, empty), a weight from its own activity, and an activity signature
 * from real timestamps. The words under the map are generated from these numbers only. Spio says
 * WHERE; Home says what deserves you, Srio says how you use the phone.
 */

enum class SpioPeriod(val label: String, val days: Int) { TODAY("Today", 1), WEEK("7 Days", 7) }

/** How an area looks on the map. Never a rank: it describes now. */
enum class AreaState(val label: String) {
    ATTENTION("needs you"), ACTIVE("active"), STEADY("steady"), QUIET("quiet"), EMPTY("empty")
}

data class AreaNode(
    val lens: SpaceLens,
    val state: AreaState,
    /** 0..1 share of activity against the busiest area (sqrt, so small areas stay visible). */
    val weight: Float,
    /** Today: 24 hourly counts. 7 days: 7 daily counts, oldest first. */
    val activity: List<Int>,
    /** The busiest window, when one clearly leads (today only). */
    val peak: Pair<Int, Int>?,
    /** The meaningful line first ("21 conversations · 3 people"); the notification count is secondary. */
    val primary: String?,
    val count: Int,
) {
    val id: String get() = lens.id
    val label: String get() = lens.label
    val needs: Int get() = lens.summary.needsAttention
}

object SpioMap {
    private const val HOUR = 3_600_000L

    /**
     * The map's nodes, in the areas' own stable order. [items] are the period's notifications;
     * activity comes from their real posting times only.
     */
    fun nodes(lenses: List<SpaceLens>, items: List<RiyoNotification>, period: SpioPeriod, now: Long,
              zone: ZoneId = ZoneId.systemDefault(), isActive: (String) -> Boolean = { true }): List<AreaNode> {
        val byArea = items.groupBy { SpaceLenses.spaceOf(it, isActive) }
        val max = lenses.maxOfOrNull { it.summary.total }?.coerceAtLeast(1) ?: 1
        return lenses.map { l ->
            val mine = byArea[l.id].orEmpty()
            val activity = when (period) {
                SpioPeriod.TODAY -> {
                    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
                    val hours = IntArray(24)
                    mine.forEach { n -> val t = Instant.ofEpochMilli(n.postedAt).atZone(zone); if (t.toLocalDate() == today) hours[t.hour]++ }
                    hours.toList()
                }
                SpioPeriod.WEEK -> l.pulse
            }
            val recent = mine.any { now - it.postedAt in 0..HOUR }
            AreaNode(
                lens = l,
                state = stateOf(l, recent),
                weight = kotlin.math.sqrt(l.summary.total.toFloat() / max).coerceIn(0f, 1f),
                activity = activity,
                peak = if (period == SpioPeriod.TODAY) peak(activity) else null,
                primary = l.summary.stats.filter { it.count > 0 }.take(2).joinToString(" · ") { it.text }.ifBlank { null } ?: l.lens,
                count = l.summary.total,
            )
        }
    }

    /** Needs you, else active (a live event, something due soon, or activity in the last hour), else steady, quiet or empty. */
    fun stateOf(l: SpaceLens, recentHour: Boolean): AreaState = when {
        l.summary.needsAttention > 0 -> AreaState.ATTENTION
        l.tier == SpaceTier.ACTIVE || (recentHour && l.summary.total > 0) -> AreaState.ACTIVE
        l.summary.total > 0 -> AreaState.STEADY
        l.pulse.any { it > 0 } -> AreaState.QUIET
        else -> AreaState.EMPTY
    }

    /** A two-hour window holding at least 40 % of a day with at least 4 items; else no claim. */
    fun peak(hourly: List<Int>): Pair<Int, Int>? {
        val total = hourly.sum()
        if (hourly.size < 24 || total < 4) return null
        val s = (0..22).maxByOrNull { hourly[it] + hourly[it + 1] } ?: return null
        return if ((hourly[s] + hourly[s + 1]) * 10 >= total * 4) s to s + 2 else null
    }

    /**
     * One line about the whole map, from the numbers: where most activity is, or that things are quiet.
     * "Most of your digital activity is in Personal and Work today." / "Personal is most active; Money is quiet."
     */
    fun summary(nodes: List<AreaNode>, period: SpioPeriod): String {
        val busy = nodes.filter { it.count > 0 }.sortedByDescending { it.count }
        val total = busy.sumOf { it.count }
        val span = if (period == SpioPeriod.TODAY) "today" else "this week"
        if (busy.isEmpty()) return if (period == SpioPeriod.TODAY) "Everything is quiet." else "Your areas were quiet this week."
        if (nodes.none { it.state == AreaState.ATTENTION || it.state == AreaState.ACTIVE } && period == SpioPeriod.TODAY && busy.first().count < 5)
            return "Most areas are quiet right now."
        val top = busy.first()
        val second = busy.getOrNull(1)
        return when {
            second != null && (top.count + second.count) * 10 >= total * 6 && second.count * 2 >= top.count ->
                "Most of your digital activity is in ${top.label} and ${second.label} $span."
            top.count * 2 >= total -> "Most of your digital activity is in ${top.label} $span."
            else -> {
                val quiet = nodes.firstOrNull { it.count == 0 && it.state != AreaState.EMPTY }
                "${top.label} is most active $span" + (quiet?.let { "; ${it.label} is quiet." } ?: ".")
            }
        }
    }

    /** "Active now": areas with something live, due soon or moving in the last hour, with what it is. */
    fun activeNow(nodes: List<AreaNode>): List<Pair<AreaNode, String>> =
        nodes.filter { it.state == AreaState.ACTIVE || (it.state == AreaState.ATTENTION && it.lens.tier == SpaceTier.ACTIVE) }
            .mapNotNull { n -> (n.lens.lens ?: n.primary)?.let { n to it } }.take(4)

    /** "Needs you": areas with open items, most first. Where, not what: Home says what. */
    fun needsYou(nodes: List<AreaNode>): List<AreaNode> = nodes.filter { it.needs > 0 }.sortedByDescending { it.needs }

    /** Spio's header line: the notification count is secondary. */
    fun countLine(nodes: List<AreaNode>): String {
        val total = nodes.sumOf { it.count }
        val areas = nodes.count { it.count > 0 }
        return "$total notification${if (total == 1) "" else "s"} · $areas area${if (areas == 1) "" else "s"}"
    }
}
