package com.riyo.app.ui.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.rio.IntentionRecall
import com.riyo.app.domain.rio.RelationshipIntention
import com.riyo.app.domain.rio.RelationshipSuggestions
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.design.RiyoTertiaryButton
import com.riyo.app.ui.theme.RiyoTheme

/*
 * P3-G1, RIO Relationship Suggestions (docs/phase3/RIO_RELATIONSHIP_SUGGESTIONS_CONTRACT.md, revision 5; P3-D65, P3-D66,
 * P3-D68). Lives only inside the existing per-person "Suggestions" area of YOUR RELATIONSHIP on Person Detail: no new
 * section, header, screen or destination. Pull-only: nothing here posts, badges, reminds or counts.
 *
 * Every word is either the user's own Intention, shown exactly as stored (full length, never shortened), or owner-approved
 * wording from [RelationshipSuggestions]. "Undo" is Riyo's existing undo label.
 */

const val TAG_SUGGESTION_CARD = "p3g1_suggestion_card"
const val TAG_SUGGESTION_WHY = "p3g1_suggestion_why"
const val TAG_NOT_FROM_THIS_LIST = "p3g1_not_from_this_list"

/**
 * The one card: `You wrote: "{exact text}"` / `For {name}.`, with "Not now" and "Not from this". Tapping the card itself
 * does nothing (P3-D68): only its two actions respond. The text is never truncated, ellipsised or rewritten.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IntentionRecallCard(recall: IntentionRecall, onNotNow: () -> Unit, onNotFromThis: () -> Unit) {
    val c = RiyoTheme.colors
    RiyoCard(Modifier.testTag(TAG_SUGGESTION_CARD), onClick = null) {
        Text(RelationshipSuggestions.cardLine1(recall.text), style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
        Text(RelationshipSuggestions.cardLine2(recall.personName), style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RiyoTertiaryButton(RelationshipSuggestions.NOT_NOW, onNotNow)
            RiyoTertiaryButton(RelationshipSuggestions.NOT_FROM_THIS, onNotFromThis)
        }
    }
}

/** "Why am I seeing this?": the approved explanation, shown when you ask for it. */
@Composable
fun SuggestionWhy(name: String) {
    var open by rememberSaveable(name) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().testTag(TAG_SUGGESTION_WHY)) {
        RiyoTertiaryButton(RelationshipSuggestions.WHY_LABEL, { open = !open })
        if (open) Text(RelationshipSuggestions.whyBody(name), style = MaterialTheme.typography.bodySmall, color = RiyoTheme.colors.textMuted)
    }
}

/**
 * The person's "Not from this" list (P3-D66, P3-D68), inside the same Suggestions area. Only "Not from this" choices
 * appear: a "Not now" is a temporary pause with no early undo and is never listed here. Absent when empty.
 */
@Composable
fun NotFromThisList(items: List<RelationshipIntention>, onUndo: (RelationshipIntention) -> Unit) {
    if (items.isEmpty()) return
    val c = RiyoTheme.colors
    Column(Modifier.fillMaxWidth().testTag(TAG_NOT_FROM_THIS_LIST)) {
        Spacer(Modifier.height(6.dp))
        Text(RelationshipSuggestions.NOT_FROM_THIS, style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
        items.forEach { i ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(i.text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = c.textPrimary)
                RiyoTertiaryButton("Undo", { onUndo(i) })
            }
        }
    }
}
