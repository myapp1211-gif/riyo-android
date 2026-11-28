package com.riyo.app.ui.mio.recurring

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.riyo.app.domain.mio.MioNames
import com.riyo.app.domain.mio.ShowAmounts
import com.riyo.app.domain.mio.recurring.AutopayStatus
import com.riyo.app.domain.mio.recurring.RecurringInterval
import com.riyo.app.domain.mio.recurring.RecurringStrings
import com.riyo.app.domain.mio.recurring.RouteBWords
import com.riyo.app.domain.mio.recurring.SuggestionRow
import com.riyo.app.ui.Look1Graph
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.Routes
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIcon
import com.riyo.app.ui.screens.RiyoGlyphButton
import com.riyo.app.ui.screens.RiyoScaffold
import com.riyo.app.ui.theme.RiyoIconSize
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme
import java.time.LocalDate

/*
 * MB-2 Route B (spec S-01, S-01a, S-01c and S-19): MIO Home, the landing of the Mio tab in its A22-only form, and the route-level
 * composables that wire the view model to the stateless screens. MIO Home shows the title W-06 with the Riyo glyph button, which
 * opens the Riyo Centre as on every other tab (V-04; re-check H-1), Show amounts, two tiles (Subscriptions, AutoPay) side by side
 * with their icons and no count, amount, badge or dot (re-check M-1), and the day's-question slot, which on Route B always says W-81
 * (no coverage source exists, Q6-1). Opening MIO Home reads NO Dio row and writes nothing (DM-4 (a)); it never surfaces a question.
 * Not shown: Spending, Received, Life Lenses, an insight card, a bell, an index, the "RIYO" wordmark or "MIO (Money)".
 */

/** S-01 / S-01a / S-01c. [slotLoading]: the kept records have not emitted yet (the re-key try counts as loading): W-64, never W-81. */
@Composable
fun MioHomeContent(show: ShowAmounts, onToggleShow: () -> Unit, slotLoading: Boolean, onSubscriptions: () -> Unit, onAutopay: () -> Unit, onCentre: () -> Unit = {}) {
    RiyoScaffold(title = MioNames.HOME, onBack = null, actions = { RiyoGlyphButton(false, onCentre) }) {
        item(key = "show") { ShowAmountsBar(show, onToggleShow) }
        item(key = "tiles") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.s)) {
                Tile(RecurringStrings.SECTION_SUBSCRIPTIONS, RiyoGlyphs.Calendar, onSubscriptions, Modifier.weight(1f))
                Tile(RecurringStrings.SECTION_AUTOPAY, RiyoGlyphs.Undo, onAutopay, Modifier.weight(1f))
            }
        }
        item(key = "slot") {
            // One labelled group with no visible label (V-07); it holds no shop name or amount.
            RiyoCard(modifier = Modifier.semantics(mergeDescendants = true) {}) {
                if (slotLoading) LoadingLine(RecurringUiStrings.LOADING) else Fact(RecurringStrings.SLOT_INERT)
            }
        }
    }
}

