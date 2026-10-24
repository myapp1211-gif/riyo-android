package com.riyo.app.domain.zone

/** What a deterministic text check found in a draft the user is about to share. Plain data; nothing is stored. */
enum class WarningKind { PERSON_NAME, PLACE_LABEL, HANDLE, LONG_DIGITS }

/** A warning with the matched range (end exclusive) so the screen can highlight it. The user decides. */
data class ContentWarning(val kind: WarningKind, val start: Int, val end: Int)

enum class HardStop { PHONE, EMAIL, LINK }

class TextCheck(val hardStops: Set<HardStop>, val warnings: List<ContentWarning>)

/**
 * Deterministic, rule-based, no language model, nothing kept (draft 6.3 point 3, 7). It runs on the user-made post draft that is
 * about to be shared, never on a saved Memory, and returns a value that nothing here stores.
 *
 * Z9 signed as recommended (R3): allowed as an explicit exception to B7 for the user-made draft copy only. The check reads only the text
 * it is handed and only to protect the person who wrote it.
 * OPEN: Z-phone-false-positive (a run of 7+ digits with separators, such as a date 2026-10-24, is stopped as a phone number: the safe side).
 */
object ZoneTextRules {
    // 7 to 15 digits with optional separators and a leading plus: a phone number.
    private val phone = Regex("""\+?\d(?:[\s().\-]?\d){6,14}""")
    private val email = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9\-]+(?:\.[A-Za-z0-9\-]+)*\.[A-Za-z]{2,}""")
    private val link = Regex("""(?i)\b(?:https?://|ftp://|www\.)\S+|\b[a-z0-9\-]+\.(?:com|org|net|in|io|co|me|app|xyz|info|gov|edu)\b(?:/\S*)?""")
    private val handle = Regex("""(?<![A-Za-z0-9._%+\-])@[A-Za-z0-9_.]{2,}""")
    private val digitRun = Regex("""\d{6,}""")

    fun check(text: String, knownPeopleNames: Set<String> = emptySet(), knownPlaceLabels: Set<String> = emptySet()): TextCheck {
        val stops = HashSet<HardStop>()
        if (email.containsMatchIn(text)) stops += HardStop.EMAIL
        if (link.containsMatchIn(text.replace(email, " "))) stops += HardStop.LINK
        val warnings = ArrayList<ContentWarning>()
        phone.findAll(text).forEach { m ->
            val digits = m.value.count { it.isDigit() }
            if (digits >= 7) stops += HardStop.PHONE
        }
        handle.findAll(text).forEach { warnings += ContentWarning(WarningKind.HANDLE, it.range.first, it.range.last + 1) }
        digitRun.findAll(text).forEach { m ->
            // Seven or more digits in a row is already a phone-like number (a hard stop); six is only worth a warning.
            if (m.value.length < 7) warnings += ContentWarning(WarningKind.LONG_DIGITS, m.range.first, m.range.last + 1)
        }
        fun words(names: Set<String>, kind: WarningKind) = names.map { it.trim() }.filter { it.length >= 2 }.forEach { n ->
            Regex("""(?i)(?<![\p{L}\p{N}])${Regex.escape(n)}(?![\p{L}\p{N}])""").findAll(text).forEach { warnings += ContentWarning(kind, it.range.first, it.range.last + 1) }
        }
        words(knownPeopleNames, WarningKind.PERSON_NAME)
        words(knownPlaceLabels, WarningKind.PLACE_LABEL)
        return TextCheck(stops, warnings.sortedWith(compareBy({ it.start }, { it.kind })))
    }
}
