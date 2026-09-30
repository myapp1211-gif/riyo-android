package com.riyo.app.domain.engine

import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleOrigin
import com.riyo.app.domain.model.RuleScope

enum class AppAttention(val label: String) { NORMAL("Normal"), PRIORITIZE("Prioritize"), MUTE("Mute") }

/**
 * Everything the user told Riyo about one app, as the App rules screen shows it:
 * where its notifications go (Space), how much attention they get, and whether they are collected.
 * Built from the existing rules (one Space rule and at most one priority/privacy rule per app).
 */
data class AppRuleState(
    val packageName: String,
    /** Effective Space id from the app's Space rule, or null = Riyo decides. */
    val spaceId: String? = null,
    /** The Space rule came from an accepted suggestion rather than being set directly. */
    val spaceLearned: Boolean = false,
    val attention: AppAttention = AppAttention.NORMAL,
    val collect: Boolean = true,
) {
    /** True when the user has set anything for this app. */
    val hasRule: Boolean get() = spaceId != null || attention != AppAttention.NORMAL || !collect
}

object AppRules {
    fun stateFor(packageName: String, rules: List<Rule>): AppRuleState {
        val appRules = rules.filter { it.scope == RuleScope.APP && it.packageName == packageName }
        val space = appRules.filter { it.action == RuleAction.MOVE_TO_SPACE }.maxByOrNull { it.createdAt }
        val lane = appRules.filter { it.action != RuleAction.MOVE_TO_SPACE }.maxByOrNull { it.createdAt }
        return AppRuleState(
            packageName = packageName,
            spaceId = space?.targetSpaceId,
            spaceLearned = space?.origin == RuleOrigin.LEARNED,
            attention = when (lane?.action) {
                RuleAction.PRIORITIZE -> AppAttention.PRIORITIZE
                RuleAction.MUTE -> AppAttention.MUTE
                else -> AppAttention.NORMAL
            },
            collect = lane?.action != RuleAction.EXCLUDE,
        )
    }

    /** One line for the App rules list: "Shopping · Prioritized", "Not collected", "Riyo decides". */
    fun summary(state: AppRuleState, spaceLabel: (String) -> String): String {
        if (!state.collect) return "Not collected"
        val parts = listOfNotNull(
            state.spaceId?.let { "Always in ${spaceLabel(it)}" },
            when (state.attention) {
                AppAttention.PRIORITIZE -> "Prioritized"
                AppAttention.MUTE -> "Muted"
                AppAttention.NORMAL -> null
            },
        )
        return parts.joinToString(" · ").ifEmpty { "Riyo decides" }
    }
}
