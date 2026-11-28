package com.riyo.app.ui.mio.recurring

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDecoration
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
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIcon
import com.riyo.app.ui.screens.RiyoScaffold
import com.riyo.app.ui.theme.RiyoIconSize
import com.riyo.app.ui.theme.RiyoOpacity
import com.riyo.app.ui.theme.RiyoRadius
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
 *
 * The layout follows drawings R3 as the fix-and-screens re-check (RECHECK_MB2_129_FIX_AND_SCREENS_2026-11-28.md, sha256 4b016a1e...)
 * compares them, where the approved specification R3 does not say otherwise (Master's choice, CHOICE_LOG, 29 Nov): no write control
 * and no notes while the kept part loads (M-2), no empty "Possible ..." heading (M-3), a "can't match" record also among the kept
 * rows (M-4), the cap line as the section opens (M-5), the drawn suggestion card (M-6), the Detail's lines card (M-7) and action
 * column (M-8), a titleless Not found (M-10), "Usual amount" on the Keep sheet (M-12), refusals as a tinted line with an icon (M-13),
 * a failed "Not a ..." on its own card (M-15), and the drawn buttons, sheets, chevron, history card and loading dots (M-17).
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
    val SAVE_FAILED get() = RouteBWords.t("W-84")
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

/** A polite status line (W-67): announced once, never by colour alone. */
@Composable
internal fun StatusLine(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = RiyoTheme.colors.textSecondary, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

/**
 * A refusal or a write failure (W-46 refused, W-73 to W-76, W-84, W-94, BD-01): the drawn tinted line with an alert icon (V-36), in the
 * error container colours, announced as an alert. The words say what happened; the colour and the icon only repeat it.
 */
@Composable
internal fun ErrorLine(text: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(RiyoRadius.small)).background(cs.errorContainer)
            .padding(horizontal = RiyoSpacing.s, vertical = RiyoSpacing.xs).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Assertive },
        horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs), verticalAlignment = Alignment.Top,
    ) {
        RiyoIcon(RiyoGlyphs.Important, RiyoTheme.colors.error, size = RiyoIconSize.inline)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = cs.onErrorContainer)
    }
}

/**
 * A refused text field (the 09d1018b re-check's N-2): the error colour on its border and label, as drawn (.field.bad), without
 * Material's isError, which would give the field the library's own spoken error "Invalid input", a word in neither the table nor
 * the batch. The field's spoken error is the refusal's own words instead ([refusedAs]).
 */
@Composable
internal fun refusedFieldColors(refused: Boolean): TextFieldColors {
    val e = RiyoTheme.colors.error
    return if (refused) OutlinedTextFieldDefaults.colors(focusedBorderColor = e, unfocusedBorderColor = e, focusedLabelColor = e, unfocusedLabelColor = e)
    else OutlinedTextFieldDefaults.colors()
}

/** The refused field's spoken error: the refusal's own words (W-73 to W-76, BD-01), never "Invalid input" (N-2). */
internal fun Modifier.refusedAs(words: String?): Modifier = if (words == null) this else semantics { error(words) }

/** The cap line (W-46) and the read fault (W-65): the drawn info line with an info icon (.capline, .fault), announced politely. */
@Composable
internal fun InfoLine(text: String, warning: Boolean) {
    val c = RiyoTheme.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(RiyoRadius.medium)).background(c.surfaceMuted)
            .padding(horizontal = RiyoSpacing.s, vertical = RiyoSpacing.s).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs), verticalAlignment = Alignment.Top,
    ) {
        RiyoIcon(RiyoGlyphs.About, c.warning, size = RiyoIconSize.inline)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = if (warning) c.warning else c.textPrimary)
    }
}

/** W-64 with the drawn loading dots (decorative, not read out), announced politely. */
@Composable
internal fun LoadingLine(text: String) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = RiyoSpacing.xs).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.s), verticalAlignment = Alignment.CenterVertically) {
        Row(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xxs)) {
            listOf(RiyoOpacity.subtle, RiyoOpacity.disabled, RiyoOpacity.tint).forEach { a ->
                Box(Modifier.size(RiyoSpacing.xs).clip(CircleShape).background(c.teal.copy(alpha = a)))
            }
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
    }
}

