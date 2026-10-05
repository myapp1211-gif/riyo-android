package com.riyo.app.domain.mirror

import com.riyo.app.evidence.CoverageInterval
import com.riyo.app.evidence.CoverageRules
import com.riyo.app.evidence.CoverageState
import com.riyo.app.evidence.Window
import java.time.Instant
import java.time.LocalDate
import kotlin.math.roundToInt

/** Content-free inputs taken from published evidence (2A). [evidenceId] lets every statement point back at its records. */
data class HourCount(val start: Long, val end: Long, val count: Long, val evidenceId: String)
data class Stretch(val start: Long, val end: Long, val evidenceId: String)

data class MirrorInputs(
    /** NOTIFICATION_SUMMARY `received`, one per app per hour. */
    val notifications: List<HourCount>,
    val dioCoverage: List<CoverageInterval>,
    /** ATTENTION_WINDOW `checks` (present only for fully covered hours). */
    val checks: List<HourCount>,
    val fioCoverage: List<CoverageInterval>,
    /** QUIET_PERIOD records (≥ 30 min, inside COVERED Fio time). */
    val stretches: List<Stretch>,
)

/** One day of "The week's shape" (Level A). A rate is null when the day is below coverage: never zero, never absent. */
data class DayShape(
    val date: LocalDate, val hours: Int,
    val dioCoveredHours: Int, val notifications: Long, val notificationsPerHour: Double?,
    val fioCoveredHours: Int, val checks: Long, val checksPerHour: Double?,
)

/** A statement that passed every rule (Freeze §19). [values] are what fills the wording; [evidenceIds] are what it rests on. */
data class MirrorStatement(
    val template: MirrorTemplate,
    val ratio: Double?,
    val date: LocalDate,
    val values: Map<String, String>,
    val evidenceIds: Set<String>,
    val text: String,
    val why: String,
)

data class MirrorResult(
    val week: MirrorWeek,
    val paramsVersion: Int,
    val statements: List<MirrorStatement>,
    val shape: List<DayShape>,
    /** N5: eligible observed stretches for the one timeline (same rule as C4), chronological. */
    val timelineStretches: List<Stretch>,
    /** Riyo had limited visibility into part of the week (any day below coverage in either domain). */
    val limitedVisibility: Boolean,
)

/**
 * Tio for 2C-1. Fixed, versioned, deterministic, symmetric and not personalised (Freeze §19): for each template check
 * eligibility (coverage, minimum count, covered hours) → thresholds (absolute and relative) → rank (N2) → cap with one
 * statement per measure (N3) → render, or "Nothing stood out".
 */
object MirrorEngine {

    private class Day(val date: LocalDate, val hours: List<Window>, val covered: List<Window>, val count: Long, val ids: Set<String>) {
        fun coverage() = covered.size.toDouble() / hours.size
        fun rate(): Double = count.toDouble() / covered.size
    }

    private fun day(week: MirrorWeek, date: LocalDate, cov: List<CoverageInterval>, counts: List<HourCount>): Day {
        val hours = week.hours(date)
        val covered = hours.filter { CoverageRules.stateOver(cov, it.start, it.end) == CoverageState.COVERED }
        val starts = covered.map { it.start }.toSet()
        val inCovered = counts.filter { it.start in starts }
        return Day(date, hours, covered, inCovered.sumOf { it.count }, inCovered.map { it.evidenceId }.toSet())
    }

    fun generate(week: MirrorWeek, inputs: MirrorInputs, params: MirrorParams = MirrorParams.CURRENT,
                 templatesOff: Set<MirrorTemplate> = emptySet()): MirrorResult {
        val dio = week.days.map { day(week, it, inputs.dioCoverage, inputs.notifications) }
        val fio = week.days.map { day(week, it, inputs.fioCoverage, inputs.checks) }
        fun usable(d: Day) = d.covered.isNotEmpty() && d.coverage() >= params.dayCoverage
        val dioUsable = dio.filter(::usable)
        val fioUsable = fio.filter(::usable)
        val eligibleStretches = eligibleStretches(week, inputs, params)

        val candidates = ArrayList<MirrorStatement>()
        // Global floor (M5): at least 4 usable days of the template's own domain (each template is single-domain).
        if (dioUsable.size >= params.minUsableDays) {
            c1(dioUsable, params)?.let(candidates::add)
            c2(week, dio, params)?.let(candidates::add)
            c3(week, dioUsable, inputs, params)?.let(candidates::add)
        }
        if (fioUsable.size >= params.minUsableDays) {
            c4(week, eligibleStretches, params)?.let(candidates::add)
            c5(fioUsable, params)?.let(candidates::add)
        }
        val shape = week.days.indices.map { i ->
            DayShape(week.days[i], dio[i].hours.size,
                dio[i].covered.size, dio[i].count, if (usable(dio[i])) dio[i].rate() else null,
                fio[i].covered.size, fio[i].count, if (usable(fio[i])) fio[i].rate() else null)
        }
        return MirrorResult(week, params.version, select(candidates.filter { it.template !in templatesOff }, params), shape,
            eligibleStretches, limitedVisibility = dio.any { !usable(it) } || fio.any { !usable(it) })
    }

