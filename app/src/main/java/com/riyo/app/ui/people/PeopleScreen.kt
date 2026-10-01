package com.riyo.app.ui.people

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import com.riyo.app.domain.people.Circle
import com.riyo.app.domain.people.LifeMoment
import com.riyo.app.domain.people.LifeMoments
import com.riyo.app.domain.people.MomentCalendar
import com.riyo.app.domain.people.MomentCandidate
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.MomentParser
import com.riyo.app.domain.people.MomentView
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.people.PersonCandidate
import com.riyo.app.domain.people.PersonPrivacy
import com.riyo.app.domain.people.Relationship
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
import com.riyo.app.ui.design.reducedMotion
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

/** Each circle of life has its own light in the constellation. */
fun circleLight(c: Circle): Color = when (c) {
    Circle.FAMILY -> Color(0xFFFFB38A)
    Circle.FRIENDS -> Color(0xFF8FF0DE)
    Circle.WORK -> Color(0xFF9FB8FF)
    Circle.OTHERS -> Color(0xFFE8D9B5)
}

private val dayMonth = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)

fun dateText(m: LifeMoment): String {
    val d = runCatching { LocalDate.of(m.year ?: 2000, m.month, m.day).format(dayMonth) }.getOrDefault("${m.day}/${m.month}")
    return d + (m.year?.let { " $it" } ?: "") + if (m.recurring) " · every year" else ""
}

