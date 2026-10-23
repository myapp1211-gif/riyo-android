package com.riyo.app.domain.engine

import com.riyo.app.domain.mio.FinancialCandidate
import com.riyo.app.domain.mio.FinancialCandidates
import com.riyo.app.domain.mio.FlowDirection
import com.riyo.app.domain.mio.MatchKind
import com.riyo.app.domain.mio.MioEvidenceGate
import com.riyo.app.domain.mio.PaymentConfirmation
import com.riyo.app.domain.mio.PaymentMatching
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
/**
 * What kind of real-world thing an event is. The architecture is the event type, never the app:
 * any app whose notifications carry these signals works without a new branch.
 */
enum class EventKind(val label: String, val windowMs: Long) {
    RIDE("Ride", 3 * HOUR),
    /** A meal or grocery order on its way: minutes to hours, one at a time per app. */
    FOOD("Food order", 6 * HOUR),
    DELIVERY("Package delivery", 4 * DAY),
    TRAVEL("Trip", 3 * DAY),
    STAY("Stay", 14 * DAY),
    PAYMENT("Payment", 10 * DAY),
    RETURN("Return or refund", 30 * DAY),
    SERVICE("Service request", 21 * DAY),
    APPLICATION("Application", 90 * DAY),
    MEETING("Meeting", 1 * DAY),
    /**
     * One money movement reported by several apps (bank SMS, bank app, UPI app, email). The only kind linked *across* apps,
     * within 30 minutes. MIO M-A (owner Q2 A, 2026-10-23): amount and direction alone NEVER join two reports; they join only
     * when [PaymentMatching] finds a shared reference id or enough agreeing identity evidence (account last-4, merchant,
     * issuer) with no conflict. When in doubt they stay two.
     */
    TRANSACTION("Transaction", 30 * 60_000L);

    val crossApp: Boolean get() = this == TRANSACTION
}

private const val HOUR = 3_600_000L
private const val DAY = 24 * HOUR

/**
 * The general state of an event, shared by every kind. Only states the notifications actually show
 * are used; nothing is forced through every step. COMPLETED and CANCELLED close the event.
 * ACTION_REQUIRED and FAILED keep it open and put it in front of the user.
 */
enum class EventPhase(val label: String) {
    CREATED("Created"), CONFIRMED("Confirmed"), SCHEDULED("Scheduled"), PENDING("Pending"), PROCESSING("Processing"),
    IN_PROGRESS("In progress"), PREPARING("Preparing"), SHIPPED("Shipped"), IN_TRANSIT("In transit"),
    OUT_FOR_DELIVERY("Out for delivery"), ARRIVING("Arriving"), BOARDING("Boarding"), DEPARTED("Departed"), ACTIVE("Active"),
    DELAYED("Delayed"), ACTION_REQUIRED("Needs action"), COMPLETED("Completed"), CANCELLED("Cancelled"), FAILED("Failed"), EXPIRED("Expired");

    val closes: Boolean get() = this == COMPLETED || this == CANCELLED
    /** Something new the user may need to do: kept in front, never folded away by completion. */
    val needsAction: Boolean get() = this == ACTION_REQUIRED || this == FAILED
}

/** Where a real-world event is. [terminal] closes the thread: the next update starts a new one. */
enum class EventStage(val kind: EventKind, val label: String, val phase: EventPhase, val terminal: Boolean = phase.closes) {
    RIDE_BOOKED(EventKind.RIDE, "Ride booked", EventPhase.CONFIRMED),
    RIDE_ASSIGNED(EventKind.RIDE, "Driver assigned", EventPhase.CONFIRMED),
    RIDE_ARRIVING(EventKind.RIDE, "Driver arriving", EventPhase.ARRIVING),
    RIDE_STARTED(EventKind.RIDE, "Trip started", EventPhase.IN_PROGRESS),
    RIDE_COMPLETED(EventKind.RIDE, "Trip completed", EventPhase.COMPLETED),

    FOOD_CONFIRMED(EventKind.FOOD, "Order confirmed", EventPhase.CONFIRMED),
    FOOD_PREPARING(EventKind.FOOD, "Preparing", EventPhase.PREPARING),
    FOOD_ON_THE_WAY(EventKind.FOOD, "Out for delivery", EventPhase.OUT_FOR_DELIVERY),
    FOOD_ARRIVING(EventKind.FOOD, "Arriving", EventPhase.ARRIVING),
    FOOD_DELIVERED(EventKind.FOOD, "Delivered", EventPhase.COMPLETED),
    FOOD_PROBLEM(EventKind.FOOD, "Needs a look", EventPhase.ACTION_REQUIRED),

    ORDER_PLACED(EventKind.DELIVERY, "Order placed", EventPhase.CONFIRMED),
    SHIPPED(EventKind.DELIVERY, "Shipped", EventPhase.SHIPPED),
    IN_TRANSIT(EventKind.DELIVERY, "In transit", EventPhase.IN_TRANSIT),
    OUT_FOR_DELIVERY(EventKind.DELIVERY, "Out for delivery", EventPhase.OUT_FOR_DELIVERY),
    DELIVERED(EventKind.DELIVERY, "Delivered", EventPhase.COMPLETED),
    DELIVERY_PROBLEM(EventKind.DELIVERY, "Delivery problem", EventPhase.ACTION_REQUIRED),

