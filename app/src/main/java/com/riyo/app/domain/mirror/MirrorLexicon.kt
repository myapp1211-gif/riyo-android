package com.riyo.app.domain.mirror

/**
 * The Mirror's banned vocabulary (Freeze §18 plus owner M6) and the absence check (Freeze §26: "no template can express
 * absence"). Neutral count words (most, fewest, highest, lowest) are allowed (M6). User-authored text is never checked
 * here because it is never rendered by a template.
 */
object MirrorLexicon {
    /** Freeze §18 words and phrases. */
    private val PHRASES = listOf(
        "workday", "work hours", "evening routine", "family time", "relaxed", "hectic", "overloaded", "best", "worst",
        "because", "caused", "led to", "made you", "you became", "stressed", "happier", "needed", "quietest",
    )
    /** M6 stems (and the Freeze §18 words they cover: busy, productive, distracted, interrupted, calm, peaceful, restless). */
    private val STEMS = listOf("busy", "busi", "product", "distract", "interrupt", "calm", "peace", "rest")

    private val BANNED = Regex(
        (PHRASES.map { "\\b" + Regex.escape(it) + "\\b" } + STEMS.map { "\\b" + Regex.escape(it) + "\\w*" }).joinToString("|"),
        RegexOption.IGNORE_CASE,
    )
    private val ABSENCE = Regex("\\b(no|zero|none|never|absent|missing)\\b|didn't|did not|nothing happened", RegexOption.IGNORE_CASE)

    fun violations(text: String): List<String> = BANNED.findAll(text).map { it.value.lowercase() }.distinct().toList()
    fun absence(text: String): List<String> = ABSENCE.findAll(text).map { it.value.lowercase() }.distinct().toList()
}
