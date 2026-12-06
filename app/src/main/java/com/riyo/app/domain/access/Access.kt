package com.riyo.app.domain.access

/*
 * RIYO ACCESS — one place for every permission (see docs/TRIO_VISUAL_REFINEMENT_REPORT.md §9–13).
 *
 * ONE SETUP. CLEAR PURPOSE. USER CHOICE. QUIET OPERATION.
 * - Riyo asks only here (and on the last onboarding page, which shows this same list). Features never
 *   open a permission dialog or system screen themselves: without access they say so calmly and
 *   offer "Review access", which comes here.
 * - Only permissions for features that exist today. Nothing for the future.
 * - Purpose first ("Your schedule"), the Android name only as detail.
 * - Once you decide, Riyo remembers: a refusal is never asked again from inside a feature, and a
 *   permission Android has blocked is sent to Android's own settings instead of re-asking.
 */

/** Each kind of access Riyo can use today, described by purpose. Order = the order shown. */
enum class AccessKind(
    val title: String,
    /** One line: what it lets Riyo do. */
    val line: String,
    val what: String,
    val why: String,
    val where: String,
    val privacy: String,
    /** The Android runtime permission, or null for special access granted in Android's settings. */
    val permission: String?,
    /** Runtime permission only exists from this Android version (older versions grant it at install). */
    val sinceSdk: Int = 0,
    /** Riyo's core: without it there is little to show. Everything else is optional. */
    val core: Boolean = false,
) {
    NOTIFICATIONS(
        "Your notifications", "Understand what deserves your attention",
        what = "Notifications as they arrive: which app, the title and text, and whether you opened, swiped or cleared them.",
        why = "So Home can show the few things that need you and keep the rest quiet.",
        where = "Home, Dio, History.",
        privacy = "Processed on this phone. Riyo can't reply, block or send anything.",
        permission = null, core = true,
    ),
    PHONE_USAGE(
        "Your phone use", "Understand how you use your phone",
        what = "Android's usage records: which app was in front, when, and for how long. Never what's on the screen.",
        why = "So Fio can show your rhythm and Tio can grow from your real days.",
        where = "Fio, Tio and Home.",
        privacy = "Counted on this phone. Compared only with you.",
        permission = null,
    ),
    HEALTH(
        "Your sleep and movement", "Let Tio see real sleep, steps and exercise",
        what = "From Health Connect, only what you allow: sleep sessions, steps and exercise sessions, as daily totals.",
        why = "So Tio's rest, rhythm and movement are measured, not estimated from your phone.",
        where = "Tio (roots, the light along them, body branch) and \"Your tree, in words\".",
        privacy = "Read on this phone, never written, never sent anywhere. No heart rate. Riyo never diagnoses.",
        permission = null,
    ),
    ALERTS(
        "Riyo's own reminders", "Let Riyo tell you about things you asked for",
        what = "Permission for Riyo to post its own notifications.",
        why = "Reminders you set, the calm summary if you turn it on, and birthdays you saved.",
        where = "Reminders, calm summary, People.",
        privacy = "Never message text on the lock screen. At most what you asked for.",
        permission = "android.permission.POST_NOTIFICATIONS", sinceSdk = 33,
    ),
    CALENDAR(
        "Your schedule", "Understand a moment that was a calendar event",
        what = "Whether an event in your calendar overlapped a moment Lio noticed.",
        why = "So Lio can ask a better question (\"Was this the team lunch?\").",
        where = "Lio, only if you turn calendar on there.",
        privacy = "Read when needed; event titles are never stored.",
        permission = "android.permission.READ_CALENDAR",
    ),
    CONTACTS(
        "Important people", "Know birthdays and saved contacts",
        what = "Names, birthdays and anniversaries saved in your contacts.",
        why = "So People can remember birthdays, and Home can tell a saved contact from a stranger. " +
            com.riyo.app.domain.engine.ContactsOnlyCopy.ACCESS_PURPOSE,
        // owner-approved wording 24 Oct (A19_STRINGS_APPROVAL_SHEET_V2): the added "choosing people for Contacts only" in the where line.
        where = "People, saved-contact recognition in Settings, and choosing people for Contacts only.",
        privacy = "Read on this phone when needed. Riyo never changes your contacts.",
        permission = "android.permission.READ_CONTACTS",
    ),
    STEPS(
        "Your steps", "Let Tio's body branch grow from your steps",
        what = "Your phone's step counter, as counts per hour.",
        why = "So Tio can show movement alongside phone use.",
        where = "Tio (Body branch).",
        privacy = "Counts only, on this phone.",
        permission = "android.permission.ACTIVITY_RECOGNITION", sinceSdk = 29,
    ),
    PLACE(
        "Your sun", "Show your real sunrise and sunset",
        what = "One rough position (about 10 km), taken once.",
        why = "So Tio's sky follows your real sun.",
        where = "Tio's sky.",
        privacy = "Never a trail or a place name. Rounded and kept on this phone.",
        permission = "android.permission.ACCESS_COARSE_LOCATION",
    ),
    /** Contract v2.3 #53 (DRAFT wording): never offered at onboarding; Lio sends you here when you first record a voice note. */
    MICROPHONE(
        "Your voice notes", "Record a short voice note on a Moment",
        what = "The microphone, only while you record a voice note on a Moment (a minute at most).",
        why = "So a Moment can keep your voice as well as your words.",
        where = "Lio, only when you tap Record.",
        privacy = "Kept sealed on this phone. Never transcribed, analysed or sent anywhere.",
        permission = "android.permission.RECORD_AUDIO",
    ),
    BATTERY(
        "Keep running", "Stop Android from pausing Riyo in the background",
        what = "An exception from battery optimisation, set in Android's settings.",
        why = "Some phones stop background apps; then Riyo misses notifications.",
        where = "Everywhere Riyo listens.",
        privacy = "Riyo does very little in the background; it doesn't use the internet.",
        permission = null,
    ),
}

