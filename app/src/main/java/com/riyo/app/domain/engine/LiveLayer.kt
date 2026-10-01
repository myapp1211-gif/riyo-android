package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/*
 * Phase 4C — the LIVE layer: what is happening in the user's life right now (a ride, a parcel, a
 * trip), what is coming up (dues, appointments), and what changed since they last looked. Built only
 * from what Riyo already understood; labels are Riyo's own words (stage, type, app), never text,
 * amounts, order numbers or names.
 */

/** A real-world event in progress, shown as a track: "Package delivery · Out for delivery ●●●○". */
data class LiveEvent(
    val key: String,
    val kind: EventKind,
    val stage: EventStage,
    /** The usual path for this kind (labels), or empty when it has no linear path. */
    val steps: List<String>,
    /** Where [stage] is on [steps], or null when it is off the path (a change, a delay). */
    val stepIndex: Int?,
    /** Something changed that may need a look (gate change, delay, failed payment). */
    val alert: Boolean,
    val done: Boolean,
    val appName: String,
    val packageName: String,
    val updatedAt: Long,
    val leadId: Long,
    val updates: Int,
) {
    val title: String get() = kind.label
}

object LiveEvents {
    private const val MIN = 60_000L
    private const val HOUR = 60 * MIN
    /** A cancellation stays in view briefly so it isn't missed; a completed event leaves at once. */
    private const val CANCELLED_FOR = 6 * HOUR

    private val PATHS = mapOf(
        EventKind.RIDE to listOf(EventStage.RIDE_BOOKED, EventStage.RIDE_ASSIGNED, EventStage.RIDE_ARRIVING, EventStage.RIDE_STARTED, EventStage.RIDE_COMPLETED),
        EventKind.FOOD to listOf(EventStage.FOOD_CONFIRMED, EventStage.FOOD_PREPARING, EventStage.FOOD_ON_THE_WAY, EventStage.FOOD_ARRIVING, EventStage.FOOD_DELIVERED),
        EventKind.DELIVERY to listOf(EventStage.ORDER_PLACED, EventStage.SHIPPED, EventStage.IN_TRANSIT, EventStage.OUT_FOR_DELIVERY, EventStage.DELIVERED),
        EventKind.TRAVEL to listOf(EventStage.TRAVEL_BOOKED, EventStage.CHECK_IN_OPEN, EventStage.BOARDING, EventStage.DEPARTED, EventStage.ARRIVED),
        EventKind.STAY to listOf(EventStage.STAY_BOOKED, EventStage.STAY_CHECKED_IN, EventStage.STAY_CHECKED_OUT),
        EventKind.RETURN to listOf(EventStage.RETURN_REQUESTED, EventStage.RETURN_APPROVED, EventStage.RETURN_PICKUP, EventStage.REFUND_PROCESSING, EventStage.REFUND_DONE),
        EventKind.SERVICE to listOf(EventStage.SERVICE_REQUESTED, EventStage.SERVICE_ASSIGNED, EventStage.SERVICE_SCHEDULED, EventStage.SERVICE_IN_PROGRESS, EventStage.SERVICE_DONE),
        EventKind.APPLICATION to listOf(EventStage.APP_SUBMITTED, EventStage.APP_PROCESSING, EventStage.APP_APPROVED),
    )
    private val ALERTS = setOf(
        EventStage.TRAVEL_CHANGED, EventStage.GATE_CHANGED, EventStage.DELAYED, EventStage.TRAVEL_CANCELLED,
        EventStage.MEETING_CHANGED, EventStage.MEETING_CANCELLED,
    )

