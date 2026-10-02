package com.riyo.app.domain.engine

import com.riyo.app.domain.behaviour.UsageSession
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.ShadeReaction

/*
 * SEEN IN THE APP — for apps you keep in Riyo only, their notifications leave the phone's shade as they
 * arrive, so the app can no longer tell Riyo "read" by clearing its own notification. Android's usage
 * records can: you opened WhatsApp after the message came. That item is then seen (inferred, never
 * shown as "read"), and leaves Attention like anything handled at the source.
 *
 * Conservative: only Riyo-only apps; only a real visit (a few seconds in the foreground, starting after
 * the message arrived); never anything that outlives its notification (a bill, a request, a security
 * alert, a code, something you pinned).
 */
object SeenInApp {
    /** A glance into the app counts; a flicker through it while switching doesn't. */
    const val MIN_VISIT_MS = 3_000L

    /** Item id → when it was seen (the start of the first qualifying visit). */
    fun matches(items: List<RiyoNotification>, sessions: List<UsageSession>, riyoOnly: Set<String>): Map<Long, Long> {
        if (riyoOnly.isEmpty()) return emptyMap()
        val byApp = sessions.filter { it.packageName in riyoOnly && it.durationMs >= MIN_VISIT_MS }.groupBy { it.packageName }
        val out = HashMap<Long, Long>()
        items.forEach { n ->
            if (n.packageName !in riyoOnly || n.isDemo || n.state != AttentionState.OPEN) return@forEach
            if (n.reaction != ShadeReaction.NONE && n.reaction != ShadeReaction.CLEARED_BY_RIYO && n.reaction != ShadeReaction.RELAYED_BY_RIYO) return@forEach
            if (SourceRemoval.outlivesSource(n)) return@forEach
            byApp[n.packageName]?.filter { it.start >= n.postedAt }?.minByOrNull { it.start }?.let { out[n.id] = it.start }
        }
        return out
    }
}
