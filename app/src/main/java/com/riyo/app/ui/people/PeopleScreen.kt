package com.riyo.app.ui.people

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.riyo.app.ui.design.riyoDomainCard
import com.riyo.app.ui.design.riyoDialogEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.people.LifeMoment
import com.riyo.app.domain.people.LifeMoments
import com.riyo.app.domain.people.MomentCalendar
import com.riyo.app.domain.people.MomentCandidate
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.MomentParser
import com.riyo.app.domain.people.MomentView
import com.riyo.app.domain.people.PeopleList
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.people.PersonNames
import com.riyo.app.domain.people.PersonPrivacy
import com.riyo.app.ui.Nav
import com.riyo.app.ui.PeopleUi
import com.riyo.app.ui.PeopleViewModel
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.design.RiyoChip
import com.riyo.app.ui.design.RiyoEmptyState
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIconButton
import com.riyo.app.ui.design.RiyoPrimaryButton
import com.riyo.app.ui.design.RiyoSecondaryButton
import com.riyo.app.ui.design.RiyoSectionHeader
import com.riyo.app.ui.design.RiyoSkeleton
import com.riyo.app.ui.design.RiyoTertiaryButton
import com.riyo.app.ui.screens.rememberSnackbar
import com.riyo.app.ui.design.RiyoLucide
import com.riyo.app.ui.theme.RiyoDomainLook
import com.riyo.app.ui.theme.RiyoDomainMetrics
import com.riyo.app.ui.theme.RiyoMetrics
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private val dayMonth = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)

/**
 * R-10 a, OD-08 a (wording P-2, owner-approved by name 25 Nov): a birthday shows day and month only ("14 November · every
 * year"); its year stays stored but is never shown (Q-2a a). Anniversaries and other days keep their year (Q-2b a).
 */
fun dateText(m: LifeMoment): String {
    val year = shownYear(m.kind, m.year)
    val d = runCatching { LocalDate.of(year ?: 2000, m.month, m.day).format(dayMonth) }.getOrDefault("${m.day}/${m.month}")
    return d + (year?.let { " $it" } ?: "") + if (m.recurring) " · every year" else ""
}

/** The year a date line may print: never a birthday's (R-10 a); every other kind keeps it. */
private fun shownYear(kind: MomentKind, year: Int?): Int? = year?.takeIf { kind != MomentKind.BIRTHDAY }

/** The "Riyo found" date line (P-2): "14 November · from your Contacts"; an anniversary keeps its year. */
internal fun foundDateText(cand: MomentCandidate): String {
    val date = runCatching { LocalDate.of(2000, cand.month, cand.day).format(dayMonth) }.getOrDefault("")
    return "$date${shownYear(cand.kind, cand.year)?.let { " $it" } ?: ""} · from your Contacts"
}

/** One calm light for everyone (circles are drawn the same for everyone): no ranks, no halo (RIO contract v2.0; ruling C7). */
private val personLight = Color(0xFFE8D9B5)

/**
 * The Rio tab (owner decision F2): the Riyo Core People Directory. The dates you remember (Lio), what Riyo found in your
 * Contacts (to confirm with one tap), "Tell Riyo", and everyone, alphabetical by name only. Each person's detail combines
 * Core identity, their remembered dates (Lio) and the relationship context you wrote (RIO). [asTab]: shown as the Rio tab
 * (no back arrow); otherwise opened from elsewhere.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PeopleScreen(nav: Nav, asTab: Boolean = false, openPerson: Long? = null) {
    val vm: PeopleViewModel = viewModel(factory = RiyoViewModels.Factory)
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = RiyoTheme.colors
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val snackbar = rememberSnackbar()
    val scope = rememberCoroutineScope()
    // [openPerson]: opened from Settings → Hidden people. It shows their detail; it never changes their hidden state.
    var open by remember { mutableStateOf(openPerson) }
    // Signed RIO Amendment A: a circle opened from a person's page comes back to that page (screen state only).
    var reopen by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(Unit) { reopen?.let { open = it; reopen = null } }
    if (asTab) RioCircleMoveBack()
    // Look 2 (OC-27 (a); plan R5 C-13, C-14): a person opens as a full page at people/{personId}, never a sheet.
    val toPerson: (Long) -> Unit = { id -> nav.to(com.riyo.app.ui.Routes.person(id)) }
    fun say(msg: String, undo: (() -> Unit)? = null) = scope.launch {
        snackbar.currentSnackbarData?.dismiss()
        if (snackbar.showSnackbar(msg, actionLabel = if (undo != null) "Undo" else null, withDismissAction = undo != null) == SnackbarResult.ActionPerformed) undo?.invoke()
    }
    // Contacts access is given only on the Riyo access screen; look again whenever you come back.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { vm.refreshContacts(); onPauseOrDispose { } }
    // Rio N-02 "Add a day": Birthdays and dates came back here asking for Tell Riyo; bring it into view and put the cursor in
    // its field. In memory only; nothing is saved until Remember is tapped, as always.
    val list = rememberLazyListState()
    val tellField = remember { FocusRequester() }
    val tellAsked by RioAddADay.asked.collectAsStateWithLifecycle()
    LaunchedEffect(tellAsked, ui.loaded) {
        if (tellAsked && ui.loaded) {
            if (list.scrollToKey("tell")) runCatching { tellField.requestFocus() }
            // Cleared after the scroll: clearing it first would restart (and so cancel) this effect.
            RioAddADay.asked.value = false
        }
    }

    if (openPerson != null) {
        // Look 2 (OC-27 (a); plan R5 C-14): opened at people/{personId} (and from Settings → Hidden people), the person's full page.
        // Opening never changes their hidden state (Gate 7A).
        val person = ui.people.firstOrNull { it.id == open }
        val reach = rememberReach()
        if (person != null) PersonPage(person, ui, vm, onBack = { nav.back() },
            onCall = { reach(Reach.CALL) },
            onMessage = { reach(Reach.MESSAGE) },
            onRemoved = { RioPersonRemovedHandOff.removed.value = person; nav.back() },
            onOpenCircle = { uid -> nav.to(com.riyo.app.ui.Routes.rioCircle(uid)) })
        else Box(Modifier.fillMaxSize().background(c.background))
        return
    }
    Box(Modifier.fillMaxSize().background(c.background)) {
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(start = com.riyo.app.ui.theme.RiyoDomainLook.gutter, end = com.riyo.app.ui.theme.RiyoDomainLook.gutter, top = top + RiyoSpacing.xs, bottom = RiyoSpacing.xxl),
            verticalArrangement = Arrangement.spacedBy(com.riyo.app.ui.theme.RiyoDomainLook.blockGap(RiyoSpacing.m))) {
            item(key = "header") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!asTab) RiyoIconButton(RiyoGlyphs.Back, "Back") { nav.back() }
                    Column(Modifier.weight(1f).padding(start = if (asTab) 0.dp else 4.dp)) {
                        // Look 2 (plan R5 C-13; R-01, E-10): the title 24 / 800 -0.4; the subtitle 13 / 500 in Rio's second text (D-26).
                        Text("People in your life", style = com.riyo.app.ui.theme.RiyoDomainLook.metrics?.tabTitle ?: MaterialTheme.typography.headlineSmall,
                            color = c.textPrimary, modifier = Modifier.semantics { heading() })
                        Text("The people and days that matter to you. Only what you told Riyo.", style = RIO_SUBTITLE,
                            color = com.riyo.app.ui.theme.RiyoDomainLook.colors?.secondText ?: c.textMuted)
                    }
                    // 0.56.1: the Rio tab carries the Riyo glyph like the other tabs (opens the Centre). Look 2 (OC-20 (a)): bare.
                    if (asTab) com.riyo.app.ui.design.RiyoGlyphButtonBare(false) { nav.to(com.riyo.app.ui.Routes.CENTRE) }
                }
            }
            if (!ui.loaded) { item(key = "loading") { com.riyo.app.ui.design.RiyoSkeleton(height = 240.dp) }; return@LazyColumn }
            // Signed RIO Amendment A (Q8): the RIO Circle on RIO Home, after the title and before "The year ahead".
            if (asTab && rioHomeShowsCircles(ui)) item(key = "rio-circle") { RioHomeCircles(ui, vm, nav) { m -> say(m) } }
            if (ui.upcoming.isNotEmpty()) {
                item(key = "year") {
                    Column {
                        // Rio N-02 (D-01 c): "See all" opens Birthdays and dates.
                        RiyoSectionHeader("The year ahead", trailing = { SeeAllDatesLink { nav.to(com.riyo.app.ui.Routes.RIO_DATES) } })
                        YearOfMoments(ui.upcoming, Modifier.fillMaxWidth().height(240.dp)) { v -> v.person?.let { toPerson(it.id) } }
                    }
                }
                items(ui.upcoming.filter { it.daysUntil <= 60 }.take(8), key = { "up-${it.moment.id}" }) { v ->
                    MomentRow(v) { v.person?.let { toPerson(it.id) } }
                }
            }
            // RIO Rituals AN-2: absent unless something you chose to remember comes round in the next 7 days (and it is on).
            if (comingUpList(ui).isNotEmpty()) item(key = "coming-up") { ComingUp(ui) { toPerson(it.id) } }
            // What Riyo found: to confirm with one tap, never saved on its own.
            if (!ui.contactsPermitted || ui.found.isNotEmpty()) item(key = "found-header") { RiyoSectionHeader("Riyo found") }   // OD-07 a: no counts on Rio screens
            if (!ui.contactsPermitted) item(key = "contacts-invite") {
                FoundSurface {
                    Text("Birthdays you already saved", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    Text("Riyo can look for birthdays and anniversaries in your Contacts when you open this page. It keeps only the ones you confirm, and never copies numbers or email addresses.",
                        style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                    Spacer(Modifier.height(10.dp))
                    RiyoPrimaryButton("Allow in Riyo access", { nav.to(com.riyo.app.ui.Routes.ACCESS) })
                }
            }
            items(ui.found.take(6), key = { it.key }) { cand ->
                FoundMoment(cand,
                    onRemember = { vm.remember(cand) { undo -> say("Riyo will remember ${cand.name}'s ${cand.kind.label.lowercase()}", undo) } },
                    onNotNow = { vm.decline(cand.key) })
            }
            item(key = "tell") { TellRiyo(vm, ui, tellField) { msg, undo -> say(msg, undo) } }
            // Everyone: alphabetical by name only. Hidden people live in Settings → People & privacy.
            val everyone = ui.visible
            if (everyone.isNotEmpty()) {
                // OD-07 a: no counts on Rio screens. Rio N-03 (D-01 c): "See all" opens People.
                item(key = "everyone") { RiyoSectionHeader("Everyone", trailing = { SeeAllPeopleLink { nav.to(com.riyo.app.ui.Routes.RIO_PEOPLE) } }) }
                // Look 2 (OC-22 (a), OC-27 (a)): Everyone as rows; a row opens the person's page.
                item(key = "everyone-list") { EveryoneRows(everyone) { nav.to(com.riyo.app.ui.Routes.person(it)) } }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }

    // Look 2 (OC-27 (a)): "{name} was removed from People" crosses the navigation pop from the person's page; shown here once.
    val removed by RioPersonRemovedHandOff.removed.collectAsStateWithLifecycle()
    LaunchedEffect(removed) {
        val person = removed ?: return@LaunchedEffect
        RioPersonRemovedHandOff.removed.value = null
        say("${person.name} was removed from People")
    }
}

// ============================================================== the year of moments

/**
 * The year ahead as a ring (the Life Tree's growth-ring language): today at the top, the months
 * going round, each remembered moment a bead of its own light. The next one is named in the middle. Its spoken text carries
 * no count (OD-07 a; wording P-10a, owner-approved by name 25 Nov).
 */
