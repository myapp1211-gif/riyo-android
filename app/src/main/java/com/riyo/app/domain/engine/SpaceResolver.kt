package com.riyo.app.domain.engine

import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.CategorySource
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction

/** The Space a notification is shown in, and which layer decided it. */
data class SpaceResolution(val space: Category, val source: CategorySource, val rule: Rule? = null)

/**
 * Two layers: GLOBAL understanding (the classifier, never modified by the user) and PERSONAL
 * interpretation (what this user wants it to mean). Deterministic precedence, first match wins:
 *
 * 1. A per-notification override: the user moved *this* item ("Move to Space").
 * 2. A MOVE_TO_SPACE rule for this sender in this app ("always put Rahul's messages in Work").
 * 3. A MOVE_TO_SPACE rule for this app ("always put Naukri in Personal").
 *    Among equally specific rules, the newest wins.
 * 4. The system classification.
 */
object SpaceResolver {
    fun resolve(
        system: Category,
        packageName: String,
        sender: String?,
        rules: List<Rule>,
        override: Category? = null,
    ): SpaceResolution {
        val automatic = automatic(system, packageName, sender, rules)
        // Moving an item to where Riyo would put it anyway is not an override: nothing to remember.
        if (override != null && override != automatic.space) return SpaceResolution(override, CategorySource.OVERRIDE)
        return automatic
    }

    /** Layers 2–4: personal Space rules, then the system classification. */
    private fun automatic(system: Category, packageName: String, sender: String?, rules: List<Rule>): SpaceResolution {
        val rule = rules
            .filter { it.action == RuleAction.MOVE_TO_SPACE && it.targetSpace != null && it.matchesSource(packageName, sender) }
            .maxWithOrNull(compareBy<Rule> { it.specificity }.thenBy { it.createdAt })
        return if (rule != null) SpaceResolution(rule.targetSpace!!, CategorySource.RULE, rule)
        else SpaceResolution(system, CategorySource.SYSTEM)
    }
}
