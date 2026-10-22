package com.riyo.app.ui

import com.riyo.app.domain.behaviour.BehaviourMetrics
import com.riyo.app.domain.behaviour.DayType
import com.riyo.app.domain.behaviour.SrioText
import com.riyo.app.domain.behaviour.TodayVsUsual
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionModel
import com.riyo.app.domain.engine.AttentionScore
import com.riyo.app.domain.engine.AttentionValue
import com.riyo.app.domain.engine.ComingUp
import com.riyo.app.domain.engine.NeedsYou
import com.riyo.app.domain.engine.LiveEvent
import com.riyo.app.domain.engine.LiveEvents
import com.riyo.app.domain.engine.Moment
import com.riyo.app.domain.engine.Noticed
import com.riyo.app.domain.engine.Noticing
import com.riyo.app.domain.engine.SelfCheck
import com.riyo.app.domain.engine.Upcoming
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.domain.engine.AttentionThread
import com.riyo.app.domain.engine.DashboardSnapshot
import com.riyo.app.domain.engine.ThreadSummary
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.RiyoNotification

/*
 * Home V3 — the Attention Command Center, as a typed UI state built from the existing intelligence
 * (AttentionPlanner, threads, lifecycle, modes, Phase 3 baseline). No second priority system, no
 * fabricated numbers: every field is either real data or absent.
 */

/** Does anything need the user right now? QUIET = nothing in Now. */
enum class AttentionMood { QUIET, ACTIVE }

/** Is Riyo able to do its job? (Notification access, the listener, the pause switch.) */
enum class Protection(val label: String) {
    ON("Riyo is watching for what matters"),
    PAUSED("Riyo is paused"),
    NO_ACCESS("Riyo needs notification access"),
    MAY_MISS("Not confirmed"),
}

/** One thread on Home: its lead notification (for actions), the thread, and its SAFE summary. */
data class HomeThread(
    val lead: RiyoNotification, val thread: AttentionThread, val summary: ThreadSummary, val bucket: AttentionBucket,
    /** Phase 4B: its attention value right now (order, reason, demotion). */
    val score: AttentionScore? = null,
)

/** Lower-priority activity Riyo is keeping out of attention right now (open items). Only when > 0. */
data class HeldActivity(val count: Int, val heldByMode: Int)

/** Facts about today; each one only when it is real and non-zero. */
data class AttentionImpact(
    /** Items that arrived today rated Low or Noise: they stayed out of your attention. */
    val keptOutToday: Int,
    /** Phone use below your usual by this time of day (Phase 3 baseline), when clearly below. */
    val belowUsualMs: Long?,
    val dayType: DayType?,
) {
    val isEmpty: Boolean get() = keptOutToday == 0 && belowUsualMs == null
}

/** A quick action whose functionality already exists (a mode switch). */
data class QuickAction(val label: String, val mode: AttentionMode)

