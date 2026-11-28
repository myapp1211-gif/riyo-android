package com.riyo.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.engine.ContactsOnly
import com.riyo.app.domain.engine.ContactsOnlyCopy
import com.riyo.app.domain.engine.ContactsOnlyState
import com.riyo.app.domain.engine.TimerChoice
import com.riyo.app.ui.components.RiyoCard
import java.time.ZoneId

/*
 * A19 screens, stateless so every state is testable. Nothing here shows a notification's text: the only strings are Riyo's own copy
 * and the names the user picked (initials only with "Hide names on Home" on, A19-11). No permission is requested from here: the
 * contacts permission is asked only on Riyo's access screen (A19-3(c)).
 */

interface ContactsOnlyActions {
    fun switchOn(choice: TimerChoice)
    fun switchOff()
    fun setStarred(on: Boolean)
    fun choosePeople()
    fun openAccess()
    fun openDndGuide()
    fun dismissGuide()
    fun add(key: String)
    fun remove(key: String)
    fun search(q: String)
}

data class ContactsOnlyCardModel(
    val state: ContactsOnlyState, val zone: ZoneId, val includeStarred: Boolean, val allowedCount: Int, val choice: TimerChoice,
    val guideVisible: Boolean, val refusal: ContactsOnly.Block?, val permissionGranted: Boolean,
)

enum class PersonStatus { ALLOWED, NOT_ALLOWED, MISSING }
data class PickerRow(val key: String, val name: String, val status: PersonStatus, val muted: Boolean = false, val sameNameCount: Int = 1)
data class PickerModel(
    val hideNames: Boolean, val permissionGranted: Boolean, val count: Int, val query: String,
    val allowed: List<PickerRow>, val results: List<PickerRow>, val notice: String? = null,
)

private val MIN_TARGET = 48.dp

@Composable
private fun Target(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = MIN_TARGET)) { Text(text) }
}

