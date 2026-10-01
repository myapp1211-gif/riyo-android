package com.riyo.app.domain.life

import com.riyo.app.domain.behaviour.Confidence
import com.riyo.app.domain.behaviour.DayType
import java.time.LocalDate

/*
 * LIFE TREE — domain models (see docs/LIFE_TREE_PLAN.md).
 *
 * Riyo observes. Srio understands. Life Tree reflects. The user decides.
 *
 * Everything here is an aggregate of real, local measurements. A null field means UNKNOWN and is
 * shown as unknown; nothing is ever filled with a guess. None of these are health diagnoses.
 */

/** How much Life Tree actually knows. */
enum class Completeness(val label: String, val sentence: String) {
    FULL("Full", ""),
    PARTIAL("Partial", "Some of your days are only partly measured."),
    LIMITED("Notifications only", "This view currently reflects notification behaviour, not full phone usage."),
    INSUFFICIENT("Forming", "Your picture is still forming."),
}

/** Life domains: the tree's branches. A branch with no real measurement is UNKNOWN, never assumed. */
enum class Domain(val label: String, val basis: String) {
    WORK("Work", "Time in apps you or Riyo know as work and productivity."),
    RELATIONSHIPS("Relationships", "Time in messaging and social apps. It shows time, not how meaningful it was."),
    BODY("Body", "Steps from your phone's step counter, only if you allowed it (counts while you carry your phone)."),
    LEARNING("Learning", "Time in learning, news and reading apps."),
    REST("Rest", "Your estimated rest window, from overnight phone inactivity. Not a sleep measurement."),
    CREATION("Creation", "Time in photo and camera apps."),
    DIGITAL("Play", "Time in video, music and game apps."),
    PERSONAL("Life admin", "Time in money, shopping, maps and travel apps."),
}

/** One day, aggregated. Day D's rest window is the night that ENDS on the morning of D. */
data class LifeDay(
    val day: LocalDate,
    /** Share of the day actually measured from Android's usage records (0 = none). */
    val coverage: Float,
    val screenMs: Long? = null,
    val unlocks: Int? = null,
    val checks: Int? = null,
    val switches: Int? = null,
    val repeatedRuns: Int? = null,
    val longestFocusMs: Long? = null,
    /** Single-app stretches of 25 minutes or more. */
    val focusStretches: Int? = null,
    /** Screen time 11 PM–5 AM. */
    val lateNightMs: Long? = null,
    /** First / last screen use (minutes after midnight; last may exceed 1440 when past midnight). */
    val firstUseMin: Int? = null,
    val lastUseMin: Int? = null,
    val restStart: Long? = null,
    val restEnd: Long? = null,
    val restMs: Long? = null,
    /** Phone-free waking time (7 AM–11 PM, gaps of 5+ minutes). */
    val awayMs: Long? = null,
    val longestAwayMs: Long? = null,
    /** Minutes per domain from categorised apps; absent domains are unknown for this day. */
    val domainMinutes: Map<Domain, Int> = emptyMap(),
    val notifSurfaced: Int? = null,
    val notifHeld: Int? = null,
    val steps: Int? = null,
    /** Estimated walking minutes (≈100 steps a minute); a proxy, labelled as such. */
    val activeMin: Int? = null,
    val hourScreenMin: List<Int>? = null,
    val focusModeMs: Long? = null,
    /** The rest window is a real sleep record (Health Connect), not the phone-inactivity estimate. */
    val restMeasured: Boolean = false,
    /** Minutes of exercise sessions (Health Connect), or null when not allowed. */
    val exerciseMin: Int? = null,
) {
    val type: DayType get() = DayType.of(day)
    val measured: Boolean get() = coverage >= 0.5f
}

enum class Season(val label: String, val meaning: String) {
    SPRING("Spring", "Growth: several of your patterns have been moving in a direction you've been building."),
    SUMMER("Summer", "Steady and full: a stable rhythm with active or focused days."),
    AUTUMN("Autumn", "Transition: a pattern that was settled has been changing."),
    WINTER("Winter", "A quieter stretch: less activity, focus and variety than your usual."),
}

/** Behavioural, never clinical. */
enum class LifeMood(val label: String) {
    FORMING("Forming"), CALM("Calm"), RESTORATIVE("Restorative"), ACTIVE("Active"), FOCUSED("Focused"),
    FRAGMENTED("Fragmented"), DIGITALLY_HEAVY("Digitally full"), LATE_RHYTHM("Late rhythm"),
    RECOVERING("Recovering"), UNSTABLE_RHYTHM("Changing rhythm"), BALANCED("Balanced"),
}

/** The atmosphere's behavioural overlay (time of day comes from the real sun). */
enum class Atmosphere(val label: String) {
    CLEAR("Clear"), STILL("Still"), WIND("Wind"), MIST("Mist"), RESTLESS_NIGHT("Restless night"), SOFT_CLOUD("Soft cloud"),
}

/** Each day is a leaf. No good or bad leaves: shapes differ, judgements don't. */
enum class LeafType(val label: String) {
    STABLE("A steady day"), FOCUSED("A focused day"), ACTIVE("An active day"), CONNECTED("A connected day"),
    DIGITALLY_FULL("A digitally full day"), FRAGMENTED("A fragmented day"), RECOVERY("A restful day"), MIXED("A mixed day"),
}

enum class BranchState(val label: String) { GROWING("Growing"), STABLE("Steady"), QUIET("Quiet"), MORE_ACTIVE("More active"), RECOVERING("Recovering"), UNKNOWN("Not measured") }

/** The cached daily state (table life_snapshots). Smooth fields carry yesterday's value forward. */
data class LifeState(
    val day: LocalDate,
    val mood: LifeMood,
    /** 0..1 slow (EMA): recovery foundations. Null = unknown. */
    val root: Float?,
    /** 0..1 slow (EMA): overall rhythm stability. */
    val trunk: Float?,
    /** 0..1: rest window vs your own usual (estimated). */
    val water: Float?,
    val branches: Map<Domain, BranchState>,
    val leaf: LeafType?,
    val season: Season?,
    val seasonSince: LocalDate?,
    /** The season trying to take over, and since when (hysteresis). */
    val seasonCandidate: Season?,
    val candidateSince: LocalDate?,
    val atmosphere: Atmosphere,
    val atmosphereIntensity: Float,
    val confidence: Confidence,
    val completeness: Completeness,
    val evidenceCount: Int,
    /** 0..1 how much the tree has grown (days of real measurement). */
    val growth: Float,
    /** 0..1 how rich the soil is (fallen leaves of fragmented days, composted). */
    val soil: Float,
    /** Minutes a day returned to life above your usual (evidence-based), or null. */
    val returnedMin: Int?,
)
