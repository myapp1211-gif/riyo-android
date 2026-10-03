package com.riyo.app.domain.engine

import com.riyo.app.domain.model.RiyoNotification

/*
 * INVARIANT 8 WORDS (audit 2026-10-04, docs/INVARIANT8_AUDIT.md, all fixes approved): "Riyo never converts uncertainty into
 * certainty. Every claim carries provenance (OBSERVED, INFERRED, CONFIRMED) and confidence, and unknown is shown honestly."
 * The shared wording for claims whose provenance or confidence the audit found missing. Pure, so it is tested directly.
 */
object ClaimWords {
    /** #1: a level for text Android withheld would be a rating from no evidence. */
    const val NOT_RATED = "Not rated: Android hid its text"

    fun levelLabel(n: RiyoNotification): String = if (TextSignals.isHidden(n.title, n.text)) NOT_RATED else n.level.label

    /** #3, #5: how sure a pattern or estimate is, from how many comparable days it rests on. */
    fun strength(days: Int): String = when {
        days >= 10 -> "steady"
        days >= 5 -> "medium confidence"
        else -> "rough estimate"
    }

    /** #3: the forecast's confidence line. */
    fun forecastBasis(days: Int): String = "${strength(days).replaceFirstChar { it.uppercase() }} · from $days similar ${if (days == 1) "day" else "days"} of yours"

    /** #9: "never" overstates a finite window; say what was observed. */
    const val NOT_ACTED_RECENTLY = "you haven't acted on it in the last 2 weeks"
}
