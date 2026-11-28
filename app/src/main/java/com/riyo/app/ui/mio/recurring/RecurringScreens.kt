package com.riyo.app.ui.mio.recurring

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.riyo.app.domain.mio.MioNames
import com.riyo.app.domain.mio.ShowAmounts
import com.riyo.app.domain.mio.recurring.AutopayState
import com.riyo.app.domain.mio.recurring.DetailState
import com.riyo.app.domain.mio.recurring.RecurringInterval
import com.riyo.app.domain.mio.recurring.RecurringStrings
import com.riyo.app.domain.mio.recurring.RegisterRow
import com.riyo.app.domain.mio.recurring.RegisterState
import com.riyo.app.domain.mio.recurring.RouteBWords
import com.riyo.app.domain.mio.recurring.SuggestionRow
import com.riyo.app.domain.mio.recurring.intervalWord
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel
import com.riyo.app.ui.screens.RiyoScaffold
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme

/*
 * A22 R1, MB-2 Route B: the Subscriptions section (S-02), the record Detail (S-03), the AutoPay section (S-04) and the consent and
 * remove sheets, in the Riyo design system (semantic tokens only; on a Look 1 route they render in the approved Look 1 colours).
 * These are STATELESS composables over the pure state models in domain/mio/recurring: they hold no data and read no storage.
 *
 * Names and amounts appear only through the state models, which pass them through ShowAmounts (hidden by default: "Subscription n of
 * N", "AutoPay n of N" and a digit-free mask spoken "Amount hidden"). Nothing here formats money or prints a shop name itself (a scan
 * test checks it). No message text, ever. Every word comes from RouteBWords or the approved RecurringStrings (T-18): the MB-2 words
 * are UNAPPROVED until the owner's batch line names them, and nothing is installed while any is.
 */

/** The Route B words used by the screens, from the one table (RouteBWords). UNAPPROVED until the owner's batch line. */
object RecurringUiStrings {
    val KEEP_THIS get() = RouteBWords.t("W-41", "keep")
    val NOT_A_SUBSCRIPTION get() = RouteBWords.t("W-41", "not")
    val NOT_NOW get() = RouteBWords.t("W-41", "later")
    val YES_KEEP_IT get() = RouteBWords.t("W-42", "yes")
    val ITS_TURNED_OFF get() = RouteBWords.t("W-42", "off")
    val NOT_AN_AUTOPAY get() = RouteBWords.t("W-42", "not")
    val KEPT_HEADING get() = RouteBWords.t("W-39", "subscriptions")
    val AUTOPAYS_HEADING get() = RouteBWords.t("W-39", "autopay")
    val POSSIBLE_SUBSCRIPTIONS get() = RouteBWords.t("W-40", "subscriptions")
    val POSSIBLE_AUTOPAYS get() = RouteBWords.t("W-40", "autopay")
    val ADD_BY_HAND get() = RouteBWords.t("W-43", "add")
    val ADD_PAYMENT get() = RouteBWords.t("W-43", "payment")
    val EDIT get() = RouteBWords.t("W-44")
    val REMOVE_ALL get() = RouteBWords.t("W-35")
    val EMPTY get() = RouteBWords.t("W-45")
    val EMPTY_AUTOPAY get() = RouteBWords.t("W-79")
    val REMOVE_ALL_TITLE get() = RouteBWords.t("W-47", "title")
    val REMOVE_ALL_BUTTON get() = RouteBWords.t("W-47", "remove")
    val CANCEL get() = RouteBWords.t("W-47", "cancel")
    val HIDDEN_AMOUNT get() = RouteBWords.t("W-38")
    fun keepTitle(name: String) = RouteBWords.fill("W-48", "name" to name)
    val SHOW get() = RouteBWords.t("W-01", "show")
    val HIDE get() = RouteBWords.t("W-01", "hide")
    val USUAL_AMOUNT get() = RouteBWords.t("W-49", "usual")
    val HISTORY get() = RouteBWords.t("W-49", "history")
    val EXTRA_PAYMENT get() = RouteBWords.t("W-49", "extra")
    val LOADING get() = RouteBWords.t("W-64")
    val READ_FAULT get() = RouteBWords.t("W-65")
    val GONE get() = RouteBWords.t("W-67")
    val SUGGESTION_MARKER get() = RouteBWords.t("W-77")
    val CHANGE_AUTOPAY get() = RouteBWords.t("W-90")
    val OPENS_THE_RECORD get() = RouteBWords.t("SL-07")
    val COLLAPSED get() = RouteBWords.t("SL-09", "collapsed")
    val EXPANDED get() = RouteBWords.t("SL-09", "expanded")
    /** W-50: not shown on Route B (OQ-5 a: "Not matched" payments wait for the payments list). Not on the batch. */
    const val SUBSCRIPTION_NOT_MATCHED = "Not matched"
}

