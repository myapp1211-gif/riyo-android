package com.riyo.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.behaviour.LearningBoundary
import com.riyo.app.ui.LearnedViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.Routes
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.theme.RiyoTheme

/**
 * What Riyo has learned: every pattern it uses, why it believes it, and a Forget. Mirror, not judge: what you do,
 * never whether it is good. A forgotten habit never comes back; a forgotten person starts again from zero.
 */
@Composable
fun LearnedScreen(nav: Nav) {
    val vm: LearnedViewModel = viewModel(factory = RiyoViewModels.Factory)
    val s by vm.state.collectAsStateWithLifecycle()
    val c = RiyoTheme.colors
    RiyoScaffold(title = "What Riyo has learned", onBack = nav::back,
        subtitle = "The patterns Riyo uses, the evidence behind each, and a way to make it forget.") {
        if (!s.loaded) return@RiyoScaffold

        item(key = "habits-label") { SrioLabel("Your habits and routines") }
        when {
            !s.usageOn -> item(key = "habits-off") {
                RiyoCard {
                    Text("Riyo learns habits from when you use your apps (never what you do in them). That needs Behaviour measurement in Srio.",
                        style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                    TextButton(onClick = { nav.to(Routes.SRIO) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("Open Srio", color = c.teal) }
                }
            }
            s.habits.isEmpty() -> item(key = "habits-none") {
                RiyoCard { Text("Nothing steady yet. Riyo needs about a week of your days before it calls anything a habit.", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary) }
            }
            else -> s.habits.forEach { h ->
                item(key = "h-${h.habit.key}") {
                    LearnedRow(h.line, h.evidence, "Forget this habit") { vm.forgetHabit(h.habit.key) }
                }
            }
        }

        item(key = "people-label") { SrioLabel("People and chats") }
        if (s.people.isEmpty()) item(key = "people-none") {
            RiyoCard { Text("Riyo learns who you answer from how you treat their notifications. Nothing to show yet.", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary) }
        } else s.people.forEach { p ->
            item(key = "p-${p.pkg}-${p.key}") {
                LearnedRow("${p.name}${if (p.group) " (group)" else ""} · ${p.appName}", p.line, "Forget what Riyo learned about ${p.name}") { vm.forgetPerson(p.pkg, p.key) }
            }
        }
        item(key = "priority") {
            TextButton(onClick = { nav.to(Routes.settings(SettingsSection.PRIORITY)) }) { Text("Choose your priority people & chats", color = c.teal) }
        }

        item(key = "never") {
            SrioLabel("What Riyo never learns")
            RiyoCard {
                LearningBoundary.NEVER.forEach { line ->
                    Text("•  $line", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(vertical = 2.dp))
                }
                Text("Everything stays on this phone. Riyo has no internet access.", style = MaterialTheme.typography.bodySmall, color = c.textMuted,
                    modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun LearnedRow(title: String, evidence: String, forgetLabel: String, onForget: () -> Unit) {
    val c = RiyoTheme.colors
    RiyoCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
                Text(evidence, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onForget, modifier = Modifier.semantics { contentDescription = forgetLabel }) { Text("Forget", color = c.teal) }
        }
    }
}
