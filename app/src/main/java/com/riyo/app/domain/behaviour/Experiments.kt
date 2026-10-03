package com.riyo.app.domain.behaviour

import java.time.LocalDate

/*
 * Phase 3C — behaviour change the user chooses (docs/PHASE_3C_PLAN.md). Goals and experiments are
 * measured with the same rollups as Srio; nothing here changes the phone. The only intervention
 * Riyo itself can carry out (holding low-priority notifications) needs an explicit preference AND
 * an approval per experiment, and is decided by [HoldPolicy].
 */

enum class MetricKind(val label: String, val unit: String, val lowerIsBetter: Boolean, val windowed: Boolean) {
    CHECKS_IN_WINDOW("estimated phone checks", "checks", true, true),
    SCREEN_IN_WINDOW("screen minutes", "min", true, true),
    SWITCHES_IN_WINDOW("app switches", "switches", true, true),
    LINKED_IN_WINDOW("app opens soon after a notification", "opens", true, true),
    LATE_NIGHT("screen minutes between 11 PM and 5 AM", "min", true, false),
    APP_SESSIONS("sessions of one app", "sessions", true, false),
    LONGEST_STRETCH("longest time in one app without switching", "min", false, false),
    SCREEN_TIME("screen time", "min", true, false),
}

/** What is measured: a metric, and for windowed ones the clock hours [startHour, endHour) (may wrap midnight). */
data class MetricSpec(val kind: MetricKind, val startHour: Int? = null, val endHour: Int? = null, val packageName: String? = null) {
    val hours: List<Int> get() {
        val s = startHour ?: return emptyList(); val e = endHour ?: return emptyList()
        return if (s < e) (s until e).toList() else (s until 24).toList() + (0 until e).toList()
    }
    val window: String? get() = if (startHour != null && endHour != null) SrioText.window(startHour, endHour) else null

    fun describe(label: (String) -> String = { it }): String = when {
        kind == MetricKind.APP_SESSIONS && packageName != null -> "sessions of ${label(packageName)}"
        window != null -> "${kind.label}, $window"
        else -> kind.label
    }

    fun encode(): String = listOf(kind.name, startHour?.toString().orEmpty(), endHour?.toString().orEmpty(), packageName.orEmpty()).joinToString("|")

    companion object {
        fun decode(s: String): MetricSpec? {
            val p = s.split('|')
            val k = MetricKind.entries.firstOrNull { it.name == p.getOrNull(0) } ?: return null
            return MetricSpec(k, p.getOrNull(1)?.toIntOrNull(), p.getOrNull(2)?.toIntOrNull(), p.getOrNull(3)?.ifBlank { null })
        }
    }
}

/** One day, as experiments see it. */
data class DayData(val day: LocalDate, val complete: Boolean, val rollup: DayRollup?, val screenMin: Long?, val appSessions: Map<String, Int>)

object MetricValues {
    /** The metric's value on [d], or null when it wasn't measured that day (never a fake zero). */
    fun value(spec: MetricSpec, d: DayData): Double? {
        val r = d.rollup
        fun sum(v: List<Int>?) = v?.let { l -> spec.hours.sumOf { l[it] }.toDouble() }
        return when (spec.kind) {
            MetricKind.CHECKS_IN_WINDOW -> if (r?.checks == null) null else sum(r.hourChecks)
            MetricKind.SCREEN_IN_WINDOW -> sum(r?.hourScreenMin)
            MetricKind.SWITCHES_IN_WINDOW -> sum(r?.hourSwitches)
            MetricKind.LINKED_IN_WINDOW -> sum(r?.hourLinked)
            MetricKind.LATE_NIGHT -> r?.let { it.lateNightMs / 60_000.0 }
            MetricKind.APP_SESSIONS -> spec.packageName?.let { (d.appSessions[it] ?: 0).toDouble() }?.takeIf { d.appSessions.isNotEmpty() || r != null }
            MetricKind.LONGEST_STRETCH -> r?.let { it.longestMs / 60_000.0 }
            MetricKind.SCREEN_TIME -> d.screenMin?.toDouble()
        }
    }
}

data class MetricBaseline(val median: Double, val low: Double, val high: Double, val days: Int)

enum class Change(val word: String) { LOWER("lower"), ABOUT_THE_SAME("about the same"), HIGHER("higher") }

