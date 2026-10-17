package com.riyo.app.domain.engine.dio.dial

import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.domain.engine.dio.world.DioSituation
import com.riyo.app.domain.engine.dio.world.DioSituationType
import com.riyo.app.domain.engine.dio.world.DioWorld
import java.time.Instant
import java.time.ZoneId

/*
 * DIO DAY DIAL: the pure projection DioWorld -> DialSpec (Stream A). No clock, no I/O, no Android types.
 *
 * Rules (see DialSpec for the contract):
 *  - Today = the local calendar day of `now` in `zone`. Hours are WALL-CLOCK hour-of-day floats in [0, 24). On a DST day the
 *    dial still spans 0..24 wall clock (a 23 h or 25 h day is not stretched). On a fall-back day the repeated hour maps to
 *    the same wall-clock values twice, so an arc or fog that spans the repeat could come out inverted: `toHour` is then
 *    raised to `fromHour` (a zero-length span; the fog/partiallyObserved decisions are made on real instants, so a gap is
 *    never lost).
 *  - NEEDS_ME -> NEEDS_YOU, HAPPENING -> ON_ITS_WAY, SETTLED -> SETTLED (only if it settled today). UNKNOWN is never drawn and
 *    never counted as needs-you; the subline says how many Riyo could not make sense of.
 *  - Nothing here reads message text: labels are stage labels, status lines are the situation's own hedged lines.
 */
object DialModel {
    /** Gaps at most this far apart read (and draw) as one. */
    private const val MERGE_MS = 60_000L
    private val MAX_HOUR = Math.nextDown(24f)

    fun project(world: DioWorld, now: Long, zone: ZoneId): DialSpec {
        val nowZ = Instant.ofEpochMilli(now).atZone(zone)
        val dayStart = nowZ.toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = nowZ.toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() // exclusive

        fun hourOf(t: Long): Float {
            val z = Instant.ofEpochMilli(t).atZone(zone)
            val h = z.hour + z.minute / 60.0 + z.second / 3600.0 + z.nano / 3.6e12
            return h.toFloat().coerceIn(0f, MAX_HOUR)
        }
        fun isToday(t: Long) = t in dayStart until dayEnd

        // Fog: gaps clipped to [dayStart, now], merged (touching or overlapping), kept in epoch millis for the intersections.
        // A1: while Riyo cannot see now, the stretch with no recorded period is fog too (from the open period's start, or the
        // start of the day when nothing was ever observed). The dial never looks quiet when Riyo is blind.
        // A-1: before observingSince (when it falls today) Riyo did not watch; that is fog and the subline says so.
        val since = world.observingSince?.takeIf { it in (dayStart + 1)..now }
        var gaps = if (world.blindNow) world.coverageGaps + listOf((world.blindSince ?: 0L)..now) else world.coverageGaps
        if (since != null) gaps = gaps + listOf(dayStart..since)
        val fogMs = gaps
            .mapNotNull { g ->
                val from = maxOf(g.first, dayStart)
                val to = minOf(g.last, now)
                if (g.isEmpty() || to < from) null else from to to
            }
            .sortedWith(compareBy({ it.first }, { it.second }))
            .fold(mutableListOf<Pair<Long, Long>>()) { acc, g ->
                val last = acc.lastOrNull()
                if (last != null && g.first <= last.second + MERGE_MS) acc[acc.lastIndex] = last.first to maxOf(last.second, g.second) else acc.add(g)
                acc
            }
        val fog = fogMs.map { (a, b) -> DialFog(hourOf(a), maxOf(hourOf(a), hourOf(b))) }

        val nowHour = hourOf(now)
        val drawn = ArrayList<Draft>()
        var unknown = 0
        for (s in world.situations) {
            // A-2: the NEEDS_YOU band is the set behind Home's hero count (world.heroIds); hand-built worlds fall back to grammar.
            val hero = world.heroIds?.let { s.id in it } ?: (s.grammar == DioGrammar.NEEDS_ME)
            val band = when (s.grammar) {
                DioGrammar.NEEDS_ME, DioGrammar.HAPPENING -> if (hero) DialBand.NEEDS_YOU else DialBand.ON_ITS_WAY
                DioGrammar.SETTLED -> DialBand.SETTLED
                DioGrammar.UNKNOWN -> { unknown++; continue }
            }
            val endMs = if (band == DialBand.SETTLED) minOf(s.updatedAt, now) else now
            if (band == DialBand.SETTLED && s.updatedAt < dayStart) continue
            val beganBefore = s.startedAt < dayStart
            val startMs = minOf(maxOf(s.startedAt, dayStart), endMs)
            val fromHour = hourOf(startMs)
            val toHour = maxOf(hourOf(endMs), fromHour)
            val observedPartly = fogMs.any { (a, b) -> a <= endMs && b >= startMs }

            val past = LinkedHashMap<Float, String>() // hour -> label, deduped by hour
            s.stages.filter { it.reached && it.at != null && it.at in dayStart..now }.sortedBy { it.at }
                .forEach { past.putIfAbsent(hourOf(it.at!!), it.label) }
            for (t in listOf(s.startedAt, s.updatedAt)) if (t in dayStart..now) past.putIfAbsent(hourOf(t), "")
            val ahead = LinkedHashMap<Float, String>()
            s.stages.filter { it.at != null && it.at > now && it.at < dayEnd }.sortedBy { it.at }
                .forEach { ahead.putIfAbsent(hourOf(it.at!!), it.label) }

            val due = s.dueAt?.takeIf { band != DialBand.SETTLED && it > now && it < dayEnd }?.let(::hourOf)

            drawn += Draft(
                band = band,
                arc = DialArc(
                    id = s.id, title = s.title, band = band, lane = 0, fromHour = fromHour, continuesFromYesterday = beganBefore,
                    toHour = toHour, dueHour = due,
                    moments = past.map { DialMoment(it.key, it.value) }.sortedBy { it.hour },
                    aheadMoments = ahead.map { DialMoment(it.key, it.value) }.sortedBy { it.hour },
                    statusLine = s.statusLine, tone = toneOf(band, s), partiallyObserved = observedPartly,
                ),
            )
        }

        val arcs = DialBand.values().flatMap { band ->
            val lastEnd = ArrayList<Float>() // per lane, the end of its last arc
            drawn.filter { it.band == band }.map { it.arc }
                .sortedWith(compareBy<DialArc>({ it.fromHour }, { it.id }))
                .map { a ->
                    val end = maxOf(a.toHour, a.dueHour ?: a.toHour)
                    var lane = lastEnd.indexOfFirst { a.fromHour > it }
                    if (lane < 0) { lane = lastEnd.size; lastEnd.add(end) } else lastEnd[lane] = end
                    a.copy(lane = lane)
                }
        }

        val needs = arcs.count { it.band == DialBand.NEEDS_YOU }
        val onWay = arcs.count { it.band == DialBand.ON_ITS_WAY }
        val headline = when {
            // A2: while blind the count is hedged (never an unhedged count when Riyo cannot see).
            needs > 0 -> "${word(needs).cap()} ${if (needs == 1) "thing needs" else "things need"} you${if (world.blindNow) " that Riyo could see" else ""}."
            fog.isNotEmpty() -> "Nothing needs you that Riyo could see."
            else -> "Nothing needs you right now."
        }
        val parts = ArrayList<String>()
        // The synthetic "before watching" window is worded by the watching-since sentence instead.
        val wording = fogMs.filterNot { since != null && it.first == dayStart && it.second == since }
        if (wording.isNotEmpty()) parts += "Riyo couldn't see ${windows(wording, zone)}."
        if (since != null) parts += "Riyo has been watching since ${clock(Instant.ofEpochMilli(since).atZone(zone))}."
        // D-8: no recorded start of watching = UNKNOWN. No fog is invented, and the dial never implies it saw the whole day.
        else if (world.observingSince == null) parts += "Riyo can't say how much of today it saw."
        val way = if (onWay > 0) "${word(onWay).cap()} ${if (onWay == 1) "is" else "are"} on ${if (onWay == 1) "its" else "their"} way" else null
        val unk = if (unknown > 0) "${word(unknown)} ${if (unknown == 1) "thing" else "things"} Riyo couldn't make sense of" else null
        when {
            way != null && unk != null -> parts += "$way, and $unk."
            way != null -> parts += "$way."
            unk != null -> parts += "Riyo couldn't make sense of ${word(unknown)} ${if (unknown == 1) "thing" else "things"}."
        }

        return DialSpec(
            dayStartMillis = dayStart, nowHour = nowHour,
            lastLookedHour = world.lastLooked?.takeIf { it in dayStart until dayEnd }?.let { hourOf(minOf(it, now)) },
            fog = fog, arcs = arcs, headline = headline, subline = parts.joinToString(" "),
        )
    }

