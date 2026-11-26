package com.riyo.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riyo.app.AppContainer
import com.riyo.app.domain.engine.RelevanceModel
import com.riyo.app.domain.engine.WorthIt
import com.riyo.app.domain.engine.WorthRow
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleOrigin
import com.riyo.app.domain.model.RuleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Phase 5B: the worth-it ledger (last 7 days per source) and its one-tap choices. */
class WorthItViewModel(private val c: AppContainer) : ViewModel() {
    val rows: StateFlow<List<WorthRow>?> = combine(c.ledger.observeSourceDays(7), c.repository.observeRules()) { days, rules -> WorthIt.of(days, rules) }
        .storageRead(c, "WorthItViewModel.rows").flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * QUIET (hold quietly; real updates still come through), PRIORITIZE (always let through), or null
     * (back to Riyo's own reading). A person or chat gets a sender/conversation rule; an app an app rule.
     */
    fun choose(row: WorthRow, action: RuleAction?) = viewModelScope.launch {
        if (!row.isPerson) {
            if (action == null) c.repository.clearRulesFor(RuleScope.APP, packageName = row.packageName)
            else c.repository.addRule(RuleScope.APP, action, label = row.appName, packageName = row.packageName, origin = RuleOrigin.LEARNED)
            return@launch
        }
        // Person sources are hashed (Decision 5): find the person among what Riyo still holds; never decode the key.
        val n = c.repository.observeAll().first().lastOrNull { RelevanceModel.senderKey(it)?.let(com.riyo.app.data.local.IdHash::of) == row.source }
            ?: return@launch
        val group = n.conversation?.takeIf { it.isGroup }?.name
        val who = group ?: n.sender ?: return@launch
        c.repository.setAttentionFor(if (group != null) RuleScope.CONVERSATION else RuleScope.SENDER, row.packageName, row.appName, who, action)
    }
}

/**
 * Phase 5C: Life Minutes for today, from Android's screen-on records (only when Behaviour measurement
 * is on and Usage access granted). Refreshed every five minutes.
 */
fun lifeMinutesFlow(c: AppContainer, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): kotlinx.coroutines.flow.Flow<com.riyo.app.domain.behaviour.LifeMinutes?> =
    kotlinx.coroutines.flow.flow {
        while (true) {
            val b = c.settings.current().behaviour
            emit(if (!b.enabled || !c.behaviour.hasAccess()) null else runCatching {
                val now = System.currentTimeMillis()
                val today = java.time.LocalDate.now(zone)
                fun start(d: java.time.LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
                val todays = c.behaviour.checks(start(today), now).second
                val past = (1L..13L).map { i -> val d = today.minusDays(i); d to c.behaviour.checks(start(d), start(d.plusDays(1))).second }
                com.riyo.app.domain.behaviour.LifeMinutesCalc.of(todays, past, now, zone, b.firstMeasuredAt, b.lastCollectedAt)
            }.getOrNull())
            kotlinx.coroutines.delay(5 * 60_000L)
        }
    }.storageRead(c, "lifeMinutesFlow").flowOn(Dispatchers.Default)   // screens only (Home, Srio); kept fused

/** Phase 5C: tomorrow's attention forecast from Riyo's own notifications and tomorrow's known moments. */
fun forecastFlow(c: AppContainer, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): kotlinx.coroutines.flow.Flow<com.riyo.app.domain.behaviour.Forecast?> =
    c.repository.observeAll().map { all ->
        val now = System.currentTimeMillis()
        val tomorrow = java.time.LocalDate.now(zone).plusDays(1)
        val known = com.riyo.app.domain.engine.HomeMoments.dayMarks(all, now, zone, max = 6, day = tomorrow).map { it.hour to "${it.time} ${it.label.lowercase()}" }
        com.riyo.app.domain.behaviour.AttentionForecast.tomorrow(all, known, now, zone)
    }.storageRead(c, "forecastFlow").flowOn(Dispatchers.Default)   // screens only (Home, Srio); kept fused

/** "3h 40m away from your phone today". */
fun lifeLine(l: com.riyo.app.domain.behaviour.LifeMinutes): String =
    "${com.riyo.app.domain.behaviour.SrioText.duration(l.awayMs)} away from your phone today" +
        (l.reclaimedMs?.let { ", ${com.riyo.app.domain.behaviour.SrioText.duration(it)} more than your usual ${l.type.label} by now." } ?: ".")

/** Phase 5D: the Life Ledger, month by month. */
class LedgerViewModel(private val c: AppContainer) : ViewModel() {
    val month = kotlinx.coroutines.flow.MutableStateFlow(java.time.YearMonth.now())
    val life: StateFlow<com.riyo.app.domain.engine.LifeMonth?> = combine(c.ledger.observeEvents(400), month) { events, m ->
        com.riyo.app.domain.engine.LifeLedger.month(events, m)
    }.storageRead(c, "LedgerViewModel.life").flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
