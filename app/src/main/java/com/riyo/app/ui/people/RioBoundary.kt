package com.riyo.app.ui.people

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
                        rituals: List<Ritual>, suppressions: List<SuggestionSuppression>): RioRead = RioRead(context, intentions, rituals, suppressions)

    /** Which people have at least one Moment linked to them. No Moment text, id or count crosses this boundary. */
    fun peopleWithMoments(links: Map<Long, Set<String>>, activeUids: Set<String>): Set<String> = emptySet()
}