    private class Draft(val band: DialBand, val arc: DialArc)

    private fun toneOf(band: DialBand, s: DioSituation): DialTone = when (band) {
        DialBand.NEEDS_YOU -> if (s.type == DioSituationType.CONVERSATION) DialTone.CORAL else DialTone.AMBER
        DialBand.ON_ITS_WAY -> DialTone.TEAL
        DialBand.SETTLED -> DialTone.SAND
    }

    private val WORDS = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve",
        "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen", "twenty",
    )
    private fun word(n: Int) = WORDS.getOrNull(n) ?: n.toString()
    private fun String.cap() = replaceFirstChar { it.uppercase() }

    private fun clock(z: java.time.ZonedDateTime, meridiem: Boolean = true): String {
        val h = if (z.hour % 12 == 0) 12 else z.hour % 12
        return "$h:${z.minute.toString().padStart(2, '0')}" + if (meridiem) (if (z.hour < 12) " am" else " pm") else ""
    }

    /**
     * "5:13 to 6:55 am", "11:40 am to 1:10 pm", "12:00 am to 11:51 am"; several joined "a, b and c". The meridiem is dropped from
     * the start only when it matches the end's and the start is not a bare 12 (midnight and noon always carry am/pm).
     */
    private fun windows(fog: List<Pair<Long, Long>>, zone: ZoneId): String {
        val parts = fog.map { (a, b) ->
            val za = Instant.ofEpochMilli(a).atZone(zone)
            val zb = Instant.ofEpochMilli(b).atZone(zone)
            val same = (za.hour < 12) == (zb.hour < 12) && za.hour % 12 != 0
            "${clock(za, meridiem = !same)} to ${clock(zb)}"
        }
        return if (parts.size <= 1) parts.joinToString() else parts.dropLast(1).joinToString(", ") + " and " + parts.last()
    }
}