@Composable
fun YearOfMoments(upcoming: List<MomentView>, modifier: Modifier, onTap: (MomentView) -> Unit) {
    val c = RiyoTheme.colors
    val look = com.riyo.app.ui.theme.LocalRiyoLook.current
    val measurer = rememberTextMeasurer()
    val beads = remember { java.util.concurrent.atomic.AtomicReference<List<Pair<MomentView, Offset>>>(emptyList()) }
    val next = upcoming.firstOrNull()
    Canvas(modifier.semantics { contentDescription = "The year ahead. Next: ${next?.let { "${it.title}, ${it.what}, ${it.whenText}" } ?: "none"}" }
        .pointerInput(upcoming) {
            detectTapGestures { pos -> beads.get().minByOrNull { (_, o) -> hypot(o.x - pos.x, o.y - pos.y) }?.takeIf { hypot(it.second.x - pos.x, it.second.y - pos.y) < 28.dp.toPx() }?.let { onTap(it.first) } }
        }) {
        val center = Offset(size.width / 2, size.height / 2)
        val r = minOf(size.width, size.height) * 0.40f
        val today = upcoming.firstOrNull()?.let { it.date.minusDays(it.daysUntil) } ?: LocalDate.now()
        fun angle(days: Long) = (days / 365f) * 2f * PI.toFloat() - PI.toFloat() / 2
        drawCircle(c.textMuted.copy(alpha = 0.18f), radius = r, center = center, style = Stroke(width = 10.dp.toPx()))
        drawCircle(c.teal.copy(alpha = 0.10f), radius = r, center = center, style = Stroke(width = 22.dp.toPx()))
        // Month marks, starting from where today sits.
        for (k in 0 until 12) {
            val first = today.withDayOfMonth(1).plusMonths(k.toLong() + 1)
            val days = java.time.temporal.ChronoUnit.DAYS.between(today, first)
            if (days > 365) continue
            val a = angle(days)
            drawLine(c.textMuted.copy(alpha = 0.35f), Offset(center.x + cos(a) * (r - 9.dp.toPx()), center.y + sin(a) * (r - 9.dp.toPx())),
                Offset(center.x + cos(a) * (r + 9.dp.toPx()), center.y + sin(a) * (r + 9.dp.toPx())), strokeWidth = 1.2f)
            val label = measurer.measure(first.month.getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH).take(1), TextStyle(color = c.textMuted, fontSize = 10.sp))
            val lp = Offset(center.x + cos(a + 0.12f) * (r + 20.dp.toPx()), center.y + sin(a + 0.12f) * (r + 20.dp.toPx()))
            drawText(label, topLeft = Offset(lp.x - label.size.width / 2f, lp.y - label.size.height / 2f))
        }
        // Today.
        val a0 = angle(0)
        drawCircle(c.teal, radius = 5.dp.toPx(), center = Offset(center.x + cos(a0) * r, center.y + sin(a0) * r))
        val out = ArrayList<Pair<MomentView, Offset>>()
        upcoming.forEach { v ->
            val a = angle(v.daysUntil)
            val o = Offset(center.x + cos(a) * r, center.y + sin(a) * r)
            val light = momentAccent(v.tone, look, c.isDark)
            drawCircle(Brush.radialGradient(listOf(light.copy(alpha = 0.6f), Color.Transparent), center = o, radius = 16.dp.toPx()), radius = 16.dp.toPx(), center = o)
            drawCircle(light, radius = (if (v == next) 7.dp else 5.dp).toPx(), center = o)
            out += v to o
        }
        beads.set(out)
        next?.let { v ->
            val big = measurer.measure(v.title, TextStyle(color = c.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
                constraints = androidx.compose.ui.unit.Constraints(maxWidth = (r * 1.5f).toInt()))
            val small = measurer.measure("${v.what} · ${v.whenText}", TextStyle(color = c.textMuted, fontSize = 13.sp, textAlign = TextAlign.Center),
                constraints = androidx.compose.ui.unit.Constraints(maxWidth = (r * 1.5f).toInt()))
            val kicker = measurer.measure("NEXT", TextStyle(color = c.textMuted, fontSize = 10.sp, letterSpacing = 2.sp))
            val h = kicker.size.height + big.size.height + small.size.height
            var y = center.y - h / 2f
            drawText(kicker, topLeft = Offset(center.x - kicker.size.width / 2f, y)); y += kicker.size.height
            drawText(big, topLeft = Offset(center.x - big.size.width / 2f, y)); y += big.size.height
            drawText(small, topLeft = Offset(center.x - small.size.width / 2f, y))
        }
    }
}

@Composable
private fun MomentRow(v: MomentView, onClick: () -> Unit) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(momentAccent(v.tone, com.riyo.app.ui.theme.LocalRiyoLook.current, c.isDark)))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(v.title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            Text(v.what, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        }
        Text(v.whenText, style = MaterialTheme.typography.labelLarge, color = if (v.daysUntil <= 1) c.teal else c.textSecondary)
    }
}

// ============================================================== Riyo found

@Composable
private fun FoundSurface(content: @Composable () -> Unit) {
    val c = RiyoTheme.colors
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.surface).padding(18.dp)) { content() }
}

