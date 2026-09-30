package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.RiyoNotification

/** What the user can do to an item's attention state. */
enum class AttentionAction { HANDLE, DISMISS, REOPEN }

/**
 * The attention lifecycle, as pure functions.
 *
 * ```
 *            HANDLE                 REOPEN
 *   OPEN ───────────► HANDLED ─────────────► OPEN
 *   OPEN ───────────► DISMISSED ───────────► OPEN
 *            DISMISS                REOPEN
 *   OPEN ─ time window passes ─► EXPIRED   (derived, not stored)
 * ```
 *
 * Only OPEN can be handled or dismissed, and only HANDLED/DISMISSED can be reopened, so a
 * stored state is always the result of exactly one user decision. EXPIRED is computed from
 * the clock: a user decision (HANDLED/DISMISSED) always wins over expiry.
 */
object AttentionLifecycle {
    const val MINUTE = 60_000L
    const val HOUR = 60 * MINUTE
    const val DAY = 24 * HOUR

    /** Items without a deadline stop asking for attention after this long. */
    const val NO_DEADLINE_WINDOW = 2 * DAY
    /** A deadline stays relevant this long after it passes ("overdue" is still worth knowing). */
    const val DEADLINE_GRACE = DAY

    /** The next stored state, or null when the action doesn't apply (the caller changes nothing). */
    fun transition(current: AttentionState, action: AttentionAction): AttentionState? = when (action) {
        AttentionAction.HANDLE -> if (current == AttentionState.OPEN) AttentionState.HANDLED else null
        AttentionAction.DISMISS -> if (current == AttentionState.OPEN) AttentionState.DISMISSED else null
        AttentionAction.REOPEN ->
            if (current == AttentionState.HANDLED || current == AttentionState.DISMISSED) AttentionState.OPEN else null
    }

    /**
     * When this item stops being relevant, or null if it never expires on its own.
     * - Pinned ("keep in Attention"): never, the user asked for it.
     * - With a deadline: the later of (posted + 48 h) and (deadline + 1 day), so a fresh "overdue"
     *   notice is still shown.
     * - Otherwise: posted + 48 h.
     */
    fun expiresAt(n: RiyoNotification): Long? {
        if (n.isPinned) return null
        val byAge = n.postedAt + NO_DEADLINE_WINDOW
        val due = n.event?.dueAt ?: return byAge
        return maxOf(byAge, due + DEADLINE_GRACE)
    }

    fun isExpired(n: RiyoNotification, now: Long): Boolean = expiresAt(n)?.let { now > it } ?: false

    /** The state the user sees: a stored decision if there is one, else OPEN or EXPIRED by time. */
    fun effectiveState(n: RiyoNotification, now: Long): AttentionState = when {
        n.state != AttentionState.OPEN -> n.state
        isExpired(n, now) -> AttentionState.EXPIRED
        else -> AttentionState.OPEN
    }
}
