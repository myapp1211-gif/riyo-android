package com.riyo.app.domain.engine.dio.situations

import com.riyo.app.domain.engine.AttentionInputs
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.domain.engine.CommunicationThread
import com.riyo.app.domain.engine.CommunicationThreads
import com.riyo.app.domain.engine.ComingUp
import com.riyo.app.domain.engine.EventFreshness
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.EventStage
import com.riyo.app.domain.engine.EventStatus
import com.riyo.app.domain.engine.EventThread
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.engine.Obligations
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.engine.RelativeDay
import com.riyo.app.domain.engine.ThreadState
import com.riyo.app.domain.engine.Upcoming
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * DIO PROTOTYPE — SITUATIONS read-model (stream stca; OWNER-DIO-PROTOTYPE-1015; PROPOSED, never merged).
 *
 * A Situation is the existing internal reading of rev 2.6 §4 (SPEC:222-237): a Communication Thread, an Event Thread or
 * a dated Obligation/appointment, with its attention episode. It is NOT a stored object, class in the schema, or new
 * type: this file is a pure, read-only view over the engines Home and the rev 2.6 Dio already use (EventThreads.link,
 * EventFreshness, CommunicationThreads.derive, ComingUp via AttentionInputs, Obligations.Index, PrivacyPresentationPolicy).
 *
 * Unlike LiveEvents.of (Home: max 4, drops stale) this list is uncapped and keeps an unfinished event whose evidence is
 * old as "No recent update" (never as finished, never as "went quiet", W-75). LiveEvents.of is not changed.
 *
 * Shows only what collapsed Riyo surfaces already show: Riyo's own words for kind and stage, when, the app, the area,
 * and for a conversation its identity through PrivacyPresentationPolicy (masked, and the app instead when "Hide names"
 * is on). Never message text, amounts, codes, order numbers or links. No "needs you", no NOW, no scores.
 */

/** An area, by id and the user's label for it. */
data class DioPlace(val id: String, val label: String)

enum class DioSituationKind { EVENT, CONVERSATION, DATED }

/** Calm timing groups from real dates only. "Today" = last update or due date on the user's local today. */
enum class DioSituationGroup(val label: String) {
    TODAY("Today"),
    COMING_UP("Coming up"),
    ONGOING("Ongoing"),
    NO_RECENT_UPDATE("No recent update"),
}

/** One recorded step of a situation: one stored notification, in Riyo's words. */
data class DioSituationStep(
    val notificationId: Long,
    val at: Long,
    /** Riyo's label for this step ("Shipped", "Message", "Due date changed"); never the notification's own text. */
    val label: String,
    val appName: String,
    /** Who it is from, as collapsed rows show it (masked; null when it is just the app). */
    val identity: String?,
)

data class DioSituation(
    /** Stable key, also the detail route argument ("e:<event key>", "c:<thread id>", "d:<obligation/lead>"). */
    val key: String,
    val kind: DioSituationKind,
    /** Riyo's label ("Package delivery", "Card payment") or, for a conversation, who it is with (masked). */
    val title: String,
    /** Its stage in Riyo's words ("Out for delivery", "3 new messages", "Due tomorrow"). */
    val stage: String,
    /** When, in Riyo's words ("Last update 2:41 PM", "Last update yesterday", "Due Thu"). */
    val whenLine: String,
    val appName: String,
    val place: DioPlace?,
    val group: DioSituationGroup,
    /** Last evidence time (events, conversations) or due time (dated). */
    val at: Long,
    /** The notification the existing item detail opens. */
    val leadId: Long,
    /** A conversation's thread id (the existing ThreadScreen), else null. */
    val conversationId: String? = null,
    val eventKind: EventKind? = null,
    /** The usual path for this kind of event (labels), empty when it has none. */
    val path: List<String> = emptyList(),
    /** Where the stage is on [path], or null when off the path (a change, a delay). */
    val pathIndex: Int? = null,
    val updates: Int = 1,
    /** A change to plans (gate change, delay, schedule change, cancelled meeting): said in words, never colour alone. */
    val planChange: Boolean = false,
    /** A hedged line Riyo's reading supports ("Appears to be trying to reach you"), or null. */
    val note: String? = null,
    /** Every recorded step, oldest first. */
    val steps: List<DioSituationStep> = emptyList(),
    /** False once the event reached its last stage (shown from Threads/Archive, never in the open list). */
    val open: Boolean = true,
)

