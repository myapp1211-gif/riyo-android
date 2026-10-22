package com.riyo.app.domain.engine

import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.domain.behaviour.DayRollup
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.Reminder
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import java.time.ZoneId

/*
 * Phase 4F — Riyo outside the app: the home-screen widget and the optional calm summary. Both say the
 * same few counts, never content, so they are safe on a home screen or a lock screen.
 */

/**
 * Whether an out-of-app surface may say "All clear" (Contract v4 Decision 9, Invariant 1; A18): only when Riyo is fully
 * observed now (observing, storage healthy, no open or recent 10-minute gap: [Visibility.holdBack]). Otherwise [title] and
 * [line] are the blind-now ACTION (access off, paused, reconnect) or the NO-CLAIM words: the title "Riyo" and counts only
 * ("Open Riyo" when there are none), never a calm word and never a reason. The default is NO-CLAIM: no surface gets an
 * all-clear by forgetting to ask.
 */
data class GlanceHealth(val allClear: Boolean, val title: String? = null, val line: String? = null) {
    companion object {
        /** Riyo cannot vouch for the period, but is not asking for anything: counts only. */
        val NO_CLAIM = GlanceHealth(false, "Riyo", "Open Riyo")
        val UNKNOWN = NO_CLAIM
        fun of(state: VisibilityState, unresolvedGap: BlindPeriod?, storageProblem: Pair<String, String>?): GlanceHealth = when {
            storageProblem != null -> GlanceHealth(false, storageProblem.first, storageProblem.second)
            Visibility.allClear(state, unresolvedGap) -> GlanceHealth(true)
            Visibility.headline(state) != null -> Visibility.headline(state)!!.let { (t, l) -> GlanceHealth(false, t, l) }
            else -> NO_CLAIM
        }
    }
}

/**
 * What Home gives the planner and the demotion rule: the user's reminders and snoozes, "Same bill?" answers, who is KNOWN
 * (DIO V1 DD-3) and what Riyo learned. Home, the widget and the calm summary build them the same way, so the same state
 * gives the same count everywhere. The defaults know nothing (no reminders, no links, nobody known, nothing learned).
 */
data class AttentionInputs(
    val reminders: Map<Long, Reminder> = emptyMap(),
    val billLinks: (String) -> Boolean? = { null },
    val known: (RiyoNotification) -> Boolean = { false },
    val model: AttentionModel = AttentionModel.EMPTY,
) {
    /** Home's plan for [items]: the one planner, given these inputs. Every surface that shows or counts Attention uses it. */
    fun plan(items: List<RiyoNotification>, now: Long, zone: ZoneId, mode: ModeContext = ModeContext.NORMAL): AttentionPlan =
        AttentionPlanner.planWithGuard(items, now, zone, mode, reminders, billLinks, known)

    /** The items you snoozed whose snooze has not ended (Home's rule). */
    fun snoozed(now: Long): Set<Long> = activeSnoozes(reminders, now)

    /**
     * Home's "Coming up": one entry per real bill (your "Same bill?" answers, PD-4) with active snoozes honoured. The
     * widget's and Spaces' "due today" read it too, so they say what Home says (owner, OWNER-DUETODAY-PARITY).
     */
    fun comingUp(items: List<RiyoNotification>, now: Long, zone: ZoneId, max: Int = 5): List<Upcoming> =
        ComingUp.of(items, now, zone, max = max, snoozed = snoozed(now), obligations = Obligations.Index(items, zone, billLinks))

    companion object {
        /** Explicitly nothing known: no reminders, no "Same bill?" answers, nobody KNOWN, nothing learned. */
        val NONE = AttentionInputs()

        fun activeSnoozes(reminders: Map<Long, Reminder>, now: Long): Set<Long> =
            reminders.filterValues { it.kind == com.riyo.app.domain.model.ReminderKind.SNOOZE && !it.isDue(now) }.keys

        fun billLinks(settings: RiyoSettings): (String) -> Boolean? = { raw -> settings.billLinks[com.riyo.app.data.local.IdHash.of(raw)] }
        /** KNOWN = saved contact (recognition on) or an explicit rule; computed, never stored. */
        fun known(rules: List<Rule>): (RiyoNotification) -> Boolean = { n -> Known.of(n, rules) }
        fun model(all: List<RiyoNotification>, now: Long, settings: RiyoSettings) = AttentionModel.learn(all, now, settings.learningResetAt)
        fun of(all: List<RiyoNotification>, now: Long, settings: RiyoSettings, reminders: Map<Long, Reminder>, rules: List<Rule>) =
            AttentionInputs(reminders, billLinks(settings), known(rules), model(all, now, settings))
    }
}

/**
 * Home's "N things need you": the NOW items the planner placed, except sources the user reliably lets wait (learned,
 * confident). Never safety, never a reminder the user set. One rule for Home's headline, the widget and the calm summary.
 */
object NeedsYou {
    fun staysNow(n: RiyoNotification, score: AttentionScore, plan: AttentionPlan): Boolean =
        score.safety || n.id in plan.reminded || !score.relevance.low