/** A tile, as drawn: its icon above its word, centred; announced as a button with its own name (the icon is not read out). */
@Composable
private fun Tile(label: String, glyph: RiyoGlyph, onClick: () -> Unit, modifier: Modifier) {
    val c = RiyoTheme.colors
    RiyoCard(modifier = modifier.clickable(role = Role.Button, onClick = onClick)) {
        Column(Modifier.fillMaxWidth().heightIn(min = RiyoSpacing.huge + RiyoSpacing.xxxl),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(RiyoSpacing.s, Alignment.CenterVertically)) {
            RiyoIcon(glyph, c.textPrimary, size = RiyoIconSize.space)
            Text(label, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
        }
    }
}

/** MIO Home on the tab (S-19). It reads the kept records only (for the slot's loading state), never a Dio row. */
@Composable
fun MioHomeRoute(onSubscriptions: () -> Unit, onAutopay: () -> Unit, vm: RecurringViewModel = viewModel(factory = RiyoViewModels.Factory), onCentre: () -> Unit = {}) {
    val records by vm.records.collectAsStateWithLifecycle()
    val show by vm.show.collectAsStateWithLifecycle()
    MioHomeContent(show, vm::toggleShow, slotLoading = records == null, onSubscriptions, onAutopay, onCentre)
}

@Composable
private fun LoadingPage(title: String, onBack: () -> Unit) {
    RiyoScaffold(title = title, onBack = onBack) { item(key = "loading") { LoadingLine(RecurringUiStrings.LOADING) } }
}

/**
 * The 09d1018b re-check's N-1: a failed "Not a ..." (W-84) is remembered by the suggestion's in-memory shop key (never shown), not
 * by its place in the list, which is renumbered after every Not now, Keep or answer. It is said on that suggestion's card only, on no
 * card that moves into its place, and not at all once that suggestion has left the list.
 */
internal fun failureOn(rows: List<SuggestionRow>, failed: Pair<String, String>?): Pair<Int, String>? =
    failed?.let { (key, words) -> rows.firstOrNull { it.merchantKey == key }?.let { it.ref to words } }

/** What the open sheet on a section is. */
private sealed interface SectionSheet {
    data class Keep(val ref: Int) : SectionSheet
    data class Why(val ref: Int) : SectionSheet
    data object RemoveAll : SectionSheet
}

/** S-02 with its sheets (S-05, S-12, S-13 in place, S-14). Opening it is the DM-4 (a) read moment. */
@Composable
fun SubscriptionsRoute(onBack: () -> Unit, onOpen: (String) -> Unit, onAddByHand: () -> Unit, vm: RecurringViewModel = viewModel(factory = RiyoViewModels.Factory)) {
    LaunchedEffect(Unit) { vm.refresh() }
    val records by vm.records.collectAsStateWithLifecycle()
    val read by vm.suggestions.collectAsStateWithLifecycle()
    val show by vm.show.collectAsStateWithLifecycle()
    val notNow by vm.notNow.collectAsStateWithLifecycle()
    val answered by vm.answered.collectAsStateWithLifecycle()
    var sheet by remember { mutableStateOf<SectionSheet?>(null) }
    var chosen by remember { mutableStateOf<RecurringInterval?>(null) }
    var refusal by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var capLine by remember { mutableStateOf<String?>(null) }
    var notThisFailed by remember { mutableStateOf<Pair<String, String>?>(null) }
    val out = notNow + answered
    val rows = vm.suggestionRows(read, out, show)
    LaunchedEffect(rows.map { it.merchantKey }) { if (notThisFailed?.let { f -> rows.none { it.merchantKey == f.first } } == true) notThisFailed = null }
    SubscriptionsContent(
        vm.register(records.orEmpty(), read, show), rows, show, vm::toggleShow, onOpen, onAddByHand,
        onKeep = { ref -> sheet = SectionSheet.Keep(ref); chosen = vm.inferredInterval(ref); refusal = null },
        onNotSubscription = { ref -> rows.getOrNull(ref)?.let { row -> vm.notThis(row) { o -> notThisFailed = (o as? WriteOutcome.Failed)?.let { row.merchantKey to it.words } } } },
        onNotNow = { ref -> rows.getOrNull(ref)?.let(vm::putAside) },
        onRemoveAll = { sheet = SectionSheet.RemoveAll; refusal = null },
        onBack = onBack, recordsLoading = records == null, suggestionsLoading = read is SuggestionRead.Loading, suggestionsFault = read is SuggestionRead.Fault,
        twoPayments = vm.twoPaymentLines(read, out, show), onWhy = { sheet = SectionSheet.Why(it) }, capLine = capLine, answeredNote = answered.isNotEmpty(),
        suggestionFailure = failureOn(rows, notThisFailed),
    )
    when (val s = sheet) {
        is SectionSheet.Keep -> {
            val consent = vm.consentText(s.ref, autopay = false)
            if (consent == null) { sheet = null }
            else RouteBSheet(onDismiss = { sheet = null }) {
                KeepSheetContent(consent.first, consent.second, onKeep = {
                    busy = true
                    vm.keep(s.ref, chosen) { o ->
                        busy = false
                        when (o) {
                            WriteOutcome.Done, WriteOutcome.Gone -> { sheet = null; capLine = null }
                            is WriteOutcome.Refused -> { refusal = o.words; if (o.cap) capLine = o.words }
                            is WriteOutcome.Failed -> { refusal = o.words }
                        }
                    }
                }, onNotNow = { sheet = null }, interval = chosen, onInterval = { chosen = it }, refusal = refusal, busy = busy)
            }
        }
        is SectionSheet.Why -> rows.getOrNull(s.ref)?.let { row -> RouteBSheet(onDismiss = { sheet = null }) { WhySheetContent(row) } } ?: run { sheet = null }
        SectionSheet.RemoveAll -> RouteBSheet(onDismiss = { sheet = null }) {
            RemoveAllSheetContent(onRemove = {
                busy = true
                vm.removeAll { o -> busy = false; if (o is WriteOutcome.Failed) { refusal = o.words } else { sheet = null } }
            }, onCancel = { sheet = null }, failure = refusal, busy = busy)
        }
        null -> Unit
    }
}

/** S-04 with its sheets (S-06, S-12, S-13 in place, S-14). "It's turned off" stores nothing (Q6-2). */
@Composable
fun AutopayRoute(onBack: () -> Unit, onOpen: (String) -> Unit, onAddByHand: () -> Unit, vm: RecurringViewModel = viewModel(factory = RiyoViewModels.Factory)) {
    LaunchedEffect(Unit) { vm.refresh() }
    val records by vm.records.collectAsStateWithLifecycle()
    val read by vm.suggestions.collectAsStateWithLifecycle()
    val show by vm.show.collectAsStateWithLifecycle()
    val notNow by vm.notNow.collectAsStateWithLifecycle()
    val answered by vm.answered.collectAsStateWithLifecycle()
    var sheet by remember { mutableStateOf<SectionSheet?>(null) }
    var amountText by remember { mutableStateOf("") }
    var refusal by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var capLine by remember { mutableStateOf<String?>(null) }
    var notThisFailed by remember { mutableStateOf<Pair<String, String>?>(null) }
    val out = notNow + answered
    val rows = vm.autopayRows(read, out, show)
    LaunchedEffect(rows.map { it.merchantKey }) { if (notThisFailed?.let { f -> rows.none { it.merchantKey == f.first } } == true) notThisFailed = null }
    AutopayContent(
        vm.autopay(records.orEmpty(), read, show), rows, show, vm::toggleShow, onOpen, onAddByHand,
        onYesKeep = { ref -> sheet = SectionSheet.Keep(ref); amountText = ""; refusal = null },
        onTurnedOff = { ref -> rows.getOrNull(ref)?.let(vm::putAside) },
        onNotAnAutopay = { ref -> rows.getOrNull(ref)?.let { row -> vm.notThis(row) { o -> notThisFailed = (o as? WriteOutcome.Failed)?.let { row.merchantKey to it.words } } } },
        onNotNow = { ref -> rows.getOrNull(ref)?.let(vm::putAside) },
        onBack = onBack, recordsLoading = records == null, suggestionsLoading = read is SuggestionRead.Loading, suggestionsFault = read is SuggestionRead.Fault,
        onWhy = { sheet = SectionSheet.Why(it) }, onRemoveAll = { sheet = SectionSheet.RemoveAll; refusal = null }, capLine = capLine, answeredNote = answered.isNotEmpty(),
        suggestionFailure = failureOn(rows, notThisFailed),
    )
    when (val s = sheet) {
        is SectionSheet.Keep -> {
            val consent = vm.consentText(s.ref, autopay = true)
            if (consent == null) { sheet = null }
            else RouteBSheet(onDismiss = { sheet = null }) {
                AutopayConsentSheetContent(consent.first, amountText, { amountText = it }, onKeep = {
                    busy = true
                    vm.keepAutopay(s.ref, typedPaise(amountText)) { o ->
                        busy = false
                        when (o) {
                            WriteOutcome.Done, WriteOutcome.Gone -> { sheet = null; capLine = null }
                            is WriteOutcome.Refused -> { refusal = o.words; if (o.cap) capLine = o.words }
                            is WriteOutcome.Failed -> { refusal = o.words }
                        }
                    }
                }, onNotNow = { sheet = null }, refusal = refusal, busy = busy)
            }
        }
        is SectionSheet.Why -> rows.getOrNull(s.ref)?.let { row -> RouteBSheet(onDismiss = { sheet = null }) { WhySheetContent(row) } } ?: run { sheet = null }
        SectionSheet.RemoveAll -> RouteBSheet(onDismiss = { sheet = null }) {
            RemoveAllSheetContent(onRemove = {
                busy = true
                vm.removeAll { o -> busy = false; if (o is WriteOutcome.Failed) { refusal = o.words } else { sheet = null } }
            }, onCancel = { sheet = null }, failure = refusal, busy = busy)
        }
        null -> Unit
    }
}

/** S-03 with S-03a, S-10 and the Change AutoPay status sheet. It reads no Dio row: its alert facts are the visit's last read. */
@Composable
fun RecordRoute(
    id: String, fromAutopay: Boolean, onBack: () -> Unit, onAddPayment: () -> Unit, onEdit: () -> Unit,
    vm: RecurringViewModel = viewModel(factory = RiyoViewModels.Factory),
) {
    val records by vm.records.collectAsStateWithLifecycle()
    val read by vm.suggestions.collectAsStateWithLifecycle()
    val show by vm.show.collectAsStateWithLifecycle()
    var removing by remember { mutableStateOf(false) }
    var statusSheet by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val section = if (fromAutopay) RecurringStrings.SECTION_AUTOPAY else RecurringStrings.SECTION_SUBSCRIPTIONS
    val list = records ?: return LoadingPage(section, onBack)
    val r = list.firstOrNull { it.id == id } ?: return RecordGoneContent(onBack)
    val d = vm.detail(r, list, fromAutopay, read, show)
    SubscriptionDetailContent(
        d, show, vm::toggleShow,
        onCancelled = { vm.answer(r.id, com.riyo.app.domain.mio.recurring.OwnerAnswer.CANCELLED) {} },
        onStillSubscribed = { vm.answer(r.id, com.riyo.app.domain.mio.recurring.OwnerAnswer.STILL_SUBSCRIBED) {} },
        onNotSure = { vm.answer(r.id, com.riyo.app.domain.mio.recurring.OwnerAnswer.NOT_SURE) {} },
        onAddPayment = onAddPayment, onEdit = onEdit, onRemove = { removing = true; failure = null },
        onBack = onBack, subtitle = section, onChangeAutopay = { statusSheet = true; failure = null }, failure = failure.takeIf { !removing && !statusSheet },
    )
    if (removing) RouteBSheet(onDismiss = { removing = false }) {
        RemoveRecordSheetContent(d.name, onRemove = {
            busy = true
            vm.remove(r.id) { o -> busy = false; if (o is WriteOutcome.Failed) { failure = o.words } else { removing = false; onBack() } }
        }, onCancel = { removing = false }, failure = failure, busy = busy)
    }
    if (statusSheet) RouteBSheet(onDismiss = { statusSheet = false }) {
        AutopayStatusSheetContent(r.inSubscriptions, onPick = { status ->
            vm.setAutopay(r.id, status) { o -> if (o == WriteOutcome.Done) { statusSheet = false } else { failure = (o as? WriteOutcome.Refused)?.words ?: (o as? WriteOutcome.Failed)?.words ?: RouteBWords.t("W-67") } }
        }, failure = failure, current = r.autopayStatus)
    }
}

/**
 * S-07: Add by hand, the subscription form ([autopay] false) or the AutoPay form. Before anything is written, a blank name and a
 * missing amount are each refused at their own field, both at once (W-74 and W-76; re-check M-14); the write's own refusals are
 * placed at their field too.
 */
@Composable
fun AddRoute(autopay: Boolean, onDone: () -> Unit, vm: RecurringViewModel = viewModel(factory = RiyoViewModels.Factory)) {
    var refusal by remember { mutableStateOf(FormRefusals()) }
    var busy by remember { mutableStateOf(false) }
    AddByHandForm(autopay, onSave = { name, amountText, interval, status ->
        val paise = typedPaise(amountText)
        val first = FormRefusals(name = RouteBWords.t("W-74").takeIf { name.isBlank() }, amount = RouteBWords.t("W-76").takeIf { paise == null })
        if (first.any) { refusal = first; return@AddByHandForm }
        busy = true
        vm.createByHand(name, paise, interval, inSubscriptions = !autopay, autopay = if (autopay) status else AutopayStatus.UNKNOWN) { o ->
            busy = false
            when (o) {
                WriteOutcome.Done, WriteOutcome.Gone -> { onDone() }
                is WriteOutcome.Refused -> { refusal = FormRefusals.of(o.words) }
                is WriteOutcome.Failed -> { refusal = FormRefusals.of(o.words) }
            }
        }
    }, onCancel = onDone, refusal = refusal, busy = busy)
}

/** S-08: Add a payment to a record. The typed Day is read here (H-3): an unreadable day or one after today is BD-01, at the Day. */
@Composable
fun AddPaymentRoute(id: String, onDone: () -> Unit, vm: RecurringViewModel = viewModel(factory = RiyoViewModels.Factory)) {
    val records by vm.records.collectAsStateWithLifecycle()
    var refusal by remember { mutableStateOf(FormRefusals()) }
    var busy by remember { mutableStateOf(false) }
    val list = records ?: return LoadingPage(RecurringUiStrings.ADD_PAYMENT, onDone)
    if (list.none { it.id == id }) return RecordGoneContent(onDone)
    val today = LocalDate.now()
    AddPaymentForm(today, onSave = { dayText, amountText ->
        val day = typedDay(dayText, LocalDate.now())
        val paise = typedPaise(amountText)
        val first = FormRefusals(day = RouteBWords.t("BD-01").takeIf { day == null }, amount = RouteBWords.t("W-76").takeIf { paise == null })
        if (first.any || day == null) { refusal = first; return@AddPaymentForm }
        busy = true
        vm.addPayment(id, day, paise) { o ->
            busy = false
            when (o) {
                WriteOutcome.Done -> { onDone() }
                WriteOutcome.Gone -> { refusal = FormRefusals(form = RouteBWords.t("W-67")) }
                is WriteOutcome.Refused -> { refusal = FormRefusals.of(o.words) }
                is WriteOutcome.Failed -> { refusal = FormRefusals.of(o.words) }
            }
        }
    }, onCancel = onDone, refusal = refusal, busy = busy)
}

/** S-09: Edit, masked while Show amounts is off (DR-01), How often still usable (Q-9 (a)). */
@Composable
fun EditRoute(id: String, fromAutopay: Boolean, onDone: () -> Unit, vm: RecurringViewModel = viewModel(factory = RiyoViewModels.Factory)) {
    val records by vm.records.collectAsStateWithLifecycle()
    val read by vm.suggestions.collectAsStateWithLifecycle()
    val show by vm.show.collectAsStateWithLifecycle()
    var refusal by remember { mutableStateOf(FormRefusals()) }
    var busy by remember { mutableStateOf(false) }
    val list = records ?: return LoadingPage(RecurringUiStrings.EDIT, onDone)
    val r = list.firstOrNull { it.id == id } ?: return RecordGoneContent(onDone)
    // The start values are read once, as the form opens: a form never fills with a stored value while Show amounts is off.
    val start = remember(id) { vm.editStart(r, show) }
    EditForm(start, hiddenName = vm.detail(r, list, fromAutopay, read, show).name, interval = r.interval, allowUnknown = !r.inSubscriptions,
        onSave = { name, amountText, interval ->
            val paise = amountText?.let(::typedPaise)
            if (amountText != null && paise == null) { refusal = FormRefusals(amount = RouteBWords.t("W-76")); return@EditForm }
            busy = true
            vm.edit(r, name, paise, interval) { o ->
                busy = false
                when (o) {
                    WriteOutcome.Done -> { onDone() }
                    WriteOutcome.Gone -> { refusal = FormRefusals(form = RouteBWords.t("W-67")) }
                    is WriteOutcome.Refused -> { refusal = FormRefusals.of(o.words) }
                    is WriteOutcome.Failed -> { refusal = FormRefusals.of(o.words) }
                }
            }
        }, onCancel = onDone, refusal = refusal, busy = busy)
}

/**
 * Mio MB-2 F-01 / N-01 (plan R5, R3 N-M4; Look 1 plan R3 section 2.1): MIO Home and Mio's six inner pages, registered on Look 1's
 * receiver. It is declared on [Look1Graph], not on NavGraphBuilder, so every composable(...) here can only resolve to Look1Graph's
 * own member, which records the route in Look1Registry and composes the page inside RiyoLookScope(LOOK1): Mio ships in the approved
 * Look 1 colours. It opens no nested navigation graph. It is called by its simple name inside riyoGraph's look1 { } run, in place of
 * that run's composable(Routes.MIO) line. It needs the Look 1 build (127) underneath; here it sits on circles (128).
 */
internal fun Look1Graph.mioGraph(nav: Nav) {
    composable(Routes.MIO) {
        MioHomeRoute(onSubscriptions = { nav.to(Routes.MIO_SUBSCRIPTIONS) }, onAutopay = { nav.to(Routes.MIO_AUTOPAY) }, onCentre = { nav.to(Routes.CENTRE) })
    }
    composable(Routes.MIO_SUBSCRIPTIONS) {
        SubscriptionsRoute(onBack = nav::back, onOpen = { id -> nav.to(Routes.mioRecord(id, fromAutopay = false)) }, onAddByHand = { nav.to(Routes.mioAdd(autopay = false)) })
    }
    composable(Routes.MIO_AUTOPAY) {
        AutopayRoute(onBack = nav::back, onOpen = { id -> nav.to(Routes.mioRecord(id, fromAutopay = true)) }, onAddByHand = { nav.to(Routes.mioAdd(autopay = true)) })
    }
    composable(Routes.MIO_RECORD, arguments = listOf(
        navArgument("id") { type = NavType.StringType },
        navArgument("list") { type = NavType.StringType; defaultValue = "subscriptions" },
    )) { e ->
        val id = e.arguments?.getString("id").orEmpty()
        RecordRoute(id, fromAutopay = e.arguments?.getString("list") == "autopay", onBack = nav::back,
            onAddPayment = { nav.to(Routes.mioPayment(id)) }, onEdit = { nav.to(Routes.mioEdit(id)) })
    }
    composable(Routes.MIO_ADD, arguments = listOf(navArgument("list") { type = NavType.StringType })) { e ->
        AddRoute(autopay = e.arguments?.getString("list") == "autopay", onDone = nav::back)
    }
    composable(Routes.MIO_PAYMENT, arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
        AddPaymentRoute(e.arguments?.getString("id").orEmpty(), onDone = nav::back)
    }
    composable(Routes.MIO_EDIT, arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
        EditRoute(e.arguments?.getString("id").orEmpty(), fromAutopay = false, onDone = nav::back)
    }
}