/**
 * Life 4A: People in your life. Not a contact list: a constellation of the people the user said
 * matter, the year of moments ahead, what Riyo found (to confirm with one tap), and "Tell Riyo".
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PeopleScreen(nav: Nav) {
    val vm: PeopleViewModel = viewModel(factory = RiyoViewModels.Factory)
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = RiyoTheme.colors
    val context = LocalContext.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val snackbar = rememberSnackbar()
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf<Long?>(null) }
    fun say(msg: String, undo: (() -> Unit)? = null) = scope.launch {
        snackbar.currentSnackbarData?.dismiss()
        if (snackbar.showSnackbar(msg, actionLabel = if (undo != null) "Undo" else null, withDismissAction = undo != null) == SnackbarResult.ActionPerformed) undo?.invoke()
    }
    val contactsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.refreshContacts()
        if (!granted) say("Riyo won't look in Contacts. You can still tell Riyo yourself.")
    }

    Box(Modifier.fillMaxSize().background(c.background)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = RiyoSpacing.gutter, end = RiyoSpacing.gutter, top = top + RiyoSpacing.xs, bottom = RiyoSpacing.xxl),
            verticalArrangement = Arrangement.spacedBy(RiyoSpacing.m)) {
            item(key = "header") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RiyoIconButton(RiyoGlyphs.Back, "Back") { nav.back() }
                    Column(Modifier.weight(1f).padding(start = 4.dp)) {
                        Text("People in your life", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary, modifier = Modifier.semantics { heading() })
                        Text("The people and days that matter to you. Only what you told Riyo.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                    }
                }
            }
            if (!ui.loaded) { item(key = "loading") { com.riyo.app.ui.design.RiyoSkeleton(height = 340.dp) }; return@LazyColumn }
            item(key = "sky") {
                Box(Modifier.fillMaxWidth().height(340.dp).clip(RoundedCornerShape(28.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF0B1426), Color(0xFF15233A), Color(0xFF1E2A3A))))) {
                    Constellation(ui, Modifier.matchParentSize()) { open = it.id }
                    Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        listOf(Circle.FAMILY, Circle.FRIENDS, Circle.WORK).forEach { k ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(circleLight(k)))
                                Spacer(Modifier.width(5.dp))
                                Text(k.label, style = MaterialTheme.typography.labelSmall, color = Color(0xFFCFD8E6))
                            }
                        }
                    }
                }
            }
            if (ui.upcoming.isNotEmpty()) {
                item(key = "year") {
                    Column {
                        RiyoSectionHeader("The year ahead")
                        YearOfMoments(ui.upcoming, Modifier.fillMaxWidth().height(240.dp)) { v -> v.person?.let { open = it.id } }
                    }
                }
                items(ui.upcoming.filter { it.daysUntil <= 60 }.take(8), key = { "up-${it.moment.id}" }) { v ->
                    MomentRow(v) { v.person?.let { open = it.id } }
                }
            }
            // What Riyo found: to confirm with one tap, never saved on its own.
            if (!ui.contactsPermitted || ui.found.isNotEmpty() || ui.seen.isNotEmpty()) item(key = "found-header") { RiyoSectionHeader("Riyo found", count = (ui.found.size + ui.seen.size).takeIf { it > 0 }) }
            if (!ui.contactsPermitted) item(key = "contacts-invite") {
                FoundSurface {
                    Text("Birthdays you already saved", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    Text("Riyo can look for birthdays and anniversaries in your Contacts when you open this page. It keeps only the ones you confirm, and never copies numbers or email addresses.",
                        style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                    Spacer(Modifier.height(10.dp))
                    RiyoPrimaryButton("Look in Contacts", { contactsPermission.launch(Manifest.permission.READ_CONTACTS) })
                }
            }
            items(ui.found.take(6), key = { it.key }) { cand ->
                FoundMoment(cand, ui,
                    onRemember = { rel -> vm.remember(cand, rel) { undo -> say("Riyo will remember ${cand.name}'s ${cand.kind.label.lowercase()}", undo) } },
                    onNotNow = { vm.decline(cand.key) })
            }
            items(ui.seen, key = { it.key }) { cand ->
                SeenPerson(cand,
                    onPick = { rel -> vm.remember(cand, rel) { undo -> say("${cand.name} is in your ${rel.circle.label.lowercase()} now", undo) } },
                    onNotNow = { vm.decline(cand.key) })
            }
            item(key = "tell") { TellRiyo(vm, ui) { msg, undo -> say(msg, undo) } }
            // Everyone, by circle (the constellation in words, for every reader).
            if (ui.people.isNotEmpty()) {
                item(key = "everyone") { RiyoSectionHeader("Everyone", count = ui.people.size) }
                Circle.entries.forEach { k ->
                    val inCircle = ui.people.filter { it.relationship.circle == k }
                    if (inCircle.isNotEmpty()) item(key = "circle-$k") {
                        Column {
                            Text(k.label.uppercase(), style = MaterialTheme.typography.labelSmall, color = c.textMuted, letterSpacing = 1.6.sp)
                            Spacer(Modifier.height(6.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                inCircle.forEach { p -> PersonPill(p) { open = p.id } }
                            }
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }

    val person = ui.people.firstOrNull { it.id == open }
    if (person != null) ModalBottomSheet(onDismissRequest = { open = null }) {
        PersonSheet(person, ui, vm,
            onCall = { scope.launch { MomentActions.call(context, vm.phone(person), person.contactKey) } },
            onMessage = { scope.launch { MomentActions.message(context, vm.phone(person), person.contactKey) } },
            onRemoved = { undo -> open = null; say("${person.name} was removed from People", undo) },
            say = { m, u -> say(m, u) })
    }
}

// ============================================================== constellation

/**
 * The people in your life as soft lights on three orbits around you: family closest, then friends,
 * then work and everyone else. A circle of life, not a ranking. Important people carry a halo; someone
 * with a moment in the next two weeks carries a warm spark. Drifts very slowly; still with reduced motion.
 */