    TRAVEL_BOOKED(EventKind.TRAVEL, "Booked", EventPhase.SCHEDULED),
    TRAVEL_CHANGED(EventKind.TRAVEL, "Schedule changed", EventPhase.SCHEDULED),
    CHECK_IN_OPEN(EventKind.TRAVEL, "Check-in open", EventPhase.SCHEDULED),
    GATE_CHANGED(EventKind.TRAVEL, "Gate changed", EventPhase.ACTIVE),
    DELAYED(EventKind.TRAVEL, "Delayed", EventPhase.DELAYED),
    BOARDING(EventKind.TRAVEL, "Boarding", EventPhase.BOARDING),
    DEPARTED(EventKind.TRAVEL, "Departed", EventPhase.DEPARTED),
    ARRIVED(EventKind.TRAVEL, "Arrived", EventPhase.COMPLETED),
    TRAVEL_CANCELLED(EventKind.TRAVEL, "Cancelled", EventPhase.CANCELLED),
    TRAVEL_PROBLEM(EventKind.TRAVEL, "Needs a look", EventPhase.ACTION_REQUIRED),

    STAY_BOOKED(EventKind.STAY, "Booked", EventPhase.SCHEDULED),
    STAY_CHECKED_IN(EventKind.STAY, "Checked in", EventPhase.ACTIVE),
    STAY_CHECKED_OUT(EventKind.STAY, "Checked out", EventPhase.COMPLETED),
    STAY_CANCELLED(EventKind.STAY, "Cancelled", EventPhase.CANCELLED),

    PAYMENT_PROCESSING(EventKind.PAYMENT, "Processing", EventPhase.PROCESSING),
    PAYMENT_FAILED(EventKind.PAYMENT, "Payment failed", EventPhase.FAILED),
    PAYMENT_SUCCEEDED(EventKind.PAYMENT, "Completed", EventPhase.COMPLETED),
    PAYMENT_REVERSED(EventKind.PAYMENT, "Reversed", EventPhase.COMPLETED),
    PAYMENT_REFUNDED(EventKind.PAYMENT, "Refunded", EventPhase.COMPLETED),

    RETURN_REQUESTED(EventKind.RETURN, "Return requested", EventPhase.PENDING),
    RETURN_APPROVED(EventKind.RETURN, "Return approved", EventPhase.CONFIRMED),
    RETURN_PICKUP(EventKind.RETURN, "Pickup", EventPhase.IN_PROGRESS),
    REFUND_PROCESSING(EventKind.RETURN, "Refund processing", EventPhase.PROCESSING),
    REFUND_DONE(EventKind.RETURN, "Refunded", EventPhase.COMPLETED),
    REFUND_FAILED(EventKind.RETURN, "Refund problem", EventPhase.ACTION_REQUIRED),

    SERVICE_REQUESTED(EventKind.SERVICE, "Requested", EventPhase.CREATED),
    SERVICE_ASSIGNED(EventKind.SERVICE, "Assigned", EventPhase.CONFIRMED),
    SERVICE_SCHEDULED(EventKind.SERVICE, "Visit scheduled", EventPhase.SCHEDULED),
    SERVICE_ARRIVING(EventKind.SERVICE, "Technician arriving", EventPhase.ARRIVING),
    SERVICE_IN_PROGRESS(EventKind.SERVICE, "In progress", EventPhase.IN_PROGRESS),
    SERVICE_DONE(EventKind.SERVICE, "Resolved", EventPhase.COMPLETED),

    APP_SUBMITTED(EventKind.APPLICATION, "Submitted", EventPhase.CREATED),
    APP_PROCESSING(EventKind.APPLICATION, "Under review", EventPhase.PROCESSING),
    APP_ACTION(EventKind.APPLICATION, "Needs something from you", EventPhase.ACTION_REQUIRED),
    APP_APPROVED(EventKind.APPLICATION, "Approved", EventPhase.COMPLETED),
    APP_REJECTED(EventKind.APPLICATION, "Not approved", EventPhase.FAILED, terminal = true),

    MEETING_SCHEDULED(EventKind.MEETING, "Scheduled", EventPhase.SCHEDULED),
    MEETING_CHANGED(EventKind.MEETING, "Changed", EventPhase.SCHEDULED),
    MEETING_CANCELLED(EventKind.MEETING, "Cancelled", EventPhase.CANCELLED),

    TXN_DEBITED(EventKind.TRANSACTION, "Money debited", EventPhase.COMPLETED, terminal = false),
    TXN_CREDITED(EventKind.TRANSACTION, "Money credited", EventPhase.COMPLETED, terminal = false),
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
            EventKind.TRANSACTION -> "Same payment reported by ${items.map { it.packageName }.toSet().size} apps"
            EventKind.RIDE -> if (isComplete) "Ride finished" else "Active ride"
            EventKind.DELIVERY -> if (stage.phase.needsAction) "Parcel: needs a look" else if (isComplete) "Parcel delivered" else "Parcel on its way"
            else -> when {
                stage.phase.needsAction -> "${kind.label}: needs a look"
                stage.phase == EventPhase.CANCELLED -> "${kind.label} cancelled"
                isComplete -> "${kind.label} finished"
                else -> "${kind.label} in progress"
            }
        }

    /** The event is over and nothing about it asks anything more of the user. */
    val isSettled: Boolean get() = isComplete && stage.phase == EventPhase.COMPLETED && kind != EventKind.TRANSACTION

    /** "Driver assigned → Driver arriving (3 updates)". */
    val progress: String?
        get() = if (updates < 2) null else "${stages[stages.size - 2].label} → ${stage.label} ($updates updates)"
}

object EventThreads {
    private val opts = setOf(RegexOption.IGNORE_CASE)

