package com.riyo.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.behaviour.LearningBoundary
import com.riyo.app.domain.engine.LearningExplainer
import com.riyo.app.ui.components.AppIcon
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
    val learning: com.riyo.app.ui.LearningViewModel = viewModel(factory = RiyoViewModels.Factory)
    val learned by learning.learned.collectAsStateWithLifecycle()
    val patterns by learning.movePatterns.collectAsStateWithLifecycle()
    val mirror: com.riyo.app.ui.MirrorViewModel = viewModel(factory = RiyoViewModels.Factory)
    val mirrorOff by mirror.switchedOff.collectAsStateWithLifecycle()
    var confirmReset by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val c = RiyoTheme.colors
    RiyoScaffold(title = "What Riyo has learned", onBack = nav::back,
        subtitle = "The patterns Riyo uses, the evidence behind each, and a way to make it forget.") {
        if (!s.loaded) return@RiyoScaffold

        item(key = "habits-label") { SrioLabel("Your habits and routines") }
        when {
            !s.usageOn -> item(key = "habits-off") {
                RiyoCard {
                    Text("Riyo learns habits from when you use your apps (never what you do in them). That needs Behaviour measurement in Fio.",
                        style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                    TextButton(onClick = { nav.to(Routes.SRIO) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("Open Fio", color = c.teal) }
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
                LearnedRow(learnedPersonTitle(p.name, p.group, p.appName, com.riyo.app.domain.engine.PrivacyPresentationPolicy.hideNames), p.line,
                    learnedForgetLabel(p.name, com.riyo.app.domain.engine.PrivacyPresentationPolicy.hideNames)) { vm.forgetPerson(p.pkg, p.key) }
            }
        }
        item(key = "priority") {
            TextButton(onClick = { nav.to(Routes.settings(SettingsSection.PRIORITY)) }) { Text("Choose your priority people & chats", color = c.teal) }
        }

        // Contract v4 Decision 11: what Riyo inferred from your feedback, per app and person, and Reset. Inferred, never confirmed.
        item(key = "patterns-label") { SrioLabel("Learned patterns", "Inferred") }
        if (learned.isEmpty() && patterns.isEmpty()) {
            item {
                Text("Nothing yet. Patterns appear after you've interacted with a few notifications.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
        items(patterns, key = { "m$it" }) { p ->
            Text(p, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
        }
        items(learned, key = { "l${it.packageName}|${it.sender}" }) { p ->
            RiyoCard(contentPadding = PaddingValues(16.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val shownLearned = if (p.sender != null && com.riyo.app.domain.engine.PrivacyPresentationPolicy.hideNames) com.riyo.app.domain.engine.RuleText.SOMEONE else p.displayName
                    AppIcon(p.packageName, shownLearned, 32.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(shownLearned, style = MaterialTheme.typography.titleSmall)
                        Text(LearningExplainer.describe(p.snapshot),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        when {
                            p.adjustment > 0 -> "Higher"
                            p.adjustment < 0 -> "Lower"
                            else -> "—"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = when {
                            p.adjustment > 0 -> MaterialTheme.colorScheme.primary
                            p.adjustment < 0 -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
        item {
            TextButton(onClick = { confirmReset = true }, modifier = Modifier.padding(top = 12.dp)) {
                Text("Reset everything Riyo has learned")
            }
        }

        // Phase 2C-1 (Freeze §21, P11): Mirror observations you marked "Not true" in two weeks; reversible here.
        if (mirrorOff.isNotEmpty()) {
            item(key = "mirror-label") { SrioLabel("Your week") }
            items(mirrorOff, key = { "mirror-${it.name}" }) { t ->
                RiyoCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t.definition, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
                            Text("Not shown: you marked it \"Not true\" in two weeks.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                        }
                        TextButton(onClick = { mirror.reEnable(t) }) { Text("Show again", color = c.teal) }
                    }
                }
            }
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
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset learning?") },
            text = { Text("Riyo forgets the patterns it noticed and the suggestions it made. Your rules are kept.") },
            confirmButton = { TextButton(onClick = { learning.resetLearning(); confirmReset = false }) { Text("Reset") } },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
        )
    }
}

/** Hide names (Decision 10): the name is neither printed nor spoken; the approved masked form stands in (DV-20). */
internal fun learnedPersonTitle(name: String, group: Boolean, appName: String, hide: Boolean): String =
    if (hide) "${com.riyo.app.domain.engine.RuleText.SOMEONE} · $appName" else "$name${if (group) " (group)" else ""} · $appName"

internal fun learnedForgetLabel(name: String, hide: Boolean): String =
    "Forget what Riyo learned about ${if (hide) com.riyo.app.domain.engine.RuleText.SOMEONE else name}"

@Composable
internal fun LearnedRow(title: String, evidence: String, forgetLabel: String, onForget: () -> Unit) {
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
