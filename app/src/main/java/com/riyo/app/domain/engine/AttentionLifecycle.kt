package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.InstanceEnd
import com.riyo.app.domain.model.Reason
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
 *   OPEN ─ superseded by a meaningful update, or its event settled ─► EXPIRED   (stored on the row as instanceEnd)
 * ```
 *
 * Only OPEN can be handled or dismissed, and only HANDLED/DISMISSED can be reopened, so a
 * stored state is always the result of exactly one user decision. EXPIRED is computed from
 * the clock: a user decision (HANDLED/DISMISSED) always wins over expiry. Contract v4 Decision 2: nothing
 * passive (a tap or swipe in the shade, an app visit) ever makes anything HANDLED; see [SourceDisposition].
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
     * - A dated payment obligation ([Obligations.KINDS]; OD-1, owner OWNER-OD1-EXPIRY, OWNER-OD1-FIX-O1,
     *   OWNER-OD1-FIX-BILLS): each alert by its own arrival. Posted at or before the deadline: deadline + 1 day, so an
     *   alert on the due date never extends the overdue period. Posted after the deadline (a late "overdue" notice):
     *   posted + 48 h.
     * - Any other deadline: the later of (posted + 48 h) and (deadline + 1 day), so a fresh "overdue"
     *   notice is still shown.
     * - Otherwise: posted + 48 h.
     */
    fun expiresAt(n: RiyoNotification): Long? {
        if (isOtp(n)) return n.postedAt + OTP_WINDOW
        if (n.isPinned) return null
        val byAge = n.postedAt + NO_DEADLINE_WINDOW
        val due = n.event?.dueAt ?: return byAge
        if (n.event.type !in Obligations.KINDS) return maxOf(byAge, due + DEADLINE_GRACE)
        return if (n.postedAt <= due) due + DEADLINE_GRACE else byAge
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
     * Contract v4 Decision 2: the state is the STORED state only (OPEN / HANDLED / DISMISSED). Nothing passive makes
     * anything HANDLED. Time ends an open item (EXPIRED), and so does its instance ending by itself (superseded by a
     * meaningful update, or its event settled), shown as EXPIRED with [endReason] saying which.
     */
    fun effectiveState(n: RiyoNotification, now: Long): AttentionState = when {
        n.state != AttentionState.OPEN -> n.state
        n.instanceEnd != null -> AttentionState.EXPIRED
        isExpired(n, now) -> AttentionState.EXPIRED
        else -> AttentionState.OPEN
    }

    /** How this item's attention instance ended, or null while it is open (Decision 4: only these five). */
    fun endReason(n: RiyoNotification, now: Long): InstanceEnd? = when {
        n.state == AttentionState.HANDLED -> InstanceEnd.HANDLED
        n.state == AttentionState.DISMISSED -> InstanceEnd.NOT_IMPORTANT
        n.instanceEnd != null -> n.instanceEnd
        isExpired(n, now) -> InstanceEnd.EXPIRED
        else -> null
    }

    /** What a state rests on. Never shown as "read": Android doesn't know that. */
    enum class Basis {
        /** You decided it in Riyo (✓, Not important, a reopen). Stored. */
        CONFIRMED,
        /** Ended by itself: the clock, a newer meaningful update, or its event finishing. */
        TIME,
        /** Still open (whatever happened to the original notification). */
        NONE,
    }

    fun basis(n: RiyoNotification, now: Long): Basis = when {
        n.state != AttentionState.OPEN -> Basis.CONFIRMED
        n.instanceEnd != null || isExpired(n, now) -> Basis.TIME
        else -> Basis.NONE
    }

    /** The user's own passive action on the original (or Riyo's relay of it), stored apart from the state. */
    fun disposition(n: RiyoNotification): SourceDisposition = SourceDisposition.of(n.reaction)

    /**
     * Decision 2, as amended by the owner (OWNER-P0-ANSWERS-1012): tapped, swiped (on the original or Riyo's relay) or
     * cleared by its app leaves the Home flow but stays OPEN and findable in the Centre, unless it carries an unresolved
     * obligation: an open ask, a dated or due event, a safety-floor item, or an event still in motion. A one-time code
     * leaves once its notification was removed by you or its app, or you opened the app (unless you pinned it). An app
     * visit after it arrived leaves too (fix 3). Bulk clears change nothing.
     */
    fun leavesHomeFlow(n: RiyoNotification): Boolean =
        codeRemoved(n) || disposition(n).leavesHome && !hasObligation(n)

    /** Removals by you or the source app, or your visit to the app (never Riyo's own relay or tidy). */
    private val CODE_REMOVALS = setOf(ShadeReaction.OPENED, ShadeReaction.DISMISSED, ShadeReaction.CLEARED_BY_APP,
        ShadeReaction.CLEARED_IN_BULK, ShadeReaction.RELAY_DISMISSED, ShadeReaction.SEEN_IN_APP)

    /** OWNER-P0-ANSWERS-1012 (b): a one-time code whose notification you or its app removed. Your pin still wins. */
    private fun codeRemoved(n: RiyoNotification): Boolean = isOtp(n) && !n.isPinned && n.reaction in CODE_REMOVALS

    fun hasObligation(n: RiyoNotification): Boolean =
        SourceRemoval.outlivesSource(n) || Reason.SAFETY_FLOOR in n.reasonCodes ||
            (n.conversation?.kind == com.riyo.app.domain.model.ConversationKind.DIRECT && AskDetector.isAsk(n.text)) ||
            EventThreads.stageOf(n)?.let { !it.terminal } == true
}

/** Contract v4 Decision 2: a passive action as a fact. Never reads as handled, seen or read. */
enum class SourceDisposition(val label: String?, val leavesHome: Boolean) {
    NONE(null, false),
    SOURCE_OPENED("Opened in App", true),
    SOURCE_SWIPED("Cleared in notification shade", true),
    SOURCE_CLEARED_BULK("Cleared with your other notifications", false),
    // OWNER-P0-ANSWERS-1012 (a), amending Decision 2: the app clearing it (you dealt with it there) leaves Home like a tap.
    SOURCE_CLEARED_BY_APP("Removed by App", true),
    // OWNER-P0-ANSWERS-1012 / fix 3 (amends Decision 2's APP_VISITED row): you opened the app after it arrived (>= 3 s):
    // it leaves Home like a tap (the obligation guard still wins). A fact only: never handled, seen or read; no learning.
    APP_VISITED("Opened the app", true),
    RELAY_DISMISSED("Cleared in notification shade", true);

    companion object {
        fun of(r: ShadeReaction): SourceDisposition = when (r) {
            ShadeReaction.OPENED -> SOURCE_OPENED
            ShadeReaction.DISMISSED -> SOURCE_SWIPED
            ShadeReaction.CLEARED_IN_BULK -> SOURCE_CLEARED_BULK
            ShadeReaction.CLEARED_BY_APP -> SOURCE_CLEARED_BY_APP
            ShadeReaction.SEEN_IN_APP -> APP_VISITED
            ShadeReaction.RELAY_DISMISSED -> RELAY_DISMISSED
            // Riyo's own relay or tidy is not the user's action.
            ShadeReaction.NONE, ShadeReaction.CLEARED_BY_RIYO, ShadeReaction.RELAYED_BY_RIYO -> NONE
        }
    }
}

/**
 * The source notification's lifecycle, kept separate from the thing it is about.
 *
 * Android tells a listener *why* a notification left the shade. That is OBSERVED evidence that the
 * notification left; it is never evidence that something was read, seen or handled (Contract v4 Decision 2).
 * It is stored as a disposition beside the attention state and never changes it.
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

    /**
     * OWNER-P0-ANSWERS-2-1012 (1). An item removed because its group's summary went (REASON_GROUP_SUMMARY_CANCELED) takes
     * the reason of that summary's removal, which Android delivers in the same moment, just before ([summaryReason]; the
     * OnePlus 13R on Android 16 sends a user swipe of a group, or of one auto-grouped notification, this way): a swipe is
     * a swipe, the app's clear is "Removed by App", a tap on the group is opened. With no summary removal to go by, it
     * stays a bulk clear. Learning is the caller's: only the item's own tap teaches.
     */
    fun observeGroupChild(summaryReason: Int?): ShadeReaction =
        summaryReason?.takeIf { it != GROUP_SUMMARY_CANCELED }?.let { observe(it) } ?: ShadeReaction.CLEARED_IN_BULK

    /** Contract v4 Decision 2: only a tap on the original (or Riyo's relay) teaches: +0.5 relevance, opened +1. A swipe teaches nothing. */
    fun teaches(r: ShadeReaction): Boolean = r == ShadeReaction.OPENED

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

    /** The factual note for what happened to the original. Never "handled", "seen" or "read" (Decision 2). */
    fun note(n: RiyoNotification): String = when (n.reaction) {
        ShadeReaction.OPENED -> "Opened in App"
        ShadeReaction.DISMISSED, ShadeReaction.RELAY_DISMISSED -> "Cleared in notification shade"
        ShadeReaction.CLEARED_BY_APP -> "Removed by App"
        ShadeReaction.CLEARED_IN_BULK -> "Cleared with your other notifications"
        ShadeReaction.CLEARED_BY_RIYO -> "Tidied from your notifications by Riyo"
        ShadeReaction.SEEN_IN_APP -> "You opened ${n.appName} after it arrived"
        ShadeReaction.RELAYED_BY_RIYO -> "Delivered by Riyo's relay"
        ShadeReaction.NONE -> ""
    }
}
