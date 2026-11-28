package com.riyo.app.ui.people

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.people.PersonPrivacy
import com.riyo.app.ui.Nav
import com.riyo.app.ui.PeopleUi
import com.riyo.app.ui.PeopleViewModel
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.design.RiyoChip
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIconButton
import com.riyo.app.ui.design.RiyoPrimaryButton
import com.riyo.app.ui.design.RiyoSectionHeader
import com.riyo.app.ui.design.RiyoTertiaryButton
import com.riyo.app.ui.screens.rememberSnackbar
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

/** One calm light for everyone: no circles, no ranks, no halo (RIO contract v2.0; ruling C7). */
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

    Box(Modifier.fillMaxSize().background(c.background)) {
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(start = RiyoSpacing.gutter, end = RiyoSpacing.gutter, top = top + RiyoSpacing.xs, bottom = RiyoSpacing.xxl),
            verticalArrangement = Arrangement.spacedBy(RiyoSpacing.m)) {
            item(key = "header") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!asTab) RiyoIconButton(RiyoGlyphs.Back, "Back") { nav.back() }
                    Column(Modifier.weight(1f).padding(start = if (asTab) 0.dp else 4.dp)) {
                        Text("People in your life", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary, modifier = Modifier.semantics { heading() })
                        Text("The people and days that matter to you. Only what you told Riyo.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                    }
                    // 0.56.1: the Rio tab carries the Riyo glyph like the other tabs (opens the Centre).
                    if (asTab) com.riyo.app.ui.screens.RiyoGlyphButton(false) { nav.to(com.riyo.app.ui.Routes.CENTRE) }
                }
            }
            if (!ui.loaded) { item(key = "loading") { com.riyo.app.ui.design.RiyoSkeleton(height = 240.dp) }; return@LazyColumn }
            if (ui.upcoming.isNotEmpty()) {
                item(key = "year") {
                    Column {
                        // Rio N-02 (D-01 c): "See all" opens Birthdays and dates.
                        RiyoSectionHeader("The year ahead", trailing = { SeeAllDatesLink { nav.to(com.riyo.app.ui.Routes.RIO_DATES) } })
                        YearOfMoments(ui.upcoming, Modifier.fillMaxWidth().height(240.dp)) { v -> v.person?.let { open = it.id } }
                    }
                }
                items(ui.upcoming.filter { it.daysUntil <= 60 }.take(8), key = { "up-${it.moment.id}" }) { v ->
                    MomentRow(v) { v.person?.let { open = it.id } }
                }
            }
            // RIO Rituals AN-2: absent unless something you chose to remember comes round in the next 7 days (and it is on).
            if (comingUpList(ui).isNotEmpty()) item(key = "coming-up") { ComingUp(ui) { open = it.id } }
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
                item(key = "everyone") { RiyoSectionHeader("Everyone") }   // OD-07 a: no counts on Rio screens
                item(key = "everyone-list") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        everyone.forEach { p -> PersonPill(p) { open = p.id } }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }

    val person = ui.people.firstOrNull { it.id == open }
    // Ruling C3: Call / Message open the phone picker; no contact link or number is kept.
    val reach = rememberReach()
    if (person != null) ModalBottomSheet(onDismissRequest = { open = null }) {
        PersonSheet(person, ui, vm,
            onCall = { reach(Reach.CALL) },
            onMessage = { reach(Reach.MESSAGE) },
            onRemoved = { open = null; say("${person.name} was removed from People") },
            say = { m, u -> say(m, u) })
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
            val light = momentAccent(v.tone)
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
        Box(Modifier.size(10.dp).clip(CircleShape).background(momentAccent(v.tone)))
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

@Composable
private fun PersonPill(p: Person, onClick: () -> Unit) {
    val c = RiyoTheme.colors
    Row(Modifier.clip(CircleShape).background(c.surface).clickable(onClick = onClick).padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(26.dp).clip(CircleShape).background(personLight), contentAlignment = Alignment.Center) {
            Text(p.initial, style = MaterialTheme.typography.labelMedium, color = Color(0xFF1B2433))
        }
        Spacer(Modifier.width(8.dp))
        Text(p.name, style = MaterialTheme.typography.labelLarge, color = c.textPrimary)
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
                        say: (String, (() -> Unit)?) -> Unit) {
    val c = RiyoTheme.colors
    val theirs = ui.moments.filter { it.personId == p.id }
    val ctx = ui.context[p.uid]
    var add by rememberSaveable(p.id) { mutableStateOf("") }
    var confirmDelete by remember(p.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = RiyoSpacing.gutter).padding(bottom = 28.dp),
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
            IntentionsSection(p, ui, vm)
            Spacer(Modifier.height(14.dp))
            RitualsSection(p, ui, vm)
            Spacer(Modifier.height(14.dp))
            // ---- Lio: the dates you remember for them
            Text("DAYS YOU REMEMBER", style = MaterialTheme.typography.labelSmall, color = c.textMuted, letterSpacing = 1.6.sp)
            theirs.sortedBy { MomentCalendar.daysUntil(it, ui.today) ?: Long.MAX_VALUE }.forEach { m ->
                val v = LifeMoments.view(m, p, ui.today, discreet = false)
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(momentAccent(v?.tone ?: com.riyo.app.domain.people.MomentTone.PLAN)))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        // R-10 a, OD-10 a: no age and no duration is shown, for anyone (the stored year is kept).
                        Text(m.kind.label,
                            style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                        Text(dateText(m) + (v?.let { " · ${it.whenText.lowercase()}" } ?: " · passed"), style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                    }
                    Switch(m.remind, { vm.setRemind(m, it) }, Modifier.semantics { contentDescription = "Remind me on the day" })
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
    if (confirmDelete) androidx.compose.material3.AlertDialog(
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
        Switch(checked, onChange)
    }
}
