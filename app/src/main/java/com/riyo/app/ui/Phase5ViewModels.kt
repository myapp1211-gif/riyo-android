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
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Phase 5B: the worth-it ledger (last 7 days per source) and its one-tap choices. */
class WorthItViewModel(private val c: AppContainer) : ViewModel() {
    val rows: StateFlow<List<WorthRow>?> = combine(c.ledger.observeSourceDays(7), c.repository.observeRules()) { days, rules -> WorthIt.of(days, rules) }
        .flowOn(Dispatchers.Default)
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
        val n = c.repository.observeAll().first().lastOrNull { RelevanceModel.senderKey(it) == row.source }
        val group = n?.conversation?.takeIf { it.isGroup }?.name
        val who = group ?: n?.sender ?: row.source.substringAfter("s:${row.packageName}:")
        c.repository.setAttentionFor(if (group != null) RuleScope.CONVERSATION else RuleScope.SENDER, row.packageName, row.appName, who, action)
    }
}
