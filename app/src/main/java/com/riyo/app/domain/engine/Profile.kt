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

/** Is Riyo actually receiving notifications? Android can quietly disconnect a listener. */
enum class ListenerHealth(val title: String, val detail: String) {
    OK("", ""),
    NO_ACCESS("Riyo can't see notifications", "Notification access is off."),
    DISCONNECTED("Riyo isn't receiving notifications", "Android disconnected Riyo's notification access. Reconnect to resume."),
    SILENT("Nothing new for a while", "Riyo hasn't received a notification for several hours. If that's unexpected, reconnect.");

    companion object {
        const val SILENT_MS = 12 * 60 * 60_000L

        /**
         * @param connected the listener reported it is connected in this process (null = unknown yet)
         * @param lastCapturedAt the newest stored notification, or null when there is none yet
         */
        fun check(accessGranted: Boolean, connected: Boolean?, lastCapturedAt: Long?, now: Long): ListenerHealth = when {
            !accessGranted -> NO_ACCESS
            connected == false -> DISCONNECTED
            lastCapturedAt != null && now - lastCapturedAt > SILENT_MS -> SILENT
            else -> OK
        }
    }
}
