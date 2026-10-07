package com.riyo.app.ui.people

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.rio.Rhythm
import com.riyo.app.domain.rio.Ritual
import com.riyo.app.domain.rio.RitualRhythmChoice
import com.riyo.app.domain.rio.Rituals
import com.riyo.app.ui.PeopleUi
import com.riyo.app.ui.PeopleViewModel
import com.riyo.app.ui.design.RiyoChip
import com.riyo.app.ui.design.RiyoSectionHeader
import com.riyo.app.ui.design.RiyoTertiaryButton
import com.riyo.app.ui.theme.RiyoTheme
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/*
 * RIO Rituals (docs/RIO_RITUALS_CONTRACT.md). The user sees "Rituals"; "Anchor" is the code name only.
 * Rituals keep what matters in view. They never keep score: no done, no check-off, no tracking of whether one happened,
 * no countdown. Every word here is the user's or a plain day / date.
 */

/** Lio remembered dates by uid, for a Ritual that points at one (a reference, never a copy). */
private fun PeopleUi.dateOf(): (String) -> Pair<Int, Int>? {
    val byUid = moments.associateBy({ it.uid }, { it.month to it.day })
    return { uid -> byUid[uid] }
}

/** What "Coming up" would show: nothing when it is turned off or nothing comes round in the next 7 days. */
fun comingUpList(ui: PeopleUi): List<Pair<Ritual, LocalDate>> =
    if (!ui.comingUpOn) emptyList() else Rituals.comingUp(ui.rituals, ui.visible.map { it.uid }.toSet(), ui.today, ui.dateOf())

/**
 * AN-2 "Coming up" on the Rio tab: something you chose to remember is coming up. Absent (nothing at all, not even a
 * header) when it's turned off or nothing comes round in the next 7 days. No count, badge, countdown or urgency.
 */