@Composable
internal fun ShowAmountsBar(show: ShowAmounts, onToggle: () -> Unit) {
    val c = RiyoTheme.colors
    Column(Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = onToggle, modifier = Modifier.fillMaxWidth()) { Text(if (show.visible) RecurringUiStrings.HIDE else RecurringUiStrings.SHOW) }
        Text(if (show.visible) ShowAmounts.FIRST_USE_HIDING else ShowAmounts.FIRST_USE, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
    }
}

/** A value that is hidden gets a spoken "Amount hidden" instead of dots read out. */
internal fun Modifier.hiddenAs(text: String): Modifier = if (text == ShowAmounts.MASK) semantics { contentDescription = RecurringUiStrings.HIDDEN_AMOUNT } else this

/** A polite status line (W-64, W-65, a refusal): announced once, never by colour alone. */
@Composable
internal fun StatusLine(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = RiyoTheme.colors.textSecondary, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
internal fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = RiyoTheme.colors.textPrimary, modifier = Modifier.semantics { heading() })
}

@Composable
internal fun Note(text: String) { Text(text, style = MaterialTheme.typography.bodySmall, color = RiyoTheme.colors.textMuted) }

@Composable
internal fun Fact(text: String) { Text(text, style = MaterialTheme.typography.bodyMedium, color = RiyoTheme.colors.textSecondary) }

@Composable
private fun Row2(left: String, right: String) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(left, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        Text(right, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary, modifier = Modifier.hiddenAs(right))
    }
}