data class ExperimentResult(
    val value: Double,
    val days: Int,
    val baseline: MetricBaseline?,
    val change: Change?,
    /** Relative change against the baseline median (e.g. -0.43), when there is a baseline. */
    val relative: Double?,
    val confidence: Confidence,
    /** Mean screen minutes a day during it, and the baseline's, for "time available". */
    val screenMin: Double?,
    val baselineScreenMin: Double?,
) {
    /** Minutes less phone use than the baseline, only when lower. */
    val lessScreenMin: Long? get() = if (screenMin != null && baselineScreenMin != null && baselineScreenMin - screenMin >= 5)
        (baselineScreenMin - screenMin).toLong() else null
}

object ExperimentMath {
    const val BASELINE_DAYS = 14
    const val MIN_BASELINE_DAYS = 5

    private fun pct(v: List<Double>, p: Double): Double {
        val s = v.sorted(); val i = p * (s.size - 1)
        val lo = s[i.toInt()]; val hi = s[kotlin.math.ceil(i).toInt()]
        return lo + (hi - lo) * (i - i.toInt())
    }

    /** Your usual before [start]: the last up-to-14 complete measured days. Null when none was measured. */
    fun baseline(spec: MetricSpec, days: List<DayData>, start: LocalDate): MetricBaseline? {
        val v = days.filter { it.complete && it.day < start }.sortedByDescending { it.day }
            .mapNotNull { MetricValues.value(spec, it) }.take(BASELINE_DAYS)
        if (v.isEmpty()) return null
        return MetricBaseline(pct(v, 0.5), pct(v, 0.25), pct(v, 0.75), v.size)
    }

    fun screenBaseline(days: List<DayData>, start: LocalDate): Double? =
        days.filter { it.complete && it.day < start && it.screenMin != null }.sortedByDescending { it.day }.take(BASELINE_DAYS)
            .map { it.screenMin!!.toDouble() }.takeIf { it.isNotEmpty() }?.let { pct(it, 0.5) }

    fun confidence(experimentDays: Int, baselineDays: Int): Confidence = when {
        experimentDays < 3 || baselineDays < MIN_BASELINE_DAYS -> Confidence.INSUFFICIENT_DATA
        experimentDays >= 10 && baselineDays >= 14 -> Confidence.HIGH
        experimentDays >= 5 && baselineDays >= 7 -> Confidence.MEDIUM
        else -> Confidence.LOW
    }

    /** During [from]..[to]: the mean of complete measured days against the baseline, described conservatively. */
    fun result(spec: MetricSpec, baseline: MetricBaseline?, baselineScreenMin: Double?, days: List<DayData>, from: LocalDate, to: LocalDate): ExperimentResult? {
        val during = days.filter { it.complete && it.day >= from && it.day <= to }
        val v = during.mapNotNull { MetricValues.value(spec, it) }
        if (v.isEmpty()) return null
        val mean = v.average()
        val change = baseline?.let {
            when {
                mean < it.low -> Change.LOWER
                mean > it.high -> Change.HIGHER
                else -> Change.ABOUT_THE_SAME
            }
        }
        val screens = during.mapNotNull { it.screenMin?.toDouble() }
        return ExperimentResult(
            mean, v.size, baseline, change,
            baseline?.median?.takeIf { it > 0 }?.let { (mean - it) / it },
            confidence(v.size, baseline?.days ?: 0),
            screens.takeIf { it.isNotEmpty() }?.average(), baselineScreenMin,
        )
    }
}

enum class ExperimentType(val label: String) {
    EVENING_CHECKS("Evening checking"),
    SLEEP("Late-night use"),
    FOCUS_WINDOW("A protected focus period"),
    APP("Repeated opening of one app"),
    NOTIFICATIONS("Notification interruptions"),
    CUSTOM("Your own experiment"),
}

enum class Intervention(val label: String, val description: String) {
    SELF_DIRECTED("Your own plan",
        "You do this yourself (for example, put the phone away or use your phone's Do Not Disturb). Riyo changes nothing; it only measures."),
    HOLD_LOW_PRIORITY("Riyo holds low-priority notifications",
        "During this window, Riyo keeps notifications it rated Low out of your notification shade until the window ends, then Android shows them again. " +
            "Calls, alarms, codes, money, security, important people and anything Riyo rated higher always come through. " +
            "Android limitation: the app's sound or vibration has already played by the time Riyo sees it; this doesn't make your phone silent."),
}

enum class ExperimentStatus { PROPOSED, ACTIVE, COMPLETED, STOPPED, EXPIRED }
enum class GoalStatus { ACTIVE, COMPLETED, PAUSED, CANCELLED, EXPIRED }
enum class Feedback(val label: String) { USEFUL("Yes"), NOT_USEFUL("No"), NOT_SURE("Not sure") }
enum class Ease(val label: String) { EASY("Easy"), OK("OK"), HARD("Difficult") }

