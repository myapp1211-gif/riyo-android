package com.riyo.app.domain.life

import com.riyo.app.domain.behaviour.SrioText
import com.riyo.app.domain.lio.CandidateState
import com.riyo.app.domain.lio.ExperienceType
import com.riyo.app.domain.lio.LioMemory
import com.riyo.app.domain.lio.MomentMeaning
import com.riyo.app.domain.lio.MomentCandidate
import com.riyo.app.domain.lio.ValueTag
import com.riyo.app.domain.people.LifeMoment
import com.riyo.app.domain.people.MomentCalendar
import com.riyo.app.domain.people.MomentKind
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/*
 * TRIO VIEW — what Trio shows for a time range, as pure functions over data Riyo already has:
 * Srio's days (OBSERVED), Trio's own life reading (patterns and estimates: INFERRED), Lio's
 * confirmed moments and People's saved dates (CONFIRMED), Lio's open questions (INFERRED).
 *
 * DIGITAL LIFE + REAL LIFE + TIME + MEANING. Srio says what happens on the phone, Lio what happens
 * in life, Trio shows the shape over time. No score, no rating, no grade: states are visual moods
 * of the tree, never judgements of the person. Nothing here is invented; when Riyo doesn't know,
 * it says so (TRIO DATA GAP, see docs/TRIO_VISUAL_REFINEMENT_REPORT.md).
 */

enum class LifeZoom(val label: String, val days: Long?, val span: String) {
    DAY("Day", 1, "today"), WEEK("Week", 7, "this week"), MONTH("Month", 30, "this month"), YEAR("Year", 365, "this year"), LIFE("Life", null, "so far")
}

/** Where something Trio shows comes from. Shown, so an estimate never reads as a fact. */
enum class Provenance(val label: String, val meaning: String) {
    OBSERVED("Observed", "measured on this phone"),
    INFERRED("Inferred", "Riyo's estimate"),
    CONFIRMED("Confirmed", "you told Riyo"),
}

/** The tree's visual mood. A way the tree looks, never a judgement of the person. */
enum class TreeMood(val label: String) {
    FORMING("Taking shape"),
    STABLE("Steady"),
    CHANGING("Changing"),
    FRAGMENTED("Scattered"),
    RECOVERING("Settling back"),
}

/** What a light on the tree stands for. Each one sits on the branch of its life area. */
enum class LightKind(val label: String, val domain: Domain) {
    CONNECTION("Connection", Domain.RELATIONSHIPS),
    FAMILY("Family", Domain.RELATIONSHIPS),
    CELEBRATION("Celebration", Domain.RELATIONSHIPS),
    WORK("Work", Domain.WORK),
    ACHIEVEMENT("Achievement", Domain.WORK),
    LEARNING("Learning", Domain.LEARNING),
    HEALTH("Health", Domain.BODY),
    REST("Rest", Domain.REST),
    CREATIVITY("Creativity", Domain.CREATION),
    EXPLORATION("Exploration", Domain.PERSONAL),
    EXPERIENCE("A meaningful experience", Domain.PERSONAL),
}

/** One real moment, as a light. [label] is Riyo's own name for it (a meaning or kind): never your typed words (2B-lite B1). */
data class LifeLight(val id: String, val at: Long, val day: LocalDate, val kind: LightKind, val provenance: Provenance, val label: String)

data class TrioInsight(
    val title: String,
    val detail: String?,
    /** The picture is thin because an access is off: offer "Review access" (never a request). */
    val reviewAccess: Boolean = false,
)

/** "See what changed": WHAT, WHEN, WHY it stands out, and the EVIDENCE. */
data class ChangeNote(val what: String, val whenText: String, val why: String, val evidence: String, val provenance: Provenance)

enum class DayPhase(val label: String) { NIGHT("Night"), MORNING("Morning"), AFTERNOON("Afternoon"), EVENING("Evening") }

/** One stretch of today, reconstructed only from signals Riyo has. */
data class ReplayMoment(val start: Float, val end: Float, val label: String, val provenance: Provenance) {
    val phase: DayPhase get() = phaseOf(start)
    companion object {
        fun phaseOf(hour: Float): DayPhase = when {
            hour < 5f || hour >= 21f -> DayPhase.NIGHT
            hour < 12f -> DayPhase.MORNING
            hour < 17f -> DayPhase.AFTERNOON
            else -> DayPhase.EVENING
        }
    }
}

