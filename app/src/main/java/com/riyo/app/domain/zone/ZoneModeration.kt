package com.riyo.app.domain.zone

import java.time.Instant

enum class ActorKind { SYSTEM_RULE, HUMAN_MODERATOR, AUTHOR }

/** A moderator's internal pseudonym for the audit trail. It is staff data, never a Zone user's identity. */
class ModeratorId(val value: String) {
    init { require(value.isNotBlank()) }
    override fun equals(other: Any?) = other is ModeratorId && other.value == value
    override fun hashCode() = value.hashCode()
    override fun toString() = "ModeratorId($value)"
}

sealed class ModerationActor(val kind: ActorKind) {
    /** An automatic, rule-based step (no language model: PV-5, Freeze 35). [ruleId] names the rule. */
    class SystemRule(val ruleId: String) : ModerationActor(ActorKind.SYSTEM_RULE) { init { require(ruleId.isNotBlank()) } }
    class Human(val moderator: ModeratorId) : ModerationActor(ActorKind.HUMAN_MODERATOR)
    object Author : ModerationActor(ActorKind.AUTHOR)
}

enum class ModerationReason {
    PASSED_RULES, NEW_IDENTITY_HOLD, FLAGGED_BY_RULE, SELF_HARM_RULE, REPORT_RECEIVED, REPORT_THRESHOLD,
    POLICY_VIOLATION, KEPT_AFTER_REVIEW, APPEAL_UPHELD, EXPIRED_BY_AGE,
}

class TransitionRequest(val to: ModerationState, val actor: ModerationActor, val reason: ModerationReason?, val at: Instant)

/** Facts about earlier decisions that the appeal rules need. */
data class ModerationContext(val priorDeciders: Set<ModeratorId> = emptySet(), val appealsUsed: Int = 0)

/** What gets written to the audit trail. Deliberately no installation, account, location, contact or Zone-identity field. */
data class ModerationAuditRecord(
    val from: ModerationState,
    val to: ModerationState,
    val actorKind: ActorKind,
    val actorRef: String?,
    val reason: ModerationReason?,
    val at: Instant,
)

sealed class TransitionResult {
    class Applied(val newState: ModerationState, val audit: ModerationAuditRecord) : TransitionResult()
    class Illegal(val why: String) : TransitionResult()
}

/**
 * The moderation state machine as data plus one function (draft 10.1, ZT12). Legal transitions only; every entry names who may
 * trigger it; a human transition needs an actor and a reason; an appeal is allowed once and never by the person who made the decision.
 *
 * OPEN: Z-moderation-states (the state list is the audit's, with WITHDRAWN and EXPIRED added; the draft's "second reviewer for
 * removals reported by many" [PROPOSED] and "escalation ladder" are not modelled in Z0).
 * OPEN: Z12 (who staffs moderation, response times and the self-harm care path are operations decisions; none are encoded here).
 */
object ModerationMachine {
    private val S = ActorKind.SYSTEM_RULE
    private val H = ActorKind.HUMAN_MODERATOR
    private val A = ActorKind.AUTHOR

    val table: Map<ModerationState, Map<ModerationState, Set<ActorKind>>> = mapOf(
        ModerationState.SUBMITTED to mapOf(
            ModerationState.HELD to setOf(S), ModerationState.VISIBLE to setOf(S), ModerationState.REJECTED to setOf(S),
            ModerationState.WITHDRAWN to setOf(A),
        ),
        ModerationState.HELD to mapOf(
            ModerationState.VISIBLE to setOf(H), ModerationState.REJECTED to setOf(H), ModerationState.WITHDRAWN to setOf(A),
        ),
        ModerationState.VISIBLE to mapOf(
            ModerationState.REPORTED to setOf(S), ModerationState.HELD to setOf(S), ModerationState.REMOVED to setOf(H),
            ModerationState.WITHDRAWN to setOf(A), ModerationState.EXPIRED to setOf(S),
        ),
        ModerationState.REPORTED to mapOf(
            ModerationState.VISIBLE to setOf(H), ModerationState.HELD to setOf(S), ModerationState.REMOVED to setOf(H),
            ModerationState.WITHDRAWN to setOf(A), ModerationState.EXPIRED to setOf(S),
        ),
        // Restoring removed or rejected content is only ever an appeal (see [apply]).
        ModerationState.REMOVED to mapOf(ModerationState.VISIBLE to setOf(H)),
        ModerationState.REJECTED to mapOf(ModerationState.VISIBLE to setOf(H)),
        ModerationState.WITHDRAWN to emptyMap(),
        ModerationState.EXPIRED to emptyMap(),
    )

    fun apply(current: ModerationState, request: TransitionRequest, context: ModerationContext = ModerationContext()): TransitionResult {
        val allowed = table.getValue(current)[request.to]
            ?: return TransitionResult.Illegal("$current to ${request.to} is not a legal transition")
        val actor = request.actor
        if (actor.kind !in allowed) return TransitionResult.Illegal("${actor.kind} may not move $current to ${request.to}")
        if (actor is ModerationActor.Human && request.reason == null) return TransitionResult.Illegal("a human decision needs a reason")
        if (current == ModerationState.REMOVED || current == ModerationState.REJECTED) {
            if (request.reason != ModerationReason.APPEAL_UPHELD) return TransitionResult.Illegal("removed content is restored only through an appeal")
            if (context.appealsUsed >= 1) return TransitionResult.Illegal("one appeal only")
            if (actor is ModerationActor.Human && actor.moderator in context.priorDeciders) return TransitionResult.Illegal("the appeal goes to a different reviewer")
        }
        val ref = when (actor) {
            is ModerationActor.SystemRule -> actor.ruleId
            is ModerationActor.Human -> actor.moderator.value
            ModerationActor.Author -> null
        }
        return TransitionResult.Applied(request.to, ModerationAuditRecord(current, request.to, actor.kind, ref, request.reason, request.at))
    }
}