/** Where the time went: only ever what the user says. */
enum class TimeUse(val label: String) { WORK("Work"), EXERCISE("Exercise"), FAMILY("Family"), LEARNING("Learning"), REST("Rest"), HOBBY("Hobby"), OTHER("Something else") }

data class Experiment(
    val id: Long = 0,
    val goalId: Long? = null,
    val type: ExperimentType,
    val title: String,
    val hypothesis: String,
    val intervention: Intervention,
    val metric: MetricSpec,
    val target: Double?,
    val durationDays: Int,
    val startDay: LocalDate,
    val status: ExperimentStatus,
    val baseline: MetricBaseline?,
    val baselineScreenMin: Double?,
    val approvedAt: Long?,
    val result: ExperimentResult? = null,
    val feedback: Feedback? = null,
    val ease: Ease? = null,
    val keep: Boolean? = null,
    val timeUse: List<TimeUse> = emptyList(),
    val heldCount: Int = 0,
    val createdAt: Long,
) {
    val endDay: LocalDate get() = startDay.plusDays(durationDays - 1L)
    fun dayNumber(today: LocalDate): Int = (java.time.temporal.ChronoUnit.DAYS.between(startDay, today) + 1).toInt().coerceIn(1, durationDays)
    fun daysLeft(today: LocalDate): Int = (java.time.temporal.ChronoUnit.DAYS.between(today, endDay)).toInt().coerceAtLeast(0)
    /** The hold window applies only while ACTIVE, approved, on its days, for the hold intervention. */
    fun holdsAt(day: LocalDate, hour: Int): Boolean =
        status == ExperimentStatus.ACTIVE && approvedAt != null && intervention == Intervention.HOLD_LOW_PRIORITY &&
            !day.isBefore(startDay) && !day.isAfter(endDay) && hour in metric.hours
}

data class Goal(
    val id: Long = 0,
    val title: String,
    val metric: MetricSpec,
    val baseline: MetricBaseline?,
    val target: Double,
    val startDay: LocalDate,
    val endDay: LocalDate?,
    val status: GoalStatus,
    val createdAt: Long,
)

object Goals {
    /** Where a goal is: the mean of the last up-to-7 complete measured days since it started. */
    fun current(g: Goal, days: List<DayData>): Pair<Double, Int>? {
        val v = days.filter { it.complete && !it.day.isBefore(g.startDay) }.sortedByDescending { it.day }.take(7)
            .mapNotNull { MetricValues.value(g.metric, it) }
        return if (v.isEmpty()) null else v.average() to v.size
    }

    fun met(g: Goal, current: Double): Boolean = if (g.metric.kind.lowerIsBetter) current <= g.target else current >= g.target

    /** 0..1 of the way from the baseline to the target (for a calm progress bar). */
    fun progress(g: Goal, current: Double): Float {
        val b = g.baseline?.median ?: return 0f
        val span = g.target - b
        return if (span == 0.0) 1f else ((current - b) / span).toFloat().coerceIn(0f, 1f)
    }
}

/** A proposal, always tied to evidence from an active pattern. Not stored until the user tries it. */
data class Suggestion(
    val key: String,
    val type: ExperimentType,
    val title: String,
    val noticed: String,
    val hypothesis: String,
    val metric: MetricSpec,
    val interventions: List<Intervention>,
    val confidence: Confidence,
)

/** Explicit feedback only: what the user accepted, declined, and found useful. Bounded, visible, resettable. */
data class SuggestionMemory(
    val accepted: Map<ExperimentType, Int> = emptyMap(),
    val declined: Map<ExperimentType, Int> = emptyMap(),
    val useful: Map<ExperimentType, Int> = emptyMap(),
    val notUseful: Map<ExperimentType, Int> = emptyMap(),
    /** Suggestion key → hidden until. */
    val hidden: Map<String, Long> = emptyMap(),
) {
    /** Declined twice → not suggested again until reset. */
    fun allows(t: ExperimentType): Boolean = (declined[t] ?: 0) < 2
    fun score(t: ExperimentType): Int = (accepted[t] ?: 0) + 2 * (useful[t] ?: 0) - 2 * (notUseful[t] ?: 0) - (declined[t] ?: 0)
}

