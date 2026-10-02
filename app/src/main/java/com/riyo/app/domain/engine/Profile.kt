package com.riyo.app.domain.engine

import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope

/**
 * "Your attention profile": what you have told Riyo, at a glance. Control and transparency, not
 * vanity statistics: every number is something you set (or were asked about), never notification volume.
 */
data class AttentionProfile(
    val importantPeople: Int,
    val importantConversations: Int,
    val priorityApps: Int,
    val quietApps: Int,
    val ignoredApps: Int,
    val rulesCreated: Int,
    val learningSuggestions: Int,
) {
    /** Nothing personalised yet: worth a gentle "tell Riyo who matters". */
    val isEmpty: Boolean get() = importantPeople + importantConversations + priorityApps == 0

    companion object {
        fun of(rules: List<Rule>, pendingSuggestions: Int): AttentionProfile {
            fun count(scope: RuleScope, action: RuleAction) = rules.count { it.scope == scope && it.action == action }
            return AttentionProfile(
                importantPeople = count(RuleScope.SENDER, RuleAction.PRIORITIZE),
                importantConversations = count(RuleScope.CONVERSATION, RuleAction.PRIORITIZE),
                priorityApps = count(RuleScope.APP, RuleAction.PRIORITIZE),
                quietApps = count(RuleScope.APP, RuleAction.QUIET),
                ignoredApps = count(RuleScope.APP, RuleAction.MUTE),
                rulesCreated = rules.size,
                learningSuggestions = pendingSuggestions,
            )
        }
    }
}
