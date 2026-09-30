package com.riyo.app.domain.engine

import com.riyo.app.domain.model.Category

/** How many times the user moved one app's notifications to one Space by hand. */
data class Correction(
    val packageName: String,
    val appName: String,
    val toSpace: Category,
    val count: Int,
    val declined: Boolean = false,
)

/** "You've moved Naukri to Personal 3 times. Always put it there?" */
data class SpaceSuggestion(val packageName: String, val appName: String, val toSpace: Category, val count: Int) {
    val question: String get() = "You've moved $appName to ${toSpace.label} $count times. Always put it there?"
}

/**
 * Learning from Move to Space, explainably: repeated, consistent corrections turn into a
 * *question*, never into a silent rule. Once the user accepts, the rule says where it came from:
 * "Moved to Personal based on your previous choices."
 */
object SpaceLearning {
    const val SUGGEST_AFTER = 3

    /**
     * The suggestion to show for this app, if any: the Space it was moved to most often, at least
     * [SUGGEST_AFTER] times, not declined before, and not already where a rule puts it.
     */
    fun suggestion(corrections: List<Correction>, currentRuleTarget: Category?): SpaceSuggestion? =
        corrections
            .filter { it.count >= SUGGEST_AFTER && !it.declined && it.toSpace != currentRuleTarget }
            .maxByOrNull { it.count }
            ?.let { SpaceSuggestion(it.packageName, it.appName, it.toSpace, it.count) }

    fun learnedRuleExplanation(space: Category): String = "Moved to ${space.label} based on your previous choices."
}