/** D-18: nothing is guessed from the name; the person is remembered by name only. */
@Composable
private fun FoundMoment(cand: MomentCandidate, onRemember: () -> Unit, onNotNow: () -> Unit) {
    val c = RiyoTheme.colors
    FoundSurface {
        Text("Riyo found ${if (cand.kind == MomentKind.BIRTHDAY) "a birthday" else "an anniversary"} for ${cand.name}", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
        Text(foundDateText(cand), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        Spacer(Modifier.height(8.dp))
        Text("Remember this every year?", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            RiyoPrimaryButton("Remember", onRemember)
            Spacer(Modifier.width(8.dp))
            RiyoTertiaryButton("Not now", onNotNow)
        }
    }
}

// ============================================================== tell Riyo

@Composable
private fun TellRiyo(vm: PeopleViewModel, ui: PeopleUi, field: FocusRequester, say: (String, (() -> Unit)?) -> Unit) {
    val c = RiyoTheme.colors
    var text by rememberSaveable { mutableStateOf("") }
    val result = remember(text) { if (text.isBlank()) null else vm.preview(text) }
    val parsed = result as? MomentParser.Parsed
    fun save() {
        val p = parsed ?: return
        vm.remember(p) { undo ->
            text = ""
            say("Riyo will remember ${p.person?.let { "$it's ${p.kind.label.lowercase()}" } ?: (p.title ?: p.kind.label)}", undo)
        }
    }
    FoundSurface {
        Text("Tell Riyo", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
        Text("A birthday, an anniversary, a day that matters. In your own words.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(text, { text = it.take(120) }, Modifier.fillMaxWidth().focusRequester(field), placeholder = { Text("Mom's birthday is November 14") }, singleLine = true,
            // Owner Q4: nothing is saved (and no person matched by name) until the Remember button is tapped; the keyboard's Done key only closes the keyboard.
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done))
        AnimatedVisibility(result != null) {
            Column(Modifier.padding(top = 10.dp)) {
                when (result) {
                    is MomentParser.Parsed -> {
                        val m = LifeMoment(kind = result.kind, title = result.title, month = result.month, day = result.day, year = result.year, recurring = result.recurring)
                        val next = MomentCalendar.next(m, ui.today)
                        Text(listOfNotNull(result.person ?: result.title, result.kind.label.takeIf { result.kind != MomentKind.CUSTOM }).joinToString(" · "),
                            style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                        Text(dateText(m) + (next?.let { " · next: " + LifeMoments.whenText(java.time.temporal.ChronoUnit.DAYS.between(ui.today, it), it).lowercase() } ?: ""),
                            style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                        Spacer(Modifier.height(10.dp))
                        RiyoPrimaryButton("Remember", ::save)
                    }
                    is MomentParser.NeedsDate -> Text("When is ${result.person?.let { "$it's " } ?: "the "}${result.kind.label.lowercase()}? Add a date, like 14 November.",
                        style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    else -> Text("Try “Dad's birthday is 3 March” or “Our anniversary 12 June 2014”.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                }
            }
        }
    }
}

/**
 * Look 2 (OC-22 (a); sheet R10 R-04): Everyone on the Rio tab as rows in a 16 dp card: a 42 dp initial disc (today's person
 * colours), the name 15 / 700 and an 18 dp chevron in Rio's chevron colour; no label line, because each row is given only the
 * person (its name and initial).
 */
@Composable
private fun EveryoneRows(everyone: List<Person>, onOpen: (Long) -> Unit) {
    val c = RiyoTheme.colors
    val m = RiyoDomainLook.metrics ?: RiyoDomainMetrics.RIO
    val chevron = RiyoDomainLook.colors?.chevron ?: c.textMuted
    Column(Modifier.fillMaxWidth().riyoDomainCard(m, c.surface, c.divider, c.isDark)) {
        everyone.forEachIndexed { i, p ->
            if (i > 0) Box(Modifier.padding(start = 62.dp, end = 14.dp).fillMaxWidth().height(1.dp).background(c.divider))
            EveryoneRow(p, chevron, m) { onOpen(p.id) }
        }
    }
}

@Composable
private fun EveryoneRow(p: Person, chevron: Color, m: RiyoMetrics, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = m.rowMinHeight).clickable(onClick = onClick).padding(horizontal = m.rowPadHorizontal, vertical = m.rowPadVertical),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).background(personLight, CircleShape), contentAlignment = Alignment.Center) {
            Text(p.initial, style = MaterialTheme.typography.titleSmall, color = Color(0xFF1B2433))
        }
        Spacer(Modifier.width(12.dp))
        Text(p.name, style = m.rowTitle, color = RiyoTheme.colors.textPrimary, modifier = Modifier.weight(1f))
        Icon(RiyoLucide.ChevronRight, null, Modifier.size(18.dp), tint = chevron)
    }
}

/** Rio's tab-root subtitle (R-01): 13 / 500. */
private val RIO_SUBTITLE = androidx.compose.ui.text.TextStyle(fontFamily = com.riyo.app.ui.theme.Manrope, fontSize = 13.sp, fontWeight = FontWeight.Medium)

/**
 * Look 2 (OC-27 (a); plan R5 C-14): the person's full page, Rio's one-row top bar (back, the name) over the person's content,
 * moved unchanged from the sheet (every word, label action and the B-labels flow's order). Opening never unhides (Gate 7A).
 */
@Composable
private fun PersonPage(p: Person, ui: PeopleUi, vm: PeopleViewModel, onBack: () -> Unit, onCall: () -> Unit, onMessage: () -> Unit,
                       onRemoved: () -> Unit, onOpenCircle: (String) -> Unit) {
    val c = RiyoTheme.colors
    val m = com.riyo.app.ui.theme.RiyoDomainLook.metrics ?: com.riyo.app.ui.theme.RiyoDomainMetrics.RIO
    val second = com.riyo.app.ui.theme.RiyoDomainLook.colors?.secondText ?: c.textMuted
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val snackbar = rememberSnackbar()
    val scope = rememberCoroutineScope()
    fun say(msg: String, undo: (() -> Unit)? = null) = scope.launch {
        snackbar.currentSnackbarData?.dismiss()
        if (snackbar.showSnackbar(msg, actionLabel = if (undo != null) "Undo" else null, withDismissAction = undo != null) == SnackbarResult.ActionPerformed) undo?.invoke()
    }
    // People's hand-off (Add someone's "added" words) shows on the page it opened.
    val notice by RioPersonPageNotice.message.collectAsStateWithLifecycle()
    LaunchedEffect(notice) { val n = notice ?: return@LaunchedEffect; RioPersonPageNotice.message.value = null; say(n) }
    Box(Modifier.fillMaxSize().background(c.background)) {
        Column(Modifier.fillMaxSize().padding(top = top)) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                com.riyo.app.ui.design.RiyoDomainTopBar(p.name, null, onBack, m, second)
            }
            PersonSheet(p, ui, vm, onCall, onMessage, onRemoved, say = { msg, u -> say(msg, u) }, onOpenCircle = onOpenCircle)
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }
}

// ============================================================== one person

/**
 * Person Detail (F2): Core identity (name, Call / Message, hide, delete), their remembered dates (Lio), and the
 * relationship context you wrote (RIO: label, Season, note, suggestions). All user-authored; nothing computed.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PersonSheet(p: Person, ui: PeopleUi, vm: PeopleViewModel, onCall: () -> Unit, onMessage: () -> Unit, onRemoved: () -> Unit,
                        say: (String, (() -> Unit)?) -> Unit, onOpenCircle: (String) -> Unit = {}) {
    val c = RiyoTheme.colors
    val theirs = ui.moments.filter { it.personId == p.id }
    val ctx = ui.context[p.uid]
    var add by rememberSaveable(p.id) { mutableStateOf("") }
    var confirmDelete by remember(p.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter).padding(bottom = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                drawCircle(Brush.radialGradient(listOf(personLight.copy(alpha = 0.6f), Color.Transparent)), radius = size.minDimension / 2)
                drawCircle(Brush.radialGradient(listOf(Color.White, personLight), center = Offset(size.width * 0.4f, size.height * 0.4f), radius = size.minDimension * 0.4f), radius = size.minDimension * 0.3f)
            }
            Text(p.initial, style = MaterialTheme.typography.titleLarge, color = Color(0xFF1B2433))
        }
        Text(p.name, style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
        // Signed B, labels part: the labels in the order added (B2 b), only on this person's own page (clause (3)).
        RioLabelWords.header(ctx?.labels.orEmpty())?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.textMuted) }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MomentPill("Call", c.teal, c.textPrimary, onCall); MomentPill("Message", c.teal, c.textPrimary, onMessage)
        }
        Spacer(Modifier.height(16.dp))
        Column(Modifier.fillMaxWidth()) {
            // ---- RIO: what this relationship is to you (yours alone; Riyo never sets or reads meaning into it)
            RelationshipSection(p, ctx, vm, ui.today, ui, onRemoveFailed = { say(REMOVE_CONTEXT_FAILED, null) })
            Spacer(Modifier.height(14.dp))
            // ---- RIO: the circles you put them in (signed Amendment A; RIO-03), also on a hidden person's own page (C-Q7)
            if (ui.circles.isNotEmpty()) {
                PersonCirclesSection(p, ui, vm, onOpenCircle, onFailed = { say(RioCircleWords.SAVE_FAILED, null) })
                Spacer(Modifier.height(14.dp))
            }
            IntentionsSection(p, ui, vm)
            Spacer(Modifier.height(14.dp))
            RitualsSection(p, ui, vm)
            Spacer(Modifier.height(14.dp))
            // ---- Lio: the dates you remember for them
            Text("DAYS YOU REMEMBER", style = MaterialTheme.typography.labelSmall, color = c.textMuted, letterSpacing = 1.6.sp)
            theirs.sortedBy { MomentCalendar.daysUntil(it, ui.today) ?: Long.MAX_VALUE }.forEach { m ->
                val v = LifeMoments.view(m, p, ui.today, discreet = false)
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(momentAccent(v?.tone ?: com.riyo.app.domain.people.MomentTone.PLAN, com.riyo.app.ui.theme.LocalRiyoLook.current, c.isDark)))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        // R-10 a, OD-10 a: no age and no duration is shown, for anyone (the stored year is kept).
                        Text(m.kind.label,
                            style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                        Text(dateText(m) + (v?.let { " · ${it.whenText.lowercase()}" } ?: " · passed"), style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                    }
                    com.riyo.app.ui.design.RiyoDomainSwitch(m.remind, { vm.setRemind(m, it) }, Modifier.semantics { contentDescription = "Remind me on the day" }) // Look 2 (E-21)
                    RiyoIconButton(RiyoGlyphs.Delete, "Remove this moment") { vm.deleteMoment(m) { undo -> say("Moment removed", undo) } }
                }
            }
            if (theirs.isEmpty()) Text("No days yet.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            Spacer(Modifier.height(6.dp))
            val addResult = remember(add) { if (add.isBlank()) null else MomentParser.parse("${p.name}'s $add", ui.today) }
            OutlinedTextField(add, { add = it.take(60) }, Modifier.fillMaxWidth(), placeholder = { Text("Add: birthday 14 November") }, singleLine = true,
                supportingText = {
                    Text(when (addResult) {
                        null -> "A birthday, an anniversary, a day to remember."
                        is MomentParser.Parsed -> "${addResult.kind.label} · ${dateText(LifeMoment(kind = addResult.kind, month = addResult.month, day = addResult.day, year = addResult.year, recurring = addResult.recurring))}"
                        is MomentParser.NeedsDate -> "Add the date, like 14 November."
                        else -> "Try “birthday 14 November”."
                    })
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (vm.addFor(p, add) is MomentParser.Parsed) { add = ""; say("Riyo will remember it", null) } }))
            if (addResult is MomentParser.Parsed) RiyoPrimaryButton("Remember", { if (vm.addFor(p, add) is MomentParser.Parsed) { add = ""; say("Riyo will remember it", null) } })
            // ---- Core: identity and privacy
            Spacer(Modifier.height(14.dp))
            ToggleLine("Discreet on Home", "Home never shows their name, only what kind of day it is, like “A birthday today”.",
                p.privacy == PersonPrivacy.DISCREET) { vm.update(p.copy(privacy = if (it) PersonPrivacy.DISCREET else PersonPrivacy.NORMAL)) }
            ToggleLine("Hide from People", "They leave this list. Their days stay your reminders. Find them in Settings → People & privacy.", p.hidden) { vm.setHidden(p, it) }
            // Gate 7A: a note you wrote before relationship context existed. Read-only; it becomes relationship context only
            // if you tap "Use as context" (word for word), and only when there's no context written yet.
            p.note?.let {
                Spacer(Modifier.height(12.dp))
                Text("YOUR EARLIER NOTE", style = MaterialTheme.typography.labelSmall, color = c.textMuted, letterSpacing = 1.6.sp)
                Text(it, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                if (ctx?.contextNote == null) RiyoTertiaryButton("Use as context", {
                    vm.useNoteAsContext(p) { r -> if (r == com.riyo.app.data.repository.PeopleRepository.UseNoteResult.USED) say("Your note is now this relationship's context", null) }
                })
                else Text("This relationship already has context. Copy anything you'd like into it yourself.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            }
            Spacer(Modifier.height(16.dp))
            // Core provenance (Gate 7A wording): how this person entered your directory. Never implies any communication.
            Text(when (p.source) {
                com.riyo.app.domain.people.MemorySource.USER -> "Remembered because you told Riyo."
                com.riyo.app.domain.people.MemorySource.CONTACTS -> "Remembered because you confirmed it from Contacts."
                com.riyo.app.domain.people.MemorySource.SEEN -> "You confirmed them in People."
            },
                style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            RiyoTertiaryButton("Remove ${p.name} from People", { confirmDelete = true })
        }
    }
    var alsoMoments by remember(p.id) { mutableStateOf(false) }
    val onlyTheirs = p.uid in ui.peopleWithMoments
    // Look 2 (plan R5 C-28; E-24): the 20 dp card with its edge; words unchanged.
    if (confirmDelete) androidx.compose.material3.AlertDialog(
        shape = com.riyo.app.ui.design.RiyoDialogShape, modifier = Modifier.riyoDialogEdge(),
        onDismissRequest = { confirmDelete = false },
        title = { Text("Remove ${p.name}?") },
        text = {
            Column {
                Text("${p.name} leaves Riyo now, with the days you remember for them and what you wrote about your relationship. Riyo finishes clearing it within 7 days. This can't be undone.")
                if (onlyTheirs) {
                    // Locked §5: off by default; Moments shared with others are never deleted, and no Moment's words change.
                    ToggleLine("Also delete the Moments only they were part of", "Moments with other people stay.", alsoMoments) { alsoMoments = it }
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { confirmDelete = false; vm.delete(p, alsoMoments); onRemoved() }) { Text("Remove") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmDelete = false }) { Text("Keep") } },
    )
}

/** RIO: labels, Season, context note and suggestions. Every value is yours; "Remove relationship context" clears them all. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RelationshipSection(p: Person, ctx: com.riyo.app.domain.rio.RelationshipContext?, vm: PeopleViewModel, today: LocalDate, ui: PeopleUi,
                                onRemoveFailed: () -> Unit) {
    val c = RiyoTheme.colors
    var note by rememberSaveable(p.id, ctx?.contextNote) { mutableStateOf(ctx?.contextNote ?: "") }
    Text("YOUR RELATIONSHIP", style = MaterialTheme.typography.labelSmall, color = c.textMuted, letterSpacing = 1.6.sp)
    Text("Only what you write here. Riyo never guesses, scores or changes it.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
    Spacer(Modifier.height(8.dp))
    RelationshipLabelsEditor(p.id, ctx?.labels.orEmpty(),
        onAdd = { vm.addRelationshipLabel(p, it) },
        onEdit = { i, text -> vm.editRelationshipLabel(p, i, text) },
        onRemove = { i, text -> vm.removeRelationshipLabel(p, i, text) })
    Spacer(Modifier.height(10.dp))
    Text("Season", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
    Text("Where things are right now, in your words. A quiet or distant season is not a problem.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        com.riyo.app.domain.rio.Season.entries.forEach { s ->
            RiyoChip(s.label, ctx?.season == s, onClick = { vm.setSeason(p, if (ctx?.season == s) null else s) })
        }
    }
    Spacer(Modifier.height(10.dp))
    RelationshipContextNoteField(note) { note = it }
    if (note.trim() != (ctx?.contextNote ?: "")) RiyoTertiaryButton("Save", { vm.setContextNote(p, note) })
    Spacer(Modifier.height(10.dp))
    Text("Suggestions", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
    // P3-G1 (P3-D66 / P3-D68): the one suggestion sits at the top of this existing Suggestions area, then "Why am I seeing
    // this?", then the existing boundary state and controls below. Nothing appears (no empty state) when none is eligible.
    com.riyo.app.domain.rio.RelationshipSuggestions.pick(ui.suggestionsOn, p, ctx, ui.intentions, ui.suppressions, today)?.let { recall ->
        Spacer(Modifier.height(6.dp))
        IntentionRecallCard(recall, onNotNow = { vm.notNow(recall) }, onNotFromThis = { vm.notFromThis(recall) })
        SuggestionWhy(p.name)
    }
    val eff = com.riyo.app.domain.rio.Boundaries.effective(ctx, today)
    Text(when (eff) {
        com.riyo.app.domain.rio.SuggestionSetting.ON -> "Allowed for ${p.name}."
        com.riyo.app.domain.rio.SuggestionSetting.PAUSED -> "Paused" + (ctx?.pausedUntil?.let { " until ${it.format(dayMonth)}" } ?: "") + "."
        else -> "Off. Riyo makes no relationship suggestions unless you allow them."
    }, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        RiyoChip("Allow", eff == com.riyo.app.domain.rio.SuggestionSetting.ON, onClick = { vm.setSuggestions(p, com.riyo.app.domain.rio.SuggestionSetting.ON) })
        RiyoChip("Pause a week", false, onClick = { vm.setSuggestions(p, com.riyo.app.domain.rio.SuggestionSetting.PAUSED, today.plusWeeks(1)) })
        RiyoChip("Pause a month", false, onClick = { vm.setSuggestions(p, com.riyo.app.domain.rio.SuggestionSetting.PAUSED, today.plusMonths(1)) })
        RiyoChip("Pause", eff == com.riyo.app.domain.rio.SuggestionSetting.PAUSED && ctx?.pausedUntil == null,
            onClick = { vm.setSuggestions(p, com.riyo.app.domain.rio.SuggestionSetting.PAUSED) })
        RiyoChip("Off", eff == com.riyo.app.domain.rio.SuggestionSetting.OFF, onClick = { vm.setSuggestions(p, com.riyo.app.domain.rio.SuggestionSetting.OFF) })
    }
    // P3-G1: your "Not from this" choices for this person, each undoable; never a "Not now" (P3-D68).
    NotFromThisList(com.riyo.app.domain.rio.RelationshipSuggestions.notFromThis(p, ui.intentions, ui.suppressions)) { vm.undoNotFromThis(p, it) }
    if (ctx != null) RiyoTertiaryButton("Remove relationship context", { vm.removeContext(p) { done -> if (!done) onRemoveFailed() } })
}

/** The Context note field. Q-B1 (owner, "Yes, the note too"): it also asks the keyboard not to learn; RioLabelWords.KEYBOARD says so. */
@Composable
internal fun RelationshipContextNoteField(note: String, onNote: (String) -> Unit) {
    NoKeyboardLearning {
        OutlinedTextField(note, { onNote(it.take(com.riyo.app.domain.rio.RelationshipLabels.NOTE_MAX)) }, Modifier.fillMaxWidth().testTag(CONTEXT_NOTE_FIELD_TAG), minLines = 2,
            label = { Text("Context") }, placeholder = { Text("Something only you need to remember") })
    }
}

/** Test tags (no words): each label field by position, the add field and the Context note field. */
internal fun labelFieldTag(position: Int) = "rio-label-$position"
internal const val ADD_LABEL_FIELD_TAG = "rio-label-add"
internal const val CONTEXT_NOTE_FIELD_TAG = "rio-context-note"

/**
 * Signed RIO Amendment B, labels part, on today's person page (owner Q-B3): up to 3 labels in the order the user added them
 * (B1, B2 b), each editable in place (owner MQ-4) and removable on its own (B (6)); one add field while fewer than 3 exist, with
 * the presets as suggestions only while it is blank, never pre-selected (clause (1)). Every field asks the keyboard not to learn
 * and the screen says so directly under the label fields (clause (7); owner MQ-5). A refused action (a label the person already
 * has, owner MQ-3) changes nothing and says nothing; the typed text stays in its field.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RelationshipLabelsEditor(personId: Long, labels: List<String>, onAdd: (String) -> Unit, onEdit: (Int, String) -> Unit,
                                      onRemove: (Int, String) -> Unit) {
    val c = RiyoTheme.colors
    NoKeyboardLearning {
        Column(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { i, stored ->
                RelationshipLabelField(personId, i, stored, "Who they are to you", labelFieldTag(i), presets = false,
                    onSave = { onEdit(i, it) }, onRemove = { onRemove(i, stored) })
            }
            if (labels.size < com.riyo.app.domain.rio.RelationshipLabels.MAX_LABELS) {
                RelationshipLabelField(personId, labels.size, null, if (labels.isEmpty()) "Who they are to you" else RioLabelWords.ADD_ANOTHER,
                    ADD_LABEL_FIELD_TAG, presets = true, onSave = onAdd, onRemove = null)
            }
        }
    }
    Text(RioLabelWords.KEYBOARD, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
    Text(RioLabelWords.CAP, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
}

/**
 * One label field. [stored] null = the add field (it starts empty and empties again once the label is saved). N1 round 2
 * (L-1): the field keeps at most MAX UTF-16 units at a whole character (the shared cut, without NFC or trim while typing); the
 * save still goes through RelationshipLabels.clean.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RelationshipLabelField(personId: Long, position: Int, stored: String?, fieldLabel: String, tag: String, presets: Boolean,
                                   onSave: (String) -> Unit, onRemove: (() -> Unit)?) {
    var label by rememberSaveable(personId, position, stored) { mutableStateOf(stored ?: "") }
    OutlinedTextField(label, { label = com.riyo.app.domain.people.PersonNames.cut(it, com.riyo.app.domain.rio.RelationshipLabels.MAX) }, Modifier.fillMaxWidth().testTag(tag), singleLine = true,
        label = { Text(fieldLabel) }, placeholder = { Text("Dad, Best Friend, Mentor…") })
    if (presets && label.isBlank()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        com.riyo.app.domain.rio.RelationshipLabels.presets.forEach { s -> RiyoChip(s, false, onClick = { label = s }) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (label.trim() != (stored ?: "") && (stored != null || label.isNotBlank())) RiyoTertiaryButton("Save", { onSave(label) })
        if (onRemove != null) RiyoTertiaryButton(RioLabelWords.REMOVE, onRemove)
    }
}

/**
 * RIO (contract A8): Relationship Intentions, in your words. Not tasks, goals, reminders, streaks or progress: Riyo shows
 * them as you wrote them and never judges whether they happened. ACTIVE or ARCHIVED, by you only; one can be about several people.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IntentionsSection(p: Person, ui: PeopleUi, vm: PeopleViewModel) {
    val c = RiyoTheme.colors
    val mine = ui.intentions.filter { p.uid in it.personUids }
    var draft by rememberSaveable(p.id) { mutableStateOf("") }
    var editing by remember(p.id) { mutableStateOf<Long?>(null) }
    var showArchived by remember(p.id) { mutableStateOf(false) }
    Text("INTENTIONS", style = MaterialTheme.typography.labelSmall, color = c.textMuted, letterSpacing = 1.6.sp)
    Text("What you'd like this relationship to have, in your words. Not a task: Riyo never checks or reminds.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
    val (archived, active) = mine.partition { it.archived }
    (active + if (showArchived) archived else emptyList()).forEach { i ->
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            if (editing == i.id) {
                var t by rememberSaveable(i.id) { mutableStateOf(i.text) }
                OutlinedTextField(t, { t = it.take(com.riyo.app.domain.rio.RelationshipIntention.MAX) }, Modifier.fillMaxWidth(), minLines = 1)
                Row { RiyoTertiaryButton("Save", { vm.editIntention(i.id, t); editing = null }); RiyoTertiaryButton("Cancel", { editing = null }) }
            } else {
                Text(i.text, style = MaterialTheme.typography.bodyLarge, color = if (i.archived) c.textMuted else c.textPrimary)
                val others = alsoNames(ui, i.personUids, p.uid)
                if (others.isNotEmpty()) Text("Also about " + others.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    RiyoChip("Edit", false, onClick = { editing = i.id })
                    RiyoChip(if (i.archived) "Bring back" else "Archive", false, onClick = { vm.setArchived(i.id, !i.archived) })
                    RiyoChip("Delete", false, onClick = { vm.deleteIntention(i.id) })
                }
                // Share it with others in your directory (an Intention is always about at least one person).
                val sharable = ui.visible.filter { it.uid != p.uid }
                if (sharable.isNotEmpty() && !i.archived) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    sharable.forEach { o -> RiyoChip("+ ${o.name}".takeIf { o.uid !in i.personUids } ?: o.name, o.uid in i.personUids,
                        onClick = { vm.shareIntention(i.id, o, o.uid !in i.personUids) }) }
                }
            }
        }
    }
    if (archived.isNotEmpty()) RiyoTertiaryButton(if (showArchived) "Hide archived" else "Show archived", { showArchived = !showArchived })
    OutlinedTextField(draft, { draft = it.take(com.riyo.app.domain.rio.RelationshipIntention.MAX) }, Modifier.fillMaxWidth(), minLines = 1,
        placeholder = { Text("More Sunday calls") })
    if (draft.isNotBlank()) RiyoTertiaryButton("Add intention", { vm.addIntention(p, draft); draft = "" })
}

@Composable
private fun ToggleLine(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            Text(body, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        }
        com.riyo.app.ui.design.RiyoDomainSwitch(checked, onChange) // Look 2 (E-21): Rio 40 x 23
    }
}

// ============================================================== Rio N-03: People and Add someone
//
// Designs N03-1 to N03-10 (approved by name 27 Nov 2026; words: RioPeopleWords). These live here, not in a file of their own,
// because they hold the user's labels: signed Amendment B lets only Rio's own files name them (RioBLabelsScanTest), and the
// owner's reading of B (3) makes People, its search and Add someone the Rio tab's person list, so labels may show here.

/** Test tags (no words). */
internal const val RIO_PEOPLE_LIST_TAG = "rio-people-list"
internal fun personRowTag(id: Long) = "rio-person-$id"
internal const val ADD_NAME_FIELD_TAG = "rio-add-name"
internal const val ADD_DAY_FIELD_TAG = "rio-add-day"
internal fun draftLabelFieldTag(position: Int) = "rio-add-label-$position"
internal const val DRAFT_ADD_LABEL_FIELD_TAG = "rio-add-label-new"

/** A-004: "{name}, {each label, in the order added}. Opens {name}'s page."; with no labels (D-15 a) "{name}. Opens {name}'s page." */
internal fun personRowSpoken(name: String, labels: List<String>): String {
    val end = RioPeople.opens(name)
    return if (labels.isEmpty()) "$name. $end" else "$name, " + labels.joinToString(", ") + ". $end"
}

/** A-021: a saved label's field on Add someone step 2. */
internal fun draftLabelSpoken(label: String): String = "Who they are to you, $label"

/** A-022: the Remove button under a label on step 2, saying which label it removes. */
internal fun removeLabelSpoken(label: String): String = "Remove label $label"

/**
 * Step 2's labels as they will be saved: each through the shipped rule (clean, up to 3, in the order added, a blank or a repeat
 * left out quietly, owner MQ-3). The same rule the store applies, so the check card shows exactly what "Add {name}" saves.
 */
internal fun draftLabels(typed: List<String>): List<String> =
    typed.fold(emptyList()) { kept, t -> com.riyo.app.domain.rio.RelationshipLabels.added(kept, t) ?: kept }

/**
 * Rio N-03, People (N03-1 to N03-3): an inner page opened from "See all" on "Everyone" (D-01 c). It reads through the Rio
 * tab's own view model (its read point for people and their labels) without the Rio tab's Contacts read. A row opens that
 * person's page here; after Add someone their page opens with "{name} is in People now." (D-12 a).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RioPeopleScreen(nav: Nav) {
    val vm: PeopleViewModel = viewModel(factory = RiyoViewModels.RioPeople)
    val ui by vm.ui.collectAsStateWithLifecycle()
    val snackbar = rememberSnackbar()
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf<Long?>(null) }
    var reopen by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(Unit) { reopen?.let { open = it; reopen = null } }
    fun say(msg: String, undo: (() -> Unit)? = null) = scope.launch {
        snackbar.currentSnackbarData?.dismiss()
        if (snackbar.showSnackbar(msg, actionLabel = if (undo != null) "Undo" else null, withDismissAction = undo != null) == SnackbarResult.ActionPerformed) undo?.invoke()
    }
    // Add someone came back asking for a person's page (in memory only). It waits until that person is in the list.
    val handOff by RioPeopleHandOff.open.collectAsStateWithLifecycle()
    LaunchedEffect(handOff, ui.people) {
        val h = handOff ?: return@LaunchedEffect
        val p = ui.people.firstOrNull { it.id == h.personId && !it.hidden } ?: return@LaunchedEffect
        // Look 2 (OC-27 (a)): their page opens as a page; the "added" words show there.
        if (h.added) RioPersonPageNotice.message.value = RioPeopleWords.added(p.name)
        RioPeopleHandOff.open.value = null
        nav.to(com.riyo.app.ui.Routes.person(p.id))
    }
    val removed by RioPersonRemovedHandOff.removed.collectAsStateWithLifecycle()
    LaunchedEffect(removed) {
        val person = removed ?: return@LaunchedEffect
        RioPersonRemovedHandOff.removed.value = null
        say("${person.name} was removed from People")
    }
    Box(Modifier.fillMaxSize()) {
        RioPeopleContent(ui.loaded, ui.visible, labelsOf = { p -> ui.context[p.uid]?.labels.orEmpty() },
            onBack = { nav.back() }, onAddSomeone = { nav.to(com.riyo.app.ui.Routes.RIO_ADD_SOMEONE) }, onOpen = { nav.to(com.riyo.app.ui.Routes.person(it)) },
            circles = ui.circles, circleMembers = { ui.shownMembers(it) }, onOpenCircle = { nav.to(com.riyo.app.ui.Routes.rioCircle(it)) })
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }
}

/**
 * Rio N-01 (D-05 a, signed B (4)): the people whose name, or one of whose labels, has a word starting with [query]; A to Z,
 * as the full list. Only the name and the labels are searched: never a note, the context note, Season, a Moment, Contacts or
 * anything else. Only the people given are searched (People gives only who is not hidden, so hidden people are never found).
 */
internal fun searchPeople(people: List<Person>, labelsOf: (Person) -> List<String>, query: String): List<Person> =
    PeopleList.visible(people).filter { p -> RioSearch.matches(p.name, query) || labelsOf(p).any { RioSearch.matches(it, query) } }

/**
 * People as drawn: Back, the title, "+"; the line; everyone who is not hidden, A to Z under letter headings, each row read by
 * A-004 only; "Add someone" at the foot. Nobody listed: the empty words (no line). A plain scrolling column, so no collection
 * size reaches a screen reader. Hidden people are never passed in and nothing is said about them (D-04 a).
 *
 * Rio N-01 (N01-1 to N01-4): while someone is listed, the search field sits under the title (D-02 a: on People only). While
 * something is typed: the results line, the matches A to Z under their letters with the matched part marked, or no match;
 * the line and the foot "Add someone" are not shown (as drawn). What is typed is screen state only; it is never stored.
 */
@Composable
internal fun RioPeopleContent(loaded: Boolean, people: List<Person>, labelsOf: (Person) -> List<String>, onBack: () -> Unit,
                              onAddSomeone: () -> Unit, onOpen: (Long) -> Unit,
                              circles: List<com.riyo.app.domain.rio.RioCircle> = emptyList(),
                              circleMembers: (com.riyo.app.domain.rio.RioCircle) -> List<Person> = { emptyList() },
                              onOpenCircle: (String) -> Unit = {}) {
    val c = RiyoTheme.colors
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var query by rememberSaveable { mutableStateOf("") }
    val searching = query.isNotBlank()
    val searchField = remember { FocusRequester() }
    fun clear() { query = ""; runCatching { searchField.requestFocus() } }
    val everyone = remember(people) { RioPeople.groups(people) }
    val groups = if (searching) RioPeople.groups(searchPeople(people, labelsOf, query)) else everyone
    // Signed A section 13 q3: People search also finds circles, by their name only (RioCircles.kt), after the people.
    val circleHits = if (searching) searchCircles(circles, query) else emptyList()
    Column(Modifier.fillMaxSize().background(c.background).verticalScroll(rememberScrollState()).testTag(RIO_PEOPLE_LIST_TAG)
        .padding(top = top + RiyoSpacing.xxs, bottom = RiyoSpacing.xxl).navigationBarsPadding()) {
        val m = com.riyo.app.ui.theme.RiyoDomainLook.metrics
        Row(Modifier.fillMaxWidth().heightIn(min = m?.topBarMinHeight ?: 56.dp).padding(horizontal = RiyoSpacing.xxs), verticalAlignment = Alignment.CenterVertically) {
            RiyoIconButton(RiyoGlyphs.Back, RioPeopleWords.BACK_SPOKEN) { onBack() }
            Text(RioPeopleWords.TITLE, style = m?.topBarTitle ?: MaterialTheme.typography.titleLarge, color = c.textPrimary,
                textAlign = if (m?.topBarCentred == true) androidx.compose.ui.text.style.TextAlign.Center else null,
                modifier = Modifier.weight(1f).padding(start = RiyoSpacing.xxs).semantics { heading() })
            // Look 2 (OC-23 (a); R-05): no "+" in the top bar; a box as wide as the back keeps the title centred.
            Spacer(Modifier.width(m?.topBarIconBox ?: 48.dp))
        }
        if (!loaded) {
            RiyoSkeleton(Modifier.padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter), height = 240.dp)
            return@Column
        }
        // Look 2 (OC-23 (a)): the one Add someone row, in the preview's place at the top, on the empty page and while searching.
        if (everyone.isEmpty()) {
            AddSomeoneRow(onAddSomeone)
            RiyoEmptyState(RioPeopleWords.EMPTY_TITLE, RioPeopleWords.EMPTY_BODY, Modifier.padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter))
        } else {
            AddSomeoneRow(onAddSomeone)
            PeopleSearchField(query, { query = it }, { clear() }, searchField)
            if (!searching) {
                Text(RioPeopleWords.CAPTION, style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                    modifier = Modifier.padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter, vertical = RiyoSpacing.xxs))
            } else if (groups.isNotEmpty() || circleHits.isNotEmpty()) {
                PeopleSearchResultsLine()
            } else {
                PeopleNoMatch { clear() }
            }
            groups.forEach { g -> PeopleLetterGroup(g, labelsOf, onOpen, if (searching) query else "") }
            if (circleHits.isNotEmpty()) CircleSearchResults(circleHits, query, circleMembers, onOpenCircle)
        }
    }
}

