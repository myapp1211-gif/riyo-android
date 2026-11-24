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
}

/** One person's relationship context. Absent = REMOVED / never set. */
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
) {
    val isEmpty: Boolean get() = label == null && contextNote == null && season == null && suggestions == SuggestionSetting.UNSET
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
