package com.riyo.app.domain.engine

import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification

/**
 * Notification → **event thread**: one real-world thing (a ride, a parcel, a trip, a payment, a
 * meeting) seen through several notifications over time.
 *
 * Derived entirely from what Riyo already stores (no schema, no new data), recomputed on read, so
 * it can never drift from History. Deliberately conservative: a notification joins a thread only
 * when its *stage* is read from its own text, and only with the same app, the same kind, a
 * compatible identifier and within a time window. When in doubt, it stays on its own.
 */
enum class EventKind(val label: String, val windowMs: Long) {
    RIDE("Ride", 3 * HOUR),
    DELIVERY("Package delivery", 4 * DAY),
    TRAVEL("Trip", 3 * DAY),
    PAYMENT("Payment", 10 * DAY),
    MEETING("Meeting", 1 * DAY),
    /**
     * One money movement reported by several apps (bank SMS, bank app, UPI app, email). The only
     * kind linked *across* apps, and only for the same amount and direction within 30 minutes.
     */
    TRANSACTION("Transaction", 30 * 60_000L);

    val crossApp: Boolean get() = this == TRANSACTION
}

private const val HOUR = 3_600_000L
private const val DAY = 24 * HOUR

/** Where a real-world event is. [terminal] closes the thread: the next update starts a new one. */
enum class EventStage(val kind: EventKind, val label: String, val terminal: Boolean = false) {
    RIDE_BOOKED(EventKind.RIDE, "Ride booked"),
    RIDE_ASSIGNED(EventKind.RIDE, "Driver assigned"),
    RIDE_ARRIVING(EventKind.RIDE, "Driver arriving"),
    RIDE_STARTED(EventKind.RIDE, "Trip started"),
    RIDE_COMPLETED(EventKind.RIDE, "Trip completed", terminal = true),

    ORDER_PLACED(EventKind.DELIVERY, "Order placed"),
    SHIPPED(EventKind.DELIVERY, "Shipped"),
    OUT_FOR_DELIVERY(EventKind.DELIVERY, "Out for delivery"),
    DELIVERED(EventKind.DELIVERY, "Delivered", terminal = true),

    TRAVEL_BOOKED(EventKind.TRAVEL, "Booked"),
    TRAVEL_CHANGED(EventKind.TRAVEL, "Schedule changed"),
    CHECK_IN_OPEN(EventKind.TRAVEL, "Check-in open"),
    GATE_CHANGED(EventKind.TRAVEL, "Gate changed"),
    DELAYED(EventKind.TRAVEL, "Delayed"),
    BOARDING(EventKind.TRAVEL, "Boarding"),
    TRAVEL_CANCELLED(EventKind.TRAVEL, "Cancelled", terminal = true),

    PAYMENT_FAILED(EventKind.PAYMENT, "Payment failed"),
    PAYMENT_REVERSED(EventKind.PAYMENT, "Reversed", terminal = true),
    PAYMENT_REFUNDED(EventKind.PAYMENT, "Refunded", terminal = true),

    MEETING_SCHEDULED(EventKind.MEETING, "Scheduled"),
    MEETING_CHANGED(EventKind.MEETING, "Changed"),
    MEETING_CANCELLED(EventKind.MEETING, "Cancelled", terminal = true),

    TXN_DEBITED(EventKind.TRANSACTION, "Money debited"),
    TXN_CREDITED(EventKind.TRANSACTION, "Money credited"),
}

