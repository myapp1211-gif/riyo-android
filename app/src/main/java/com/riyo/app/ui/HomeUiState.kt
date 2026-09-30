package com.riyo.app.ui

import com.riyo.app.domain.behaviour.BehaviourMetrics
import com.riyo.app.domain.behaviour.DayType
import com.riyo.app.domain.behaviour.SrioText
import com.riyo.app.domain.behaviour.TodayVsUsual
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.domain.engine.AttentionThread
import com.riyo.app.domain.engine.DashboardSnapshot
import com.riyo.app.domain.engine.ListenerHealth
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
    NO_ACCESS("Riyo can't see notifications"),
    MAY_MISS("Riyo may be missing notifications"),
}

/** One thread on Home: its lead notification (for actions), the thread, and its SAFE summary. */
data class HomeThread(val lead: RiyoNotification, val thread: AttentionThread, val summary: ThreadSummary, val bucket: AttentionBucket)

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
) {
    /** Every string Home may render from notification data (for privacy tests). */
    val strings: List<String> get() = (urgent + waiting).flatMap {
        listOfNotNull(it.summary.title, it.summary.appName, it.summary.countLine, it.summary.timeLine, it.summary.levelLabel, it.summary.why)
    } + listOfNotNull(headline, subline)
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
    ): HomeUiState {
        val plan = snap.plan
        fun threads(b: AttentionBucket) = plan[b].map { n ->
            val t = plan.attentionThread(n)
            HomeThread(n, t, ThreadSummary.of(t, now, time, plan.threadOf(n)), b)
        }
        val urgent = threads(AttentionBucket.NOW)
        val waiting = threads(AttentionBucket.TODAY) + threads(AttentionBucket.LATER)

        // Held quietly: open items rated Low/Noise (kept out of attention), plus what a mode is holding back.
        val filteredOpen = all.count {
            !it.needsAttention && it.level.isFiltered && !it.isPinned && AttentionLifecycle.effectiveState(it, now) == AttentionState.OPEN
        }
        val held = (filteredOpen + snap.waitingQuietly).takeIf { it > 0 }?.let { HeldActivity(it, snap.waitingQuietly) }

        val below = behaviourVsUsual?.let { BehaviourMetrics.available(it) }
        val impact = AttentionImpact(snap.filteredToday, below, behaviourVsUsual?.type).takeIf { !it.isEmpty }

        val mood = if (urgent.isEmpty()) AttentionMood.QUIET else AttentionMood.ACTIVE
        val headline = when {
            urgent.isEmpty() -> "Nothing needs your attention right now."
            urgent.size == 1 -> "1 thing needs you now."
            else -> "${urgent.size} things need you now."
        }
        val subline = when {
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
        )
    }

    fun protection(processingEnabled: Boolean, granted: Boolean, health: ListenerHealth): Protection = when {
        !granted -> Protection.NO_ACCESS
        !processingEnabled -> Protection.PAUSED
        health != ListenerHealth.OK -> Protection.MAY_MISS
        else -> Protection.ON
    }

    /** "18 low-priority items stayed out of your attention today." Factual, never "saved" or "blocked". */
    fun keptOutLine(n: Int) = if (n == 1) "1 low-priority item stayed out of your attention today."
        else "$n low-priority items stayed out of your attention today."

    fun belowUsualLine(ms: Long, type: DayType?) =
        "Your phone use is ${SrioText.duration(ms)} below your usual${type?.let { " ${it.label}" } ?: ""} by this time."
}
