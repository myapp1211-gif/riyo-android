package com.riyo.app.ui.people

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.MomentView
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RioDatesViewModel
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.Routes
import com.riyo.app.ui.design.MomentGlyphs
import com.riyo.app.ui.design.RiyoChip
import com.riyo.app.ui.design.RiyoEmptyState
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIconButton
import com.riyo.app.ui.design.RiyoSecondaryButton
import com.riyo.app.ui.design.RiyoSkeleton
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme

/** Test tags (no words). */
internal const val DATES_LIST_TAG = "rio-dates-list"
internal fun dateRowTag(key: String) = "rio-date-$key"

/**
 * Rio N-02, Birthdays and dates (designs N02-1 to N02-4): an inner page opened from "See all" on "The year ahead" (D-01 c).
 * It reads the Rio tab's days through [RioDatesViewModel] (the Rio tab's one read point, so hidden people's days are left
 * out and nothing is said about them, D-07 a). A row with a person opens their page; a day linked to no one is not a button.
 */
@Composable
fun BirthdaysAndDatesScreen(nav: Nav) {
    val vm: RioDatesViewModel = viewModel(factory = RiyoViewModels.Factory)
    val ui by vm.ui.collectAsStateWithLifecycle()
    BirthdaysAndDatesContent(ui.loaded, ui.upcoming,
        onBack = { nav.back() },
        onOpen = { id -> nav.to(Routes.person(id)) },
        onAddADay = { RioAddADay.asked.value = true; nav.back() })
}

@Composable
internal fun BirthdaysAndDatesContent(loaded: Boolean, upcoming: List<MomentView>, onBack: () -> Unit, onOpen: (Long) -> Unit, onAddADay: () -> Unit) {
    val c = RiyoTheme.colors
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var filter by rememberSaveable { mutableStateOf(DatesFilter.ALL) }
    val months = remember(upcoming, filter) { RioDates.months(upcoming, filter) }
    // A plain scrolling column: no collection size is exposed to screen readers (ACCESSIBILITY_R2 section 1, SH-4 (9)).
    Column(Modifier.fillMaxSize().background(c.background).verticalScroll(rememberScrollState()).testTag(DATES_LIST_TAG)
        .padding(top = top + RiyoSpacing.xxs, bottom = RiyoSpacing.xxl).navigationBarsPadding()) {
        // Look 2 (plan R5 C-20; E-08): Rio's one-row top bar, the title centred 19 / 800, the back bare (C-1b).
        val m = com.riyo.app.ui.theme.RiyoDomainLook.metrics
        Row(Modifier.fillMaxWidth().heightIn(min = m?.topBarMinHeight ?: 56.dp).padding(horizontal = RiyoSpacing.xxs), verticalAlignment = Alignment.CenterVertically) {
            RiyoIconButton(RiyoGlyphs.Back, "Back") { onBack() }
            Text(RioDatesWords.TITLE, style = m?.topBarTitle ?: MaterialTheme.typography.titleLarge, color = c.textPrimary,
                textAlign = if (m?.topBarCentred == true) androidx.compose.ui.text.style.TextAlign.Center else null,
                modifier = (if (m != null) Modifier.weight(1f) else Modifier).padding(start = RiyoSpacing.xxs).semantics { heading() })
            if (m != null) Spacer(Modifier.width(m.topBarIconBox))
        }
        if (!loaded) {
            RiyoSkeleton(Modifier.padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter), height = 240.dp)
            return@Column
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter, vertical = RiyoSpacing.xs)
            // No selectableGroup: it would give screen readers a collection size ("4 items"); the group is named "Show" only.
            .semantics { contentDescription = RioDatesWords.CHIPS_SPOKEN },
            horizontalArrangement = Arrangement.spacedBy(RiyoSpacing.xs)) {
            DatesFilter.entries.forEach { f ->
                val on = f == filter
                // The chip is read by its approved label only ("All, filter, selected"); the touch target is the chip itself.
                Box(Modifier.clearAndSetSemantics { contentDescription = RioDates.chipSpoken(f, on); onClick { filter = f; true } }) {
                    RiyoChip(f.word, on, onClick = { filter = f }, glyph = chipGlyph(f))
                }
            }
        }
        if (months.isEmpty()) {
            RiyoEmptyState(RioDates.emptyTitle(filter), RioDates.emptyBody(filter), Modifier.padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter))
        } else {
            Text(RioDatesWords.LINE, style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                modifier = Modifier.padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter))
            months.forEach { month ->
                MonthHeading(month.name)
                Column(Modifier.padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surface)) {
                    month.rows.forEach { r -> DateRowItem(r, onOpen) }
                }
            }
        }
        if (RioDates.showsAddADay(filter, months.isEmpty())) {
            RiyoSecondaryButton(RioDatesWords.ADD_A_DAY, onAddADay, Modifier.fillMaxWidth().padding(RiyoSpacing.m), glyph = RiyoGlyphs.Add)
        }
    }
}

