package com.riyo.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.AppAttention
import com.riyo.app.ui.Nav
import com.riyo.app.ui.ProfileViewModel
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.Routes
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel

/**
 * Settings → Your attention profile. Control and transparency: what you told Riyo (never how many
 * notifications you got), and a quick way to say which people and apps matter.
 */
@Composable
fun ProfileScreen(nav: Nav) {
    val vm: ProfileViewModel = viewModel(factory = RiyoViewModels.Factory)
    val state by vm.state.collectAsStateWithLifecycle()
    val p = state.profile

    RiyoScaffold(title = "Your attention profile", onBack = nav::back) {
        item {
            RiyoCard {
                listOf(
                    "Important people" to p.importantPeople,
                    "Important conversations" to p.importantConversations,
                    "Priority apps" to p.priorityApps,
                    "Quiet apps" to p.quietApps,
                    "Ignored apps" to p.ignoredApps,
                    "Rules you've made" to p.rulesCreated,
                    "Suggestions waiting for you" to p.learningSuggestions,
                ).forEach { (label, n) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Text("$n", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        item {
            Row {
                androidx.compose.material3.TextButton(onClick = { nav.to(Routes.APPS) }) { Text("Apps & notifications") }
                androidx.compose.material3.TextButton(onClick = { nav.to(Routes.LEARNING) }) { Text("Rules & suggestions") }
            }
        }

        item { SectionLabel("People who should reach you", Modifier.padding(start = 4.dp, top = 8.dp)) }
        if (state.people.isEmpty()) {
            item {
                Text("People appear here once Riyo has seen messages from them.", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
        state.people.forEach { person ->
            item(key = "p-${person.packageName}-${person.name}") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(person.packageName, person.appName, 28.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(priorityRowName(person.name), style = MaterialTheme.typography.bodyLarge)
                        Text(person.appName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    com.riyo.app.ui.design.RiyoDomainSwitch(checked = person.prioritized, onChange = { vm.togglePerson(person) }) // Look 2 (E-21)
                }
            }
        }

        item { SectionLabel("Priority apps", Modifier.padding(start = 4.dp, top = 12.dp)) }
        state.apps.forEach { app ->
            item(key = "a-${app.packageName}") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(app.packageName, app.appName, 28.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(app.appName, style = MaterialTheme.typography.bodyLarge)
                        Text(app.attention.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    com.riyo.app.ui.design.RiyoDomainSwitch( // Look 2 (E-21): 44 x 26 on shared pages
                        checked = app.attention == AppAttention.PRIORITY,
                        enabled = app.collect && (app.attention == AppAttention.PRIORITY || app.attention == AppAttention.NORMAL),
                        onChange = { vm.toggleApp(app) },
                    )
                }
            }
        }
        item {
            Text(
                "A priority person or app is a default, not a verdict: Riyo still reads each message, and a greeting stays a greeting. " +
                    "Quiet and Ignore are set in Apps & notifications.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
            )
        }
    }
}
