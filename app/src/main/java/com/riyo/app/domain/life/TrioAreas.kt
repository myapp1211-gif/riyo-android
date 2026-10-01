package com.riyo.app.domain.life

import com.riyo.app.domain.access.AccessKind
import com.riyo.app.domain.behaviour.SrioText
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.sqrt

/*
 * WHAT SHAPES YOUR TREE — the six core areas of Trio and how much each one shapes the tree.
 *
 * The weights decide two things only: how strongly an area moves the tree, and which change Trio talks
 * about first. They are never added up into a number: Trio has no life score, no level, no grade.
 * Every reading compares you with your own usual, never with anyone else, and says what it is based
 * on (measured, estimated, or what you told Riyo). Missing data is said, never guessed; its weight
 * goes to the areas Riyo can see.
 */

enum class LifeArea(
    val title: String,
    /** How much this area shapes the tree (they sum to 100). Importance, not a score. */
    val weight: Int,
    val measures: String,
    val treePart: String,
    val sources: String,
) {
    REST("Rest and sleep", 25, "How long and when you sleep, against your own usual.", "the pond and the glow of the roots",
        "Sleep from Health Connect if you allow it; otherwise an estimate from overnight phone inactivity."),
    RHYTHM("Rhythm", 20, "How regular your days are: when they start and end.", "the roots and the trunk",
        "When your days start and end on your phone (Srio), and your sleep times if allowed."),
    MOVEMENT("Movement", 15, "Steps, workouts and active time.", "the body branch and the size of the leaves",
        "Steps and exercise from Health Connect, or your phone's step counter, if you allow it."),
    ATTENTION("Attention", 15, "Late-night phone use, checking, switching and long focus.", "the colour of the leaves",
        "Android's usage records (Srio). Never what you read or type."),
    CONNECTION("Connection", 15, "Time with the people in your life.", "the relationships branch and pink crystals",
        "Time in messaging and social apps (Srio), moments with people you keep in Lio, dates in People."),
    MOMENTS("Moments", 10, "Experiences that mattered to you.", "the crystals",
        "Moments you confirm in Lio, and real-world events Riyo saw finish (a trip, a delivery)."),
}

/** What a reading rests on. Confidence decides how strongly it moves the tree. */
enum class Basis(val label: String, val confidence: Float) {
    MEASURED("Measured", 1f),
    ESTIMATED("Estimated", 0.6f),
    YOU_TOLD("You told Riyo", 1f),
    NOT_MEASURED("Not measured", 0f),
}

/** Against your own usual. */
enum class Drift(val word: String) { MORE("more than usual"), LESS("less than usual"), SAME("close to your usual"), NEW("still learning your usual") }

data class AreaReading(
    val area: LifeArea,
    /** One plain sentence. */
    val line: String,
    val basis: Basis,
    val drift: Drift,
    /** 0..1 how far from usual (drives emphasis and what is said first). */
    val change: Float,
    /** The access that would let Riyo see this area, when it can't. */
    val missing: AccessKind? = null,
) {
    val known: Boolean get() = basis != Basis.NOT_MEASURED
}

object TrioAreas {
    private fun avg(xs: List<Double>) = if (xs.isEmpty()) null else xs.average()
    private fun sd(xs: List<Double>): Double? { val m = avg(xs) ?: return null; return if (xs.size < 3) null else sqrt(xs.sumOf { (it - m) * (it - m) } / xs.size) }
    private fun dur(min: Double) = SrioText.duration((min * 60_000).toLong())
    private fun rel(recent: Double, base: Double?): Pair<Drift, Float> {
        if (base == null || base <= 0.0) return Drift.NEW to 0f
        val r = (recent - base) / base
        val d = when { r > 0.12 -> Drift.MORE; r < -0.12 -> Drift.LESS; else -> Drift.SAME }
        return d to (abs(r) / 0.4).toFloat().coerceIn(0f, 1f)
    }

    /**
     * The six readings for the period ending [today] ([days] long), against the 28 days before it.
     * [stepsAllowed]/[usageAllowed] say whether Riyo may see those areas at all (for "not measured").
     */
    fun read(
        days: List<LifeDay>,
        today: LocalDate,
        period: Long,
        lights: List<LifeLight>,
        finishedEvents: Int,
        usageAllowed: Boolean,
        stepsAllowed: Boolean,
    ): List<AreaReading> {
        val from = today.minusDays(period - 1)
        val recent = days.filter { it.day in from..today }
        val base = days.filter { it.day < from && it.day >= from.minusDays(28) }
        val span = if (period <= 7) "this week" else if (period <= 31) "this month" else "lately"
        return listOf(rest(recent, base, span), rhythm(recent, base, usageAllowed), movement(recent, base, stepsAllowed, span),
            attention(recent, base, usageAllowed, span), connection(recent, base, lights, usageAllowed, span), moments(lights, finishedEvents, span))
    }