object Suggestions {
    /**
     * Only from active patterns at MEDIUM confidence or better; never a type the user declined twice,
     * a hidden one, or one already running. Types the user found useful come first.
     */
    fun from(
        patterns: List<BehaviourPattern>,
        memory: SuggestionMemory,
        active: List<Experiment>,
        now: Long,
        label: (String) -> String = { it },
    ): List<Suggestion> = patterns.filter { it.confidence >= Confidence.MEDIUM }.mapNotNull { p ->
        val e = p.evidence
        val days = "${e.observedDays} of your last ${e.consideredDays} ${p.dayType.plural}"
        when (p.type) {
            PatternType.TIME_WINDOW_CHECKING -> Suggestion("s:${p.key}", ExperimentType.EVENING_CHECKS,
                "Fewer checks, ${SrioText.window(p.startHour!!, p.endHour!!)}",
                "You had around ${e.typical} estimated checks between ${SrioText.window(p.startHour, p.endHour)} on $days.",
                "Reducing interruptions in this window may reduce repeated checking in it.",
                MetricSpec(MetricKind.CHECKS_IN_WINDOW, p.startHour, p.endHour), Intervention.entries, p.confidence)
            PatternType.LATE_NIGHT_USE -> Suggestion("s:${p.key}", ExperimentType.SLEEP, "Protect late-night time",
                "Around ${e.typical} minutes on screen between 11 PM and 5 AM on $days.",
                "Keeping the phone out of the late evening may reduce late-night use.",
                MetricSpec(MetricKind.LATE_NIGHT), listOf(Intervention.SELF_DIRECTED), p.confidence)
            PatternType.REPEATED_SHORT_SESSIONS -> Suggestion("s:${p.key}", ExperimentType.APP,
                "Fewer repeated opens of ${label(e.packageName!!)}",
                "${label(e.packageName)} had runs of short, repeated sessions on $days.",
                "Deciding when to open it may reduce repeated short sessions.",
                MetricSpec(MetricKind.APP_SESSIONS, packageName = e.packageName), listOf(Intervention.SELF_DIRECTED), p.confidence)
            PatternType.HIGH_CONTEXT_SWITCHING -> Suggestion("s:${p.key}", ExperimentType.FOCUS_WINDOW,
                "A protected period, ${SrioText.window(p.startHour!!, p.endHour!!)}",
                "Around ${e.typical} app switches between ${SrioText.window(p.startHour, p.endHour)} on $days.",
                "Protecting this window from interruptions may reduce switching in it.",
                MetricSpec(MetricKind.SWITCHES_IN_WINDOW, p.startHour, p.endHour), Intervention.entries, p.confidence)
            PatternType.NOTIFICATION_LINKED -> Suggestion("s:${p.key}", ExperimentType.NOTIFICATIONS, "Fewer notification interruptions, 8–10 PM",
                "Around ${e.typical}% of notification bursts were followed by opening that app within 2 minutes, on $days.",
                "Holding low-priority notifications may reduce app opens that follow them.",
                MetricSpec(MetricKind.LINKED_IN_WINDOW, 20, 22), Intervention.entries, p.confidence)
            else -> null
        }
    }.sortedByDescending { it.confidence }.distinctBy { it.type to it.metric }.filter { s ->
        memory.allows(s.type) && (memory.hidden[s.key] ?: 0L) <= now &&
            active.none { it.status == ExperimentStatus.ACTIVE && (it.type == s.type && it.metric == s.metric) }
    }.sortedByDescending { memory.score(it.type) }.take(3)
}

/** What counts as "low priority" for holding: rated Low or Noise and nothing that must come through. */
object HoldPolicy {
    /**
     * @param allowed the user's "Riyo may hold notifications for approved experiments" preference
     * @param protected safety-critical, a call/alarm, a code, money, a prioritised person/app, pinned, ongoing
     * @return how long to hold (until the window ends), or null to leave it alone
     */
    fun holdFor(level: com.riyo.app.domain.model.PriorityLevel, protected: Boolean, allowed: Boolean, experiments: List<Experiment>,
                now: Long, zone: java.time.ZoneId): Long? {
        if (!allowed || protected) return null
        if (level != com.riyo.app.domain.model.PriorityLevel.LOW && level != com.riyo.app.domain.model.PriorityLevel.NOISE) return null
        val t = java.time.Instant.ofEpochMilli(now).atZone(zone)
        val e = experiments.firstOrNull { it.holdsAt(t.toLocalDate(), t.hour) } ?: return null
        // Hold until the end of the window (the next time the hour leaves it).
        var end = t.withMinute(0).withSecond(0).withNano(0).plusHours(1)
        while (end.hour in e.metric.hours && end.isBefore(t.plusDays(1))) end = end.plusHours(1)
        return end.toInstant().toEpochMilli() - now
    }
}

/** Experiment and goal words: facts, no judgement, never "caused", "saved" or "reclaimed". */
object ExperimentText {
    fun number(v: Double, unit: String): String {
        val n = if (v >= 10 || v == Math.floor(v)) Math.round(v).toString() else String.format(java.util.Locale.US, "%.1f", v)
        return if (unit == "min") SrioText.duration((v * 60_000).toLong()) else "$n $unit"
    }

