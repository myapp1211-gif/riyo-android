package com.riyo.app.ui.screens

import com.riyo.app.ui.design.RiyoIcons

import com.riyo.app.domain.engine.Reminders
import com.riyo.app.domain.model.ReminderKind
import com.riyo.app.domain.model.AttentionLabel
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.domain.engine.Explainer
import com.riyo.app.domain.engine.Money
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.SuggestedAction
import com.riyo.app.service.ActiveNotificationCache
import com.riyo.app.ui.Nav
import com.riyo.app.ui.NotificationDetailViewModel
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.components.CategoryBadge
import com.riyo.app.ui.components.SpaceBadge
import com.riyo.app.ui.components.LevelChip
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel
import com.riyo.app.ui.components.formatRelative
import com.riyo.app.ui.components.dueLabel
import com.riyo.app.ui.components.formatTime
import com.riyo.app.ui.theme.color
import kotlinx.coroutines.launch

@Composable
private fun EventField(label: String, value: String) {
    Row(Modifier.padding(vertical = 3.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(96.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotificationDetailScreen(nav: Nav) {
    val vm: NotificationDetailViewModel = viewModel(factory = RiyoViewModels.Factory)
    val n by vm.notification.collectAsStateWithLifecycle()
    val rules by vm.rules.collectAsStateWithLifecycle()
    val spaceRule by vm.spaceRule.collectAsStateWithLifecycle()
    val learningEvidence by vm.learningEvidence.collectAsStateWithLifecycle()
    val suggestion by vm.spaceSuggestion.collectAsStateWithLifecycle()
    val prioritySuggestion by vm.prioritySuggestion.collectAsStateWithLifecycle()
    val thread by vm.thread.collectAsStateWithLifecycle()
    val trace by vm.trace.collectAsStateWithLifecycle()
    val reminder by vm.reminder.collectAsStateWithLifecycle()
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = rememberSnackbar()
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf(false) }
    var showDetails by remember { mutableStateOf(false) }
    var showMove by remember { mutableStateOf(false) }

    RiyoScaffold(
        title = n?.appName ?: "",
        onBack = nav::back,
        snackbar = snackbar,
        actions = {
            val current = n
            if (current != null) {
                IconButton(onClick = { vm.setPinned(!current.isPinned) }) {
                    Icon(RiyoIcons.Pin, if (current.isPinned) "Unmark important" else "Mark important",
                        tint = if (current.isPinned) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface)
                }
                val resolved = current.state == AttentionState.HANDLED || current.state == AttentionState.DISMISSED
                IconButton(onClick = { vm.setHandled(!resolved); if (!resolved) nav.back() }) {
                    Icon(if (resolved) RiyoIcons.Undo else RiyoIcons.Check, if (resolved) "Reopen" else "Mark handled")
                }
                IconButton(onClick = { confirmDelete = true }) { Icon(RiyoIcons.Delete, "Delete") }
            }
        },
    ) {
        val note = n ?: return@RiyoScaffold

        // The notification itself: who, app, kind, time and the Open-in button. A20: the words are never shown.
        item {
            NotificationDetailCard(note, onOpen = {
                val msg = openInMessage(ActiveNotificationCache.open(context, note.key, note.packageName), note.appName)
                if (msg != null) scope.launch { snackbar.showSnackbar(msg) }
            })
        }

        // Why Riyo surfaced this (or kept it quiet): plain reasons from the reason codes, never a score.
        item { Column {
            val why = Explainer.explain(note, System.currentTimeMillis(), thread = thread)
            SectionLabel(why.heading, Modifier.padding(start = 4.dp))
            RiyoCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SpaceBadge(note.spaceId, catalog, 32.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(why.title, style = MaterialTheme.typography.titleMedium)
                        Text("${catalog.label(note.spaceId)} · ${AttentionLifecycle.effectiveState(note, System.currentTimeMillis()).label}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(12.dp))
                why.because.forEach { r ->
                    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
                        if (why.surfaced) {
                            Icon(RiyoIcons.Check, null, Modifier.size(18.dp).padding(top = 3.dp), tint = note.level.color())
                        } else {
                            Box(Modifier.padding(top = 8.dp).width(5.dp).height(5.dp).clip(RoundedCornerShape(3.dp))
                                .background(note.level.color()))
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(r, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                // Invariant 8: a learned reason is an inference about you: say where it comes from.
                if (com.riyo.app.domain.model.Reason.LEARNED_UP in note.reasonCodes || com.riyo.app.domain.model.Reason.LEARNED_DOWN in note.reasonCodes) {
                    Text("Inferred from your earlier choices on this phone, not something you told Riyo. " +
                        (learningEvidence ?: "Riyo can't show the evidence for this right now."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(spaceSourceLine(note, spaceRule, catalog), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    TextButton(onClick = { showMove = true }) { Text("Move to area") }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Riyo uses simple rules and what it learns from you on this phone. It can be wrong. Your rules always win.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = { showDetails = !showDetails }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                    Text(if (showDetails) "Hide details" else "Details")
                }
                if (showDetails) {
                    // Developer view: the decision chain, layer by layer, and which rule won (no scores).
                    trace?.let { t ->
                        Text("How Riyo decided", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
                        t.steps.forEach { s ->
                            Row(Modifier.padding(vertical = 2.dp)) {
                                Text(s.layer.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(96.dp))
                                Text(s.text, style = MaterialTheme.typography.bodySmall)
                            }
                            // Invariant 8 #2: the counts behind a learned step, right where it is claimed.
                            if (s.layer == com.riyo.app.domain.engine.TraceLayer.LEARNING) learningEvidence?.let { ev ->
                                Text(ev, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 96.dp, bottom = 2.dp))
                            }
                        }
                        if (t.candidates.size > 1) {
                            Text("Rules that matched", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                            t.candidates.forEach { rc ->
                                Text("${if (rc.won) "Applied:" else "Not applied:"} ${com.riyo.app.domain.engine.RuleText.whoOf(rc.rule)}: ${rc.note}", style = MaterialTheme.typography.bodySmall,
                                    color = if (rc.won) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    // Accuracy check: where should this have gone? (Diagnostics compares Riyo with your labels.)
                    Text("Where should this have gone?", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AttentionLabel.entries.forEach { l ->
                            FilterChip(selected = note.expectedLabel == l, onClick = { vm.label(l) }, label = { Text(l.label) })
                        }
                    }
                }
            }
        } }

        // Remind me / snooze: inside Riyo the item comes back to the top of Now at that time.
        if (AttentionLifecycle.effectiveState(note, System.currentTimeMillis()) == AttentionState.OPEN) {
            item { Column {
                SectionLabel("Remind me", Modifier.padding(start = 4.dp))
                val r = reminder
                if (r != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            (if (r.kind == ReminderKind.SNOOZE) "Snoozed until " else "Reminder at ") + "${formatTime(r.remindAt)} · ${formatRelative(r.remindAt)}",
                            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(start = 4.dp),
                        )
                        TextButton(onClick = vm::cancelReminder) { Text("Cancel") }
                    }
                }
                val now = System.currentTimeMillis()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val suggested = Reminders.suggestTime(note, now)
                    val choices = listOfNotNull(suggested?.let { "Before it's due (${formatTime(it)})" to it }) + Reminders.quickTimes(now)
                    choices.forEach { (label, at) ->
                        AssistChip(onClick = {
                            vm.remind(at, ReminderKind.REMIND) { ok ->
                                scope.launch { snackbar.showSnackbar(if (ok) "Riyo will bring this to the top of Now at ${formatTime(at)}" else "That time has passed") }
                            }
                        }, label = { Text(label) })
                    }
                    AssistChip(onClick = {
                        val at = Reminders.quickTimes(now).last().second
                        vm.remind(at, ReminderKind.SNOOZE) { ok -> if (ok) scope.launch { snackbar.showSnackbar("Snoozed until tomorrow at ${formatTime(at)}") } }
                    }, label = { Text("Snooze until tomorrow") })
                }
                Text("Riyo shows it in Now at that time. Phone alerts from Riyo come later.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 2.dp))
            } }
        }

        // One real-world event, several notifications: its updates in order (stages and times only).
        thread?.let { t ->
            item { Column {
                SectionLabel("${t.kind.label} · ${t.stage.label}", Modifier.padding(start = 4.dp))
                RiyoCard {
                    t.items.zip(t.stages).forEach { (item, stage) ->
                        val current = item.id == note.id
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = !current) { nav.notification(item.id) }.padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(
                                if (item.id == t.latest.id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
                            Spacer(Modifier.width(12.dp))
                            Text(stage.label, style = if (current) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f))
                            Text(formatTime(item.postedAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Text(
                        if (note.id == t.latest.id) "Attention shows only the latest update. Earlier ones stay in History."
                        else "A newer update replaced this one in Attention. It stays in History.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            } }
        }

        // What you can do with it: resolve it, or teach Riyo about this person / conversation.
        item { Column {
            SectionLabel("Actions", Modifier.padding(start = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val resolved = note.state == AttentionState.HANDLED || note.state == AttentionState.DISMISSED
                if (!resolved) {
                    AssistChip(onClick = { vm.setHandled(true); nav.back() }, label = { Text("Handled") },
                        leadingIcon = { Icon(RiyoIcons.Check, null, Modifier.size(18.dp)) })
                    AssistChip(onClick = { vm.notImportant() }, label = { Text("Not important") })
                }
                val conv = note.conversation
                if (conv?.isGroup == true) {
                    FilterChip(rules.conversationPrioritized, { vm.toggleConversation() }, { Text("Riyo priority for ${convLabel(conv)}") })
                }
                if (note.sender != null && note.event?.type?.isFinancial != true) {
                    FilterChip(rules.senderPrioritized, { vm.toggleSender(RuleAction.PRIORITIZE) }, { Text("Riyo priority for ${ruleSenderName(note)}") })
                }
            }
        } }

        // "Treat Sales Team as important?": asked after repeated action, never applied without a yes.
        prioritySuggestion?.let { s ->
            item {
                RiyoCard(modifier = Modifier.padding(top = 4.dp)) {
                    Text(if (com.riyo.app.domain.engine.PrivacyPresentationPolicy.hideNames) s.question.replace(s.name, com.riyo.app.domain.engine.RuleText.SOMEONE) else s.question, style = MaterialTheme.typography.bodyLarge)
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { vm.declinePrioritySuggestion(s) }) { Text("No") }
                        TextButton(onClick = {
                            vm.acceptPrioritySuggestion(s)
                            scope.launch { snackbar.showSnackbar("${if (com.riyo.app.domain.engine.PrivacyPresentationPolicy.hideNames) com.riyo.app.domain.engine.RuleText.SOMEONE else s.name} will be treated as important. Greetings still stay quiet.") }
                        }) { Text("Yes") }
                    }
                }
            }
        }

        // Notification → Event: what Riyo understood, clearly labelled as its reading.
        note.event?.let { e -> item { EventUnderstoodCard(note, e) } }

        // Feedback, with a gentle next step instead of a wall of options.
        item { Column {
            SectionLabel("Was this worth your attention?", Modifier.padding(start = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(
                    selected = note.feedback == 1,
                    onClick = { vm.feedback(1) },
                    label = { Text("Useful") },
                    leadingIcon = { Icon(RiyoIcons.MoreLikeThis, null, Modifier.padding(2.dp)) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer),
                )
                FilterChip(
                    selected = note.feedback == -1,
                    onClick = { vm.feedback(-1) },
                    label = { Text("Not useful") },
                    leadingIcon = { Icon(RiyoIcons.NotImportant, null, Modifier.padding(2.dp)) },
                )
            }
            if (note.feedback != 0) {
                val who = com.riyo.app.domain.engine.PrivacyPresentationPolicy.senderName(note) ?: note.appName
                Text(
                    if (note.feedback == 1) "Noted. Riyo will rank $who a little higher. Want it to always surface?"
                    else "Noted. Riyo will rank $who a little lower. Want it gone for good?",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp, start = 4.dp, bottom = 4.dp),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (note.feedback == 1) {
                        if (note.sender != null) AssistChip(onClick = { vm.toggleSender(RuleAction.PRIORITIZE) }, label = { Text("Riyo priority for ${ruleSenderName(note)}") }, enabled = !rules.senderPrioritized)
                        AssistChip(onClick = { vm.toggleApp(RuleAction.PRIORITIZE) }, label = { Text("Riyo priority for ${note.appName}") }, enabled = !rules.appPrioritized)
                    } else {
                        AssistChip(onClick = { vm.toggleIgnoreType() }, label = { Text("Ignore this type") }, enabled = !rules.typeIgnored)
                        if (note.sender != null) AssistChip(onClick = { vm.toggleSender(RuleAction.MUTE) }, label = { Text("Keep ${ruleSenderName(note)} quiet in Riyo") }, enabled = !rules.senderMuted)
                        AssistChip(onClick = { vm.toggleApp(RuleAction.MUTE) }, label = { Text("Keep ${note.appName} quiet in Riyo") }, enabled = !rules.appMuted)
                    }
                }
            }
        } }

        // Teach Riyo
        item { Column {
            SectionLabel("Rules", Modifier.padding(start = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(rules.appPrioritized, { vm.toggleApp(RuleAction.PRIORITIZE) }, { Text("Riyo priority for ${note.appName}") })
                FilterChip(rules.appMuted, { vm.toggleApp(RuleAction.MUTE) }, { Text("Keep ${note.appName} out of Riyo's attention") })   // DV-22, DV-23: APPROVED wording (OWNER-DIOV2-WORDING-1029)
                if (note.sender != null) {
                    FilterChip(rules.senderPrioritized, { vm.toggleSender(RuleAction.PRIORITIZE) }, { Text("Riyo priority for ${ruleSenderName(note)}") })
                    FilterChip(rules.senderMuted, { vm.toggleSender(RuleAction.MUTE) }, { Text("Keep ${ruleSenderName(note)} out of Riyo's attention") })
                    // DIO V1: the user's correction that this chat is a business or service, not someone waiting on them.
                    if (note.conversation?.isGroup != true) {
                        FilterChip(rules.senderNotAPerson, { vm.toggleSender(RuleAction.NOT_A_PERSON) }, { Text("${ruleSenderName(note)}: not a person") })
                    }
                }
                note.conversation?.takeIf { it.isGroup }?.let { conv ->
                    FilterChip(rules.conversationMuted, { vm.toggleConversation(RuleAction.MUTE) }, { Text("Keep ${convLabel(conv)} out of Riyo's attention") })
                }
                FilterChip(rules.typeIgnored, { vm.toggleIgnoreType() }, { Text("Ignore this type (${catalog.label(note.spaceId)} from ${note.appName})") })
                if (note.needsAttention) {
                    AssistChip(onClick = { vm.notImportant() }, label = { Text("Mark not important") })
                }
            }
        } }

        // Learning from corrections: a question, never a silent change.
        suggestion?.let { s ->
            item {
                RiyoCard(modifier = Modifier.padding(top = 12.dp)) {
                    Text(s.question, style = MaterialTheme.typography.bodyLarge)
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { vm.declineSuggestion(s) }) { Text("Not now") }
                        TextButton(onClick = {
                            vm.acceptSuggestion(s)
                            scope.launch { snackbar.showSnackbar("${s.appName} will go to ${s.spaceLabel} from now on") }
                        }) { Text("Always do this") }
                    }
                }
            }
        }

    }

    val moving = n
    if (showMove && moving != null) {
        MoveToSpaceDialog(moving, catalog, onDismiss = { showMove = false }) { target, reach ->
            vm.moveToSpace(target, reach)
            scope.launch {
                snackbar.showSnackbar(moveMessage(moving, catalog.label(target), reach))
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this notification?") },
            text = { Text("It will be removed from Riyo. The original app is not affected.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.delete(); nav.back() }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

/**
 * A20 (message text stored, not displayed): the notification's card. Shows who (Hide names applied), the app, the time and the
 * level, Riyo's own heading, one fixed note, and the Open-in button. It never reads the notification's title or text: Riyo keeps
 * them to sort things (stored, encrypted) and does not show them. Internal so the rules are tested in isolation.
 */
@Composable
internal fun NotificationDetailCard(
    note: com.riyo.app.domain.model.RiyoNotification, onOpen: () -> Unit,
    /** Hide names; an explicit value lets a test avoid the process-wide flag (the app sets it from settings). */
    hide: Boolean = com.riyo.app.domain.engine.PrivacyPresentationPolicy.hideNames,
) {
    RiyoCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(note.packageName, note.appName, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                // App · conversation, then who said it (when Android exposed them). Names follow Hide names (A17).
                val conv = note.conversation?.takeIf { it.isGroup && !hide }
                Text(listOfNotNull(note.appName, conv?.name?.let(com.riyo.app.domain.engine.PrivacyPresentationPolicy::mask)).joinToString(" · "), style = MaterialTheme.typography.titleSmall)
                val from = note.takeIf { it.conversation?.isGroup == true }?.let { com.riyo.app.domain.engine.PrivacyPresentationPolicy.senderName(it, hide) }?.let { "From $it · " } ?: ""
                Text("$from${formatTime(note.postedAt)} · ${formatRelative(note.postedAt)}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LevelChip(note.level, com.riyo.app.domain.engine.ClaimWords.levelLabel(note))         // Invariant 8 #1
        }
        Spacer(Modifier.height(16.dp))
        Text(com.riyo.app.domain.engine.PrivacyPresentationPolicy.heading(note, hide), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(textNotShownNote(note.appName), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (note.isDemo) {
            Spacer(Modifier.height(10.dp))
            Text("Sample notification", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = onOpen, enabled = !note.isDemo) {
            Icon(RiyoIcons.Open, null, Modifier.padding(end = 8.dp))
            Text("Open in ${note.appName}")
        }
    }
}

/**
 * Owner-approved wording D12 23 Oct (OWNER-WORDING-DECISIONS-APPROVED-1023): the QUALIFIED sentence, because the first draft
 * (an unqualified "never shows") overstates (Live now text and derived facts such as amounts and shop names are shown).
 * Used in onboarding and the Privacy centre, beside the storage statement.
 */
internal const val A20_TEXT_NOT_SHOWN_SENTENCE =
    "Riyo keeps a copy of notification text, encrypted on this phone, to sort your notifications. " +
        "It doesn't show you that text in its own screens, except for items still in progress under Live now. " +
        "Details Riyo works out from it, such as an amount or a shop name, can be shown."

/**
 * [owner-approved wording 24 Oct, revised: no "Open {App}" clause] The one line that replaces the message words on the detail
 * screen (A20 spec S2). It does not echo Android's own placeholder for hidden content either.
 */
// owner-approved wording 24 Oct
internal fun textNotShownNote(appName: String): String =
    "Riyo keeps the message text on this phone to sort your notifications. It isn't shown here."

/** What to tell the user after "Open in {app}": nothing when the original opened (owner Q10 = NO: the fallback note is unchanged). */
internal fun openInMessage(result: ActiveNotificationCache.OpenResult, appName: String): String? = when (result) {
    ActiveNotificationCache.OpenResult.OPENED_ORIGINAL -> null
    ActiveNotificationCache.OpenResult.OPENED_APP -> "Opened $appName. The exact screen isn't available once a notification leaves the shade."
    ActiveNotificationCache.OpenResult.UNAVAILABLE -> "$appName can't be opened from here."
}

/** "What Riyo understood": Riyo's label (never the stored clip of the title), amount, date and a name only as a derived fact (A20). */
@Composable
internal fun EventUnderstoodCard(note: com.riyo.app.domain.model.RiyoNotification, e: com.riyo.app.domain.model.ExtractedEvent) {
    Column {
        SectionLabel("What Riyo understood", Modifier.padding(start = 4.dp))
        RiyoCard {
            Text(e.type.label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(4.dp))
            Text(com.riyo.app.domain.engine.EventLabel.of(e, note.appName), style = MaterialTheme.typography.titleMedium)       // A20: never the stored clip
            Spacer(Modifier.height(10.dp))
            e.amount?.let { EventField("Amount", Money.format(it)) }
            e.dueAt?.let { EventField(if (e.type.isDue) "Due" else "When", dueLabel(it)) }
            com.riyo.app.domain.engine.EventLabel.counterparty(note)?.let { EventField(if (e.type == EventType.CREDIT) "From" else "With", it) }
            if (e.action != SuggestedAction.NONE) EventField("Suggested", e.action.label)
            Spacer(Modifier.height(8.dp))
            when {
                e.type == EventType.UPI_REQUEST -> "Riyo can't approve or decline payments. Only approve requests you were expecting, inside your UPI app."
                e.type == EventType.SUSPICIOUS -> "If this wasn't you, contact your bank using the number on your card, not a number from a message."
                e.action == SuggestedAction.PAY -> "Riyo can't make payments. It helps you remember; you pay in your bank or UPI app."
                else -> null
            }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            // Invariant 8 #7: everything in this card, the due date included, is read from the alert's text: always say so.
            Text(
                if (e.dueAt != null) "Read from the notification text on this phone, the due date included. It can be wrong."
                else "Read from the notification text on this phone. It can be wrong.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A conversation name for a rule chip: masked, and "this conversation" while Hide names is on (A20, A17). */
private fun convLabel(conv: com.riyo.app.domain.model.Conversation): String =
    if (com.riyo.app.domain.engine.PrivacyPresentationPolicy.hideNames) "this conversation"   // owner-approved wording 24 Oct
    else com.riyo.app.domain.engine.PrivacyPresentationPolicy.mask(conv.name)

/** A sender name for a rule chip: only a real name (Senders.isNameFor), masked, and "this sender" otherwise or under Hide names. */
private fun ruleSenderName(note: com.riyo.app.domain.model.RiyoNotification): String =
    com.riyo.app.domain.engine.PrivacyPresentationPolicy.senderName(note) ?: "this sender"   // owner-approved wording 24 Oct

/** Retained only for the existing GateTruthTest of the placeholder line; the detail screen no longer renders either (A20).
 * The line shown when Android (15+) hid a notification's words from Riyo (approved 2026-10-03). */
internal const val HIDDEN_TEXT_LINE = "Android hid this notification's text from Riyo."

/** [HIDDEN_TEXT_LINE] when the stored text is Android's placeholder; otherwise what [shown] gives. */
internal fun hiddenOr(title: String, text: String, shown: () -> String): String =
    if (com.riyo.app.domain.engine.TextSignals.isHidden(title, text)) HIDDEN_TEXT_LINE else shown()