/** A row that opens a record: one button whose spoken label is its text, with hidden values spoken per G-1 (SL-07 as its action). */
@Composable
private fun RecordRow(row: RegisterRow, onOpen: (String) -> Unit) {
    val c = RiyoTheme.colors
    RiyoCard(modifier = Modifier.clickable(onClickLabel = RecurringUiStrings.OPENS_THE_RECORD, role = Role.Button) { onOpen(row.recordId) }) {
        Text(row.name, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
        Row2(row.interval.takeIf { it != intervalWord(RecurringInterval.UNKNOWN) }.orEmpty(), row.amount)
        Text(row.statusWord + if (row.youAddedThis) " · ${RecurringStrings.YOU_ADDED_THIS}" else "", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        if (row.expectedLine.isNotBlank()) Text(row.expectedLine, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Text(row.autopayLabel, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
    }
}

/** A suggestion: never drawn like a kept row (its own group, the "Riyo's suggestion" marker and the "Riyo saw…" wording). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuggestionCard(s: SuggestionRow, buttons: List<Pair<String, () -> Unit>>, onWhy: () -> Unit, enabled: Boolean) {
    val c = RiyoTheme.colors
    RiyoCard {
        Text(RecurringUiStrings.SUGGESTION_MARKER, style = MaterialTheme.typography.labelMedium, color = c.textMuted)
        s.label?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = c.textPrimary) }
        Text(s.line, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
        Text(s.evidence, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        if (s.amount.isNotEmpty()) Text(s.amount, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.hiddenAs(s.amount))
        // Three or four buttons wrap at the largest font size, never clipped (A-5).
        FlowRow(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
            buttons.forEach { (label, act) -> TextButton(onClick = act, enabled = enabled) { Text(label) } }
            TextButton(onClick = onWhy) { Text(RecurringStrings.WHY_TITLE) }
        }
    }
}

/**
 * The Subscriptions section: the Register (S-02 and its states S-02a to S-02i). [records] loading shows W-64 in the kept part;
 * [suggestionsLoading] W-64 under "Possible subscriptions"; [suggestionsFault] W-65 there (S-02e: no suggestion from a partial read,
 * no two-payment line, and no W-45). W-45 shows only after both reads ended with nothing. [capLine] is the write's own W-46.
 * [writesEnabled] is false until the kept part has loaded, because writes wait for the re-key try (S-02a).
 */
@Composable
fun SubscriptionsContent(
    state: RegisterState, suggestions: List<SuggestionRow>, show: ShowAmounts,
    onToggleShow: () -> Unit, onOpen: (String) -> Unit, onAddByHand: () -> Unit,
    onKeep: (Int) -> Unit, onNotSubscription: (Int) -> Unit, onNotNow: (Int) -> Unit, onRemoveAll: () -> Unit,
    onBack: (() -> Unit)? = null,
    recordsLoading: Boolean = false, suggestionsLoading: Boolean = false, suggestionsFault: Boolean = false,
    twoPayments: List<String> = emptyList(), onWhy: (Int) -> Unit = {}, capLine: String? = null, answeredNote: Boolean = false,
) {
    val c = RiyoTheme.colors
    var cancelledOpen by remember { mutableStateOf(false) }
    val writesEnabled = !recordsLoading
    RiyoScaffold(title = RecurringStrings.SECTION_SUBSCRIPTIONS, onBack = onBack, subtitle = MioNames.WORKSPACE) {
        item(key = "show") { ShowAmountsBar(show, onToggleShow) }
        item(key = "kept") {
            Heading(RecurringUiStrings.KEPT_HEADING)
            if (state.addByHand) TextButton(onClick = onAddByHand, enabled = writesEnabled) { Text(RecurringUiStrings.ADD_BY_HAND) }
            capLine?.let { StatusLine(it) }
        }
        if (recordsLoading) item(key = "kept-loading") { StatusLine(RecurringUiStrings.LOADING) }
        val nothing = !recordsLoading && state.rows.isEmpty() && !suggestionsLoading && !suggestionsFault && suggestions.isEmpty()
        if (nothing) item(key = "empty") { Text(RecurringUiStrings.EMPTY, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary) }
        state.rows.filter { it.group != 2 && !it.cantMatch }.forEach { r -> item(key = "r-${r.recordId}") { RecordRow(r, onOpen) } }
        item(key = "possible") {
            SectionLabel(RecurringUiStrings.POSSIBLE_SUBSCRIPTIONS, Modifier.semantics { heading() })
            when {
                suggestionsLoading -> StatusLine(RecurringUiStrings.LOADING)
                suggestionsFault -> StatusLine(RecurringUiStrings.READ_FAULT)
            }
            if (answeredNote) Note(RecurringStrings.NOT_A_SUBSCRIPTION_NOTE)
        }
        if (!suggestionsLoading && !suggestionsFault) {
            suggestions.forEach { s ->
                item(key = "s-${s.ref}") {
                    SuggestionCard(s, listOf(RecurringUiStrings.KEEP_THIS to { onKeep(s.ref) }, RecurringUiStrings.NOT_A_SUBSCRIPTION to { onNotSubscription(s.ref) },
                        RecurringUiStrings.NOT_NOW to { onNotNow(s.ref) }), { onWhy(s.ref) }, writesEnabled)
                }
            }
            twoPayments.forEachIndexed { i, t -> item(key = "two-$i") { Fact(t) } }
        }
        val cantMatch = state.rows.filter { it.cantMatch }
        if (cantMatch.isNotEmpty()) {
            item(key = "cant-match") { SectionLabel(RecurringStrings.CANT_MATCH, Modifier.semantics { heading() }) }
            cantMatch.forEach { r -> item(key = "m-${r.recordId}") { RecordRow(r, onOpen) } }
        }
        val cancelled = state.rows.filter { it.group == 2 && !it.cantMatch }
        if (cancelled.isNotEmpty()) {
            item(key = "cancelled") {
                TextButton(onClick = { cancelledOpen = !cancelledOpen },
                    modifier = Modifier.semantics { stateDescription = if (cancelledOpen) RecurringUiStrings.EXPANDED else RecurringUiStrings.COLLAPSED }) {
                    Text(RecurringStrings.SECTION_CANCELLED)
                }
                Note(RecurringStrings.CANCELLED_KEPT)
            }
            if (cancelledOpen) cancelled.forEach { r -> item(key = "c-${r.recordId}") { RecordRow(r, onOpen) } }
        }
        item(key = "notes") {
            Spacer(Modifier.height(RiyoSpacing.s))
            Note(RecurringStrings.UNLISTED_MERCHANT_NOTE)
            Note(RecurringStrings.AUTOPAY_WORDING_NOTE)
            Note(RecurringStrings.CANNOT_ACT)
            Note(RecurringStrings.PRIVACY_RECORDS)
            Note(RecurringStrings.OTHER_CURRENCY)
            if (state.removeAllVisible) OutlinedButton(onClick = onRemoveAll, enabled = writesEnabled, modifier = Modifier.fillMaxWidth()) { Text(RecurringUiStrings.REMOVE_ALL) }
        }
    }
}

/** S-03a: the record is no longer there (removed elsewhere, by Remove all, or a write said NotFound). Never a blank page. */
@Composable
fun RecordGoneContent(onBack: (() -> Unit)?) {
    RiyoScaffold(title = RecurringStrings.SECTION_SUBSCRIPTIONS, onBack = onBack) {
        item(key = "gone") { StatusLine(RecurringUiStrings.GONE) }
    }
}

/** The record Detail (S-03, S-03b, S-03c). [subtitle] is the section it came from (W-04). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubscriptionDetailContent(
    d: DetailState, show: ShowAmounts, onToggleShow: () -> Unit,
    onCancelled: () -> Unit, onStillSubscribed: () -> Unit, onNotSure: () -> Unit,
    onAddPayment: () -> Unit, onEdit: () -> Unit, onRemove: () -> Unit, onBack: (() -> Unit)? = null,
    subtitle: String = RecurringStrings.SECTION_SUBSCRIPTIONS, onChangeAutopay: () -> Unit = {}, failure: String? = null,
) {
    val c = RiyoTheme.colors
    RiyoScaffold(title = d.name, onBack = onBack, subtitle = subtitle) {
        item(key = "show") { ShowAmountsBar(show, onToggleShow) }
        item(key = "facts") {
            RiyoCard {
                Text(d.statusWord, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                Text(d.autopayLine, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                Row2(RecurringUiStrings.USUAL_AMOUNT, d.amount)
                Fact(d.intervalLine)
                d.lastPaymentLine?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary) }
                d.expectedLine?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary) }
                d.cycleLine?.let { Fact(it) }
                d.noticeLine?.let { Fact(it) }
                d.amountChangeLine?.let { Fact(it) }
                d.afterCancelledLine?.let { Fact(it) }
                d.cancelledAutopayLine?.let { Fact(it) }
                d.fitsMoreThanOne.forEach { Fact(it) }
            }
        }
        if (d.canAnswer && d.question != null) item(key = "question") {
            RiyoCard {
                Text(d.question, style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.semantics { heading() })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
                    TextButton(onClick = onCancelled) { Text(RecurringStrings.ANSWER_CANCELLED) }
                    TextButton(onClick = onStillSubscribed) { Text(RecurringStrings.ANSWER_STILL) }
                    TextButton(onClick = onNotSure) { Text(RecurringStrings.ANSWER_NOT_SURE) }
                }
            }
        }
        if (d.hasPayments) {
            item(key = "history-title") { SectionLabel(RecurringUiStrings.HISTORY, Modifier.semantics { heading() }) }
            d.history.forEachIndexed { i, h ->
                item(key = "h-$i") {
                    Row2(h.day, h.amount)
                    val tags = listOfNotNull(
                        RecurringStrings.MAY_INCLUDE_DUPLICATE.takeIf { h.mayIncludeDuplicate }, RecurringUiStrings.EXTRA_PAYMENT.takeIf { h.extra },
                        RecurringStrings.YOU_ADDED_THIS.takeIf { h.youAddedThis }, RecurringStrings.SEEN_IN_AN_ALERT.takeIf { h.seenInAlert },
                    )
                    if (tags.isNotEmpty()) Note(tags.joinToString(" · "))
                }
            }
            item(key = "kept") { Note(d.keptBecause) }
        }
        d.disclosures.forEachIndexed { i, t -> item(key = "d-$i") { Note(t) } }
        item(key = "actions") {
            failure?.let { StatusLine(it) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
                TextButton(onClick = onAddPayment) { Text(RecurringUiStrings.ADD_PAYMENT) }
                TextButton(onClick = onEdit) { Text(RecurringUiStrings.EDIT) }
                TextButton(onClick = onRemove) { Text(RecurringStrings.REMOVE) }
                TextButton(onClick = onChangeAutopay) { Text(RecurringUiStrings.CHANGE_AUTOPAY) }
            }
        }
    }
}

/**
 * The AutoPay section (S-04 and its states S-04a to S-04e). As the Subscriptions section; in addition, the lines that come from
 * notices (W-57 and A22-21's announced day) show only once the notices are read, and never after a fault (S-04e).
 */
@Composable
fun AutopayContent(
    state: AutopayState, suggestions: List<SuggestionRow>, show: ShowAmounts, onToggleShow: () -> Unit,
    onOpen: (String) -> Unit, onAddByHand: () -> Unit,
    onYesKeep: (Int) -> Unit, onTurnedOff: (Int) -> Unit, onNotAnAutopay: (Int) -> Unit, onNotNow: (Int) -> Unit, onBack: (() -> Unit)? = null,
    recordsLoading: Boolean = false, suggestionsLoading: Boolean = false, suggestionsFault: Boolean = false,
    onWhy: (Int) -> Unit = {}, onRemoveAll: () -> Unit = {}, capLine: String? = null, answeredNote: Boolean = false,
) {
    val c = RiyoTheme.colors
    val writesEnabled = !recordsLoading
    RiyoScaffold(title = RecurringStrings.SECTION_AUTOPAY, onBack = onBack, subtitle = MioNames.WORKSPACE) {
        item(key = "show") { ShowAmountsBar(show, onToggleShow) }
        item(key = "kept") {
            Heading(RecurringUiStrings.AUTOPAYS_HEADING)
            TextButton(onClick = onAddByHand, enabled = writesEnabled) { Text(RecurringUiStrings.ADD_BY_HAND) }
            capLine?.let { StatusLine(it) }
        }
        if (recordsLoading) item(key = "kept-loading") { StatusLine(RecurringUiStrings.LOADING) }
        val nothing = !recordsLoading && state.rows.isEmpty() && !suggestionsLoading && !suggestionsFault && suggestions.isEmpty()
        if (nothing) item(key = "empty") { Text(RecurringUiStrings.EMPTY_AUTOPAY, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary) }
        state.infoLines.forEachIndexed { i, t -> item(key = "i-$i") { Fact(t) } }
        state.rows.forEach { r ->
            item(key = "r-${r.recordId}") {
                RiyoCard(modifier = Modifier.clickable(onClickLabel = RecurringUiStrings.OPENS_THE_RECORD, role = Role.Button) { onOpen(r.recordId) }) {
                    Text(r.name, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    Row2(r.statusWord, r.amount)
                    r.expectedLine?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textSecondary) }
                    r.lastNoticeLine?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textMuted) }
                }
            }
        }
        item(key = "possible") {
            SectionLabel(RecurringUiStrings.POSSIBLE_AUTOPAYS, Modifier.semantics { heading() })
            when {
                suggestionsLoading -> StatusLine(RecurringUiStrings.LOADING)
                suggestionsFault -> StatusLine(RecurringUiStrings.READ_FAULT)
            }
            if (answeredNote) Note(RecurringStrings.NOT_A_SUBSCRIPTION_NOTE)
        }
        if (!suggestionsLoading && !suggestionsFault) suggestions.forEach { s ->
            item(key = "s-${s.ref}") {
                SuggestionCard(s, listOf(RecurringUiStrings.YES_KEEP_IT to { onYesKeep(s.ref) }, RecurringUiStrings.ITS_TURNED_OFF to { onTurnedOff(s.ref) },
                    RecurringUiStrings.NOT_AN_AUTOPAY to { onNotAnAutopay(s.ref) }, RecurringUiStrings.NOT_NOW to { onNotNow(s.ref) }), { onWhy(s.ref) }, writesEnabled)
            }
        }
        item(key = "notes") {
            Note(state.cannotActLine)
            Note(RecurringStrings.PRIVACY_RECORDS)
            if (state.removeAllVisible) OutlinedButton(onClick = onRemoveAll, enabled = writesEnabled, modifier = Modifier.fillMaxWidth()) { Text(RecurringUiStrings.REMOVE_ALL) }
        }
    }
}

/**
 * S-05: the sheet that asks before anything is kept. It names what is being kept (the one place a name and amount are shown without
 * the global switch, A22-25) and does not change Show amounts. [interval] is Riyo's inferred one, which the owner may change (a
 * changed one is stored as stated). [refusal] is S-05a's own words (W-46, W-73 to W-75, W-84); the sheet stays open.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeepSheetContent(
    name: String, amount: String, onKeep: () -> Unit, onNotNow: () -> Unit,
    interval: RecurringInterval? = null, onInterval: (RecurringInterval) -> Unit = {}, refusal: String? = null, busy: Boolean = false,
) {
    val c = RiyoTheme.colors
    RiyoCard {
        Text(RecurringUiStrings.keepTitle(name), style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        Text(amount, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
        if (interval != null) {
            Text(RouteBWords.t("W-71", "often"), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            IntervalChoices(interval, onInterval)
        }
        Text(RecurringStrings.PRIVACY_RECORDS, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Text(RecurringStrings.PRIVACY_PAYMENTS_KEPT, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Text(RecurringStrings.LINKAGE_TOTALS_SHORT, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Text(RecurringStrings.CANNOT_ACT, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Text(RecurringStrings.DELETE_HISTORY_KEEPS_RECORDS, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        refusal?.let { StatusLine(it) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
            TextButton(onClick = onKeep, enabled = !busy) { Text(RecurringUiStrings.KEEP_THIS) }
            TextButton(onClick = onNotNow) { Text(RecurringUiStrings.NOT_NOW) }
        }
    }
}

/** The five interval words (W-53) as choices; "Not sure" (W-19) only where [allowUnknown] (an AutoPay-only record). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IntervalChoices(selected: RecurringInterval?, onPick: (RecurringInterval) -> Unit, allowUnknown: Boolean = false) {
    val choices = listOf(RecurringInterval.WEEKLY, RecurringInterval.FORTNIGHTLY, RecurringInterval.MONTHLY, RecurringInterval.QUARTERLY, RecurringInterval.ANNUAL) +
        if (allowUnknown) listOf(RecurringInterval.UNKNOWN) else emptyList()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
        choices.forEach { i ->
            FilterChip(selected = selected == i, onClick = { onPick(i) },
                label = { Text(if (i == RecurringInterval.UNKNOWN) RecurringStrings.ANSWER_NOT_SURE else intervalWord(i)) })
        }
    }
}

/** S-12: before removing everything. Title W-47, the K-4 note W-91, "Remove all" / "Cancel" with no count; [failure] is W-94. */
@Composable
fun RemoveAllSheetContent(onRemove: () -> Unit, onCancel: () -> Unit, failure: String? = null, busy: Boolean = false) {
    val c = RiyoTheme.colors
    RiyoCard {
        Text(RecurringUiStrings.REMOVE_ALL_TITLE, style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        Text(RecurringStrings.REMOVE_ALL_NOTE, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        failure?.let { StatusLine(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
            TextButton(onClick = onCancel) { Text(RecurringUiStrings.CANCEL) }
            TextButton(onClick = onRemove, enabled = !busy) { Text(RecurringUiStrings.REMOVE_ALL_BUTTON) }
        }
    }
}

/** S-11: the one question after "Yes, I cancelled it", asked once, with the name's hidden form while hidden. Unreachable on Route B. */
@Composable
fun RemoveNowSheetContent(text: String, onRemove: () -> Unit, onKeepAsCancelled: () -> Unit, failure: String? = null) {
    val c = RiyoTheme.colors
    RiyoCard {
        Text(text, style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        Text(RecurringStrings.PRIVACY_ONE_WAY_CODE, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        failure?.let { StatusLine(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
            TextButton(onClick = onRemove) { Text(RecurringStrings.REMOVE) }
            TextButton(onClick = onKeepAsCancelled) { Text(RecurringStrings.KEEP_AS_CANCELLED) }
        }
    }
}
