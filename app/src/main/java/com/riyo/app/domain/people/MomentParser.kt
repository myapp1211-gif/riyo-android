package com.riyo.app.domain.people

import java.time.LocalDate

/**
 * "Tell Riyo" in your own words: "Mom's birthday is November 14", "Dad ka birthday 3 March",
 * "our anniversary is 12 June 2014". Rule-based and on-device (no AI, no network). The result is
 * only a preview; nothing is saved until the user taps Remember.
 *
 * Numeric dates are read day-first (14/11), as written in India; ISO (2014-06-12) is year-first.
 */
object MomentParser {
    sealed interface Result
    data class Parsed(val person: String?, val kind: MomentKind, val month: Int, val day: Int, val year: Int?, val recurring: Boolean, val title: String?) : Result
    /** Understood who and what, but not when: the UI asks for the date. */
    data class NeedsDate(val person: String?, val kind: MomentKind) : Result
    data object NotUnderstood : Result

    private val months = mapOf(
        "january" to 1, "jan" to 1, "february" to 2, "feb" to 2, "march" to 3, "mar" to 3, "april" to 4, "apr" to 4, "may" to 5,
        "june" to 6, "jun" to 6, "july" to 7, "jul" to 7, "august" to 8, "aug" to 8, "september" to 9, "sept" to 9, "sep" to 9,
        "october" to 10, "oct" to 10, "november" to 11, "nov" to 11, "december" to 12, "dec" to 12,
    )
    private const val MONTH = "(january|february|march|april|may|june|july|august|september|october|november|december|jan|feb|mar|apr|jun|jul|aug|sept|sep|oct|nov|dec)"
    private val iso = Regex("""\b(\d{4})-(\d{1,2})-(\d{1,2})\b""")
    private val numeric = Regex("""\b(\d{1,2})[/.\-](\d{1,2})(?:[/.\-](\d{2,4}))?\b""")
    private val dayMonth = Regex("""\b(\d{1,2})(?:st|nd|rd|th)?\s+(?:of\s+)?$MONTH\b\.?,?(?:\s+(\d{4}))?""")
    private val monthDay = Regex("""\b$MONTH\.?\s+(\d{1,2})(?:st|nd|rd|th)?\b,?(?:\s+(\d{4}))?""")

    /** Longest phrases first, so "work anniversary" wins over "anniversary". */
    private val kinds = listOf(
        "death anniversary" to MomentKind.REMEMBRANCE, "punyatithi" to MomentKind.REMEMBRANCE, "barsi" to MomentKind.REMEMBRANCE,
        "remembrance" to MomentKind.REMEMBRANCE,
        "work anniversary" to MomentKind.WORK_ANNIVERSARY, "wedding anniversary" to MomentKind.ANNIVERSARY, "anniversary" to MomentKind.ANNIVERSARY,
        "birthday" to MomentKind.BIRTHDAY, "b'day" to MomentKind.BIRTHDAY, "bday" to MomentKind.BIRTHDAY, "janamdin" to MomentKind.BIRTHDAY,
        "janmdin" to MomentKind.BIRTHDAY, "janmadin" to MomentKind.BIRTHDAY,
        "graduation" to MomentKind.GRADUATION, "housewarming" to MomentKind.HOUSEWARMING, "griha pravesh" to MomentKind.HOUSEWARMING,
        "milestone" to MomentKind.MILESTONE,
    )
    val RECURRING = setOf(MomentKind.BIRTHDAY, MomentKind.ANNIVERSARY, MomentKind.WORK_ANNIVERSARY, MomentKind.REMEMBRANCE)
    private val SMALL = setOf("and", "&", "to", "at", "in", "with", "from")
    private val filler = Regex("""\b(remind me (?:about|of)|remember|every year|yearly|annually|each year|please|is on|falls on|is|on|it's|its|hai|tha|was)\b""")

