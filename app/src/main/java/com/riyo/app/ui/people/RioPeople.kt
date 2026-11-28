package com.riyo.app.ui.people

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.people.PeopleList
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.people.PersonNames
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Rio N-03, People and Add someone (RIO V1 freeze FZ-8; designs mockups_rio_n01_n03_r2_1127 N-00 and N03-1 to N03-10, the
 * words of WORDING_SHEET_R2.md group A and the spoken labels of ACCESSIBILITY_R2.md, approved by name by the owner on
 * 27 Nov 2026, with "Add" for the step 2 button). Every word here is approved by name (group A or a spoken label) or is the
 * owner's "Add". The words of step 2's label fields are the shipped ones, used in PeopleScreen.kt; this file names no
 * relationship context and holds no label at all.
 */
internal object RioPeopleWords {
    /** A-001: the spoken label of "See all" on "Everyone" (the visible words are A-01, [RioDatesWords.SEE_ALL]). */
    const val SEE_ALL_PEOPLE_SPOKEN = "See all people"
    /** A-21: the page title. */
    const val TITLE = "People"
    /** A-24: the line under the title. */
    const val CAPTION = "People are listed A to Z. Labels are shown in the order you added them."
    /** A-25: the foot button and the Add someone title; A-008: the spoken label of the "+". */
    const val ADD_SOMEONE = "Add someone"
    /** A-26, A-27: nobody listed. */
    const val EMPTY_TITLE = "No one here yet"
    const val EMPTY_BODY = "People you add, or remember with Tell Riyo or Riyo found, show here, A to Z."
    /** A-007: the top bar back arrow. */
    const val BACK_SPOKEN = "Back"
    /** A-020: the top bar close on Add someone. */
    const val CLOSE_SPOKEN = "Leave Add someone"
    /** A-29, A-30, A-31 (also A-019 spoken), A-32: step 1. */
    const val NAME_HEADING = "Their name"
    const val NAME_LINE = "The name you use for them. Riyo doesn't look them up or link them to a contact."
    const val NAME_FIELD = "Name"
    const val NAME_CAP = "Up to 40 characters."
    /** A-33, A-35. */
    const val NEXT = "Next"
    const val SKIP = "Skip"
    /** A-34: step 2's line. */
    const val LABELS_LINE = "Optional. Up to 3 labels, in your words, in the order you add them. Only you see them."
    /** The owner's approved word for the step 2 button that adds a typed label to the list (L2498). */
    const val ADD = "Add"
    /** A-36, A-37, A-38: step 3. */
    const val DAY_HEADING = "A day to remember"
    const val DAY_LINE = "Optional. A birthday, an anniversary or another day."
    const val DAY_BIRTHDAY = "A birthday shows its day and month only."
    /** A-024: the day field's spoken label. */
    const val DAY_FIELD_SPOKEN = "A day to remember, for example birthday 14 November"
    /** A-40, A-41, A-42, A-43: step 4. */
    const val CHECK_LABELS = "Labels"
    const val CHECK_DAY = "Day"
    const val CHECK_LINE = "Riyo adds no one by itself. You can change or remove any of this later on their page."
    const val BACK = "Back"
    /** A-47: the same-name notice's second sentence. */
    const val SAME_NAME_LINE = "You can open their page, or add another person with the same name."
    /** A-51, A-52, A-53: the leave dialog. */
    const val LEAVE_LINE = "What you typed here isn't kept."
    const val KEEP_GOING = "Keep going"
    const val LEAVE = "Leave"

    /** A-28. */
    fun step(n: Int): String = "Step $n of 3"
    /** A-39. */
    fun check(name: String): String = "Add $name to People?"
    /** A-44. */
    fun add(name: String): String = "Add $name"
    /** A-45. */
    fun added(name: String): String = "$name is in People now."
    /** A-46. */
    fun sameName(name: String): String = "Someone called $name is already in People."
    /** A-48. */
    fun openPage(name: String): String = "Open $name's page"
    /** A-49. */
    fun addAnother(name: String): String = "Add another $name"
    /** A-50, and the dialog's spoken label A-025. */
    fun leave(name: String): String = "Leave without adding $name?"
}

