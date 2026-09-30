package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.EventType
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
    /** One-time codes are useless after a few minutes; most say "valid for 5–10 mins". */
    const val OTP_WINDOW = 10 * MINUTE

    fun isOtp(n: RiyoNotification): Boolean = n.event?.type == EventType.OTP

    /** The next stored state, or null when the action doesn't apply (the caller changes nothing). */
    fun transition(current: AttentionState, action: AttentionAction): AttentionState? = when (action) {
        AttentionAction.HANDLE -> if (current == AttentionState.OPEN) AttentionState.HANDLED else null
        AttentionAction.DISMISS -> if (current == AttentionState.OPEN) AttentionState.DISMISSED else null
        AttentionAction.REOPEN ->
            if (current == AttentionState.HANDLED || current == AttentionState.DISMISSED) AttentionState.OPEN else null
    }

    /**
     * When this item stops being relevant, or null if it never expires on its own.
     * - One-time code: posted + 10 min, **even if pinned or prioritized**. An old code must never
     *   linger in Attention.
     * - Pinned ("keep in Attention"): never, the user asked for it.
     * - With a deadline: the later of (posted + 48 h) and (deadline + 1 day), so a fresh "overdue"
     *   notice is still shown.
     * - Otherwise: posted + 48 h.
     */
    fun expiresAt(n: RiyoNotification): Long? {
        if (isOtp(n)) return n.postedAt + OTP_WINDOW
        if (n.isPinned) return null
        val byAge = n.postedAt + NO_DEADLINE_WINDOW
        val due = n.event?.dueAt ?: return byAge
        return maxOf(byAge, due + DEADLINE_GRACE)
    }

    fun isExpired(n: RiyoNotification, now: Long): Boolean = expiresAt(n)?.let { now > it } ?: false

    /**
     * Text to show for this item. An expired one-time code is shown with its digits masked:
     * it is still in History ("a code arrived from HDFC at 10:02") but the code itself is dead
     * and needn't be on screen. The stored text is not modified.
     */
    fun displayText(n: RiyoNotification, now: Long): String =
        if (isOtp(n) && isExpired(n, now)) n.text.replace(CODE, "••••") else n.text

    private val CODE = Regex("""(?<![\d,.])\d{4,8}(?![\d,.])""")

    /** The state the user sees: a stored decision if there is one, else OPEN or EXPIRED by time. */
    fun effectiveState(n: RiyoNotification, now: Long): AttentionState = when {
        n.state != AttentionState.OPEN -> n.state
        isExpired(n, now) -> AttentionState.EXPIRED
        else -> AttentionState.OPEN
    }
}
