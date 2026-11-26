package com.riyo.app.domain.rio

import com.riyo.app.domain.people.PersonNames
import java.time.LocalDate

/*
 * RIO, Relationship Intelligence (RIO Domain Contract v2.0, docs/GATE3_RIO_REWORK_DESIGN.md). Everything here is
 * user-authored relationship context about a Core Person: Riyo never infers, scores, ranks, counts or changes any of it.
 * A relationship is not a score; communication is not connection; silence is not a problem.
 */

/** A7 (owner decision F1): the closed vocabulary. No custom Seasons, no history; never a score or a trigger. */
enum class Season(val label: String) {
    CLOSE("Close"),
    BECOMING_CLOSER("Becoming closer"),
    QUIET("Quiet"),
    DISTANT_NOT_BROKEN("Distant but not broken"),
    RECONNECTING("Reconnecting"),
}

/** A9: the suggestions axis. UNSET (nothing stored) behaves as OFF. */
enum class SuggestionSetting { ON, PAUSED, OFF, UNSET }

/** A3: presets are suggestions only; any free text is allowed, and Riyo never assigns one. */
object RelationshipLabels {
    // FD-4 (adopted): no "Important Person" preset, no replacement. A label already saved stays as the user typed it.
    val presets = listOf("Mom", "Dad", "Sister", "Brother", "Best Friend", "Close Friend", "Friend", "Partner", "Mentor", "Colleague",
        "Neighbor")
    const val MAX = 40
    const val NOTE_MAX = 1_000

    /** N1 (owner answer E): the label takes the shared name rule (NFC, trim, [MAX] at a whole character); blank is none. */
    fun clean(text: String?): String? = text?.let { PersonNames.clean(it, MAX) }?.ifBlank { null }
    fun cleanNote(text: String?): String? = text?.trim()?.take(NOTE_MAX)?.ifBlank { null }

    /** Signed RIO Amendment B, labels part, clause (1) and B1: a person carries at most 3 personal labels. */
    const val MAX_LABELS = 3

    /**
     * Owner's answer MQ-3 (26 Nov 2026): "Adding a label a person already has is refused quietly". Two labels are the same by
     * Master's reading of that answer: the duplicate check People already uses for names ([PersonNames.same]: NFC, case ignored).
     */
    fun same(a: String, b: String): Boolean = PersonNames.same(a, b)

    fun hasDuplicate(labels: List<String>): Boolean = labels.indices.any { i -> (0 until i).any { j -> same(labels[i], labels[j]) } }

    /**
     * B (1), B2 b: the new label goes after the ones already there (the order added). Null, so nothing changes, when the text is
     * blank after [clean], when [MAX_LABELS] already exist, or when the person already has it (MQ-3, refused quietly).
     */
    fun added(current: List<String>, text: String?): List<String>? {
        val c = clean(text) ?: return null
        if (current.size >= MAX_LABELS || current.any { same(it, c) }) return null
        return current + c
    }

    /**
     * Owner's answer MQ-4: an edited label stays where it was. A blank edit removes it (B (6): the user may delete any one).
     * Null, so nothing changes, when [position] is not a label or the edit would repeat another of the person's labels (MQ-3).
     */
    fun edited(current: List<String>, position: Int, text: String?): List<String>? {
        if (position !in current.indices) return null
        val others = current.filterIndexed { i, _ -> i != position }
        val c = clean(text) ?: return others
        if (others.any { same(it, c) }) return null
        return current.toMutableList().also { it[position] = c }
    }

    /** B (6): the user deletes one label. Null (nothing changes) unless [position] still holds exactly [text]. */
    fun removed(current: List<String>, position: Int, text: String): List<String>? =
        if (current.getOrNull(position) == text) current.filterIndexed { i, _ -> i != position } else null
}

/**
 * One person's relationship context. Absent = REMOVED / never set. Signed RIO Amendment B, labels part (storage S1 by the
 * owner's G1-Q2): up to 3 personal labels in [label], [label2], [label3], in the order the user added them, always without a gap
 * (see [labels] and [withLabels]). [label] is today's one label, kept word for word.
 */
data class RelationshipContext(
    val personUid: String,
    val label: String? = null,
    val contextNote: String? = null,
    val season: Season? = null,
    val seasonSetAt: Long? = null,
    val suggestions: SuggestionSetting = SuggestionSetting.UNSET,
    /** PAUSED until this local date (ON again from it). Null = paused until changed. */
    val pausedUntil: LocalDate? = null,
    val updatedAt: Long = 0,
    val label2: String? = null,
    val label3: String? = null,
) {
    /** The person's labels in the order added (B2 b). Never sorted, ranked or counted for anything (clause (1)). */
    val labels: List<String> get() = listOfNotNull(label, label2, label3)

    /** The same labels in the same order, stored without a gap. Each label's text is kept exactly as it is: nothing is re-cleaned. */
    fun withLabels(list: List<String>): RelationshipContext {
        require(list.size <= RelationshipLabels.MAX_LABELS)
        return copy(label = list.getOrNull(0), label2 = list.getOrNull(1), label3 = list.getOrNull(2))
    }

    val isEmpty: Boolean get() = labels.isEmpty() && contextNote == null && season == null && suggestions == SuggestionSetting.UNSET
}

/** A9: what a boundary means today. Pure; RIO's suggestions (a future gate) must respect it. */
object Boundaries {
    fun effective(c: RelationshipContext?, today: LocalDate): SuggestionSetting = when (val s = c?.suggestions ?: SuggestionSetting.UNSET) {
        SuggestionSetting.UNSET -> SuggestionSetting.OFF
        SuggestionSetting.PAUSED -> if (c?.pausedUntil != null && !today.isBefore(c.pausedUntil)) SuggestionSetting.ON else SuggestionSetting.PAUSED
        else -> s
    }
}

/**
 * A8: a Relationship Intention, in your own words, about one or more people. Not a task, goal, deadline, reminder, streak,
 * completion or score: Riyo never analyses the text or infers whether it happened. Shown literally.
 */
data class RelationshipIntention(
    val id: Long,
    val text: String,
    val archived: Boolean,
    val personUids: Set<String>,
    val createdAt: Long,
    val editedAt: Long,
    /** M1 identity (never changed). P3-G1 keys "Not now" / "Not from this" by it. */
    val uid: String = "",
) {
    companion object {
        const val MAX = 500
        fun clean(text: String?): String? = text?.trim()?.take(MAX)?.ifBlank { null }
    }
}
