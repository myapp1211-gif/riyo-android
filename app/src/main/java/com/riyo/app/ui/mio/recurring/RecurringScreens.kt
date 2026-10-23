package com.riyo.app.ui.mio.recurring

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.riyo.app.domain.mio.MioNames
import com.riyo.app.domain.mio.ShowAmounts
import com.riyo.app.domain.mio.recurring.AutopayState
import com.riyo.app.domain.mio.recurring.DetailState
import com.riyo.app.domain.mio.recurring.RecurringStrings
import com.riyo.app.domain.mio.recurring.RegisterRow
import com.riyo.app.domain.mio.recurring.RegisterState
import com.riyo.app.domain.mio.recurring.SuggestionRow
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel
import com.riyo.app.ui.screens.RiyoScaffold
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme

/*
 * A22 R1: the Register, the Detail and the AutoPay section of the MIO Workspace, in the existing Riyo design system (tokens only).
 * These are STATELESS composables over the pure state models in domain/mio/recurring: they hold no data and read no storage. They are
 * NOT reachable: no route exists and the Mio tab stays locked on this branch; Compose tests render them directly.
 *
 * Names and amounts appear only through the state models, which pass them through ShowAmounts (hidden by default: "Subscription n of N"
 * and a digit-free mask). Nothing here formats money or prints a shop name itself (a scan test checks it). No message text, ever.
 * Wording: strings approved by the owner (D1 to D13 and the remaining rows of 23 Oct) come from RecurringStrings; every string in
 * RecurringUiStrings below is PROPOSED and still needs the owner's approval before shipping.
 */

/** PROPOSED wording. Not approved. Listed in the build report. */
object RecurringUiStrings {
    // 5.30 / S-R03 (PROPOSED)
    const val KEEP_THIS = "Keep this"
    const val NOT_A_SUBSCRIPTION = "Not a subscription"
    const val NOT_NOW = "Not now"
    // 5.14 / S-R16 (PROPOSED)
    const val YES_KEEP_IT = "Yes, keep it"
    const val ITS_TURNED_OFF = "It's turned off"
    const val NOT_AN_AUTOPAY = "Not an AutoPay"
    // Spec 7.2 / 7.4 headers and controls (PROPOSED)
    fun keptCount(n: Int) = "$n subscriptions you keep"
    fun autopayCount(n: Int) = "$n AutoPays you keep"
    fun possibleSubscriptions(n: Int) = "Possible subscriptions $n"
    fun possibleAutopays(n: Int) = "Possible AutoPays $n"
    const val ADD_BY_HAND = "Add by hand"
    const val ADD_PAYMENT = "Add a payment"
    const val EDIT = "Edit name or amount"
    const val REMOVE_ALL = "Remove all subscription and AutoPay records"
    const val EMPTY = "You haven't kept any subscriptions. Riyo will suggest some when it sees a pattern, or you can add one."    // 5.42 (PROPOSED)
    fun cap(n: Int) = "You've reached $n kept records. Remove one to add another."                                                   // 5.39 (PROPOSED)
    fun removeAllTitle() = "Remove all subscription and AutoPay records?"                                                              // 5.40 (PROPOSED)
    fun removeCount(n: Int) = "Remove $n records"
    const val CANCEL = "Cancel"
    const val HIDDEN_AMOUNT = "Amount hidden"
    /** The sheet that asks before keeping (5.31 as a composition of owner-approved sentences; the arrangement is PROPOSED). */
    fun keepTitle(name: String) = "Keep $name in your Subscriptions?"
    const val SHOW = "Show amounts"
    const val HIDE = "Hide amounts"
    const val USUAL_AMOUNT = "Usual amount"
    const val HISTORY = "History"
    const val EXTRA_PAYMENT = "Extra payment in the same period"
    const val SUBSCRIPTION_NOT_MATCHED = "Not matched"                                                                                // R2-11(b): a payment that fails to attach (PROPOSED)
}

