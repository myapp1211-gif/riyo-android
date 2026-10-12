package com.riyo.app.domain.engine

import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction

/**
 * Privacy decisions as pure functions, so they are unit-tested rather than trusted.
 * The repository calls these before anything is written to disk.
 */
object IngestPolicy {
    enum class Decision { STORE, SKIP_PAUSED, SKIP_EXCLUDED_APP, SKIP_OWN_APP }

    fun decide(
        packageName: String,
        processingEnabled: Boolean,
        rules: List<Rule>,
        ownPackage: String = "com.riyo.app",
    ): Decision = when {
        packageName == ownPackage -> Decision.SKIP_OWN_APP
        !processingEnabled -> Decision.SKIP_PAUSED
        rules.any { it.action == RuleAction.EXCLUDE && it.packageName == packageName } -> Decision.SKIP_EXCLUDED_APP
        else -> Decision.STORE
    }

    /** The packages [decide] calls SKIP_EXCLUDED_APP for (an EXCLUDE rule naming the package), as one set. */
    fun excludedPackages(rules: List<Rule>): Set<String> =
        rules.filter { it.action == RuleAction.EXCLUDE }.mapNotNullTo(HashSet()) { it.packageName }
}

object RetentionPolicy {
    val ALLOWED_DAYS = listOf(1, 3, 7, 30)
    const val DEFAULT_DAYS = 7
    private const val DAY = 24 * 60 * 60 * 1000L

    /** Anything posted before this instant must be deleted. */
    fun cutoff(now: Long, retentionDays: Int): Long = now - retentionDays.coerceIn(1, 30) * DAY

    fun isExpired(postedAt: Long, now: Long, retentionDays: Int): Boolean = postedAt < cutoff(now, retentionDays)
}
