package com.riyo.app.domain.engine

import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.ExtractedEvent
import com.riyo.app.domain.model.RawNotification

data class ProcessedNotification(
    val raw: RawNotification,
    val signals: TextSignals,
    /** What the global classifier said (the system layer). */
    val classification: Classification,
    val event: ExtractedEvent?,
    val priority: PriorityResult,
    /** The effective Space after the user's personal Space rules (see [SpaceResolver]). */
    val space: SpaceResolution = SpaceResolution(classification.category, com.riyo.app.domain.model.CategorySource.SYSTEM),
)

/**
 * Notification → Understand (signals) → Categorize (system Space) → Personal Space → Identify event
 * → Prioritize. The classifier is never changed by the user; personal rules are applied on top.
 */
class NotificationProcessor(
    private val classifier: NotificationClassifier = RuleBasedClassifier(),
    private val extractor: EventExtractor = RuleBasedEventExtractor(),
    private val engine: PriorityEngine = RuleBasedPriorityEngine(),
) {
    fun process(raw: RawNotification, context: ScoringContext): ProcessedNotification {
        val signals = TextSignals.extract(raw.title, raw.text)
        val classification = classifier.classify(raw, signals)
        val space = SpaceResolver.resolveId(
            classification.category, raw.packageName, raw.sender, context.rules, activeCustom = context.activeCustomSpaces,
        )
        val extracted = extractor.extract(raw, space.space, signals)
        val scored = engine.score(ScoringInput(raw, space.space, signals, extracted, context, space.spaceId))
        // Contract v4 Decision 4: a promotion creates no event and no instance, and never escalates (the safety floor still wins).
        val promo = com.riyo.app.domain.model.Reason.PROMOTIONAL in scored.codes && com.riyo.app.domain.model.Reason.SAFETY_FLOOR !in scored.codes
        val event = if (promo) null else extracted
        val priority = if (promo && scored.level.needsAttention) scored.copy(level = com.riyo.app.domain.model.PriorityLevel.NORMAL) else scored
        return ProcessedNotification(raw, signals, classification, event, priority, space)
    }

    /** Re-read the event for an already-classified notification (used for backfill). */
    fun extractEvent(raw: RawNotification, space: Category): ExtractedEvent? =
        extractor.extract(raw, space, TextSignals.extract(raw.title, raw.text))

    /** Re-rank without re-classifying (used after the user changes rules or gives feedback). */
    fun rescore(raw: RawNotification, space: Category, context: ScoringContext, spaceId: String = space.name): PriorityResult {
        val signals = TextSignals.extract(raw.title, raw.text)
        val event = extractor.extract(raw, space, signals)
        val scored = engine.score(ScoringInput(raw, space, signals, event, context, spaceId))
        val promo = com.riyo.app.domain.model.Reason.PROMOTIONAL in scored.codes && com.riyo.app.domain.model.Reason.SAFETY_FLOOR !in scored.codes
        return if (promo && scored.level.needsAttention) scored.copy(level = com.riyo.app.domain.model.PriorityLevel.NORMAL) else scored
    }
}