/** Where an access stands. Android tells "denied" from "blocked" only after asking; Riyo remembers it asked. */
enum class AccessStatus(val label: String) {
    ON("On"),
    NOT_SET("Not set up"),
    OFF("Off"),
    /** Refused again, or set to "Don't ask again": only Android's settings can change it now. */
    BLOCKED("Off in Android settings"),
    /** This phone doesn't have it (no step counter), or it's granted automatically on this Android. */
    NOT_NEEDED("Not needed on this phone"),
}

/** What tapping a row does. Only the access screen ever performs these. */
enum class AccessStep { ASK, OPEN_SPECIAL_SETTINGS, OPEN_APP_SETTINGS, NONE }

object AccessPolicy {
    /**
     * @param granted Android says it's granted.
     * @param applicable the phone has the feature and the Android version needs the permission.
     * @param asked Riyo has shown the request for it before (remembered across launches).
     * @param canAskAgain Android would still show the dialog (shouldShowRequestPermissionRationale,
     *   or never asked). Only meaningful for runtime permissions.
     * @param runtime asked with Android's dialog on this phone ([AccessKind.permission] and
     *   [AccessKind.sinceSdk]); otherwise it lives in Android's settings.
     */
    fun status(granted: Boolean, applicable: Boolean, asked: Boolean, canAskAgain: Boolean, runtime: Boolean): AccessStatus = when {
        !applicable -> AccessStatus.NOT_NEEDED
        granted -> AccessStatus.ON
        !runtime -> if (asked) AccessStatus.OFF else AccessStatus.NOT_SET
        !asked -> AccessStatus.NOT_SET
        canAskAgain -> AccessStatus.OFF
        else -> AccessStatus.BLOCKED
    }

    fun step(status: AccessStatus, runtime: Boolean): AccessStep = when {
        status == AccessStatus.NOT_NEEDED -> AccessStep.NONE
        !runtime -> AccessStep.OPEN_SPECIAL_SETTINGS                         // also "Manage" when on: it's turned off there too
        status == AccessStatus.ON -> AccessStep.NONE
        status == AccessStatus.BLOCKED -> AccessStep.OPEN_APP_SETTINGS
        else -> AccessStep.ASK
    }

    /** The button on a row. */
    fun action(status: AccessStatus, runtime: Boolean): String? = when (step(status, runtime)) {
        AccessStep.ASK -> "Allow"
        AccessStep.OPEN_APP_SETTINGS -> "Open Android settings"
        AccessStep.OPEN_SPECIAL_SETTINGS -> if (status == AccessStatus.ON) "Manage" else "Turn on"
        AccessStep.NONE -> null
    }

    /** The key Riyo remembers "asked" under (in the existing noticed/declined store). */
    fun askedKey(kind: AccessKind) = "access:asked:${kind.name}"

    /** The calm line a feature shows when it lacks access. Never a request; "Review access" comes here. */
    fun missing(kind: AccessKind): String = when (kind) {
        AccessKind.NOTIFICATIONS -> "Riyo is waiting for notification access."
        AccessKind.PHONE_USAGE -> "Phone usage data isn't available yet."
        AccessKind.HEALTH -> "Riyo doesn't have your sleep and movement from Health Connect."
        AccessKind.ALERTS -> "Riyo can't post its own reminders yet; you'll still see them here."
        AccessKind.CALENDAR -> "Riyo doesn't have your schedule."
        AccessKind.CONTACTS -> "Riyo doesn't have your contacts."
        AccessKind.STEPS -> "Riyo doesn't have your steps."
        AccessKind.PLACE -> "Riyo doesn't know your sun yet; the sky is approximate."
        AccessKind.MICROPHONE -> "Riyo can't use the microphone yet."
        AccessKind.BATTERY -> "Android may pause Riyo in the background."
    }
}
