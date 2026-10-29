package com.riyo.app.domain.engine

import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleOrigin
import com.riyo.app.domain.model.RuleScope

/**
 * An app's default attention (Settings → Apps & notifications). A *default*: a person's or a
 * conversation's own setting is more specific and wins, and Riyo still reads each message.
 *
 * - PRIORITY: substantive notifications are at least Important (promotions are not lifted).
 * - NORMAL: no rule; Riyo decides from each notification's meaning.
 * - QUIET: routine notifications stay Low; real events (a driver arriving, a deadline) still come through.
 * - IGNORE: kept out of Attention (still collected, still in History). Stored as the existing Mute
 *   rule. Possible fraud, failed payments and security alerts still come through (safety floor).
 */
enum class AppAttention(val label: String, val action: RuleAction?, private val template: String) {
    // DIO V2 (25 Oct): these are RIYO's own rules, never the source app's mute. Names: RR-03 to RR-06 (approved). The words after the
    // name are RR-10 and RR-11 (approved) and, for Priority, DV-26 (APPROVED wording (OWNER-DIOV2-WORDING-1029)).
    PRIORITY("Riyo priority", RuleAction.PRIORITIZE, "Riyo brings substantive notifications from {app} to you first. This does not change {app}'s own settings."),
    NORMAL("Normal", null, "Riyo reads each notification on its own."),
    QUIET("Riyo quiet rule", RuleAction.QUIET, "Riyo holds routine notifications from {app}. Real events still reach you. This does not change {app}'s own settings."),
    IGNORE("Riyo attention rule: keep out", RuleAction.MUTE, "Riyo keeps {app} out of what needs you. It stays in History. Safety alerts such as possible fraud still come through. This does not change {app}'s own settings.");

    /** What this treatment does, for [app] (RR-10, RR-11). Riyo's own behaviour only. */
    fun explain(app: String): String = template.replace("{app}", app)

    companion object {
        fun of(action: RuleAction?): AppAttention = entries.firstOrNull { it.action == action && action != null } ?: NORMAL
    }
}

/**
 * Everything the user told Riyo about one app, as the Apps & notifications screen shows it:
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
    /** People and conversations in this app with their own attention setting (more specific than the app's). */
    val personalRules: List<Rule> = emptyList(),
) {
    /** True when the user has set anything for this app itself. */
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
            attention = AppAttention.of(lane?.action?.takeIf { it != RuleAction.EXCLUDE }),
            collect = lane?.action != RuleAction.EXCLUDE,
            personalRules = rules.filter {
                (it.scope == RuleScope.SENDER || it.scope == RuleScope.CONVERSATION) && it.packageName == packageName && it.action.affectsPriority
            }.sortedBy { it.label.lowercase() },
        )
    }

    /** One line for the app list: "Shopping · Priority", "Not collected", "Riyo decides". */
    fun summary(state: AppRuleState, spaceLabel: (String) -> String): String {
        if (!state.collect) return "Not collected"
        val parts = listOfNotNull(
            state.spaceId?.let { "Always in ${spaceLabel(it)}" },
            state.attention.takeIf { it != AppAttention.NORMAL }?.label,
        )
        return parts.joinToString(" · ").ifEmpty { "Riyo decides" }
    }
}
