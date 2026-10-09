package com.riyo.app.domain.engine

import com.riyo.app.domain.model.BehaviorSnapshot
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.ExtractedEvent
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import com.riyo.app.domain.model.conversation
import kotlin.math.min
import kotlin.math.roundToInt

/** Everything the engine may consider besides the notification itself. */
data class ScoringContext(
    val rules: List<Rule> = emptyList(),
    val appBehavior: BehaviorSnapshot? = null,
    val senderBehavior: BehaviorSnapshot? = null,
    /** How the user treats this group conversation (2C V2); null for direct chats and non-chats. */
    val conversationBehavior: BehaviorSnapshot? = null,
    /** Notifications from the same app in the last hour (burst detection). */
    val recentFromSameApp: Int = 0,
    /** Local hour of day 0..23 when the notification arrived. */
    val hourOfDay: Int = 12,
    /** Custom Space ids that may receive items (enabled, not deleted). */
    val activeCustomSpaces: Set<String> = emptySet(),
    /** ISO day of week 1 (Mon)..7 (Sun) when it arrived; null = unknown (time-of-day treatment off). */
    val dayOfWeek: Int? = null,
    /** Earlier notifications from this app with the same wording pattern in the last 14 days. */
    val templateRepeats: Int = 0,
    /** Whether the user ever acted on that pattern (opened, ✓, 👍, pinned). */
    val templateEngaged: Boolean = false,
    /** The sender is a saved contact; null = unknown (contacts setting off, or no sender). */
    val senderIsContact: Boolean? = null,
    /** DIO V1 (E4): the user's local profile name, for "@<name>" mentions in groups; null or blank = no name match. */
    val profileName: String? = null,
)

/** One notification, fully understood, ready to be ranked. */
data class ScoringInput(
    val notification: RawNotification,
    /** Scoring category: what Riyo understands the item to be (drives the base score and factors). */
    val space: Category,
    val signals: TextSignals,
    val event: ExtractedEvent?,
    val context: ScoringContext,
    /** Effective Space id (default name or custom id): what Space-scoped user rules match against. */
    val spaceId: String = space.name,
)

data class PriorityResult(
    val score: Int,
    val level: PriorityLevel,
    /** Human-readable, signed contributions, e.g. "+28 Money left your account" (Details view only). */
    val reasons: List<String>,
    /** Structured codes behind the score; the user-facing explanation is built from these. */
    val codes: Set<Reason> = emptySet(),
)

/**
 * Seam for a future ML/LLM ranker. The contract: deterministic, explainable output, and
 * user rules always applied last so the user stays in control of any model.
 */
interface PriorityEngine {
    fun score(input: ScoringInput): PriorityResult

    /** v0.1 call shape, kept for compatibility (no event information). */
    fun score(notification: RawNotification, category: Category, signals: TextSignals, context: ScoringContext): PriorityResult =
        score(ScoringInput(notification, category, signals, null, context))
}

/** Running total plus the explanation of how it was reached. */
class ScoreSheet(initial: Int, initialReason: String) {
    var score: Int = initial
        internal set
    val reasons: MutableList<String> = mutableListOf(initialReason)
    val codes: MutableSet<Reason> = mutableSetOf()

    fun add(points: Int, why: String, code: Reason? = null) {
        if (points == 0) return
        score += points
        reasons += (if (points > 0) "+$points " else "$points ") + why
        code?.let { codes += it }
    }
}

/**
 * One independent, explainable consideration. Factors can be added, removed, re-weighted
 * or replaced by a learned model one at a time without touching the others.
 */
fun interface ScoringFactor {
    fun apply(input: ScoringInput, sheet: ScoreSheet)
}

/**
 * v0.2 ranker: an additive score in 0..100 built from [ScoringFactor]s, then two
 * post-steps: an OTP cap and user rules (which always have the final word).
 *
 * This is a transparent rules engine, not AI. It is tuned on synthetic examples and
 * will be wrong sometimes; the UI shows every reason so the user can see why.
 */