/**
 * Look 2 (OC-23 (a); R04, screens1.py:180): the one Add someone entry, a card row: a 24 dp Lucide "+" in Rio's accent (aqua) and
 * the approved words; no chevron. It retires N-03's top-bar "+" and its foot button; it is read by its words.
 */
@Composable
private fun AddSomeoneRow(onAddSomeone: () -> Unit) {
    val c = RiyoTheme.colors
    val m = com.riyo.app.ui.theme.RiyoDomainLook.metrics ?: com.riyo.app.ui.theme.RiyoDomainMetrics.RIO
    Row(Modifier.padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter, vertical = RiyoSpacing.xs).fillMaxWidth()
        .riyoDomainCard(m, c.surface, c.divider, c.isDark).clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onAddSomeone)
        .heightIn(min = m.rowMinHeight).padding(horizontal = m.rowPadHorizontal, vertical = m.rowPadVertical),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(com.riyo.app.ui.design.RiyoLucide.Plus, null, Modifier.size(24.dp), tint = c.aqua)
        Spacer(Modifier.width(12.dp))
        Text(RioPeopleWords.ADD_SOMEONE, style = m.rowTitle, color = c.textPrimary)
    }
}

/** A letter heading (A-23) and its card of rows. [query]: what search marks in each row (N-01); blank marks nothing. */
@Composable
private fun PeopleLetterGroup(g: LetterGroup, labelsOf: (Person) -> List<String>, onOpen: (Long) -> Unit, query: String) {
    val c = RiyoTheme.colors
    Text(g.letter, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, color = c.textSecondary, letterSpacing = 1.sp,
        modifier = Modifier.padding(start = com.riyo.app.ui.theme.RiyoDomainLook.gutter, end = com.riyo.app.ui.theme.RiyoDomainLook.gutter, top = RiyoSpacing.m, bottom = RiyoSpacing.xxs).semantics { heading() })
    // Look 2 (R-07, E-07): 16 dp cards with a divider edge; the row divider from 62 to 14.
    Column(Modifier.padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.surface)
        .border(1.dp, c.divider, RoundedCornerShape(16.dp))) {
        g.people.forEachIndexed { i, p ->
            if (i > 0) Box(Modifier.padding(start = 62.dp, end = 14.dp).fillMaxWidth().height(1.dp).background(c.divider))
            PeopleRow(p, labelsOf(p), onOpen, query)
        }
    }
}

