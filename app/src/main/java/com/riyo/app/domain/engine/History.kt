package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.RiyoNotification

/**
 * History = everything Riyo captured and still keeps (within the retention window), whatever its
 * attention state. Attention (Home) = only what is open now. Handling something moves it out of
 * Attention; it never leaves History until retention or the user deletes it.
 */
enum class HistoryFilter(val label: String) {
    ALL("All"),
    HANDLED("Handled"),
    NOT_IMPORTANT("Not important"),
    EXPIRED("Expired"),
    KEPT_QUIET("Kept quiet"),
}

object History {
    fun matches(n: RiyoNotification, filter: HistoryFilter, now: Long): Boolean {
        val state = AttentionLifecycle.effectiveState(n, now)
        return when (filter) {
            HistoryFilter.ALL -> true
            HistoryFilter.HANDLED -> state == AttentionState.HANDLED
            HistoryFilter.NOT_IMPORTANT -> state == AttentionState.DISMISSED
            HistoryFilter.EXPIRED -> state == AttentionState.EXPIRED
            // Low value, or held back by a mode when it arrived (captured and kept, just not surfaced).
            HistoryFilter.KEPT_QUIET -> (n.level.isFiltered || n.heldByMode) && !n.isPinned
        }
    }

    /** Newest first; free-text search over title, text, app and sender (expired codes are searched masked). */
    fun select(items: List<RiyoNotification>, filter: HistoryFilter, query: String, now: Long): List<RiyoNotification> =
        items.asSequence()
            .filter { matches(it, filter, now) }
            .filter { n ->
                query.isBlank() || listOf(n.title, AttentionLifecycle.displayText(n, now), n.appName, n.sender.orEmpty())
                    .any { it.contains(query.trim(), ignoreCase = true) }
            }
            .sortedByDescending { it.postedAt }
            .toList()
}
