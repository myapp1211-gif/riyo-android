package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionLabel
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.CategorySource
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.ShadeReaction
import java.time.ZoneId

/** Per-day counters from the database (numbers only). */
data class DailyStats(
    val day: String,
    val captured: Int,
    val ignoredByPolicy: Int,
    val filteredAtSource: Int,
    val grouped: Int,
    val modeChanges: Int = 0,
    val quietedByMode: Int = 0,
    val surfacedDespiteMode: Int = 0,
    val overridesAfterMode: Int = 0,
)

/** A row worth a human look during validation. Carries no message text on purpose. */
data class Candidate(
    val id: Long,
    val appName: String,
    val space: Category,
    val level: PriorityLevel,
    val eventType: EventType?,
    val why: String,
)

data class ValidationReport(
    // Pipeline
    val stored: Int,
    val ignoredByPolicy: Int,
    val filteredAtSource: Int,
    val grouped: Int,
    val bySpace: Map<Category, Int>,
    val eventsDetected: Int,
    val eventsByType: Map<EventType, Int>,
    // Attention
    val now: Int,
    val today: Int,
    val later: Int,
    val movedToToday: Int,
    // Lifecycle and feedback
    val handled: Int,
    val dismissed: Int,
    val expired: Int,
    /** Of [handled]: inferred because the original notification left the shade (not your ✓). */
    val cleared: Int = 0,
    val thumbsUp: Int,
    val thumbsDown: Int,
    val corrections: Int,
    // Quality
    val falsePositives: List<Candidate>,
    val falseNegatives: List<Candidate>,
    /** Money / security / travel / calendar items ranked below Important: review by hand. */
    val reviewBelowImportant: List<Candidate>,
    // Attention modes (numbers only)
    val currentMode: com.riyo.app.domain.model.AttentionMode = com.riyo.app.domain.model.AttentionMode.NORMAL,
    val modeChanges: Int = 0,
    val quietedByMode: Int = 0,
    val surfacedDespiteMode: Int = 0,
    val overridesAfterMode: Int = 0,
    /** Held back by the current mode right now (would otherwise need attention). */
    val heldNow: Int = 0,
    // 2C V2 (numbers only)
    val byLevel: Map<PriorityLevel, Int> = emptyMap(),
    val senderRules: Int = 0,
    val conversationRules: Int = 0,
    val suggestionsPending: Int = 0,
    val suggestionsAccepted: Int = 0,
    val suggestionsDeclined: Int = 0,
    // Pre-Phase-3 (numbers only)
    val noiseByKind: Map<NoiseKind, Int> = emptyMap(),
    /** Your labels ("this should have been NOW"): how many, how many Riyo agreed with, and the misses by kind. */
    val labelled: Int = 0,
    val labelAgreed: Int = 0,
    val labelMisses: Map<String, Int> = emptyMap(),
)

/** Personalisation counts for Diagnostics (2C V2). No names, no text. */
data class LearningCounts(
    val senderRules: Int = 0,
    val conversationRules: Int = 0,
    val suggestionsPending: Int = 0,
    val suggestionsAccepted: Int = 0,
    val suggestionsDeclined: Int = 0,
) {
    companion object {
        fun of(rules: List<com.riyo.app.domain.model.Rule>, rows: List<LearningRow>): LearningCounts {
            val attention = rules.filter { it.action.affectsPriority }
            return LearningCounts(
                senderRules = attention.count { it.scope == com.riyo.app.domain.model.RuleScope.SENDER },
                conversationRules = attention.count { it.scope == com.riyo.app.domain.model.RuleScope.CONVERSATION },
                suggestionsPending = PriorityLearning.suggestions(rows, rules).size,
                suggestionsAccepted = rows.count { it.answer == PriorityLearning.ANSWER_ACCEPTED },
                suggestionsDeclined = rows.count { it.answer == PriorityLearning.ANSWER_DECLINED },
            )
        }
    }
}

