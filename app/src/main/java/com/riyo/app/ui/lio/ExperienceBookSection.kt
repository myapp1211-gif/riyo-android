package com.riyo.app.ui.lio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.riyo.app.domain.lio.BookPeriod
import com.riyo.app.domain.lio.Cadence
import com.riyo.app.domain.lio.ExperienceBook
import com.riyo.app.domain.lio.LioMemory
import com.riyo.app.ui.AdHocUi
import com.riyo.app.ui.LioCentreUi
import com.riyo.app.ui.LioViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The shipped Moment date format (MomentCapture.kt), applied to the Moment's own day (EB-Q6a); and its spoken form (G3 label row 9). */
private val entryFmt = DateTimeFormatter.ofPattern("EEE d MMM · h:mm a", Locale.ENGLISH)
private val entrySpoken = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH)

/** An entry's line: today's provenance words and date format (SHIPPED), on the Moment's own local time (EB-Q8). */
internal fun entryLine(m: LioMemory, fallback: ZoneId): String =
    listOf(m.provenance.replaceFirstChar { it.uppercase() }, ExperienceBook.localDateTime(m, fallback).format(entryFmt)).joinToString(" · ")

/** G3 label row 9: "{Moment title}, {you recorded | you confirmed}, {day, date, time}[, starred]". */
internal fun entryLabel(m: LioMemory, fallback: ZoneId, starred: Boolean): String =
    "${m.heading}, ${m.provenance}, ${ExperienceBook.localDateTime(m, fallback).format(entrySpoken)}" + (if (starred) LioCentreWords.STARRED_SUFFIX else "")

/**
 * One entry of a book or a collection, as drawn at G3 (O-08 "As approved at G3"): the title, the provenance with the day and
 * time, and the star when starred. Nothing else of the Moment is shown here (EB-Q8; never a place, rating, tag or note).
 */
@Composable
internal fun EntryRow(m: LioMemory, starred: Boolean, fallback: ZoneId, onClick: () -> Unit) {
    val l = lioLook()
    val label = entryLabel(m, fallback, starred)
    LioRowContent(m.heading, sub = entryLine(m, fallback), leading = { LioWell(LioIcons.Sparkle) },
        trailing = if (starred) ({ LioIcon(LioIcons.StarFilled, l.icon, 18.dp) }) else null,
        modifier = Modifier.clickable(onClick = onClick).clearAndSetSemantics { contentDescription = label; role = Role.Button; onClick { onClick(); true } })
}

/** OD-09 "One quiet line in place": a Moment left out of the book shown, with "Bring back" (W-N08). */
@Composable
internal fun LeftOutRow(m: LioMemory, onBringBack: () -> Unit) {
    val l = lioLook()
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).semantics { contentDescription = m.heading + LioCentreWords.LEFT_OUT_SUFFIX }
        .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        LioWell(LioIcons.CircleMinus, outlined = true)
        Spacer(Modifier.width(12.dp))
        Text(m.heading, color = l.text2, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).clearAndSetSemantics { })
        LioOutlinePill(LioCentreWords.BRING_BACK, l.link, glyph = LioIcons.Undo, small = true, onClick = onBringBack,
            modifier = Modifier.clearAndSetSemantics { contentDescription = "${LioCentreWords.BRING_BACK} ${m.heading}"; role = Role.Button; onClick { onBringBack(); true } })
    }
}

/** Month headings and their entries (EB-Q7d); a left-out entry stays in place as one quiet line (OD-09). */
@Composable
internal fun BookEntries(entries: List<LioMemory>, fallback: ZoneId, stars: Set<String>, leftOut: Set<String>, onOpen: (LioMemory) -> Unit, onBringBack: (LioMemory) -> Unit) {
    ExperienceBook.byMonth(entries, fallback).forEach { (month, list) ->
        LioMonthHeading(ExperienceBook.monthHeading(month))
        LioCard {
            list.forEachIndexed { i, m ->
                if (i > 0) LioDivider()
                if (m.uid in leftOut) LeftOutRow(m) { onBringBack(m) } else EntryRow(m, m.uid in stars, fallback) { onOpen(m) }
            }
        }
    }
}