/**
 * One person: their initial (today's person colours), the name, and their labels in the order added (none: the name only,
 * D-15 a). Read by A-004 only; a tap opens their page. N-01: the part matching [query] is bold and underlined.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeopleRow(p: Person, labels: List<String>, onOpen: (Long) -> Unit, query: String) {
    val c = RiyoTheme.colors
    Box(Modifier.testTag(personRowTag(p.id)).clearAndSetSemantics { contentDescription = personRowSpoken(p.name, labels); onClick { onOpen(p.id); true } }) {
        // Look 2 (R-08): min 56, 10 x 14, a 42 dp disc, an 18 dp chevron in Rio's chevron colour.
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onOpen(p.id) }.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(personLight), contentAlignment = Alignment.Center) {
                Text(p.initial, style = MaterialTheme.typography.titleSmall, color = Color(0xFF1B2433))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(RioSearch.marked(p.name, query), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.textPrimary)
                if (labels.isNotEmpty()) FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    labels.forEach { LabelPill(RioSearch.marked(it, query)) }
                }
            }
            Icon(com.riyo.app.ui.design.RiyoLucide.ChevronRight, null, Modifier.size(18.dp), tint = com.riyo.app.ui.theme.RiyoDomainLook.colors?.chevron ?: c.textMuted)
        }
    }
}

/** One label, as drawn on N03-1 and N03-7: a soft pill with the user's own words. */
@Composable
private fun LabelPill(text: String) = LabelPill(AnnotatedString(text))

