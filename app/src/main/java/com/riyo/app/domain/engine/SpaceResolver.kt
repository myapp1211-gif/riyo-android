package com.riyo.app.domain.engine

import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.CategorySource
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.SpaceIds

/**
 * Where a notification lives, and which layer decided it.
 *
 * [space] is the scoring category (what Riyo understands the item to be). For a default Space it
 * *is* that Space; for a custom Space it stays the system classification, so money stays money.
 * [customSpaceId] is set when the item lives in a custom Space.
 */
data class SpaceResolution(
    val space: Category,
    val source: CategorySource,
    val rule: Rule? = null,
    val customSpaceId: String? = null,
) {
    val spaceId: String get() = customSpaceId ?: space.name
}

/**
 * Two layers: GLOBAL understanding (the classifier, never modified by the user) and PERSONAL
 * interpretation (what this user wants it to mean). Deterministic precedence, first match wins:
 *
 * 1. A per-notification override: the user moved *this* item ("Move to Space").
 * 2. A MOVE_TO_SPACE rule for this sender in this app ("always put Rahul's messages in Work").
 * 3. A MOVE_TO_SPACE rule for this app ("always put Naukri in Personal").
 *    Among equally specific rules, the newest wins. USER and LEARNED rules are both explicit.
 * 4. The system classification.
 *
 * Learning never moves anything by itself; it only asks (see [SpaceLearning]).
 * An override or rule pointing at a custom Space that was deleted or is disabled is skipped, and
 * the next layer applies, so every item always lands somewhere valid.
 */
object SpaceResolver {
    /**
     * @param overrideId the user's per-item choice (a Space id), if any.
     * @param activeCustom custom Space ids that may receive items (enabled and not deleted).
     */
    fun resolveId(
        system: Category,
        packageName: String,
        sender: String?,
        rules: List<Rule>,
        overrideId: String? = null,
        activeCustom: Set<String> = emptySet(),
    ): SpaceResolution {
        val automatic = automatic(system, packageName, sender, rules, activeCustom)
        // Moving an item to where Riyo would put it anyway is not an override: nothing to remember.
        if (overrideId != null && usable(overrideId, activeCustom) && overrideId != automatic.spaceId) {
            return at(overrideId, system, CategorySource.OVERRIDE, null)
        }
        return automatic
    }

    /** v0.3 call shape: default Spaces only. */
    fun resolve(system: Category, packageName: String, sender: String?, rules: List<Rule>, override: Category? = null): SpaceResolution =
        resolveId(system, packageName, sender, rules, override?.name)

    fun usable(id: String, activeCustom: Set<String>): Boolean =
        if (SpaceIds.isCustom(id)) id in activeCustom else SpaceIds.defaultOf(id) != null

    /** Layers 2–4: personal Space rules, then the system classification. */
    private fun automatic(system: Category, packageName: String, sender: String?, rules: List<Rule>, activeCustom: Set<String>): SpaceResolution {
        val rule = rules
            .filter { it.action == RuleAction.MOVE_TO_SPACE && it.matchesSource(packageName, sender) }
            .filter { r -> r.targetSpaceId?.let { usable(it, activeCustom) } == true }
            .maxWithOrNull(compareBy<Rule> { it.specificity }.thenBy { it.createdAt })
        return if (rule != null) at(rule.targetSpaceId!!, system, CategorySource.RULE, rule)
        else SpaceResolution(system, CategorySource.SYSTEM)
    }

    private fun at(id: String, system: Category, source: CategorySource, rule: Rule?): SpaceResolution =
        SpaceIds.defaultOf(id)?.let { SpaceResolution(it, source, rule) }
            ?: SpaceResolution(system, source, rule, customSpaceId = id)
}
