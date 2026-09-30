package com.riyo.app.domain.engine

import com.riyo.app.domain.model.BehaviorSnapshot
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.ExtractedEvent
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import kotlin.math.min
import kotlin.math.roundToInt

/** Everything the engine may consider besides the notification itself. */
data class ScoringContext(
    val rules: List<Rule> = emptyList(),
    val appBehavior: BehaviorSnapshot? = null,
    val senderBehavior: BehaviorSnapshot? = null,
    /** Notifications from the same app in the last hour (burst detection). */
    val recentFromSameApp: Int = 0,
    /** Local hour of day 0..23 when the notification arrived. */
    val hourOfDay: Int = 12,
)

/** One notification, fully understood, ready to be ranked. */
data class ScoringInput(
    val notification: RawNotification,
    val space: Category,
    val signals: TextSignals,
    val event: ExtractedEvent?,
    val context: ScoringContext,
)

data class PriorityResult(
    val score: Int,
    val level: PriorityLevel,
    /** Human-readable, signed contributions, e.g. "+28 Money left your account". */
    val reasons: List<String>,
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

    fun add(points: Int, why: String) {
        if (points == 0) return
        score += points
        reasons += (if (points > 0) "+$points " else "$points ") + why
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

        // OTPs matter for a minute, then never again: keep them visible but out of Attention.
        if (input.signals.isOtp && !input.signals.securityAlert && score > 55) {
            reasons += "Capped: one-time codes expire quickly"
            score = 55
        }

        score = score.coerceIn(0, 100)
        var level = PriorityLevel.fromScore(score)

        // User rules have the final word.
        val n = input.notification
        val rule = input.context.rules
            .filter { it.action != RuleAction.EXCLUDE && it.matches(n.packageName, n.sender, input.space) }
            .maxWithOrNull(compareBy<Rule> { it.specificity }.thenBy { it.createdAt })
        when (rule?.action) {
            RuleAction.MUTE -> {
                score = min(score, 10)
                level = PriorityLevel.NOISE
                reasons += "Muted by your rule: ${rule.label}"
            }
            RuleAction.PRIORITIZE -> {
                if (score < 65) score = 65
                level = PriorityLevel.fromScore(score)
                reasons += "Prioritized by your rule: ${rule.label}"
            }
            else -> Unit
        }
        return PriorityResult(score, level, reasons)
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
        private val LOW_VALUE_SPACES = setOf(Category.SOCIAL, Category.ENTERTAINMENT, Category.SHOPPING, Category.NEWS)
        private const val DAY_MS = 24 * 60 * 60 * 1000L

        // ------------------------------------------------------------ factors

        val Safety = ScoringFactor { i, s ->
            if (i.signals.securityAlert) s.add(40, "Possible security or account alert")
            if (i.signals.urgent && !i.signals.isPromotional) s.add(15, "Urgent wording")
        }

        val Financial = ScoringFactor { i, s ->
            val sig = i.signals
            if (sig.hasMoney && sig.isDebit) {
                s.add(28, "Money left your account (₹${sig.amount})")
                if ((sig.amountValue ?: 0.0) >= LARGE_AMOUNT) s.add(12, "Large amount")
            } else if (sig.hasMoney && sig.isCredit) {
                s.add(10, "Money received (₹${sig.amount})")
            }
            if (sig.isBillOrDue && !sig.isPromotional) s.add(18, "Bill or payment due")
        }

        /** v0.2: uses what the EventExtractor understood, not just words. */
        val Events = ScoringFactor { i, s ->
            val e = i.event ?: return@ScoringFactor
            when (e.type) {
                EventType.UPI_REQUEST -> s.add(22, "Someone is requesting money. Approve only if you expected it")
                EventType.PAYMENT_FAILED -> s.add(15, "A payment failed")
                EventType.AUTOPAY -> s.add(8, "Money will be auto-debited")
                else -> Unit
            }
            val due = e.dueAt
            if (e.type.isDue && due != null && !i.signals.deadlineSoon) {
                val days = (due - i.notification.postedAt) / DAY_MS
                when {
                    due < i.notification.postedAt -> s.add(15, "Overdue")
                    days <= 3 -> s.add(12, "Due within $days day${if (days == 1L) "" else "s"}")
                }
            }
        }

        val TimeSensitivity = ScoringFactor { i, s ->
            val sig = i.signals
            if (sig.deadlineSoon && !sig.isPromotional) s.add(12, "Time-sensitive (today/tomorrow/expiring)")
            if (sig.scheduleChange) s.add(
                if (i.space == Category.TRAVEL_DELIVERY || i.space == Category.CALENDAR || i.space == Category.WORK) 30 else 10,
                "Plans changed (moved, delayed or cancelled)",
            )
            if (sig.deliveryUpdate && !sig.isPromotional) s.add(15, "Delivery or ride update")
        }

        val WorkAndPeople = ScoringFactor { i, s ->
            if (i.signals.workAction && i.space == Category.WORK) s.add(15, "Someone needs something from you at work")
            if (i.space == Category.PERSONAL && i.notification.sender != null) {
                if (i.notification.isGroupConversation) s.add(-8, "Group chat") else s.add(12, "Direct message from a person")
            }
        }

        val Noise = ScoringFactor { i, s ->
            if (i.signals.isPromotional) s.add(-25, "Promotional")
            if (i.signals.socialLowValue) s.add(-12, "Social activity (likes, follows, posts)")
        }

        val Frequency = ScoringFactor { i, s ->
            val n = i.context.recentFromSameApp
            when {
                n >= 10 -> s.add(-12, "App sent $n notifications in the last hour")
                n >= 5 -> s.add(-6, "App is sending many notifications")
            }
        }

        val TimeOfDay = ScoringFactor { i, s ->
            val h = i.context.hourOfDay
            if ((h >= 23 || h < 6) && i.space in LOW_VALUE_SPACES) s.add(-5, "Late-night low-value notification")
        }

        /** Explicit feedback weighs more than implicit opens/dismissals. */
        val LearnedBehavior = ScoringFactor { i, s ->
            i.context.appBehavior?.let { s.add(behaviorAdjustment(it), behaviorReason(it, i.notification.appName)) }
            val sender = i.notification.sender
            if (sender != null) i.context.senderBehavior?.let { s.add(behaviorAdjustment(it), behaviorReason(it, sender)) }
        }

        val DEFAULT_FACTORS: List<ScoringFactor> = listOf(
            Safety, Financial, Events, TimeSensitivity, WorkAndPeople, Noise, Frequency, TimeOfDay, LearnedBehavior,
        )

        /**
         * Confidence-weighted engagement in -15..+15.
         * Needs at least 5 signals before it moves anything, so one stray dismissal
         * never buries an app.
         */
        fun behaviorAdjustment(b: BehaviorSnapshot): Int {
            val positive = b.opened + 3 * b.useful
            val negative = b.dismissed + 3 * b.notUseful
            val total = positive + negative
            if (total < 5) return 0
            val ratio = (positive - negative).toFloat() / total      // -1..1
            val confidence = min(1f, total / 20f)
            return (ratio * 15f * confidence).roundToInt()
        }

        private fun behaviorReason(b: BehaviorSnapshot, who: String): String {
            val adj = behaviorAdjustment(b)
            return if (adj >= 0) "You usually open $who" else "You usually dismiss $who"
        }
    }
}
