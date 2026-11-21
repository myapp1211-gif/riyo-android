package com.riyo.app.domain.people

import java.text.Normalizer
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

    /**
     * N1-Q1 (owner direction): particles in other scripts, removed only when one stands alone as a whole word between
     * spaces, never with a regex word boundary (in Java a word boundary can fire next to an Indic vowel sign, inside a
     * word). Nothing is ever cut from inside a word in any script, so a name with an attached ending stays as typed.
     * Devanagari (Hindi): the possessive and dative particles ka, ki, ke, ko and "my". Tamil: "my" and "belonging to".
     * Arabic: none. The Latin list in [cleanWho] is unchanged.
     */
    private val PARTICLES = listOf(
        "का", "की", "के", "को", "मेरा", "मेरी", "मेरे",     // Devanagari
        "என்", "எனது", "என்னுடைய", "உடைய",                   // Tamil
    ).map { Normalizer.normalize(it, Normalizer.Form.NFC) }.toSet()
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
            val ofWho = Regex("""^\s*(?:of|for)\s+(\p{L}[\p{L}\p{M} .'&-]*)""").find(after)?.groupValues?.get(1)
            val who = (cleanWho(before, dropParticles = true) ?: ofWho?.let { cleanWho(it, dropParticles = true) })
            when {
                who == null -> {}
                who.equals("our", true) || who.equals("my", true) -> title = "Our ${hit.second.label.lowercase()}"
                else -> person = who
            }
        } else if (dateOk) {
            // A date and some words: a moment of the user's own ("Trip to Goa 12 Dec").
            // N1 round 2 (owner, OQ-1): a title is the user's own words, so the [PARTICLES] stay in it, as before N1.
            title = cleanWho(text, dropParticles = false)?.takeIf { it.length >= 3 }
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

    /**
     * RG-1 (RIO-05): a name keeps letters of any script and their combining marks (Unicode L and M), spaces, apostrophes,
     * hyphens and full stops; everything else becomes a space. A mark is kept only when it follows a kept letter or another
     * kept mark; a mark after a space, punctuation, the start or a removed character (for example U+FE0F or U+20E3 left
     * over from an emoji) becomes a space, so the name never starts with a mark. The name is in NFC, so an accent typed as
     * one character and the same accent typed as a separate mark give the same name. Length 1 to 40 as before.
     * N1-Q1: when [dropParticles] is true (the person paths only), a word that is exactly one of [PARTICLES] is dropped;
     * the comparison is on whole space-separated words only. When false (a moment's own title), the result is as before N1.
     */
    private fun cleanWho(s: String, dropParticles: Boolean): String? {
        val u = Normalizer.normalize(s, Normalizer.Form.NFC).replace(filler, " ")
            .replace(Regex("""'s\b|\bs'"""), " ")
            .replace(Regex("""\b(ka|ki|ke|ko|my|the|a|an|of|for|tell|riyo|that)\b"""), " ")
        // One code point at a time: a letter (L) is kept; a mark (Mn, Mc, Me) is kept only right after a kept letter or mark;
        // a space, '&', apostrophe, full stop or hyphen is kept; anything else becomes a space.
        val kept = buildString(u.length) {
            var afterLetterOrMark = false
            var i = 0
            while (i < u.length) {
                val cp = u.codePointAt(i)
                i += Character.charCount(cp)
                val type = Character.getType(cp)
                val mark = type == Character.NON_SPACING_MARK.toInt() || type == Character.COMBINING_SPACING_MARK.toInt() ||
                    type == Character.ENCLOSING_MARK.toInt()
                val keep = Character.isLetter(cp) || (mark && afterLetterOrMark)
                when {
                    keep -> appendCodePoint(cp)
                    cp == ' '.code || cp == '&'.code || cp == '\''.code || cp == '.'.code || cp == '-'.code -> append(cp.toChar())
                    else -> append(' ')
                }
                afterLetterOrMark = keep
            }
        }
        val t = kept.replace(Regex("""\s+"""), " ").trim().trim('-', '.', '&', ' ')
        if (t.isEmpty()) return if (Regex("""\bour\b""").containsMatchIn(s)) "our" else null
        if (t == "our") return "our"
        return t.split(" ").filter { it.isNotBlank() && !(dropParticles && it in PARTICLES) }.joinToString(" ") { w -> if (w in SMALL) w else w.replaceFirstChar { it.uppercase() } }
            .let { Normalizer.normalize(it, Normalizer.Form.NFC) }
            .takeIf { it.length in 1..40 }
    }

    // D-18 (RIO contract v2.0, Gate 3): no relationship is ever guessed from a name (kinship pre-selection removed).
}
