package com.riyo.app.ui.screens

import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.engine.WorthRow

/** Owner decision 30 Oct: the stand-in on these masked screens is exactly "A person" (rules/Learned keep [RuleText.SOMEONE]). */
internal const val MASKED_PERSON = "A person"

/**
 * Screen-side Hide names helpers. With Hide names ON a person's or group's name is replaced by [MASKED_PERSON];
 * with it OFF the text is exactly what it was (identifiers masked as before).
 */
internal fun shownWho(name: String, hide: Boolean = PrivacyPresentationPolicy.hideNames): String =
    if (hide) MASKED_PERSON else PrivacyPresentationPolicy.mask(name)

/** A group name with Hide names OFF is printed exactly as before (no identifier masking). */
internal fun shownGroup(name: String, hide: Boolean = PrivacyPresentationPolicy.hideNames): String =
    if (hide) MASKED_PERSON else name

/**
 * "Rank X lower" style lines: a sender is a person (masked while hidden); with no sender the app name is printed, as app
 * names are never hidden.
 */
internal fun shownSenderOrApp(sender: String?, appName: String, hide: Boolean = PrivacyPresentationPolicy.hideNames): String =
    if (sender != null) shownWho(sender, hide) else PrivacyPresentationPolicy.mask(appName)

/** Home card menu line: "Prioritize X" / "Stop prioritizing X". */
internal fun prioritizeMenuLabel(on: Boolean, name: String, hide: Boolean = PrivacyPresentationPolicy.hideNames, group: Boolean = false): String =
    (if (on) "Stop prioritizing " else "Prioritize ") +
        (if (group) (if (hide) HIDDEN_CONVERSATION else shownGroup(name, hide)) else shownWho(name, hide))

/** Owner decision 30 Oct (W-01/W-06/W-08): what a hidden conversation is called in these sentences. */
internal const val HIDDEN_CONVERSATION = "this conversation"

/** The Spio card menu: "Riyo priority for X" and its confirmation. */
internal fun spioPriorityLabel(sender: String, hide: Boolean = PrivacyPresentationPolicy.hideNames): String =
    "Riyo priority for ${shownWho(sender, hide)}"
internal fun spioPriorityDone(sender: String, hide: Boolean = PrivacyPresentationPolicy.hideNames): String =
    "${shownWho(sender, hide)} will always be surfaced"
internal fun notImportantMessage(sender: String?, appName: String, hide: Boolean = PrivacyPresentationPolicy.hideNames): String =
    "Got it. Riyo will rank ${shownSenderOrApp(sender, appName, hide)} lower over time"

/** Who a Space rule names in "...always move <label> here": a sender/conversation rule's label holds the name. */
internal fun spaceRuleWho(rule: com.riyo.app.domain.model.Rule?, appName: String, hide: Boolean = PrivacyPresentationPolicy.hideNames): String =
    when {
        rule == null -> appName
        hide && rule.scope == com.riyo.app.domain.model.RuleScope.CONVERSATION -> HIDDEN_CONVERSATION
        hide && rule.scope == com.riyo.app.domain.model.RuleScope.SENDER -> MASKED_PERSON
        else -> rule.label.ifEmpty { appName }
    }

/** Centre Suggestions: the priority question with the person's or chat's name replaced while Hide names is ON. */
internal fun priorityQuestionShown(s: com.riyo.app.domain.engine.PrioritySuggestion, hide: Boolean = PrivacyPresentationPolicy.hideNames): String =
    if (hide && s.isConversation) {
        val acted = s.useful + s.pinned
        "You marked messages in $HIDDEN_CONVERSATION useful or pinned them ${if (acted == 1) "1 time" else "$acted times"}. Treat $HIDDEN_CONVERSATION as important?"
    } else s.copy(name = shownGroup(s.name, hide)).question

/** Settings "who should reach you at once" and Profile "People who should reach you": the name printed for a row. */
internal fun priorityRowName(name: String, hide: Boolean = PrivacyPresentationPolicy.hideNames): String = shownGroup(name, hide)
internal fun priorityRowDescription(name: String, hide: Boolean = PrivacyPresentationPolicy.hideNames): String =
    "${priorityRowName(name, hide)} is a priority"

/** The row Worth it prints: a person row's label (and the fact built from it) never names the person while hidden. */
internal fun WorthRow.shownFor(hide: Boolean = PrivacyPresentationPolicy.hideNames): WorthRow =
    if (hide && isPerson) copy(label = com.riyo.app.domain.engine.RuleText.SOMEONE) else this

internal fun worthItSnackbar(r: WorthRow, suffix: String, hide: Boolean = PrivacyPresentationPolicy.hideNames): String =
    r.shownFor(hide).label + suffix