private fun chipGlyph(f: DatesFilter): RiyoGlyph? = when (f) {
    DatesFilter.BIRTHDAYS -> RiyoGlyphs.Cake
    DatesFilter.ANNIVERSARIES -> MomentGlyphs.Connection
    else -> null
}

/** The mark beside a row's kind: a cake, two rings, or a star for every other kind (as drawn). */
private fun kindGlyph(kind: MomentKind): RiyoGlyph = when (kind) {
    MomentKind.BIRTHDAY -> RiyoGlyphs.Cake
    MomentKind.ANNIVERSARY, MomentKind.WORK_ANNIVERSARY -> MomentGlyphs.Connection
    else -> RiyoGlyphs.Star
}

@Composable
private fun MonthHeading(name: String) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth().padding(start = com.riyo.app.ui.theme.RiyoDomainLook.gutter, end = com.riyo.app.ui.theme.RiyoDomainLook.gutter, top = RiyoSpacing.l, bottom = RiyoSpacing.xs),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(RiyoGlyphs.Calendar.vector, null, Modifier.size(20.dp), tint = c.textSecondary)
        Spacer(Modifier.width(10.dp))
        Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f).height(1.dp).background(c.divider))
    }
}

/**
 * One day. Read by its approved spoken label only (A-009, A-010); the date tile is hidden from screen readers (A-13). A row
 * with a person opens their page; a day linked to no one has no click at all.
 */
@Composable
private fun DateRowItem(r: DateRow, onOpen: (Long) -> Unit) {
    val c = RiyoTheme.colors
    val id = r.personId
    Box(Modifier.testTag(dateRowTag(r.key)).clearAndSetSemantics {
        contentDescription = r.spoken
        if (id != null) onClick { onOpen(id); true }
    }) {
        // Look 2 (OC-26 (a); E-13 Rio): min 56, 10 x 14; the 52 x 54 date tile stays.
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).then(if (id != null) Modifier.clickable { onOpen(id) } else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.size(width = 52.dp, height = 54.dp).clip(RoundedCornerShape(12.dp)).background(c.sandContainer),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(r.tileDay, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = c.textPrimary)
                Text(r.tileMonth.uppercase(), fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp, color = c.textPrimary)
            }
            Spacer(Modifier.width(RiyoSpacing.s))
            Column(Modifier.weight(1f)) {
                Text(r.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.textPrimary)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(kindGlyph(r.kind).vector, null, Modifier.size(15.dp), tint = c.textSecondary)
                    Spacer(Modifier.width(RiyoSpacing.xxs))
                    Text("${r.kindLabel} · ${r.dateLine}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
            }
            Spacer(Modifier.width(RiyoSpacing.xs))
            Text(r.ending, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = c.textSecondary)
        }
    }
}

/** A-01 "See all" on "The year ahead" (D-01 c), read as A-002 "See all birthdays and dates". */
@Composable
internal fun SeeAllDatesLink(onSeeAll: () -> Unit) {
    val c = RiyoTheme.colors
    Box(Modifier.clearAndSetSemantics { contentDescription = RioDatesWords.SEE_ALL_SPOKEN; onClick { onSeeAll(); true } }) {
        Box(Modifier.heightIn(min = 48.dp).clip(CircleShape).clickable(onClick = onSeeAll).padding(horizontal = RiyoSpacing.s),
            contentAlignment = Alignment.Center) {
            val m = com.riyo.app.ui.theme.RiyoDomainLook.metrics // Look 2 (C-18 as R-03): 13 / 700 in primary on Look 1 routes
            Text(RioDatesWords.SEE_ALL, style = m?.sectionLink ?: MaterialTheme.typography.labelLarge, color = if (m != null) c.primary else if (c.isDark) c.aqua else c.primary)
        }
    }
}

/**
 * The Rio screen's half of "Add a day": scroll until the item with [key] is laid out, then bring it to the top. False when
 * it never came into view (nothing else happens then).
 */
internal suspend fun LazyListState.scrollToKey(key: Any): Boolean {
    withFrameNanos { }
    repeat(60) {
        layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.let { animateScrollToItem(it.index); return true }
        if (!canScrollForward) return false
        scrollBy(layoutInfo.viewportSize.height * 0.8f)
    }
    return false
}
