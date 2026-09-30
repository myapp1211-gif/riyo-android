package com.riyo.app.domain.engine

import com.riyo.app.domain.model.BehaviorSnapshot
import com.riyo.app.domain.model.Conversation
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleScope

/** One learning row as the suggester sees it: who, how the user treated them, and any past answer. */
data class LearningRow(
    val packageName: String,
    val appName: String,
    /** A person's name, or `conv:<name>` for a group conversation. Never "" (apps are not suggested). */
    val key: String,
    val snapshot: BehaviorSnapshot,
    /** 0 = never asked, 1 = accepted, 2 = declined. */
    val answer: Int = 0,
)

/**
 * "You often act on messages from Sales Team. Treat this conversation as important?"
 * Only a Yes creates a rule; No is remembered and the question is not asked again.
 */
data class PrioritySuggestion(
    val packageName: String,
    val appName: String,
    val key: String,
    /** Display name: the person, or the conversation. */
    val name: String,
    val isConversation: Boolean,
) {
    val question: String
        get() = if (isConversation) "You often act on messages in $name. Treat this conversation as important?"
        else "You often act on messages from $name. Treat $name as important?"

    /** What a Yes creates: a Prioritize rule at this scope. */
    val scope: RuleScope get() = if (isConversation) RuleScope.CONVERSATION else RuleScope.SENDER
}

object PriorityLearning {
    /** Times the user has acted on (✓ Handled or 👍) someone's messages before Riyo asks. */
    const val MIN_ACTED = 3

    const val ANSWER_NONE = 0
    const val ANSWER_ACCEPTED = 1
    const val ANSWER_DECLINED = 2

    /** Acted on repeatedly, and not mostly swiped away or marked not important. */
    fun eligible(b: BehaviorSnapshot): Boolean {
        val acted = b.handled + b.useful
        return acted >= MIN_ACTED && b.notUseful * 3 < acted && b.dismissed <= acted * 2
    }

    fun nameOf(key: String): String = key.removePrefix(Conversation.BEHAVIOR_PREFIX)

    fun suggestions(rows: List<LearningRow>, rules: List<Rule>): List<PrioritySuggestion> = rows
        .filter { it.key.isNotEmpty() && it.answer == ANSWER_NONE && eligible(it.snapshot) }
        .mapNotNull { row ->
            val isConv = row.key.startsWith(Conversation.BEHAVIOR_PREFIX)
            val name = nameOf(row.key)
            val scope = if (isConv) RuleScope.CONVERSATION else RuleScope.SENDER
            // The user already said something about this person or conversation: don't ask.
            val hasRule = rules.any {
                it.action.affectsPriority && it.scope == scope && it.packageName == row.packageName && it.sender.equals(name, ignoreCase = true)
            }
            if (hasRule) null else PrioritySuggestion(row.packageName, row.appName, row.key, name, isConv)
        }
}