    /** How long an unfinished event stays "live" after its last update (no update for longer = it went quiet). */
    private fun liveFor(kind: EventKind): Long = when (kind) {
        EventKind.RIDE -> 3 * HOUR
        EventKind.FOOD -> 4 * HOUR
        EventKind.DELIVERY -> 3 * 24 * HOUR
        EventKind.TRAVEL -> 2 * 24 * HOUR
        EventKind.STAY -> 7 * 24 * HOUR
        EventKind.PAYMENT -> 3 * 24 * HOUR
        EventKind.RETURN -> 10 * 24 * HOUR
        EventKind.SERVICE -> 7 * 24 * HOUR
        EventKind.APPLICATION -> 14 * 24 * HOUR
        EventKind.MEETING -> 12 * HOUR
        EventKind.TRANSACTION -> 0
    }

    fun of(items: List<RiyoNotification>, now: Long, max: Int = 4): List<LiveEvent> =
        EventThreads.link(items).values.distinctBy { it.key }
            .filter { it.kind != EventKind.TRANSACTION }
            .filter { t -> t.items.none { it.state == AttentionState.DISMISSED } }       // "Not important" = not live
            .mapNotNull { t ->
                val age = now - t.latest.postedAt
                val done = t.isComplete
                // Home is the current world: a finished event leaves; a cancellation lingers a little.
                if (age < 0 || t.isSettled || (done && age > CANCELLED_FOR) || (!done && age > liveFor(t.kind))) return@mapNotNull null
                val path = PATHS[t.kind].orEmpty()
                LiveEvent(
                    key = t.key, kind = t.kind, stage = t.stage, steps = path.map { it.label },
                    stepIndex = path.indexOf(t.stage).takeIf { it >= 0 }, alert = t.stage in ALERTS || t.stage.phase.needsAction, done = done,
                    appName = t.latest.appName, packageName = t.latest.packageName, updatedAt = t.latest.postedAt,
                    leadId = t.latest.id, updates = t.updates,
                )
            }
            .sortedWith(compareBy<LiveEvent> { if (it.done) 2 else if (it.alert) 0 else 1 }.thenByDescending { it.updatedAt })
            .take(max)
}

/** A deadline or appointment ahead: "Card payment · Due Thu". */
data class Upcoming(
    val key: String,
    val label: String,
    val whenLine: String,
    val dueAt: Long,
    val overdue: Boolean,
    val appName: String,
    val packageName: String,
    val leadId: Long,
    val type: EventType,
)

object ComingUp {
    private const val DAY = 86_400_000L
    private val KINDS = setOf(EventType.BILL_DUE, EventType.CARD_DUE, EventType.EMI_DUE, EventType.AUTOPAY, EventType.APPOINTMENT)

    fun label(t: EventType): String = when (t) {
        EventType.BILL_DUE -> "Bill"
        EventType.CARD_DUE -> "Card payment"
        EventType.EMI_DUE -> "EMI"
        EventType.AUTOPAY -> "Auto-debit"
        EventType.APPOINTMENT -> "Appointment"
        else -> t.label
    }

    fun whenLine(dueAt: Long, now: Long, zone: ZoneId): String {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val day = Instant.ofEpochMilli(dueAt).atZone(zone).toLocalDate()
        val days = ChronoUnit.DAYS.between(today, day)
        return when {
            dueAt < now && days < 0 -> "Overdue"
            days <= 0L -> "Today"
            days == 1L -> "Tomorrow"
            days < 7 -> day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
            else -> "${day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())} ${day.dayOfMonth}"
        }
    }

    fun of(items: List<RiyoNotification>, now: Long, zone: ZoneId = ZoneId.systemDefault(), days: Int = 7, max: Int = 5): List<Upcoming> =
        items.asSequence()
            .filter { it.event?.type in KINDS && it.event?.dueAt != null }
            .filter { it.state == AttentionState.OPEN }                                   // ✓ or "Not important" = dealt with
            .filter { it.event!!.dueAt!! in (now - 3 * DAY)..(now + days * DAY) }
            .sortedByDescending { it.postedAt }
            .distinctBy { n ->
                val d = Instant.ofEpochMilli(n.event!!.dueAt!!).atZone(zone).toLocalDate()
                Triple(n.event.type, n.packageName, d)
            }
            .map { n ->
                val due = n.event!!.dueAt!!
                Upcoming("${n.event.type}:${n.packageName}:$due", label(n.event.type), whenLine(due, now, zone), due, due < now,
                    n.appName, n.packageName, n.id, n.event.type)
            }
            .sortedBy { it.dueAt }
            .take(max)
            .toList()
}