    fun parse(input: String, today: LocalDate = LocalDate.now()): Result {
        val raw = input.trim().replace('’', '\'')
        if (raw.isBlank()) return NotUnderstood
        var text = raw.lowercase()
        val everyYear = Regex("""every year|yearly|annually|each year|har saal""").containsMatchIn(text)

        // When.
        var month: Int? = null; var day: Int? = null; var year: Int? = null
        var dateSpan: IntRange? = null
        iso.find(text)?.let { m -> year = m.groupValues[1].toInt(); month = m.groupValues[2].toInt(); day = m.groupValues[3].toInt(); dateSpan = m.range }
        if (month == null) dayMonth.find(text)?.let { m ->
            day = m.groupValues[1].toInt(); month = months[m.groupValues[2]]; year = m.groupValues[3].toIntOrNull(); dateSpan = m.range
        }
        if (month == null) monthDay.find(text)?.let { m ->
            month = months[m.groupValues[1]]; day = m.groupValues[2].toInt(); year = m.groupValues[3].toIntOrNull(); dateSpan = m.range
        }
        if (month == null) numeric.find(text)?.let { m ->
            day = m.groupValues[1].toInt(); month = m.groupValues[2].toInt()
            year = m.groupValues[3].toIntOrNull()?.let { if (it < 100) (if (2000 + it > today.year) 1900 + it else 2000 + it) else it }
            dateSpan = m.range
        }
        dateSpan?.let { text = text.replaceRange(it, " ") }
        val dateOk = month != null && day != null && MomentCalendar.valid(month!!, day!!) && (year == null || year!! in 1900..today.year + 50)

        // What.
        val hit = kinds.firstOrNull { (k, _) -> Regex("""\b${Regex.escape(k)}\b""").containsMatchIn(text) }
        val kind = hit?.second

        // Who: what's left around the kind word ("Mom's", "Dad ka", "of Priya"), never invented.
        var person: String? = null
        var title: String? = null
        if (hit != null) {
            val idx = text.indexOf(hit.first)
            val before = text.substring(0, idx)
            val after = text.substring(idx + hit.first.length)
            val ofWho = Regex("""^\s*(?:of|for)\s+([a-z][a-z .'&-]*)""").find(after)?.groupValues?.get(1)
            val who = (cleanWho(before) ?: ofWho?.let { cleanWho(it) })
            when {
                who == null -> {}
                who.equals("our", true) || who.equals("my", true) -> title = "Our ${hit.second.label.lowercase()}"
                else -> person = who
            }
        } else if (dateOk) {
            // A date and some words: a moment of the user's own ("Trip to Goa 12 Dec").
            title = cleanWho(text)?.takeIf { it.length >= 3 }
        }

        return when {
            kind == null && title == null -> NotUnderstood
            !dateOk && kind != null -> if (month == null) NeedsDate(person, kind) else NotUnderstood
            !dateOk -> NotUnderstood
            else -> {
                val k = kind ?: MomentKind.CUSTOM
                // Birthdays, anniversaries and remembrance recur; anything else is a one-off on its next date unless asked.
                val yearly = everyYear || k in RECURRING
                val y = year ?: if (yearly) null else MomentCalendar.next(LifeMoment(kind = k, month = month!!, day = day!!), today)?.year
                Parsed(person, k, month!!, day!!, y, yearly, title)
            }
        }
    }

    private fun cleanWho(s: String): String? {
        val t = s.replace(filler, " ")
            .replace(Regex("""'s\b|\bs'"""), " ")
            .replace(Regex("""\b(ka|ki|ke|ko|my|the|a|an|of|for|tell|riyo|that)\b"""), " ")
            .replace(Regex("""[^a-z &'.-]"""), " ")
            .replace(Regex("""\s+"""), " ").trim().trim('-', '.', '&', ' ')
        if (t.isEmpty()) return if (Regex("""\bour\b""").containsMatchIn(s)) "our" else null
        if (t == "our") return "our"
        return t.split(" ").filter { it.isNotBlank() }.joinToString(" ") { w -> if (w in SMALL) w else w.replaceFirstChar { it.uppercase() } }
            .takeIf { it.length in 1..40 }
    }

    /** A kinship word only pre-selects a chip in the visible preview; the user confirms or changes it. */
    fun suggestRelationship(name: String): Relationship? {
        val w = name.lowercase().split(Regex("""[^a-z]+""")).filter { it.isNotBlank() }.toSet()
        val partner = setOf("wife", "husband", "partner", "girlfriend", "boyfriend", "fiance", "fiancee", "spouse")
        val family = setOf("mom", "mum", "mother", "mummy", "mommy", "maa", "ma", "amma", "ammi", "aai", "dad", "father", "papa", "pappa", "appa", "abba",
            "baba", "sister", "brother", "didi", "bhaiya", "bhai", "behen", "son", "daughter", "grandma", "grandpa", "grandmother", "grandfather",
            "nani", "nana", "dadi", "dada", "aunt", "aunty", "uncle", "chacha", "chachi", "mama", "mami", "masi", "mausi", "bua", "cousin",
            "parents", "family", "in-laws", "sasur", "saas")
        return when {
            w.any { it in partner } -> Relationship.PARTNER
            w.any { it in family } -> Relationship.FAMILY
            else -> null
        }
    }
}
