package com.riyo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.WorthRow
import com.riyo.app.domain.engine.WorthVerdict
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.WorthItViewModel
import com.riyo.app.ui.design.RiyoEmptyState
import com.riyo.app.ui.design.RiyoSurface
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.launch

/**
 * Phase 5B — WORTH IT. For each person, chat and app this week: how many notifications came and how
 * many actually mattered to you (you opened, handled or kept them). One tap to hold the noisy ones
 * quietly or let the always-worth-it ones through; undo from the snackbar. Counts only.
 */
@Composable
fun WorthItScreen(nav: Nav) {
    val vm: WorthItViewModel = viewModel(factory = RiyoViewModels.Factory)
    val rows by vm.rows.collectAsStateWithLifecycle()
    val snackbar = rememberSnackbar()
    val scope = rememberCoroutineScope()
    fun choose(r: WorthRow, a: RuleAction?, msg: String) {
        val before = r.current
        vm.choose(r, a)
        scope.launch {
            val res = snackbar.showSnackbar(msg, actionLabel = "Undo", withDismissAction = true)
            if (res == SnackbarResult.ActionPerformed) vm.choose(r, before)
        }
    }

    RiyoScaffold(title = "Worth it", onBack = nav::back, snackbar = snackbar,
        subtitle = "This week, per source: how many notifications came, and how many mattered to you.") {
        val list = rows ?: return@RiyoScaffold
        if (list.isEmpty()) {
            item { RiyoEmptyState("Your week is still forming", "After a few days, Riyo shows which people, chats and apps are worth your attention. Counts only.") }
            return@RiyoScaffold
        }
        items(list, key = { it.source }) { r -> WorthCard(r, onQuiet = { choose(r, RuleAction.QUIET, "${r.label} will be held quietly") },
            onThrough = { choose(r, RuleAction.PRIORITIZE, "${r.label} will always reach you") },
            onReset = { choose(r, null, "${r.label}: back to Riyo's own reading") }) }
        item {
            Text("“Mattered” means you opened it, handled it, kept it or marked it useful. Holding quietly keeps routine ones in Held quietly; " +
                "real updates still come through. Riyo never blocks apps.", style = MaterialTheme.typography.bodySmall, color = RiyoTheme.colors.textMuted,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
        }
    }
}

@Composable
private fun WorthCard(r: WorthRow, onQuiet: () -> Unit, onThrough: () -> Unit, onReset: () -> Unit) {
    val c = RiyoTheme.colors
    Box(Modifier.padding(vertical = 5.dp)) {
        RiyoSurface(padding = PaddingValues(RiyoSpacing.m)) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.label, style = MaterialTheme.typography.titleSmall, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (r.isPerson) r.appName else "App", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                    }
                    Text(r.line, style = MaterialTheme.typography.labelLarge,
                        color = when (r.verdict) { WorthVerdict.NOISY -> c.attention; WorthVerdict.ALWAYS -> c.success; else -> c.textSecondary })
                }
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.chartTrack)) {
                    Box(Modifier.fillMaxWidth(r.share.coerceAtLeast(0.02f)).height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.teal))
                }
                when {
                    r.current == RuleAction.QUIET || r.current == RuleAction.MUTE -> Choice("Held quietly", "Undo", onReset)
                    r.current == RuleAction.PRIORITIZE -> Choice("Always lets through", "Undo", onReset)
                    r.verdict == WorthVerdict.NOISY -> Choice("Rarely matters to you", "Hold quietly", onQuiet)
                    r.verdict == WorthVerdict.ALWAYS -> Choice("Almost always matters", "Always let through", onThrough)
                }
            }
        }
    }
}

@Composable
private fun Choice(note: String, action: String, onClick: () -> Unit) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(note, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        TextButton(onClick = onClick) { Text(action) }
    }
}