    fun resultLine(e: Experiment, r: ExperimentResult, label: (String) -> String = { it }): String {
        val what = e.metric.describe(label)
        val b = r.baseline ?: return "Not enough data before it started to compare: ${number(r.value, e.metric.kind.unit)} a day on average during it ($what)."
        return when (r.change) {
            Change.LOWER, Change.HIGHER -> "Your ${what} ${if (r.change == Change.LOWER) "were lower" else "were higher"} during the experiment: " +
                "${number(r.value, e.metric.kind.unit)} a day on average, against your usual ${number(b.median, e.metric.kind.unit)}."
            else -> "Your $what were about the same as your usual during the experiment (${number(r.value, e.metric.kind.unit)} a day, usual ${number(b.median, e.metric.kind.unit)})."
        }
    }

    /** Only when the change is outside your usual range AND confidence is medium or better. */
    fun coincided(r: ExperimentResult): String? =
        if (r.change != null && r.change != Change.ABOUT_THE_SAME && r.confidence >= Confidence.MEDIUM) "The change coincided with the experiment." else null

    fun lessScreen(r: ExperimentResult): String? = r.lessScreenMin?.let { "${SrioText.duration(it * 60_000)} less phone use a day than your baseline." }

    fun percent(r: ExperimentResult): String? = r.relative?.let { val p = Math.round(it * 100); if (p > 0) "+$p%" else "$p%" }
}

/** What must always come through, whatever an experiment says. */
object HoldProtection {
    /** Android notification categories never held (calls, alarms, reminders, calendar events). */
    val CATEGORIES = setOf("call", "alarm", "reminder", "event")

    fun isProtected(n: com.riyo.app.domain.model.RiyoNotification, androidCategory: String?): Boolean =
        androidCategory in CATEGORIES ||
            com.riyo.app.domain.engine.AttentionPlanner.isSafetyCritical(n) ||
            n.event?.type == com.riyo.app.domain.model.EventType.OTP ||
            n.event?.type?.isFinancial == true ||
            n.isPinned ||
            // Android hid the words (a code, a bank alert, anything it judged sensitive): Riyo can't tell what it is, so it
            // never takes it out of the shade or holds it on a guess.
            com.riyo.app.domain.engine.TextSignals.isHidden(n.title, n.text)
}

/** A measure over your recent week against your own earlier weeks. Direction words only, no verdict. */
data class Trend(val label: String, val unit: String, val recent: Double, val earlier: Double, val recentDays: Int, val earlierDays: Int) {
    val relative: Double? get() = if (earlier > 0) (recent - earlier) / earlier else null
}

object Trends {
    const val MIN_DAYS = 5

    /** Last 7 complete days vs the 21 complete days before them (medians); only measures with enough of both. */
    fun of(days: List<DayData>, today: LocalDate): List<Trend> {
        val complete = days.filter { it.complete && it.day < today }
        val recent = complete.filter { it.day >= today.minusDays(7) }
        val earlier = complete.filter { it.day < today.minusDays(7) && it.day >= today.minusDays(28) }
        fun med(v: List<Double>) = v.sorted().let { s -> if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2 }
        fun trend(label: String, unit: String, f: (DayData) -> Double?): Trend? {
            val a = recent.mapNotNull(f); val b = earlier.mapNotNull(f)
            return if (a.size < MIN_DAYS || b.size < MIN_DAYS) null else Trend(label, unit, med(a), med(b), a.size, b.size)
        }
        return listOfNotNull(
            trend("Runs of repeated short sessions", "a day") { it.rollup?.repeatedRuns?.toDouble() },
            trend("Estimated phone checks", "a day") { it.rollup?.checks?.toDouble() },
            trend("Longest uninterrupted stretch", "min") { it.rollup?.let { r -> r.longestMs / 60_000.0 } },
            trend("App opens soon after a notification", "a day") { it.rollup?.linked?.toDouble() },
            trend("Late-night screen time", "min") { it.rollup?.let { r -> r.lateNightMs / 60_000.0 } },
            trend("Screen time", "min") { it.screenMin?.toDouble() },
        )
    }

    /** "Days needed" for trends, when there aren't enough yet. */
    fun needed(days: List<DayData>, today: LocalDate): Int {
        val earlier = days.count { it.complete && it.day < today.minusDays(7) && it.day >= today.minusDays(28) }
        return (MIN_DAYS - earlier).coerceAtLeast(0)
    }
}
