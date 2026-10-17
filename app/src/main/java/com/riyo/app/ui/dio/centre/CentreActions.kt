package com.riyo.app.ui.dio.centre

import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.domain.engine.CentreData
import com.riyo.app.domain.engine.CentreModel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.ShadeReaction

/**
 * What "Clear" / "opened" do (DIO-RC-UX-001, plan section 10), using ONLY existing public repository functions.
 *
 * Clear = mark SEEN in Riyo. It deletes nothing, teaches nothing (Decision 3: markOpened / markAllSeen / RELAY_DISMISSED teach
 * nothing), and does NOT dismiss anything from Android's shade. Records stay in History.
 *
 * Order matters: rows the relay is holding are retired first with reactedToRelay(DISMISSED) (stored RELAY_DISMISSED, never
 * re-posted, Riyo's own notification refreshed). reactedToRelay only acts on rows that are still unread, so it must run before
 * markAllSeen / markOpened set isRead. Then every targeted row is marked read (markOpened for one, markAllSeen for a set).
 * reactedToRelay(OPENED) is never used: it would count as opening the original (+0.5 learning).
 */
class CentreActions(private val repo: NotificationRepository) {

    /** The unseen notifications [scope] acts on (only unseen ones need marking). */
    fun targets(scope: CentreClearScope, data: CentreData): List<RiyoNotification> = when (scope) {
        is CentreClearScope.One -> data.items.filter { it.id == scope.id && !CentreModel.isSeen(it) }
        is CentreClearScope.App -> data.items.filter { it.packageName == scope.pkg && (scope.category == null || it.category == scope.category) && !CentreModel.isSeen(it) }
        is CentreClearScope.CategoryScope -> data.items.filter { it.category == scope.category && !CentreModel.isSeen(it) }
        is CentreClearScope.Ids -> scope.ids.toSet().let { ids -> data.items.filter { it.id in ids && !CentreModel.isSeen(it) } }
        CentreClearScope.All -> data.items.filter { !CentreModel.isSeen(it) }
    }

    suspend fun clear(scope: CentreClearScope, data: CentreData, now: Long) {
        val targets = targets(scope, data)
        if (targets.isEmpty()) return
        retireFromRelay(targets, now)
        if (scope is CentreClearScope.One) targets.forEach { repo.markOpened(it.id) }
        else repo.markAllSeen(targets.map { it.id })
    }

    suspend fun opened(n: RiyoNotification, now: Long) {
        if (CentreModel.isSeen(n)) return
        retireFromRelay(listOf(n), now)
        repo.markOpened(n.id)
    }

    /** Riyo's own relay copy: for each app, the targeted rows it is holding right now retire (not re-posted, copy refreshed). */
    private suspend fun retireFromRelay(targets: List<RiyoNotification>, now: Long) {
        targets.groupBy { it.packageName }.forEach { (pkg, rows) ->
            val ids = rows.map { it.id }.toSet()
            val held = repo.relayWaiting(pkg, now).map { it.id }.filter { it in ids }
            if (held.isNotEmpty()) repo.reactedToRelay(pkg, held, ShadeReaction.DISMISSED, now)
        }
    }

}
