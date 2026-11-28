package com.riyo.app.ui.mio.recurring

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import java.time.LocalDate
import java.time.Month

/*
 * MB-2 Route B forms (spec S-07 Add by hand, S-08 Add a payment, S-09 Edit). Stateless apart from what the owner is typing, which is
 * held only while the form is open (never saved). What the owner types is shown while typing (a reading of the A22-25 consent
 * exception). A form never opens filled with a stored name or amount while Show amounts is off (S-09, T-06 (f)). The refusals are
 * the write's own words (W-46, W-73 to W-76, W-84; BD-01 for the Day), each at its field where it is about one (V-36, spec S-07
 * "errors tied to their field"; re-check M-13 and M-14). Titles use the button words (V-12). Save is the drawn filled button (V-35).
 */

/** The owner's typed amount as paise, or null when it is not a positive amount. Parsing only: nothing here formats money. */
fun typedPaise(text: String): Long? = runCatching {
    text.trim().filterNot { it == ',' }.toBigDecimal().movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).longValueExact()
}.getOrNull()?.takeIf { it > 0 }

/**
 * S-08's Day as the owner typed it (V-13: a text field, no platform date picker): a day number and a month, in either order, as the
 * Detail writes days ("20 Nov"; a full month name and a four-digit year are also read). With no year it is this year's day. Null
 * when it is not such a day or when it is after [today] (spec S-08: not after today): the form then says BD-01 and saves nothing.
 * Nothing is guessed: a day after today is refused, never moved to last year.
 */
fun typedDay(text: String, today: LocalDate): LocalDate? {
    val parts = text.trim().split(' ', '\t', ',').filter { it.isNotEmpty() }
    if (parts.size !in 2..3) return null
    val year = if (parts.size == 3) parts[2].takeIf { it.length == 4 && it.all(Char::isDigit) }?.toInt() ?: return null else today.year
    val (dayPart, monthPart) = when {
        parts[0].all(Char::isDigit) -> parts[0] to parts[1]
        parts[1].all(Char::isDigit) -> parts[1] to parts[0]
        else -> return null
    }
    val day = dayPart.takeIf { it.length <= 2 }?.toIntOrNull() ?: return null
    val month = Month.values().singleOrNull { monthPart.length >= 3 && it.name.startsWith(monthPart.uppercase()) } ?: return null
    val d = runCatching { LocalDate.of(year, month, day) }.getOrNull() ?: return null
    return d.takeIf { !it.isAfter(today) }
}

/** Where each refusal is shown (M-13): at the Name, Day or Amount field, or as a line above Save. */
data class FormRefusals(val name: String? = null, val day: String? = null, val amount: String? = null, val form: String? = null) {
    val any: Boolean get() = name != null || day != null || amount != null || form != null

    companion object {
        /** A write's own words, placed at their field: W-73 to W-75 at the Name, W-76 at the Amount, anything else above Save. */
        fun of(words: String): FormRefusals = when (words) {
            RouteBWords.t("W-73"), RouteBWords.t("W-74"), RouteBWords.t("W-75") -> FormRefusals(name = words)
            RouteBWords.t("W-76") -> FormRefusals(amount = words)
            else -> FormRefusals(form = words)
        }
    }
}

@Composable
private fun FormNotes() {
    Note(RecurringStrings.PRIVACY_RECORDS)
    Note(RecurringStrings.PRIVACY_PAYMENTS_KEPT)
    Note(RecurringStrings.DELETE_HISTORY_KEEPS_RECORDS)
}

/** A text field with its refusal under it, in the error colour, tied to the field (S-07 accessibility); its spoken error is the refusal (N-2). */
@Composable
private fun Field(value: String, onValue: (String) -> Unit, label: String, error: String?, decimal: Boolean = false) {
    OutlinedTextField(value, onValue, label = { Text(label) }, singleLine = true, colors = refusedFieldColors(error != null),
        supportingText = if (error != null) { { ErrorLine(error) } } else null,
        keyboardOptions = if (decimal) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default, modifier = Modifier.fillMaxWidth().refusedAs(error))
}

@Composable
private fun SaveCancel(onSave: () -> Unit, onCancel: () -> Unit, busy: Boolean, formError: String?) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
        formError?.let { ErrorLine(it) }
        FilledAction(RouteBWords.t("W-72", "save"), onSave, enabled = !busy)
        TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text(RouteBWords.t("W-72", "cancel")) }
    }
}

