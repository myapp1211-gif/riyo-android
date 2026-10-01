package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.ShadeReaction
import kotlin.math.exp
import kotlin.math.pow

/*
 * Phase 4B — ATTENTION VALUE. Priority is a score fixed at arrival; attention value changes with the
 * clock and with the person:
 *
 *     AV(item, now) = f(Importance, Urgency(now), Relevance(user)) − InterruptionCost(now)
 *
 * Importance is the existing factor score (its level). Urgency rises towards a deadline, peaks at a
 * live event's decisive stage, and fades for messages at the pace THIS user usually opens that source.
 * Relevance is learned from what the user did, never from what they typed. The safety floor always
 * wins. Pure, clock-injected, and explained in one line.
 */

/** How this user treats one source (a person, a chat or an app), from what they did with it. */
data class Relevance(
    /** Posterior mean of "the user acts on this", 0..1. 0.5 = no evidence. */
    val mean: Double,
    /** Decayed amount of evidence (≈ number of recent reactions). */
    val evidence: Double,
) {
    val confident: Boolean get() = evidence >= RelevanceModel.CONFIDENT
    val high: Boolean get() = confident && mean >= 0.72
    val low: Boolean get() = confident && mean <= 0.22

    companion object { val NEUTRAL = Relevance(0.5, 0.0) }
}

/**
 * Beta–Bernoulli per source with exponential recency decay (half-life [HALF_LIFE_DAYS]). Evidence is
 * implicit: opening quickly, ✓ Handled, 👍 and pinning count for; "Not important", 👎 and swiping it
 * away in the shade count against; something that expired untouched counts a little against.
 * Open items with no reaction yet are not evidence.
 */
object RelevanceModel {
    const val HALF_LIFE_DAYS = 14.0
    const val CONFIDENT = 4.0
    private const val DAY = 86_400_000.0
    private const val QUICK_OPEN = 30 * 60_000L

    fun senderKey(n: RiyoNotification): String? =
        (n.conversation?.takeIf { it.isGroup }?.name ?: n.sender)?.let { "s:${n.packageName}:${it.lowercase()}" }
    fun appKey(n: RiyoNotification): String = "a:${n.packageName}"

    /** (+ evidence, − evidence) for one notification, or null when it says nothing yet. */
    fun signal(n: RiyoNotification, now: Long): Pair<Double, Double>? {
        var pos = 0.0; var neg = 0.0
        if (n.isPinned) pos += 2
        if (n.feedback == 1) pos += 3
        if (n.feedback == -1) neg += 3
        if (n.state == AttentionState.HANDLED) pos += 1
        if (n.state == AttentionState.DISMISSED) neg += 2
        when (n.reaction) {
            ShadeReaction.OPENED -> pos += if (n.reactedAt != null && n.reactedAt - n.postedAt <= QUICK_OPEN) 1.0 else 0.5
            ShadeReaction.DISMISSED -> neg += 1
            else -> {}                  // NONE, or cleared by the app or in bulk: not a judgement of this one
        }
        if (n.isRead && pos == 0.0) pos += 0.5
        if (pos == 0.0 && neg == 0.0) {
            // Untouched: only evidence once it has had its chance (expired, or a day old).
            val expired = AttentionLifecycle.effectiveState(n, now) == AttentionState.EXPIRED
            if (expired || now - n.postedAt > DAY) neg += 0.3 else return null
        }
        return pos to neg
    }

    fun learn(items: List<RiyoNotification>, now: Long): Map<String, Relevance> {
        val acc = HashMap<String, DoubleArray>()
        for (n in items) {
            if (n.isDemo) continue
            val (p, q) = signal(n, now) ?: continue
            val w = 0.5.pow(((now - n.postedAt).coerceAtLeast(0) / DAY) / HALF_LIFE_DAYS)
            listOfNotNull(senderKey(n), appKey(n)).forEach { k ->
                val a = acc.getOrPut(k) { DoubleArray(2) }
                a[0] += w * p; a[1] += w * q
            }
        }
        return acc.mapValues { (_, a) -> Relevance((1 + a[0]) / (2 + a[0] + a[1]), a[0] + a[1]) }
    }

    /** The most specific source with enough evidence: the person or chat, then the app. */
    fun of(n: RiyoNotification, model: Map<String, Relevance>): Relevance {
        val s = senderKey(n)?.let { model[it] }
        if (s != null && s.evidence >= 2) return s
        return model[appKey(n)] ?: s ?: Relevance.NEUTRAL
    }
}

/** How fast this user usually gets to a source: the median time from arrival to opening or ✓. */
object ReplyPace {
    private const val MIN_SAMPLES = 3

