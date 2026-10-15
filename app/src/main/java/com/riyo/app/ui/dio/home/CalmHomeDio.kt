package com.riyo.app.ui.dio.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.Horizon
import com.riyo.app.ui.FlowObject
import com.riyo.app.ui.HomeFlow
import com.riyo.app.ui.HomeViewModel
import com.riyo.app.ui.RiyoViewModels

/*
 * R-H3 (integration, PROTOTYPE): the objects the calm Home sends to Dio ([CalmHomeModel.inDio]) for Dio › Situations.
 * Built from HomeViewModel's existing flows with the SAME [HomeFlow.of] call as the calm Home (read-only), so Dio lists
 * exactly what left Home. Invites and routines are not passed: invites are NOW (they stay on Home) and routines are
 * left out of Dio by [CalmHome.of]. Never a needs-you object (CalmHome.of keeps those on Home).
 */
@Composable
fun rememberCalmHomeInDio(): List<FlowObject>? {
    val vm: HomeViewModel = viewModel(factory = RiyoViewModels.Factory)
    val ui by vm.ui.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val packages by vm.packages.collectAsStateWithLifecycle()
    if (!ui.loaded) return null
    val zone = java.time.ZoneId.systemDefault()
    val bands = HomeFlow.of(ui.live.filter { Horizon.isNow(it) }, ui.live.filter { !Horizon.isNow(it) }, ui.urgent, ui.waiting,
        ui.people, ui.upcoming, ui.asks, now = state.now, zone = zone, pkgOf = { id -> packages[id] })
    return CalmHome.of(bands).inDio
}

object CalmHomeInDio {
    /**
     * The moved objects Situations does not already show as a situation (same event key, same lead notification or the
     * same conversation), so nothing is listed twice. Order kept (Home's own order).
     */
    fun notInSituations(inDio: List<FlowObject>, situationKeys: Set<String>, leadIds: Set<Long>, threadIds: Set<String>): List<FlowObject> =
        inDio.filter { o ->
            o.key !in situationKeys && (o.leadId == null || o.leadId !in leadIds) && (o.threadId == null || o.threadId !in threadIds)
        }

    /** One line under the title, in Riyo's words already used by Home (detail, then when). Never message text. */
    fun line(o: FlowObject): String = listOfNotNull(o.detail, o.meta.takeIf { it.isNotBlank() }, o.appName).joinToString(" · ")

    const val HEADER = "Moved here from Home"
    const val NOTE = "Coming up and further ahead used to sit on Home. In this prototype Home keeps only Now, and they are listed here."

    /** New copy (prototype, needs M-b). */
    val newCopy: List<String> = listOf(HEADER, NOTE)
}
