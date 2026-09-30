package com.riyo.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.LearningExplainer
import com.riyo.app.domain.engine.RuleText
import com.riyo.app.ui.components.formatRelative
import com.riyo.app.ui.LearningViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel

/**
 * Learning & preferences (the existing Settings screen), in three clearly separate parts:
 * YOUR RULES (what you told Riyo; they always win), LEARNED PATTERNS (what Riyo noticed; no effect
 * on where things go), and SUGGESTIONS (the only way a pattern becomes a rule: Always do this).
 */
@Composable
fun LearningScreen(nav: Nav) {
    val vm: LearningViewModel = viewModel(factory = RiyoViewModels.Factory)
    val learned by vm.learned.collectAsStateWithLifecycle()
    val ruleLines by vm.ruleLines.collectAsStateWithLifecycle()
    val patterns by vm.movePatterns.collectAsStateWithLifecycle()
    val suggestions by vm.suggestions.collectAsStateWithLifecycle()
    val prioritySuggestions by vm.prioritySuggestions.collectAsStateWithLifecycle()
    val ruleChanges by vm.ruleChanges.collectAsStateWithLifecycle()
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    var confirmReset by remember { mutableStateOf(false) }

    RiyoScaffold(title = "Learning & preferences", onBack = nav::back) {
        item {
            Text(
                "Your rules are things you told Riyo. Riyo also notices patterns in what you open, swipe away and move, " +
                    "but a pattern never becomes a rule unless you say so. Everything stays on this phone.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        // ---- Suggestions first: they are the only thing asking for a decision.
        if (suggestions.isNotEmpty() || prioritySuggestions.isNotEmpty()) {
            item { SectionLabel("Suggestions", Modifier.padding(start = 4.dp)) }
            // People and conversations you keep acting on. Only Yes creates a rule; No is remembered.
            items(prioritySuggestions, key = { "p${it.packageName}|${it.key}" }) { s ->
                RiyoCard(modifier = Modifier.padding(vertical = 4.dp)) {
                    Text(s.question, style = MaterialTheme.typography.bodyLarge)
                    Text(s.appName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { vm.declinePriority(s) }) { Text("No") }
                        TextButton(onClick = { vm.acceptPriority(s) }) { Text("Yes") }
                    }
                }
            }
        }
        if (suggestions.isNotEmpty()) {
            items(suggestions, key = { "s${it.packageName}|${it.toSpaceId}" }) { s ->
                RiyoCard(modifier = Modifier.padding(vertical = 4.dp)) {
                    Text(s.question, style = MaterialTheme.typography.bodyLarge)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { vm.decline(s) }) { Text("Not now") }
                        TextButton(onClick = { vm.accept(s) }) { Text("Always do this") }
                    }
                }
            }
        }

        // ---- Recent changes to your rules, with Undo (the last few; older ones stay in the log).
        val recent = ruleChanges.take(8)
        if (recent.isNotEmpty()) {
            item { SectionLabel("Recent changes", Modifier.padding(start = 4.dp)) }
            items(recent, key = { "c${it.id}" }) { ch ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text((if (ch.added) "Added: " else "Removed: ") + RuleText.describe(ch.rule, catalog).text, style = MaterialTheme.typography.bodyMedium)
                        Text(formatRelative(ch.at) + if (ch.undone) " · undone" else "", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!ch.undone) TextButton(onClick = { vm.undo(ch) }) { Text("Undo") }
                }
            }
        }

        // ---- Your rules: explicit, always stronger than anything learned.
        item { SectionLabel("Your rules", Modifier.padding(start = 4.dp)) }
        if (ruleLines.isEmpty()) {
            item {
                Text("No rules yet. Use Move to Space → “Future notifications from…”, or open Apps & notifications.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
        items(ruleLines, key = { "r${it.first.id}" }) { (rule, line) ->
            RiyoCard(contentPadding = PaddingValues(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(line.text, style = MaterialTheme.typography.titleSmall)
                        line.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    IconButton(onClick = { vm.removeRule(rule.id) }) { Icon(Icons.Outlined.Close, "Remove rule") }
                }
            }
        }

        // ---- Learned patterns: what Riyo noticed. Shown so it is never a black box.
        item { SectionLabel("Learned patterns", Modifier.padding(start = 4.dp)) }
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
                    AppIcon(p.packageName, p.displayName, 32.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.displayName, style = MaterialTheme.typography.titleSmall)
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
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset learning?") },
            text = { Text("Riyo forgets the patterns it noticed and the suggestions it made. Your rules are kept.") },
            confirmButton = { TextButton(onClick = { vm.resetLearning(); confirmReset = false }) { Text("Reset") } },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
        )
    }
}