class RuleBasedPriorityEngine(
    private val factors: List<ScoringFactor> = DEFAULT_FACTORS,
) : PriorityEngine {

    override fun score(input: ScoringInput): PriorityResult {
        val base = BASE[input.space] ?: 20
        val sheet = ScoreSheet(base, "$base base for ${input.space.shortLabel}")
        factors.forEach { it.apply(input, sheet) }

        var score = sheet.score
        val reasons = sheet.reasons
        val codes = sheet.codes

        // OTPs matter for a minute, then never again: keep them visible but out of Attention.
        if (input.signals.isOtp && !input.signals.securityAlert && score > 55) {
            reasons += "Capped: one-time codes expire quickly"
            codes += Reason.OTP_CAP
            score = 55
        }

        score = score.coerceIn(0, 100)
        var level = PriorityLevel.fromScore(score)

        // User rules have the final word. The most specific one applies:
        // conversation > sender > app+Space > app > Space. A rule sets the *default*; the message's
        // meaning still counts inside it (see the table in docs/PHASE_2C_V2_PLAN.md).
        val n = input.notification
        val sig = input.signals
        val rule = input.context.rules
            .filter { it.action.affectsPriority && it.matches(n.packageName, n.sender, input.space, input.spaceId, n.conversation?.name) }
            .maxWithOrNull(compareBy<Rule> { it.specificity }.thenBy { it.createdAt })
        when (rule?.action) {
            RuleAction.MUTE -> {
                score = min(score, 10)
                level = PriorityLevel.NOISE
                reasons += "Muted by your rule: ${rule.label}"
                codes += Reason.RULE_MUTE
            }
            RuleAction.PRIORITIZE -> when {
                // A prioritized app's marketing is still marketing.
                sig.isPromotional && !isSafetyCritical(input) -> reasons += "Not lifted by your rule (${rule.label}): promotion"
                // "Good morning team" from a prioritized group (or app) is useful to see, not something to
                // act on. A prioritized *person* is different: even "hi" from Mom is surfaced.
                (sig.smallTalk || sig.routineInfo) && rule.scope != RuleScope.SENDER -> {
                    score = score.coerceAtLeast(40)
                    level = PriorityLevel.fromScore(score)
                    reasons += "Your rule (${rule.label}), but nothing here to act on"
                    codes += Reason.RULE_PRIORITIZE
                    codes += priorityScopeCode(rule)
                }
                else -> {
                    if (score < 65) score = 65
                    level = PriorityLevel.fromScore(score)
                    reasons += "Prioritized by your rule: ${rule.label}"
                    codes += Reason.RULE_PRIORITIZE
                    codes += priorityScopeCode(rule)
                }
            }
            RuleAction.QUIET -> if (isMeaningful(input)) {
                reasons += "Came through your Quiet setting (${rule.label}): it carries a real event"
                codes += Reason.THROUGH_QUIET
            } else {
                score = min(score, 30)
                level = PriorityLevel.fromScore(score)
                reasons += "Kept low by your Quiet setting: ${rule.label}"
                codes += Reason.RULE_QUIET
            }
            else -> Unit   // NORMAL (or none): Riyo's own reading stands
        }
        // DIO V1: the user's "Not a person" correction (sender scope) is recorded as a code and read by Senders.kind.
        // It never moves the score.
        if (input.context.rules.any { it.action == RuleAction.NOT_A_PERSON && it.scope == RuleScope.SENDER && it.matches(n.packageName, n.sender, input.space, input.spaceId, n.conversation?.name) }) {
            codes += Reason.NOT_A_PERSON
        }

        // Safety floor: learning, modes, app mutes and Space mutes must never bury a possible fraud,
        // a failed payment or an account-security alert. Only muting that exact sender can.
        if (isSafetyCritical(input) && level.ordinal > PriorityLevel.IMPORTANT.ordinal && rule?.let {
                it.action == RuleAction.MUTE && it.scope == com.riyo.app.domain.model.RuleScope.SENDER
            } != true
        ) {
            score = score.coerceAtLeast(SAFETY_FLOOR)
            level = PriorityLevel.fromScore(score)
            reasons += "Kept visible: this may affect your money or account"
            codes += Reason.SAFETY_FLOOR
        }
        return PriorityResult(score, level, reasons, codes.toSet())
    }

    private fun isSafetyCritical(i: ScoringInput): Boolean =
        i.event?.type == EventType.SUSPICIOUS || i.event?.type == EventType.PAYMENT_FAILED ||
            (i.signals.securityAlert && !i.signals.isPromotional)

    private fun priorityScopeCode(rule: Rule): Reason? = when (rule.scope) {
        RuleScope.CONVERSATION -> Reason.PRIORITY_CONVERSATION
        RuleScope.SENDER -> Reason.PRIORITY_SENDER
        RuleScope.APP -> Reason.PRIORITY_APP
        else -> null
    }

    private operator fun MutableSet<Reason>.plusAssign(r: Reason?) { if (r != null) add(r) }

    /**
     * Carries something real enough to get past a Quiet default: an event (not a plain chat
     * message or a one-time code), urgency, a plan change, a deadline, or a driver on the way.
     */
    private fun isMeaningful(i: ScoringInput): Boolean {
        val s = i.signals
        if (s.isPromotional || s.smallTalk || s.contentHidden) return false
        val eventType = i.event?.type
        return (eventType != null && eventType != EventType.MESSAGE && eventType != EventType.OTP) || s.urgent || s.scheduleChange || s.securityAlert ||
            s.deadlineSoon || s.rideStage != RideStage.NONE
    }

    companion object {
        val BASE: Map<Category, Int> = mapOf(
            Category.FINANCE to 40,
            Category.WORK to 35,
            Category.PERSONAL to 38,
            Category.CALENDAR to 42,
            Category.TRAVEL_DELIVERY to 32,
            Category.NEWS to 22,
            Category.SHOPPING to 18,
            Category.SOCIAL to 20,
            Category.ENTERTAINMENT to 12,
            Category.OTHER to 25,
        )
        const val LARGE_AMOUNT = 10_000.0
        /** Lowest score a safety-critical item can have (IMPORTANT). */
        const val SAFETY_FLOOR = 65
        private val LOW_VALUE_SPACES = setOf(Category.SOCIAL, Category.ENTERTAINMENT, Category.SHOPPING, Category.NEWS)
        private const val DAY_MS = 24 * 60 * 60 * 1000L

        // ------------------------------------------------------------ factors

        /** Points for urgent wording; `RelayPolicy.urgencyWasDecisive` (DIO V1, U-a) reads the same constant. */
        const val URGENT_POINTS = 15

        val Safety = ScoringFactor { i, s ->
            if (i.signals.securityAlert) s.add(40, "Possible security or account alert", Reason.SECURITY_ALERT)
            if (i.signals.urgent && !i.signals.isPromotional) s.add(URGENT_POINTS, "Urgent wording", Reason.URGENT_WORDING)
        }

        val Financial = ScoringFactor { i, s ->
            val sig = i.signals
            if (sig.hasMoney && sig.isDebit) {
                s.add(28, "Money left your account (₹${sig.amount})", Reason.MONEY_OUT)
                if ((sig.amountValue ?: 0.0) >= LARGE_AMOUNT) s.add(12, "Large amount", Reason.LARGE_AMOUNT)
            } else if (sig.hasMoney && sig.isCredit) {
                s.add(10, "Money received (₹${sig.amount})", Reason.MONEY_IN)
            }
            if (sig.isBillOrDue && !sig.isPromotional) s.add(18, "Bill or payment due", Reason.BILL_DUE)
        }

        /** v0.2: uses what the EventExtractor understood, not just words. */
        val Events = ScoringFactor { i, s ->
            val e = i.event ?: return@ScoringFactor
            when (e.type) {
                EventType.UPI_REQUEST -> s.add(22, "Someone is requesting money. Approve only if you expected it", Reason.UPI_REQUEST)
                EventType.PAYMENT_FAILED -> s.add(15, "A payment failed", Reason.PAYMENT_FAILED)
                EventType.AUTOPAY -> s.add(8, "Money will be auto-debited", Reason.AUTOPAY)
                else -> Unit
            }
            val due = e.dueAt
            if (e.type.isDue && due != null && !i.signals.deadlineSoon) {
                val days = (due - i.notification.postedAt) / DAY_MS
                when {
                    due < i.notification.postedAt -> s.add(15, "Overdue", Reason.OVERDUE)
                    days <= 3 -> s.add(12, "Due within $days day${if (days == 1L) "" else "s"}", Reason.DUE_SOON)
                }
            }
        }

        /** A group chat whose name reads as work, outside the Work Space (WhatsApp "Sales Team"). */
        private fun workConversation(i: ScoringInput): Boolean =
            i.space != Category.WORK && i.notification.conversation?.isWork == true

        val TimeSensitivity = ScoringFactor { i, s ->
            val sig = i.signals
            if (sig.deadlineSoon && !sig.isPromotional) s.add(12, "Time-sensitive (today/tomorrow/expiring)", Reason.TIME_SENSITIVE)
            // A moved flight, meeting or exam matters; a moved cricket match matters less.
            if (sig.scheduleChange) s.add(
                if (i.space == Category.TRAVEL_DELIVERY || i.space == Category.CALENDAR || i.space == Category.WORK ||
                    workConversation(i) || sig.occasion) 30 else 10,
                "Plans changed (moved, delayed or cancelled)", Reason.PLANS_CHANGED,
            )
            if (sig.deliveryUpdate && !sig.isPromotional) s.add(15, "Delivery or ride update", Reason.DELIVERY)
        }

        /** Where a ride is: booked (useful) → driver assigned (important) → arriving (now) → completed (useful). */
        val Rides = ScoringFactor { i, s ->
            if (i.space != Category.TRAVEL_DELIVERY || i.signals.isPromotional) return@ScoringFactor
            when (i.signals.rideStage) {
                RideStage.BOOKED -> s.add(10, "Ride booked", Reason.RIDE_UPDATE)
                RideStage.ASSIGNED -> s.add(15, "Your driver has been assigned", Reason.RIDE_ASSIGNED)
                RideStage.ARRIVING -> s.add(20, "Your driver is arriving", Reason.RIDE_ARRIVING)
                RideStage.STARTED -> s.add(5, "Trip in progress", Reason.RIDE_UPDATE)
                RideStage.COMPLETED -> s.add(8, "Ride completed", Reason.RIDE_UPDATE)
                RideStage.NONE -> Unit
            }
        }

        val WorkAndPeople = ScoringFactor { i, s ->
            val work = workConversation(i)
            if (i.signals.workAction && (i.space == Category.WORK || work)) s.add(15, "Someone needs something from you at work", Reason.WORK_REQUEST)
            if (i.space == Category.PERSONAL && i.notification.sender != null) {
                when {
                    // Groups are not low priority by default: a work group reads as work.
                    work -> s.add(10, "Work conversation", Reason.WORK_CONVERSATION)
                    i.notification.isGroupConversation -> s.add(-8, "Group chat", Reason.GROUP_CHAT)
                    else -> s.add(12, "Direct message from a person", Reason.DIRECT_MESSAGE)
                }
            } else if (work) {
                s.add(10, "Work conversation", Reason.WORK_CONVERSATION)
            }
            // Recorded for the explanation only (no points): the rule step reads the signals.
            if (i.signals.smallTalk) s.codes += Reason.SMALL_TALK
            if (i.signals.routineInfo) s.codes += Reason.ROUTINE_INFO
            // DIO V1 (DD-2): E1 reach-out ask in a direct chat, E4 mention in a group. Signals only, no points: whether they
            // may reach the user is decided by the planner and the relay (KNOWN sender, mode, once per instance).
            val conv = i.notification.conversation
            if (conv != null && !conv.isGroup && i.signals.reachOutAsk) s.codes += Reason.REACH_OUT_ASK
            if (conv != null && conv.isGroup && Mentions.matches(i.notification.text, i.context.profileName)) s.codes += Reason.MENTIONED_YOU
        }

        val Noise = ScoringFactor { i, s ->
            if (i.signals.isPromotional) s.add(-25, "Promotional", Reason.PROMOTIONAL)
            if (i.signals.socialLowValue) s.add(-12, "Social activity (likes, follows, posts)", Reason.SOCIAL_ACTIVITY)
        }

        val Frequency = ScoringFactor { i, s ->
            val n = i.context.recentFromSameApp
            when {
                n >= 10 -> s.add(-12, "App sent $n notifications in the last hour", Reason.BURST)
                n >= 5 -> s.add(-6, "App is sending many notifications", Reason.BURST)
            }
        }

        val TimeOfDay = ScoringFactor { i, s ->
            val h = i.context.hourOfDay
            if ((h >= 23 || h < 6) && i.space in LOW_VALUE_SPACES) s.add(-5, "Late-night low-value notification", Reason.LATE_NIGHT)
        }

        /** Explicit feedback weighs more than implicit opens/dismissals. */
        val LearnedBehavior = ScoringFactor { i, s ->
            i.context.appBehavior?.let { s.add(behaviorAdjustment(it), behaviorReason(it, i.notification.appName), learnedCode(it)) }
            val sender = i.notification.sender
            if (sender != null) i.context.senderBehavior?.let { s.add(behaviorAdjustment(it), behaviorReason(it, sender), learnedCode(it)) }
            val conv = i.notification.conversation?.takeIf { it.isGroup }
            if (conv != null) i.context.conversationBehavior?.let { s.add(behaviorAdjustment(it), behaviorReason(it, conv.name), learnedCode(it)) }
        }

        /**
         * A light sense of the working day. Only when the day is known, never stronger than a rule
         * (rules apply after factors), and never for anything urgent or time-sensitive.
         */
        val WorkHours = ScoringFactor { i, s ->
            val day = i.context.dayOfWeek ?: return@ScoringFactor
            val work = i.space == Category.WORK || workConversation(i)
            if (!work) return@ScoringFactor
            val h = i.context.hourOfDay
            val workHours = day in 1..5 && h in 9..18
            val sig = i.signals
            when {
                workHours -> s.add(5, "During work hours", Reason.WORK_HOURS)
                !sig.urgent && !sig.deadlineSoon && !sig.scheduleChange && !sig.securityAlert ->
                    s.add(-5, "Routine work outside work hours", Reason.OFF_HOURS)
            }
        }

        /**
         * Noise fingerprinting: the same wording keeps arriving from one app ("Your daily summary is
         * ready") and the user never acts on it. Only that pattern is lowered, never the whole app,
         * and never anything carrying an event, urgency or a safety signal.
         */
        val RepeatedTemplate = ScoringFactor { i, s ->
            val c = i.context
            val sig = i.signals
            if (c.templateRepeats >= NoiseFingerprint.REPEATS && !c.templateEngaged && i.event == null &&
                !sig.urgent && !sig.securityAlert && !sig.deadlineSoon && !sig.scheduleChange
            ) s.add(-10, "Repeats ${c.templateRepeats} times and you haven't acted on it in the last 2 weeks", Reason.REPEATED_TEMPLATE)
        }

        /** Optional (contacts setting on): a direct message from a saved contact matters a little more. */
        val Contacts = ScoringFactor { i, s ->
            if (i.context.senderIsContact == true) {
                if (i.notification.conversation?.isGroup != true) s.add(8, "From a saved contact", Reason.KNOWN_CONTACT)
                // DIO V1 (DD-3): in a group, the member who wrote is a saved contact. Recorded for KNOWN, no points.
                else s.codes += Reason.KNOWN_CONTACT
            }
        }

        val DEFAULT_FACTORS: List<ScoringFactor> = listOf(
            Safety, Financial, Events, TimeSensitivity, Rides, WorkAndPeople, Noise, Frequency, TimeOfDay, WorkHours,
            RepeatedTemplate, Contacts, LearnedBehavior,
        )

        /**
         * Confidence-weighted engagement in -15..+15.
         * Needs at least 5 signals before it moves anything, so one stray dismissal
         * never buries an app.
         */
        fun behaviorAdjustment(b: BehaviorSnapshot): Int {
            // Contract v4 Decision 3: 👍 +3, Pin +2, Not important −3, a tap +0.5. Handled and swipes teach nothing.
            val positive = 0.5f * b.opened + 3f * b.useful + 2f * b.pinned
            val negative = 3f * b.notUseful
            val signals = b.opened + b.useful + b.pinned + b.notUseful
            if (signals < 5) return 0
            val ratio = (positive - negative) / (positive + negative)      // -1..1
            val confidence = min(1f, signals / 20f)
            return (ratio * 15f * confidence).roundToInt()
        }

        private fun learnedCode(b: BehaviorSnapshot) = if (behaviorAdjustment(b) >= 0) Reason.LEARNED_UP else Reason.LEARNED_DOWN

        private fun behaviorReason(b: BehaviorSnapshot, who: String): String {
            val adj = behaviorAdjustment(b)
            return if (adj >= 0) "You usually open or mark useful $who" else "You often mark $who not important"
        }
    }
}
