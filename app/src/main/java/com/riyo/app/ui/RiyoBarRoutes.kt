package com.riyo.app.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.riyo.app.ui.theme.RiyoDomain
import com.riyo.app.ui.theme.RiyoLook

/*
 * Look 2 (the owner's Look 2 approval line, LOOK2_APPROVAL_LINE_PASTED.txt, sha256
 * 8d37eb6d80e8f7761aaf03aefdf5f816d386c4b814db79c02c7ae4988146e463; Look 2 plan R5, N-3): which tab the bar selects on a
 * route, the route's domain, and why the bar is hidden. Built from Routes constants only (no string literal). Chosen at
 * composition time; nothing here is stored.
 */

/** OC-12 (a): the bar's selected tab for a route, or null where the bar does not show. */
internal fun barTabFor(route: String?): String? = when (route) {
    null -> null
    Routes.SPIO, Routes.SRIO, Routes.LIO, Routes.HOME, Routes.MIO, Routes.RIO, Routes.TRIO -> route
    Routes.LIO_COLLECTION, Routes.LIO_LEFT_OUT, Routes.LIO_PERIOD, Routes.MIRROR, Routes.LIO_SETTINGS -> Routes.LIO
    Routes.PEOPLE, Routes.PERSON, Routes.RIO_DATES, Routes.RIO_PEOPLE, Routes.RIO_ADD_SOMEONE,
    Routes.RIO_CIRCLES, Routes.RIO_CIRCLE -> Routes.RIO
    Routes.MIO_SUBSCRIPTIONS, Routes.MIO_AUTOPAY, Routes.MIO_RECORD, Routes.MIO_ADD, Routes.MIO_PAYMENT, Routes.MIO_EDIT -> Routes.MIO
    else -> null // the shared pages, onboarding, every frozen inner page and every dio/ route
}

/**
 * The route's domain (sheet R10 section 4.5): TODAY on every frozen route; the circles routes TODAY too, under Master's
 * Q-N2 (a) ("circles' screens get only the bar and the 48 dp tap areas"); Lio, Rio and Mio by their bar tab; every other
 * Look 1 route SHARED (Access, Me, Profile, Settings and its sections, Privacy, Diagnostics, Modes, Contacts only, Apps,
 * Learning).
 */
internal fun domainFor(route: String?): RiyoDomain = when {
    route == null || lookFor(route) != RiyoLook.LOOK1 -> RiyoDomain.TODAY
    route == Routes.RIO_CIRCLES || route == Routes.RIO_CIRCLE -> RiyoDomain.TODAY
    barTabFor(route) == Routes.LIO -> RiyoDomain.LIO
    barTabFor(route) == Routes.RIO -> RiyoDomain.RIO
    barTabFor(route) == Routes.MIO -> RiyoDomain.MIO
    else -> RiyoDomain.SHARED
}

/** Why the bar is hidden right now. The bar shows only when the set is empty. */
internal enum class RiyoBarHideReason { CAPTURE, KEYBOARD }

/** The shell owns the state; each writer adds and removes only its own reason, so one writer never clears another's. */
@Stable
internal class RiyoBarHide {
    // Compose 1.7 (BOM 2024.10.01) has no snapshot set, so the set is one immutable value in snapshot state.
    var reasons: Set<RiyoBarHideReason> by mutableStateOf(emptySet())
        private set
    fun set(reason: RiyoBarHideReason, on: Boolean) { reasons = if (on) reasons + reason else reasons - reason }
}

/** A default holder for screens composed alone (tests); the shell provides its own. */
internal val LocalRiyoBarHide = staticCompositionLocalOf { RiyoBarHide() }

/**
 * Master's Q-N4 (a) (the standing delegation's CHOICE_LOG, Look 2 rows): the keyboard hides the bar on every bar page
 * (barTabFor not null, tab roots included) that has a text field on the page itself (not in a sheet or dialog). The Lio
 * root's Moment capture field is CAPTURE's only, so Routes.LIO is not here. Checked against `git grep -n "TextField("` at the
 * base, each hit traced to its callers and routes (plan R5 section 8 step 1), and by Look2BarRoutesTest case (v).
 */
internal val KEYBOARD_HIDES_BAR: Set<String> = setOf(
    Routes.RIO,              // the Rio tab root: PeopleScreen(asTab = true), TellRiyo with no asTab gate
    Routes.PEOPLE,           // PeopleScreen's TellRiyo field
    Routes.PERSON,           // the person's page (OC-27 (a)): its own fields, and PeopleScreen's TellRiyo
    Routes.MIRROR,           // Your week's NoteField
    Routes.RIO_PEOPLE,       // N-01's search field
    Routes.RIO_ADD_SOMEONE,  // N-03's name, day and label fields
    Routes.MIO_ADD,          // MB-2's forms (ui/mio/recurring/RecurringForms.kt)
    Routes.MIO_EDIT,
    Routes.MIO_PAYMENT,
)

/** Tests only: when non-null, stands in for `WindowInsets.isImeVisible`, so the keyboard reason can be driven under Robolectric. */
internal val LocalRiyoImeOverride = staticCompositionLocalOf<Boolean?> { null }
