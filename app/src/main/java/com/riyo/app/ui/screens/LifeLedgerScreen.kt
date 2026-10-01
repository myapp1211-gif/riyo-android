package com.riyo.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.LedgerEvent
import com.riyo.app.ui.LedgerViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.design.RiyoEmptyState
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIconTile
import com.riyo.app.ui.design.RiyoSurface
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * Phase 5D — LIFE LEDGER. Your month as real-life events Riyo understood across apps: parcels, rides,
 * trips, payment problems and how they ended, meetings that moved, money movements. Kept on this
 * phone, content-free (kinds, stages, apps and dates), and longer than notifications themselves.
 */
@Composable
fun LifeLedgerScreen(nav: Nav) {
    val vm: LedgerViewModel = viewModel(factory = RiyoViewModels.Factory)
    val life by vm.life.collectAsStateWithLifecycle()
    val month by vm.month.collectAsStateWithLifecycle()
    val c = RiyoTheme.colors
    val title = "${month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${month.year}"

    RiyoScaffold(title = "Life ledger", onBack = nav::back,
        subtitle = "Your digital life as real events. Kinds, stages and dates only, never message text.",
        header = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { vm.month.value = month.minusMonths(1) }) { Text("‹ Earlier") }
                Text(title, style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                if (month < java.time.YearMonth.now()) TextButton(onClick = { vm.month.value = month.plusMonths(1) }) { Text("Later ›") }
            }
        }) {
        val m = life ?: return@RiyoScaffold
        if (m.events.isEmpty()) {
            item { RiyoEmptyState("Nothing recorded for $title", "Parcels, rides, trips and payments Riyo understands will appear here as they happen.") }
            return@RiyoScaffold
        }
        item {
            RiyoSurface {
                Column {
                    Text("$title in your life", style = MaterialTheme.typography.labelMedium, color = c.textMuted)
                    m.lines.forEach { l -> com.riyo.app.ui.design.RiyoStatLine(l.label) }
                }
            }
        }
        val fmt = DateTimeFormatter.ofPattern("EEE d MMM")
        items(m.events, key = { it.id }) { e -> LedgerRow(e, fmt) }
    }
}

private fun EventKind.ledgerGlyph(): RiyoGlyph = when (this) {
    EventKind.DELIVERY, EventKind.FOOD, EventKind.RETURN -> RiyoGlyphs.Delivery
    EventKind.RIDE, EventKind.TRAVEL, EventKind.STAY -> RiyoGlyphs.Travel
    EventKind.PAYMENT, EventKind.TRANSACTION -> RiyoGlyphs.Money
    EventKind.MEETING, EventKind.SERVICE, EventKind.APPLICATION -> RiyoGlyphs.Calendar
}

@Composable
private fun LedgerRow(e: LedgerEvent, fmt: DateTimeFormatter) {
    val c = RiyoTheme.colors
    val day = Instant.ofEpochMilli(e.updatedAt).atZone(ZoneId.systemDefault()).format(fmt)
    Box(Modifier.padding(vertical = 4.dp)) {
        RiyoSurface(padding = PaddingValues(RiyoSpacing.m)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RiyoIconTile(e.kind.ledgerGlyph(), if (e.done) c.success else c.teal, size = 36.dp)
                Spacer(Modifier.width(RiyoSpacing.s))
                Column(Modifier.weight(1f)) {
                    Text(com.riyo.app.domain.engine.EventFreshness.status(e.stage, e.updatedAt, System.currentTimeMillis()).let { st ->
                        // History keeps the truth: finished, cancelled, or the last known stage of one that went quiet.
                        if (st == com.riyo.app.domain.engine.EventStatus.STALE) "${e.kind.label} · last known: ${e.stage.label} · went quiet" else "${e.kind.label} · ${e.stage.label}"
                    }, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
                    Text("${e.appName} · $day" + if (e.updates > 1) " · ${e.updates} updates" else "", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                }
            }
        }
    }
}