    // ------------------------------------------------------------------ selection (N2, N3, P1, P15)

    /**
     * Comparison templates by effect ratio, highest first; ratios within the tie tolerance count as equal and go to the
     * earlier date, then template order. C4 (no ratio) after them. One per measure, at most [MirrorParams.maxStatements].
     */
    fun select(candidates: List<MirrorStatement>, params: MirrorParams): List<MirrorStatement> {
        val ordered = ArrayList<MirrorStatement>()
        val pool = candidates.filter { it.template.hasRatio }.toMutableList()
        while (pool.isNotEmpty()) {
            val best = pool.maxOf { it.ratio!! }
            val pick = pool.filter { it.ratio!! >= best * (1 - params.tie) }.minWith(compareBy<MirrorStatement>({ it.date }, { it.template.ordinal }))
            ordered += pick; pool.remove(pick)
        }
        ordered += candidates.filter { !it.template.hasRatio }.sortedWith(compareBy({ it.date }, { it.template.ordinal }))
        val used = HashSet<Measure>()
        return ordered.filter { used.add(it.template.measure) }.take(params.maxStatements)
    }

    /** The earliest day within the tie tolerance of the extreme (P15, earlier date wins). */
    private fun extreme(days: List<Day>, highest: Boolean, params: MirrorParams): Day {
        val target = if (highest) days.maxOf { it.rate() } else days.minOf { it.rate() }
        return days.filter { if (highest) it.rate() >= target * (1 - params.tie) else it.rate() <= target * (1 + params.tie) }.minBy { it.date }
    }

    private fun coverageWords(d: Day) = "${MirrorFormat.day(d.date)} (${d.covered.size} of ${d.hours.size} hours covered)"

    // ------------------------------------------------------------------ C1 / C5: highest and lowest day per covered hour

    private fun extremes(t: MirrorTemplate, usable: List<Day>, minCount: Int, params: MirrorParams, unit: String): MirrorStatement? {
        val days = usable.filter { it.count >= minCount }
        if (days.size < 2) return null
        val hi = extreme(days, highest = true, params)
        val lo = extreme(days, highest = false, params)
        if (hi.date == lo.date) return null
        val ratio = hi.rate() / lo.rate()
        if (hi.rate() - lo.rate() < params.minAbsPerHour || ratio < params.minRatio) return null
        val values = mapOf("day1" to MirrorFormat.day(hi.date), "x" to MirrorFormat.rate(hi.rate()), "day2" to MirrorFormat.day(lo.date), "y" to MirrorFormat.rate(lo.rate()))
        val why = "${t.definition}. Shown when the highest day is at least ${params.minRatio} times and at least ${MirrorFormat.rate(params.minAbsPerHour)} an hour " +
            "above the lowest, and each day had at least $minCount $unit and at least ${(params.dayCoverage * 100).roundToInt()}% of its hours covered. " +
            "Compared: ${coverageWords(hi)} and ${coverageWords(lo)}. ${MirrorText.WHY_END}"
        return MirrorStatement(t, ratio, minOf(hi.date, lo.date), values, hi.ids + lo.ids, t.render(values), why)
    }

    private fun c1(usable: List<Day>, p: MirrorParams) = extremes(MirrorTemplate.C1, usable, p.notifMinCount, p, "notifications")
    private fun c5(usable: List<Day>, p: MirrorParams) = extremes(MirrorTemplate.C5, usable, p.checksMinCount, p, "phone checks")

    // ------------------------------------------------------------------ C2: Monday–Friday vs Saturday–Sunday (M4)

    private fun c2(week: MirrorWeek, dio: List<Day>, p: MirrorParams): MirrorStatement? {
        fun group(days: List<Day>): Triple<Int, Int, Long> = Triple(days.sumOf { it.hours.size }, days.sumOf { it.covered.size }, days.sumOf { it.count })
        val weekdays = dio.take(5); val weekend = dio.drop(5)
        val (wkH, wkC, wkN) = group(weekdays); val (weH, weC, weN) = group(weekend)
        if (wkC < p.c2MinCoveredHours || weC < p.c2MinCoveredHours) return null
        if (wkC.toDouble() / wkH < p.dayCoverage || weC.toDouble() / weH < p.dayCoverage) return null
        if (wkN < p.notifMinCount || weN < p.notifMinCount) return null
        val a = wkN.toDouble() / wkC; val b = weN.toDouble() / weC
        val ratio = maxOf(a, b) / minOf(a, b)
        if (kotlin.math.abs(a - b) < p.minAbsPerHour || ratio < p.minRatio) return null
        val values = mapOf("x" to MirrorFormat.rate(a), "y" to MirrorFormat.rate(b))
        val why = "${MirrorTemplate.C2.definition}. Shown when one group is at least ${p.minRatio} times and at least ${MirrorFormat.rate(p.minAbsPerHour)} an hour " +
            "above the other, each group had at least ${p.notifMinCount} notifications, at least ${p.c2MinCoveredHours} covered hours and at least " +
            "${(p.dayCoverage * 100).roundToInt()}% of its hours covered. Compared: Monday–Friday ($wkC of $wkH hours covered) and " +
            "Saturday–Sunday ($weC of $weH hours covered). ${MirrorText.WHY_END}"
        return MirrorStatement(MirrorTemplate.C2, ratio, week.monday, values, dio.flatMap { it.ids }.toSet(), MirrorTemplate.C2.render(values), why)
    }