    private fun rest(recent: List<LifeDay>, base: List<LifeDay>, span: String): AreaReading {
        val r = recent.mapNotNull { it.restMs?.let { ms -> ms / 60_000.0 } }
        if (r.isEmpty()) return AreaReading(LifeArea.REST, "Riyo can't see your rest yet.", Basis.NOT_MEASURED, Drift.NEW, 0f, AccessKind.HEALTH)
        val measured = recent.any { it.restMeasured }
        val basis = if (measured) Basis.MEASURED else Basis.ESTIMATED
        val what = if (measured) "Sleep" else "Estimated rest"
        val a = r.average(); val b = avg(base.mapNotNull { it.restMs?.let { ms -> ms / 60_000.0 } })
        val (d, c) = rel(a, b)
        val diff = b?.let { abs(a - it) }
        val line = when (d) {
            Drift.NEW -> "$what about ${dur(a)} a night $span. Riyo is still learning your usual."
            Drift.SAME -> "$what about ${dur(a)} a night, close to your usual."
            Drift.MORE -> "$what about ${dur(a)} a night, about ${dur(diff!!)} longer than your usual."
            Drift.LESS -> "$what about ${dur(a)} a night, about ${dur(diff!!)} shorter than your usual."
        }
        return AreaReading(LifeArea.REST, line, basis, d, c, if (measured) null else AccessKind.HEALTH)
    }

    private fun rhythm(recent: List<LifeDay>, base: List<LifeDay>, usageAllowed: Boolean): AreaReading {
        val starts = recent.mapNotNull { it.firstUseMin?.toDouble() }
        if (starts.size < 3) return AreaReading(LifeArea.RHYTHM, if (usageAllowed) "Riyo needs a few more days to see your rhythm." else "Riyo can't see when your days start and end.",
            if (usageAllowed) Basis.MEASURED else Basis.NOT_MEASURED, Drift.NEW, 0f, if (usageAllowed) null else AccessKind.PHONE_USAGE)
        val s = sd(starts)!!; val b = sd(base.mapNotNull { it.firstUseMin?.toDouble() })
        // Lower spread = steadier. Speak of steadiness, never of "good".
        val (d, c) = rel(s, b)
        val line = when (d) {
            Drift.NEW -> "Your days started within about ${dur(s)} of each other."
            Drift.SAME -> "Your days have started at about the same time as usual."
            Drift.LESS -> "Your days have started at a steadier time than usual."
            Drift.MORE -> "Your days have started at less regular times than usual."
        }
        return AreaReading(LifeArea.RHYTHM, line, Basis.MEASURED, d, c)
    }

    private fun movement(recent: List<LifeDay>, base: List<LifeDay>, allowed: Boolean, span: String): AreaReading {
        val steps = recent.mapNotNull { it.steps?.toDouble() }
        val ex = recent.mapNotNull { it.exerciseMin?.toDouble() }
        if (steps.isEmpty() && ex.isEmpty()) return AreaReading(LifeArea.MOVEMENT, if (allowed) "No steps measured $span yet." else "Movement isn't measured.",
            if (allowed) Basis.MEASURED else Basis.NOT_MEASURED, Drift.NEW, 0f, if (allowed) null else AccessKind.HEALTH)
        val a = steps.takeIf { it.isNotEmpty() }?.average()
        val (d, c) = if (a != null) rel(a, avg(base.mapNotNull { it.steps?.toDouble() })) else Drift.NEW to 0f
        val stepsPart = a?.let { "About ${"%,d".format(it.toInt())} steps a day" }
        val exPart = ex.sum().takeIf { it > 0 }?.let { "${dur(it)} of exercise $span" }
        val line = listOfNotNull(stepsPart, exPart).joinToString(", ") + when (d) { Drift.MORE -> ", more than your usual."; Drift.LESS -> ", fewer than your usual."; Drift.SAME -> ", close to your usual."; Drift.NEW -> "." }
        return AreaReading(LifeArea.MOVEMENT, line, Basis.MEASURED, d, c)
    }