@Composable
private fun ShowAmountsBar(show: ShowAmounts, onToggle: () -> Unit) {
    val c = RiyoTheme.colors
    Column(Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = onToggle, modifier = Modifier.fillMaxWidth()) { Text(if (show.visible) RecurringUiStrings.HIDE else RecurringUiStrings.SHOW) }
        Text(if (show.visible) ShowAmounts.FIRST_USE_HIDING else ShowAmounts.FIRST_USE, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
    }
}

/** A value that is hidden gets a spoken "Amount hidden" instead of dots read out. */
private fun Modifier.hiddenAs(text: String): Modifier = if (text == ShowAmounts.MASK) semantics { contentDescription = RecurringUiStrings.HIDDEN_AMOUNT } else this

@Composable
private fun Row2(left: String, right: String) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(left, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        Text(right, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary, modifier = Modifier.hiddenAs(right))
    }
}

@Composable
private fun RecordRow(row: RegisterRow, onOpen: (String) -> Unit) {
    val c = RiyoTheme.colors
    RiyoCard(onClick = { onOpen(row.recordId) }) {
        Text(row.name, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
        Row2(row.interval, row.amount)
        Text(row.statusWord + if (row.youAddedThis) " · ${RecurringStrings.YOU_ADDED_THIS}" else "", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        if (row.expectedLine.isNotBlank()) Text(row.expectedLine, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Text(row.autopayLabel, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
    }
}

/** The Subscriptions section: the Register. */
@Composable
fun SubscriptionsContent(
    state: RegisterState, suggestions: List<SuggestionRow>, show: ShowAmounts,
    onToggleShow: () -> Unit, onOpen: (String) -> Unit, onAddByHand: () -> Unit,
    onKeep: (Int) -> Unit, onNotSubscription: (Int) -> Unit, onNotNow: (Int) -> Unit, onRemoveAll: () -> Unit,
    capReached: Boolean = false, onBack: (() -> Unit)? = null,
) {
    val c = RiyoTheme.colors
    var cancelledOpen by remember { mutableStateOf(false) }
    RiyoScaffold(title = RecurringStrings.SECTION_SUBSCRIPTIONS, onBack = onBack, subtitle = MioNames.WORKSPACE) {
        item(key = "show") { ShowAmountsBar(show, onToggleShow) }
        item(key = "count") {
            Text(RecurringUiStrings.keptCount(state.rows.count { it.group != 2 }), style = MaterialTheme.typography.titleMedium, color = c.textPrimary,
                modifier = Modifier.semantics { heading() })
            if (state.addByHand) TextButton(onClick = onAddByHand) { Text(RecurringUiStrings.ADD_BY_HAND) }
            if (capReached) Text(RecurringUiStrings.cap(50), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
        if (state.rows.isEmpty() && suggestions.isEmpty()) item(key = "empty") { Text(RecurringUiStrings.EMPTY, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary) }
        state.rows.filter { it.group != 2 }.forEach { r -> item(key = "r-${r.recordId}") { RecordRow(r, onOpen) } }
        if (suggestions.isNotEmpty()) {
            item(key = "possible") { SectionLabel(RecurringUiStrings.possibleSubscriptions(suggestions.size)) }
            suggestions.forEach { s ->
                item(key = "s-${s.ref}") {
                    RiyoCard {
                        Text(s.line, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                        Text(s.evidence, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.hiddenAs(s.evidence))
                        Row(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
                            TextButton(onClick = { onKeep(s.ref) }) { Text(RecurringUiStrings.KEEP_THIS) }
                            TextButton(onClick = { onNotSubscription(s.ref) }) { Text(RecurringUiStrings.NOT_A_SUBSCRIPTION) }
                            TextButton(onClick = { onNotNow(s.ref) }) { Text(RecurringUiStrings.NOT_NOW) }
                        }
                    }
                }
            }
        }
        val cancelled = state.rows.filter { it.group == 2 }
        if (cancelled.isNotEmpty()) {
            item(key = "cancelled") {
                TextButton(onClick = { cancelledOpen = !cancelledOpen }) { Text("${RecurringStrings.SECTION_CANCELLED} (${cancelled.size})") }
                Text(RecurringStrings.CANCELLED_KEPT, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            }
            if (cancelledOpen) cancelled.forEach { r -> item(key = "c-${r.recordId}") { RecordRow(r, onOpen) } }
        }
        item(key = "notes") {
            Spacer(Modifier.height(RiyoSpacing.s))
            Text(RecurringStrings.UNLISTED_MERCHANT_NOTE, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            Text(RecurringStrings.CANNOT_ACT, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            Text(RecurringStrings.PRIVACY_RECORDS, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            if (state.removeAllVisible) OutlinedButton(onClick = onRemoveAll, modifier = Modifier.fillMaxWidth()) { Text(RecurringUiStrings.REMOVE_ALL) }
        }
    }
}

/** The record Detail. */
@Composable
fun SubscriptionDetailContent(
    d: DetailState, show: ShowAmounts, onToggleShow: () -> Unit,
    onCancelled: () -> Unit, onStillSubscribed: () -> Unit, onNotSure: () -> Unit,
    onAddPayment: () -> Unit, onEdit: () -> Unit, onRemove: () -> Unit, onBack: (() -> Unit)? = null,
) {
    val c = RiyoTheme.colors
    RiyoScaffold(title = d.name, onBack = onBack, subtitle = RecurringStrings.SECTION_SUBSCRIPTIONS) {
        item(key = "show") { ShowAmountsBar(show, onToggleShow) }
        item(key = "facts") {
            RiyoCard {
                Text(d.statusWord, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                Text(d.autopayLine, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                Row2(RecurringUiStrings.USUAL_AMOUNT, d.amount)
                Text(d.intervalLine, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                d.lastPaymentLine?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary) }
                d.expectedLine?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary) }
                d.cycleLine?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary) }
            }
        }
        if (d.canAnswer && d.question != null) item(key = "question") {
            RiyoCard {
                Text(d.question, style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.semantics { heading() })
                Row(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
                    TextButton(onClick = onCancelled) { Text(RecurringStrings.ANSWER_CANCELLED) }
                    TextButton(onClick = onStillSubscribed) { Text(RecurringStrings.ANSWER_STILL) }
                    TextButton(onClick = onNotSure) { Text(RecurringStrings.ANSWER_NOT_SURE) }
                }
            }
        }
        item(key = "history-title") { SectionLabel(RecurringUiStrings.HISTORY) }
        d.history.forEachIndexed { i, h ->
            item(key = "h-$i") {
                Row2(h.day, h.amount)
                val tags = listOfNotNull(
                    RecurringStrings.MAY_INCLUDE_DUPLICATE.takeIf { h.mayIncludeDuplicate }, RecurringUiStrings.EXTRA_PAYMENT.takeIf { h.extra },
                    RecurringStrings.YOU_ADDED_THIS.takeIf { h.youAddedThis },
                )
                if (tags.isNotEmpty()) Text(tags.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            }
        }
        item(key = "kept") { Text(d.keptBecause, style = MaterialTheme.typography.bodySmall, color = c.textMuted) }
        d.disclosures.forEachIndexed { i, t -> item(key = "d-$i") { Text(t, style = MaterialTheme.typography.bodySmall, color = c.textMuted) } }
        item(key = "actions") {
            Row(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
                TextButton(onClick = onAddPayment) { Text(RecurringUiStrings.ADD_PAYMENT) }
                TextButton(onClick = onEdit) { Text(RecurringUiStrings.EDIT) }
                TextButton(onClick = onRemove) { Text(RecurringStrings.REMOVE) }
            }
        }
    }
}

/** The AutoPay section. */
@Composable
fun AutopayContent(
    state: AutopayState, suggestions: List<SuggestionRow>, show: ShowAmounts, onToggleShow: () -> Unit,
    onOpen: (String) -> Unit, onAddByHand: () -> Unit,
    onYesKeep: (Int) -> Unit, onTurnedOff: (Int) -> Unit, onNotAnAutopay: (Int) -> Unit, onNotNow: (Int) -> Unit, onBack: (() -> Unit)? = null,
) {
    val c = RiyoTheme.colors
    RiyoScaffold(title = RecurringStrings.SECTION_AUTOPAY, onBack = onBack, subtitle = MioNames.WORKSPACE) {
        item(key = "show") { ShowAmountsBar(show, onToggleShow) }
        item(key = "count") {
            Text(RecurringUiStrings.autopayCount(state.rows.size), style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.semantics { heading() })
            TextButton(onClick = onAddByHand) { Text(RecurringUiStrings.ADD_BY_HAND) }
        }
        state.infoLines.forEachIndexed { i, t -> item(key = "i-$i") { Text(t, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary) } }
        state.rows.forEach { r ->
            item(key = "r-${r.recordId}") {
                RiyoCard(onClick = { onOpen(r.recordId) }) {
                    Text(r.name, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    Row2(r.statusWord, r.amount)
                    r.expectedLine?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textSecondary) }
                    r.lastNoticeLine?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textMuted) }
                }
            }
        }
        if (suggestions.isNotEmpty()) {
            item(key = "possible") { SectionLabel(RecurringUiStrings.possibleAutopays(suggestions.size)) }
            suggestions.forEach { s ->
                item(key = "s-${s.ref}") {
                    RiyoCard {
                        Text(s.line, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                        Text(s.evidence, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
                            TextButton(onClick = { onYesKeep(s.ref) }) { Text(RecurringUiStrings.YES_KEEP_IT) }
                            TextButton(onClick = { onTurnedOff(s.ref) }) { Text(RecurringUiStrings.ITS_TURNED_OFF) }
                            TextButton(onClick = { onNotAnAutopay(s.ref) }) { Text(RecurringUiStrings.NOT_AN_AUTOPAY) }
                            TextButton(onClick = { onNotNow(s.ref) }) { Text(RecurringUiStrings.NOT_NOW) }
                        }
                    }
                }
            }
        }
        item(key = "notes") {
            Text(state.cannotActLine, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            Text(RecurringStrings.PRIVACY_RECORDS, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        }
    }
}

/**
 * The sheet that asks before anything is kept. It names what is being kept (the one place a name and amount are shown without the
 * global switch) and does not change Show amounts. The sentences are owner-approved ones, arranged here (the arrangement is PROPOSED).
 */
@Composable
fun KeepSheetContent(name: String, amount: String, onKeep: () -> Unit, onNotNow: () -> Unit) {
    val c = RiyoTheme.colors
    RiyoCard {
        Text(RecurringUiStrings.keepTitle(name), style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        Text(amount, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
        Text(RecurringStrings.PRIVACY_RECORDS, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Text(RecurringStrings.PRIVACY_PAYMENTS_KEPT, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Text(RecurringStrings.LINKAGE_TOTALS_SHORT, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Text(RecurringStrings.CANNOT_ACT, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Text(RecurringStrings.DELETE_HISTORY_KEEPS_RECORDS, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
            TextButton(onClick = onKeep) { Text(RecurringUiStrings.KEEP_THIS) }
            TextButton(onClick = onNotNow) { Text(RecurringUiStrings.NOT_NOW) }
        }
    }
}

/** The sheet that asks before removing everything: it names the count and says what stays (the one-way codes). */
@Composable
fun RemoveAllSheetContent(count: Int, onRemove: () -> Unit, onCancel: () -> Unit) {
    val c = RiyoTheme.colors
    RiyoCard {
        Text(RecurringUiStrings.removeAllTitle(), style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        Text(RecurringStrings.REMOVE_ALL_NOTE, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
            TextButton(onClick = onRemove) { Text(RecurringUiStrings.removeCount(count)) }
            TextButton(onClick = onCancel) { Text(RecurringUiStrings.CANCEL) }
        }
    }
}

/** The one question after "Yes, I cancelled it": asked once. */
@Composable
fun RemoveNowSheetContent(text: String, onRemove: () -> Unit, onKeepAsCancelled: () -> Unit) {
    val c = RiyoTheme.colors
    RiyoCard {
        Text(text, style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        Text(RecurringStrings.PRIVACY_ONE_WAY_CODE, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
            TextButton(onClick = onRemove) { Text(RecurringStrings.REMOVE) }
            TextButton(onClick = onKeepAsCancelled) { Text(RecurringStrings.KEEP_AS_CANCELLED) }
        }
    }
}