object TrioView {

    // ------------------------------------------------------------------ the tree's mood

    fun mood(reading: LifeReading?): TreeMood {
        val s = reading?.state ?: return TreeMood.FORMING
        if (s.completeness == Completeness.INSUFFICIENT || s.completeness == Completeness.LIMITED) return TreeMood.FORMING
        return when (s.mood) {
            LifeMood.FORMING -> TreeMood.FORMING
            LifeMood.RECOVERING -> TreeMood.RECOVERING
            LifeMood.FRAGMENTED, LifeMood.DIGITALLY_HEAVY -> TreeMood.FRAGMENTED
            // Something moved away from your usual (either way): the tree shows new movement.
            LifeMood.UNSTABLE_RHYTHM, LifeMood.LATE_RHYTHM, LifeMood.ACTIVE, LifeMood.FOCUSED, LifeMood.RESTORATIVE -> TreeMood.CHANGING
            LifeMood.BALANCED -> TreeMood.STABLE
        }
    }

    // ------------------------------------------------------------------ lights (life events)

    private fun kindOf(m: LioMemory): LightKind = when {
        m.meaning != null -> kindOf(m.meaning)
        ValueTag.PEOPLE in m.valueTags -> LightKind.CONNECTION
        ValueTag.ACHIEVEMENT in m.valueTags -> LightKind.ACHIEVEMENT
        ValueTag.LEARNING in m.valueTags -> LightKind.LEARNING
        ValueTag.HEALTH in m.valueTags -> LightKind.HEALTH
        ValueTag.EXPLORATION in m.valueTags -> LightKind.EXPLORATION
        else -> kindOf(m.experienceType)
    }

    /** A moment you logged lights the branch of what it meant. */
    fun kindOf(m: MomentMeaning): LightKind = when (m) {
        MomentMeaning.CONNECTION -> LightKind.CONNECTION
        MomentMeaning.FAMILY -> LightKind.FAMILY
        MomentMeaning.HEALTH -> LightKind.HEALTH
        MomentMeaning.LEARNING -> LightKind.LEARNING
        MomentMeaning.ACHIEVEMENT -> LightKind.ACHIEVEMENT
        MomentMeaning.EXPLORE -> LightKind.EXPLORATION
        MomentMeaning.CREATE -> LightKind.CREATIVITY
        MomentMeaning.WORK -> LightKind.WORK
        MomentMeaning.PAUSE, MomentMeaning.PEACE -> LightKind.REST
        MomentMeaning.JOY, MomentMeaning.OTHER -> LightKind.EXPERIENCE
    }

    private fun kindOf(t: ExperienceType?): LightKind = when (t) {
        ExperienceType.SOCIAL -> LightKind.CONNECTION
        ExperienceType.MEETING, ExperienceType.WORK -> LightKind.WORK
        ExperienceType.WORKOUT -> LightKind.HEALTH
        ExperienceType.OUTDOOR, ExperienceType.TRAVEL -> LightKind.EXPLORATION
        ExperienceType.COFFEE, ExperienceType.MOVIE -> LightKind.REST
        else -> LightKind.EXPERIENCE
    }

    private fun kindOf(k: MomentKind): LightKind = when (k) {
        MomentKind.WORK_ANNIVERSARY, MomentKind.GRADUATION -> LightKind.ACHIEVEMENT
        MomentKind.ANNIVERSARY, MomentKind.REMEMBRANCE -> LightKind.FAMILY
        else -> LightKind.CELEBRATION
    }

