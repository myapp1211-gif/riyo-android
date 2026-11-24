package com.riyo.app.ui.people

import com.riyo.app.domain.people.LifeMoment
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.rio.RelationshipContext
import com.riyo.app.domain.rio.RelationshipIntention
import com.riyo.app.domain.rio.Ritual
import com.riyo.app.domain.rio.SuggestionSuppression

/** Owner ruling OWNER-RIO-2A-SEALED-NO-PLACEHOLDER-1104 (C): the exact text when "Remove relationship context" could not be done. */
internal const val REMOVE_CONTEXT_FAILED = "Couldn't remove this context. Nothing was changed. Try again."

/** What RIO may show, after the sealed-person boundary (see [RioBoundary.forActivePeople]). */
internal data class RioRead(
    val context: Map<String, RelationshipContext>,
    val intentions: List<RelationshipIntention>,
    val rituals: List<Ritual>,
    val suppressions: List<SuggestionSuppression>,
)

/**
 * The RIO/People consumer boundary for sealed (pending-deletion) people. [activeUids] are the people Core still lists
 * (hidden ones included: they stay readable from their own detail). Pure, so it can be tested without a screen.
 */
internal object RioBoundary {
    fun forActivePeople(activeUids: Set<String>, context: Map<String, RelationshipContext>, intentions: List<RelationshipIntention>,
                        rituals: List<Ritual>, suppressions: List<SuggestionSuppression>): RioRead = RioRead(
        context = context.filterKeys { it in activeUids },
        // A sealed participant is simply absent; a record left with nobody (it was only theirs) is not shown. Shared records stay.
        intentions = intentions.mapNotNull { i -> i.personUids.filterTo(HashSet()) { it in activeUids }.takeIf { it.isNotEmpty() }?.let { i.copy(personUids = it) } },
        rituals = rituals.mapNotNull { r -> r.personUids.filterTo(HashSet()) { it in activeUids }.takeIf { it.isNotEmpty() }?.let { r.copy(personUids = it) } },
        suppressions = suppressions.filter { it.personUid in activeUids },
    )

    /**
     * FD-1 c (CC-3, OD-06 a): the remembered days the Rio tab's year ring and upcoming rows may show. A hidden person's days
     * are left out here, at the tab's one read point; days linked to no one and days of people who are not hidden stay.
     * Home, the day-of alert and the hidden person's own sheet read their days elsewhere and keep them.
     */
    fun rioTabMoments(people: List<Person>, moments: List<LifeMoment>): List<LifeMoment> {
        val shown = people.filterNot { it.hidden }.mapTo(HashSet()) { it.id }
        return moments.filter { m -> m.personId == null || m.personId in shown }
    }

    /** Which people have at least one Moment linked to them. No Moment text, id or count crosses this boundary. */
    fun peopleWithMoments(links: Map<Long, Set<String>>, activeUids: Set<String>): Set<String> =
        links.values.flatMapTo(HashSet()) { it }.filterTo(HashSet()) { it in activeUids }
}