data class HomeUiState(
    val loaded: Boolean = false,
    val greeting: String = "",
    val userName: String = "",
    val mood: AttentionMood = AttentionMood.QUIET,
    val headline: String = "",
    val subline: String? = null,
    /** Threads that need the user now (NOW bucket). */
    val urgent: List<HomeThread> = emptyList(),
    /** Not urgent but waiting (TODAY, then LATER). */
    val waiting: List<HomeThread> = emptyList(),
    val held: HeldActivity? = null,
    val impact: AttentionImpact? = null,
    val actions: List<QuickAction> = emptyList(),
    val protection: Protection = Protection.ON,
    val mode: AttentionMode = AttentionMode.NORMAL,
    /** Phase 4C: real-world events in progress (ride, parcel, trip). */
    val live: List<LiveEvent> = emptyList(),
    /** Phase 4C: dues and appointments in the next 7 days. */
    val upcoming: List<Upcoming> = emptyList(),
    /** "2 new since 3:40 PM · 1 needs you", or null the first time. */
    val since: String? = null,
    /** Local time as a fraction of the day, for the living sky. */
    val hour: Float = 12f,
    /** One proposal from what the user did, accepted with one tap. */
    val noticed: Noticed? = null,
    /** "Same bill?": two bill alerts Riyo could not tell apart, asked once in the Centre (approved 2026-10-04). */
    val billQuestion: com.riyo.app.domain.engine.Obligations.Question? = null,
    /** Riyo's honest weekly check on itself. */
    val selfCheck: String? = null,
    /** Sources that usually wait, moved out of Now by what the user does (count). */
    val learnedToWait: Int = 0,
    /** Phase 4F: offer the calm summary at these (inferred) hours, until answered. */
    val digestOffer: List<Int>? = null,
    /** Measured days behind [digestOffer] (0 = default hours, not inferred from you). */
    val digestBasisDays: Int = 0,
    /** Phase 4H: how high the water stands (0 clear … 1 a lot waiting). */
    val tide: Float = 0f,
    /** Held quietly, drawn as lanterns on the horizon (the real count). */
    val lanterns: Int = 0,
    /** Today's timed moments on the day line. */
    val marks: List<com.riyo.app.domain.engine.DayMark> = emptyList(),
    /** "You're clear until your 3 PM meeting." (quiet only, known moments only). */
    val clearUntil: String? = null,
    /** People and chats waiting on the user. */
    val people: List<com.riyo.app.domain.engine.PersonWaiting> = emptyList(),
    /** Once-a-day morning / evening moment. */
    val ritual: com.riyo.app.domain.engine.Ritual? = null,
    /** Phase 5B: people who asked the user for something (direct conversations, content-free). */
    val asks: List<com.riyo.app.domain.engine.Ask> = emptyList(),
) {
    /** Every string Home may render from notification data (for privacy tests). */
    val strings: List<String> get() = (urgent + waiting).flatMap {
        listOfNotNull(it.summary.title, it.summary.appName, it.summary.countLine, it.summary.timeLine, it.summary.levelLabel, it.summary.why)
    } + listOfNotNull(headline, subline, since, noticed?.line, selfCheck) +
        asks.flatMap { listOf(it.name, it.appName) } +
        people.flatMap { listOf(it.name, it.initial) } + marks.map { it.label } + listOfNotNull(clearUntil, ritual?.line) +
        live.flatMap { listOf(it.title, it.stage.label, it.appName) } + upcoming.flatMap { listOf(it.label, it.whenLine, it.appName) }
}

object HomeUiModel {
    private fun things(n: Int) = if (n == 1) "1 item" else "$n items"