object DioSituations {
    private val TIME: DateTimeFormatter get() = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())

    /** The same paths LiveEvents uses on Home (LiveLayer.kt), kept here so Home's engine is not touched. */
    val PATHS: Map<EventKind, List<EventStage>> = mapOf(
        EventKind.RIDE to listOf(EventStage.RIDE_BOOKED, EventStage.RIDE_ASSIGNED, EventStage.RIDE_ARRIVING, EventStage.RIDE_STARTED, EventStage.RIDE_COMPLETED),
        EventKind.FOOD to listOf(EventStage.FOOD_CONFIRMED, EventStage.FOOD_PREPARING, EventStage.FOOD_ON_THE_WAY, EventStage.FOOD_ARRIVING, EventStage.FOOD_DELIVERED),
        EventKind.DELIVERY to listOf(EventStage.ORDER_PLACED, EventStage.SHIPPED, EventStage.IN_TRANSIT, EventStage.OUT_FOR_DELIVERY, EventStage.DELIVERED),
        EventKind.TRAVEL to listOf(EventStage.TRAVEL_BOOKED, EventStage.CHECK_IN_OPEN, EventStage.BOARDING, EventStage.DEPARTED, EventStage.ARRIVED),
        EventKind.STAY to listOf(EventStage.STAY_BOOKED, EventStage.STAY_CHECKED_IN, EventStage.STAY_CHECKED_OUT),
        EventKind.RETURN to listOf(EventStage.RETURN_REQUESTED, EventStage.RETURN_APPROVED, EventStage.RETURN_PICKUP, EventStage.REFUND_PROCESSING, EventStage.REFUND_DONE),
        EventKind.SERVICE to listOf(EventStage.SERVICE_REQUESTED, EventStage.SERVICE_ASSIGNED, EventStage.SERVICE_SCHEDULED, EventStage.SERVICE_IN_PROGRESS, EventStage.SERVICE_DONE),
        EventKind.APPLICATION to listOf(EventStage.APP_SUBMITTED, EventStage.APP_PROCESSING, EventStage.APP_APPROVED),
    )

    /** Changes to plans (the same set Home's live layer flags). */
    val PLAN_CHANGES: Set<EventStage> = setOf(
        EventStage.TRAVEL_CHANGED, EventStage.GATE_CHANGED, EventStage.DELAYED, EventStage.TRAVEL_CANCELLED,
        EventStage.MEETING_CHANGED, EventStage.MEETING_CANCELLED,
    )

    /** Every open situation, uncapped, grouped by real timing. Pure. */
    fun of(
        all: List<RiyoNotification>,
        now: Long,
        zone: ZoneId,
        inputs: AttentionInputs,
        place: (RiyoNotification) -> DioPlace?,
    ): List<DioSituation> {
        val threads = EventThreads.link(all)
        val events = threads.values.distinctBy { it.key }
            .filter { it.kind != EventKind.TRANSACTION }
            .filter { t -> t.items.none { it.state == AttentionState.DISMISSED } }     // "Not important" = not followed
            .filter { !it.isComplete && t0(it) <= now }
            .map { event(it, now, zone, place) }
        val eventMembers = events.flatMap { s -> s.steps.map { it.notificationId } }.toSet()

        val conversations = CommunicationThreads.derive(all, now, inputs.known)
            .filter { isOpenConversation(it, now) }
            .filter { t -> t.members.any { it.id !in eventMembers } }
            .map { conversation(it, now, zone, place) }

        val index = Obligations.Index(all, zone, inputs.billLinks)
        val dated = inputs.comingUp(all, now, zone, max = Int.MAX_VALUE)
            .filter { it.leadId !in eventMembers }
            .map { u -> dated(u, all, index, now, zone, place) }

        return (events + conversations + dated).sortedWith(order)
    }

    private fun t0(t: EventThread): Long = t.latest.postedAt

    private val order: Comparator<DioSituation> = compareBy<DioSituation> { it.group.ordinal }
        .thenBy { if (it.group == DioSituationGroup.COMING_UP) it.at else -it.at }

    /** An event thread as a situation (open or closed; Threads and Archive reuse it for the detail view). */
    fun event(t: EventThread, now: Long, zone: ZoneId, place: (RiyoNotification) -> DioPlace?): DioSituation {
        val path = PATHS[t.kind].orEmpty()
        val stale = !t.isComplete && EventFreshness.status(t, now) == EventStatus.STALE
        val group = when {
            stale -> DioSituationGroup.NO_RECENT_UPDATE
            sameDay(t.latest.postedAt, now, zone) -> DioSituationGroup.TODAY
            else -> DioSituationGroup.ONGOING
        }
        return DioSituation(
            key = eventKey(t), kind = DioSituationKind.EVENT, title = t.kind.label, stage = t.stage.label,
            whenLine = lastUpdate(t.latest.postedAt, now, zone), appName = t.latest.appName, place = place(t.latest), group = group,
            at = t.latest.postedAt, leadId = t.latest.id, eventKind = t.kind, path = path.map { it.label },
            pathIndex = path.indexOf(t.stage).takeIf { it >= 0 }, updates = t.updates, planChange = t.stage in PLAN_CHANGES,
            steps = t.items.mapIndexed { i, n -> step(n, t.stages[i].label) }, open = !t.isComplete,
        )
    }

    fun eventKey(t: EventThread): String = "e:" + t.key

    /** A conversation is an open situation while something in it is still open and was surfaced or reached out. */
    fun isOpenConversation(t: CommunicationThread, now: Long): Boolean {
        if (t.state == ThreadState.SETTLED || t.state == ThreadState.LAPSED) return false
        return openMembers(t, now).any { m -> m.needsAttention || Reason.REACH_OUT_ASK in m.reasonCodes || Reason.MENTIONED_YOU in m.reasonCodes } ||
            t.state == ThreadState.PERSISTENT || t.state == ThreadState.REACHED
    }

    private fun openMembers(t: CommunicationThread, now: Long) =
        t.members.filter { !CommunicationThreads.disposed(it) && AttentionLifecycle.effectiveState(it, now) == AttentionState.OPEN }

    fun conversation(t: CommunicationThread, now: Long, zone: ZoneId, place: (RiyoNotification) -> DioPlace?): DioSituation {
        val open = openMembers(t, now)
        val group = if (sameDay(t.latest.postedAt, now, zone)) DioSituationGroup.TODAY else DioSituationGroup.ONGOING
        val isGroup = t.latest.conversation?.isGroup == true
        val stage = when (open.size) {
            0 -> if (isGroup) "Group conversation" else "Conversation"
            1 -> "1 new message"
            else -> "${open.size} new messages"
        }
        // Hedged readings only (AD-13; WR W-51 candidate). Never "waiting on you": replies can't be observed (#49, AD-15).
        val note = when {
            open.any { Reason.REACH_OUT_ASK in it.reasonCodes } -> "Appears to be trying to reach you"
            open.any { Reason.MENTIONED_YOU in it.reasonCodes } -> "You were mentioned"
            else -> null
        }
        return DioSituation(
            key = "c:" + t.id, kind = DioSituationKind.CONVERSATION, title = PrivacyPresentationPolicy.identity(t.latest), stage = stage,
            whenLine = lastUpdate(t.latest.postedAt, now, zone), appName = t.latest.appName, place = place(t.latest), group = group,
            at = t.latest.postedAt, leadId = t.latest.id, conversationId = t.id, updates = t.count, note = note,
            steps = t.members.map { step(it, PrivacyPresentationPolicy.kind(it)) },
        )
    }

    fun dated(u: Upcoming, all: List<RiyoNotification>, index: Obligations.Index, now: Long, zone: ZoneId, place: (RiyoNotification) -> DioPlace?): DioSituation {
        val lead = all.firstOrNull { it.id == u.leadId }
        val members = lead?.let { obligationMembers(it, all, index) } ?: emptyList()
        val group = if (u.overdue || u.whenLine == "Today") DioSituationGroup.TODAY else DioSituationGroup.COMING_UP
        val isPayment = u.window != null || u.type in Obligations.KINDS
        val whenLine = when {
            u.overdue -> "Overdue"
            isPayment -> "Due " + if (u.whenLine == "Today" || u.whenLine == "Tomorrow") u.whenLine.lowercase() else u.whenLine
            else -> u.whenLine
        }
        return DioSituation(
            key = "d:" + u.leadId, kind = DioSituationKind.DATED, title = u.label, stage = whenLine, whenLine = whenLine,
            appName = u.appName, place = lead?.let(place), group = group, at = u.dueAt, leadId = u.leadId,
            updates = members.size.coerceAtLeast(1), steps = obligationSteps(members.ifEmpty { listOfNotNull(lead) }, zone),
        )
    }

    /** Every alert about the same bill (PD-4 cross-verified group), oldest first; the lead alone when it has no group. */
    fun obligationMembers(lead: RiyoNotification, all: List<RiyoNotification>, index: Obligations.Index): List<RiyoNotification> {
        val g = index.groupOf(lead) ?: return listOf(lead)
        return all.filter { index.groupOf(it) == g }.sortedWith(compareBy<RiyoNotification> { it.postedAt }.thenBy { it.id })
    }

    /** OD-1: an amount or due-date change updates the same obligation; the steps say which, never the amount. */
    fun obligationSteps(members: List<RiyoNotification>, zone: ZoneId): List<DioSituationStep> =
        members.mapIndexed { i, n ->
            val prev = members.getOrNull(i - 1)?.event
            val e = n.event
            val label = when {
                prev == null || e == null -> e?.type?.label ?: PrivacyPresentationPolicy.kind(n)
                e.dueAt != null && prev.dueAt == null -> "Due date added"
                e.dueAt != null && prev.dueAt != null && !sameDay(e.dueAt, prev.dueAt, zone) -> "Due date changed"
                e.amount != null && prev.amount == null -> "Amount added"
                e.amount != null && prev.amount != null && e.amount != prev.amount -> "Amount updated"
                else -> "Another reminder"
            }
            step(n, label)
        }

    fun step(n: RiyoNotification, label: String): DioSituationStep {
        val row = PrivacyPresentationPolicy.row(n)
        return DioSituationStep(n.id, n.postedAt, label, row.appName, row.identity)
    }

    /** Resolve any situation key (open or closed) for the detail view. Null when it is no longer in what Riyo keeps. */
    fun find(
        key: String, all: List<RiyoNotification>, now: Long, zone: ZoneId, inputs: AttentionInputs, place: (RiyoNotification) -> DioPlace?,
    ): DioSituation? = when {
        key.startsWith("e:") -> EventThreads.link(all).values.firstOrNull { eventKey(it) == key }?.let { event(it, now, zone, place) }
        key.startsWith("c:") -> CommunicationThreads.derive(all, now, inputs.known).firstOrNull { "c:" + it.id == key }?.let { conversation(it, now, zone, place) }
        key.startsWith("d:") -> {
            val id = key.removePrefix("d:").toLongOrNull()
            val up = inputs.comingUp(all, now, zone, max = Int.MAX_VALUE).firstOrNull { it.leadId == id }
            up?.let { dated(it, all, Obligations.Index(all, zone, inputs.billLinks), now, zone, place) }
        }
        else -> null
    }

    fun sameDay(a: Long, b: Long, zone: ZoneId): Boolean = RelativeDay.daysBetween(a, b, zone) == 0L

    /** "Last update 2:41 PM" today; "Last update yesterday"; "Last update on 3 Oct". */
    fun lastUpdate(at: Long, now: Long, zone: ZoneId): String =
        if (sameDay(at, now, zone)) "Last update " + clock(at, zone) else "Last update " + RelativeDay.phrase(at, now, zone)

    fun clock(at: Long, zone: ZoneId): String = Instant.ofEpochMilli(at).atZone(zone).format(TIME)

    /** "2:41 PM" today; "yesterday, 2:41 PM"; "on 3 Oct, 2:41 PM". */
    fun clockOrDay(at: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        if (sameDay(at, now, zone)) clock(at, zone) else RelativeDay.phrase(at, now, zone) + ", " + clock(at, zone)

    /** Every string a situation shows (for tests and the banned-word guard). */
    fun strings(s: DioSituation): List<String> =
        listOfNotNull(s.title, s.stage, s.whenLine, s.appName, s.place?.label, s.group.label, s.note) + s.path + s.steps.flatMap { listOfNotNull(it.label, it.appName, it.identity) }

}
