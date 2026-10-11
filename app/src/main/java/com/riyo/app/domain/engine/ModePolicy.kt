package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.SpaceTreatment

/** How the current mode treats one item. Not a lifecycle state: nothing is stored or deleted by it. */
enum class ModeTreatment {
    /** Normal attention: NOW / TODAY / LATER by the existing rules. */
    SURFACE,
    /** Still in Attention, but it waits: LATER, never NOW. */
    DEFER,
    /** Captured and kept (History, Space), but not surfaced as attention now. */
    QUIET,
    /** Work mode: a "useful" work request or meeting change comes forward into TODAY (never straight to NOW). */
    BRING_FORWARD,
}

/** The treatment plus the plain reason it was chosen (for explanations and diagnostics). */
data class ModeDecision(val treatment: ModeTreatment, val why: ModeWhy)

enum class ModeWhy { NORMAL_MODE, SAFETY, YOUR_PIN, TIME_SENSITIVE, YOUR_RULE, SPACE_IN_MODE, WORK_FORWARD }

/**
 * The context layer. It runs *after* priority (which already contains the safety floor, rules
 * and learning) and *before* the Attention planner. It never changes classification, Spaces, the
 * stored score, rules or lifecycle. First match wins:
 *
 * 1. Safety floor: suspicious transaction, failed payment, security alert → SURFACE, every mode.
 * 2. Your per-item decision: pinned ("keep in Attention") → SURFACE.
 * 3. Time-sensitive: due within hours / overdue, plan change under 12 h, UPI request under 24 h → SURFACE.
 * 4. Your explicit rule: Prioritize → SURFACE (Sleep: DEFER, still visible). Mute stays muted.
 * 5. The mode's treatment of the item's Space (defaults + your adjustments).
 * 6. Learned behaviour and base scoring are already in the stored level.
 */
object ModePolicy {
    private const val HOUR = 3_600_000L
    private val PLAN_CHANGES = setOf(EventType.TRAVEL_CHANGE, EventType.MEETING_CHANGE)

    fun decide(n: RiyoNotification, ctx: ModeContext, now: Long): ModeDecision {
        if (ctx.mode == AttentionMode.NORMAL) return ModeDecision(ModeTreatment.SURFACE, ModeWhy.NORMAL_MODE)
        if (AttentionPlanner.isSafetyCritical(n) || Reason.SAFETY_FLOOR in n.reasonCodes) return ModeDecision(ModeTreatment.SURFACE, ModeWhy.SAFETY)
        if (n.isPinned) return ModeDecision(ModeTreatment.SURFACE, ModeWhy.YOUR_PIN)
        if (isTimeSensitive(n, now)) return ModeDecision(ModeTreatment.SURFACE, ModeWhy.TIME_SENSITIVE)
        if (Reason.RULE_PRIORITIZE in n.reasonCodes) {
            return ModeDecision(if (ctx.mode == AttentionMode.SLEEP) ModeTreatment.DEFER else ModeTreatment.SURFACE, ModeWhy.YOUR_RULE)
        }
        val space = ctx.settings.treatmentFor(ctx.mode, modeColumn(n))
        val workLike = n.category == Category.WORK || Reason.WORK_CONVERSATION in n.reasonCodes
        if (ctx.mode == AttentionMode.WORK && space == SpaceTreatment.LET_THROUGH && workLike && isWorkForward(n)) {
            return ModeDecision(ModeTreatment.BRING_FORWARD, ModeWhy.WORK_FORWARD)
        }
        return ModeDecision(
            when (space) {
                SpaceTreatment.LET_THROUGH -> ModeTreatment.SURFACE
                SpaceTreatment.LATER -> ModeTreatment.DEFER
                SpaceTreatment.QUIET -> ModeTreatment.QUIET
            },
            ModeWhy.SPACE_IN_MODE,
        )
    }

    /**
     * Which Space's setting applies. Chats in the Personal Space are read by conversation: a work
     * group follows the mode's Work setting, other group chatter its Social setting. Items the user
     * filed elsewhere (another Space, a custom Space) follow that Space.
     */
    fun modeColumn(n: RiyoNotification): String = when {
        n.spaceId != Category.PERSONAL.name -> n.spaceId
        Reason.WORK_CONVERSATION in n.reasonCodes -> Category.WORK.name
        Reason.GROUP_CHAT in n.reasonCodes -> Category.SOCIAL.name
        else -> n.spaceId
    }

    /** Genuinely time-sensitive: the same triggers that put something in NOW in any mode. */
    fun isTimeSensitive(n: RiyoNotification, now: Long): Boolean {
        val e = n.event ?: return false
        val age = now - n.postedAt
        val due = e.dueAt
        return (due != null && due <= now + 6 * HOUR) ||
            (e.type in PLAN_CHANGES && age <= 12 * HOUR) ||
            (e.type == EventType.UPI_REQUEST && age <= 24 * HOUR)
    }

    /** The last instants at which [isTimeSensitive] keeps its answer for [n]. Keep in step with it. */
    fun timeSensitiveEnds(n: RiyoNotification): List<Long> {
        val e = n.event ?: return emptyList()
        return listOfNotNull(
            e.dueAt?.let { it - 6 * HOUR - 1 },
            if (e.type in PLAN_CHANGES) n.postedAt + 12 * HOUR else null,
            if (e.type == EventType.UPI_REQUEST) n.postedAt + 24 * HOUR else null,
        )
    }

    /** A "useful" (not yet important) work item worth bringing forward in Work mode. */
    private fun isWorkForward(n: RiyoNotification): Boolean =
        n.level == PriorityLevel.NORMAL &&
            (Reason.WORK_REQUEST in n.reasonCodes || n.event?.type == EventType.WORK_REQUEST || n.event?.type == EventType.MEETING_CHANGE)

    /** Whether this item, arriving now under [ctx], is held back (quiet or later) by the mode. */
    fun heldAtArrival(n: RiyoNotification, ctx: ModeContext, now: Long): Boolean =
        ctx.mode != AttentionMode.NORMAL && decide(n, ctx, now).treatment.let { it == ModeTreatment.QUIET || it == ModeTreatment.DEFER }
}
