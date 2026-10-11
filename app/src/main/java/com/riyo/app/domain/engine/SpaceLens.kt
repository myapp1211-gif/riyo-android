package com.riyo.app.domain.engine

import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import java.time.Instant
import java.time.ZoneId

/*
 * Phase 4D — SPACES AS LENSES. Each Space answers its own question first ("what's due?", "who is
 * waiting on me?", "where is my parcel?"), shows its rhythm over the week, and can be turned up or
 * down where the noise is. Counts, stages and labels only: never message text, names or amounts.
 */

/** How loudly a Space may reach the user. Maps to the existing Space (CATEGORY) rules. */
enum class SpaceVolume(val label: String, val short: String, val detail: String) {
    ALWAYS("Always through", "Always", "Always through: everything here comes to Home"),
    SMART("Smart", "Smart", "Smart: Riyo decides, item by item"),
    QUIET("Quiet", "Quiet", "Quiet: held quietly; real updates still come through");

    companion object {
        fun of(rules: List<Rule>, spaceId: String): SpaceVolume {
            val r = rules.filter { it.scope == RuleScope.CATEGORY && it.spaceKey == spaceId }
            return when {
                r.any { it.action == RuleAction.PRIORITIZE } -> ALWAYS
                r.any { it.action == RuleAction.QUIET || it.action == RuleAction.MUTE } -> QUIET
                else -> SMART
            }
        }
    }
}

enum class SpaceTier { ACTIVE, CALM, QUIET }

data class SpaceLens(
    val summary: SpaceSummary,
    /** This Space's own headline ("Card payment · Tomorrow", "2 people waiting on you"), or null. */
    val lens: String?,
    /** Items per day for the last 7 days, oldest first (today last). */
    val pulse: List<Int>,
    /** Share of the last 7 days rated Low/Noise, in %, when there is enough to say (≥ 10 items). */
    val noisePercent: Int?,
    val volume: SpaceVolume,
    val tier: SpaceTier,
    /** Offer "Hold quietly?" (mostly noise, nothing needs you, still Smart, not already declined). */
    val suggestQuiet: Boolean,
) {
    val id: String get() = summary.id
    val label: String get() = summary.label
}

object SpaceLenses {
    private const val HOUR = 3_600_000L
    private const val DAY = 24 * HOUR

    fun spaceOf(n: RiyoNotification, isActive: (String) -> Boolean = { true }): String = if (isActive(n.spaceId)) n.spaceId else n.category.name