@Composable
fun ComingUp(ui: PeopleUi, onOpen: (Person) -> Unit) {
    val soon = comingUpList(ui)
    if (soon.isEmpty()) return
    val c = RiyoTheme.colors
    Column(Modifier.fillMaxWidth()) {
        RiyoSectionHeader("Coming up")
        soon.forEach { (r, date) ->
            val person = ui.visible.firstOrNull { it.uid in r.personUids }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(enabled = person != null) { person?.let(onOpen) }
                .padding(vertical = 8.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(r.text, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Text(Rituals.words(com.riyo.app.domain.rio.Occurrence.On(date), ui.today).orEmpty(), style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
            }
        }
    }
}

/** Person Detail: this person's Rituals, in your words, with when each next comes round. Add, edit, archive, delete, share. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RitualsSection(p: Person, ui: PeopleUi, vm: PeopleViewModel) {
    val c = RiyoTheme.colors
    val theirs = ui.rituals.filter { p.uid in it.personUids }.sortedBy { it.text.lowercase() }
    val (archived, active) = theirs.partition { it.archived }
    var adding by remember(p.id) { mutableStateOf(false) }
    var editing by remember(p.id) { mutableStateOf<Long?>(null) }
    var showArchived by remember(p.id) { mutableStateOf(false) }
    val dateOf = ui.dateOf()
    Text("RITUALS", style = MaterialTheme.typography.labelSmall, color = c.textMuted, letterSpacing = 1.6.sp)
    Text("Something you share that comes round, in your words. Riyo keeps it in view; it never keeps score.",
        style = MaterialTheme.typography.bodySmall, color = c.textMuted)
    (active + if (showArchived) archived else emptyList()).forEach { r ->
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            if (editing == r.id) {
                RitualEditor(p, ui, initial = r, onSave = { text, rhythm -> vm.editRitualText(r.id, text); vm.setRitualRhythm(r.id, rhythm); editing = null },
                    onCancel = { editing = null })
            } else {
                Text(r.text, style = MaterialTheme.typography.bodyLarge, color = if (r.archived) c.textMuted else c.textPrimary)
                val next = Rituals.words(Rituals.next(r, ui.today, dateOf), ui.today)
                Text(listOfNotNull(Rituals.rhythmWords(r), next?.let { "Next: $it" }.takeIf { !r.archived }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                val others = ui.people.filter { it.uid in r.personUids && it.uid != p.uid }.map { it.name }
                if (others.isNotEmpty()) Text("Also with " + others.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    RiyoChip("Edit", false, onClick = { editing = r.id })
                    RiyoChip(if (r.archived) "Bring back" else "Archive", false, onClick = { vm.setRitualArchived(r.id, !r.archived) })
                    RiyoChip("Delete", false, onClick = { vm.deleteRitual(r.id) })
                }
                val sharable = ui.visible.filter { it.uid != p.uid }
                if (sharable.isNotEmpty() && !r.archived) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    sharable.forEach { o -> RiyoChip(if (o.uid in r.personUids) o.name else "+ ${o.name}", o.uid in r.personUids,
                        onClick = { vm.shareRitual(r.id, o, o.uid !in r.personUids) }) }
                }
            }
        }
    }
    if (archived.isNotEmpty()) RiyoTertiaryButton(if (showArchived) "Hide archived" else "Show archived", { showArchived = !showArchived })
    if (adding) RitualEditor(p, ui, initial = null, onSave = { text, rhythm -> vm.addRitual(p, text, rhythm); adding = false }, onCancel = { adding = false })
    else RiyoTertiaryButton("Add a Ritual", { adding = true })
}

/** The calm creation / edit flow: your words, and a rhythm. Nothing about importance, reminders or tracking is asked. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RitualEditor(p: Person, ui: PeopleUi, initial: Ritual?, onSave: (String, RitualRhythmChoice) -> Unit, onCancel: () -> Unit) {
    val c = RiyoTheme.colors
    var text by rememberSaveable(initial?.id) { mutableStateOf(initial?.text ?: "") }
    var rhythm by rememberSaveable(initial?.id) { mutableStateOf(initial?.rhythm ?: Rhythm.NONE) }
    var weekday by rememberSaveable(initial?.id) { mutableStateOf(initial?.weekday ?: 7) }
    var dayOfMonth by rememberSaveable(initial?.id) { mutableStateOf(initial?.dayOfMonth?.toString() ?: "") }
    var month by rememberSaveable(initial?.id) { mutableStateOf(initial?.month ?: ui.today.monthValue) }
    var day by rememberSaveable(initial?.id) { mutableStateOf(initial?.day?.toString() ?: "") }
    var dateUid by rememberSaveable(initial?.id) { mutableStateOf(initial?.lifeMomentUid) }
    val theirDates = ui.moments.filter { it.personId == p.id && it.uid.isNotBlank() }
    OutlinedTextField(text, { text = it.take(Ritual.MAX) }, Modifier.fillMaxWidth(), minLines = 1,
        placeholder = { Text("Sunday call with ${p.name}") }, supportingText = { Text("${text.length}/${Ritual.MAX}") })
    Spacer(Modifier.height(6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Rhythm.entries.forEach { r -> RiyoChip(r.label, rhythm == r, onClick = { rhythm = r }) }
    }
    when (rhythm) {
        Rhythm.WEEKLY -> FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (1..7).forEach { d -> RiyoChip(DayOfWeek.of(d).getDisplayName(TextStyle.SHORT, Locale.ENGLISH), weekday == d, onClick = { weekday = d }) }
        }
        Rhythm.MONTHLY -> OutlinedTextField(dayOfMonth, { s -> dayOfMonth = s.filter(Char::isDigit).take(2) }, Modifier.fillMaxWidth().padding(top = 6.dp),
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            label = { Text("Day of the month (optional)") }, supportingText = { Text("Leave it empty for some time each month.") })
        Rhythm.YEARLY -> Column(Modifier.padding(top = 6.dp)) {
            if (theirDates.isNotEmpty()) {
                Text("A day you already remember", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    theirDates.forEach { m -> RiyoChip(m.kind.label + " · " + dateText(m.copy(year = null, recurring = false)), dateUid == m.uid,
                        onClick = { dateUid = if (dateUid == m.uid) null else m.uid }) }
                }
                Spacer(Modifier.height(6.dp))
            }
            if (dateUid == null) {
                Text("Or a date", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..12).forEach { m -> RiyoChip(java.time.Month.of(m).getDisplayName(TextStyle.SHORT, Locale.ENGLISH), month == m, onClick = { month = m }) }
                }
                OutlinedTextField(day, { s -> day = s.filter(Char::isDigit).take(2) }, Modifier.fillMaxWidth(), singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), label = { Text("Day") })
            }
        }
        Rhythm.NONE -> Unit
    }
    val choice: RitualRhythmChoice? = when (rhythm) {
        Rhythm.NONE -> RitualRhythmChoice.NowAndThen
        Rhythm.WEEKLY -> RitualRhythmChoice.Weekly(weekday)
        Rhythm.MONTHLY -> dayOfMonth.toIntOrNull().let { d -> if (dayOfMonth.isBlank()) RitualRhythmChoice.Monthly(null) else d?.takeIf { it in 1..31 }?.let { RitualRhythmChoice.Monthly(it) } }
        Rhythm.YEARLY -> dateUid?.let { RitualRhythmChoice.YearlyOn(it) }
            ?: day.toIntOrNull()?.takeIf { it in 1..java.time.Month.of(month).maxLength() }?.let { RitualRhythmChoice.Yearly(month, it) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (Ritual.clean(text) != null && choice != null) RiyoTertiaryButton("Save", { onSave(text, choice) })
        Spacer(Modifier.width(4.dp))
        RiyoTertiaryButton("Cancel", onCancel)
    }
}
