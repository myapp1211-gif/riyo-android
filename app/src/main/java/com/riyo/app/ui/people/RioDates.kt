package com.riyo.app.ui.people

import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.MomentView
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Rio N-02, "Birthdays and dates" (RIO V1 freeze FZ-8; designs mockups_rio_n01_n03_r2_1127 N02-1 to N02-4 and N-00, the
 * words in WORDING_SHEET_R2.md group A and the spoken labels in ACCESSIBILITY_R2.md, approved by name by the owner on
 * 27 Nov 2026). Every word here is approved by name (group A), already shipped (group B), or built from shipped text
 * ([dateText], [com.riyo.app.domain.people.LifeMoments.whenText], the kind labels).
 */
internal object RioDatesWords {
    /** A-06. */
    const val TITLE = "Birthdays and dates"
    /** A-11. */
    const val LINE = "Days you remember, soonest first. A birthday shows its day and month only."
    /** A-14. */
    const val ADD_A_DAY = "Add a day"
    /** A-01: the link on "The year ahead" (D-01 c). */
    const val SEE_ALL = "See all"
    /** A-002: its spoken label. */
    const val SEE_ALL_SPOKEN = "See all birthdays and dates"
    /** A-015: the filter chips as a group. */
    const val CHIPS_SPOKEN = "Show"
    /** A-17, A-18: nothing saved yet (All). */
    const val EMPTY_ALL = "No days yet"
    const val EMPTY_ALL_BODY = "Days you tell Riyo show here, soonest first."
    /** A-15, A-19, A-16 with A-20: a filter with nothing in it. */
    const val EMPTY_BIRTHDAYS = "No birthdays yet"
    const val EMPTY_ANNIVERSARIES = "No anniversaries yet"
    const val EMPTY_OTHER = "No other days yet"
    const val EMPTY_FILTER_BODY = "Add one with Add a day, or from someone's page."
}

/**
 * D-06 (a): four chips, Work anniversary under Anniversaries; Other is every other kind. The chosen chip is screen state
 * only; it is never stored. Words A-07 to A-10.
 */
internal enum class DatesFilter(val word: String) {
    ALL("All"), BIRTHDAYS("Birthdays"), ANNIVERSARIES("Anniversaries"), OTHER("Other");

    fun shows(kind: MomentKind): Boolean = when (this) {
        ALL -> true
        BIRTHDAYS -> kind == MomentKind.BIRTHDAY
        ANNIVERSARIES -> kind in ANNIVERSARY_KINDS
        OTHER -> kind != MomentKind.BIRTHDAY && kind !in ANNIVERSARY_KINDS
    }

    private companion object { val ANNIVERSARY_KINDS = setOf(MomentKind.ANNIVERSARY, MomentKind.WORK_ANNIVERSARY) }
}

/**
 * One row. [personId] null: a day linked to no one ("Our anniversary"), which is a list item, not a button. [ending] is
 * the shipped row ending, on every row (D-13 a). [tileDay] and [tileMonth] are the date tile (A-13), hidden from screen
 * readers. No age, no duration and no count is ever here.
 */
internal data class DateRow(
    val key: String,
    val personId: Long?,
    val name: String,
    val kind: MomentKind,
    val kindLabel: String,
    val dateLine: String,
    val ending: String,
    val tileDay: String,
    val tileMonth: String,
    val spoken: String,
)

/** A month heading (A-12) and its rows, soonest first. */
internal data class DatesMonth(val key: String, val name: String, val rows: List<DateRow>)

internal object RioDates {
    private val monthName = DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH)
    private val tileMonth = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
    private val fullDay = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)

    /**
     * [upcoming] is the Rio tab's own read (hidden people's days already left out there, FD-1 c, D-07 a). A hidden
     * person's day is also dropped here, so this page can never show one, and nothing is said about it.
     */
    fun months(upcoming: List<MomentView>, filter: DatesFilter): List<DatesMonth> {
        val rows = upcoming.filterNot { it.person?.hidden == true }.filter { filter.shows(it.moment.kind) }.sortedBy { it.daysUntil }
        // Consecutive runs of one calendar month (a month can come round again at the end of the year ahead).
        val groups = ArrayList<Pair<YearMonth, MutableList<DateRow>>>()
        rows.forEach { v ->
            val ym = YearMonth.from(v.date)
            if (groups.lastOrNull()?.first != ym) groups.add(ym to ArrayList<DateRow>())
            groups.last().second.add(row(v))
        }
        return groups.map { (ym, r) -> DatesMonth(ym.toString(), ym.atDay(1).format(monthName), r) }
    }

    fun row(v: MomentView): DateRow {
        val m = v.moment
        val name = v.person?.name ?: m.title ?: m.kind.label
        val line = dateText(m)
        val spokenLine = "$name. ${m.kind.label}, ${spokenDate(line)}. ${spokenWhen(v)}."
        return DateRow(
            key = "${m.id}:${v.date}", personId = v.person?.id, name = name, kind = m.kind, kindLabel = m.kind.label, dateLine = line,
            ending = v.whenText, tileDay = v.date.dayOfMonth.toString(), tileMonth = v.date.format(tileMonth),
            spoken = if (v.person != null) "$spokenLine Opens $name's page." else spokenLine,
        )
    }

    /** The date line as spoken (A-009): "8 April 2021 · every year" is read "8 April 2021, every year". */
    private fun spokenDate(line: String): String = line.replace(SHOWN_DOT, SPOKEN_COMMA)
    private const val SHOWN_DOT = " · "
    private const val SPOKEN_COMMA = ", "

    /** The row ending read in full: "Tomorrow", "In 5 days", "Thursday 3 December" (the weekday spoken in full). */
    fun spokenWhen(v: MomentView): String = if (v.daysUntil < 7) v.whenText else v.date.format(fullDay)

    /** A-011 to A-017: "All, filter, selected", "Birthdays, filter". */
    fun chipSpoken(f: DatesFilter, selected: Boolean): String = if (selected) "${f.word}, filter, selected" else "${f.word}, filter"

    fun emptyTitle(f: DatesFilter): String = when (f) {
        DatesFilter.ALL -> RioDatesWords.EMPTY_ALL
        DatesFilter.BIRTHDAYS -> RioDatesWords.EMPTY_BIRTHDAYS
        DatesFilter.ANNIVERSARIES -> RioDatesWords.EMPTY_ANNIVERSARIES
        DatesFilter.OTHER -> RioDatesWords.EMPTY_OTHER
    }

    fun emptyBody(f: DatesFilter): String = if (f == DatesFilter.ALL) RioDatesWords.EMPTY_ALL_BODY else RioDatesWords.EMPTY_FILTER_BODY

    /** As drawn: "Add a day" ends the All list, and is in every empty state; a filtered list with days has none. */
    fun showsAddADay(f: DatesFilter, empty: Boolean): Boolean = f == DatesFilter.ALL || empty
}

/**
 * "Add a day" (N02-4: it "opens Tell Riyo on the Rio tab, the way days are added today"): Birthdays and dates goes back to
 * the Rio screen it was opened from and asks it to bring Tell Riyo into view. In memory only; nothing is stored.
 */
internal object RioAddADay {
    val asked = MutableStateFlow(false)
}