/**
 * Real-device validation, computed on the phone from what Riyo already stores. Measures what
 * Riyo *did*, not how often the phone was checked (Android does not give Riyo that).
 *
 * False-positive candidates: Riyo said "important", the user disagreed (Not important / 👎),
 * or swiped it away in the shade without opening it.
 * False-negative candidates: Riyo kept it below Important, but the user 👍'd it, kept it in
 * Attention, or opened it from the shade within [QUICK_OPEN] of it arriving.
 */
object ValidationMetrics {
    const val QUICK_OPEN = 5 * 60_000L
    private val REVIEW_SPACES = setOf(Category.FINANCE, Category.TRAVEL_DELIVERY, Category.CALENDAR)
    private val REVIEW_EVENTS = setOf(
        EventType.DEBIT, EventType.UPI_REQUEST, EventType.CARD_DUE, EventType.BILL_DUE, EventType.EMI_DUE,
        EventType.AUTOPAY, EventType.PAYMENT_FAILED, EventType.SUSPICIOUS, EventType.TRAVEL_CHANGE, EventType.MEETING_CHANGE,
    )

    fun compute(
        items: List<RiyoNotification>,
        stats: List<DailyStats>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        mode: com.riyo.app.domain.model.ModeContext = com.riyo.app.domain.model.ModeContext.NORMAL,
        learning: LearningCounts = LearningCounts(),
        /** What Home plans with, so NOW / TODAY / LATER are Home's counts. Required: [AttentionInputs.NONE] = none known. */
        inputs: AttentionInputs,
    ): ValidationReport {
        val real = items.filter { !it.isDemo }
        val plan = inputs.plan(real, now, zone, mode)
        val states = real.groupingBy { AttentionLifecycle.effectiveState(it, now) }.eachCount()
        val events = real.mapNotNull { it.event?.type }
        // Accuracy labels are scored against the same plan as NOW / TODAY / LATER above: where Home put the item.
        val placed = AttentionAccuracy.placements(plan)
        val labelled = real.mapNotNull { n -> n.expectedLabel?.let { it to AttentionAccuracy.actualIn(placed, n) } }

        fun candidate(n: RiyoNotification, why: String) = Candidate(n.id, n.appName, n.space, n.level, n.event?.type, why)

        val fp = real.filter { it.level.needsAttention }.mapNotNull { n ->
            when {
                n.state == AttentionState.DISMISSED || n.feedback == -1 -> candidate(n, "You marked it not important")
                n.reaction == ShadeReaction.DISMISSED -> candidate(n, "Swiped away in the shade without opening")
                else -> null
            }
        }
        val fn = real.filter { !it.level.needsAttention }.mapNotNull { n ->
            val quickOpen = n.reaction == ShadeReaction.OPENED && n.reactedAt != null && n.reactedAt - n.postedAt <= QUICK_OPEN
            when {
                n.feedback == 1 -> candidate(n, "You marked it useful")
                n.isPinned -> candidate(n, "You kept it in Attention")
                quickOpen -> candidate(n, "Opened within 5 minutes of arriving")
                else -> null
            }
        }
        val review = real.filter {
            !it.level.needsAttention && !it.isPinned &&
                (it.event?.type in REVIEW_EVENTS || (it.space in REVIEW_SPACES && it.level != PriorityLevel.NOISE))
        }.map { candidate(it, "Ranked ${it.level.label}; check it wasn't important") }

        return ValidationReport(
            stored = real.size,
            ignoredByPolicy = stats.sumOf { it.ignoredByPolicy },
            filteredAtSource = stats.sumOf { it.filteredAtSource },
            grouped = stats.sumOf { it.grouped },
            bySpace = real.groupingBy { it.space }.eachCount(),
            eventsDetected = events.size,
            eventsByType = events.groupingBy { it }.eachCount(),
            now = plan[AttentionBucket.NOW].size,
            today = plan[AttentionBucket.TODAY].size,
            later = plan[AttentionBucket.LATER].size,
            movedToToday = plan.movedToToday,
            handled = states[AttentionState.HANDLED] ?: 0,
            dismissed = states[AttentionState.DISMISSED] ?: 0,
            expired = states[AttentionState.EXPIRED] ?: 0,
            cleared = real.count { AttentionLifecycle.disposition(it) != com.riyo.app.domain.engine.SourceDisposition.NONE },
            thumbsUp = real.count { it.feedback == 1 },
            thumbsDown = real.count { it.feedback == -1 },
            corrections = real.count { it.categorySource == CategorySource.OVERRIDE },
            falsePositives = fp,
            falseNegatives = fn,
            reviewBelowImportant = review,
            currentMode = mode.mode,
            modeChanges = stats.sumOf { it.modeChanges },
            quietedByMode = stats.sumOf { it.quietedByMode },
            surfacedDespiteMode = stats.sumOf { it.surfacedDespiteMode },
            overridesAfterMode = stats.sumOf { it.overridesAfterMode },
            heldNow = plan.heldBack.size,
            byLevel = real.groupingBy { it.level }.eachCount(),
            senderRules = learning.senderRules,
            conversationRules = learning.conversationRules,
            suggestionsPending = learning.suggestionsPending,
            suggestionsAccepted = learning.suggestionsAccepted,
            suggestionsDeclined = learning.suggestionsDeclined,
            noiseByKind = real.filter { it.level.isFiltered && !it.isPinned }.groupingBy { NoiseFingerprint.kindOf(it) }.eachCount(),
            labelled = labelled.size,
            labelAgreed = labelled.count { (expected, actual) -> expected == actual },
            labelMisses = labelled.filter { (e, a) -> e != a }.groupingBy { (e, a) -> "${e.label} → ${a.label}" }.eachCount(),
        )
    }
}

