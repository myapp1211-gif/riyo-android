package com.riyo.app.domain.zone

enum class ReactionRefusal { OWN_MOMENT, ECHO_IS_NOT_A_REACTION }

sealed class ReactionDecision {
    /** Record [kind] for this person on this Moment, replacing [previous] if there was one (one kind per person per Moment). */
    data class Set(val kind: ResonanceKind, val previous: ResonanceKind?) : ReactionDecision()
    object Unchanged : ReactionDecision() { override fun toString() = "Unchanged" }
    data class Refused(val reason: ReactionRefusal) : ReactionDecision()
}

/**
 * Reaction rules (draft 8.1, ZT8): one kind per person per Moment; the person may change or remove it; not on your own Moment; an
 * Echo is not a one-tap reaction; there is no reaction to an Echo (no such call exists). Removal needs no rule: it is always allowed.
 * The author never learns who reacted: nothing here returns an identity.
 */
object ReactionRules {
    fun decide(viewerIsAuthor: Boolean, kind: ResonanceKind, existing: ResonanceKind?): ReactionDecision = when {
        viewerIsAuthor -> ReactionDecision.Refused(ReactionRefusal.OWN_MOMENT)
        kind == ResonanceKind.ECHO -> ReactionDecision.Refused(ReactionRefusal.ECHO_IS_NOT_A_REACTION)
        existing == kind -> ReactionDecision.Unchanged
        else -> ReactionDecision.Set(kind, existing)
    }
}

enum class EchoProblem { EMPTY, TOO_LONG, CONTAINS_LINK, CONTAINS_CONTACT, MENTION, OWN_MOMENT, ALREADY_ECHOED }

sealed class EchoCheck {
    class Ok(val text: String) : EchoCheck()
    class Refused(val problems: List<EchoProblem>) : EchoCheck()
}

/**
 * Echo rules (draft 8.4): plain text, a length cap, no links, no contact details, no @mention, one Echo per person per Moment.
 *
 * OPEN: Z-echo-length (280 is the draft's PROPOSED cap, see [ZoneLimits.echoMaxChars]).
 * OPEN: Z-echo-own-moment (the draft forbids a reaction on your own Moment and bars the author from replying to an Echo, but does not
 * say whether an author may write an Echo on their own Moment. The safest reading is refused, so it is.)
 */
object EchoRules {
    fun check(text: String, limits: ZoneLimits, viewerIsAuthor: Boolean, alreadyEchoed: Boolean): EchoCheck {
        val t = text.trim()
        val problems = ArrayList<EchoProblem>()
        if (t.isEmpty()) problems += EchoProblem.EMPTY
        if (t.length > limits.echoMaxChars) problems += EchoProblem.TOO_LONG
        val c = ZoneTextRules.check(t)
        if (HardStop.LINK in c.hardStops) problems += EchoProblem.CONTAINS_LINK
        if (HardStop.EMAIL in c.hardStops || HardStop.PHONE in c.hardStops) problems += EchoProblem.CONTAINS_CONTACT
        if (c.warnings.any { it.kind == WarningKind.HANDLE }) problems += EchoProblem.MENTION
        if (viewerIsAuthor) problems += EchoProblem.OWN_MOMENT
        if (alreadyEchoed) problems += EchoProblem.ALREADY_ECHOED
        return if (problems.isEmpty()) EchoCheck.Ok(t) else EchoCheck.Refused(problems)
    }
}