    // ------------------------------------------------------------------ C3: share of a day within a fixed clock window (P13)

    private fun c3(week: MirrorWeek, usable: List<Day>, inputs: MirrorInputs, p: MirrorParams): MirrorStatement? {
        val best = usable.filter { it.count >= p.notifMinCount }.flatMap { d ->
            ClockWindow.entries.mapNotNull { cw ->
                fun inWindow(w: Window) = Instant.ofEpochMilli(w.start).atZone(week.zone).hour.let { it >= cw.fromHour && it < cw.toHourExclusive }
                val wHours = d.hours.filter(::inWindow)
                val wCovered = d.covered.filter(::inWindow)
                if (wHours.isEmpty() || wCovered.size.toDouble() / wHours.size < p.dayCoverage) return@mapNotNull null
                val starts = wCovered.map { it.start }.toSet()
                val inWin = inputs.notifications.filter { it.start in starts }
                val share = inWin.sumOf { it.count }.toDouble() / d.count
                val lengthShare = wHours.size.toDouble() / d.hours.size
                if (share < p.c3MinShare || share <= lengthShare) return@mapNotNull null
                Triple(d, cw, share) to share / lengthShare
            }
        }
        if (best.isEmpty()) return null
        val top = best.maxOf { it.second }
        val (pick, ratio) = best.filter { it.second >= top * (1 - p.tie) }.minWith(compareBy({ it.first.first.date }, { it.first.second.ordinal }))
        val (d, cw, share) = pick
        val values = mapOf("day1" to MirrorFormat.day(d.date), "p" to (share * 100).toInt().toString(), "window" to MirrorFormat.window(cw))
        val why = "${MirrorTemplate.C3.definition}. Shown when at least ${(p.c3MinShare * 100).roundToInt()}% of that day's notifications fall in the window, " +
            "more than the window's share of the day's hours, the day had at least ${p.notifMinCount} notifications, and the day and the window each had at " +
            "least ${(p.dayCoverage * 100).roundToInt()}% of their hours covered. Compared: ${coverageWords(d)}, window ${MirrorFormat.window(cw)}. ${MirrorText.WHY_END}"
        return MirrorStatement(MirrorTemplate.C3, ratio, d.date, values, d.ids, MirrorTemplate.C3.render(values), why)
    }

    // ------------------------------------------------------------------ C4: longest observed stretch without a phone check (M7, N1)

    /** N1: start and end on the same local day, both within 06:00–23:00; ≥ 30 min; wholly COVERED. Chronological. */
    fun eligibleStretches(week: MirrorWeek, inputs: MirrorInputs, p: MirrorParams): List<Stretch> = inputs.stretches.filter { s ->
        val a = Instant.ofEpochMilli(s.start).atZone(week.zone); val b = Instant.ofEpochMilli(s.end).atZone(week.zone)
        val from = java.time.LocalTime.MIDNIGHT.plusMinutes(p.c4WindowStartMinute.toLong())
        val to = java.time.LocalTime.MIDNIGHT.plusMinutes(p.c4WindowEndMinute.toLong())
        s.start >= week.start && s.end <= week.end && a.toLocalDate() == b.toLocalDate() &&
            !a.toLocalTime().isBefore(from) && !b.toLocalTime().isAfter(to) && s.end - s.start >= p.c4MinMs &&
            CoverageRules.stateOver(inputs.fioCoverage, s.start, s.end) == CoverageState.COVERED
    }.sortedBy { it.start }

    private fun c4(week: MirrorWeek, eligible: List<Stretch>, p: MirrorParams): MirrorStatement? {
        if (eligible.isEmpty()) return null
        val longest = eligible.maxOf { it.end - it.start }
        val s = eligible.filter { it.end - it.start >= longest * (1 - p.tie) }.minBy { it.start }
        val date = week.dateOf(s.start)
        val values = mapOf("day1" to MirrorFormat.day(date), "start" to MirrorFormat.clock(s.start, week.zone),
            "end" to MirrorFormat.clock(s.end, week.zone), "duration" to MirrorFormat.duration(s.end - s.start))
        val why = "${MirrorTemplate.C4.definition}. Shown when such a stretch lasted at least ${MirrorFormat.duration(p.c4MinMs)} and Riyo observed all of it. " +
            "Stretches that cross midnight or fall outside 06:00–23:00 are not counted. ${MirrorText.WHY_END}"
        return MirrorStatement(MirrorTemplate.C4, null, date, values, setOf(s.evidenceId), MirrorTemplate.C4.render(values), why)
    }
}