@Composable
fun ContactsOnlyCard(model: ContactsOnlyCardModel, actions: ContactsOnlyActions) {
    var choice by rememberSaveable { mutableStateOf(model.choice.name) }
    val picked = TimerChoice.fromName(choice)
    val state = model.state
    RiyoCard(modifier = Modifier.padding(bottom = 8.dp)) {
        Text(ContactsOnlyCopy.TITLE, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(ContactsOnlyCopy.SUBTITLE, style = MaterialTheme.typography.bodyMedium)
        ContactsOnlyCopy.modeLine(state, model.zone)?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(8.dp))
        if (state == ContactsOnlyState.Off) {
            listOf(TimerChoice.ONE_HOUR to ContactsOnlyCopy.TIMER_HOUR, TimerChoice.UNTIL_EIGHT to ContactsOnlyCopy.TIMER_EIGHT, TimerChoice.UNTIL_OFF to ContactsOnlyCopy.TIMER_OFF).forEach { (c, label) ->
                Row(Modifier.fillMaxWidth().heightIn(min = MIN_TARGET).selectable(selected = picked == c, role = Role.RadioButton, onClick = { choice = c.name }),
                    verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = picked == c, onClick = null)
                    Spacer(Modifier.width(8.dp))
                    Text(label, style = MaterialTheme.typography.bodyLarge)
                }
            }
            model.refusal?.let { Text(ContactsOnlyCopy.refusal(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
            Target(ContactsOnlyCopy.TURN_ON) { actions.switchOn(picked) }
        } else {
            Target(ContactsOnlyCopy.TURN_OFF) { actions.switchOff() }
        }
        Spacer(Modifier.height(4.dp))
        // The whole row is the switch: one 48 dp target that TalkBack reads with its label and state.
        Row(Modifier.fillMaxWidth().heightIn(min = MIN_TARGET).toggleable(value = model.includeStarred, role = Role.Switch, onValueChange = { actions.setStarred(it) }),
            verticalAlignment = Alignment.CenterVertically) {
            Text(ContactsOnlyCopy.STARRED, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            com.riyo.app.ui.design.RiyoDomainSwitch(checked = model.includeStarred, onChange = null) // Look 2 (E-21)
        }
        Row(Modifier.fillMaxWidth().heightIn(min = MIN_TARGET).clickable(onClick = actions::choosePeople), verticalAlignment = Alignment.CenterVertically) {
            Text(ContactsOnlyCopy.CHOOSE, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(if (model.allowedCount == 0) "0 of ${ContactsOnly.MAX_ALLOWED}" else "${model.allowedCount} of ${ContactsOnly.MAX_ALLOWED}", style = MaterialTheme.typography.bodyMedium)
        }
        if (model.allowedCount == 0) Text(ContactsOnlyCopy.EMPTY, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!model.permissionGranted) {
            Spacer(Modifier.height(4.dp))
            Text(ContactsOnlyCopy.NO_PERMISSION, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(8.dp))
        Text(ContactsOnlyCopy.STAYS_ON_PHONE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (model.guideVisible) {
            Spacer(Modifier.height(8.dp))
            Text(ContactsOnlyCopy.GUIDE_BODY, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Target(ContactsOnlyCopy.GUIDE_ACTION) { actions.openDndGuide() }
                Target(ContactsOnlyCopy.GUIDE_DISMISS) { actions.dismissGuide() }
            }
        } else if (state != ContactsOnlyState.Off) {
            Target(ContactsOnlyCopy.GUIDE_REOPEN) { actions.openDndGuide() }
        }
        Spacer(Modifier.height(8.dp))
        Text(ContactsOnlyCopy.LIMITS_TITLE, style = MaterialTheme.typography.titleSmall)
        ContactsOnlyCopy.LIMITS.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)) }
    }
}

/** The label for a person: the name, or only initials with Hide names on (A19-11). */
private fun label(hide: Boolean, name: String) = if (hide) ContactsOnlyCopy.initials(name) else name.ifBlank { "Someone you chose" }

@Composable
private fun PersonRow(r: PickerRow, hide: Boolean, actions: ContactsOnlyActions) {
    val who = label(hide, r.name)
    // owner-approved wording 24 Oct (A19_STRINGS_APPROVAL_SHEET_V2): the screen-reader texts ("allowed", "not allowed", "no longer in your contacts"), "Someone you chose", "N of 50".
    val state = when (r.status) { PersonStatus.ALLOWED -> "allowed"; PersonStatus.MISSING -> "allowed, no longer in your contacts"; PersonStatus.NOT_ALLOWED -> "not allowed" }
    Row(Modifier.fillMaxWidth().heightIn(min = MIN_TARGET).semantics(mergeDescendants = true) { contentDescription = "$who, $state" }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(who, style = MaterialTheme.typography.bodyLarge)
            if (r.status == PersonStatus.MISSING) Text(ContactsOnlyCopy.NO_LONGER, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            if (r.muted) Text(ContactsOnlyCopy.MUTED, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (r.sameNameCount > 1) Text(
                // owner-approved wording 24 Oct (A19_STRINGS_APPROVAL_SHEET_V2) (the count is by full name, so no name is shown with Hide names on).
                ContactsOnlyCopy.sameNameNote(r.sameNameCount, if (hide) null else r.name),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (r.status == PersonStatus.NOT_ALLOWED) Target(ContactsOnlyCopy.ADD) { actions.add(r.key) } else Target(ContactsOnlyCopy.REMOVE) { actions.remove(r.key) }
    }
}

/** "Choose people": the chosen list, then the phone's contacts by search. Initials only with Hide names on. */
@Composable
fun ContactsOnlyPeopleContent(model: PickerModel, actions: ContactsOnlyActions) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Text("${model.count} of ${ContactsOnly.MAX_ALLOWED}", style = MaterialTheme.typography.titleSmall)
        Text(ContactsOnlyCopy.PICKER_PRIVACY, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!model.permissionGranted) {
            Spacer(Modifier.height(8.dp))
            Text(ContactsOnlyCopy.NO_PERMISSION, style = MaterialTheme.typography.bodyMedium)
            Target(ContactsOnlyCopy.OPEN_ACCESS) { actions.openAccess() }       // Riyo's access screen; never a system dialog from here
        } else {
            OutlinedTextField(value = model.query, onValueChange = actions::search, label = { Text(ContactsOnlyCopy.SEARCH_HINT) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        model.notice?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
        if (model.allowed.isEmpty()) Text(ContactsOnlyCopy.EMPTY, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        model.allowed.forEach { PersonRow(it, model.hideNames, actions) }
        if (model.results.isNotEmpty()) { Spacer(Modifier.height(8.dp)); model.results.forEach { PersonRow(it, model.hideNames, actions) } }
    }
}
