package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.ShadeReaction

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
 *   OPEN ─ its notification left the shade ─► HANDLED   (inferred: derived, not stored; see SourceRemoval)
 * ```
 *
 * Only OPEN can be handled or dismissed, and only HANDLED/DISMISSED can be reopened, so a
 * stored state is always the result of exactly one user decision. EXPIRED is computed from
 * the clock: a user decision (HANDLED/DISMISSED) always wins over expiry. An inferred HANDLED
 * is computed from what Android reported ([basis] says which is which); it never teaches Riyo.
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

    /**
     * The state the user sees: a stored decision if there is one; else HANDLED (inferred) when the
     * original notification left the shade before the item expired (see [clearedAtSource]); else
     * OPEN or EXPIRED by time.
     */
    fun effectiveState(n: RiyoNotification, now: Long): AttentionState = when {
        n.state != AttentionState.OPEN -> n.state
        handledAtSource(n) -> AttentionState.HANDLED
        isExpired(n, now) -> AttentionState.EXPIRED
        else -> AttentionState.OPEN
    }

    /** What a state rests on. Never shown as "read": Android doesn't know that. */
    enum class Basis {
        /** You decided it in Riyo (✓, Not important, a reopen). Stored. */
        CONFIRMED,
        /** Inferred from what Android reported about the original notification. Derived. */
        INFERRED,
        /** The clock (EXPIRED). Derived. */
        TIME,
        /** Still open: nothing has happened to it. */
        NONE,
    }

    fun basis(n: RiyoNotification, now: Long): Basis = when {
        n.state != AttentionState.OPEN -> Basis.CONFIRMED
        handledAtSource(n) -> Basis.INFERRED
        isExpired(n, now) -> Basis.TIME
        else -> Basis.NONE
    }

    /** Handled at the source, and that happened before the item's own window ran out. */
    private fun handledAtSource(n: RiyoNotification): Boolean =
        clearedAtSource(n) && (expiresAt(n)?.let { n.reactedAt!! <= it } ?: true)

    /**
     * Its original notification has left the shade and nothing about it outlives the notification
     * (see [SourceRemoval.outlivesSource]). A conversation you've seen is done; a bill, a changed
     * meeting or a security alert is not done just because its notification went away.
     */
    fun clearedAtSource(n: RiyoNotification): Boolean =
        n.reaction != ShadeReaction.NONE && n.reaction != ShadeReaction.CLEARED_BY_RIYO && n.reaction != ShadeReaction.RELAYED_BY_RIYO &&
            n.reactedAt != null && !SourceRemoval.outlivesSource(n)
}

/**
 * The source notification's lifecycle, kept separate from the thing it is about.
 *
 * Android tells a listener *why* a notification left the shade. That is OBSERVED evidence that the
 * notification was dealt with; it is never evidence that a message was read, so Riyo never says
 * "read". Ordinary items leave Attention quietly (HANDLED, inferred); items whose real-world event is still
 * ahead stay where they are.
 */
object SourceRemoval {
    // NotificationListenerService.REASON_* (by value, so this stays Android-free).
    private const val CLICK = 1
    private const val CANCEL = 2
    private const val CANCEL_ALL = 3
    private const val APP_CANCEL = 8
    private const val APP_CANCEL_ALL = 9
    private const val LISTENER_CANCEL = 10
    private const val LISTENER_CANCEL_ALL = 11
    private const val GROUP_SUMMARY_CANCELED = 12

    /**
     * What a removal reason says, or null when it says nothing about the user: snoozed (Riyo's own
     * holds come back), timed out, app uninstalled or blocked, profile off, an error.
     */
    fun observe(reason: Int): ShadeReaction? = when (reason) {
        CLICK -> ShadeReaction.OPENED
        CANCEL -> ShadeReaction.DISMISSED
        CANCEL_ALL, GROUP_SUMMARY_CANCELED -> ShadeReaction.CLEARED_IN_BULK
        // Chat apps clear a conversation's notification once you've opened it in the app; another
        // listener (a watch, say) clears it when you dealt with it there.
        APP_CANCEL, APP_CANCEL_ALL, LISTENER_CANCEL, LISTENER_CANCEL_ALL -> ShadeReaction.CLEARED_BY_APP
        else -> null
    }

    /** Only a tap or a swipe on this one notification is the user's own judgement of it. */
    fun teaches(r: ShadeReaction): Boolean = r == ShadeReaction.OPENED || r == ShadeReaction.DISMISSED

    /** Real-world things that are still ahead after their notification is gone. */
    private val OUTLIVES = setOf(
        EventType.UPI_REQUEST, EventType.BILL_DUE, EventType.CARD_DUE, EventType.EMI_DUE, EventType.AUTOPAY,
        EventType.PAYMENT_FAILED, EventType.SUSPICIOUS, EventType.TRAVEL_CHANGE, EventType.MEETING_CHANGE,
        EventType.APPOINTMENT, EventType.WORK_REQUEST,
    )

    /**
     * Stays in Attention after its notification leaves the shade:
     * - kept in Attention by you (pinned): your decision wins;
     * - a one-time code: follows its own 10-minute expiry, unchanged;
     * - safety-critical (suspicious, failed payment, security alert): never removed on inference;
     * - an actionable event or anything with a date still attached (bill, request, changed plan…).
     */
    fun outlivesSource(n: RiyoNotification): Boolean =
        n.isPinned || AttentionLifecycle.isOtp(n) || n.event?.type in OUTLIVES || n.event?.dueAt != null ||
            AttentionPlanner.isSafetyCritical(n)

    /** History's note for an inferred HANDLED item: what Android reported, never "read". */
    fun note(n: RiyoNotification): String = when (n.reaction) {
        ShadeReaction.OPENED -> "Opened from your notifications"
        ShadeReaction.DISMISSED -> "Swiped away"
        ShadeReaction.CLEARED_BY_APP -> "Cleared in ${n.appName}"
        ShadeReaction.CLEARED_IN_BULK -> "Cleared with your other notifications"
        ShadeReaction.CLEARED_BY_RIYO -> "Tidied from your notifications by Riyo"
        ShadeReaction.SEEN_IN_APP -> "You opened ${n.appName} after it arrived"
        ShadeReaction.RELAYED_BY_RIYO -> "Moved from your notifications into Riyo"
        ShadeReaction.NONE -> "Cleared"
    }
}