    // Delivery
    private val DELIVERED = Regex("""\b(delivered|has been delivered|was delivered)\b""", opts)
    private val OUT_FOR_DELIVERY = Regex("""\b(out for delivery|arriving today|will be delivered today|delivery today)\b""", opts)
    private val SHIPPED = Regex("""\b(shipped|dispatched|picked up by (the )?courier)\b""", opts)
    private val IN_TRANSIT = Regex("""\b(in transit|on (its|the) way|(reached|arrived at) (the |a )?(hub|facility|sorting centre|sorting center|delivery centre|delivery center))\b""", opts)
    private val ORDER_WORDS = Regex("""\b(your order|order (id|no\.?|number|#)|order\s*#?\s*[a-z]*\d[a-z0-9-]{4,}|package|parcel|shipment|consignment|your (item|items|product|purchase))\b""", opts)
    private val CAB_WORDS = Regex("""\b(cab|ride|trip|captain)\b""", opts)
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
    /**
     * A refund or reversal only promised ("will be refunded in 3-5 days", "will be reversed within 48 hrs", "will be credited
     * back"), not one that happened ("has been reversed", "reversed to your account") (MC-5 rehearsal D1; review N1).
     */
    private val P_REFUND_PROMISED = Regex("""\b(will|would|shall) (be |get )?((auto[- ]?)?refund(ed)?|revers(e|ed)|credited back)\b|\b(refund|reversal) (will|would|shall) be\b""", opts)

    // Meetings
    private val M_CANCELLED = Regex("""\b(cancel(l)?ed|called off)\b""", opts)

    // Something new went wrong: the event may be over, but this asks for action.
    private val PROBLEM = Regex("""\b(wrong address|incorrect address|delivery (attempt )?(failed|unsuccessful)|(could not|couldn.?t|unable to) (be )?deliver(ed)?|undelivered|returned to (the )?(sender|seller|origin)|address (issue|not found)|damaged|missing items?|item missing|not received|lost)\b""", opts)
    private val BAGGAGE = Regex("""\b(baggage|luggage|checked bag)\b.{0,40}\b(delayed|lost|missing|mishandled|not (arrived|loaded))\b|\bmissed (your |the )?connection\b""", opts)

    // Travel progress after boarding.
    private val T_DEPARTED = Regex("""\b(has departed|departed|took off|has taken off|left the station|is on (its )?way to)\b""", opts)
    private val T_ARRIVED = Regex("""\b(has landed|landed|has arrived at|arrived at (the )?(destination|station|airport)|reached (the )?destination)\b""", opts)

    // Food: an order of a meal (context words), never an ad (promotions are dropped first).
    private val FOOD_CONTEXT = Regex("""\b(restaurant|food|meal|kitchen|dish|dishes|order from|delivery partner|valet|groceries|grocery)\b""", opts)
    private val F_DELIVERED = Regex("""\b(delivered|enjoy your (meal|food|order))\b""", opts)
    private val F_ARRIVING = Regex("""\b(arriving (in|now|shortly|soon)|(is|order) arriving|\d+ ?(min|mins|minutes?) away|(reached|at) your (location|door|doorstep|gate)|has arrived|is (at|near) your)\b""", opts)
    private val F_ON_WAY = Regex("""\b(out for delivery|picked up (your )?(order|food)|on (the|its|their|his|her) way|is coming)\b""", opts)
    private val F_PREPARING = Regex("""\b(preparing|being prepared|is cooking|accepted your order|(restaurant|kitchen) (has )?(accepted|confirmed))\b""", opts)
    private val F_CONFIRMED = Regex("""\b(order (is |has been )?(placed|confirmed|received)|thanks? for (your )?order)\b""", opts)

    // Stays.
    private val STAY_CONTEXT = Regex("""\b(hotel|resort|homestay|hostel|stay|room|guest ?house|villa|airbnb)\b""", opts)
    private val S_OUT = Regex("""\b(checked out|check-?out (is )?(complete|completed|done)|thank(s| you) for staying)\b""", opts)
    private val S_IN = Regex("""\b(checked in|check-?in (is )?(complete|completed|successful)|welcome to|enjoy your stay)\b""", opts)

    // Payments being processed.
    private val P_PENDING = Regex("""\b(pending|processing|in process|under process|being processed|awaiting confirmation)\b""", opts)
    private val PAY_WORDS = Regex("""\b(payment|transaction|transfer)\b""", opts)
    private val P_SUCCESS =Regex("""\b(successful|successfully|completed|success)\b""", opts)

    // Returns and refunds of an order.
    private val RETURN_CONTEXT = Regex("""\b(return|refund|replacement|exchange)\b""", opts)
    private val R_FAILED = Regex("""\brefund (has )?(failed|could not be processed|unsuccessful|rejected)\b""", opts)
    private val R_DONE = Regex("""\b(refund (of .{1,45})?(has been |is )?(credited|completed|successful|processed successfully)|refunded|amount (has been )?refunded)\b""", opts)
    private val R_PROCESSING = Regex("""\brefund (of .{1,45})?(is |has been )?(initiated|processed|being processed|in progress|on (its|the) way|will be credited)\b""", opts)
    private val R_PICKUP = Regex("""\b(pick-?up (is )?(scheduled|confirmed|done|completed)|picked up (your )?(return|item|product)|return (has been )?picked up)\b""", opts)
    private val R_APPROVED = Regex("""\b(return|replacement|exchange) (request )?(is |has been )?(approved|accepted)\b""", opts)
    private val R_REQUESTED = Regex("""\b(return|replacement|exchange) (request )?(is |has been )?(placed|initiated|requested|raised|received|created)\b""", opts)

