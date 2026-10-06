package com.riyo.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyo.app.AppContainer
import com.riyo.app.domain.profile.ProfileField
import com.riyo.app.domain.profile.ProfileRules
import com.riyo.app.domain.profile.UserProfile
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * Contract v1.9 (docs/PROFILE_SPEC.md): registering needs your name, full date of birth and email, kept only on this
 * phone. Shown before onboarding on a new install and once before Home on an existing one.
 */
sealed interface ProfileGate {
    data object Loading : ProfileGate
    data object Missing : ProfileGate
    data class Present(val profile: UserProfile?) : ProfileGate
}

class YourProfileViewModel(private val c: AppContainer) : ViewModel() {
    /** A storage problem never traps the user behind this screen: Riyo's own storage notice explains it instead. */
    val gate: StateFlow<ProfileGate> =
        (if (c.storageProblem != null) flowOf<ProfileGate>(ProfileGate.Present(null))
        else c.profile.observe().map { p -> if (p == null) ProfileGate.Missing else ProfileGate.Present(p) })
            .catch { emit(ProfileGate.Present(null)) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, ProfileGate.Loading)

    val reminders: StateFlow<Boolean> = c.settings.settings.map { it.birthdayReminders }.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun save(name: String, birth: LocalDate, email: String, done: (Boolean) -> Unit) = viewModelScope.launch {
        done(runCatching { c.profile.save(name, birth, email) }.getOrDefault(false))
    }

    fun setReminders(on: Boolean) = viewModelScope.launch { c.settings.setBirthdayReminders(on) }
}

private val dateText = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)

/** The form. [required] = registration (no way past it until valid); otherwise editing from Settings. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YourProfileForm(initial: UserProfile?, required: Boolean, onSave: (String, LocalDate, String) -> Unit, modifier: Modifier = Modifier, scrollable: Boolean = true) {
    val c = RiyoTheme.colors
    var name by rememberSaveable { mutableStateOf(initial?.name ?: "") }
    var email by rememberSaveable { mutableStateOf(initial?.email ?: "") }
    var birthText by rememberSaveable { mutableStateOf(initial?.birth?.toString() ?: "") }
    var picking by remember { mutableStateOf(false) }
    var tried by rememberSaveable { mutableStateOf(false) }
    val birth = birthText.takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val problems = ProfileRules.problems(name, birth, email, LocalDate.now())
    fun hint(f: ProfileField) = if (tried) problems[f] else null

    Column((if (scrollable) modifier.verticalScroll(rememberScrollState()) else modifier).padding(horizontal = if (scrollable) 28.dp else 4.dp, vertical = if (scrollable) 32.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // In Settings the screen's own title already says "Your profile".
        if (required) Text("Welcome to Riyo", style = MaterialTheme.typography.headlineMedium, color = c.textPrimary,
            modifier = Modifier.semantics { heading() })
        Text(if (required) "Tell Riyo who you are. It remembers your birthday for you." else "Your name, date of birth and email.",
            style = MaterialTheme.typography.bodyLarge, color = c.textSecondary)
        OutlinedTextField(name, { name = it.take(ProfileRules.NAME_MAX) }, label = { Text("Your name") }, singleLine = true,
            isError = false, supportingText = hint(ProfileField.NAME)?.let { h -> { Text(h, color = c.textSecondary) } },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next), modifier = Modifier.fillMaxWidth())
        Column {
            Text("Date of birth", style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
            OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                Text(birth?.format(dateText) ?: "Choose a date", color = if (birth == null) c.textMuted else c.textPrimary)
            }
            hint(ProfileField.BIRTH)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp, start = 4.dp)) }
        }
        OutlinedTextField(email, { email = it.take(ProfileRules.EMAIL_MAX).trim() }, label = { Text("Email") }, singleLine = true,
            supportingText = hint(ProfileField.EMAIL)?.let { h -> { Text(h, color = c.textSecondary) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done), modifier = Modifier.fillMaxWidth())
        Text("Stored only on this phone. Riyo has no internet access and never sends this anywhere.",
            style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        Spacer(Modifier.height(4.dp))
        com.riyo.app.ui.design.RiyoPrimaryButton(if (required) "Continue" else "Save", {
            tried = true
            if (problems.isEmpty() && birth != null) onSave(name, birth, email)
        })
    }

    if (picking) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = birth?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
            initialDisplayMode = androidx.compose.material3.DisplayMode.Input,
        )
        DatePickerDialog(onDismissRequest = { picking = false },
            confirmButton = { TextButton(onClick = {
                state.selectedDateMillis?.let { birthText = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString() }
                picking = false
            }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } }) {
            DatePicker(state = state)
        }
    }
}

/** Registration: the whole screen, no way past it until the profile is saved. */
@Composable
fun ProfileRequiredScreen(vm: YourProfileViewModel) {
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().imePadding()) {
        YourProfileForm(initial = null, required = true, onSave = { n, b, e -> scope.launch { vm.save(n, b, e) { } } }, modifier = Modifier.fillMaxSize())
    }
}

/** Settings → Your profile: edit (all three stay required) and the birthday reminders switch. */
@Composable
fun YourProfileEditScreen(nav: Nav) {
    val vm: YourProfileViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = RiyoViewModels.Factory)
    val gate by vm.gate.collectAsStateWithLifecycle()
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    val c = RiyoTheme.colors
    val snackbar = com.riyo.app.ui.screens.rememberSnackbar()
    val scope = rememberCoroutineScope()
    com.riyo.app.ui.screens.RiyoScaffold(title = "Your profile", onBack = nav::back, snackbar = snackbar) {
        val current = (gate as? ProfileGate.Present)?.profile
        item(key = "form-${current?.hashCode()}") {
            YourProfileForm(initial = current, required = false, scrollable = false, onSave = { n, b, e ->
                vm.save(n, b, e) { ok -> scope.launch { snackbar.showSnackbar(if (ok) "Saved" else "Couldn't save. Check the details") } }
            })
        }
        item(key = "reminders") {
            androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Birthday reminders", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    Text("The night before at 9 pm, and on the day at 9 am.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
                androidx.compose.material3.Switch(reminders, vm::setReminders)
            }
        }
        // Gate C: your own card, shared only where you choose; and reading a card someone sent you.
        if (current != null) item(key = "card") { BirthdayCardSection(current) }
    }
}

@Composable
private fun BirthdayCardSection(profile: UserProfile) {
    val c = RiyoTheme.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) IncomingCard.pending.value = uri
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Share my birthday", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
        Text("Riyo makes a card with your name and a Riyo code holding your birthday: the day and month, never the year. " +
            "The date isn't printed, so only Riyo can read it. You choose who gets it; Riyo sends nothing itself.",
            style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        OutlinedButton(enabled = !busy, onClick = {
            busy = true
            scope.launch {
                runCatching {
                    val uri = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        com.riyo.app.service.BirthdayCards.prepare(context, profile.name, profile.birth.dayOfMonth, profile.birth.monthValue)
                    }
                    com.riyo.app.service.BirthdayCards.share(context, uri)
                }
                busy = false
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("Share my birthday") }
        TextButton(onClick = {
            pick.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
        }) { Text("Read a birthday card someone sent you") }
    }
}