    fun build(
        snap: DashboardSnapshot,
        all: List<RiyoNotification>,
        now: Long,
        time: (Long) -> String,
        greeting: String,
        userName: String,
        mode: AttentionMode,
        protection: Protection,
        behaviourVsUsual: TodayVsUsual? = null,
        /** Phase 4B: what Riyo learned from what the user did (relevance, reply pace). */
        model: AttentionModel = AttentionModel.EMPTY,
        moment: Moment = Moment(mode),
        lastSeenAt: Long = 0L,
        rules: List<Rule> = emptyList(),
        declined: Set<String> = emptySet(),
        zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
        /** Notification ids with an active snooze (the user's timing; OD-1: hides an obligation until it ends). */
        snoozed: Set<Long> = emptySet(),
        /** The user's "Same bill?" answers (raw pair key in, true = one bill); see [Obligations.Index]. */
        billLinks: (String) -> Boolean? = { null },
    ): HomeUiState {
        val plan = snap.plan
        fun threads(b: AttentionBucket) = plan[b].map { n ->
            val t = plan.attentionThread(n)
            val event = plan.threads[n.id]
            val score = AttentionValue.score(n, now, model, moment, event)
            // DIO V1: an item the plan placed by reach eligibility is surfaced even when its level alone would not say so.
            val summary = ThreadSummary.of(t, now, time, plan.threadOf(n), surfaced = n.needsAttention || n.id in plan.reached, persistent = n.id in plan.persistent)
            HomeThread(n, t, summary.copy(why = com.riyo.app.domain.engine.PrivacyPresentationPolicy.reason(score.reason)), b, score)
        }
        // Now keeps what the planner put there, except sources the user reliably lets wait (learned,
        // confident); never safety, never a reminder the user set. Most valuable first.
        val (keptNow, learnedWait) = threads(AttentionBucket.NOW).partition { h -> NeedsYou.staysNow(h.lead, h.score!!, plan) }
        val urgent = keptNow.sortedByDescending { it.score!!.value }
        val waiting = (learnedWait + threads(AttentionBucket.TODAY) + threads(AttentionBucket.LATER)).sortedByDescending { it.score!!.value }

        // Held quietly: open items rated Low/Noise (kept out of attention), plus what a mode is holding back.
        val filteredOpen = all.count {
            !it.needsAttention && it.level.isFiltered && !it.isPinned && AttentionLifecycle.effectiveState(it, now) == AttentionState.OPEN
        }
        val held = (filteredOpen + snap.waitingQuietly).takeIf { it > 0 }?.let { HeldActivity(it, snap.waitingQuietly) }

        val below = behaviourVsUsual?.let { BehaviourMetrics.available(it) }
        val impact = AttentionImpact(snap.filteredToday, below, behaviourVsUsual?.type).takeIf { !it.isEmpty }

        val mood = if (urgent.isEmpty()) AttentionMood.QUIET else AttentionMood.ACTIVE
        val headline = when {
            urgent.isEmpty() -> if (protection == Protection.ON) "Nothing needs your attention right now." else ""   // A18: a calm sentence only when observing
            urgent.size == 1 -> "1 thing needs you now."
            else -> "${urgent.size} things need you now."
        }
        val local = java.time.Instant.ofEpochMilli(now).atZone(zone)
        val hour = local.hour + local.minute / 60f
        val obligations = com.riyo.app.domain.engine.Obligations.Index(all, zone, billLinks)
        val upcoming = ComingUp.of(all, now, zone, snoozed = snoozed, obligations = obligations)
        val dueToday = upcoming.count { it.whenLine == "Today" || it.overdue }
        // The day has a shape: a morning brief and an evening close, only with real numbers.
        val brief = when {
            mood == AttentionMood.ACTIVE -> null
            local.hour in 5..10 && (held != null || dueToday > 0) -> listOfNotNull(
                held?.let { "Overnight: ${things(it.count)} held quietly" },
                if (dueToday > 0) "$dueToday due today" else null,
            ).joinToString(" · ") + "."
            local.hour in 19..23 && waiting.isNotEmpty() -> "${things(waiting.size)} can wait till tomorrow."
            else -> null
        }
        val marks = com.riyo.app.domain.engine.HomeMoments.dayMarks(all, now, zone)
        val untimedDueToday = upcoming.any { (it.whenLine == "Today" || it.overdue) && com.riyo.app.domain.engine.HomeMoments.dateOnly(it.dueAt, zone) }
        val clearUntil = if (mood == AttentionMood.QUIET) com.riyo.app.domain.engine.HomeMoments.clearUntil(marks, untimedDueToday, now, zone) else null
        val ritual = com.riyo.app.domain.engine.HomeMoments.ritual(all, now, zone, lastSeenAt, declined, urgent.size, held?.count ?: 0, snap.filteredToday)
        val subline = when {
            ritual != null -> ritual.line
            brief != null -> brief
            clearUntil != null -> clearUntil
            mood == AttentionMood.QUIET && waiting.isNotEmpty() -> "${things(waiting.size)} ${if (waiting.size == 1) "is" else "are"} waiting, nothing urgent."
            mood == AttentionMood.QUIET -> "You can put your phone down. If something important arrives, it will be here."
            waiting.isNotEmpty() -> "${things(waiting.size)} can wait."
            else -> null
        }

        // Only modes that exist, never the one you're in; Normal only as a way back.
        val actions = buildList {
            if (mode != AttentionMode.FOCUS) add(QuickAction("Focus", AttentionMode.FOCUS))
            if (mode != AttentionMode.SLEEP) add(QuickAction("Wind down", AttentionMode.SLEEP))
            if (mode != AttentionMode.NORMAL) add(QuickAction("Back to Normal", AttentionMode.NORMAL))
        }

        return HomeUiState(
            loaded = true, greeting = greeting, userName = userName, mood = mood, headline = headline, subline = subline,
            urgent = urgent, waiting = waiting, held = held, impact = impact, actions = actions, protection = protection, mode = mode,
            live = LiveEvents.of(all, now), upcoming = upcoming, since = sinceLine(urgent, waiting, lastSeenAt, now, time), hour = hour,
            noticed = Noticing.of(all, model, rules, declined, now), selfCheck = SelfCheck.of(all, now).line,
            billQuestion = obligations.question(now) { n ->
                val label = ComingUp.label(n.event!!.type).let { if (it == "EMI") it else it.lowercase() }
                (if (label.first().lowercaseChar() in "aeiou") "an " else "a ") + label +
                    (n.event.dueAt?.let { " due " + ComingUp.whenLine(it, now, zone).let { w -> if (w == "Today" || w == "Tomorrow") w.lowercase() else w } } ?: "")
            },
            learnedToWait = learnedWait.size,
            tide = com.riyo.app.domain.engine.HomeMoments.tide(urgent.size, waiting.size), lanterns = held?.count ?: 0, marks = marks,
            clearUntil = clearUntil, ritual = ritual,
            asks = com.riyo.app.domain.engine.OpenAsks.of(all, now),
            people = com.riyo.app.domain.engine.HomeMoments.peopleWaiting((urgent + waiting).map { it.thread }, model, now),
        )
    }