@Composable
fun Constellation(ui: PeopleUi, modifier: Modifier, onTap: (Person) -> Unit) {
    val still = reducedMotion()
    val t by if (still) remember { mutableStateOf(0f) } else
        rememberInfiniteTransition(label = "orbit").animateFloat(0f, 1f, infiniteRepeatable(tween(240_000, easing = LinearEasing), RepeatMode.Restart), label = "t")
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val soon = ui.upcoming.filter { it.daysUntil <= 14 }.mapNotNull { it.person?.id }.toSet()
    val placed = remember { java.util.concurrent.atomic.AtomicReference<List<Pair<Person, Offset>>>(emptyList()) }
    val desc = if (ui.people.isEmpty()) "No one yet" else "${ui.people.size} people: " + ui.people.joinToString { "${it.name}, ${it.relationship.label}" }
    Canvas(modifier.semantics { contentDescription = desc }.pointerInput(ui.people) {
        detectTapGestures { pos ->
            val hit = placed.get().minByOrNull { (_, o) -> hypot(o.x - pos.x, o.y - pos.y) }
            if (hit != null && hypot(hit.second.x - pos.x, hit.second.y - pos.y) < 34.dp.toPx()) onTap(hit.first)
        }
    }) {
        val center = Offset(size.width / 2, size.height * 0.46f)
        val unit = minOf(size.width, size.height * 1.15f)
        val radii = mapOf(Circle.FAMILY to unit * 0.17f, Circle.FRIENDS to unit * 0.29f, Circle.WORK to unit * 0.40f, Circle.OTHERS to unit * 0.40f)
        // Stars.
        val rnd = kotlin.random.Random(11)
        repeat(60) {
            val p = Offset(rnd.nextFloat() * size.width, rnd.nextFloat() * size.height)
            val tw = 0.25f + 0.35f * ((sin((t * 40f + it) * 1.3f) + 1f) / 2f)
            drawCircle(Color.White.copy(alpha = tw * (0.4f + rnd.nextFloat() * 0.6f)), radius = 0.6f + rnd.nextFloat() * 1.1f, center = p)
        }
        // Orbits.
        listOf(Circle.FAMILY, Circle.FRIENDS, Circle.WORK).forEach { k ->
            drawCircle(circleLight(k).copy(alpha = 0.16f), radius = radii.getValue(k), center = center,
                style = Stroke(width = 1.2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 9f))))
        }
        // You.
        drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE7B8).copy(alpha = 0.55f), Color.Transparent), center = center, radius = 46.dp.toPx()), radius = 46.dp.toPx(), center = center, blendMode = BlendMode.Plus)
        drawCircle(Color(0xFFFFF4DC), radius = 7.dp.toPx(), center = center)
        val you = measurer.measure("You", TextStyle(color = Color(0xFFE8E2D4), fontSize = 11.sp))
        drawText(you, topLeft = Offset(center.x - you.size.width / 2f, center.y + 12.dp.toPx()))
        if (ui.people.isEmpty()) {
            val hint = measurer.measure("The people you tell Riyo about will appear here", TextStyle(color = Color(0xFFB8C2D3), fontSize = 12.sp, textAlign = TextAlign.Center),
                constraints = androidx.compose.ui.unit.Constraints(maxWidth = (size.width * 0.8f).toInt()))
            drawText(hint, topLeft = Offset(center.x - hint.size.width / 2f, center.y + radii.getValue(Circle.WORK) - 8.dp.toPx()))
            placed.set(emptyList()); return@Canvas
        }
        val out = ArrayList<Pair<Person, Offset>>()
        ui.people.groupBy { it.relationship.circle }.forEach { (k, group) ->
            val r = radii.getValue(k)
            val phase = when (k) { Circle.FAMILY -> 0.1f; Circle.FRIENDS -> 0.37f; Circle.WORK -> 0.71f; Circle.OTHERS -> 0.95f }
            val drift = t * 2f * PI.toFloat() * (if (k == Circle.FRIENDS) -1f else 1f)
            group.sortedBy { it.id }.forEachIndexed { i, p ->
                val n = if (k == Circle.OTHERS || k == Circle.WORK) group.size + ui.people.count { it.relationship.circle == (if (k == Circle.WORK) Circle.OTHERS else Circle.WORK) } else group.size
                val slot = if (k == Circle.OTHERS) i + ui.people.count { it.relationship.circle == Circle.WORK } else i
                val a = (phase + slot / n.toFloat()) * 2f * PI.toFloat() + drift - PI.toFloat() / 2
                out += p to Offset(center.x + cos(a) * r, center.y + sin(a) * r * 0.86f)
            }
        }
        // Soft threads from you to each person: a constellation, not a chart.
        out.forEach { (p, o) -> drawLine(circleLight(p.relationship.circle).copy(alpha = 0.10f), center, o, strokeWidth = 1f) }
        out.forEach { (p, o) ->
            val light = circleLight(p.relationship.circle)
            val rr = (if (p.important) 17.dp else 14.dp).toPx()
            drawCircle(Brush.radialGradient(listOf(light.copy(alpha = if (p.important) 0.55f else 0.35f), Color.Transparent), center = o, radius = rr * 2.6f), radius = rr * 2.6f, center = o, blendMode = BlendMode.Plus)
            if (p.important) drawCircle(light.copy(alpha = 0.6f), radius = rr + 4.dp.toPx(), center = o, style = Stroke(width = 1.4f))
            drawCircle(Brush.radialGradient(listOf(Color.White, light, light.copy(alpha = 0.85f)), center = Offset(o.x - rr * 0.3f, o.y - rr * 0.3f), radius = rr * 1.4f), radius = rr, center = o)
            val ini = measurer.measure(p.initial, TextStyle(color = Color(0xFF1B2433), fontSize = 13.sp, fontWeight = FontWeight.SemiBold))
            drawText(ini, topLeft = Offset(o.x - ini.size.width / 2f, o.y - ini.size.height / 2f))
            val name = measurer.measure(p.name.take(14), TextStyle(color = Color(0xFFDCE3EE), fontSize = 11.sp))
            drawText(name, topLeft = Offset(o.x - name.size.width / 2f, o.y + rr + 3.dp.toPx()))
            if (p.id in soon) {
                // A warm four-point spark: a moment is near.
                val s = Offset(o.x + rr * 0.85f, o.y - rr * 0.85f); val k = 6.dp.toPx() * (0.85f + 0.15f * sin(t * 600f))
                val star = Path().apply { moveTo(s.x, s.y - k); lineTo(s.x + k * 0.25f, s.y - k * 0.25f); lineTo(s.x + k, s.y); lineTo(s.x + k * 0.25f, s.y + k * 0.25f)
                    lineTo(s.x, s.y + k); lineTo(s.x - k * 0.25f, s.y + k * 0.25f); lineTo(s.x - k, s.y); lineTo(s.x - k * 0.25f, s.y - k * 0.25f); close() }
                drawCircle(Brush.radialGradient(listOf(Color(0xFFF5A451).copy(alpha = 0.7f), Color.Transparent), center = s, radius = k * 2.2f), radius = k * 2.2f, center = s, blendMode = BlendMode.Plus)
                drawPath(star, Color(0xFFFFE2A8))
            }
        }
        placed.set(out)
    }
}

