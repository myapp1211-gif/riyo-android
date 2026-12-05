package com.riyo.app.ui.lio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyo.app.data.repository.SealedLetters
import com.riyo.app.ui.LioViewModel
import com.riyo.app.ui.design.riyoDialogEdge
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Contract v2.3 #51 (b): sealed letters' words. DRAFT, not yet approved by name. */
internal object SealedLetterWords {
    const val TITLE = "Letters to open later"
    const val EMPTY = "Write something to read on a day you choose. Until then it stays sealed, even from you."
    const val WRITE = "Write a letter"
    const val SHEET_TITLE = "A letter to open later"
    const val HINT = "Write what you'd like to read then"
    const val OPENS = "Opens on"
    const val CHOOSE_DAY = "Choose a day"
    const val TO = "To (optional)"
    const val NOTIFY = "Tell me when it opens"
    const val SEAL = "Seal it"
    const val CONFIRM_TITLE = "Seal this letter?"
    const val KEEP_WRITING = "Keep writing"
    const val READY = "Ready to read"
    const val FORGET = "Forget this letter"
    const val FORGET_TITLE = "Forget this letter?"
    const val FORGET_BODY = "It's deleted from this phone, sealed or not."
    const val FORGET_CONFIRM = "Forget"
    const val CANCEL = "Cancel"

    private val day = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
    fun date(d: LocalDate): String = d.format(day)
    fun sealedUntil(d: LocalDate) = "Sealed until ${date(d)}"
    fun to(name: String) = "To $name"
    fun written(at: Long) = "Written " + date(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate())
    fun confirmBody(d: LocalDate) = "You won't be able to read it in Riyo until ${date(d)}. You can still forget it before then."
    fun unreadable(n: Int) = if (n == 1) "1 letter can't be opened on this phone right now. It's kept." else "$n letters can't be opened on this phone right now. They're kept."
    fun refused(r: SealedLetters.Refused): String = when (r) {
        SealedLetters.Refused.EMPTY -> "Write something first."
        SealedLetters.Refused.TOO_LONG -> "That's longer than a letter can be (${SealedLetters.MAX_CHARS} characters)."
        SealedLetters.Refused.NOT_LATER -> "Choose a day after today."
        SealedLetters.Refused.TOO_FAR -> "Choose a day within ${SealedLetters.MAX_YEARS} years."
        SealedLetters.Refused.TOO_MANY -> "You have as many letters as Riyo can keep. Forget one to write another."
        SealedLetters.Refused.NOT_SEALED -> "Riyo couldn't seal it right now. Nothing was kept."
    }
}

