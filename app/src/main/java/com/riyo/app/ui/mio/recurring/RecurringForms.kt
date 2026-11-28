package com.riyo.app.ui.mio.recurring

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import com.riyo.app.domain.mio.ShowAmounts
import com.riyo.app.domain.mio.recurring.AutopayStatus
import com.riyo.app.domain.mio.recurring.RecurringInterval
import com.riyo.app.domain.mio.recurring.RecurringStrings
import com.riyo.app.domain.mio.recurring.RouteBWords
import com.riyo.app.ui.screens.RiyoScaffold
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/*
 * MB-2 Route B forms (spec S-07 Add by hand, S-08 Add a payment, S-09 Edit). Stateless apart from what the owner is typing, which is
 * held only while the form is open (never saved). What the owner types is shown while typing (a reading of the A22-25 consent
 * exception). A form never opens filled with a stored name or amount while Show amounts is off (S-09, T-06 (f)). The refusals are
 * the write's own words (W-46, W-73 to W-76, W-84). Titles use the button words (V-12).
 */

/** The owner's typed amount as paise, or null when it is not a positive amount. Parsing only: nothing here formats money. */
fun typedPaise(text: String): Long? = runCatching {
    text.trim().filterNot { it == ',' }.toBigDecimal().movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).longValueExact()
}.getOrNull()?.takeIf { it > 0 }

@Composable
private fun FormNotes() {
    Note(RecurringStrings.PRIVACY_RECORDS)
    Note(RecurringStrings.PRIVACY_PAYMENTS_KEPT)
    Note(RecurringStrings.DELETE_HISTORY_KEEPS_RECORDS)
}

@Composable
private fun SaveCancel(onSave: () -> Unit, onCancel: () -> Unit, busy: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
        TextButton(onClick = onSave, enabled = !busy) { Text(RouteBWords.t("W-72", "save")) }
        TextButton(onClick = onCancel) { Text(RouteBWords.t("W-72", "cancel")) }
    }
}

/**
 * S-07. [autopay] false: the subscription form (Name, Amount, How often required). True: the AutoPay form (Name, Amount, AutoPay
 * status Active / Turned off, How often optional: "Not sure" leaves it unknown, allowed for an AutoPay-only record).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddByHandForm(
    autopay: Boolean, onSave: (name: String, amountText: String, interval: RecurringInterval, status: AutopayStatus) -> Unit, onCancel: () -> Unit,
    refusal: String? = null, busy: Boolean = false,
) {
    var name by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var interval by remember { mutableStateOf(if (autopay) RecurringInterval.UNKNOWN else RecurringInterval.MONTHLY) }
    var status by remember { mutableStateOf(AutopayStatus.ACTIVE) }
    RiyoScaffold(title = RecurringUiStrings.ADD_BY_HAND, onBack = onCancel) {
        item(key = "fields") {
            OutlinedTextField(name, { name = it }, label = { Text(RouteBWords.t("W-71", "name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(amount, { amount = it }, label = { Text(RouteBWords.t("W-71", "amount")) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
            if (autopay) {
                Fact(RouteBWords.t("W-71", "status"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
                    FilterChip(selected = status == AutopayStatus.ACTIVE, onClick = { status = AutopayStatus.ACTIVE }, label = { Text(RouteBWords.t("W-71", "active")) })
                    FilterChip(selected = status == AutopayStatus.INACTIVE, onClick = { status = AutopayStatus.INACTIVE }, label = { Text(RouteBWords.t("W-71", "off")) })
                }
            }
            Fact(RouteBWords.t("W-71", "often"))
            IntervalChoices(interval, { interval = it }, allowUnknown = autopay)
        }
        item(key = "notes") { FormNotes() }
        item(key = "actions") {
            refusal?.let { StatusLine(it) }
            SaveCancel({ onSave(name, amount, interval, if (autopay) status else AutopayStatus.UNKNOWN) }, onCancel, busy)
        }
    }
}

/** S-08: a Day (no time of day; not after today) and an Amount. The day uses the phone's own date picker and its own words. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddPaymentForm(today: LocalDate, onSave: (day: LocalDate, amountText: String) -> Unit, onCancel: () -> Unit, refusal: String? = null, busy: Boolean = false) {
    var day by remember { mutableStateOf(today) }
    var amount by remember { mutableStateOf("") }
    var picking by remember { mutableStateOf(false) }
    RiyoScaffold(title = RecurringUiStrings.ADD_PAYMENT, onBack = onCancel) {
        item(key = "fields") {
            Fact(RouteBWords.t("W-71", "day"))
            OutlinedButton(onClick = { picking = true }) { Text(RecurringStrings.day(day)) }
            OutlinedTextField(amount, { amount = it }, label = { Text(RouteBWords.t("W-71", "amount")) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        }
        item(key = "actions") {
            refusal?.let { StatusLine(it) }
            SaveCancel({ onSave(day, amount) }, onCancel, busy)
        }
    }
    if (picking) {
        fun ms(d: LocalDate) = d.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        val last = ms(today)
        val state = rememberDatePickerState(initialSelectedDateMillis = ms(day), selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= last
        })
        DatePickerDialog(onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { day = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    picking = false
                }) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(android.R.string.cancel)) } }) {
            DatePicker(state)
        }
    }
}

/**
 * S-09: Name, Amount and How often. [start] is the stored name and amount, given only while Show amounts is on. While it is off
 * ([start] null), the Name and Amount show the mask W-03, spoken as [hiddenName] and "Amount hidden", with DR-01, and are never
 * filled with the stored values; How often can still be changed and saved (Q-9 (a) as drawn), which writes the stored name and
 * amount unchanged. [onSave] gets null for a field that is masked or not changed.
 */
@Composable
fun EditForm(
    start: Pair<String, String>?, hiddenName: String, interval: RecurringInterval, allowUnknown: Boolean,
    onSave: (name: String?, amountText: String?, interval: RecurringInterval) -> Unit, onCancel: () -> Unit, refusal: String? = null, busy: Boolean = false,
) {
    var name by remember { mutableStateOf(start?.first.orEmpty()) }
    var amount by remember { mutableStateOf(start?.second.orEmpty()) }
    var often by remember { mutableStateOf(interval) }
    val c = RiyoTheme.colors
    RiyoScaffold(title = RecurringUiStrings.EDIT, onBack = onCancel) {
        item(key = "fields") {
            if (start == null) {
                Fact(RouteBWords.t("W-71", "name"))
                Text(ShowAmounts.MASK, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary, modifier = Modifier.semantics { contentDescription = hiddenName })
                Fact(RouteBWords.t("W-71", "amount"))
                Text(ShowAmounts.MASK, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary, modifier = Modifier.hiddenAs(ShowAmounts.MASK))
                Note(RouteBWords.t("DR-01"))
            } else {
                OutlinedTextField(name, { name = it }, label = { Text(RouteBWords.t("W-71", "name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(amount, { amount = it }, label = { Text(RouteBWords.t("W-71", "amount")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
            }
            Fact(RouteBWords.t("W-71", "often"))
            IntervalChoices(often, { often = it }, allowUnknown = allowUnknown)
        }
        item(key = "actions") {
            refusal?.let { StatusLine(it) }
            SaveCancel({
                if (start == null) onSave(null, null, often)
                else onSave(name.takeIf { it != start.first }, amount.takeIf { it != start.second }, often)
            }, onCancel, busy)
        }
    }
}
