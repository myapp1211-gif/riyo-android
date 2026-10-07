package com.riyo.app.domain.rio

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Year
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/*
 * RIO Rituals (docs/RIO_RITUALS_CONTRACT.md; "Anchor" is the code name only). A Ritual is a recurring part of a
 * relationship you want to keep in view, in your own words. Rituals keep what matters in view. They never keep score:
 * there is nothing here, or anywhere, that records whether a Ritual happened.
 */

/** AN-3: the only rhythms. No "every N weeks", daily, or custom recurrence. */
enum class Rhythm(val label: String) {
    NONE("Now and then"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
    YEARLY("Yearly"),
}

data class Ritual(
    val id: Long,
    val text: String,
    val rhythm: Rhythm,
    /** WEEKLY: ISO day of week (1 = Monday … 7 = Sunday). */
    val weekday: Int? = null,
    /** MONTHLY: 1–31; null = some time each month. */
    val dayOfMonth: Int? = null,
    /** YEARLY, unless [lifeMomentUid] points at a Lio remembered date. */
    val month: Int? = null,
    val day: Int? = null,
    val lifeMomentUid: String? = null,
    val archived: Boolean = false,
    val personUids: Set<String> = emptySet(),
    val createdAt: Long = 0,
    val editedAt: Long = 0,
) {
    companion object {
        /** AN-4. */
        const val MAX = 140
        fun clean(text: String?): String? = text?.trim()?.take(MAX)?.ifBlank { null }
    }
}

/** When a Ritual next comes round: a day, or "some time this month". Never a countdown. */
sealed interface Occurrence {
    data class On(val date: LocalDate) : Occurrence
    data object SomeTimeThisMonth : Occurrence
}

object Rituals {
    /** AN-2: "Coming up" looks this far ahead: today and the next six days. */
    const val COMING_UP_DAYS = 7L

    private val dayMonth = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)

    /**
     * The next time [r] comes round, on or after [today]; computed only when shown, never stored. [dateOf] resolves a Lio
     * remembered date by uid to (month, day), or null when it no longer exists. NONE, and YEARLY without a date, have none.
     */
    fun next(r: Ritual, today: LocalDate, dateOf: (String) -> Pair<Int, Int>? = { null }): Occurrence? = when (r.rhythm) {
        Rhythm.NONE -> null
        Rhythm.WEEKLY -> r.weekday?.takeIf { it in 1..7 }?.let { w ->
            Occurrence.On(today.plusDays(((w - today.dayOfWeek.value + 7) % 7).toLong()))
        }
        Rhythm.MONTHLY -> when (val d = r.dayOfMonth?.takeIf { it in 1..31 }) {
            null -> Occurrence.SomeTimeThisMonth
            else -> {
                val thisMonth = today.withDayOfMonth(minOf(d, today.lengthOfMonth()))
                if (!thisMonth.isBefore(today)) Occurrence.On(thisMonth)
                else today.plusMonths(1).let { n -> Occurrence.On(n.withDayOfMonth(minOf(d, n.lengthOfMonth()))) }
            }
        }
        Rhythm.YEARLY -> {
            val md = r.lifeMomentUid?.let(dateOf) ?: r.month?.let { m -> r.day?.let { d -> m to d } }
            md?.takeIf { (m, d) -> m in 1..12 && d in 1..31 }?.let { (m, d) ->
                fun on(y: Int): LocalDate? = runCatching {
                    // 29 February comes round on 28 February in other years; never an invalid date.
                    if (m == 2 && d == 29 && !Year.isLeap(y.toLong())) LocalDate.of(y, 2, 28)
                    else LocalDate.of(y, m, minOf(d, java.time.YearMonth.of(y, m).lengthOfMonth()))
                }.getOrNull()
                val thisYear = on(today.year) ?: return@let null
                Occurrence.On(if (!thisYear.isBefore(today)) thisYear else on(today.year + 1) ?: return@let null)
            }
        }
    }

    /** Words for an occurrence: a weekday within the week, a date otherwise, or "Some time this month". Never "in N days". */
    fun words(o: Occurrence?, today: LocalDate): String? = when (o) {
        null -> null
        Occurrence.SomeTimeThisMonth -> "Some time this month"
        is Occurrence.On -> if (o.date.isBefore(today.plusDays(COMING_UP_DAYS))) o.date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
            else o.date.format(dayMonth)
    }

    /** "Every Sunday", "Every month on the 15th"… how the rhythm itself reads (the user's choice, shown back). */
    fun rhythmWords(r: Ritual): String = when (r.rhythm) {
        Rhythm.NONE -> "Now and then"
        Rhythm.WEEKLY -> r.weekday?.let { "Every " + DayOfWeek.of(it).getDisplayName(TextStyle.FULL, Locale.ENGLISH) } ?: "Weekly"
        Rhythm.MONTHLY -> r.dayOfMonth?.let { "Every month on the ${ordinal(it)}" } ?: "Some time each month"
        Rhythm.YEARLY -> if (r.lifeMomentUid != null) "Every year, on the day you remember" else
            r.month?.let { m -> r.day?.let { d -> "Every year on " + runCatching { LocalDate.of(2000, m, d).format(dayMonth) }.getOrDefault("$d/$m") } } ?: "Yearly"
    }

    private fun ordinal(n: Int) = n.toString() + when { n % 100 in 11..13 -> "th"; n % 10 == 1 -> "st"; n % 10 == 2 -> "nd"; n % 10 == 3 -> "rd"; else -> "th" }

    /**
     * AN-2 "Coming up": something you chose to remember is coming up. Only active Rituals with a dated occurrence from
     * [today] through today + 6, about at least one person you can see ([visible] uids: not hidden, not deleted).
     * Excludes NONE, "some time this month", archived ones and ones about only hidden or deleted people. Ordered by date,
     * then alphabetically. Nothing else (frequency, importance, creation date) ever orders it.
     */
    fun comingUp(all: List<Ritual>, visible: Set<String>, today: LocalDate, dateOf: (String) -> Pair<Int, Int>? = { null }): List<Pair<Ritual, LocalDate>> =
        all.asSequence()
            .filter { !it.archived && it.rhythm != Rhythm.NONE && it.personUids.any { u -> u in visible } }
            .mapNotNull { r -> (next(r, today, dateOf) as? Occurrence.On)?.let { r to it.date } }
            .filter { (_, d) -> !d.isBefore(today) && d.isBefore(today.plusDays(COMING_UP_DAYS)) }
            .sortedWith(compareBy({ it.second }, { it.first.text.lowercase() }))
            .toList()
}

/**
 * What you chose for a Ritual's rhythm (the only inputs the flow asks for). YEARLY takes either a month and day or a Lio
 * remembered date (by uid: a reference, never a copy).
 */
sealed interface RitualRhythmChoice {
    data object NowAndThen : RitualRhythmChoice
    data class Weekly(val weekday: Int) : RitualRhythmChoice
    data class Monthly(val dayOfMonth: Int?) : RitualRhythmChoice
    data class Yearly(val month: Int, val day: Int) : RitualRhythmChoice
    data class YearlyOn(val lifeMomentUid: String) : RitualRhythmChoice

}
