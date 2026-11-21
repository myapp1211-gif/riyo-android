package com.riyo.app.domain.people

import java.text.Normalizer

/**
 * N1 (owner answers A, C, F and G): the one shared rule for a person's name on a new save, and for the RIO relationship
 * label. Pure Kotlin; it stores nothing.
 *
 * [clean] puts the text in NFC, trims it, then keeps at most [MAX] UTF-16 units (the same measure as the earlier
 * `trim().take(40)`), cut back to the last place that splits no character: a surrogate pair is never split, and a letter
 * is never separated from the combining marks that follow it (Unicode Mn, Mc and Me). A zero-width joiner (U+200D) also
 * stays with the characters on both sides of it. Whitespace the cut leaves at the end is trimmed, so cleaning a cleaned
 * name changes nothing. A name already within the limit is only put in NFC and trimmed, as before. Blank handling stays
 * with each caller (for example the `ifBlank` fall-back in an edit).
 *
 * [same] is the duplicate-by-name check (answer C): both sides in NFC, still ignoring case.
 *
 * New saves only (answer A): nothing here rewrites a stored row.
 */
object PersonNames {
    const val MAX = 40
    private const val ZWJ = 0x200D

    fun nfc(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFC)

    /** NFC, trim, then the cut to [max] UTF-16 units at a whole character. */
    fun clean(raw: String, max: Int = MAX): String = cut(nfc(raw).trim(), max).trimEnd()

    /** The same name for a duplicate check: NFC on both sides, case ignored as before. */
    fun same(a: String, b: String): Boolean = nfc(a).equals(nfc(b), ignoreCase = true)

    /**
     * At most [max] UTF-16 units, ending at a whole character. If not even one whole character fits (a single letter
     * carrying more marks than the limit), the cut falls back to the last code-point boundary, so a surrogate pair is still
     * never split.
     */
    internal fun cut(s: String, max: Int): String {
        if (s.length <= max) return s
        var whole = 0      // the last place at or before max that splits no character
        var point = 0      // the last code-point boundary at or before max (the fall-back)
        var prev = -1
        var i = 0
        while (i <= max) { // s.length > max, so every i here is inside the string
            val cp = s.codePointAt(i)
            if (i > 0) {
                point = i
                if (!joinsPrevious(cp) && prev != ZWJ) whole = i
            }
            prev = cp
            i += Character.charCount(cp)
        }
        return s.substring(0, if (whole > 0) whole else point)
    }

    /** A combining mark, or a zero-width joiner, belongs with the character before it. */
    private fun joinsPrevious(cp: Int): Boolean {
        val type = Character.getType(cp)
        return type == Character.NON_SPACING_MARK.toInt() || type == Character.COMBINING_SPACING_MARK.toInt() ||
            type == Character.ENCLOSING_MARK.toInt() || cp == ZWJ
    }
}