    /**
     * Every real moment inside the range: Lio's confirmed memories and People's saved dates that fell
     * in it (CONFIRMED), and Lio's still-open questions (INFERRED: a hollow light, never a fact).
     */
    fun lights(
        zoom: LifeZoom,
        today: LocalDate,
        zone: ZoneId,
        memories: List<LioMemory> = emptyList(),
        candidates: List<MomentCandidate> = emptyList(),
        moments: List<LifeMoment> = emptyList(),
    ): List<LifeLight> {
        val from = zoom.days?.let { today.minusDays(it - 1) }
        fun inRange(d: LocalDate) = d <= today && (from == null || d >= from)
        fun dayOf(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        val out = ArrayList<LifeLight>()
        memories.forEach { m ->
            val d = dayOf(m.start)
            if (inRange(d)) out += LifeLight("lio:${m.id}", m.start, d, kindOf(m), Provenance.CONFIRMED,
                m.name)                                                        // B1: never your typed words on Trio; B4: no inferred place as fact
        }
        candidates.filter { it.state == CandidateState.CANDIDATE }.forEach { c ->
            val d = dayOf(c.start)
            if (inRange(d)) out += LifeLight("ask:${c.id}", c.start, d, kindOf(c.guess), Provenance.INFERRED,
                "Maybe ${(c.guess?.phrase ?: "a moment")}, at ${c.placeLabel}")
        }
        moments.forEach { m ->
            // The latest time this date came round, on or before today.
            val d = (if (m.recurring) MomentCalendar.next(m, today.minusYears(1).plusDays(1))
                else m.year?.let { y -> runCatching { LocalDate.of(y, m.month, m.day) }.getOrNull() }) ?: return@forEach
            if (inRange(d)) out += LifeLight("day:${m.id}:$d", d.atStartOfDay(zone).toInstant().toEpochMilli(), d, kindOf(m.kind),
                Provenance.CONFIRMED, m.title ?: m.kind.label)
        }
        return out.sortedBy { it.at }
    }

    // ------------------------------------------------------------------ the words under the tree

    const val INVITATION = "Your life takes shape through the moments you choose to remember."

    /**
     * The one line under "Grow your Trio": the biggest real change in the most important area Riyo can
     * see (factual, e.g. "More of your time went toward connection this week"), otherwise the invitation.
     * Never a score, never pressure.
     */
    fun invitation(leadLine: String?, demo: Boolean): String = if (demo) "A sample tree, not your data." else leadLine ?: INVITATION

    /** A title and one line for the range. Built from what Riyo measured; never a score, never advice. */
    fun insight(zoom: LifeZoom, reading: LifeReading?, states: List<LifeState>, days: List<LifeDay>, lights: List<LifeLight>, today: LocalDate): TrioInsight {
        val s = reading?.state
        val measured = days.count { it.measured }
        if (s == null || s.completeness == Completeness.LIMITED) return TrioInsight(
            "Your recent rhythm is still taking shape.",
            "Right now Riyo only sees your notifications, not how you use your phone.", reviewAccess = true)
        val confirmed = lights.count { it.provenance == Provenance.CONFIRMED }
        val moments = if (confirmed > 0) " · $confirmed ${if (confirmed == 1) "moment" else "moments"} you kept" else ""
        return when (zoom) {
            LifeZoom.DAY -> {
                val d = days.lastOrNull { it.day == today }
                val leaf = states.lastOrNull { it.day == today }?.leaf
                when {
                    d == null || d.coverage <= 0f -> TrioInsight("Today is still unfolding.", "Riyo hasn't measured today yet." +
                        (if (confirmed > 0) " $confirmed ${if (confirmed == 1) "moment" else "moments"} you kept." else ""))
                    leaf != null -> TrioInsight("${leaf.label} so far.", rhythmLine(d) + moments)
                    else -> TrioInsight("Today is still unfolding.", rhythmLine(d) + moments)
                }
            }
            LifeZoom.WEEK, LifeZoom.MONTH -> {
                if (s.completeness == Completeness.INSUFFICIENT) return TrioInsight("Your recent rhythm is still taking shape.",
                    "Riyo has measured $measured ${if (measured == 1) "day" else "days"} so far. The tree fills in as it measures more.")
                val sentence = reading.sentence.text
                val generic = sentence == "Your days have been close to your usual."
                when (mood(reading)) {
                    TreeMood.STABLE -> if (generic) TrioInsight("Your days have been close to your usual.",
                        "The tree grows as Riyo measures your days — attention, events, balance and rest.$moments")
                        else TrioInsight("Your rhythm has been steady.", sentence + moments)
                    TreeMood.CHANGING -> TrioInsight("Something changed ${if (zoom == LifeZoom.WEEK) "this week" else "recently"}.", sentence + moments)
                    TreeMood.FRAGMENTED -> TrioInsight("Your recent days have been different from your usual rhythm.", sentence + moments)
                    TreeMood.RECOVERING -> TrioInsight("Your rhythm is settling back.", sentence + moments)
                    TreeMood.FORMING -> TrioInsight("Your recent rhythm is still taking shape.", sentence)
                }
            }
            LifeZoom.YEAR -> {
                val weeks = states.map { it.day.minusDays(it.day.dayOfWeek.value - 1L) }.distinct().size
                val season = s.season
                TrioInsight(if (weeks == 0) "Your year is just beginning here." else "$weeks ${if (weeks == 1) "week" else "weeks"} Riyo has seen.",
                    (season?.let { "Lately: ${it.label.lowercase()}. ${it.meaning}" } ?: "Seasons appear once a few weeks are measured.") + moments)
            }
            LifeZoom.LIFE -> TrioInsight("The shape of the life Riyo has observed.",
                "$measured ${if (measured == 1) "day" else "days"} measured" + (if (confirmed > 0) ", $confirmed ${if (confirmed == 1) "moment" else "moments"} you kept" else "") +
                    ". Nothing measured against anyone, nothing predicted: just what Riyo has seen so far.")
        }
    }

    private fun clock(min: Int): String {
        val h = (min / 60) % 24; val m = min % 60
        return "${if (h % 12 == 0) 12 else h % 12}:${m.toString().padStart(2, '0')} ${if (h < 12) "AM" else "PM"}"
    }

    /** Today's rhythm in plain words (observed): when the phone was first in use, the longest stretch away. */
    private fun rhythmLine(d: LifeDay): String {
        val first = d.firstUseMin?.let { clock(it) }
        val away = d.longestAwayMs?.takeIf { it >= 30 * 60_000L }?.let { "your longest stretch away was ${SrioText.duration(it)}" }
        return listOfNotNull(first?.let { "First on your phone at $it" }, away).joinToString(", ").ifEmpty { "Riyo has measured part of today" } + "."
    }

    // ------------------------------------------------------------------ what changed

    fun changes(reading: LifeReading?): List<ChangeNote> {
        val r = reading ?: return emptyList()
        return r.patterns.filter { it.type != LifePatternType.DOMAIN_UP && it.type != LifePatternType.DOMAIN_DOWN || it.domain != null }
            .sortedByDescending { it.confidence.ordinal * 10 + it.persistence }
            .map { p ->
                val what = buildString {
                    append(p.type.title)
                    p.domain?.let { append(" · ${it.label}") }
                    p.hour?.let { append(" · ${SrioText.window(it, it + 1)}") }
                }
                val first = p.days.minOrNull()
                ChangeNote(
                    what = what,
                    whenText = first?.let { "Since ${it.dayOfMonth} ${it.month.name.lowercase().replaceFirstChar(Char::uppercase).take(3)}, over the last ${p.of} days" }
                        ?: "Over the last ${p.of} days",
                    why = if (p.type == LifePatternType.RECOVERY) "It had moved away from your usual and has come back."
                        else "It held on most days, compared with your own usual (never with anyone else).",
                    evidence = "Seen on ${p.persistence} of ${p.of} days · ${p.confidence.label}",
                    provenance = Provenance.INFERRED,
                )
            }
    }

    // ------------------------------------------------------------------ replay today

    /**
     * Today, rebuilt only from what Riyo has: phone use by hour and the estimated rest window from
     * Srio, Lio's confirmed moments and open questions. Nothing is filled in between.
     */
    fun replay(day: LifeDay?, todayLights: List<LifeLight>, zone: ZoneId, nowHour: Float): List<ReplayMoment> {
        val out = ArrayList<ReplayMoment>()
        day?.restEnd?.let { end ->
            val h = Instant.ofEpochMilli(end).atZone(zone).let { it.hour + it.minute / 60f }
            out += ReplayMoment(0f, h, "Estimated rest window ended", Provenance.INFERRED)
        }
        day?.hourScreenMin?.let { hours ->
            var h = 0
            val last = nowHour.toInt().coerceIn(0, 23)
            while (h <= last) {
                val busy = hours[h] >= 20
                var e = h
                while (e + 1 <= last && (hours[e + 1] >= 20) == busy) e++
                val span = e - h + 1
                when {
                    busy -> out += ReplayMoment(h.toFloat(), e + 1f, "Phone in use", Provenance.OBSERVED)
                    span >= 2 && h >= 6 -> out += ReplayMoment(h.toFloat(), e + 1f, "Phone mostly quiet", Provenance.OBSERVED)
                }
                h = e + 1
            }
        }
        todayLights.forEach { l ->
            val t = Instant.ofEpochMilli(l.at).atZone(zone).let { it.hour + it.minute / 60f }
            out += ReplayMoment(t, t + 0.5f, l.label, l.provenance)
        }
        return out.sortedBy { it.start }
    }
}