    private fun attention(recent: List<LifeDay>, base: List<LifeDay>, allowed: Boolean, span: String): AreaReading {
        if (!allowed || recent.none { it.measured }) return AreaReading(LifeArea.ATTENTION, "Riyo can't see your phone use yet.", Basis.NOT_MEASURED, Drift.NEW, 0f, AccessKind.PHONE_USAGE)
        val m = recent.filter { it.measured }
        val lateNights = m.count { (it.lateNightMs ?: 0) >= 20 * 60_000L }
        val late = rel(m.mapNotNull { it.lateNightMs?.toDouble() }.average(), avg(base.mapNotNull { it.lateNightMs?.toDouble() }))
        val checks = rel(m.mapNotNull { it.checks?.toDouble() }.ifEmpty { listOf(0.0) }.average(), avg(base.mapNotNull { it.checks?.toDouble() }))
        // Say the bigger change; late nights first when equal (they touch rest too).
        val line = when {
            late.second >= checks.second && late.first == Drift.MORE -> "Phone use after 11 PM on $lateNights of ${m.size} nights, more than your usual."
            late.second >= checks.second && late.first == Drift.LESS -> "Less phone use late at night than your usual ($lateNights of ${m.size} nights)."
            checks.first == Drift.MORE -> "You checked your phone more often than usual $span."
            checks.first == Drift.LESS -> "You checked your phone less often than usual $span."
            else -> "Your phone use has been close to your usual."
        }
        val (d, c) = if (late.second >= checks.second) late else checks
        return AreaReading(LifeArea.ATTENTION, line, Basis.MEASURED, d, c)
    }

    private fun connection(recent: List<LifeDay>, base: List<LifeDay>, lights: List<LifeLight>, allowed: Boolean, span: String): AreaReading {
        val withPeople = lights.count { it.provenance == Provenance.CONFIRMED && it.kind.domain == Domain.RELATIONSHIPS }
        val mins = recent.mapNotNull { it.domainMinutes[Domain.RELATIONSHIPS]?.toDouble() }
        if (mins.isEmpty() && withPeople == 0) return AreaReading(LifeArea.CONNECTION, if (allowed) "Riyo hasn't seen time with people $span yet." else "Riyo can't see time with people yet.",
            if (allowed) Basis.MEASURED else Basis.NOT_MEASURED, Drift.NEW, 0f, if (allowed) null else AccessKind.PHONE_USAGE)
        val (d, c) = if (mins.isNotEmpty()) rel(mins.average(), avg(base.mapNotNull { it.domainMinutes[Domain.RELATIONSHIPS]?.toDouble() })) else Drift.NEW to 0f
        val time = when (d) { Drift.MORE -> "More time messaging people than usual"; Drift.LESS -> "Less time messaging people than usual"; Drift.SAME -> "Time messaging people close to your usual"; Drift.NEW -> if (mins.isEmpty()) null else "About ${dur(mins.average())} a day with people on your phone" }
        val kept = withPeople.takeIf { it > 0 }?.let { "$it ${if (it == 1) "moment" else "moments"} with people you kept" }
        val line = listOfNotNull(time, kept).joinToString("; ") + "."
        return AreaReading(LifeArea.CONNECTION, line, if (time == null) Basis.YOU_TOLD else Basis.MEASURED, d, c)
    }

    private fun moments(lights: List<LifeLight>, finished: Int, span: String): AreaReading {
        val kept = lights.filter { it.provenance == Provenance.CONFIRMED }
        if (kept.isEmpty() && finished == 0) return AreaReading(LifeArea.MOMENTS, "No moments kept $span yet. Lio asks when something may have mattered.", Basis.YOU_TOLD, Drift.NEW, 0f)
        val kinds = kept.map { it.kind.label.lowercase() }.distinct().take(3)
        val line = buildString {
            if (kept.isNotEmpty()) append("${kept.size} ${if (kept.size == 1) "moment" else "moments"} you kept $span" + (if (kinds.isNotEmpty()) ": ${kinds.joinToString(", ")}" else "") + ".")
            if (finished > 0) append((if (isNotEmpty()) " " else "") + "$finished real-world ${if (finished == 1) "event" else "events"} finished.")
        }
        return AreaReading(LifeArea.MOMENTS, line, if (kept.isNotEmpty()) Basis.YOU_TOLD else Basis.MEASURED, Drift.MORE, (kept.size / 4f).coerceIn(0f, 1f))
    }

    /**
     * Each area's share of the tree right now: its weight times how sure Riyo is, renormalised over the
     * areas Riyo can see (a missing area's weight goes to the others). Sums to 1 when anything is known.
     */
    fun shares(readings: List<AreaReading>): Map<LifeArea, Float> {
        val raw = readings.associate { it.area to it.area.weight * it.basis.confidence }
        val total = raw.values.sum()
        return if (total <= 0f) raw.mapValues { 0f } else raw.mapValues { it.value / total }
    }

    /** What to say first: the biggest change in the heaviest area Riyo can see. Null when nothing moved. */
    fun lead(readings: List<AreaReading>): AreaReading? =
        readings.filter { it.known && it.drift != Drift.SAME && it.drift != Drift.NEW && it.change >= 0.25f && it.area != LifeArea.MOMENTS }
            .maxByOrNull { it.area.weight * it.basis.confidence * it.change }
}
