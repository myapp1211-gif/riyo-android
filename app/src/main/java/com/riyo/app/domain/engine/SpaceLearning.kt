package com.riyo.app.domain.engine

import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleOrigin
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.domain.model.SpaceIds

/** How many times the user moved one app's notifications to one Space (default or custom) by hand. */
data class Correction(
    val packageName: String,
    val appName: String,
    val toSpaceId: String,
    val count: Int,
    val declined: Boolean = false,
) {
    constructor(packageName: String, appName: String, toSpace: Category, count: Int, declined: Boolean = false) :
        this(packageName, appName, toSpace.name, count, declined)

    val toSpace: Category? get() = SpaceIds.defaultOf(toSpaceId)
}

/** "You've moved Amazon to Shopping 3 times. Always put it there?" */
data class SpaceSuggestion(
    val packageName: String,
    val appName: String,
    val toSpaceId: String,
    val count: Int,
    /** The Space's display name (a custom Space's own name, or the default label). */
    val spaceLabel: String = SpaceIds.defaultOf(toSpaceId)?.label ?: toSpaceId,
) {
    val toSpace: Category? get() = SpaceIds.defaultOf(toSpaceId)
    val question: String get() = "You've moved $appName to $spaceLabel $count times. Always put it there?"
}

/**
 * Learning from Move to Space, explainably, and always *below* explicit rules:
 * - repeated, consistent corrections turn into a question, never into a silent rule;
 * - "Not now" is remembered, and nothing is created;
 * - if the user already gave an explicit rule for this app (origin USER), Riyo does not suggest a
 *   different Space: what the user said beats what Riyo noticed.
 * Once the user accepts, the rule says where it came from: "Moved to Shopping based on your previous choices."
 */
object SpaceLearning {
    const val SUGGEST_AFTER = 3

    /**
     * @param appRule the app's current Space rule, if any.
     * @param catalog to name custom Spaces and skip deleted/disabled ones.
     */
    fun suggestFor(corrections: List<Correction>, appRule: Rule?, catalog: SpaceCatalog = SpaceCatalog.EMPTY): SpaceSuggestion? {
        if (appRule?.origin == RuleOrigin.USER) return null
        return corrections
            .filter { it.count >= SUGGEST_AFTER && !it.declined && it.toSpaceId != appRule?.targetSpaceId && catalog.isActive(it.toSpaceId) }
            .maxByOrNull { it.count }
            ?.let { SpaceSuggestion(it.packageName, it.appName, it.toSpaceId, it.count, catalog.label(it.toSpaceId)) }
    }

    /**
     * Suggestions for every app at once (Learning & preferences). Each app is judged against its own
     * app-level Space rule, with the same guarantees as [suggestFor].
     */
    fun suggestionsForAll(corrections: List<Correction>, rules: List<Rule>, catalog: SpaceCatalog): List<SpaceSuggestion> =
        corrections.groupBy { it.packageName }.mapNotNull { (pkg, list) ->
            val appRule = rules.filter {
                it.action == com.riyo.app.domain.model.RuleAction.MOVE_TO_SPACE &&
                    it.scope == com.riyo.app.domain.model.RuleScope.APP && it.packageName == pkg
            }.maxByOrNull { it.createdAt }
            suggestFor(list, appRule, catalog)
        }.sortedByDescending { it.count }

    /**
     * What Riyo noticed about your moves, in plain words, before (or without) any rule:
     * "You often move Zepto to Shopping (4 times)". Declined and inactive targets are left out.
     */
    fun patterns(corrections: List<Correction>, catalog: SpaceCatalog): List<String> =
        corrections.filter { it.count >= 2 && catalog.isActive(it.toSpaceId) }
            .sortedByDescending { it.count }
            .map { c ->
                val how = if (c.count >= SUGGEST_AFTER) "often move" else "have moved"
                "You $how ${c.appName} to ${catalog.label(c.toSpaceId)} (${c.count} times)"
            }

    /** v0.3 call shape (default Spaces, no explicit-rule check). */
    fun suggestion(corrections: List<Correction>, currentRuleTarget: Category?): SpaceSuggestion? =
        corrections
            .filter { it.count >= SUGGEST_AFTER && !it.declined && it.toSpaceId != currentRuleTarget?.name }
            .maxByOrNull { it.count }
            ?.let { SpaceSuggestion(it.packageName, it.appName, it.toSpaceId, it.count) }

    fun learnedRuleExplanation(space: Category): String = learnedRuleExplanation(space.label)
    fun learnedRuleExplanation(spaceLabel: String): String = "Moved to $spaceLabel based on your previous choices."

    /** For an explicit rule: "Moved to Finance because you asked Riyo to always move Amazon here." */
    fun ruleExplanation(spaceLabel: String, appName: String): String =
        "Moved to $spaceLabel because you asked Riyo to always move $appName here."
}