    fun pulse(items: List<RiyoNotification>, now: Long, zone: ZoneId): List<Int> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val byDay = items.groupingBy { Instant.ofEpochMilli(it.postedAt).atZone(zone).toLocalDate() }.eachCount()
        return (6 downTo 0).map { byDay[today.minusDays(it.toLong())] ?: 0 }
    }

    fun build(
        summaries: List<SpaceSummary>,
        all: List<RiyoNotification>,
        rules: List<Rule>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        declined: Set<String> = emptySet(),
        isActive: (String) -> Boolean = { true },
        /** Home's inputs, so a Space's coming-up items are Home's (snoozes, "Same bill?"). [AttentionInputs.NONE] = none known. */
        inputs: AttentionInputs,
    ): List<SpaceLens> {
        val week = all.filter { now - it.postedAt in 0..7 * DAY }
        val byWeek = week.groupBy { spaceOf(it, isActive) }
        val live = LiveEvents.of(all, now, max = 20)
        val liveSpace = live.associateWith { e -> all.firstOrNull { it.id == e.leadId }?.let { spaceOf(it, isActive) } }
        val upcoming = inputs.comingUp(all, now, zone, max = 20)
        val upSpace = upcoming.associateWith { u -> all.firstOrNull { it.id == u.leadId }?.let { spaceOf(it, isActive) } }

        return summaries.map { s ->
            val id = s.id
            val weekItems = byWeek[id].orEmpty()
            val today = weekItems.filter { now - it.postedAt <= DAY }
            val spaceLive = live.filter { liveSpace[it] == id }
            val spaceUp = upcoming.filter { upSpace[it] == id }
            val noise = if (weekItems.size >= 10) weekItems.count { it.level.isFiltered } * 100 / weekItems.size else null
            val volume = SpaceVolume.of(rules, id)
            val tier = when {
                s.needsAttention > 0 || spaceLive.any { !it.done } || spaceUp.any { it.dueAt - now <= 2 * DAY } -> SpaceTier.ACTIVE
                s.total > 0 -> SpaceTier.CALM
                else -> SpaceTier.QUIET
            }
            SpaceLens(
                summary = s,
                lens = lens(s.space, s, today, weekItems, spaceLive, spaceUp, now, zone),
                pulse = pulse(weekItems, now, zone),
                noisePercent = noise,
                volume = volume,
                tier = tier,
                suggestQuiet = noise != null && noise >= 75 && s.needsAttention == 0 && volume == SpaceVolume.SMART &&
                    s.space != Category.FINANCE && "space:$id" !in declined,
            )
        }
    }

    private fun plural(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "$n $many"

    /** The Space's own question, answered in a few words. */
    fun lens(
        space: Category?, s: SpaceSummary, today: List<RiyoNotification>, week: List<RiyoNotification>,
        live: List<LiveEvent>, up: List<Upcoming>, now: Long, zone: ZoneId,
    ): String? {
        val firstLive = live.firstOrNull { !it.done }?.let { "${it.title} · ${it.stage.label}" + if (live.count { e -> !e.done } > 1) " · +${live.count { e -> !e.done } - 1} more" else "" }
        val firstUp = up.firstOrNull()?.let { "${it.label} · ${it.whenLine}" }
        // Spio's own scope (docs/PEOPLE_COUNTS.md): distinct people and groups with an open chat in this area in the last
        // 24 h, quiet ones included. Home's "waiting on you" is narrower (what Riyo surfaced) and wider (all areas, two
        // days), so the two numbers differ by design; Spio says what it counts instead of reusing Home's words.
        val open = today.filter { AttentionPlanner.isOpen(it, now) && Senders.isPersonOrGroup(it) && it.event?.type?.isFinancial != true }
        val people = open.mapNotNull { (it.conversation?.name ?: it.sender)?.lowercase() }.toSet().size
        fun peopleLine(): String? = if (people == 0) null else "${plural(people, "person", "people")} in open chats · last 24 h"
        return when (space) {
            Category.FINANCE -> firstUp
                ?: today.count { it.event?.type == EventType.SUSPICIOUS || it.event?.type == EventType.PAYMENT_FAILED }.takeIf { it > 0 }?.let { plural(it, "alert to check", "alerts to check") }
                ?: today.count { it.event?.type in setOf(EventType.DEBIT, EventType.CREDIT, EventType.REFUND) }.takeIf { it > 0 }?.let { plural(it, "transaction today", "transactions today") }
            Category.TRAVEL_DELIVERY -> firstLive ?: live.firstOrNull()?.let { "${it.title} · ${it.stage.label}" }
            Category.WORK -> today.count { it.event?.type == EventType.WORK_REQUEST && AttentionPlanner.isOpen(it, now) }.takeIf { it > 0 }
                ?.let { plural(it, "request waiting on you", "requests waiting on you") }
                ?: firstLive ?: peopleLine()
            Category.PERSONAL, Category.SOCIAL -> peopleLine()
            Category.SHOPPING -> {
                val orders = live.count { it.kind == EventKind.DELIVERY && !it.done }
                val offers = week.takeIf { it.size >= 5 }?.let { w -> w.count { it.level.isFiltered } * 100 / w.size }
                listOfNotNull(if (orders > 0) plural(orders, "order on the way", "orders on the way") else null,
                    offers?.takeIf { it >= 50 }?.let { "$it% offers this week" }).joinToString(" · ").ifEmpty { null }
            }
            Category.CALENDAR -> firstUp ?: firstLive
            else -> null
        } ?: rhythm(today.size, week, now, zone)
    }

    /** "Busier than usual" / "Quieter than usual", against this Space's own week. */
    private fun rhythm(todayCount: Int, week: List<RiyoNotification>, now: Long, zone: ZoneId): String? {
        val days = pulse(week, now, zone).dropLast(1).filter { it > 0 }
        if (days.size < 3) return null
        val usual = days.sorted()[days.size / 2]
        return when {
            todayCount >= 5 && todayCount >= usual * 3 / 2 -> "Busier than usual today"
            usual >= 4 && todayCount <= usual / 2 -> "Quieter than usual today"
            else -> null
        }
    }

    /** Spaces tab subtitle: activity across the Spaces today (stats, not attention). */
    fun overview(lenses: List<SpaceLens>): String {
        val total = lenses.sumOf { it.summary.total }
        val active = lenses.count { it.summary.total > 0 }
        return when {
            total == 0 -> "Quiet across your areas today"
            else -> "$total notification${if (total == 1) "" else "s"} today across $active area${if (active == 1) "" else "s"}"
        }
    }
}
