package com.riyo.app.ui.screens

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.SpaceTreatment
import com.riyo.app.ui.ModesViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.components.CategoryBadge
import com.riyo.app.ui.components.CustomSpaceBadge
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel

/**
 * Settings → Attention & modes. Explains the modes and lets the user adjust how each mode treats
 * each Space. Switching modes happens on Home only; this screen does not duplicate the selector.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModesScreen(nav: Nav) {
    val vm: ModesViewModel = viewModel(factory = RiyoViewModels.Factory)
    val state by vm.state.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(AttentionMode.FOCUS.name) }
    val mode = AttentionMode.fromName(editing)
    val settings = state.current.settings

    val co: com.riyo.app.ui.ContactsOnlyViewModel = viewModel(factory = RiyoViewModels.Factory)
    val coCard by co.card.collectAsStateWithLifecycle()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { co.refresh(); onPauseOrDispose { } }
    fun contactsGranted() = androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.READ_CONTACTS) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED
    val coActions = object : ContactsOnlyActions {
        override fun switchOn(choice: com.riyo.app.domain.engine.TimerChoice) = co.switchOn(choice).let { }
        override fun switchOff() = co.switchOff().let { }
        // The contacts permission is asked only on Riyo's access screen, never as a dialog from here (A19-3(c)).
        override fun setStarred(on: Boolean) { if (on && !contactsGranted()) nav.to(com.riyo.app.ui.Routes.ACCESS) else co.setStarred(on) }
        override fun choosePeople() { if (!contactsGranted()) nav.to(com.riyo.app.ui.Routes.ACCESS) else nav.to(com.riyo.app.ui.Routes.CONTACTS_ONLY_PEOPLE) }
        override fun openAccess() = nav.to(com.riyo.app.ui.Routes.ACCESS)
        override fun openDndGuide() {
            // A user tap only. Riyo opens a Settings page and changes nothing; if no page opens, the written steps are shown.
            if (!com.riyo.app.service.DndGuide.open(ctx)) android.widget.Toast.makeText(ctx, com.riyo.app.domain.engine.ContactsOnlyCopy.GUIDE_FALLBACK, android.widget.Toast.LENGTH_LONG).show()
            co.dismissGuide()
        }
        override fun dismissGuide() = co.dismissGuide().let { }
        override fun add(key: String) {}
        override fun remove(key: String) {}
        override fun search(q: String) {}
    }
    RiyoScaffold(title = "Attention & modes", onBack = nav::back) {
        coCard?.let { m -> item(key = "contacts-only") { ContactsOnlyCard(m, coActions) } }
        item {
            RiyoCard {
                Text("You're in ${state.current.mode.label}", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "A mode changes how Riyo arranges your attention inside Riyo: what comes forward, what waits for later, " +
                        "and what stays quiet. Choose one here; Home offers Focus and Wind down when they'd help.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                androidx.compose.foundation.layout.Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                    AttentionMode.entries.forEach { m -> com.riyo.app.ui.design.RiyoChip(m.label, state.current.mode == m, onClick = { vm.switchTo(m) }) }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Riyo does not silence your phone or change Do Not Disturb. Everything is still captured and kept in History.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    com.riyo.app.domain.engine.ContactsOnlyCopy.MODES_SENTENCE,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item { SectionLabel("The modes", Modifier.padding(start = 4.dp, top = 8.dp)) }
        AttentionMode.entries.forEach { m ->
            item(key = "m-${m.name}") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
                    Text(m.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.width(88.dp))
                    Text(m.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            RiyoCard(modifier = Modifier.padding(top = 8.dp)) {
                Text("Always comes through", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Security alerts, suspicious activity and failed payments; anything you pinned; things due soon; " +
                        "and your Prioritize rules. No mode can hold these back.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        item { SectionLabel("Adjust a mode", Modifier.padding(start = 4.dp, top = 12.dp)) }
        val adjustable = AttentionMode.entries - AttentionMode.NORMAL
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                adjustable.forEachIndexed { i, m ->
                    SegmentedButton(
                        selected = m == mode,
                        onClick = { editing = m.name },
                        shape = SegmentedButtonDefaults.itemShape(i, adjustable.size),
                    ) { Text(m.label, maxLines = 1) }
                }
            }
        }

        val spaces = (Category.DEFAULT_SPACES + Category.OTHER).map { it.name } + state.catalog.enabledCustom.map { it.id }
        spaces.forEach { id ->
            item(key = "t-${mode.name}-$id") {
                val custom = state.catalog.custom(id)
                val category = Category.entries.firstOrNull { it.name == id }
                RiyoCard(modifier = Modifier.padding(vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (custom != null) CustomSpaceBadge(custom, 28.dp) else if (category != null) CategoryBadge(category, 28.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(custom?.name ?: category?.label ?: id, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        if (settings.isAdjusted(mode, id)) {
                            Text("Adjusted", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    val current = settings.treatmentFor(mode, id)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        SpaceTreatment.entries.forEachIndexed { i, t ->
                            SegmentedButton(
                                selected = t == current,
                                onClick = { vm.setTreatment(mode, id, t) },
                                shape = SegmentedButtonDefaults.itemShape(i, SpaceTreatment.entries.size),
                            ) { Text(t.label, maxLines = 1) }
                        }
                    }
                }
            }
        }

        item {
            TextButton(onClick = { vm.resetMode(mode) }, modifier = Modifier.padding(top = 4.dp)) {
                Text("Reset ${mode.label} to defaults")
            }
        }
    }
}