    fun learn(items: List<RiyoNotification>): Map<String, Long> {
        val by = HashMap<String, MutableList<Long>>()
        for (n in items) {
            val at = when {
                n.reaction == ShadeReaction.OPENED && n.reactedAt != null -> n.reactedAt
                n.state == AttentionState.HANDLED && n.stateChangedAt != null -> n.stateChangedAt
                else -> null
            } ?: continue
            val k = RelevanceModel.senderKey(n) ?: continue
            by.getOrPut(k) { mutableListOf() } += (at - n.postedAt).coerceAtLeast(0)
        }
        return by.filterValues { it.size >= MIN_SAMPLES }.mapValues { (_, v) -> v.sorted()[v.size / 2] }
    }
}

/** The moment the user is in: what makes an interruption cost more right now. */
data class Moment(
    val mode: AttentionMode = AttentionMode.NORMAL,
    /** An approved hold window (Srio experiment) is active. */
    val protectedNow: Boolean = false,
    /** Estimated checks in the last hour (fragmented hour → interruptions cost more). */
    val recentChecks: Int = 0,
) {
    val cost: Double get() = (when (mode) {
        AttentionMode.SLEEP -> 0.35
        AttentionMode.FOCUS -> 0.22
        AttentionMode.WORK, AttentionMode.WEEKEND -> 0.08
        AttentionMode.NORMAL -> 0.0
    } + (if (protectedNow) 0.12 else 0.0) + (if (recentChecks >= 8) 0.08 else 0.0)).coerceAtMost(0.45)
}

/** Where an item belongs right now. */
enum class AttentionDecision(val label: String) {
    NOW("Now"),
    NEXT_BREAK("When you have a moment"),
    HOLD("Held quietly"),
}

data class AttentionScore(
    val value: Double,
    val urgency: Double,
    val relevance: Relevance,
    val decision: AttentionDecision,
    /** One short, content-free sentence: "Due tomorrow", "You usually open these within 10 min". */
    val reason: String,
    val safety: Boolean,
)

/** Everything the engine learned from history, built once per snapshot. */
data class AttentionModel(val relevance: Map<String, Relevance>, val pace: Map<String, Long>) {
    companion object {
        val EMPTY = AttentionModel(emptyMap(), emptyMap())
        fun learn(items: List<RiyoNotification>, now: Long) = AttentionModel(RelevanceModel.learn(items, now), ReplyPace.learn(items))
    }
}

object AttentionValue {
    private const val HOUR = 3_600_000.0
    const val NOW_AT = 0.60
    const val BREAK_AT = 0.30

    private val STAGE_URGENCY = mapOf(
        EventStage.RIDE_ARRIVING to 1.0, EventStage.BOARDING to 1.0, EventStage.PAYMENT_FAILED to 1.0,
        EventStage.GATE_CHANGED to 0.9, EventStage.DELAYED to 0.8, EventStage.TRAVEL_CHANGED to 0.75,
        EventStage.MEETING_CHANGED to 0.75, EventStage.OUT_FOR_DELIVERY to 0.7, EventStage.RIDE_ASSIGNED to 0.6,
        EventStage.RIDE_STARTED to 0.4, EventStage.CHECK_IN_OPEN to 0.6, EventStage.MEETING_SCHEDULED to 0.45,
    )

    fun importance(n: RiyoNotification): Double = if (n.isPinned) 1.0 else when (n.level) {
        PriorityLevel.CRITICAL -> 1.0
        PriorityLevel.IMPORTANT -> 0.75
        PriorityLevel.NORMAL -> 0.45
        PriorityLevel.LOW -> 0.2
        PriorityLevel.NOISE -> 0.05
    }

    /** 0..1 as a deadline approaches: ≈0.95 at 0 h, 0.73 at 24 h, 0.27 at 48 h, ≈0 after 4 days; 1 when overdue. */
    fun dueUrgency(dueAt: Long, now: Long): Double {
        val hoursLeft = (dueAt - now) / HOUR
        return if (hoursLeft <= 0) 1.0 else 1.0 / (1.0 + exp((hoursLeft - 36.0) / 12.0))
    }

    /** A message's urgency fades at this user's pace for the source (default half-life 3 h). */
    fun ageUrgency(base: Double, ageMs: Long, paceMs: Long?): Double {
        val halfLife = ((paceMs ?: (3 * HOUR).toLong()) * 2.0).coerceIn(0.5 * HOUR, 12 * HOUR)
        return base * 0.5.pow(ageMs / halfLife)
    }

