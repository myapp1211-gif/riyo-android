package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import java.time.Instant
import java.time.ZoneId

/*
 * Phase 3 foundations: pure models and policies, no Android, no storage, no side effects.
 * Phase 3 plugs delivery (alarms, Riyo's own notifications) into these; nothing here posts,
 * schedules or executes anything.
 */

// ============================================================== Actions

/**
 * What Riyo may *offer* on an attention item. [availableNow] = implemented today; the rest are
 * the Phase 3 foundation. Anything beyond opening the original needs the user's tap to confirm.
 */
enum class SafeAction(val label: String, val requiresConfirmation: Boolean, val availableNow: Boolean) {
    OPEN_ORIGINAL("Open original", requiresConfirmation = false, availableNow = true),
    MARK_HANDLED("Handled", requiresConfirmation = false, availableNow = true),
    NOT_IMPORTANT("Not important", requiresConfirmation = false, availableNow = true),
    SET_REMINDER("Remind me", requiresConfirmation = true, availableNow = false),
    ADD_TO_CALENDAR("Add to calendar", requiresConfirmation = true, availableNow = false),
}

/** Actions Riyo must never perform on the user's behalf, whatever a notification says. */
enum class ForbiddenAction { PAY, APPROVE_UPI, DECLINE_UPI, TRANSFER_MONEY, AUTO_REPLY, SEND_MESSAGE, DELETE_IN_OTHER_APP }

object SafeActions {
    private val CALENDAR_EVENTS = setOf(EventType.MEETING_CHANGE, EventType.APPOINTMENT, EventType.TRAVEL_CHANGE)

    /** What the detail screen (and later a Riyo notification) may offer for [n], most useful first. */
    fun actionsFor(n: RiyoNotification, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<SafeAction> = buildList {
        if (!n.isDemo) add(SafeAction.OPEN_ORIGINAL)
        if (AttentionLifecycle.effectiveState(n, now) == AttentionState.OPEN) {
            add(SafeAction.MARK_HANDLED)
            if (n.needsAttention) add(SafeAction.NOT_IMPORTANT)
        }
        if (Reminders.suggestTime(n, now, zone) != null) add(SafeAction.SET_REMINDER)
        if (n.event?.type in CALENDAR_EVENTS && n.event?.dueAt?.let { it > now } == true) add(SafeAction.ADD_TO_CALENDAR)
    }

    /** A money request is a decision for the user in their own UPI app; Riyo only points there. */
    fun forbiddenFor(n: RiyoNotification): Set<ForbiddenAction> = when {
        n.event?.type == EventType.UPI_REQUEST -> setOf(ForbiddenAction.APPROVE_UPI, ForbiddenAction.DECLINE_UPI, ForbiddenAction.PAY)
        n.event?.type?.isFinancial == true -> setOf(ForbiddenAction.PAY, ForbiddenAction.TRANSFER_MONEY)
        n.conversation != null -> setOf(ForbiddenAction.AUTO_REPLY, ForbiddenAction.SEND_MESSAGE)
        else -> emptySet()
    } + ForbiddenAction.DELETE_IN_OTHER_APP
}

// ============================================================== Reminders

/**
 * "Remind me at 4 PM" for one attention item (or the event thread it belongs to). A request, not a
 * lifecycle state: the item stays OPEN until the user handles it. Persisting and firing requests
 * is Phase 3 (it needs exact alarms and Riyo's own notification channel).
 */
data class ReminderRequest(
    val notificationId: Long,
    /** The event thread, so a newer update to the same ride / parcel / trip keeps the reminder. */
    val threadKey: String?,
    val remindAt: Long,
    val createdAt: Long,
)

object Reminders {
    const val LEAD_MS = 60 * 60_000L
    private const val MIN_AHEAD_MS = 5 * 60_000L

    /**
     * A sensible default time, only when the item has a real deadline: an hour before a timed
     * deadline ("due at 5 PM" → 4 PM), or 9 AM on the day for a date-only one. Null when there is
     * nothing to be reminded about, or it is too late to help.
     */
    fun suggestTime(n: RiyoNotification, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        val due = n.event?.dueAt ?: return null
        if (due <= now) return null
        val at = Instant.ofEpochMilli(due).atZone(zone)
        val suggestion = if (at.hour == 23 && at.minute == 59) {
            at.toLocalDate().atTime(9, 0).atZone(zone).toInstant().toEpochMilli()      // date-only deadline
        } else {
            due - LEAD_MS
        }
        return suggestion.takeIf { it >= now + MIN_AHEAD_MS }
    }

    /** The quick choices on a card: "In 1 hour", "This evening" (6 PM, or in 3 hours if that's past), "Tomorrow morning" (9 AM). */
    fun quickTimes(now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Pair<String, Long>> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val evening = today.atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
        return listOf(
            "In 1 hour" to now + LEAD_MS,
            "This evening" to if (evening > now + 30 * 60_000L) evening else now + 3 * LEAD_MS,
            "Tomorrow morning" to today.plusDays(1).atTime(9, 0).atZone(zone).toInstant().toEpochMilli(),
        )
    }

