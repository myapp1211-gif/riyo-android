package com.riyo.app.domain.rio

import com.riyo.app.domain.people.Person
import java.time.LocalDate

/*
 * P3-G1, RIO Relationship Suggestions (docs/phase3/RIO_RELATIONSHIP_SUGGESTIONS_CONTRACT.md, revision 5; owner decisions
 * P3-D61, P3-D62, P3-D65, P3-D66, P3-D67, P3-D68).
 *
 * One category only: INTENTION_RECALL. A suggestion brings back, word for word, an ACTIVE Relationship Intention you wrote
 * for a person, when you open that person and only if you allowed it. It is a presentation computed on view, never stored,
 * never Evidence, never sent to Tio, the Mirror, Home or a notification.
 *
 * "RIO may surface user-authored relationship context, but it must not semantically rewrite, summarize, interpret, expand,
 * strengthen, or generate a stronger meaning than the user expressed."
 *
 * Pure: everything here reads only what is passed in. The only inputs are the global switch, the person (Core identity and
 * hidden state), their RIO boundary, their Intentions and your own "Not now" / "Not from this" choices. Nothing else can
 * make, order or word a suggestion: no Season, label, note, Ritual, Moment, date, frequency, communication or inference.
 */

/** Your own choice to hold a suggestion back. NOT_NOW is a temporary pause; NOT_FROM_THIS persists until you undo it. */
enum class SuggestionSuppressionKind { NOT_NOW, NOT_FROM_THIS }

data class SuggestionSuppression(
    val personUid: String,
    val intentionUid: String,
    val kind: SuggestionSuppressionKind,
    /** NOT_NOW only: the local date from which the suggestion may return (dismissal day + 7). */
    val until: LocalDate? = null,
)

/** The one card: an ACTIVE Intention you wrote, for one person, shown exactly as you wrote it. */
data class IntentionRecall(
    val intentionId: Long,
    val intentionUid: String,
    /** The stored Intention text, unchanged. */
    val text: String,
    val personUid: String,
    val personName: String,
)

object RelationshipSuggestions {
    /** Q23 (P3-D65): "Not now" hides that suggestion for 7 local calendar days, never 7 × 24 hours. */
    const val NOT_NOW_DAYS = 7L

    // Owner-approved wording (P3-D65). Not to be paraphrased; the card adds nothing to the user's own words.
    const val WHY_LABEL = "Why am I seeing this?"
    const val NOT_NOW = "Not now"
    const val NOT_FROM_THIS = "Not from this"
    const val GLOBAL_LABEL = "Relationship suggestions"
    const val GLOBAL_DESCRIPTION = "Allow Riyo to surface intentions you've written for people you choose."

    fun cardLine1(intentionText: String): String = "You wrote: \"$intentionText\""
    fun cardLine2(name: String): String = "For $name."
    fun whyBody(name: String): String =
        "You wrote this intention for $name. You turned on suggestions for $name. Riyo shows it exactly as you wrote it and doesn't know whether it matters today."

    /**
     * P3-D66 / P3-D67: a "Not now" given on local date D lasts until D + 7. The suggestion is held back while
     * today < D + 7 and may return on D + 7 (the canonical RIO on-date convention, the same one Gate 3 pauses use).
     */
    fun notNowUntil(dismissedOn: LocalDate): LocalDate = dismissedOn.plusDays(NOT_NOW_DAYS)

    /** True while a "Not now" is still holding the suggestion back (on-date: ended once today >= until). */
    fun notNowActive(s: SuggestionSuppression, today: LocalDate): Boolean =
        s.kind == SuggestionSuppressionKind.NOT_NOW && s.until != null && today.isBefore(s.until)

    /**
     * Whether this person may show a suggestion at all (contract §6 rules 1–4), in the A9 suppression order: global switch,
     * then lifecycle (only ACTIVE people reach the UI), then hidden, then the person's own boundary. UNSET = OFF; PAUSED
     * with a date ends on that date (P3-D67); PAUSED without a date stays paused.
     */
    fun personEligible(globalOn: Boolean, person: Person, context: RelationshipContext?, today: LocalDate): Boolean =
        globalOn && person.uid.isNotBlank() && !person.hidden && Boundaries.effective(context, today) == SuggestionSetting.ON

    /**
     * The one suggestion for this person, or null (no card and no empty state). Contract §6: global switch ON; person
     * eligible; an ACTIVE Intention linked to them; no active "Not now" and no "Not from this" for that (Intention, person).
     * When several qualify, the first in Person Detail's existing order wins: oldest createdAt first, the immutable uid
     * breaking ties (Q20, P3-D62). Order is position only, never importance.
     */
    fun pick(
        globalOn: Boolean,
        person: Person,
        context: RelationshipContext?,
        intentions: List<RelationshipIntention>,
        suppressions: List<SuggestionSuppression>,
        today: LocalDate,
    ): IntentionRecall? {
        if (!personEligible(globalOn, person, context, today)) return null
        val mine = suppressions.filter { it.personUid == person.uid }
        val held = mine.filter { it.kind == SuggestionSuppressionKind.NOT_FROM_THIS || notNowActive(it, today) }.map { it.intentionUid }.toSet()
        val first = intentions
            .filter { !it.archived && person.uid in it.personUids && it.uid.isNotBlank() && it.uid !in held }
            .sortedWith(compareBy<RelationshipIntention>({ it.createdAt }, { it.uid }))
            .firstOrNull() ?: return null
        return IntentionRecall(first.id, first.uid, first.text, person.uid, person.name)
    }

    /**
     * The person's "Not from this" list (P3-D66, P3-D68): only the Intentions you chose "Not from this" for, in the same
     * order as Person Detail lists Intentions. Never lists a "Not now": that is a temporary pause with no early undo.
     */
    fun notFromThis(person: Person, intentions: List<RelationshipIntention>, suppressions: List<SuggestionSuppression>): List<RelationshipIntention> {
        val excluded = suppressions
            .filter { it.personUid == person.uid && it.kind == SuggestionSuppressionKind.NOT_FROM_THIS }
            .map { it.intentionUid }.toSet()
        return intentions.filter { person.uid in it.personUids && it.uid in excluded }
            .sortedWith(compareBy<RelationshipIntention>({ it.createdAt }, { it.uid }))
    }
}
