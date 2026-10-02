package com.riyo.app.domain.engine

import com.riyo.app.domain.model.BehaviorSnapshot

/** Turns learning counters into one honest sentence the user can check against their memory. */
object LearningExplainer {
    const val MIN_SIGNALS = 5

    fun describe(b: BehaviorSnapshot): String {
        val adj = RuleBasedPriorityEngine.behaviorAdjustment(b)
        // Contract v4 Decision 3: only what teaches is counted (Handled and swipes teach nothing).
        val signals = b.opened + b.useful + b.pinned + b.notUseful
        val parts = buildList {
            if (b.opened > 0) add("opened ${b.opened}")
            if (b.useful > 0) add("marked ${b.useful} useful")
            if (b.pinned > 0) add("pinned ${b.pinned}")
            if (b.notUseful > 0) add("marked ${b.notUseful} not useful")
        }
        val what = if (parts.isEmpty()) "" else "You " + parts.joinToString(", ").let { joinLast(it) } + "."
        return when {
            adj < 0 -> "Ranked lower ($adj). $what"
            adj > 0 -> "Ranked higher (+$adj). $what"
            signals < MIN_SIGNALS -> "Still learning: $signals of $MIN_SIGNALS signals needed before anything changes."
            else -> "No change: your reactions are mixed. $what"
        }.trim()
    }

    private fun joinLast(s: String): String {
        val i = s.lastIndexOf(", ")
        return if (i < 0) s else s.substring(0, i) + " and " + s.substring(i + 2)
    }
}