    /** A valid request, or null when the time is in the past or the item is already resolved. */
    fun request(n: RiyoNotification, at: Long, now: Long, threads: Map<Long, EventThread> = emptyMap()): ReminderRequest? {
        if (at < now + MIN_AHEAD_MS) return null
        val state = AttentionLifecycle.effectiveState(n, now)
        if (state == AttentionState.HANDLED || state == AttentionState.DISMISSED) return null
        return ReminderRequest(n.id, threads[n.id]?.key, at, now)
    }
}

// ============================================================== Interruptions

/** Whether Riyo itself may notify, and the plain reason (for diagnostics and tests). */
data class InterruptionDecision(val allowed: Boolean, val why: String) {
    companion object {
        fun no(why: String) = InterruptionDecision(false, why)
        fun yes(why: String) = InterruptionDecision(true, why)
    }
}

/**
 * Riyo must not become another notification layer. It may interrupt only when something has just
 * *become* worth attention now, and never twice for the same thing:
 *
 * - Always (every mode, past the hourly cap): a safety-critical item (fraud, failed payment, security).
 * - Otherwise, only these transitions: a ride's driver arriving; boarding or a gate change; a
 *   meeting that changed and starts within 2 hours; a reminder the user asked for.
 * - Never: promotions, small talk, anything low-value, read, handled, dismissed, expired, or an
 *   older update that its event has moved past; nothing in Sleep or Focus except safety.
 * - At most one interruption per event stage, and [MAX_PER_HOUR] per hour.
 *
 * Policy only. Phase 3 decides *how* to show it (channel, sound); this decides *whether*.
 */
object InterruptionPolicy {
    const val MAX_PER_HOUR = 3
    private const val HOUR = 3_600_000L
    private val INTERRUPTING_STAGES = setOf(EventStage.RIDE_ARRIVING, EventStage.BOARDING, EventStage.GATE_CHANGED)

    /** One key per event stage (or per notification without an event), so the same moment never interrupts twice. */
    fun keyFor(n: RiyoNotification, threads: Map<Long, EventThread>): String =
        threads[n.id]?.let { "${it.key}#${EventThreads.stageOf(n)}" } ?: "n:${n.id}"

    fun decide(
        n: RiyoNotification,
        now: Long,
        mode: AttentionMode = AttentionMode.NORMAL,
        threads: Map<Long, EventThread> = emptyMap(),
        /** When Riyo interrupted recently (epoch ms). */
        recent: List<Long> = emptyList(),
        /** [keyFor] values Riyo already interrupted for. */
        alreadyInterrupted: Set<String> = emptySet(),
        /** The user asked for a reminder that is due now. */
        reminderDue: Boolean = false,
    ): InterruptionDecision {
        val state = AttentionLifecycle.effectiveState(n, now)
        if (state != AttentionState.OPEN) return InterruptionDecision.no("Not open ($state)")
        if (n.isRead) return InterruptionDecision.no("Already seen")
        if (EventThreads.isSuperseded(n, threads)) return InterruptionDecision.no("An older update; the event has moved on")
        if (EventThreads.isSettled(n, threads)) return InterruptionDecision.no("The event has finished")
        if (keyFor(n, threads) in alreadyInterrupted) return InterruptionDecision.no("Already interrupted for this")

        if (AttentionPlanner.isSafetyCritical(n)) return InterruptionDecision.yes("May affect your money or account")

        if (reminderDue) {
            return if (mode == AttentionMode.SLEEP) InterruptionDecision.no("Sleep: your reminder waits in Attention")
            else InterruptionDecision.yes("You asked to be reminded")
        }
        val codes = n.reasonCodes
        if (!n.needsAttention || com.riyo.app.domain.model.Reason.SMALL_TALK in codes || com.riyo.app.domain.model.Reason.PROMOTIONAL in codes) {
            return InterruptionDecision.no("Not worth an interruption")
        }
        if (mode == AttentionMode.SLEEP || mode == AttentionMode.FOCUS) return InterruptionDecision.no("${mode.label}: only safety interrupts")
        if (recent.count { now - it < HOUR } >= MAX_PER_HOUR) return InterruptionDecision.no("Hourly limit reached")

        val stage = EventThreads.stageOf(n)
        if (stage in INTERRUPTING_STAGES) return InterruptionDecision.yes("${stage!!.label} now")
        val due = n.event?.dueAt
        if (n.event?.type == EventType.MEETING_CHANGE && due != null && due > now && due - now <= 2 * HOUR) {
            return InterruptionDecision.yes("Meeting changed and starts soon")
        }
        return InterruptionDecision.no("Important, but it can wait in Attention")
    }
}