/**
 * The Experience Book (LIO-01 to LIO-06, LIO-18), inside the Lio screen after the Moments list (OD-01): the finished-period
 * line, the Period choice, the dates with the star filter (or Change dates), the entries by month, the settings beside the book
 * (OD-02) and, only when there are any, "Left out of earlier books". No counts anywhere; an empty period shows nothing (EB-Q5d).
 * [onOpen] gets the book key the Moment was opened from (null for a chosen range).
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun ExperienceBookSection(memories: List<LioMemory>, centre: LioCentreUi, adHoc: AdHocUi, vm: LioViewModel, today: LocalDate,
                                   onOpen: (LioMemory, String?) -> Unit, onOpenPeriod: (String) -> Unit, onOpenLeftOut: () -> Unit) {
    val l = lioLook()
    val w = LioCentreWords
    val fallback = centre.fallback
    val current = ExperienceBook.current(today, centre.cadence, centre.startMonth, centre.nineMonthAnchorYear)
    val range = adHoc.range
    val shown = range ?: current
    val key: String? = if (range != null) null else current.bookKey
    val leftOut = if (range != null) adHoc.leftOut else centre.leftOut.filter { it.first == current.bookKey }.map { it.second }.toSet()
    var starredOnly by rememberSaveable { mutableStateOf(false) }
    val entries = ExperienceBook.entries(memories, shown, fallback, centre.stars, starredOnly && range == null)
    val stored = memories.map { it.uid }.toSet()
    val dormant = ExperienceBook.dormant(centre.leftOut, current).filter { it.second in stored }
    val finished = ExperienceBook.lastFinished(today, centre.cadence, centre.startMonth, centre.nineMonthAnchorYear)
    val ready = ExperienceBook.readyPeriod(centre.scheduleOn, today, centre.cadence, centre.startMonth, centre.nineMonthAnchorYear, memories,
        centre.leftOut.filter { it.first == finished.bookKey }.map { it.second }.toSet(), fallback)
    var picking by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LioSectionTitle(w.EXPERIENCE_BOOK)
        ready?.let { p ->
            val line = w.ready(ExperienceBook.periodName(p))
            Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).clip(RoundedCornerShape(16.dp)).background(l.well).border(1.dp, l.cardEdge, RoundedCornerShape(16.dp))
                .clickable(role = Role.Button) { onOpenPeriod(p.bookKey) }.padding(start = 12.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                LioWell(LioIcons.Book, filled = true)
                Spacer(Modifier.width(12.dp))
                Text(line, color = l.text, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 21.sp, modifier = Modifier.weight(1f))
                LioIcon(LioIcons.Chevron, l.text2, 18.dp)
            }
        }
        Text(w.PERIOD, color = l.ink, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(start = 2.dp))
        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Cadence.entries.forEach { c -> PeriodChip(w.cadence(c), range == null && centre.cadence == c) { vm.chooseCadence(c) } }
            PeriodChip(w.CHOOSE_DATES, range != null) { picking = true }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(ExperienceBook.dates(shown), color = l.ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f).padding(start = 2.dp).semanticsHeading())
            if (range != null) LioIconButton(LioIcons.CalendarRange, w.CHANGE_DATES, l.text, { picking = true })
            else Box(Modifier.size(44.dp).background(if (starredOnly) l.well else Color.Transparent, CircleShape) // Look 2 C-12: no clip (48 dp touch)
                .toggleable(starredOnly, role = Role.Switch) { starredOnly = it }.semantics { contentDescription = w.STARRED_ONLY },
                contentAlignment = Alignment.Center) { LioIcon(if (starredOnly) LioIcons.StarFilled else LioIcons.Star, l.icon, 22.dp) }
        }
        BookEntries(entries, fallback, centre.stars, leftOut, onOpen = { m -> onOpen(m, key) }, onBringBack = { m -> vm.bringBack(key, m.uid) })
        BookSettings(centre, vm)
        if (dormant.isNotEmpty()) LioCard {
            LioRowContent(w.LEFT_OUT_EARLIER, leading = { LioWell(LioIcons.CircleMinus, outlined = true) }, trailing = { LioIcon(LioIcons.Chevron, l.text2, 18.dp) },
                modifier = Modifier.clickable(role = Role.Button, onClick = onOpenLeftOut))
        }
    }
    if (picking) DateRangeDialog(shown, onDismiss = { picking = false }) { p -> picking = false; vm.chooseDates(p) }
}

/** One choice of the Period group (OD-03 "One choice, all six"): the chosen one is filled and ticked, never shown by colour alone. */
@Composable
private fun PeriodChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val l = lioLook()
    val shape = RoundedCornerShape(999.dp)
    // Look 2 (plan R5 C-12): not E-18's chip (the signed Period group keeps min 40 and its tick); no clip, so its touch area is 48 dp.
    Row(Modifier.heightIn(min = 40.dp).then(if (selected) Modifier.background(LioFill(l), shape) else Modifier.background(l.tile, shape).border(1.dp, l.cardEdge, shape))
        .selectable(selected, role = Role.RadioButton, onClick = onClick).padding(horizontal = 13.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (selected) { LioIcon(LioIcons.Check, Color.White, 16.dp); Spacer(Modifier.width(4.dp)) }
        Text(text, color = if (selected) Color.White else l.text, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
    }
}

/** The settings beside the book (OD-02): Show finished periods, Start month (OD-05: 3, 6, 9 months and Yearly only), the fallback zone. */
@Composable
private fun BookSettings(centre: LioCentreUi, vm: LioViewModel) {
    val l = lioLook()
    val w = LioCentreWords
    var months by remember { mutableStateOf(false) }
    var zones by remember { mutableStateOf(false) }
    LioCard {
        Row(Modifier.fillMaxWidth().toggleable(centre.scheduleOn, role = Role.Switch) { vm.setSchedule(it) }.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(w.SHOW_FINISHED, color = l.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(w.SHOW_FINISHED_HELP, color = l.text2, fontSize = 12.5.sp, lineHeight = 17.sp)
            }
            Spacer(Modifier.width(10.dp))
            // Look 2 (plan R5 C-12; E-21): Lio's own switch, 42 x 25, Lio's accent kept; the row is the toggleable node.
            com.riyo.app.ui.design.RiyoSwitch(centre.scheduleOn, onChange = null, domain = com.riyo.app.ui.theme.RiyoDomain.LIO,
                checkedTrack = l.accent, checkedThumb = Color.White, uncheckedTrack = l.track, uncheckedThumb = l.text3)
        }
        if (centre.cadence.usesStartMonth) {
            LioDivider()
            val month = ExperienceBook.startMonth(centre.cadence, centre.startMonth)
            Box {
                LioRowContent(w.START_MONTH, sub = ExperienceBook.monthName(month), leading = { LioWell(LioIcons.Calendar) },
                    trailing = { LioIcon(LioIcons.Chevron, l.text2, 18.dp) }, modifier = Modifier.clickable(role = Role.Button) { months = true })
                // OD-11: Android has no month picker of its own, so this is a plain menu of the month names (G3 format "September").
                DropdownMenu(expanded = months, onDismissRequest = { months = false }) {
                    (1..12).forEach { m ->
                        DropdownMenuItem(text = { Text(ExperienceBook.monthName(m)) }, onClick = { months = false; vm.setStartMonth(m) },
                            trailingIcon = if (m == month) ({ LioIcon(LioIcons.Check, l.icon, 18.dp) }) else null,
                            modifier = Modifier.semantics { selected = m == month })
                    }
                }
            }
        }
        LioDivider()
        val now = remember { Instant.now() }
        // G3 label row 12: the setting and its value, then the row 9 helper as its description (read in that order).
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { zones = true }.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            LioWell(LioIcons.Globe)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(w.FALLBACK, color = l.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, lineHeight = 20.sp)
                Text(ExperienceBook.zoneName(centre.fallback.id, now), color = l.text, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                Text(w.FALLBACK_HELP, color = l.text2, fontSize = 12.5.sp, lineHeight = 17.sp)
            }
            Spacer(Modifier.width(8.dp))
            LioIcon(LioIcons.Chevron, l.text2, 18.dp)
        }
    }
    if (zones) ZoneList(centre.fallback.id, onDismiss = { zones = false }) { id -> zones = false; vm.chooseFallback(id) }
}