/** A-23: one letter heading and the people under it, A to Z by name only. */
internal data class LetterGroup(val letter: String, val people: List<Person>)

internal object RioPeople {
    /**
     * The People list (N03-1, N03-2): everyone who is not hidden, A to Z by name only (the shipped [PeopleList.visible]), in
     * runs under the letter each person shows (the shipped [Person.initial]). A hidden person is never here and nothing stands
     * in for them (D-04 a). No count is made.
     */
    fun groups(people: List<Person>): List<LetterGroup> {
        val runs = ArrayList<Pair<String, MutableList<Person>>>()
        PeopleList.visible(people).forEach { p ->
            if (runs.lastOrNull()?.first != p.initial) runs.add(p.initial to ArrayList())
            runs.last().second.add(p)
        }
        return runs.map { (letter, list) -> LetterGroup(letter, list) }
    }

    /**
     * D-08 (a) with (a2): the person already in People with this name (the shipped [PersonNames.same]: NFC, case ignored), the
     * first A to Z; null when there is none. A hidden person never counts, so the notice never names a hidden person.
     */
    fun sameName(people: List<Person>, typed: String): Person? {
        val name = PersonNames.clean(typed)
        if (name.isBlank()) return null
        return PeopleList.visible(people).firstOrNull { PersonNames.same(it.name, name) }
    }

    /** The end of a person row's spoken label (A-004): "Opens {name}'s page." */
    fun opens(name: String): String = "Opens $name's page."
}

/**
 * After "Add {name}" (D-12 a) or "Open {name}'s page" (D-08 a), Add someone goes back to People and asks it to open that
 * person's page; [RioPeopleOpen.added] also shows "{name} is in People now." In memory only; nothing is stored.
 */
internal data class RioPeopleOpen(val personId: Long, val added: Boolean)

internal object RioPeopleHandOff {
    val open = MutableStateFlow<RioPeopleOpen?>(null)
}

/**
 * Look 2 (OC-27 (a); plan R5 C-14): the person removed on their page, handed to the screen below across the navigation pop, so
 * it shows its approved words once. In memory only; nothing is stored.
 */
internal object RioPersonRemovedHandOff { val removed = kotlinx.coroutines.flow.MutableStateFlow<com.riyo.app.domain.model.Person?>(null) }

/** Look 2 (OC-27 (a)): words for the person's page to show once when it opens (People's "added" message). In memory only. */
internal object RioPersonPageNotice { val message = kotlinx.coroutines.flow.MutableStateFlow<String?>(null) }

/** A-01 "See all" on "Everyone" (D-01 c), read as A-001 "See all people". The same look as N-02's link. */
@Composable
internal fun SeeAllPeopleLink(onSeeAll: () -> Unit) {
    val c = RiyoTheme.colors
    Box(Modifier.clearAndSetSemantics { contentDescription = RioPeopleWords.SEE_ALL_PEOPLE_SPOKEN; onClick { onSeeAll(); true } }) {
        Box(Modifier.heightIn(min = 48.dp).clip(CircleShape).clickable(onClick = onSeeAll).padding(horizontal = RiyoSpacing.s),
            contentAlignment = Alignment.Center) {
            // Look 2 (R-03): 13 / 700 in primary on Look 1 routes.
            val m = com.riyo.app.ui.theme.RiyoDomainLook.metrics
            Text(RioDatesWords.SEE_ALL, style = m?.sectionLink ?: MaterialTheme.typography.labelLarge, color = if (m != null) c.primary else if (c.isDark) c.aqua else c.primary)
        }
    }
}

/**
 * "Step {n} of 3" (A-28) and the step bar beside it. The bar is hidden from screen readers, so the step is read once
 * (ACCESSIBILITY_R2 section 2). Today's colours only.
 */
@Composable
internal fun AddSomeoneStepLine(step: Int) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter, vertical = RiyoSpacing.xxs), verticalAlignment = Alignment.CenterVertically) {
        Text(RioPeopleWords.step(step), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold, color = c.textSecondary)
        Spacer(Modifier.width(RiyoSpacing.s))
        Row(Modifier.weight(1f).clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (1..3).forEach { i ->
                Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (i <= step) c.primary else c.surfaceMuted))
            }
        }
    }
}