/**
 * RIYO NOTICED — the user never has to set Riyo up. From what they did, Riyo proposes ONE change at a
 * time, and it happens with one tap (undoable in Learning/App rules):
 * - a person or chat they always open quickly → "Let them always reach you?" (Prioritize);
 * - an app they never open → "Hold them quietly?" (Quiet: real events still come through).
 */
enum class NoticedKind { ALWAYS_THROUGH, HOLD_QUIETLY }

data class Noticed(
    val kind: NoticedKind,
    /** Stable id, for "Not now" (so it isn't asked again). */
    val key: String,
    val packageName: String,
    val appName: String,
    /** The sender / chat name used for the rule (never shown unmasked). Null for an app. */
    val who: String?,
    val isConversation: Boolean,
    val title: String,
    val line: String,
    val action: String,
)

object Noticing {
    fun of(
        items: List<RiyoNotification>,
        model: AttentionModel,
        rules: List<Rule>,
        declined: Set<String>,
        now: Long,
    ): Noticed? {
        val recent = items.filter { !it.isDemo && now - it.postedAt <= 14 * 86_400_000L }
        // People and chats you always get to quickly.
        val people = recent.filter { RelevanceModel.senderKey(it) != null && it.event?.type?.isFinancial != true }
            .groupBy { RelevanceModel.senderKey(it)!! }
            .mapNotNull { (k, list) ->
                val r = model.relevance[k] ?: return@mapNotNull null
                val n = list.maxBy { it.postedAt }
                val group = n.conversation?.takeIf { it.isGroup }
                val who = group?.name ?: n.sender ?: return@mapNotNull null
                val scope = if (group != null) RuleScope.CONVERSATION else RuleScope.SENDER
                val ruled = rules.any { it.scope == scope && it.packageName == n.packageName && it.sender.equals(who, true) }
                if (!r.high || r.evidence < 5 || ruled || "p:$k" in declined) null
                else Triple(r, n, who to (group != null))
            }
            .maxByOrNull { it.first.mean * it.first.evidence }
            ?.let { (_, n, w) ->
                val name = PrivacyPresentationPolicy.mask(w.first)
                Noticed(NoticedKind.ALWAYS_THROUGH, "p:${RelevanceModel.senderKey(n)}", n.packageName, n.appName, w.first, w.second,
                    "Riyo noticed", "You open $name on ${n.appName} quickly almost every time. Let them always reach you?", "Always let through")
            }
        if (people != null) return people
        // Apps you never open.
        return recent.groupBy { it.packageName }
            .filter { (_, list) -> list.size >= 6 && list.none { AttentionPlanner.isSafetyCritical(it) || it.event?.type?.isFinancial == true } }
            .mapNotNull { (pkg, list) ->
                val r = model.relevance["a:$pkg"] ?: return@mapNotNull null
                val ruled = rules.any { it.scope == RuleScope.APP && it.packageName == pkg && it.action != RuleAction.MOVE_TO_SPACE }
                if (!r.low || r.evidence < 6 || ruled || "a:$pkg" in declined) null else Triple(r, pkg, list)
            }
            .minByOrNull { it.first.mean }
            ?.let { (_, pkg, list) ->
                val app = list.first().appName
                Noticed(NoticedKind.HOLD_QUIETLY, "a:$pkg", pkg, app, null, false, "Riyo noticed",
                    "You rarely open notifications from $app (${list.size} in the last two weeks). Hold them quietly? Real updates still come through.",
                    "Hold quietly")
            }
    }
}