    fun count(plan: AttentionPlan, now: Long, model: AttentionModel): Int =
        plan[AttentionBucket.NOW].count { n -> staysNow(n, AttentionValue.score(n, now, model, event = plan.threads[n.id]), plan) }
}

data class GlanceSummary(
    val needYou: Int,
    val waiting: Int,
    val dueToday: Int,
    val held: Int,
    val live: Int,
    val health: GlanceHealth = GlanceHealth.UNKNOWN,
    /** Owner 2026-10-06: remembered birthdays tomorrow, as a count only, never names. */
    val birthdaysTomorrow: Int = 0,
) {
    /** Nothing needs you AND Riyo can vouch for that. */
    val quiet: Boolean get() = needYou == 0 && health.allClear

    /** "All clear" (only when [health] allows it) / "1 thing needs you" / "3 things need you" / the blind-now action or "Riyo". */
    val title: String get() = when (needYou) {
        0 -> if (health.allClear) "All clear" else health.title ?: GlanceHealth.UNKNOWN.title!!
        1 -> "1 thing needs you"
        else -> "$needYou things need you"
    }

    /** "1 due today · 4 can wait · 18 held quietly", only the parts that are non-zero. */
    val line: String get() = listOfNotNull(
        if (dueToday > 0) "$dueToday due today" else null,
        if (live > 0) (if (live == 1) "1 thing on its way" else "$live things on their way") else null,
        if (waiting > 0) "$waiting can wait" else null,
        if (held > 0) "$held held quietly" else null,
        com.riyo.app.domain.profile.BirthdayReminders.countLine(birthdaysTomorrow),
    ).joinToString(" · ").ifEmpty { if (health.allClear) "Nothing new. No need to check." else health.line ?: GlanceHealth.UNKNOWN.line!! }

    /** A summary is worth a notification only when there is something to say. */
    val worthSaying: Boolean get() = needYou > 0 || dueToday > 0 || waiting > 0 || birthdaysTomorrow > 0

    companion object {
        fun of(items: List<RiyoNotification>, now: Long, mode: ModeContext = ModeContext.NORMAL, zone: ZoneId = ZoneId.systemDefault(),
               health: GlanceHealth = GlanceHealth.UNKNOWN, inputs: AttentionInputs = AttentionInputs()): GlanceSummary {
            val plan = inputs.plan(items, now, zone, mode)
            val needYou = NeedsYou.count(plan, now, inputs.model)
            // As on Home: what the user reliably lets wait leaves NOW and waits with TODAY and LATER.
            val waiting = (plan[AttentionBucket.NOW].size - needYou) + plan[AttentionBucket.TODAY].size + plan[AttentionBucket.LATER].size
            val held = items.count {
                !it.needsAttention && it.level.isFiltered && AttentionLifecycle.effectiveState(it, now) == AttentionState.OPEN
            } + plan.heldBack.size
            val up = inputs.comingUp(items, now, zone)
            return GlanceSummary(needYou, waiting, up.count { it.overdue || it.whenLine == "Today" }, held,
                LiveEvents.of(items, now).count { !it.done }, health)
        }
    }
}

/**
 * When to deliver the calm summary: at the moments the user already reaches for the phone (their
 * busiest midday and evening hours for unlocks over the last two weeks), so the summary replaces
 * a check instead of adding one. Falls back to 1 PM and 8 PM.
 */
object DigestTimes {
    val DEFAULT = listOf(13, 20)

    fun infer(rollups: List<DayRollup>): List<Int> {
        val recent = rollups.sortedByDescending { it.day }.take(14).filter { it.hourUnlocks.size == 24 }
        if (recent.size < 4) return DEFAULT
        val avg = (0 until 24).map { h -> recent.sumOf { it.hourUnlocks[h] }.toDouble() / recent.size }
        fun peak(range: IntRange, fallback: Int) = range.maxByOrNull { avg[it] }?.takeIf { avg[it] >= 1.0 } ?: fallback
        return listOf(peak(11..15, 13), peak(18..21, 20))
    }

    /**
     * Invariant 8: how many measured days [infer] used, or 0 when the hours are Riyo's defaults (too little data, or no
     * clear peak). Only a non-zero basis may be described as "when you usually pick up your phone".
     */
    fun inferredDays(rollups: List<DayRollup>): Int {
        val recent = rollups.sortedByDescending { it.day }.take(14).filter { it.hourUnlocks.size == 24 }
        if (recent.size < 4) return 0
        val avg = (0 until 24).map { h -> recent.sumOf { it.hourUnlocks[h] }.toDouble() / recent.size }
        val bothMeasured = listOf(11..15, 18..21).all { r -> r.any { avg[it] >= 1.0 } }
        return if (bothMeasured) recent.size else 0
    }

    fun label(hours: List<Int>): String = hours.joinToString(" and ") { h ->
        when { h == 0 -> "12 AM"; h < 12 -> "$h AM"; h == 12 -> "12 PM"; else -> "${h - 12} PM" }
    }
}
