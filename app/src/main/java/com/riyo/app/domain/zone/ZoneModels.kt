package com.riyo.app.domain.zone

import java.time.Instant
import java.time.LocalDate

/**
 * The fixed vocabulary (OWNER-SECTION9-DECISIONS-1024 item 6): Resonance, I've Been There, Echo. Nothing else, and no custom kinds.
 * Resonance and I've Been There are the two one-tap reactions. Echo is a short independent reflection with its own rules
 * ([EchoRules]); it appears here only so a Moment's counters and the vocabulary have one list. [ReactionRules] refuses ECHO as a reaction.
 * OPEN: Z-echo-in-vocabulary (whether Echo belongs in the same enum as the two reactions or in a separate type; one list is the
 * owner's wording; the draft's section 8.1 treats Echo as "not a reaction").
 */
enum class ResonanceKind { RESONANCE, IVE_BEEN_THERE, ECHO }

/** Why a Moment or Echo is in the state it is in. State machine: [ModerationMachine]. */
enum class ModerationState { SUBMITTED, HELD, VISIBLE, REPORTED, REMOVED, REJECTED, WITHDRAWN, EXPIRED }

/** Draft 10.4 reason list. */
enum class ReportReason { ABUSE, IDENTIFIES_SOMEONE, SEXUAL_CONTENT, SELF_HARM, SPAM, OTHER }

/** What a report points at. A report is the only place an Echo may be named as a target, and it is a report, not a reply. */
sealed class ReportTarget {
    class OfMoment(val id: MomentId) : ReportTarget()
    class OfEcho(val id: EchoId) : ReportTarget()
}

/** At most a coarse part of the day (draft 6.2). OPEN: Z-day-part (the 12:00 split is Z0's own choice). */
enum class DayPart { MORNING, EVENING }

/** The date, coarsened to the week (draft 6.2: "this week"; exact date never). Monday of that week, in the injected zone. */
class WeekBucket(val weekStart: LocalDate) {
    override fun equals(other: Any?) = other is WeekBucket && other.weekStart == weekStart
    override fun hashCode() = weekStart.hashCode()
    override fun toString() = "WeekBucket($weekStart)"
}

/**
 * What would leave the phone for one Moment: only fields the user ticked (draft 6.2). There is deliberately no field for people,
 * a place label, labels not ticked, an exact time, a location of any kind, a Memory id, or anything about the author.
 */
data class ZoneMomentDraft(
    val text: String,
    val title: String?,
    val feeling: String?,
    val valueTags: List<String>,
    val week: WeekBucket?,
    val dayPart: DayPart?,
    val rating: Int?,
)

/** A Moment as a reader sees it. The counters are the Moment's own, already passed through the small-count policy. */
data class ZoneMomentView(
    val id: MomentId,
    val alias: ZoneAlias,
    val draft: ZoneMomentDraft,
    val counters: MomentCounterView,
    val echoes: List<ZoneEchoView>,
    val myReaction: ResonanceKind?,
    val mine: Boolean,
)

/** An Echo: attached to a Moment only. No target echo, no parent, no thread, no recipient. */
data class ZoneEcho(
    val id: EchoId,
    val momentId: MomentId,
    val alias: ZoneAlias,
    val text: String,
    val postedAt: Instant,
    val state: ModerationState,
)

/** What an Echo writer sends: text and the Moment it belongs to. */
data class EchoDraft(val momentId: MomentId, val text: String)

/** An Echo as shown under a Moment: its alias is text, not a link; there is nothing to tap through to. */
data class ZoneEchoView(val id: EchoId, val alias: ZoneAlias, val text: String)

/** Finite end of the day (draft 9). The only end state there is: no cursor, no "load more". */
enum class FeedEnd { ALL_FOR_TODAY }

data class DailyFeed(val moments: List<ZoneMomentView>, val end: FeedEnd)

/** Why the (future) service said no. Plain data; Z0 has no network, so OFFLINE is only a name the callers share. */
enum class ZoneRefusal { OFFLINE, RATE_LIMITED, NOT_FOUND, NOT_ALLOWED, OWN_MOMENT, ALREADY_ECHOED, TEXT_INVALID }

sealed class ZoneResult<out T> {
    class Ok<out T>(val value: T) : ZoneResult<T>()
    class Refused(val reason: ZoneRefusal) : ZoneResult<Nothing>()
}
