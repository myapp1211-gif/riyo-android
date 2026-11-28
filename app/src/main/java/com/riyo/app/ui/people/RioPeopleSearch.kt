package com.riyo.app.ui.people

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.people.PersonNames
import com.riyo.app.ui.design.RiyoEmptyState
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIconButton
import com.riyo.app.ui.design.RiyoSecondaryButton
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme

/**
 * Rio N-01, search on People (designs mockups_rio_n01_n03_r2_1127 N01-1 to N01-4 and the field on N03-1; the words of
 * WORDING_SHEET_R2.md group A and the spoken labels of ACCESSIBILITY_R2.md, approved by name by the owner on 27 Nov 2026).
 * Search sits on People only (D-02 a) and matches from the start of any word (D-05 a). This file is label-free: which
 * texts are searched (a person's name and their labels, never anything else) is decided in PeopleScreen.kt.
 */
internal object RioSearchWords {
    /** A-22: the field's placeholder; A-006: the field's spoken name. */
    const val FIELD = "Search by name or label"
    /** A-02: the line over the results, a polite status region (ACCESSIBILITY_R2 section 1). */
    const val RESULTS = "Names and labels that match, A to Z."
    /** A-03, A-04: nothing matches. */
    const val NO_MATCH = "No one matches"
    const val NO_MATCH_BODY = "Search looks only at the names and labels you typed. Riyo doesn't guess or suggest anyone."
    /** A-05: the button under no match; A-005: the spoken label of the clear button inside the field. */
    const val CLEAR = "Clear search"
}

/** Test tag (no words). */
internal const val PEOPLE_SEARCH_FIELD_TAG = "rio-people-search"

internal object RioSearch {
    /**
     * D-05 (a): every place where [query] starts a word of [text], as ranges of [text] in NFC. Both sides in NFC and the query
     * trimmed; case ignored. A word starts at the beginning, or after anything that is not a letter or a digit. A blank query
     * matches nothing. Pure; nothing is kept.
     */
    fun wordStarts(text: String, query: String): List<IntRange> {
        val q = PersonNames.nfc(query).trim()
        if (q.isEmpty()) return emptyList()
        val t = PersonNames.nfc(text)
        val out = ArrayList<IntRange>()
        var i = 0
        while (i + q.length <= t.length) {
            if ((i == 0 || !t[i - 1].isLetterOrDigit()) && t.regionMatches(i, q, 0, q.length, ignoreCase = true)) {
                out.add(i until i + q.length); i += q.length
            } else i++
        }
        return out
    }

    fun matches(text: String, query: String): Boolean = wordStarts(text, query).isNotEmpty()

    /** The text with each match in bold and underlined, never by colour alone (ACCESSIBILITY_R2 section 1). */
    fun marked(text: String, query: String): AnnotatedString {
        val ranges = wordStarts(text, query)
        if (ranges.isEmpty()) return AnnotatedString(text)
        val t = PersonNames.nfc(text)
        return buildAnnotatedString {
            append(t)
            ranges.forEach { r -> addStyle(SpanStyle(fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline), r.first, r.last + 1) }
        }
    }
}

/**
 * The field at the top of People (N01-1): the search glyph, the placeholder, and once something is typed the clear button.
 * The keyboard's search key only puts the keyboard away. What is typed is screen state only.
 */
@Composable
internal fun PeopleSearchField(query: String, onQuery: (String) -> Unit, onClear: () -> Unit, focus: FocusRequester) {
    val c = RiyoTheme.colors
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(query, { onQuery(PersonNames.cut(it, PersonNames.MAX)) },
        Modifier.fillMaxWidth().padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter, vertical = RiyoSpacing.xs).heightIn(min = 46.dp).focusRequester(focus).testTag(PEOPLE_SEARCH_FIELD_TAG)
            .semantics { contentDescription = RioSearchWords.FIELD },
        singleLine = true,
        // Look 2 (plan R5 C-19; R-06): a pill in surfaceMuted with no edge, min 46; the search icon olive, the placeholder in Rio's
        // second text; the clear button a bare 18 dp "x" with a 48 dp touch area, still read A-005.
        shape = androidx.compose.foundation.shape.RoundedCornerShape(999.dp),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(focusedContainerColor = c.surfaceMuted, unfocusedContainerColor = c.surfaceMuted,
            focusedBorderColor = androidx.compose.ui.graphics.Color.Transparent, unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent),
        placeholder = { Text(RioSearchWords.FIELD, color = com.riyo.app.ui.theme.RiyoDomainLook.colors?.secondText ?: c.textSecondary) },
        leadingIcon = { Icon(com.riyo.app.ui.design.RiyoLucide.Search, null, Modifier.size(18.dp), tint = if (com.riyo.app.ui.theme.RiyoDomainLook.colors != null) c.olive else c.textSecondary) },
        trailingIcon = if (query.isEmpty()) null else ({
            androidx.compose.runtime.CompositionLocalProvider(com.riyo.app.ui.design.LocalRiyoBareIconSize provides 18.dp) {
                RiyoIconButton(com.riyo.app.ui.design.RiyoLucide.X, RioSearchWords.CLEAR) { onClear() }
            }
        }),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }))
}

/** A-02 over the results, announced politely; it never carries a number. */
@Composable
internal fun PeopleSearchResultsLine() {
    Text(RioSearchWords.RESULTS, style = MaterialTheme.typography.bodySmall, color = RiyoTheme.colors.textSecondary,
        modifier = Modifier.padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter, vertical = RiyoSpacing.xxs).semantics { liveRegion = LiveRegionMode.Polite })
}

/** N01-3: nothing matches. Riyo infers nothing, suggests no one and says nothing about hidden people (D-03 a). */
@Composable
internal fun PeopleNoMatch(onClear: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        RiyoEmptyState(RioSearchWords.NO_MATCH, RioSearchWords.NO_MATCH_BODY,
            Modifier.padding(horizontal = com.riyo.app.ui.theme.RiyoDomainLook.gutter).semantics { liveRegion = LiveRegionMode.Polite })
        RiyoSecondaryButton(RioSearchWords.CLEAR, onClear, Modifier.fillMaxWidth().padding(RiyoSpacing.m))
    }
}
