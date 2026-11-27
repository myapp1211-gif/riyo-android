package com.riyo.app.domain.lio

import java.text.BreakIterator
import java.text.Normalizer
import java.util.Locale

/**
 * Signed Lio Stage 1A R7 (IN-3): Private Collections. Entirely manual (PC-Q1b): nothing here creates, fills, suggests,
 * counts, ranks or matches anything. A name is your own text, stored and shown, never analysed (PC-Q3); names may repeat
 * (PC-Q3b). Collections keep your order (PC-Q6a); the Moments inside are oldest first (PC-Q6b).
 */
data class LioCollection(val id: Long, val uid: String, val name: String, val position: Int)

object LioCollections {
    /** OD-13 "Allowed, 60-char cap": at most 60 characters, cut at a whole character; no counter is shown. */
    const val MAX_NAME = 60

    /** What the name field keeps while you type: at most [MAX_NAME] whole characters (a character is never split). */
    fun capName(text: String): String {
        val it = BreakIterator.getCharacterInstance(Locale.ROOT).also { b -> b.setText(text) }
        var end = 0; var n = 0
        while (n < MAX_NAME) { val next = it.next(); if (next == BreakIterator.DONE) break; end = next; n++ }
        return text.substring(0, end)
    }

    /** The name as stored: NFC, trimmed, capped. Null when nothing is left (a blank name is refused: PC-Q3a). */
    fun cleanName(text: String): String? = capName(Normalizer.normalize(text, Normalizer.Form.NFC).trim()).trim().ifEmpty { null }

    /** PC-Q6b: the Moments of one collection, oldest first (then by id). No manual order inside a collection. */
    fun moments(memories: List<LioMemory>, members: Set<String>): List<LioMemory> =
        memories.filter { it.uid in members }.sortedWith(compareBy<LioMemory> { it.start }.thenBy { it.id })

    /** Moves the collection at [from] one step ([delta] = -1 up, +1 down) in your order; an impossible move changes nothing. */
    fun move(order: List<Long>, id: Long, delta: Int): List<Long> {
        val i = order.indexOf(id); val j = i + delta
        if (i < 0 || j !in order.indices) return order
        return order.toMutableList().also { val t = it[i]; it[i] = it[j]; it[j] = t }
    }
}