/** One real-world event and every notification that updated it, oldest first. */
data class EventThread(
    val key: String,
    val kind: EventKind,
    /** Order id, PNR / flight number, transaction ref / amount, conversation… (empty for rides). */
    val identifiers: Set<String>,
    val items: List<RiyoNotification>,
    val stages: List<EventStage>,
) {
    val latest: RiyoNotification get() = items.last()
    val stage: EventStage get() = stages.last()
    val isComplete: Boolean get() = stage.terminal
    val updates: Int get() = items.size

    /** "Package delivery · Out for delivery · 3 updates". */
    val summary: String get() = "${kind.label} · ${stage.label}" + if (updates > 1) " · $updates updates" else ""

    /** The event in context, for "Why Riyo surfaced this": "Active ride", "Same payment reported by 2 apps". */
    val context: String
        get() = when (kind) {
            EventKind.RIDE -> if (isComplete) "Ride finished" else "Active ride"
            EventKind.DELIVERY -> if (isComplete) "Parcel delivered" else "Parcel on its way"
            EventKind.TRAVEL -> if (isComplete) "Trip cancelled" else "Upcoming trip"
            EventKind.PAYMENT -> "A payment being sorted out"
            EventKind.MEETING -> "Meeting updated"
            EventKind.TRANSACTION -> "Same payment reported by ${items.map { it.packageName }.toSet().size} apps"
        }

    /** "Driver assigned → Driver arriving (3 updates)". */
    val progress: String?
        get() = if (updates < 2) null else "${stages[stages.size - 2].label} → ${stage.label} ($updates updates)"
}

object EventThreads {
    private val opts = setOf(RegexOption.IGNORE_CASE)

    // Delivery
    private val DELIVERED = Regex("""\b(delivered|has been delivered|was delivered)\b""", opts)
    private val OUT_FOR_DELIVERY = Regex("""\b(out for delivery|arriving today|will be delivered today|delivery today)\b""", opts)
    private val SHIPPED = Regex("""\b(shipped|dispatched|in transit|on (its|the) way|picked up by (the )?courier)\b""", opts)
    private val PLACED = Regex("""\b(order (is |has been )?(placed|confirmed|received)|thanks? for (your )?order|we('ve| have) received your order)\b""", opts)

    // Travel
    private val TRAVEL_WORDS = Regex("""\b(flight|train|bus|pnr|boarding|gate|departure|check-?in|terminal)\b""", opts)
    private val T_CANCELLED = Regex("""\b(cancel(l)?ed|cancellation)\b""", opts)
    private val T_BOARDING = Regex("""\b(now boarding|boarding (now|has started|started|begins|is open)|boarding at gate)\b""", opts)
    private val T_GATE = Regex("""\b(gate (change|changed|has changed|updated)|new gate)\b""", opts)
    private val T_DELAYED = Regex("""\b(delayed|delay of|running late|revised departure)\b""", opts)
    private val T_CHANGED = Regex("""\b(rescheduled|schedule (change|changed)|time (change|changed)|new (departure )?time|retimed)\b""", opts)
    private val T_CHECK_IN = Regex("""\b((web )?check-?in (is )?(now )?(open|opened|available))\b""", opts)
    private val T_BOOKED = Regex("""\b(booking (is )?confirmed|ticket (is )?confirmed|e-?ticket|is booked|has been booked)\b""", opts)

    // Payments
    private val P_FAILED = Regex("""\b(failed|declined|unsuccessful)\b""", opts)
    private val P_REVERSED = Regex("""\b(reversed|reversal)\b""", opts)
    private val P_REFUNDED = Regex("""\b(refund(ed)?)\b""", opts)

    // Meetings
    private val M_CANCELLED = Regex("""\b(cancel(l)?ed|called off)\b""", opts)

    // Identifiers: what makes two notifications the *same* order / trip / payment. An identifier must
    // contain a digit, so words ("Order placed", "PNR status") are never mistaken for one.
    private val ORDER_ID = Regex("""\b(?:order|awb|tracking|shipment)\s*(?:id|no\.?|number)?\s*[:#]?\s*((?=[A-Z0-9-]*\d)[A-Z0-9][A-Z0-9-]{5,})""", opts)
    private val PNR = Regex("""\bpnr\s*(?:no\.?|number)?\s*[:#-]?\s*((?=[A-Z0-9]*\d)[A-Z0-9]{6,10})\b""", opts)
    private val FLIGHT = Regex("""\b(6E|AI|UK|SG|QP|IX|G8|I5|EK|QR|SQ)\s?-?(\d{2,4})\b""")
    private val TXN_REF = Regex("""\b(?:ref|txn|utr|rrn)\s*(?:no\.?|id|#)?\s*[:#.]?\s*((?=[A-Z0-9]*\d)[A-Z0-9]{6,})""", opts)

