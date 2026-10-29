package com.riyo.app.domain.engine

import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleOrigin
import com.riyo.app.domain.model.RuleScope
import com.riyo.app.domain.model.SpaceCatalog

/** How a rule is shown in Settings → Rules. */
data class RuleLine(val group: RuleGroup, val text: String, val note: String?)

enum class RuleGroup(val title: String) {
    WHERE("Where things go"),
    ATTENTION("What gets attention"),
    PRIVACY("Not collected"),
}

/**
 * One plain sentence per rule, e.g. "Amazon → Shopping", "Keep Instagram out of Riyo's attention", "Riyo priority: Amma
 * (WhatsApp)". No automation jargon: every rule reads like something the user said.
 */
object RuleText {
    /** The approved masked form of a person or group (DV-20), used wherever Hide names is on and a rule names one. */
    const val SOMEONE = "A person or group"

    /** Who a rule is about, for a line the user reads. A person's or conversation's name is never shown while Hide names is on. */
    fun whoOf(rule: Rule, hide: Boolean = PrivacyPresentationPolicy.hideNames): String =
        if (hide && (rule.scope == RuleScope.SENDER || rule.scope == RuleScope.CONVERSATION)) SOMEONE
        else rule.label.ifBlank { rule.packageName ?: "this app" }

    fun describe(rule: Rule, catalog: SpaceCatalog): RuleLine {
        val who = whoOf(rule)
        val space = rule.spaceKey?.let { catalog.label(it) }
        return when (rule.action) {
            RuleAction.MOVE_TO_SPACE -> RuleLine(
                RuleGroup.WHERE,
                "$who → ${catalog.label(rule.targetSpaceId)}",
                if (rule.origin == RuleOrigin.LEARNED) "Learned from your choices, with your OK" else null,
            )
            RuleAction.MUTE -> RuleLine(
                RuleGroup.ATTENTION,
                when (rule.scope) {
                    RuleScope.CATEGORY -> "Keep $space quiet"
                    RuleScope.APP_CATEGORY -> "Keep $who quiet"
                    else -> "Keep $who out of Riyo's attention"        // DV-24 (APPROVED wording (OWNER-DIOV2-WORDING-1029))
                },
                "Possible fraud, failed payments and security alerts still come through",
            )
            RuleAction.PRIORITIZE -> RuleLine(
                RuleGroup.ATTENTION, "Riyo priority: $who",
                if (rule.origin == RuleOrigin.LEARNED) "Learned from your choices, with your OK" else null,
            )
            RuleAction.QUIET -> RuleLine(RuleGroup.ATTENTION, "Riyo quiet rule: $who", "Routine notifications stay low; real events still come through")
            RuleAction.NORMAL -> RuleLine(RuleGroup.ATTENTION, "$who: Normal", "Riyo reads each message on its own")
            RuleAction.NOT_A_PERSON -> RuleLine(RuleGroup.ATTENTION, "$who: not a person", "Treated as a business or service, not someone waiting on you")
            RuleAction.EXCLUDE -> RuleLine(RuleGroup.PRIVACY, "Don't collect $who", "Riyo stores nothing from this app")
        }
    }
}
