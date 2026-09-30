package com.riyo.app.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.ui.InsightsViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel
import com.riyo.app.ui.theme.tint

@Composable
fun InsightsScreen(nav: Nav) {
    val vm: InsightsViewModel = viewModel(factory = RiyoViewModels.Factory)
    val s by vm.state.collectAsStateWithLifecycle()

    RiyoScaffold(title = "Insights", onBack = nav::back) {
        item {
            RiyoCard {
                Text("This week", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (s.weekFiltered > 0) "Riyo filtered ${s.weekFiltered} low-value notification${if (s.weekFiltered == 1) "" else "s"}."
                    else "Nothing filtered yet this week.",
                    style = MaterialTheme.typography.headlineSmall,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Those are interruptions you didn't need to look at. The goal isn't more time in Riyo; it's fewer reasons to pick up your phone.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item { SectionLabel("Today", Modifier.padding(start = 4.dp)) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Stat("${s.today}", "received", Modifier.weight(1f))
                Stat("${s.todayImportant}", "important", Modifier.weight(1f))
                Stat("${s.todayFiltered}", "filtered", Modifier.weight(1f))
            }
        }

        item { SectionLabel("Last 7 days", Modifier.padding(start = 4.dp)) }
        item {
            RiyoCard {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${s.avgPerDay}", style = MaterialTheme.typography.displaySmall)
                    Spacer(Modifier.width(8.dp))
                    Text("per day on average" + if (s.daysOfData in 1..6) " (${s.daysOfData} day${if (s.daysOfData == 1) "" else "s"} of data)" else "",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp))
                }
                Spacer(Modifier.height(16.dp))
                val max = (s.perDay.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
                Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    s.perDay.forEachIndexed { i, (label, count) ->
                        val frac by animateFloatAsState(count / max.toFloat(), tween(500), label = "bar$i")
                        Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom) {
                            Box(
                                Modifier.fillMaxWidth().fillMaxHeight(0.82f * frac + 0.02f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (i == s.perDay.lastIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer)
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        // The metric that matters: how often you reacted to a notification.
        item { SectionLabel("Reacting to notifications", Modifier.padding(start = 4.dp)) }
        item {
            RiyoCard {
                Text("${s.weekReactions}", style = MaterialTheme.typography.displaySmall)
                Text(
                    "times this week you tapped or swiped away a notification in the shade" +
                        if (s.weekReactionsToNoise > 0) ", ${s.weekReactionsToNoise} of them for things Riyo had already filtered." else ".",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Lower is better. When Riyo is working, you react less and check Home when you choose to. " +
                        "This counts only notifications Riyo stored; it isn't a full screen-time measure.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (s.reactionsPerDay.any { it.second > 0 }) {
                    Spacer(Modifier.height(12.dp))
                    val maxR = (s.reactionsPerDay.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
                    s.reactionsPerDay.forEach { (d, c) -> BarRow(d, c, c / maxR.toFloat(), MaterialTheme.colorScheme.secondary) }
                }
            }
        }

        if (s.bySpace.isNotEmpty()) {
            item { SectionLabel("By Space", Modifier.padding(start = 4.dp)) }
            item {
                RiyoCard {
                    val max = s.bySpace.first().second.coerceAtLeast(1)
                    s.bySpace.forEach { (space, count) ->
                        BarRow("${space.emoji} ${space.shortLabel}", count, count / max.toFloat(), space.tint())
                    }
                }
            }
        }

        if (s.importantSenders.isNotEmpty()) {
            item { SectionLabel("Who mattered most", Modifier.padding(start = 4.dp)) }
            item {
                RiyoCard {
                    val max = s.importantSenders.first().second.coerceAtLeast(1)
                    s.importantSenders.forEach { (who, count) ->
                        BarRow(who, count, count / max.toFloat(), MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        if (s.mostFilteredApps.isNotEmpty()) {
            item { SectionLabel("Noisiest apps", Modifier.padding(start = 4.dp)) }
            item {
                RiyoCard {
                    val max = s.mostFilteredApps.first().second.coerceAtLeast(1)
                    s.mostFilteredApps.forEach { (app, count) ->
                        BarRow(app, count, count / max.toFloat(), MaterialTheme.colorScheme.outline)
                    }
                }
            }
        }

        if (s.mutedApps.isNotEmpty()) {
            item { SectionLabel("Muted by you", Modifier.padding(start = 4.dp)) }
            item {
                RiyoCard {
                    Text(s.mutedApps.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        item {
            Text(
                "All numbers are computed on this phone from data Riyo already has. Nothing is tracked or uploaded.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 20.dp),
            )
        }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    RiyoCard(modifier = modifier) {
        Text(value, style = MaterialTheme.typography.headlineMedium)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun BarRow(label: String, count: Int, fraction: Float, color: Color) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Row {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text("$count", style = MaterialTheme.typography.labelLarge)
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            Box(Modifier.fillMaxWidth(fraction.coerceIn(0.02f, 1f)).height(6.dp).clip(RoundedCornerShape(3.dp)).background(color))
        }
    }
}
