package com.riyo.app.domain.engine

/**
 * DIO V1, E4 (owner decision DD-2, 2026-10-08): was the user mentioned in a group message?
 *
 * Conservative by contract: "mentioned you", "@you", or "@" followed by the whole-word **full** local profile name
 * (Gate P, sealed on the phone), at least [MIN_NAME_LENGTH] characters. "@Raj" never matches the profile "Rajat" and
 * "@Rajat" never matches the profile "Raj"; no first-name, partial or fuzzy matching. Chat apps wrap mentions in
 * invisible isolate marks (U+2068 and U+2069 around the name); those are stripped before matching, nothing else is normalised.
 *
 * A match is a signal only. Reaching the user needs a KNOWN participant (DD-3), the current mode, the planner and the
 * relay, once per attention instance.
 */
object Mentions {
    const val MIN_NAME_LENGTH = 3

    /** "@" is not a word character, so the boundary before it is spelled out: start of text or a non-name character. */
    private val GENERIC = Regex("""(\bmentioned you\b|(^|[^\p{L}\p{Nd}_])@you\b)""", RegexOption.IGNORE_CASE)
    /** Bidi isolates and zero-width characters chat apps put around a mention. */
    private val INVISIBLE = Regex("[\u2066-\u2069\u200B-\u200D\uFEFF]")
    private val SPACES = Regex("""\s+""")

    fun matches(text: String, profileName: String?): Boolean {
        val t = INVISIBLE.replace(text, "")
        if (GENERIC.containsMatchIn(t)) return true
        val name = profileName?.let { INVISIBLE.replace(it, "").trim().replace(SPACES, " ") }.orEmpty()
        if (name.length < MIN_NAME_LENGTH) return false
        val re = Regex("""(^|[^\p{L}\p{Nd}_])@${Regex.escape(name)}(?![\p{L}\p{Nd}_])""", RegexOption.IGNORE_CASE)
        return re.containsMatchIn(t)
    }
}