/**
 * S-07. [autopay] false: the subscription form (Name, Amount, How often required). True: the AutoPay form (Name, Amount, AutoPay
 * status Active / Turned off, How often optional: "Not sure" leaves it unknown, allowed for an AutoPay-only record). The section it
 * adds to is its subtitle (W-04, as drawn; M-17).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddByHandForm(
    autopay: Boolean, onSave: (name: String, amountText: String, interval: RecurringInterval, status: AutopayStatus) -> Unit, onCancel: () -> Unit,
    refusal: FormRefusals = FormRefusals(), busy: Boolean = false,
) {
    var name by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var interval by remember { mutableStateOf(if (autopay) RecurringInterval.UNKNOWN else RecurringInterval.MONTHLY) }
    var status by remember { mutableStateOf(AutopayStatus.ACTIVE) }
    RiyoScaffold(title = RecurringUiStrings.ADD_BY_HAND, onBack = onCancel, subtitle = if (autopay) RecurringStrings.SECTION_AUTOPAY else RecurringStrings.SECTION_SUBSCRIPTIONS) {
        item(key = "fields") {
            Field(name, { name = it }, RouteBWords.t("W-71", "name"), refusal.name)
            Field(amount, { amount = it }, RouteBWords.t("W-71", "amount"), refusal.amount, decimal = true)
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
            SaveCancel({ onSave(name, amount, interval, if (autopay) status else AutopayStatus.UNKNOWN) }, onCancel, busy, refusal.form)
        }
    }
}

/**
 * S-08: a Day (no time of day; not after today) and an Amount. The Day is a text field (V-13), starting with [today] written as the
 * Detail writes days; an unreadable day or one after today is refused at the field with BD-01 (re-check H-3). No platform date
 * picker and no platform words.
 */
@Composable
fun AddPaymentForm(today: LocalDate, onSave: (dayText: String, amountText: String) -> Unit, onCancel: () -> Unit, refusal: FormRefusals = FormRefusals(), busy: Boolean = false) {
    var day by remember { mutableStateOf(RecurringStrings.day(today)) }
    var amount by remember { mutableStateOf("") }
    RiyoScaffold(title = RecurringUiStrings.ADD_PAYMENT, onBack = onCancel) {
        item(key = "fields") {
            Field(day, { day = it }, RouteBWords.t("W-71", "day"), refusal.day)
            Field(amount, { amount = it }, RouteBWords.t("W-71", "amount"), refusal.amount, decimal = true)
        }
        item(key = "actions") { SaveCancel({ onSave(day, amount) }, onCancel, busy, refusal.form) }
    }
}

/**
 * S-09: Name, Amount and How often. [start] is the stored name and amount, given only while Show amounts is on. While it is off
 * ([start] null), the Name and Amount are read-only fields holding the mask W-03 (as drawn, M-17), spoken as [hiddenName] and
 * "Amount hidden", with DR-01, and are never filled with the stored values; How often can still be changed and saved (Q-9 (a) as
 * drawn), which writes the stored name and amount unchanged. [onSave] gets null for a field that is masked or not changed.
 */
@Composable
fun EditForm(
    start: Pair<String, String>?, hiddenName: String, interval: RecurringInterval, allowUnknown: Boolean,
    onSave: (name: String?, amountText: String?, interval: RecurringInterval) -> Unit, onCancel: () -> Unit, refusal: FormRefusals = FormRefusals(), busy: Boolean = false,
) {
    var name by remember { mutableStateOf(start?.first.orEmpty()) }
    var amount by remember { mutableStateOf(start?.second.orEmpty()) }
    var often by remember { mutableStateOf(interval) }
    RiyoScaffold(title = RecurringUiStrings.EDIT, onBack = onCancel) {
        item(key = "fields") {
            if (start == null) {
                OutlinedTextField(ShowAmounts.MASK, {}, readOnly = true, label = { Text(RouteBWords.t("W-71", "name")) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = hiddenName })
                OutlinedTextField(ShowAmounts.MASK, {}, readOnly = true, label = { Text(RouteBWords.t("W-71", "amount")) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = RecurringUiStrings.HIDDEN_AMOUNT })
                InfoLine(RouteBWords.t("DR-01"), warning = false)
            } else {
                Field(name, { name = it }, RouteBWords.t("W-71", "name"), refusal.name)
                Field(amount, { amount = it }, RouteBWords.t("W-71", "amount"), refusal.amount, decimal = true)
            }
            Fact(RouteBWords.t("W-71", "often"))
            IntervalChoices(often, { often = it }, allowUnknown = allowUnknown)
        }
        item(key = "actions") {
            SaveCancel({
                if (start == null) onSave(null, null, often)
                else onSave(name.takeIf { it != start.first }, amount.takeIf { it != start.second }, often)
            }, onCancel, busy, refusal.form)
        }
    }
}
