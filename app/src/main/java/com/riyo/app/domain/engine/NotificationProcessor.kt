package com.riyo.app.domain.engine

import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.ExtractedEvent
import com.riyo.app.domain.model.RawNotification

data class ProcessedNotification(
    val raw: RawNotification,
    val signals: TextSignals,
    val classification: Classification,
    val event: ExtractedEvent?,
    val priority: PriorityResult,
)

/**
 * Notification → Understand (signals) → Categorize (Space) → Identify event → Prioritize.
 * Later roadmap stages (extract task → schedule → remind) plug in after this.
 */
class NotificationProcessor(
    private val classifier: NotificationClassifier = RuleBasedClassifier(),
    private val extractor: EventExtractor = RuleBasedEventExtractor(),
    private val engine: PriorityEngine = RuleBasedPriorityEngine(),
) {
    fun process(raw: RawNotification, context: ScoringContext): ProcessedNotification {
        val signals = TextSignals.extract(raw.title, raw.text)
        val classification = classifier.classify(raw, signals)
        val event = extractor.extract(raw, classification.category, signals)
        val priority = engine.score(ScoringInput(raw, classification.category, signals, event, context))
        return ProcessedNotification(raw, signals, classification, event, priority)
    }

    /** Re-read the event for an already-classified notification (used for backfill). */
    fun extractEvent(raw: RawNotification, space: Category): ExtractedEvent? =
        extractor.extract(raw, space, TextSignals.extract(raw.title, raw.text))

    /** Re-rank without re-classifying (used after the user changes rules or gives feedback). */
    fun rescore(raw: RawNotification, space: Category, context: ScoringContext): PriorityResult {
        val signals = TextSignals.extract(raw.title, raw.text)
        val event = extractor.extract(raw, space, signals)
        return engine.score(ScoringInput(raw, space, signals, event, context))
    }
}