/** The same pill with a search match marked (N-01). */
@Composable
private fun LabelPill(text: AnnotatedString) {
    val c = RiyoTheme.colors
    // Look 2 (OC-25 (a)): Rio's pill; TODAY (composed alone, outside a Look 1 route) keeps today's.
    val rio = com.riyo.app.ui.theme.RiyoDomainLook.metrics != null
    Box(Modifier.heightIn(min = 26.dp).clip(CircleShape).background(if (!rio) c.surfaceMuted else if (c.isDark) c.sandContainer else c.aquaContainer)
        .padding(horizontal = 10.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
        Text(text, style = if (rio) LABEL_PILL else MaterialTheme.typography.labelMedium, color = if (rio) c.primary else c.textPrimary)
    }
}

/**
 * Rio N-03, Add someone (N03-4 to N03-10, D-14 a): steps, opened from People. Nothing is saved until "Add {name}"; then
 * People comes back with their page open (D-12 a). "Open {name}'s page" goes back the same way, with no message.
 */
@Composable
fun AddSomeoneScreen(nav: Nav) {
    val vm: PeopleViewModel = viewModel(factory = RiyoViewModels.RioPeople)
    val ui by vm.ui.collectAsStateWithLifecycle()
    AddSomeoneContent(ui.loaded, ui.people, ui.today,
        onClose = { nav.back() },
        onOpenExisting = { id -> RioPeopleHandOff.open.value = RioPeopleOpen(id, added = false); nav.back() },
        onAdd = { name, labels, day -> vm.addSomeone(name, labels, day) { id -> RioPeopleHandOff.open.value = RioPeopleOpen(id, added = true); nav.back() } })
}

private val draftSaver = listSaver<MutableState<List<String>>, String>(save = { it.value }, restore = { mutableStateOf(it) })

/**
 * The four steps as drawn. Step 1: the name (and, on Next, the same-name notice when someone who is not hidden has it, D-08 a
 * with a2). Step 2: up to 3 labels in the built form. Step 3: a day, typed in words (D-09 a) and read back. Step 4: the check
 * card. The top bar is as drawn (N03-4 to N03-10): the back arrow on the left, the title, the close "x" on the right. The back
 * arrow, the "x" or the phone's Back after anything was typed asks first (N03-10); with nothing typed it just closes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddSomeoneContent(loaded: Boolean, people: List<Person>, today: LocalDate, onClose: () -> Unit, onOpenExisting: (Long) -> Unit,
                               onAdd: (name: String, labels: List<String>, day: MomentParser.Parsed?) -> Unit) {
    val c = RiyoTheme.colors
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var step by rememberSaveable { mutableIntStateOf(1) }
    var name by rememberSaveable { mutableStateOf("") }
    var sameAsked by rememberSaveable { mutableStateOf(false) }
    var labels by rememberSaveable(saver = draftSaver) { mutableStateOf(emptyList<String>()) }
    var addText by rememberSaveable { mutableStateOf("") }
    var dayText by rememberSaveable { mutableStateOf("") }
    var leaving by rememberSaveable { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    val clean = PersonNames.clean(name)
    val same = if (sameAsked) RioPeople.sameName(people, name) else null
    val dayRead = remember(dayText, clean, today) { if (dayText.isBlank()) null else MomentParser.parse("$clean's $dayText", today) }
    val day = dayRead as? MomentParser.Parsed
    val typedAnything = name.isNotBlank() || labels.isNotEmpty() || addText.isNotBlank() || dayText.isNotBlank()
    fun close() { if (typedAnything) leaving = true else onClose() }
    androidx.activity.compose.BackHandler(onBack = { close() })

    Column(Modifier.fillMaxSize().background(c.background).verticalScroll(rememberScrollState())
        .padding(top = top + RiyoSpacing.xxs, bottom = RiyoSpacing.xxl).navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = RiyoSpacing.xxs), verticalAlignment = Alignment.CenterVertically) {
            RiyoIconButton(RiyoGlyphs.Back, RioPeopleWords.BACK_SPOKEN) { close() }
            val m = com.riyo.app.ui.theme.RiyoDomainLook.metrics
            Text(RioPeopleWords.ADD_SOMEONE, style = m?.topBarTitle ?: MaterialTheme.typography.titleLarge, color = c.textPrimary,
                textAlign = if (m?.topBarCentred == true) androidx.compose.ui.text.style.TextAlign.Center else null,
                modifier = Modifier.weight(1f).padding(start = RiyoSpacing.xxs).semantics { heading() })
            RiyoIconButton(RiyoGlyphs.Close, RioPeopleWords.CLOSE_SPOKEN) { close() }
        }
        when (step) {
            1 -> {
                AddSomeoneStepLine(1)
                AddSomeoneHeading(RioPeopleWords.NAME_HEADING)
                if (same == null) AddSomeoneLine(RioPeopleWords.NAME_LINE)
                OutlinedTextField(name, { name = PersonNames.cut(it, PersonNames.MAX); sameAsked = false },
                    Modifier.fillMaxWidth().padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter).testTag(ADD_NAME_FIELD_TAG), singleLine = true,
                    label = { Text(RioPeopleWords.NAME_FIELD) }, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done))
                if (same == null) {
                    AddSomeoneLine(RioPeopleWords.NAME_CAP)
                    RiyoPrimaryButton(RioPeopleWords.NEXT, {
                        if (RioPeople.sameName(people, name) != null) sameAsked = true else step = 2
                    }, Modifier.fillMaxWidth().padding(RiyoSpacing.m), enabled = loaded && clean.isNotBlank())
                } else {
                    Column(Modifier.padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter, vertical = RiyoSpacing.s).fillMaxWidth().clip(RoundedCornerShape(20.dp))
                        .background(c.surface).padding(RiyoSpacing.m)) {
                        Text(RioPeopleWords.sameName(same.name), style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                        Text(RioPeopleWords.SAME_NAME_LINE, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                    }
                    RiyoPrimaryButton(RioPeopleWords.openPage(same.name), { onOpenExisting(same.id) }, Modifier.fillMaxWidth().padding(horizontal = RiyoSpacing.m))
                    RiyoSecondaryButton(RioPeopleWords.addAnother(clean), { sameAsked = false; step = 2 }, Modifier.fillMaxWidth().padding(RiyoSpacing.m))
                }
            }
            2 -> {
                AddSomeoneStepLine(2)
                AddSomeoneHeading("Who they are to you")
                AddSomeoneLine(RioPeopleWords.LABELS_LINE)
                AddSomeoneLabels(labels, { labels = it }, addText, { addText = it })
                AddSomeoneButtons(RioPeopleWords.SKIP, { labels = emptyList(); addText = ""; step = 3 }, RioPeopleWords.NEXT, true, {
                    // A label typed but not yet taken in with "Add" is taken in too, so nothing typed is lost without a word.
                    labels = draftLabels(labels + addText); addText = ""; step = 3
                })
            }
            3 -> {
                AddSomeoneStepLine(3)
                AddSomeoneHeading(RioPeopleWords.DAY_HEADING)
                AddSomeoneLine(RioPeopleWords.DAY_LINE)
                OutlinedTextField(dayText, { dayText = it.take(60) },
                    Modifier.fillMaxWidth().padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter).testTag(ADD_DAY_FIELD_TAG)
                        .semantics { contentDescription = RioPeopleWords.DAY_FIELD_SPOKEN }, singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done))
                // What Riyo read, before anything is saved (B-35). A day it cannot read shows nothing yet and Next stays unavailable:
                // the words for that state are not on the approved sheet, so they are listed for the owner, not used.
                if (day != null) {
                    AddSomeoneLine(addedDayLine(day), c.textPrimary)
                    if (day.kind == MomentKind.BIRTHDAY) AddSomeoneLine(RioPeopleWords.DAY_BIRTHDAY)
                }
                AddSomeoneButtons(RioPeopleWords.SKIP, { dayText = ""; step = 4 }, RioPeopleWords.NEXT, dayText.isBlank() || day != null, { step = 4 })
            }
            else -> {
                AddSomeoneHeading(RioPeopleWords.check(clean))
                Column(Modifier.padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter, vertical = RiyoSpacing.s).fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(c.surface).padding(RiyoSpacing.m), verticalArrangement = Arrangement.spacedBy(RiyoSpacing.s)) {
                    CheckRow(RioPeopleWords.NAME_FIELD) { Text(clean, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary) }
                    if (labels.isNotEmpty()) CheckRow(RioPeopleWords.CHECK_LABELS) { CheckLabels(labels) }
                    if (day != null) CheckRow(RioPeopleWords.CHECK_DAY) { Text(addedDayLine(day), style = MaterialTheme.typography.bodyLarge, color = c.textPrimary) }
                }
                AddSomeoneLine(RioPeopleWords.CHECK_LINE)
                AddSomeoneButtons(RioPeopleWords.BACK, { step = 3 }, RioPeopleWords.add(clean), !adding, {
                    adding = true
                    onAdd(clean, labels, day)
                })
            }
        }
    }
    // Look 2 (plan R5 C-28; E-24): the frame; "Leave" deletes no stored data, so it is not drawn destructive.
    if (leaving) com.riyo.app.ui.design.RiyoDialogTheme { androidx.compose.material3.AlertDialog(
        onDismissRequest = { leaving = false },
        shape = com.riyo.app.ui.design.RiyoDialogShape,
        modifier = Modifier.semantics { paneTitle = RioPeopleWords.leave(clean) }.riyoDialogEdge(),
        title = { Text(RioPeopleWords.leave(clean)) },
        text = { Text(RioPeopleWords.LEAVE_LINE) },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { leaving = false; onClose() }) { Text(RioPeopleWords.LEAVE) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { leaving = false }) { Text(RioPeopleWords.KEEP_GOING) } },
    ) }
}

/** What Riyo read from the typed day: the shipped "{Kind} · {date line}" of a person page (B-35). */
private fun addedDayLine(d: MomentParser.Parsed): String =
    "${d.kind.label} · ${dateText(LifeMoment(kind = d.kind, month = d.month, day = d.day, year = d.year, recurring = d.recurring))}"

@Composable
private fun AddSomeoneHeading(text: String) {
    Text(text, style = MaterialTheme.typography.headlineSmall, color = RiyoTheme.colors.textPrimary,
        modifier = Modifier.padding(start = com.riyo.app.ui.theme.RiyoDomainLook.gutter, end = com.riyo.app.ui.theme.RiyoDomainLook.gutter, top = RiyoSpacing.m, bottom = RiyoSpacing.xxs).semantics { heading() })
}

@Composable
private fun AddSomeoneLine(text: String, color: Color = RiyoTheme.colors.textSecondary) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = Modifier.padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter, vertical = RiyoSpacing.xxs))
}

