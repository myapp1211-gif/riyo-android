package com.riyo.app.domain.zone

import java.time.Instant
import java.time.ZoneId

enum class ZoneAction { POST_MOMENT, POST_ECHO, REACT, REPORT }

/** When a Zone identity first appeared. New identities get tighter limits and a hold queue (draft 5.5). Not a person's age. */
class IdentityStanding(val createdAt: Instant)

sealed class RateDecision {
    object Allowed : RateDecision() { override fun toString() = "Allowed" }
    /** Over the cap for the local day; the cap resets at the next local midnight. */
    class Denied(val nextAllowedAt: Instant) : RateDecision()
}

/**
 * Per-day caps as pure policy (draft 9 posting limits, 5.5, 10.4; audit Z0-6). The caller supplies the timestamps of the identity's
 * earlier actions and the current instant; the zone is injected, and a "day" is a calendar day in that zone, so a day with a clock
 * change is 23 or 25 hours long and is still one day. Nothing here reads a clock, a database or an identity beyond its first-seen time.
 *
 * Z11 signed as STARTING figures; all numbers come from [ZoneLimits].
 */
class RateLimitPolicy(private val zone: ZoneId, private val limits: ZoneLimits) {

    fun isNewIdentity(standing: IdentityStanding, now: Instant) =
        now.isBefore(standing.createdAt.plus(limits.newIdentityPeriod))

    /** New identities' posts and Echoes go to the hold queue first (draft 5.5, 10.1). */
    fun holdsForReview(standing: IdentityStanding, now: Instant) = isNewIdentity(standing, now)

    fun capFor(action: ZoneAction, isNew: Boolean): Int = when (action) {
        ZoneAction.POST_MOMENT -> if (isNew) limits.newIdentityMomentsPerDay else limits.momentsPerDay
        ZoneAction.POST_ECHO -> if (isNew) limits.newIdentityEchoesPerDay else limits.echoesPerDay
        ZoneAction.REACT -> if (isNew) limits.newIdentityReactionsPerDay else limits.reactionsPerDay
        ZoneAction.REPORT -> if (isNew) limits.newIdentityReportsPerDay else limits.reportsPerDay
    }

    fun decide(action: ZoneAction, standing: IdentityStanding, history: List<Instant>, now: Instant): RateDecision {
        val today = now.atZone(zone).toLocalDate()
        val used = history.count { it.atZone(zone).toLocalDate() == today }
        if (used < capFor(action, isNewIdentity(standing, now))) return RateDecision.Allowed
        return RateDecision.Denied(today.plusDays(1).atStartOfDay(zone).toInstant())
    }
}