    fun score(
        n: RiyoNotification,
        now: Long,
        model: AttentionModel = AttentionModel.EMPTY,
        moment: Moment = Moment(),
        event: EventThread? = null,
    ): AttentionScore {
        val relevance = RelevanceModel.of(n, model.relevance)
        val safety = AttentionPlanner.isSafetyCritical(n)
        val pace = RelevanceModel.senderKey(n)?.let { model.pace[it] }
        val stage = event?.takeIf { !it.isComplete }?.stage
        val due = n.event?.dueAt?.let { dueUrgency(it, now) } ?: 0.0
        val staged = stage?.let { STAGE_URGENCY[it] } ?: 0.0
        val aged = ageUrgency(importance(n), now - n.postedAt, pace)
        val urgency = maxOf(due, staged, aged)
        val raw = 0.45 * urgency + 0.35 * importance(n) + 0.20 * relevance.mean - moment.cost
        val value = if (safety) 1.0 else raw.coerceIn(0.0, 1.0)
        val decision = when {
            safety || value >= NOW_AT -> AttentionDecision.NOW
            value >= BREAK_AT -> AttentionDecision.NEXT_BREAK
            else -> AttentionDecision.HOLD
        }
        return AttentionScore(value, urgency, relevance, decision, reason(n, now, safety, due, stage, relevance, pace, moment), safety)
    }

    /** The one line that explains the decision. Never a name, amount, code or message text. */
    fun reason(
        n: RiyoNotification, now: Long, safety: Boolean, due: Double, stage: EventStage?,
        relevance: Relevance, pace: Long?, moment: Moment,
    ): String {
        val dueAt = n.event?.dueAt
        return when {
            safety -> "Possible security or payment problem"
            dueAt != null && due > 0.2 -> if (n.event.type.isDue) dueLine(dueAt, now) else whenLine(dueAt, now)
            stage != null && (STAGE_URGENCY[stage] ?: 0.0) >= 0.6 -> stage.label
            pace != null && pace <= 20 * 60_000L && relevance.mean >= 0.5 -> "You usually open these within ${paceLabel(pace)}"
            relevance.high -> "You usually act on these"
            relevance.low -> "You usually let these wait"
            moment.cost > 0.2 && !n.level.needsAttention -> "Kept quiet: you're in ${moment.mode.label}"
            n.event != null -> n.event.type.label
            else -> "${n.level.label} · from ${n.appName}"
        }
    }

    fun dueLine(dueAt: Long, now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
        if (dueAt <= now) return "Overdue"
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val day = java.time.Instant.ofEpochMilli(dueAt).atZone(zone).toLocalDate()
        val days = java.time.temporal.ChronoUnit.DAYS.between(today, day)
        return when {
            days == 0L -> "Due today"
            days == 1L -> "Due tomorrow"
            days < 7 -> "Due ${day.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())}"
            else -> "Due in $days days"
        }
    }

    /** For meetings, trips and appointments: when it happens, not when it is "due". */
    fun whenLine(at: Long, now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val day = java.time.Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
        return when (java.time.temporal.ChronoUnit.DAYS.between(today, day)) {
            0L -> if (at < now) "Earlier today" else "Today"
            1L -> "Tomorrow"
            else -> if (at < now) "Recently changed" else "Coming up"
        }
    }

    fun paceLabel(ms: Long): String = when {
        ms < 2 * 60_000L -> "a couple of minutes"
        ms < 60 * 60_000L -> "${(ms / 60_000L).coerceAtLeast(2)} min"
        else -> "${ms / 3_600_000L} h"
    }
}

/**
 * Riyo checking itself on the user's own numbers, on the phone. Honest in both directions: how
 * much it kept out of the way, and how often the user went looking for something it held.
 */
data class SelfCheck(
    val heldThisWeek: Int,
    /** Held items the user later opened, pinned or marked useful anyway. */
    val lookedFor: Int,
    val surfacedThisWeek: Int,
    /** Surfaced items the user opened or handled within 30 minutes. */
    val actedSoon: Int,
) {
    /** "This week Riyo kept 142 low-priority items out of your way. You went looking for 2 of them." */
    val line: String? get() = if (heldThisWeek < 10) null else
        "This week Riyo kept $heldThisWeek low-priority items out of your way. " +
            when (lookedFor) { 0 -> "You didn't go looking for any of them."; 1 -> "You went looking for 1 of them."; else -> "You went looking for $lookedFor of them." }

    companion object {
        private const val WEEK = 7 * 86_400_000L
        private const val SOON = 30 * 60_000L

        fun of(items: List<RiyoNotification>, now: Long): SelfCheck {
            val week = items.filter { !it.isDemo && now - it.postedAt in 0..WEEK }
            val held = week.filter { it.level.isFiltered }      // rated Low/Noise on arrival (pinned later still counts)
            val looked = held.count { it.reaction == ShadeReaction.OPENED || it.feedback == 1 || it.isPinned }
            val surfaced = week.filter { it.level.needsAttention }
            val acted = surfaced.count { n ->
                val at = listOfNotNull(n.reactedAt.takeIf { n.reaction == ShadeReaction.OPENED },
                    n.stateChangedAt.takeIf { n.state == AttentionState.HANDLED }).minOrNull()
                at != null && at - n.postedAt <= SOON
            }
            return SelfCheck(held.size, looked, surfaced.size, acted)
        }
    }
}
