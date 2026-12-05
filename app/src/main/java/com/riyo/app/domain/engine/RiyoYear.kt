package com.riyo.app.domain.engine

import java.time.Instant
import java.time.LocalDate
import java.time.MonthDay
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Contract v2.3 #52 COUNTS LEDGER FOR RIYO YEAR, the pure part: what the ledger keeps and the two stories it feeds.
 *
 * The ledger is content-free: a day key, a kind, a stage and a count. Kinds are the real-world event kinds Riyo already keeps in
 * its 90-day event ledger ([EventKind]); the stage is how the event ended ([EventPhase.COMPLETED] or [EventPhase.CANCELLED]).
 * It never holds message text, amounts, merchants, app names, names, Person ids or anything the user wrote. Rows are kept
 * [KEEP_MONTHS] months, then dropped.
 *
 * The stories (the year, and the first 30 days) are plain facts only: no comparison, cause, score or judgement (#43, §53). A
 * kind with nothing in it is left out, never shown as zero (silence is never evidence). Each story is framed as what Riyo saw,
 * so it never claims to be complete, and, under A18 (OWNER-0572-COVERAGE), it never words a gap.
 * Moments are counted from Lio itself (a forgotten Moment is gone from the count at once), never stored here.
 *
 * Wording DRAFT, not yet approved by name.
 */
object RiyoYear {
    const val KEEP_MONTHS = 13L
    /** event_ledger rows go at 90 days (Decision 5); days closer than this are recounted from it, older days are kept as counted. */
    const val RECOUNT_DAYS = 85L

    data class Row(val day: LocalDate, val kind: String, val stage: String, val count: Int)

    /** The ledger as kept: [from] is the first day it could count (it starts from what Riyo still held when it began). */
    data class Counts(val from: LocalDate?, val rows: List<Row>)

    /** An ended event, as the ledger needs it: kind, how it ended, when. */
    data class Ended(val kind: EventKind, val phase: EventPhase, val at: Long)

    fun ended(events: List<LedgerEvent>): List<Ended> =
        events.filter { it.done && it.stage.phase.closes }.map { Ended(it.kind, it.stage.phase, it.updatedAt) }

    /**
     * The ledger brought up to date. Days from today − [RECOUNT_DAYS] are recounted from [ended]; older rows are kept as they
     * were; rows older than [KEEP_MONTHS] months are dropped. [startFloor] (the install day) bounds where a new ledger starts. Same input, same output.
     */
    fun update(kept: Counts, ended: List<Ended>, now: Long, zone: ZoneId, startFloor: LocalDate?): Counts {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val oldest = today.minusMonths(KEEP_MONTHS)
        val recountFrom = today.minusDays(RECOUNT_DAYS)
        val from = (kept.from ?: listOfNotNull(recountFrom, startFloor).max()).let { if (it.isBefore(oldest)) oldest else it }

        val events = ended.mapNotNull { e ->
            val d = Instant.ofEpochMilli(e.at).atZone(zone).toLocalDate()
            if (d.isBefore(recountFrom) || d.isBefore(from) || d.isAfter(today)) null else Triple(d, e.kind.name, e.phase.name)
        }.groupingBy { it }.eachCount().map { (k, n) -> Row(k.first, k.second, k.third, n) }

        val older = kept.rows.filter { r -> !r.day.isBefore(oldest) && !r.day.isBefore(from) && r.day.isBefore(recountFrom) }
        return Counts(from, (older + events).sortedWith(compareBy({ it.day }, { it.kind }, { it.stage })))
    }

    /** "Delete history": the event counts go (the ledger remembers only from when it began). */
    fun withoutEvents(c: Counts): Counts = c.copy(rows = emptyList())

    // ---------------------------------------------------------------- the stories

    const val YEAR_KEY_PREFIX = "reveal:year:"
    const val FIRST30_KEY = "reveal:first-30"
    /** The year story shows from 20 December to 6 January (for the year that is ending or just ended). */
    val YEAR_SHOWS_FROM: MonthDay = MonthDay.of(12, 20)
    val YEAR_SHOWS_UNTIL: MonthDay = MonthDay.of(1, 6)
    /** The first-30-days story shows on days 30 to 36 with Riyo. */
    const val FIRST30_DAY = 30L
    const val FIRST30_SHOWS_DAYS = 7L

    const val CLOSE = "Got it"
    const val OPEN = "See it"

    /** [unreadable]: the counts are kept but this phone can't open them now; the story says so instead of showing nothing. */
    data class Story(val key: String, val title: String, val period: String, val facts: List<String>, val unreadable: Boolean = false) {
        val note: String? get() = if (unreadable) UNREADABLE else null
    }

    /**
     * The story to show now, or null. The year story wins while it shows. [moments]: when each kept Moment happened (millis).
     * [c] null: there is a ledger this phone can't open now.
     */
    fun storyNow(c: Counts?, moments: List<Long>, installedAt: Long, now: Long, zone: ZoneId, dismissed: Set<String>): Story? =
        yearStory(c, moments, now, zone, dismissed) ?: first30Story(c, moments, installedAt, now, zone, dismissed)

    fun yearStory(c: Counts?, moments: List<Long>, now: Long, zone: ZoneId, dismissed: Set<String>): Story? {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val md = MonthDay.from(today)
        val year = when {
            !md.isBefore(YEAR_SHOWS_FROM) -> today.year
            !md.isAfter(YEAR_SHOWS_UNTIL) -> today.year - 1
            else -> return null
        }
        val key = "$YEAR_KEY_PREFIX$year"
        if (key in dismissed) return null
        val start = LocalDate.of(year, 1, 1)
        val end = minOf(LocalDate.of(year, 12, 31), today)
        return story(key, "Your $year with Riyo", c, moments, start, end, zone)
    }

    fun first30Story(c: Counts?, moments: List<Long>, installedAt: Long, now: Long, zone: ZoneId, dismissed: Set<String>): Story? {
        if (FIRST30_KEY in dismissed || installedAt <= 0L || now < installedAt) return null
        val installDay = Instant.ofEpochMilli(installedAt).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val shows = installDay.plusDays(FIRST30_DAY)
        if (today.isBefore(shows) || !today.isBefore(shows.plusDays(FIRST30_SHOWS_DAYS))) return null
        return story(FIRST30_KEY, "Your first 30 days with Riyo", c, moments, installDay, shows.minusDays(1), zone)
    }

    private fun story(key: String, title: String, c: Counts?, moments: List<Long>, start: LocalDate, end: LocalDate, zone: ZoneId): Story? {
        if (c == null) return Story(key, title, periodLine(start, end, start), emptyList(), unreadable = true)
        val countedFrom = maxOf(start, c.from ?: end.plusDays(1))
        val inEvents = c.rows.filter { !it.day.isBefore(countedFrom) && !it.day.isAfter(end) }
        val done = inEvents.filter { it.stage == EventPhase.COMPLETED.name }.groupingBy { it.kind }.fold(0) { a, r -> a + r.count }
        val kept = moments.count { val d = Instant.ofEpochMilli(it).atZone(zone).toLocalDate(); !d.isBefore(start) && !d.isAfter(end) }
        val facts = buildList {
            if (kept > 0) add(momentsLine(kept))
            EventKind.values().forEach { k -> done[k.name]?.takeIf { it > 0 }?.let { n -> fact(k, n)?.let(::add) } }
        }
        if (facts.isEmpty()) return null
        return Story(key, title, periodLine(countedFrom, end, start), facts)
    }

    private val dayMonth = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)
    private val dayMonthYear = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)

    fun periodLine(from: LocalDate, to: LocalDate, start: LocalDate): String =
        if (from.isAfter(start)) "What Riyo saw from ${from.format(dayMonth)}, when it began keeping these counts, to ${to.format(dayMonthYear)}."
        else "What Riyo saw from ${from.format(dayMonth)} to ${to.format(dayMonthYear)}."

    const val UNREADABLE = "Riyo can't open these counts on this phone right now. They're kept."

    fun momentsLine(n: Int) = if (n == 1) "You kept 1 Moment." else "You kept $n Moments."

    /** One plain fact per kind. TRANSACTION is left out: one money movement reported by several apps isn't something you did. */
    fun fact(k: EventKind, n: Int): String? = when (k) {
        EventKind.DELIVERY -> if (n == 1) "1 package arrived." else "$n packages arrived."
        EventKind.FOOD -> if (n == 1) "1 food order arrived." else "$n food orders arrived."
        EventKind.RIDE -> if (n == 1) "You took 1 ride." else "You took $n rides."
        EventKind.TRAVEL -> if (n == 1) "You went on 1 trip." else "You went on $n trips."
        EventKind.STAY -> if (n == 1) "You had 1 stay." else "You had $n stays."
        EventKind.PAYMENT -> if (n == 1) "1 payment went through." else "$n payments went through."
        EventKind.RETURN -> if (n == 1) "1 return or refund was finished." else "$n returns or refunds were finished."
        EventKind.SERVICE -> if (n == 1) "1 service request was closed." else "$n service requests were closed."
        EventKind.APPLICATION -> if (n == 1) "1 application was finished." else "$n applications were finished."
        EventKind.MEETING -> if (n == 1) "You had 1 meeting." else "You had $n meetings."
        EventKind.TRANSACTION -> null
    }

    // ---------------------------------------------------------------- the stored form (key=value lines, v=1)

    fun encode(c: Counts): String = buildString {
        append("v=1\n"); append("from=").append(c.from?.toString().orEmpty()).append('\n')
        c.rows.forEach { append("r=").append(it.day).append(',').append(it.kind).append(',').append(it.stage).append(',').append(it.count).append('\n') }
    }

    private val KIND = Regex("[A-Z_]{1,24}")
    private val STAGE = Regex("[A-Z_]{1,24}")

    /** Null when it isn't a ledger this Riyo can read (never guessed). */
    fun decode(s: String): Counts? = runCatching {
        val lines = s.lines().filter { '=' in it }
        if (lines.firstOrNull() != "v=1") return null
        val from = lines.firstOrNull { it.startsWith("from=") }?.removePrefix("from=")?.takeIf { it.isNotEmpty() }?.let(LocalDate::parse)
        val rows = lines.filter { it.startsWith("r=") }.map { l ->
            val p = l.removePrefix("r=").split(',')
            require(p.size == 4 && KIND.matches(p[1]) && STAGE.matches(p[2]))
            Row(LocalDate.parse(p[0]), p[1], p[2], p[3].toInt().also { require(it >= 0) })
        }
        Counts(from, rows)
    }.getOrNull()
}