/** OD-11: Android has no time zone list of its own, so this is a plain list of the phone's zones in the G3 "City and offset" form. */
@Composable
private fun ZoneList(current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val l = lioLook()
    val now = remember { Instant.now() }
    val ids = remember { ExperienceBook.zoneChoices(now) }
    Dialog(onDismissRequest = onDismiss) {
        Box(Modifier.fillMaxWidth().heightIn(max = 560.dp).clip(RoundedCornerShape(24.dp)).background(l.card)) {
            LazyColumn(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                items(ids, key = { it }) { id ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(id == current, role = Role.RadioButton) { onPick(id) }.padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(ExperienceBook.zoneName(id, now), color = l.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
                        if (id == current) LioIcon(LioIcons.Check, l.icon, 18.dp)
                    }
                }
            }
        }
    }
}

/**
 * "Choose dates" (OD-08, OD-11 "Phone's own pickers"): the date range picker of Android's own component library, with the
 * phone's own OK and Cancel. The range is kept for this visit only (C-10 a).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateRangeDialog(initial: BookPeriod, onDismiss: () -> Unit, onPick: (BookPeriod) -> Unit) {
    fun ms(d: LocalDate) = d.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
    fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
    val state = rememberDateRangePickerState(initialSelectedStartDateMillis = ms(initial.start), initialSelectedEndDateMillis = ms(initial.lastDay))
    DatePickerDialog(onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(enabled = state.selectedStartDateMillis != null, onClick = {
                val a = state.selectedStartDateMillis ?: return@TextButton
                val b = state.selectedEndDateMillis ?: a
                onPick(ExperienceBook.chosen(day(a), day(b)))
            }) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } }) {
        DateRangePicker(state, title = null, headline = null, showModeToggle = false, modifier = Modifier.weight(1f))
    }
}
