package com.riyo.app.domain.engine

import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.ShadeReaction

/**
 * 0.57.4: which stored rows Home's bands can need. Everything else is expired for good and cannot change the result:
 * a row without a deadline stops asking for attention 48 hours after it arrived ([AttentionLifecycle.NO_DEADLINE_WINDOW]),
 * unless it is pinned, an event or dated item (kept whole), or a learning signal (feedback or an opened original: the model
 * learns from those whatever their age). A plain chat message carries the stored type MESSAGE and is not an event. Event threading
 * reads old rows through their stored event type; an old row with stage words but no stored type is not kept (its effect on a recent
 * row would be at most that the recent row starts its own thread). The margin over 48 h covers the 15-minute persistence window. The SQL in
 * NotificationDao.homeRows is the same rule; a test pins them equal.
 */
object HomeRows {
    const val RECENT_MS = AttentionLifecycle.NO_DEADLINE_WINDOW + 60 * 60_000L

    fun keep(n: RiyoNotification, now: Long): Boolean =
        n.postedAt >= now - RECENT_MS || n.isPinned || (n.event != null && n.event.type != EventType.MESSAGE) || n.event?.dueAt != null || n.feedback != 0 || n.reaction == ShadeReaction.OPENED
}