/** The section on Lio, after Collections: the letters in opening order, and "Write a letter". */
@Composable
internal fun SealedLettersSection(vm: LioViewModel) {
    val ui by vm.letters.collectAsStateWithLifecycle()
    val people by vm.momentPeople.collectAsStateWithLifecycle()
    val l = lioLook()
    val w = SealedLetterWords
    var writing by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf<String?>(null) }
    if (!ui.loaded) return
    val names = people.choosable.associate { it.uid to it.name }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LioSectionTitle(w.TITLE)
        if (ui.letters.isEmpty()) Text(w.EMPTY, style = MaterialTheme.typography.bodySmall, color = l.text2, modifier = Modifier.padding(horizontal = 4.dp))
        else LioCard {
            ui.letters.forEachIndexed { i, s ->
                if (i > 0) LioDivider()
                val open = s.text != null
                val sub = listOfNotNull(if (open) w.READY else w.sealedUntil(s.opensOn), s.toPersonUid?.let { names[it] }?.let { w.to(it) }).joinToString(" · ")
                LioRowContent(if (open) w.date(s.opensOn) else w.written(s.writtenAt), sub = sub,
                    leading = { LioWell(LioIcons.Book, filled = open) },
                    trailing = { LioIcon(LioIcons.Chevron, l.text2, 18.dp) },
                    modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) { reading = s.uid })
            }
        }
        if (ui.unreadable > 0) Text(w.unreadable(ui.unreadable), style = MaterialTheme.typography.bodySmall, color = l.text2, modifier = Modifier.padding(horizontal = 4.dp))
        LioOutlinePill(w.WRITE, l.link, onClick = { writing = true }, glyph = LioIcons.Pencil)
    }
    if (writing) WriteLetterSheet(vm, people.choosable.map { it.uid to it.name }) { writing = false }
    reading?.let { uid -> ui.letters.firstOrNull { it.uid == uid }?.let { s -> LetterSheet(s, names, vm) { reading = null } } ?: run { reading = null } }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun WriteLetterSheet(vm: LioViewModel, people: List<Pair<String, String>>, onClose: () -> Unit) {
    val l = lioLook()
    val w = SealedLetterWords
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var text by remember { mutableStateOf("") }
    var opensOn by remember { mutableStateOf<LocalDate?>(null) }
    var to by remember { mutableStateOf<String?>(null) }
    var notify by remember { mutableStateOf(true) }
    var confirm by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismissRequest = onClose, containerColor = l.page) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter).padding(bottom = 28.dp)) {
            Text(w.SHEET_TITLE, color = l.ink, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(text, { if (it.length <= SealedLetters.MAX_CHARS) text = it }, placeholder = { Text(w.HINT) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp))
            Spacer(Modifier.height(14.dp))
            Text(w.OPENS, style = MaterialTheme.typography.labelLarge, color = l.text2)
            TextButton(onClick = {
                val start = opensOn ?: LocalDate.now().plusYears(1)
                android.app.DatePickerDialog(ctx, { _, y, m, d -> opensOn = LocalDate.of(y, m + 1, d) }, start.year, start.monthValue - 1, start.dayOfMonth).apply {
                    datePicker.minDate = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                }.show()
            }) { Text(opensOn?.let { w.date(it) } ?: w.CHOOSE_DAY, color = l.link, fontWeight = FontWeight.Bold) }
            if (people.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(w.TO, style = MaterialTheme.typography.labelLarge, color = l.text2)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    people.forEach { (uid, name) -> com.riyo.app.ui.design.RiyoChip(name, to == uid, onClick = { to = if (to == uid) null else uid }) }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(w.NOTIFY, color = l.text, modifier = Modifier.weight(1f))
                com.riyo.app.ui.design.RiyoSwitch(notify, { notify = it }, com.riyo.app.ui.theme.RiyoDomain.LIO)
            }
            problem?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = l.danger, modifier = Modifier.padding(top = 8.dp)) }
            Spacer(Modifier.height(16.dp))
            LioFilledButton(w.SEAL, enabled = text.isNotBlank() && opensOn != null) { problem = null; confirm = true }
        }
    }
    val day = opensOn
    if (confirm && day != null) AlertDialog(onDismissRequest = { confirm = false }, containerColor = l.card,
        shape = com.riyo.app.ui.design.RiyoDialogShape, modifier = Modifier.riyoDialogEdge(),
        title = { Text(w.CONFIRM_TITLE, color = l.ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold) },
        text = { Text(w.confirmBody(day), color = l.text2, fontSize = 14.5.sp, lineHeight = 21.sp) },
        confirmButton = { TextButton(onClick = {
            confirm = false
            vm.sealLetter(text, day, to, notify) { r -> if (r == null) onClose() else problem = w.refused(r) }
        }) { Text(w.SEAL, color = l.link, fontWeight = FontWeight.ExtraBold) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(w.KEEP_WRITING, color = l.link, fontWeight = FontWeight.ExtraBold) } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LetterSheet(s: SealedLetters.Shown, names: Map<String, String>, vm: LioViewModel, onClose: () -> Unit) {
    val l = lioLook()
    val w = SealedLetterWords
    var forget by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onClose, containerColor = l.page) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter).padding(bottom = 28.dp)) {
            Text(if (s.text != null) w.date(s.opensOn) else w.sealedUntil(s.opensOn), color = l.ink, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Text(listOfNotNull(w.written(s.writtenAt), s.toPersonUid?.let { names[it] }?.let { w.to(it) }).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = l.text2)
            Spacer(Modifier.height(16.dp))
            // Its words only once it has opened; before that, nothing of them is on screen.
            s.text?.let { Text(it, color = l.text, fontSize = 16.sp, lineHeight = 24.sp) }
            if (s.text == null) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(w.NOTIFY, color = l.text, modifier = Modifier.weight(1f))
                com.riyo.app.ui.design.RiyoSwitch(s.notify, { vm.setLetterNotify(s.uid, it) }, com.riyo.app.ui.theme.RiyoDomain.LIO)
            }
            Spacer(Modifier.height(20.dp))
            LioOutlinePill(w.FORGET, l.danger, onClick = { forget = true }, modifier = Modifier.fillMaxWidth())
        }
    }
    if (forget) AlertDialog(onDismissRequest = { forget = false }, containerColor = l.card,
        shape = com.riyo.app.ui.design.RiyoDialogShape, modifier = Modifier.riyoDialogEdge(),
        title = { Text(w.FORGET_TITLE, color = l.ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold) },
        text = { Text(w.FORGET_BODY, color = l.text2, fontSize = 14.5.sp, lineHeight = 21.sp) },
        confirmButton = { TextButton(onClick = { forget = false; vm.forgetLetter(s.uid); onClose() }) { Text(w.FORGET_CONFIRM, color = l.danger, fontWeight = FontWeight.ExtraBold) } },
        dismissButton = { TextButton(onClick = { forget = false }) { Text(w.CANCEL, color = l.link, fontWeight = FontWeight.ExtraBold) } })
}
