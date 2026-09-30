package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.Explainer
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.RuleBasedEventExtractor
import com.riyo.app.domain.engine.ScoringContext
import com.riyo.app.domain.model.BehaviorSnapshot
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope

/**
 * Phase 2C V2 test helper: runs synthetic notifications through the real pipeline (signals →
 * classifier → event → priority) and returns what the UI would show. Synthetic content only.
 */
object Msg {
    const val WHATSAPP = "com.whatsapp"
    const val UBER = "com.ubercab"
    private val processor = NotificationProcessor(extractor = RuleBasedEventExtractor(zone))
    private var n = 0L

    fun whatsapp(title: String, text: String, sender: String? = title, group: Boolean = false) =
        RawNotification("w${n++}", WHATSAPP, "WhatsApp", title, text, sender = sender, isGroupConversation = group,
            androidCategory = "msg", postedAt = now - 5 * Fixtures.MIN)

    /** A group message: the listener puts the conversation title in `title` and the person in `sender`. */
    fun group(conversation: String, text: String, from: String = "Ravi") = whatsapp(conversation, text, sender = from, group = true)

    fun uber(title: String, text: String = "") =
        RawNotification("u${n++}", UBER, "Uber", title, text, postedAt = now - 2 * Fixtures.MIN)

    fun app(pkg: String, appName: String, title: String, text: String, minutesAgo: Long = 5) =
        RawNotification("a${n++}", pkg, appName, title, text, postedAt = now - minutesAgo * Fixtures.MIN)

    fun run(
        raw: RawNotification,
        rules: List<Rule> = emptyList(),
        sender: BehaviorSnapshot? = null,
        conversation: BehaviorSnapshot? = null,
        app: BehaviorSnapshot? = null,
        hour: Int = 10,
        day: Int? = null,
        repeats: Int = 0,
        engaged: Boolean = false,
        contact: Boolean? = null,
    ): RiyoNotification {
        val p = processor.process(raw, ScoringContext(rules = rules, appBehavior = app, senderBehavior = sender, conversationBehavior = conversation,
            hourOfDay = hour, dayOfWeek = day, templateRepeats = repeats, templateEngaged = engaged, senderIsContact = contact))
        return RiyoNotification(
            id = n++, key = raw.key, packageName = raw.packageName, appName = raw.appName, title = raw.title, text = raw.text,
            sender = raw.sender, postedAt = raw.postedAt, category = p.space.space, score = p.priority.score, level = p.priority.level,
            reasons = p.priority.reasons, isRead = false, isPinned = false, feedback = 0, isDemo = false, event = p.event,
            reasonCodes = p.priority.codes, systemCategory = p.classification.category, isGroupConversation = raw.isGroupConversation,
        )
    }

    fun level(raw: RawNotification, rules: List<Rule> = emptyList()): PriorityLevel = run(raw, rules).level

    /** Where it lands in Attention, or null if it is not in Attention at all. */
    fun bucket(item: RiyoNotification): AttentionBucket? =
        AttentionPlanner.planWithGuard(listOf(item), now, zone).buckets.entries.firstOrNull { item in it.value }?.key

    fun why(item: RiyoNotification): List<String> = Explainer.explain(item, now, zone).because

    fun rule(scope: RuleScope, action: RuleAction, pkg: String = WHATSAPP, who: String? = null, at: Long = 1) =
        Rule(scope = scope, action = action, packageName = pkg, sender = who, label = who ?: pkg, createdAt = at)

    fun prioritizePerson(name: String, pkg: String = WHATSAPP) = rule(RuleScope.SENDER, RuleAction.PRIORITIZE, pkg, name)
    fun conversationRule(name: String, action: RuleAction, pkg: String = WHATSAPP) = rule(RuleScope.CONVERSATION, action, pkg, name)
    fun appRule(action: RuleAction, pkg: String) = rule(RuleScope.APP, action, pkg)
}