    /** Where [n] is in its real-world event, read from its own text; null = not part of any thread. */
    fun stageOf(n: RiyoNotification): EventStage? {
        val s = TextSignals.extract(n.title, n.text)
        if (s.contentHidden || s.isPromotional) return null
        val all = "${n.title}\n${n.text}"
        val type = n.event?.type

        if (n.category == Category.TRAVEL_DELIVERY && s.rideStage != RideStage.NONE) return when (s.rideStage) {
            RideStage.BOOKED -> EventStage.RIDE_BOOKED
            RideStage.ASSIGNED -> EventStage.RIDE_ASSIGNED
            RideStage.ARRIVING -> EventStage.RIDE_ARRIVING
            RideStage.STARTED -> EventStage.RIDE_STARTED
            else -> EventStage.RIDE_COMPLETED
        }
        if (type == EventType.PAYMENT_FAILED || type == EventType.REFUND || (n.category == Category.FINANCE && s.hasMoney)) {
            when {
                P_REVERSED.containsMatchIn(all) -> return EventStage.PAYMENT_REVERSED
                P_REFUNDED.containsMatchIn(all) -> return EventStage.PAYMENT_REFUNDED
                type == EventType.PAYMENT_FAILED && P_FAILED.containsMatchIn(all) -> return EventStage.PAYMENT_FAILED
            }
        }
        // A plain debit or credit: linked only to the same transaction reported by another app.
        if (type == EventType.DEBIT && s.hasMoney) return EventStage.TXN_DEBITED
        if (type == EventType.CREDIT && s.hasMoney) return EventStage.TXN_CREDITED
        if (TRAVEL_WORDS.containsMatchIn(all) && (n.category == Category.TRAVEL_DELIVERY || type == EventType.TRAVEL_CHANGE)) {
            when {
                T_CANCELLED.containsMatchIn(all) -> return EventStage.TRAVEL_CANCELLED
                T_BOARDING.containsMatchIn(all) -> return EventStage.BOARDING
                T_GATE.containsMatchIn(all) -> return EventStage.GATE_CHANGED
                T_DELAYED.containsMatchIn(all) -> return EventStage.DELAYED
                T_CHANGED.containsMatchIn(all) -> return EventStage.TRAVEL_CHANGED
                T_CHECK_IN.containsMatchIn(all) -> return EventStage.CHECK_IN_OPEN
                T_BOOKED.containsMatchIn(all) -> return EventStage.TRAVEL_BOOKED
            }
        }
        // Only a real delivery update (order evidence or a courier), never a shopping app's ad that says "delivered".
        if ((n.category == Category.SHOPPING || n.category == Category.TRAVEL_DELIVERY || type == EventType.DELIVERY) && s.deliveryUpdate) {
            when {
                DELIVERED.containsMatchIn(all) -> return EventStage.DELIVERED
                OUT_FOR_DELIVERY.containsMatchIn(all) -> return EventStage.OUT_FOR_DELIVERY
                SHIPPED.containsMatchIn(all) -> return EventStage.SHIPPED
                PLACED.containsMatchIn(all) -> return EventStage.ORDER_PLACED
            }
        }
        if (type == EventType.MEETING_CHANGE && s.scheduleChange) {
            return if (M_CANCELLED.containsMatchIn(all)) EventStage.MEETING_CANCELLED else EventStage.MEETING_CHANGED
        }
        if (type == EventType.APPOINTMENT && n.category == Category.CALENDAR) {
            return if (M_CANCELLED.containsMatchIn(all)) EventStage.MEETING_CANCELLED else EventStage.MEETING_SCHEDULED
        }
        return null
    }

