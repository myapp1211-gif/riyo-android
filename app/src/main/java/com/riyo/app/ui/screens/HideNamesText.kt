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

/** Home card menu line: "Prioritize X" / "Stop prioritizing X". */
internal fun prioritizeMenuLabel(on: Boolean, name: String, hide: Boolean = PrivacyPresentationPolicy.hideNames): String =
    (if (on) "Stop prioritizing " else "Prioritize ") + shownWho(name, hide)

/** The row Worth it prints: a person row's label (and the fact built from it) never names the person while hidden. */
internal fun WorthRow.shownFor(hide: Boolean = PrivacyPresentationPolicy.hideNames): WorthRow =
    if (hide && isPerson) copy(label = MASKED_PERSON) else this

internal fun worthItSnackbar(r: WorthRow, suffix: String, hide: Boolean = PrivacyPresentationPolicy.hideNames): String =
    r.shownFor(hide).label + suffix