    // Service and repair (technician visits, installations, support cases).
    private val SERVICE_CONTEXT = Regex("""\b(technician|engineer|repair|servicing|installation|service request|complaint|support (ticket|case|request)|case (id|no|number))\b""", opts)
    private val SV_DONE = Regex("""\b((request|complaint|ticket|case) (has been |is )?(resolved|closed|completed)|repair (is |has been )?(complete|completed|done)|service (is |has been )?completed|installation (is |has been )?(complete|completed|done))\b""", opts)
    private val SV_IN_PROGRESS = Regex("""\b(repair (is )?in progress|work (is )?in progress|being repaired|under repair)\b""", opts)
    private val SV_ARRIVING = Regex("""\b(technician|engineer) (is )?(on (the|his|her|their) way|arriving|reaching|will reach)\b""", opts)
    private val SV_SCHEDULED = Regex("""\b(visit|appointment|installation) (is |has been )?(scheduled|confirmed|fixed)\b""", opts)
    private val SV_ASSIGNED = Regex("""\b((technician|engineer) (has been |is )?assigned|assigned (a |to )?(technician|engineer))\b""", opts)
    private val SV_REQUESTED = Regex("""\b((service )?request|complaint|ticket|case) (has been |is )?(raised|registered|created|received|logged)\b""", opts)

    // Applications and approvals.
    private val APP_CONTEXT = Regex("""\bapplication\b""", opts)
    private val A_ACTION = Regex("""\b(documents? (required|pending|needed)|additional (information|documents?) (is |are )?(required|needed)|action (is )?required)\b""", opts)
    private val A_APPROVED = Regex("""\bapplication (has been |is )?(approved|accepted|sanctioned)\b""", opts)
    private val A_REJECTED = Regex("""\bapplication (has been |is )?(rejected|declined|not approved|unsuccessful)\b""", opts)
    private val A_PROCESSING = Regex("""\bapplication (is )?(under review|being processed|in process|in progress|pending)\b""", opts)
    private val A_SUBMITTED = Regex("""\bapplication (has been |is )?(submitted|received|registered)\b""", opts)

    // Identifiers: what makes two notifications the *same* order / trip / payment. An identifier must
    // contain a digit, so words ("Order placed", "PNR status") are never mistaken for one.
    private val ORDER_ID = Regex("""\b(?:order|awb|tracking|shipment)\s*(?:id|no\.?|number)?\s*[:#]?\s*((?=[A-Z0-9-]*\d)[A-Z0-9][A-Z0-9-]{5,})""", opts)
    private val PNR = Regex("""\bpnr\s*(?:no\.?|number)?\s*[:#-]?\s*((?=[A-Z0-9]*\d)[A-Z0-9]{6,10})\b""", opts)
    private val FLIGHT = Regex("""\b(6E|AI|UK|SG|QP|IX|G8|I5|EK|QR|SQ)\s?-?(\d{2,4})\b""")
    private val REQUEST_ID = Regex("""\b(?:booking|reservation|confirmation|request|complaint|ticket|case|application|return|sr)\s*(?:id|no\.?|number|ref)?\s*[:#]?\s*((?=[A-Z0-9-]*\d)[A-Z0-9][A-Z0-9-]{4,})""", opts)
    private val TXN_REF =Regex("""\b(?:ref|txn|utr|rrn)\s*(?:no\.?|id|#)?\s*[:#.]?\s*((?=[A-Z0-9]*\d)[A-Z0-9]{6,})""", opts)

    /** The transaction/reference id an alert names (ref, txn, utr, rrn), upper-cased, or null. Shared with MIO's payment matching. */
    internal fun referenceOf(all: String): String? = TXN_REF.find(all)?.groupValues?.get(1)?.uppercase()

