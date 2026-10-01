package com.riyo.app.domain.life

import com.riyo.app.domain.behaviour.SrioText
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/*
 * Phase M — RECOGNITION, as nature: real change blooms on the tree. No points, ranks, medals or
 * leaderboards; no streak pressure. A recognition is the evidence that a pattern changed and held:
 * DISCOVERED (3 of the last 7 days) → PRACTICED (5 of 7) → ESTABLISHED (8 of 10) → EMBEDDED
 * (24 of 30). If it lapses after being established it becomes INACTIVE, quietly.
 * Personal records are the user against the user.
 */

enum class RecognitionLevel(val label: String) { DISCOVERED("Discovered"), PRACTICED("Practiced"), ESTABLISHED("Established"), EMBEDDED("Embedded"), INACTIVE("Resting") }

enum class RecognitionKind(val title: String, val signal: Signal?, val direction: Int, val what: String, val branch: Domain) {
    ATTENTION_KEEPER("Attention Keeper", Signal.CHECKS, -1, "checks", Domain.DIGITAL),
    NIGHT_PROTECTOR("Night Protector", Signal.LATE_NIGHT, -1, "late-night phone time", Domain.REST),
    DEEP_FOCUS("Deep Focus", Signal.FOCUS, 1, "longest uninterrupted stretch", Domain.WORK),
    TIME_RECLAIMER("Time Reclaimer", Signal.AWAY, 1, "time away from your phone", Domain.PERSONAL),
    QUIET_MIND("Quiet Mind", Signal.REPEATED, -1, "repeated short sessions", Domain.LEARNING),
    NEW_RHYTHM("New Rhythm", null, 0, "rest window timing", Domain.REST),
    PATTERN_BREAKER("Pattern Breaker", null, 0, "an experiment you ran", Domain.PERSONAL),
    PATTERN_RESTORED("Pattern Restored", null, 0, "a pattern back to your usual", Domain.RELATIONSHIPS),
}

data class Recognition(val kind: RecognitionKind, val level: RecognitionLevel, val since: LocalDate, val evidence: String, val days: Int)

object Recognitions {
    private fun level(last7: Int, last10: Int, last30: Int): RecognitionLevel? = when {
        last30 >= 24 -> RecognitionLevel.EMBEDDED
        last10 >= 8 -> RecognitionLevel.ESTABLISHED
        last7 >= 5 -> RecognitionLevel.PRACTICED
        last7 >= 3 -> RecognitionLevel.DISCOVERED
        else -> null
    }

    private fun fmt(s: Signal, v: Double): String = when (s.unit) { "min" -> SrioText.duration((v * 60_000).toLong()); else -> v.toInt().toString() }