// ============================================================== the year of moments

/**
 * The year ahead as a ring (the Life Tree's growth-ring language): today at the top, the months
 * going round, each remembered moment a bead of its own light. The next one is named in the middle.
 */
@Composable
fun YearOfMoments(upcoming: List<MomentView>, modifier: Modifier, onTap: (MomentView) -> Unit) {
    val c = RiyoTheme.colors
    val measurer = rememberTextMeasurer()
    val beads = remember { java.util.concurrent.atomic.AtomicReference<List<Pair<MomentView, Offset>>>(emptyList()) }
    val next = upcoming.firstOrNull()
    Canvas(modifier.semantics { contentDescription = "The year ahead: ${upcoming.size} moments. Next: ${next?.let { "${it.title}, ${it.what}, ${it.whenText}" } ?: "none"}" }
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
            Text(listOfNotNull(v.what, v.years).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = c.textMuted)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoundMoment(cand: MomentCandidate, ui: PeopleUi, onRemember: (Relationship) -> Unit, onNotNow: () -> Unit) {
    val c = RiyoTheme.colors
    val existing = ui.people.firstOrNull { it.id == cand.personId }
    var rel by rememberSaveable(cand.key) { mutableStateOf(existing?.relationship ?: MomentParser.suggestRelationship(cand.name)) }
    val date = runCatching { LocalDate.of(2000, cand.month, cand.day).format(dayMonth) }.getOrDefault("")
    FoundSurface {
        Text("Riyo found ${if (cand.kind == MomentKind.BIRTHDAY) "a birthday" else "an anniversary"} for ${cand.name}", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
        Text("$date${cand.year?.let { " $it" } ?: ""} · from your Contacts", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        Spacer(Modifier.height(8.dp))
        if (existing == null) {
            Text("Who is ${cand.name} to you?", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            Spacer(Modifier.height(6.dp))
            RelationshipChips(rel) { rel = it }
            Spacer(Modifier.height(8.dp))
        }
        Text("Remember this every year?", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            RiyoPrimaryButton("Remember", { onRemember(rel ?: Relationship.OTHER) }, enabled = existing != null || rel != null)
            Spacer(Modifier.width(8.dp))
            RiyoTertiaryButton("Not now", onNotNow)
        }
    }
}

@Composable
private fun SeenPerson(cand: PersonCandidate, onPick: (Relationship) -> Unit, onNotNow: () -> Unit) {
    val c = RiyoTheme.colors
    FoundSurface {
        Text("You hear from ${cand.name} often", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
        Text("On ${cand.days} of the last 30 days, in ${cand.appName}. Is ${cand.name} someone in your life?", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        Spacer(Modifier.height(8.dp))
        RelationshipChips(null) { onPick(it) }
        TextButton(onClick = onNotNow) { Text("Not now", color = c.textMuted) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RelationshipChips(selected: Relationship?, onPick: (Relationship) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Relationship.choices.forEach { r -> RiyoChip(r.label, selected == r, onClick = { onPick(r) }) }
    }
}

// ============================================================== tell Riyo

@Composable
private fun TellRiyo(vm: PeopleViewModel, ui: PeopleUi, say: (String, (() -> Unit)?) -> Unit) {
    val c = RiyoTheme.colors
    var text by rememberSaveable { mutableStateOf("") }
    val result = remember(text) { if (text.isBlank()) null else vm.preview(text) }
    val parsed = result as? MomentParser.Parsed
    val known = parsed?.person?.let { name -> ui.people.firstOrNull { it.name.equals(name, true) } }
    var rel by remember(parsed?.person) { mutableStateOf(parsed?.person?.let { MomentParser.suggestRelationship(it) }) }
    fun save() {
        val p = parsed ?: return
        vm.remember(p, known?.relationship ?: rel ?: Relationship.OTHER) { undo ->
            text = ""
            say("Riyo will remember ${p.person?.let { "$it's ${p.kind.label.lowercase()}" } ?: (p.title ?: p.kind.label)}", undo)
        }
    }
    FoundSurface {
        Text("Tell Riyo", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
        Text("A birthday, an anniversary, a day that matters. In your own words.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(text, { text = it.take(120) }, Modifier.fillMaxWidth(), placeholder = { Text("Mom's birthday is November 14") }, singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (parsed != null && (known != null || parsed.person == null || rel != null)) save() }))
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
                        if (result.person != null && known == null) {
                            Spacer(Modifier.height(8.dp))
                            Text("Who is ${result.person} to you?", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                            Spacer(Modifier.height(6.dp))
                            RelationshipChips(rel) { rel = it }
                        }
                        Spacer(Modifier.height(10.dp))
                        RiyoPrimaryButton("Remember", ::save, enabled = known != null || result.person == null || rel != null)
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
        Box(Modifier.size(26.dp).clip(CircleShape).background(circleLight(p.relationship.circle)), contentAlignment = Alignment.Center) {
            Text(p.initial, style = MaterialTheme.typography.labelMedium, color = Color(0xFF1B2433))
        }
        Spacer(Modifier.width(8.dp))
        Text(p.name, style = MaterialTheme.typography.labelLarge, color = c.textPrimary)
    }
}

// ============================================================== one person

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PersonSheet(p: Person, ui: PeopleUi, vm: PeopleViewModel, onCall: () -> Unit, onMessage: () -> Unit, onRemoved: (() -> Unit) -> Unit,
                        say: (String, (() -> Unit)?) -> Unit) {
    val c = RiyoTheme.colors
    val theirs = ui.moments.filter { it.personId == p.id }
    var add by rememberSaveable(p.id) { mutableStateOf("") }
    var note by rememberSaveable(p.id) { mutableStateOf(p.note ?: "") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri -> if (uri != null) vm.link(p, uri) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = RiyoSpacing.gutter).padding(bottom = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        val light = circleLight(p.relationship.circle)
        Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                drawCircle(Brush.radialGradient(listOf(light.copy(alpha = 0.6f), Color.Transparent)), radius = size.minDimension / 2)
                drawCircle(Brush.radialGradient(listOf(Color.White, light), center = Offset(size.width * 0.4f, size.height * 0.4f), radius = size.minDimension * 0.4f), radius = size.minDimension * 0.3f)
            }
            Text(p.initial, style = MaterialTheme.typography.titleLarge, color = Color(0xFF1B2433))
        }
        Text(p.name, style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
        Text(p.relationship.label + if (p.important) " · someone important to you" else "", style = MaterialTheme.typography.bodyMedium, color = c.textMuted)
        ui.heard[p.id]?.let { Text("You heard from ${p.name} on $it of the last 14 days", style = MaterialTheme.typography.bodySmall, color = c.textSecondary) }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (p.contactKey != null) { MomentPill("Call", c.teal, c.textPrimary, onCall); MomentPill("Message", c.teal, c.textPrimary, onMessage) }
            else MomentPill("Link to a contact", c.teal, c.textPrimary) { pick.launch(null) }
        }
        Spacer(Modifier.height(16.dp))
        Column(Modifier.fillMaxWidth()) {
            Text("WHO THEY ARE TO YOU", style = MaterialTheme.typography.labelSmall, color = c.textMuted, letterSpacing = 1.6.sp)
            Spacer(Modifier.height(6.dp))
            RelationshipChips(p.relationship) { vm.update(p.copy(relationship = it)) }
            ToggleLine("Someone important to me", "Only you decide this. Riyo never guesses it.", p.important) { vm.update(p.copy(important = it)) }
            ToggleLine("Discreet on Home", "Home shows “${p.relationship.label}” instead of the name.", p.privacy == PersonPrivacy.DISCREET) {
                vm.update(p.copy(privacy = if (it) PersonPrivacy.DISCREET else PersonPrivacy.NORMAL))
            }
            Spacer(Modifier.height(14.dp))
            Text("MOMENTS", style = MaterialTheme.typography.labelSmall, color = c.textMuted, letterSpacing = 1.6.sp)
            theirs.sortedBy { MomentCalendar.daysUntil(it, ui.today) ?: Long.MAX_VALUE }.forEach { m ->
                val v = LifeMoments.view(m, p, ui.today, discreet = false)
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(momentAccent(v?.tone ?: com.riyo.app.domain.people.MomentTone.PLAN)))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.kind.label + (MomentCalendar.ageOn(m, v?.date ?: ui.today)?.let { " · turns $it" } ?: "") + (v?.years?.let { " · $it" } ?: ""),
                            style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                        Text(dateText(m) + (v?.let { " · ${it.whenText.lowercase()}" } ?: " · passed"), style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                    }
                    Switch(m.remind, { vm.setRemind(m, it) }, Modifier.semantics { contentDescription = "Remind me on the day" })
                    RiyoIconButton(RiyoGlyphs.Delete, "Remove this moment") { vm.deleteMoment(m) { undo -> say("Moment removed", undo) } }
                }
            }
            if (theirs.isEmpty()) Text("No moments yet.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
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
            Spacer(Modifier.height(14.dp))
            Text("A NOTE ONLY YOU SEE", style = MaterialTheme.typography.labelSmall, color = c.textMuted, letterSpacing = 1.6.sp)
            OutlinedTextField(note, { note = it.take(280) }, Modifier.fillMaxWidth(), placeholder = { Text("Likes jasmine tea") }, minLines = 2)
            if (note != (p.note ?: "")) RiyoTertiaryButton("Save note", { vm.update(p.copy(note = note)) })
            Spacer(Modifier.height(16.dp))
            Text(listOf("Remembered because ${when (p.source) {
                com.riyo.app.domain.people.MemorySource.USER -> "you told Riyo"
                com.riyo.app.domain.people.MemorySource.CONTACTS -> "you confirmed it from Contacts"
                com.riyo.app.domain.people.MemorySource.SEEN -> "you confirmed someone you hear from"
            }}.", if (p.contactKey != null) "Linked to a contact (no number is stored)." else null).filterNotNull().joinToString(" "),
                style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            RiyoTertiaryButton("Remove ${p.name} from People", { vm.delete(p) { undo -> onRemoved(undo) } })
        }
    }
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