    /**
     * What distinguishes this event from another of the same kind in the same app, when the text says
     * (several can apply: a PNR and a flight number name the same trip). Empty = the text doesn't say.
     */
    fun identifiersOf(n: RiyoNotification, kind: EventKind): Set<String> {
        val all = "${n.title}\n${n.text}"
        return when (kind) {
            EventKind.RIDE -> emptySet()               // one active ride per app at a time
            EventKind.DELIVERY -> setOfNotNull(ORDER_ID.find(all)?.groupValues?.get(1)?.uppercase())
            EventKind.TRAVEL -> setOfNotNull(
                PNR.find(all)?.groupValues?.get(1)?.uppercase(),
                FLIGHT.find(all)?.let { "${it.groupValues[1]}${it.groupValues[2]}".uppercase() },
            )
            EventKind.PAYMENT -> setOfNotNull(
                TXN_REF.find(all)?.groupValues?.get(1)?.uppercase(),
                TextSignals.extract(n.title, n.text).amountValue?.let { "AMT:$it" },
            )
            // A meeting lives in its conversation (group chat) or under its calendar title.
            EventKind.MEETING -> setOfNotNull((n.conversation?.takeIf { it.isGroup }?.name ?: n.title).trim().lowercase().ifEmpty { null })
            // Same amount, same direction (the stage says which).
            EventKind.TRANSACTION -> setOfNotNull(TextSignals.extract(n.title, n.text).amountValue?.let { "AMT:$it" })
        }
    }

    private class Open(val kind: EventKind, val pkg: String, val ids: MutableSet<String>, val items: MutableList<RiyoNotification>, val stages: MutableList<EventStage>) {
        val packages: Set<String> get() = items.map { it.packageName }.toSet()
    }

    /** Whether [n] may join [t] by app: the same app, or for cross-app kinds a *different* app with a shared id. */
    private fun sameSource(t: Open, n: RiyoNotification, stage: EventStage, ids: Set<String>): Boolean =
        if (t.kind.crossApp) n.packageName !in t.packages && ids.isNotEmpty() && t.ids.any { it in ids } && t.stages.last() == stage
        else t.pkg == n.packageName

    /**
     * Links [items] into threads. Returns every thread, keyed by each member's notification id.
     * Items without a recognised stage are not in the map.
     */
    fun link(items: List<RiyoNotification>): Map<Long, EventThread> {
        val done = mutableListOf<Open>()
        val open = mutableListOf<Open>()
        for (n in items.sortedWith(compareBy<RiyoNotification> { it.postedAt }.thenBy { it.id })) {
            val stage = stageOf(n) ?: continue
            val kind = stage.kind
            val ids = identifiersOf(n, kind)
            val candidates = open.filter { t ->
                t.kind == kind && sameSource(t, n, stage, ids) && n.postedAt - t.items.last().postedAt <= kind.windowMs &&
                    (ids.isEmpty() || t.ids.isEmpty() || t.ids.any { it in ids })
            }
            // Prefer a thread with a shared identifier; without one, join only if there is no ambiguity.
            val target = candidates.firstOrNull { t -> t.ids.any { it in ids } }
                ?: candidates.singleOrNull()
            val thread = target ?: Open(kind, n.packageName, mutableSetOf(), mutableListOf(), mutableListOf()).also { open += it }
            thread.ids += ids
            thread.items += n
            thread.stages += stage
            if (stage.terminal) { open -= thread; done += thread }
        }
        return (done + open).flatMap { t ->
            val thread = EventThread(
                key = "${t.kind}:${t.pkg}:${t.items.first().id}",
                kind = t.kind, identifiers = t.ids.toSet(), items = t.items.toList(), stages = t.stages.toList(),
            )
            t.items.map { it.id to thread }
        }.toMap()
    }

    /**
     * An older update to an event that has moved on. It leaves Attention (the newest update speaks for
     * the event) and stays in History. Never for something pinned or safety-critical: those the
     * user decides about themselves. A treatment, not a lifecycle state.
     */
    fun isSuperseded(n: RiyoNotification, threads: Map<Long, EventThread>): Boolean {
        val t = threads[n.id] ?: return false
        return t.updates > 1 && t.latest.id != n.id && !n.isPinned && !AttentionPlanner.isSafetyCritical(n)
    }
}