/** The drawn filled button (.fbtn): "Keep this" and "Save" (V-35). */
@Composable
internal fun FilledAction(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text(text) }
}

/** A danger action (Remove, Remove all) in the error colour, which dims with the other buttons when it is disabled (V-35, A-6). */
@Composable
internal fun DangerAction(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    TextButton(onClick = onClick, enabled = enabled, colors = ButtonDefaults.textButtonColors(contentColor = RiyoTheme.colors.error)) { Text(text) }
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
internal fun Row2(left: String, right: String) {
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

/**
 * A suggestion, as drawn (sugg_card, ap_sugg; V-22, V-23): W-58 first while hidden, then the "Riyo's suggestion" marker as a chip,
 * the sentence, the days and the last amount on one line, [failure] (W-84 after a failed "Not a ...", on this card, M-15), the
 * buttons in a row, and "Why am I seeing this?" as a link on its own line. Never drawn like a kept row.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuggestionCard(s: SuggestionRow, buttons: List<Pair<String, () -> Unit>>, onWhy: () -> Unit, enabled: Boolean, failure: String? = null) {
    val c = RiyoTheme.colors
    RiyoCard {
        s.label?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textMuted) }
        Text(RecurringUiStrings.SUGGESTION_MARKER, style = MaterialTheme.typography.labelMedium, color = c.deepTeal,
            modifier = Modifier.clip(RoundedCornerShape(RiyoRadius.small)).background(c.aquaContainer).padding(horizontal = RiyoSpacing.xs, vertical = RiyoSpacing.xxs))
        Text(s.line, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
        Row(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.s)) {
            Text(s.evidence, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            if (s.amount.isNotEmpty()) Text(s.amount, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.hiddenAs(s.amount))
        }
        failure?.let { ErrorLine(it) }
        // Three or four buttons wrap at the largest font size, never clipped (A-5).
        FlowRow(horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
            buttons.forEach { (label, act) -> TextButton(onClick = act, enabled = enabled) { Text(label) } }
        }
        Text(RecurringStrings.WHY_TITLE, style = MaterialTheme.typography.bodyMedium.copy(textDecoration = TextDecoration.Underline), color = c.teal,
            modifier = Modifier.heightIn(min = RiyoSpacing.huge).clickable(role = Role.Button, onClick = onWhy).padding(vertical = RiyoSpacing.s))
    }
}

/** The collapsible Cancelled header, with its chevron (M-17) and its spoken state (SL-09). */
@Composable
private fun CancelledHeader(open: Boolean, onToggle: () -> Unit) {
    val c = RiyoTheme.colors
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(color = c.divider)
        Row(Modifier.fillMaxWidth().heightIn(min = RiyoSpacing.huge).clickable(role = Role.Button, onClick = onToggle)
            .semantics(mergeDescendants = true) { stateDescription = if (open) RecurringUiStrings.EXPANDED else RecurringUiStrings.COLLAPSED },
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(RecurringStrings.SECTION_CANCELLED, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
            RiyoIcon(if (open) RiyoGlyphs.ChevronUp else RiyoGlyphs.ChevronDown, c.textSecondary, size = RiyoIconSize.inline)
        }
    }
}

/**
 * The Subscriptions section: the Register (S-02 and its states S-02a to S-02i). [recordsLoading] shows W-64 in the kept part, with no
 * Add by hand and no notes (S-02a, M-2); [suggestionsLoading] W-64 under "Possible subscriptions"; [suggestionsFault] W-65 there
 * (S-02e: no suggestion from a partial read, no two-payment line, and no W-45). The "Possible subscriptions" heading shows only with
 * something under it (M-3). W-45 shows only after both reads ended with nothing. The cap line is the state's own (S-02c, M-5) or
 * [capLine], the write's own W-46. [suggestionFailure] is W-84 on the suggestion whose "Not a subscription" failed (M-15).
 */
@Composable
fun SubscriptionsContent(
    state: RegisterState, suggestions: List<SuggestionRow>, show: ShowAmounts,
    onToggleShow: () -> Unit, onOpen: (String) -> Unit, onAddByHand: () -> Unit,
    onKeep: (Int) -> Unit, onNotSubscription: (Int) -> Unit, onNotNow: (Int) -> Unit, onRemoveAll: () -> Unit,
    onBack: (() -> Unit)? = null,
    recordsLoading: Boolean = false, suggestionsLoading: Boolean = false, suggestionsFault: Boolean = false,
    twoPayments: List<String> = emptyList(), onWhy: (Int) -> Unit = {}, capLine: String? = null, answeredNote: Boolean = false,
    suggestionFailure: Pair<Int, String>? = null,
) {
    val c = RiyoTheme.colors
    var cancelledOpen by remember { mutableStateOf(false) }
    val writesEnabled = !recordsLoading
    RiyoScaffold(title = RecurringStrings.SECTION_SUBSCRIPTIONS, onBack = onBack, subtitle = MioNames.WORKSPACE) {
        item(key = "show") { ShowAmountsBar(show, onToggleShow) }
        item(key = "kept") {
            Heading(RecurringUiStrings.KEPT_HEADING)
            if (recordsLoading) LoadingLine(RecurringUiStrings.LOADING)
            else {
                if (state.addByHand) TextButton(onClick = onAddByHand) { Text(RecurringUiStrings.ADD_BY_HAND) }
                (state.capLine ?: capLine)?.let { InfoLine(it, warning = true) }
            }
        }
        val nothing = !recordsLoading && state.rows.isEmpty() && !suggestionsLoading && !suggestionsFault && suggestions.isEmpty()
        if (nothing) item(key = "empty") { Text(RecurringUiStrings.EMPTY, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary) }
        // The kept rows in the one ordering; a "can't match" record is among them and also under W-36 (V-10).
        state.rows.filter { it.group != 2 }.forEach { r -> item(key = "r-${r.recordId}") { RecordRow(r, onOpen) } }
        val shown = !suggestionsLoading && !suggestionsFault
        if (suggestionsLoading || suggestionsFault || suggestions.isNotEmpty() || answeredNote) item(key = "possible") {
            SectionLabel(RecurringUiStrings.POSSIBLE_SUBSCRIPTIONS, Modifier.semantics { heading() })
            when {
                suggestionsLoading -> LoadingLine(RecurringUiStrings.LOADING)
                suggestionsFault -> InfoLine(RecurringUiStrings.READ_FAULT, warning = false)
            }
            if (answeredNote) Note(RecurringStrings.NOT_A_SUBSCRIPTION_NOTE)
        }
        if (shown) {
            suggestions.forEach { s ->
                item(key = "s-${s.ref}") {
                    SuggestionCard(s, listOf(RecurringUiStrings.KEEP_THIS to { onKeep(s.ref) }, RecurringUiStrings.NOT_A_SUBSCRIPTION to { onNotSubscription(s.ref) },
                        RecurringUiStrings.NOT_NOW to { onNotNow(s.ref) }), { onWhy(s.ref) }, writesEnabled, suggestionFailure?.takeIf { it.first == s.ref }?.second)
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
                CancelledHeader(cancelledOpen) { cancelledOpen = !cancelledOpen }
                Note(RecurringStrings.CANCELLED_KEPT)
            }
            if (cancelledOpen) cancelled.forEach { r -> item(key = "c-${r.recordId}") { RecordRow(r, onOpen) } }
        }
        if (!recordsLoading) item(key = "notes") {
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

/** S-03a: the record is no longer there (removed elsewhere, by Remove all, or a write said NotFound). Never a blank page; no title (V-11). */
@Composable
fun RecordGoneContent(onBack: (() -> Unit)?) {
    RiyoScaffold(title = "", onBack = onBack, titleShown = false) {
        item(key = "gone") { StatusLine(RecurringUiStrings.GONE) }
    }
}

/**
 * The record Detail (S-03, S-03b, S-03c). [subtitle] is the section it came from (W-04). As drawn: the facts card (the status word
 * with W-23 "You added this" for a record the owner made, V-25), the lines W-12, W-13, W-60 and W-88 in their own card (V-28), the
 * history in a card, and the actions in a column under a divider, Remove last in the error colour (V-34, A-6).
 */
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
            RiyoCard(modifier = Modifier.testTag("detail-facts")) {
                Text(d.statusWord + if (d.youAddedThis) " · ${RecurringStrings.YOU_ADDED_THIS}" else "", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                Text(d.autopayLine, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                Row2(RecurringUiStrings.USUAL_AMOUNT, d.amount)
                Fact(d.intervalLine)
                d.lastPaymentLine?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary) }
                d.expectedLine?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary) }
                d.cycleLine?.let { Fact(it) }
                d.noticeLine?.let { Fact(it) }
            }
        }
        val lines = listOfNotNull(d.amountChangeLine, d.afterCancelledLine, d.cancelledAutopayLine) + d.fitsMoreThanOne
        if (lines.isNotEmpty()) item(key = "lines") { RiyoCard(modifier = Modifier.testTag("detail-lines")) { lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary) } } }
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
            item(key = "history") {
                RiyoCard(modifier = Modifier.testTag("detail-history")) {
                    d.history.forEachIndexed { i, h ->
                        if (i > 0) HorizontalDivider(color = c.divider)
                        Column(Modifier.fillMaxWidth().padding(vertical = RiyoSpacing.xs)) {
                            Row2(h.day, h.amount)
                            val tags = listOfNotNull(
                                RecurringStrings.MAY_INCLUDE_DUPLICATE.takeIf { h.mayIncludeDuplicate }, RecurringUiStrings.EXTRA_PAYMENT.takeIf { h.extra },
                                RecurringStrings.YOU_ADDED_THIS.takeIf { h.youAddedThis }, RecurringStrings.SEEN_IN_AN_ALERT.takeIf { h.seenInAlert },
                            )
                            if (tags.isNotEmpty()) Note(tags.joinToString(" · "))
                        }
                    }
                }
            }
            item(key = "kept") { Note(d.keptBecause) }
        }
        d.disclosures.forEachIndexed { i, t -> item(key = "d-$i") { Note(t) } }
        item(key = "actions") {
            failure?.let { ErrorLine(it) }
            Column(Modifier.fillMaxWidth().testTag("detail-actions")) {
                HorizontalDivider(color = c.divider)
                TextButton(onClick = onAddPayment) { Text(RecurringUiStrings.ADD_PAYMENT) }
                TextButton(onClick = onEdit) { Text(RecurringUiStrings.EDIT) }
                TextButton(onClick = onChangeAutopay) { Text(RecurringUiStrings.CHANGE_AUTOPAY) }
                DangerAction(RecurringStrings.REMOVE, onRemove)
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
    suggestionFailure: Pair<Int, String>? = null,
) {
    val c = RiyoTheme.colors
    val writesEnabled = !recordsLoading
    RiyoScaffold(title = RecurringStrings.SECTION_AUTOPAY, onBack = onBack, subtitle = MioNames.WORKSPACE) {
        item(key = "show") { ShowAmountsBar(show, onToggleShow) }
        item(key = "kept") {
            Heading(RecurringUiStrings.AUTOPAYS_HEADING)
            if (recordsLoading) LoadingLine(RecurringUiStrings.LOADING)
            else {
                TextButton(onClick = onAddByHand) { Text(RecurringUiStrings.ADD_BY_HAND) }
                (state.capLine ?: capLine)?.let { InfoLine(it, warning = true) }
            }
        }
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
        if (suggestionsLoading || suggestionsFault || suggestions.isNotEmpty() || answeredNote) item(key = "possible") {
            SectionLabel(RecurringUiStrings.POSSIBLE_AUTOPAYS, Modifier.semantics { heading() })
            when {
                suggestionsLoading -> LoadingLine(RecurringUiStrings.LOADING)
                suggestionsFault -> InfoLine(RecurringUiStrings.READ_FAULT, warning = false)
            }
            if (answeredNote) Note(RecurringStrings.NOT_A_SUBSCRIPTION_NOTE)
        }
        if (!suggestionsLoading && !suggestionsFault) suggestions.forEach { s ->
            item(key = "s-${s.ref}") {
                SuggestionCard(s, listOf(RecurringUiStrings.YES_KEEP_IT to { onYesKeep(s.ref) }, RecurringUiStrings.ITS_TURNED_OFF to { onTurnedOff(s.ref) },
                    RecurringUiStrings.NOT_AN_AUTOPAY to { onNotAnAutopay(s.ref) }, RecurringUiStrings.NOT_NOW to { onNotNow(s.ref) }), { onWhy(s.ref) }, writesEnabled,
                    suggestionFailure?.takeIf { it.first == s.ref }?.second)
            }
        }
        if (!recordsLoading) item(key = "notes") {
            Note(state.cannotActLine)
            Note(RecurringStrings.PRIVACY_RECORDS)
            if (state.removeAllVisible) OutlinedButton(onClick = onRemoveAll, enabled = writesEnabled, modifier = Modifier.fillMaxWidth()) { Text(RecurringUiStrings.REMOVE_ALL) }
        }
    }
}

/**
 * S-05: the sheet that asks before anything is kept. It names what is being kept (the one place a name and amount are shown without
 * the global switch, A22-25) and does not change Show amounts. As drawn: the title, "Usual amount" with the amount (M-12), How
 * often with Riyo's inferred [interval] (a changed one is stored as stated), [refusal] right after the choices (S-05a's own words,
 * W-46, W-73 to W-75, W-84; the sheet stays open), the five notes, then "Keep this" filled and "Not now".
 */
@Composable
fun KeepSheetContent(
    name: String, amount: String, onKeep: () -> Unit, onNotNow: () -> Unit,
    interval: RecurringInterval? = null, onInterval: (RecurringInterval) -> Unit = {}, refusal: String? = null, busy: Boolean = false,
) {
    val c = RiyoTheme.colors
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
        SheetTitle(RecurringUiStrings.keepTitle(name))
        Row2(RecurringUiStrings.USUAL_AMOUNT, amount)
        if (interval != null) {
            Text(RouteBWords.t("W-71", "often"), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            IntervalChoices(interval, onInterval)
        }
        refusal?.let { ErrorLine(it) }
        Text(RecurringStrings.PRIVACY_RECORDS, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Text(RecurringStrings.PRIVACY_PAYMENTS_KEPT, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Text(RecurringStrings.LINKAGE_TOTALS_SHORT, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Text(RecurringStrings.CANNOT_ACT, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Text(RecurringStrings.DELETE_HISTORY_KEEPS_RECORDS, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        FilledAction(RecurringUiStrings.KEEP_THIS, onKeep, enabled = !busy)
        TextButton(onClick = onNotNow, modifier = Modifier.fillMaxWidth()) { Text(RecurringUiStrings.NOT_NOW) }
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

/**
 * S-12: before removing everything. Title W-47, the K-4 note W-91, then, as drawn, "Remove all" in the error colour first and
 * "Cancel" under it, neither filled, with no count; [failure] is W-94.
 */
@Composable
fun RemoveAllSheetContent(onRemove: () -> Unit, onCancel: () -> Unit, failure: String? = null, busy: Boolean = false) {
    val c = RiyoTheme.colors
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
        SheetTitle(RecurringUiStrings.REMOVE_ALL_TITLE)
        Text(RecurringStrings.REMOVE_ALL_NOTE, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        failure?.let { ErrorLine(it) }
        Column(Modifier.fillMaxWidth()) {
            DangerAction(RecurringUiStrings.REMOVE_ALL_BUTTON, onRemove, enabled = !busy)
            TextButton(onClick = onCancel) { Text(RecurringUiStrings.CANCEL) }
        }
    }
}

/** S-11: the one question after "Yes, I cancelled it", asked once, with the name's hidden form while hidden. Unreachable on Route B. */
@Composable
fun RemoveNowSheetContent(text: String, onRemove: () -> Unit, onKeepAsCancelled: () -> Unit, failure: String? = null) {
    val c = RiyoTheme.colors
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
        SheetTitle(text)
        Text(RecurringStrings.PRIVACY_ONE_WAY_CODE, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        failure?.let { ErrorLine(it) }
        Column(Modifier.fillMaxWidth()) {
            DangerAction(RecurringStrings.REMOVE, onRemove)
            TextButton(onClick = onKeepAsCancelled) { Text(RecurringStrings.KEEP_AS_CANCELLED) }
        }
    }
}