    /**
     * @param experimentsImproved completed experiments whose result moved in the hoped direction
     * @param previous what was recorded before (for INACTIVE and "since")
     */
    fun evaluate(
        days: List<LifeDay>, today: LocalDate, zone: ZoneId, patterns: List<LifePattern>,
        experimentsImproved: Int, previous: Map<RecognitionKind, Recognition>,
    ): List<Recognition> {
        val out = ArrayList<Recognition>()
        fun record(kind: RecognitionKind, lvl: RecognitionLevel?, evidence: String, n: Int) {
            val prev = previous[kind]
            val l = lvl ?: if (prev != null && prev.level.ordinal >= RecognitionLevel.ESTABLISHED.ordinal && prev.level != RecognitionLevel.INACTIVE)
                RecognitionLevel.INACTIVE else return
            val since = if (prev != null && prev.level == l) prev.since else today
            out += Recognition(kind, l, since, evidence, n)
        }
        RecognitionKind.entries.filter { it.signal != null }.forEach { k ->
            val s = k.signal!!
            val base = LifeBaseline.of(days, s, today.minusDays(29), zone) ?: return@forEach
            val margin = maxOf(s.floor, abs(base.median) * 0.2)
            val recent = days.filter { it.day > today.minusDays(30) && it.day <= today && it.measured }.mapNotNull { d -> s.of(d, zone)?.let { d.day to it } }
            val hits = recent.filter { (it.second - base.median) * k.direction >= margin }.map { it.first }.toSet()
            fun within(n: Long) = hits.count { it > today.minusDays(n) }
            val last7 = recent.filter { it.first > today.minusDays(7) }
            val now = last7.takeIf { it.isNotEmpty() }?.map { it.second }?.average()
            val ev = if (now != null) "Your ${k.what} went from your usual ${fmt(s, base.median)} to ${fmt(s, now)}. ${within(10)} of the last 10 days showed it." else ""
            record(k, level(within(7), within(10), hits.size), ev, hits.size)
        }
        // New rhythm: a steadier rest window (rest start varies 30 min or less).
        val starts = days.filter { it.day > today.minusDays(14) && it.day <= today }.mapNotNull { LifeDayAggregator.restStartMinutes(it, zone) }
        LifeBaseline.stats(starts)?.takeIf { it.mad <= 30 }?.let { st ->
            val lvl = when { starts.size >= 10 -> RecognitionLevel.ESTABLISHED; starts.size >= 5 -> RecognitionLevel.PRACTICED; else -> RecognitionLevel.DISCOVERED }
            record(RecognitionKind.NEW_RHYTHM, lvl, "Your estimated rest window started within about ${st.mad.toInt()} minutes of the same time on ${starts.size} nights.", starts.size)
        } ?: record(RecognitionKind.NEW_RHYTHM, null, "", 0)
        if (experimentsImproved > 0) record(RecognitionKind.PATTERN_BREAKER,
            if (experimentsImproved >= 2) RecognitionLevel.ESTABLISHED else RecognitionLevel.PRACTICED,
            "$experimentsImproved experiment${if (experimentsImproved == 1) "" else "s"} you ran changed the pattern you aimed at.", experimentsImproved)
        patterns.firstOrNull { it.type == LifePatternType.RECOVERY }?.let { record(RecognitionKind.PATTERN_RESTORED, RecognitionLevel.DISCOVERED,
            "A pattern from last week settled back to your usual on ${it.persistence} of the last ${it.of} days.", it.persistence) }
        return out
    }
}

data class PersonalRecord(val title: String, val value: String, val day: LocalDate)

object PersonalRecords {
    fun of(days: List<LifeDay>, states: List<LifeState>, zone: ZoneId): List<PersonalRecord> {
        val m = days.filter { it.measured }
        val out = ArrayList<PersonalRecord>()
        m.maxByOrNull { it.longestFocusMs ?: 0 }?.takeIf { (it.longestFocusMs ?: 0) > 0 }?.let {
            out += PersonalRecord("Longest uninterrupted focus", SrioText.duration(it.longestFocusMs!!), it.day) }
        m.filter { it.hourScreenMin != null }.minByOrNull { d -> (18..22).sumOf { d.hourScreenMin!![it] } }?.let { d ->
            out += PersonalRecord("Quietest evening", SrioText.duration((18..22).sumOf { d.hourScreenMin!![it] } * 60_000L) + " on screen, 6–11 PM", d.day) }
        m.maxByOrNull { it.longestAwayMs ?: 0 }?.takeIf { (it.longestAwayMs ?: 0) > 0 }?.let {
            out += PersonalRecord("Longest phone-free stretch", SrioText.duration(it.longestAwayMs!!), it.day) }
        val withRest = m.filter { it.restStart != null }
        withRest.windowed(7).mapNotNull { w -> LifeBaseline.stats(w.mapNotNull { LifeDayAggregator.restStartMinutes(it, zone) })?.let { w.last().day to it.mad } }
            .minByOrNull { it.second }?.let { (d, mad) -> out += PersonalRecord("Most consistent rest window", "within ${mad.toInt()} min over a week", d) }
        m.filter { it.steps != null }.windowed(7).maxByOrNull { w -> w.sumOf { it.steps ?: 0 } }?.let { w ->
            out += PersonalRecord("Most active week", "${w.sumOf { it.steps ?: 0 }} steps", w.last().day) }
        states.filter { it.returnedMin != null }.maxByOrNull { it.returnedMin!! }?.let {
            out += PersonalRecord("Most time returned", "${SrioText.duration(it.returnedMin!! * 60_000L)} a day", it.day) }
        return out
    }
}