/** The two buttons at the foot of a step: the quieter one first, as drawn. */
@Composable
private fun AddSomeoneButtons(first: String, onFirst: () -> Unit, second: String, secondEnabled: Boolean, onSecond: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(RiyoSpacing.m), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        RiyoSecondaryButton(first, onFirst, Modifier.weight(1f))
        RiyoPrimaryButton(second, onSecond, Modifier.weight(1f), enabled = secondEnabled)
    }
}

@Composable
private fun CheckRow(title: String, value: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = RiyoTheme.colors.textSecondary)
        value()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CheckLabels(labels: List<String>) {
    FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEach { LabelPill(it) }
    }
}

/**
 * Step 2 (N03-5): the built up-to-3 form of a person page, in the draft. Each label sits in a field labelled "Who they are to
 * you" (read A-021) with "Remove" under it (read A-022); while fewer than 3, the add field ("Who they are to you", then "Add
 * another label"), the shipped presets while it is blank (suggestions only, never pre-selected) and "Add" once something is
 * typed. Every field asks the keyboard not to learn, and the screen says so under them (signed B (7)). Nothing is saved here.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddSomeoneLabels(labels: List<String>, onLabels: (List<String>) -> Unit, addText: String, onAddText: (String) -> Unit) {
    val c = RiyoTheme.colors
    NoKeyboardLearning {
        Column(Modifier.fillMaxWidth().padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter), verticalArrangement = Arrangement.spacedBy(RiyoSpacing.xxs)) {
            labels.forEachIndexed { i, text ->
                OutlinedTextField(text, { v -> onLabels(labels.toMutableList().also { it[i] = PersonNames.cut(v, com.riyo.app.domain.rio.RelationshipLabels.MAX) }) },
                    Modifier.fillMaxWidth().testTag(draftLabelFieldTag(i)).semantics { contentDescription = draftLabelSpoken(text) }, singleLine = true,
                    label = { Text("Who they are to you") }, placeholder = { Text("Dad, Best Friend, Mentor…") })
                val drop = { onLabels(labels.filterIndexed { j, _ -> j != i }) }
                Box(Modifier.clearAndSetSemantics { contentDescription = removeLabelSpoken(text); onClick { drop(); true } }) {
                    RiyoTertiaryButton(RioLabelWords.REMOVE, drop)
                }
            }
            if (labels.size < com.riyo.app.domain.rio.RelationshipLabels.MAX_LABELS) {
                OutlinedTextField(addText, { onAddText(PersonNames.cut(it, com.riyo.app.domain.rio.RelationshipLabels.MAX)) },
                    Modifier.fillMaxWidth().testTag(DRAFT_ADD_LABEL_FIELD_TAG), singleLine = true,
                    label = { Text(if (labels.isEmpty()) "Who they are to you" else RioLabelWords.ADD_ANOTHER) }, placeholder = { Text("Dad, Best Friend, Mentor…") })
                if (addText.isBlank()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        com.riyo.app.domain.rio.RelationshipLabels.presets.forEach { s -> RiyoChip(s, false, onClick = { onAddText(s) }) }
                    }
                } else {
                    // A refused label (blank after the rule, or one already in the list: owner MQ-3) changes nothing and says nothing.
                    RiyoTertiaryButton(RioPeopleWords.ADD, { com.riyo.app.domain.rio.RelationshipLabels.added(labels, addText)?.let { onLabels(it); onAddText("") } })
                }
            }
        }
    }
    Text(RioLabelWords.KEYBOARD, style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter, vertical = RiyoSpacing.xxs))
    Text(RioLabelWords.CAP, style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter))
}

/** Look 2 (OC-25 (a)): the label pill's words, 11.5 / 700. */
private val LABEL_PILL = androidx.compose.ui.text.TextStyle(fontFamily = com.riyo.app.ui.theme.Manrope, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
