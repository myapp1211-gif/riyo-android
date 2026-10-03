package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/*
 * DATED OBLIGATIONS — Contract v4 Decision 4, rule (e), decided as OD-1 (approved 2026-10-04).
 *
 * An unresolved dated obligation (a bill, a card payment, an EMI, an auto-debit) is planned by the user's LOCAL CALENDAR
 * DAY of its due date, never by elapsed hours:
 *   - T-3, T-2, T-1: eligible for attention, once per calendar day ([Window.FINAL_DAYS]).
 *   - T-0: eligible for NOW attention until it is resolved ([Window.DUE_DAY]).
 *   - After T-0: the existing overdue handling ([Window.OVERDUE]): still NOW while the lifecycle keeps it OPEN
 *     (due date + 1 day, then EXPIRED); there is no daily "final days" loop after the due date.
 *   - Earlier: not in the deadline window ([Window.BEFORE]).
 *
 * The daily attention opportunity is a pure function of (obligation, local date), so recomposition, restarts,
 * reconnects, repeated updates and repeated reconciliation can never create a second one for the same day. Nothing is
 * written per day.
 *
 * One obligation = one [key] (type, app, counterparty), whatever its amount or due date. Its LATEST notification is its
 * current state: an amount change, a deadline change, or an amount or deadline appearing for the first time updates the
 * obligation and never creates another one; a deadline change recalculates the window from the new date. Completing it
 * (✓ Handled / paid / Not important) closes it: no further deadline resurfacing for that due date. Snooze is the user's
 * timing, applied by the callers; it is not a state and teaches nothing. Deadline resurfacing teaches nothing either.
 */
object Obligations {
    /** Dated payment obligations. Appointments and events keep their own rules. */
    val KINDS = setOf(EventType.BILL_DUE, EventType.CARD_DUE, EventType.EMI_DUE, EventType.AUTOPAY)

    /** How many calendar days before the due date the final window opens (T-3). */
    const val FINAL_DAYS = 3L

    enum class Window { BEFORE, FINAL_DAYS, DUE_DAY, OVERDUE }

    /** The obligation this notification belongs to, or null if it is not a dated payment obligation. */
    fun key(n: RiyoNotification): String? {
        val e = n.event ?: return null
        if (e.type !in KINDS) return null
        return "${e.type}:${n.packageName}:${e.counterparty?.trim()?.lowercase().orEmpty()}"
    }

    fun dueDay(dueAt: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(dueAt).atZone(zone).toLocalDate()

    /** Calendar days from the user's local today to the due date (0 = due today, negative = overdue). */
    fun daysLeft(dueAt: Long, now: Long, zone: ZoneId): Long =
        ChronoUnit.DAYS.between(Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), dueDay(dueAt, zone))

    fun window(dueAt: Long, now: Long, zone: ZoneId): Window {
        val d = daysLeft(dueAt, now, zone)
        return when {
            d > FINAL_DAYS -> Window.BEFORE
            d >= 1 -> Window.FINAL_DAYS
            d == 0L -> Window.DUE_DAY
            else -> Window.OVERDUE
        }
    }

    /** The one attention opportunity for today: the local date when the obligation is eligible today, else null. */
    fun opportunityDay(dueAt: Long, now: Long, zone: ZoneId): LocalDate? = when (window(dueAt, now, zone)) {
        Window.FINAL_DAYS, Window.DUE_DAY -> Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        else -> null
    }

    /** Every obligation's notifications, and its current one (the latest posted). */
    class Index(items: List<RiyoNotification>, private val zone: ZoneId) {
        private val byKey: Map<String, List<RiyoNotification>> = items.mapNotNull { n -> key(n)?.let { it to n } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, l) -> l.sortedWith(compareBy<RiyoNotification> { it.postedAt }.thenBy { it.id }) }

        fun latest(key: String): RiyoNotification? = byKey[key]?.lastOrNull()

        /** An older notification of an obligation that has a newer one: the newer one speaks for it. */
        fun isSuperseded(n: RiyoNotification): Boolean = key(n)?.let { latest(it)?.id != n.id } == true

        /**
         * The obligation is resolved for its current due date: its current notification was completed (✓ Handled or
         * Not important), or any notification of it with the same due day was. A later update for the same due day does
         * not reopen it; a new due date (the next cycle, or a moved deadline) is a new occurrence.
         */
        fun isClosed(key: String): Boolean {
            val all = byKey[key] ?: return false
            val current = all.last()
            if (current.state != AttentionState.OPEN) return true
            val day = current.event?.dueAt?.let { dueDay(it, zone) } ?: return false
            return all.any { it.state != AttentionState.OPEN && it.event?.dueAt?.let { d -> dueDay(d, zone) } == day }
        }

        /** Obligation rows that must not be planned: superseded by a newer update, or resolved. */
        fun hides(n: RiyoNotification): Boolean {
            val k = key(n) ?: return false
            return isSuperseded(n) || isClosed(k)
        }
    }
}