    /** Where [n] is in its real-world event, read from its own text; null = not part of any thread. */
    fun stageOf(n: RiyoNotification): EventStage? {
        val s = TextSignals.extract(n.title, n.text)
        if (s.contentHidden || s.isPromotional) return null
        val all = "${n.title}\n${n.text}"
        val type = n.event?.type
        if (type == EventType.OTP || s.isOtp) return null                       // codes keep their own lifecycle
        val food = FOOD_CONTEXT.containsMatchIn(all) && !CAB_WORDS.containsMatchIn(all)
        val orderish = ORDER_WORDS.containsMatchIn(all) || s.deliveryUpdate

        // Applications, service requests and returns name themselves; read them before generic delivery words.
        if (APP_CONTEXT.containsMatchIn(all)) when {
            A_ACTION.containsMatchIn(all) -> return EventStage.APP_ACTION
            A_REJECTED.containsMatchIn(all) -> return EventStage.APP_REJECTED
            A_APPROVED.containsMatchIn(all) -> return EventStage.APP_APPROVED
            A_PROCESSING.containsMatchIn(all) -> return EventStage.APP_PROCESSING
            A_SUBMITTED.containsMatchIn(all) -> return EventStage.APP_SUBMITTED
        }
        if (SERVICE_CONTEXT.containsMatchIn(all)) when {
            SV_DONE.containsMatchIn(all) -> return EventStage.SERVICE_DONE
            SV_IN_PROGRESS.containsMatchIn(all) -> return EventStage.SERVICE_IN_PROGRESS
            SV_ARRIVING.containsMatchIn(all) -> return EventStage.SERVICE_ARRIVING
            SV_SCHEDULED.containsMatchIn(all) -> return EventStage.SERVICE_SCHEDULED
            SV_ASSIGNED.containsMatchIn(all) -> return EventStage.SERVICE_ASSIGNED
            SV_REQUESTED.containsMatchIn(all) -> return EventStage.SERVICE_REQUESTED
        }
        // A return or a refund of an order (a bank's own refund SMS stays a payment).
        if (RETURN_CONTEXT.containsMatchIn(all) && (orderish || R_REQUESTED.containsMatchIn(all) || R_APPROVED.containsMatchIn(all))) when {
            R_FAILED.containsMatchIn(all) -> return EventStage.REFUND_FAILED
            R_DONE.containsMatchIn(all) -> return EventStage.REFUND_DONE
            R_PROCESSING.containsMatchIn(all) -> return EventStage.REFUND_PROCESSING
            R_PICKUP.containsMatchIn(all) -> return EventStage.RETURN_PICKUP
            R_APPROVED.containsMatchIn(all) -> return EventStage.RETURN_APPROVED
            R_REQUESTED.containsMatchIn(all) -> return EventStage.RETURN_REQUESTED
        }

        if (n.category == Category.TRAVEL_DELIVERY && s.rideStage != RideStage.NONE && !food) return when (s.rideStage) {
            RideStage.BOOKED -> EventStage.RIDE_BOOKED
            RideStage.ASSIGNED -> EventStage.RIDE_ASSIGNED
            RideStage.ARRIVING -> EventStage.RIDE_ARRIVING
            RideStage.STARTED -> EventStage.RIDE_STARTED
            else -> EventStage.RIDE_COMPLETED
        }
        if (type == EventType.PAYMENT_FAILED || type == EventType.REFUND || (n.category == Category.FINANCE && s.hasMoney)) {
            when {
                // "Your payment ... failed. Any amount debited will be refunded / reversed": the failure, never a finished refund
                // or reversal. A refund settles (ends) the event and a reversal is terminal, so the failure would end the moment it
                // arrived (MC-5 rehearsal D1; review N1; A14 §2.4(iii)).
                type == EventType.PAYMENT_FAILED && P_FAILED.containsMatchIn(all) && P_REFUND_PROMISED.containsMatchIn(all) -> return EventStage.PAYMENT_FAILED
                P_REVERSED.containsMatchIn(all) -> return EventStage.PAYMENT_REVERSED
                P_REFUNDED.containsMatchIn(all) -> return EventStage.PAYMENT_REFUNDED
                type == EventType.PAYMENT_FAILED && P_FAILED.containsMatchIn(all) -> return EventStage.PAYMENT_FAILED
            }
        }
        // A payment still going through (a later "successful" from the same app closes it, see link()).
        if (s.hasMoney && (n.category == Category.FINANCE || s.bankMentioned || type?.isFinancial == true || PAY_WORDS.containsMatchIn(all)) && P_PENDING.containsMatchIn(all) && !P_FAILED.containsMatchIn(all)) return EventStage.PAYMENT_PROCESSING
        // A plain debit or credit: linked only to the same transaction reported by another app.
        if (type == EventType.DEBIT && s.hasMoney) return EventStage.TXN_DEBITED
        if (type == EventType.CREDIT && s.hasMoney) return EventStage.TXN_CREDITED
        // MIO M-A: a bank/payment "payment successful" that states its direction confirms a debit/credit reported elsewhere.
        if (s.hasMoney && (n.category == Category.FINANCE || s.bankMentioned)) when (PaymentConfirmation.direction(all)) {
            FlowDirection.OUT -> return EventStage.TXN_DEBITED
            FlowDirection.IN -> return EventStage.TXN_CREDITED
            null -> Unit
        }
        // A stay (before travel: hotels also "check in").
        if (STAY_CONTEXT.containsMatchIn(all) && (n.category == Category.TRAVEL_DELIVERY || T_BOOKED.containsMatchIn(all) || S_IN.containsMatchIn(all) || S_OUT.containsMatchIn(all))) when {
            T_CANCELLED.containsMatchIn(all) -> return EventStage.STAY_CANCELLED
            S_OUT.containsMatchIn(all) -> return EventStage.STAY_CHECKED_OUT
            S_IN.containsMatchIn(all) -> return EventStage.STAY_CHECKED_IN
            T_BOOKED.containsMatchIn(all) -> return EventStage.STAY_BOOKED
        }
        val travelling = n.category == Category.TRAVEL_DELIVERY || type == EventType.TRAVEL_CHANGE
        // "Landed — baggage delayed": the trip may be over, the bag is a new thing to sort out.
        if (BAGGAGE.containsMatchIn(all) && (travelling || TRAVEL_WORDS.containsMatchIn(all))) return EventStage.TRAVEL_PROBLEM
        if (TRAVEL_WORDS.containsMatchIn(all) && travelling) {
            when {
                T_CANCELLED.containsMatchIn(all) -> return EventStage.TRAVEL_CANCELLED
                T_BOARDING.containsMatchIn(all) -> return EventStage.BOARDING
                T_GATE.containsMatchIn(all) -> return EventStage.GATE_CHANGED
                T_DELAYED.containsMatchIn(all) -> return EventStage.DELAYED
                T_CHANGED.containsMatchIn(all) -> return EventStage.TRAVEL_CHANGED
                T_CHECK_IN.containsMatchIn(all) -> return EventStage.CHECK_IN_OPEN
                T_BOOKED.containsMatchIn(all) -> return EventStage.TRAVEL_BOOKED
                T_ARRIVED.containsMatchIn(all) -> return EventStage.ARRIVED
                T_DEPARTED.containsMatchIn(all) -> return EventStage.DEPARTED
            }
        }
        // A meal or grocery order. Words of a state only; a menu or an offer never matches (promotions left above).
        if (food) when {
            PROBLEM.containsMatchIn(all) && orderish -> return EventStage.FOOD_PROBLEM
            F_DELIVERED.containsMatchIn(all) && orderish -> return EventStage.FOOD_DELIVERED
            F_ARRIVING.containsMatchIn(all) -> return EventStage.FOOD_ARRIVING
            F_ON_WAY.containsMatchIn(all) && orderish -> return EventStage.FOOD_ON_THE_WAY
            F_PREPARING.containsMatchIn(all) -> return EventStage.FOOD_PREPARING
            F_CONFIRMED.containsMatchIn(all) -> return EventStage.FOOD_CONFIRMED
        }
        // Only a real delivery update (order evidence or a courier), never a shopping app's ad that says "delivered".
        if ((n.category == Category.SHOPPING || n.category == Category.TRAVEL_DELIVERY || type == EventType.DELIVERY) && (s.deliveryUpdate || orderish && (PROBLEM.containsMatchIn(all) || IN_TRANSIT.containsMatchIn(all)))) {
            when {
                PROBLEM.containsMatchIn(all) -> return EventStage.DELIVERY_PROBLEM
                DELIVERED.containsMatchIn(all) -> return EventStage.DELIVERED
                OUT_FOR_DELIVERY.containsMatchIn(all) -> return EventStage.OUT_FOR_DELIVERY
                IN_TRANSIT.containsMatchIn(all) -> return EventStage.IN_TRANSIT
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
            EventKind.RIDE, EventKind.FOOD -> emptySet()            // one active ride / meal order per app at a time
            EventKind.DELIVERY -> setOfNotNull(ORDER_ID.find(all)?.groupValues?.get(1)?.uppercase())
            EventKind.RETURN -> setOfNotNull(ORDER_ID.find(all)?.groupValues?.get(1)?.uppercase(), REQUEST_ID.find(all)?.groupValues?.get(1)?.uppercase())
            EventKind.STAY, EventKind.SERVICE, EventKind.APPLICATION -> setOfNotNull(REQUEST_ID.find(all)?.groupValues?.get(1)?.uppercase())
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
            // Display/bookkeeping only (the amount). Joining is decided by PaymentMatching, never by this id (MIO M-A).
            EventKind.TRANSACTION -> setOfNotNull(TextSignals.extract(n.title, n.text).amountValue?.let { "AMT:$it" })
        }
    }

    private class Open(val kind: EventKind, val pkg: String, val ids: MutableSet<String>, val items: MutableList<RiyoNotification>, val stages: MutableList<EventStage>) {
        val packages: Set<String> get() = items.map { it.packageName }.toSet()
    }

    /** Kinds whose identifiers (order, AWB, PNR, booking, request ids) name one real thing whichever app reports it. */
    private val STRONG_ID_KINDS = setOf(EventKind.FOOD, EventKind.DELIVERY, EventKind.TRAVEL, EventKind.STAY, EventKind.RETURN, EventKind.SERVICE, EventKind.APPLICATION)

    /** How long after an event finished a weaker update is still an echo of it (rides and meals are quickly followed by new ones). */
    private fun echoWindow(kind: EventKind): Long = when (kind) { EventKind.RIDE -> 15 * 60_000L; EventKind.FOOD -> 2 * HOUR; else -> kind.windowMs }

    /** First stages: an update like this starts a new event rather than echoing a finished one. */
    private val OPENING = setOf(EventStage.FOOD_CONFIRMED, EventStage.FOOD_PREPARING, EventStage.ORDER_PLACED, EventStage.RIDE_BOOKED, EventStage.RIDE_ASSIGNED, EventStage.TRAVEL_BOOKED,
        EventStage.STAY_BOOKED, EventStage.RETURN_REQUESTED, EventStage.SERVICE_REQUESTED, EventStage.APP_SUBMITTED, EventStage.MEETING_SCHEDULED, EventStage.PAYMENT_PROCESSING)

    /**
     * Whether [n] may join [t] by source: the same app; for cross-app kinds a *different* app with a
     * shared id; and for kinds with real identifiers, any app reporting the same id (an SMS and the
     * food app both naming order #12345 are one order).
     */
    private fun sameSource(t: Open, n: RiyoNotification, stage: EventStage, ids: Set<String>): Boolean = when {
        // Not used to join TRANSACTION threads any more (MIO M-A): see [transactionThreads]. Kept for the finished-event echo path.
        t.kind.crossApp -> n.packageName !in t.packages && ids.isNotEmpty() && t.ids.any { it in ids } && t.stages.last() == stage
        t.pkg == n.packageName -> true
        t.kind in STRONG_ID_KINDS -> ids.isNotEmpty() && t.ids.any { it in ids }
        else -> false
    }

    /**
     * Remembers [stageOf] and [identifiersOf] per notification object across [link] calls over the same rows. Both are
     * pure functions of the notification, so results are identical; device session 11: re-classifying ~1,600 rows for
     * each of 127 shade items took most of an 8-minute reconnect catch-up.
     */
    class LinkMemo {
        private val stages = java.util.IdentityHashMap<RiyoNotification, Any>()
        private val ids = java.util.IdentityHashMap<RiyoNotification, MutableMap<EventKind, Set<String>>>()
        internal fun stage(n: RiyoNotification): EventStage? = stages.getOrPut(n) { stageOf(n) ?: NO_STAGE } as? EventStage
        internal fun ids(n: RiyoNotification, kind: EventKind): Set<String> = ids.getOrPut(n) { HashMap() }.getOrPut(kind) { identifiersOf(n, kind) }
        private val payments = java.util.IdentityHashMap<RiyoNotification, Any>()
        internal fun payment(n: RiyoNotification): FinancialCandidate? = payments.getOrPut(n) { FinancialCandidates.from(n) ?: NO_STAGE } as? FinancialCandidate
    }
    private val NO_STAGE = Any()

    /**
     * The open payment threads [n] is the same payment as (MIO M-A, owner Q2 A). Every report already in a thread must agree with
     * [n] without conflict, at least one must agree by reference id or by enough identity evidence ([PaymentMatching]), and a
     * report the Mio gate cannot count (no amount, another currency, a conversation) never joins or is joined.
     */
    private fun transactionThreads(open: List<Open>, n: RiyoNotification, stage: EventStage, memo: LinkMemo?): List<Open> {
        fun cand(x: RiyoNotification) = if (memo != null) memo.payment(x) else FinancialCandidates.from(x)
        val me = cand(n)?.takeIf { MioEvidenceGate.validate(it) == null } ?: return emptyList()
        return open.filter { t ->
            t.kind == EventKind.TRANSACTION && t.stages.last() == stage && n.postedAt - t.items.last().postedAt <= EventKind.TRANSACTION.windowMs &&
                run {
                    val others = t.items.map { cand(it) }
                    if (others.any { it == null || MioEvidenceGate.validate(it) != null }) return@run false
                    PaymentMatching.eventRelation(others.map { it!! }, me).kind.let {
                        it == MatchKind.SAME_REFERENCE || it == MatchKind.SAME_LIFECYCLE || it == MatchKind.SAME_SUPPORTED
                    }
                }
        }
    }

    /**
     * Links [items] into threads. Returns every thread, keyed by each member's notification id.
     * Items without a recognised stage are not in the map. [memo] only saves work; it never changes the result.
     */
    private val sharedMemo = ThreadLocal<LinkMemo?>()

    /**
     * 0.57.4: inside [block], every [link] on this thread shares one [LinkMemo], so the planner, Home's live events and the rest
     * read each notification's stage and identifiers once instead of once per pass. The memo only saves work (see [LinkMemo]); the
     * result of every call is exactly the same.
     */
    fun <T> withSharedMemo(block: () -> T): T {
        if (sharedMemo.get() != null) return block()
        sharedMemo.set(LinkMemo())
        try { return block() } finally { sharedMemo.remove() }
    }

    fun link(items: List<RiyoNotification>, memoArg: LinkMemo? = null): Map<Long, EventThread> {
        val memo = memoArg ?: sharedMemo.get()
        val done = mutableListOf<Open>()
        val open = mutableListOf<Open>()
        fun stageFor(n: RiyoNotification) = if (memo != null) memo.stage(n) else stageOf(n)
        fun idsFor(n: RiyoNotification, kind: EventKind) = if (memo != null) memo.ids(n, kind) else identifiersOf(n, kind)
        for (n in items.sortedWith(compareBy<RiyoNotification> { it.postedAt }.thenBy { it.id })) {
            var stage = stageFor(n) ?: continue
            // "Payment successful" from the app whose payment was processing closes that payment.
            if (stage.kind == EventKind.TRANSACTION) {
                val pay = idsFor(n, EventKind.PAYMENT)
                // Master decision 10-23: amount + same app is not enough. Nothing may conflict (merchant, account, reference), the
                // lifecycle must be clear (PaymentMatching.paymentLifecycleClear), and exactly one pending payment must fit.
                val mine = FinancialCandidates.factsOf(n)
                val waiting = open.filter { t -> t.kind == EventKind.PAYMENT && t.pkg == n.packageName && t.stages.last() == EventStage.PAYMENT_PROCESSING &&
                    t.ids.any { it in pay } && n.postedAt - t.items.last().postedAt <= EventKind.PAYMENT.windowMs &&
                    PaymentMatching.paymentLifecycleClear(FinancialCandidates.factsOf(t.items.last()), mine, n.postedAt - t.items.last().postedAt) }.singleOrNull()
                if (waiting != null && P_SUCCESS.containsMatchIn("${n.title}\n${n.text}")) stage = EventStage.PAYMENT_SUCCEEDED
            }
            val kind = stage.kind
            val ids = idsFor(n, kind)
            val candidates = if (kind == EventKind.TRANSACTION) transactionThreads(open, n, stage, memo) else open.filter { t ->
                t.kind == kind && sameSource(t, n, stage, ids) && n.postedAt - t.items.last().postedAt <= kind.windowMs &&
                    (ids.isEmpty() || t.ids.isEmpty() || t.ids.any { it in ids }) &&
                    // A payment never joins a thread of another merchant, account or reference (the amount id alone is not enough).
                    (kind != EventKind.PAYMENT || t.items.none { PaymentMatching.conflict(FinancialCandidates.factsOf(it), FinancialCandidates.factsOf(n)) })
            }
            // Prefer a thread with a shared identifier; without one, join only if there is no ambiguity.
            // A meal order is one at a time: with no ids anywhere, an update from another source (an SMS
            // and the food app) joins the single open meal order.
            // A payment joins only when exactly one open thread is the same fact (two possible matches = the evidence cannot choose).
            val target = if (kind == EventKind.TRANSACTION) candidates.singleOrNull() else candidates.firstOrNull { t -> t.ids.any { it in ids } }
                ?: candidates.singleOrNull()
                ?: if (kind == EventKind.FOOD && ids.isEmpty()) open.singleOrNull { t -> t.kind == kind && t.ids.isEmpty() && n.postedAt - t.items.last().postedAt <= kind.windowMs } else null
            // Never resurrect: a later, weaker update (a late "arriving") of an event that already finished
            // or was cancelled is absorbed by it. Only a first stage ("order confirmed") starts a new one.
            val finished = if (target == null && stage !in OPENING && !stage.terminal && !stage.phase.needsAction)
                done.lastOrNull { t -> t.kind == kind && sameSource(t, n, stage, ids) && n.postedAt - t.items.last().postedAt <= echoWindow(kind) &&
                    (ids.isEmpty() || t.ids.isEmpty() || t.ids.any { it in ids }) } else null
            if (finished != null) {
                finished.items += n
                finished.stages += finished.stages.last()                // the event stays where it ended
                continue
            }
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

    /**
     * Part of an event that has finished (delivered, trip completed, refunded…): it leaves Attention
     * and "Happening now" and stays in History. Never something pinned, safety-critical, or itself a
     * new problem ("delivered to the wrong address"). Cancellations and failures are not finished:
     * the user may need to act. A treatment, like [isSuperseded], not a lifecycle state.
     */
    fun isSettled(n: RiyoNotification, threads: Map<Long, EventThread>): Boolean {
        val t = threads[n.id] ?: return false
        if (!t.isSettled || n.isPinned || AttentionPlanner.isSafetyCritical(n)) return false
        val i = t.items.indexOfFirst { it.id == n.id }
        return i < 0 || !t.stages[i].phase.needsAction
    }

    /**
     * Part of an unfinished event whose evidence is no longer fresh for its stage (a "your food is
     * arriving" from hours ago): out of Attention, like an older update. Never pinned, safety-critical
     * or something that needs action, and never treated as completed.
     */
    fun isStale(n: RiyoNotification, threads: Map<Long, EventThread>, now: Long): Boolean {
        val t = threads[n.id] ?: return false
        if (t.kind == EventKind.TRANSACTION || n.isPinned || AttentionPlanner.isSafetyCritical(n) || t.stage.phase.needsAction) return false
        return EventFreshness.status(t, now) == EventStatus.STALE
    }

    /** Out of Attention because the event moved on or finished. */
    fun isPast(n: RiyoNotification, threads: Map<Long, EventThread>): Boolean = isSuperseded(n, threads) || isSettled(n, threads)
}

/**
 * Where a real-world event stands NOW, separate from its last known stage. A notification is evidence,
 * never proof: an unfinished event whose evidence is older than its stage allows goes STALE, which
 * leaves "Happening now" but is never mistaken for COMPLETED. Derived, never stored.
 */
enum class EventStatus(val label: String) { ACTIVE("In progress"), COMPLETED("Completed"), CANCELLED("Cancelled"), FAILED("Needs a look"), STALE("Went quiet") }

object EventFreshness {
    private const val MIN = 60_000L
    private const val HOUR = 60 * MIN
    private const val DAY = 24 * HOUR

    /**
     * How long the latest evidence keeps an unfinished event current, by its stage. Safety limits, not
     * claims about real delivery times: explicit completion always wins, silence only makes it stale.
     */
    fun freshFor(stage: EventStage): Long = when (stage) {
        EventStage.FOOD_ARRIVING -> 45 * MIN
        EventStage.FOOD_ON_THE_WAY -> 90 * MIN
        EventStage.FOOD_PREPARING, EventStage.FOOD_CONFIRMED -> 3 * HOUR
        EventStage.FOOD_PROBLEM -> 12 * HOUR
        EventStage.RIDE_ARRIVING -> 30 * MIN
        EventStage.RIDE_BOOKED, EventStage.RIDE_ASSIGNED -> HOUR
        EventStage.RIDE_STARTED -> 2 * HOUR
        EventStage.OUT_FOR_DELIVERY -> 12 * HOUR
        EventStage.IN_TRANSIT, EventStage.SHIPPED -> 3 * DAY
        EventStage.ORDER_PLACED -> 7 * DAY
        EventStage.DELIVERY_PROBLEM -> 3 * DAY
        EventStage.BOARDING -> 3 * HOUR
        EventStage.DEPARTED -> 18 * HOUR
        EventStage.GATE_CHANGED, EventStage.DELAYED -> 12 * HOUR
        EventStage.TRAVEL_BOOKED, EventStage.CHECK_IN_OPEN, EventStage.TRAVEL_CHANGED -> 2 * DAY
        EventStage.TRAVEL_PROBLEM -> 3 * DAY
        EventStage.STAY_BOOKED, EventStage.STAY_CHECKED_IN -> 7 * DAY
        EventStage.PAYMENT_PROCESSING, EventStage.PAYMENT_FAILED -> 3 * DAY
        EventStage.RETURN_REQUESTED, EventStage.RETURN_APPROVED, EventStage.RETURN_PICKUP, EventStage.REFUND_PROCESSING, EventStage.REFUND_FAILED -> 10 * DAY
        EventStage.SERVICE_REQUESTED, EventStage.SERVICE_ASSIGNED, EventStage.SERVICE_SCHEDULED -> 7 * DAY
        EventStage.SERVICE_ARRIVING -> 3 * HOUR
        EventStage.SERVICE_IN_PROGRESS -> DAY
        EventStage.APP_SUBMITTED, EventStage.APP_PROCESSING, EventStage.APP_ACTION -> 14 * DAY
        EventStage.MEETING_SCHEDULED, EventStage.MEETING_CHANGED -> 12 * HOUR
        else -> 0L                                                // terminal stages and transactions are never "current"
    }

    fun status(t: EventThread, now: Long): EventStatus = status(t.stage, t.latest.postedAt, now)

    fun status(stage: EventStage, lastEvidenceAt: Long, now: Long): EventStatus = when {
        stage.phase == EventPhase.COMPLETED && stage.terminal -> EventStatus.COMPLETED
        stage.phase == EventPhase.CANCELLED -> EventStatus.CANCELLED
        stage == EventStage.APP_REJECTED -> EventStatus.FAILED
        now - lastEvidenceAt > freshFor(stage) -> EventStatus.STALE
        else -> EventStatus.ACTIVE
    }

    /** The last instant [t] is still current before it goes STALE, or null when it never goes stale by time. */
    fun freshUntil(t: EventThread): Long? = freshFor(t.stage).takeIf { it > 0 }?.let { t.latest.postedAt + it }
}