/**
 * The accuracy check: where Riyo put an item, in the same terms as your label.
 *
 * "What Riyo did" means **where Home's plan put this item at report time**: the same [AttentionPlan] (and the same
 * moment) as the report's NOW / TODAY / LATER counts. So everything Home applies applies here: lifecycle (expired,
 * handled, dismissed), the NOW flood guard (moved to TODAY), the mode (held back = QUIET), KNOWN reach, obligation
 * hide/supersede, event supersede/settle, reminders and snoozes.
 *
 * - A plan lead in NOW / TODAY / LATER → that label.
 * - Any other member of a planned attention thread (Home shows it in that thread's card) → the thread's bucket.
 * - Anything else (held back by the mode, not open, filtered, superseded or hidden, snoozed, not in the plan) → QUIET.
 */
object AttentionAccuracy {
    /** Every notification Home's [plan] represents, by id, with the label of the bucket it is shown in. */
    fun placements(plan: AttentionPlan): Map<Long, AttentionLabel> {
        val out = HashMap<Long, AttentionLabel>()
        // Leads first, in NOW → TODAY → LATER order, so a lead's own bucket always wins over any thread membership.
        AttentionBucket.entries.forEach { b -> plan[b].forEach { lead -> out.putIfAbsent(lead.id, labelOf(b)) } }
        AttentionBucket.entries.forEach { b ->
            plan[b].forEach { lead -> plan.attentionThread(lead).members.forEach { m -> out.putIfAbsent(m.id, labelOf(b)) } }
        }
        return out
    }

    /** Where Home's plan put [n] (see the class doc); QUIET when the plan does not show it. */
    fun actualIn(plan: AttentionPlan, n: RiyoNotification): AttentionLabel =
        actualIn(placements(plan), n)

    /** [actualIn] against precomputed [placements], for scoring many labels against one plan. */
    fun actualIn(placed: Map<Long, AttentionLabel>, n: RiyoNotification): AttentionLabel =
        placed[n.id] ?: AttentionLabel.QUIET

    private fun labelOf(b: AttentionBucket): AttentionLabel = when (b) {
        AttentionBucket.NOW -> AttentionLabel.NOW
        AttentionBucket.TODAY -> AttentionLabel.TODAY
        AttentionBucket.LATER -> AttentionLabel.LATER
    }
}
