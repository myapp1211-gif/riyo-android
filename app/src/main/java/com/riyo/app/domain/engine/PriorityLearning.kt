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
    /** The explicit choices behind it (Invariant 8): 👍, Pin, Not important. */
    val useful: Int = 0,
    val pinned: Int = 0,
    val notUseful: Int = 0,
) {
    /** A fact about what you did, then the question. Never "often" without the numbers behind it. */
    val question: String
        get() {
            val acted = useful + pinned
            val times = if (acted == 1) "1 time" else "$acted times"
            return if (isConversation) "You marked messages in $name useful or pinned them $times. Treat this conversation as important?"
            else "You marked messages from $name useful or pinned them $times. Treat $name as important?"
        }

    /** Provenance and evidence, always shown with the question. */
    val evidence: String get() = "Inferred from your own choices: $useful useful, $pinned pinned, $notUseful not important."

    /** What a Yes creates: a Prioritize rule at this scope. */
    val scope: RuleScope get() = if (isConversation) RuleScope.CONVERSATION else RuleScope.SENDER
}

object PriorityLearning {
    /** Times the user marked someone's messages useful or pinned them (Decision 3: Handled teaches nothing) before Riyo asks. */
    const val MIN_ACTED = 3

    const val ANSWER_NONE = 0
    const val ANSWER_ACCEPTED = 1
    const val ANSWER_DECLINED = 2

    /** Marked useful or pinned repeatedly, and not mostly marked not important. Swipes are not evidence (Decision 2). */
    fun eligible(b: BehaviorSnapshot): Boolean {
        val acted = b.useful + b.pinned
        return acted >= MIN_ACTED && b.notUseful * 3 < acted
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
            if (hasRule) null else PrioritySuggestion(row.packageName, row.appName, row.key, name, isConv,
                row.snapshot.useful, row.snapshot.pinned, row.snapshot.notUseful)
        }
}