    /** "2 new since 3:40 PM · 1 needs you" (only within a day of the last look; nothing on first run). */
    fun sinceLine(urgent: List<HomeThread>, waiting: List<HomeThread>, lastSeenAt: Long, now: Long, time: (Long) -> String): String? {
        if (lastSeenAt <= 0 || now - lastSeenAt > 24 * 3_600_000L || now - lastSeenAt < 60_000L) return null
        val fresh = (urgent + waiting).count { it.thread.latestAt > lastSeenAt }
        val needs = urgent.count { it.thread.latestAt > lastSeenAt }
        return when {
            fresh == 0 -> "Nothing new since ${time(lastSeenAt)}"
            needs > 0 -> "$fresh new since ${time(lastSeenAt)} · $needs ${if (needs == 1) "needs" else "need"} you"
            else -> "$fresh new since ${time(lastSeenAt)}, nothing urgent"
        }
    }

    /** From visibility (Contract v4 Decision 9): anything but observing may miss something. */
    fun protection(v: com.riyo.app.domain.engine.VisibilityState): Protection = when (v) {
        com.riyo.app.domain.engine.VisibilityState.NO_ACCESS -> Protection.NO_ACCESS
        com.riyo.app.domain.engine.VisibilityState.PAUSED -> Protection.PAUSED
        com.riyo.app.domain.engine.VisibilityState.OBSERVING -> Protection.ON
        else -> Protection.MAY_MISS
    }

    /** "18 low-priority items stayed out of your attention today." Factual, never "saved" or "blocked". */
    fun keptOutLine(n: Int) = if (n == 1) "1 low-priority item stayed out of your attention today."
        else "$n low-priority items stayed out of your attention today."

    fun belowUsualLine(ms: Long, type: DayType?) =
        "Your phone use is ${SrioText.duration(ms)} below your usual${type?.let { " ${it.label}" } ?: ""} by this time."
}
