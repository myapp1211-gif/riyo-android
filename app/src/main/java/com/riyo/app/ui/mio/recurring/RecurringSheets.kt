package com.riyo.app.ui.mio.recurring

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import com.riyo.app.domain.mio.recurring.AutopayStatus
import com.riyo.app.domain.mio.recurring.RecurringStrings
import com.riyo.app.domain.mio.recurring.RouteBWords
import com.riyo.app.domain.mio.recurring.SuggestionRow
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme

/*
 * MB-2 Route B sheets (spec S-06, S-10, S-13, S-14 and the Change AutoPay status sheet, V-33). Stateless: each shows what it is given
 * and reports the owner's tap. Words from RouteBWords (UNAPPROVED until the batch line) and the approved RecurringStrings only.
 * A sheet takes focus on its title when it opens; closing it (Back or a swipe) writes nothing (A-4).
 */

/** A modal sheet: it takes focus on its title, and Back or a swipe closes it and writes nothing. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RouteBSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = RiyoTheme.colors.surface) {
        androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(RiyoSpacing.m), content = content)
    }
}

/** The sheet's title: a heading that takes focus when the sheet opens (A-4). */
@Composable
internal fun SheetTitle(text: String) {
    val focus = remember { FocusRequester() }
    Text(text, style = MaterialTheme.typography.titleMedium, color = RiyoTheme.colors.textPrimary,
        modifier = Modifier.semantics { heading() }.focusRequester(focus).focusable())
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

/**
 * S-06: consent for keeping an AutoPay record after "Yes, keep it". The real name (the A22-25 exception); an Amount field that starts
 * empty (V-15); W-29, W-28, W-25, W-33. Keep this writes ACTIVE and today's day; an empty or zero amount refuses with W-76.
 */
@Composable
fun AutopayConsentSheetContent(
    name: String, amountText: String, onAmount: (String) -> Unit, onKeep: () -> Unit, onNotNow: () -> Unit, refusal: String? = null, busy: Boolean = false,
) {
    val c = RiyoTheme.colors
    RiyoCard {
        SheetTitle(RouteBWords.fill("W-70", "name" to name))
        OutlinedTextField(amountText, { onAmount(it) }, label = { Text(RouteBWords.t("W-71", "amount")) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        Text(RecurringStrings.PRIVACY_RECORDS, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Text(RecurringStrings.PRIVACY_PAYMENTS_KEPT, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Text(RecurringStrings.CANNOT_ACT, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Text(RecurringStrings.DELETE_HISTORY_KEEPS_RECORDS, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        refusal?.let { StatusLine(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
            TextButton(onClick = onKeep, enabled = !busy) { Text(RecurringUiStrings.KEEP_THIS) }
            TextButton(onClick = onNotNow) { Text(RecurringUiStrings.NOT_NOW) }
        }
    }
}

/**
 * S-10 (OQ-4 a): before Remove on the Detail. W-68 with the name as shown (its hidden form while hidden, W-93). Remove (W-20) is not
 * the default action: Cancel comes first. [failure] is W-94; nothing is removed then.
 */
@Composable
fun RemoveRecordSheetContent(name: String, onRemove: () -> Unit, onCancel: () -> Unit, failure: String? = null, busy: Boolean = false) {
    RiyoCard {
        SheetTitle(RouteBWords.fill("W-68", "name" to name))
        failure?.let { StatusLine(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
            TextButton(onClick = onCancel) { Text(RecurringUiStrings.CANCEL) }
            TextButton(onClick = onRemove, enabled = !busy) { Text(RecurringStrings.REMOVE) }
        }
    }
}

/**
 * S-14: "Why am I seeing this?": exactly the evidence the suggestion rests on (the days, the gap, and with Show amounts on the
 * amounts; or the alert's day). Nothing Riyo guesses beyond it, never message words. Back closes it.
 */
@Composable
fun WhySheetContent(row: SuggestionRow) {
    val c = RiyoTheme.colors
    RiyoCard {
        SheetTitle(RecurringStrings.WHY_TITLE)
        Text(row.why, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
        row.whyAmounts.forEach { a -> Text(a, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.hiddenAs(a)) }
    }
}

/**
 * The "Change AutoPay status" sheet (V-33; A22-22 "the record's toggle"). Only the owner sets the status. As drawn (Q-10): no Cancel
 * button (Back or a swipe closes it and writes nothing) and no W-25. "Not sure" (W-19) only for a record in Subscriptions.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutopayStatusSheetContent(inSubscriptions: Boolean, onPick: (AutopayStatus) -> Unit, failure: String? = null) {
    RiyoCard {
        SheetTitle(RecurringUiStrings.CHANGE_AUTOPAY)
        failure?.let { StatusLine(it) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
            TextButton(onClick = { onPick(AutopayStatus.ACTIVE) }) { Text(RouteBWords.t("W-71", "active")) }
            TextButton(onClick = { onPick(AutopayStatus.INACTIVE) }) { Text(RouteBWords.t("W-71", "off")) }
            if (inSubscriptions) TextButton(onClick = { onPick(AutopayStatus.UNKNOWN) }) { Text(RecurringStrings.ANSWER_NOT_SURE) }
        }
    }
}
