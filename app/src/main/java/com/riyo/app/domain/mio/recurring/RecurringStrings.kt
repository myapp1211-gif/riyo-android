package com.riyo.app.domain.mio.recurring

import java.time.LocalDate

/**
 * WORDING STATUS (owner, 23 Oct): APPROVED = D1 to D13 of the wording decisions and the remaining rows 5.1, 5.6 to 5.9, 5.11, 5.13, 5.15, 5.16,
 * 5.18 to 5.24, 5.27 to 5.29, 5.34 to 5.38, 3.13, 4.6, 4.13, 4.14, 11.3 to 11.5, 12.1 of USER_VISIBLE_WORDING_REVIEW_2026-10-23: the
 * functions and constants for those rows below are "owner-approved wording 23 Oct". STILL PROPOSED (not approved, listed in the build
 * report): [autopayMayBeEnabled] (5.12), the AutoPay and suggestion buttons (5.14, 5.30, in RecurringUiStrings), [lastPayment] (5.25),
 * [suggestion] (5.30), the confirmation-sheet arrangement (5.31), 5.32, 5.33, 5.39 to 5.42 and the Register/Detail labels in RecurringUiStrings.
 *
 * (Older note) PROPOSED WORDING (A22 section 9). Not approved copy: the final consent and privacy words are shown to the owner before shipping.
 * Predictions are "Expected around", never a promise. Nothing here accuses ("you forgot"), names a cause, or says what Riyo cannot do.
 */
object RecurringStrings {
    private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    /** "23 Nov": a fixed, locale-free day format (no year, no time of day). */
    fun day(d: LocalDate): String = "${d.dayOfMonth} ${MONTHS[d.monthValue - 1]}"

    fun expected(d: LocalDate, basedOnOwner: Boolean): String =
        "Expected around ${day(d)}" + if (basedOnOwner) " (based on what you said)" else ""
    fun announced(d: LocalDate) = "Announced in an alert on ${day(d)}"
    /** Whether an expected line is the announced form (W-08), so the Detail shows no W-09 beside it (A22-16 (e); MB-2 E-15 (8)). */
    fun isAnnounced(line: String) = line.startsWith("Announced in an alert on ")
    fun pending(d: LocalDate, graceDays: Int) = "Expected around ${day(d)}. Riyo waits $graceDays days before it asks."
    fun notObserved(name: String) = "$name payment hasn't appeared yet."
    fun lastPayment(d: LocalDate) = "Last payment ${day(d)}"
    fun latePayment(d: LocalDate) = "Payment seen on ${day(d)}."
    /** Owner-approved wording D5, 23 Oct: the owner's own form with the shop name; an observation, never a cause. */
    fun amountChanged(name: String, from: String, to: String) = "Your $name payment changed from $from to $to."
    fun afterCancelled(name: String, d: LocalDate) = "A payment from $name appeared on ${day(d)} after you marked it cancelled."
    fun noticeSeen(d: LocalDate) = "An AutoPay alert was seen on ${day(d)}. Riyo hasn't seen the payment itself."
    fun autopayActive(name: String) = "You have an active AutoPay for $name."
    fun autopayStatus(status: AutopayStatus, confirmed: LocalDate?): String = when (status) {
        AutopayStatus.ACTIVE -> "AutoPay: Active" + (confirmed?.let { " (you confirmed ${day(it)})" } ?: "")
        AutopayStatus.INACTIVE -> "AutoPay: Turned off" + (confirmed?.let { " (you said ${day(it)})" } ?: "")
        AutopayStatus.UNKNOWN -> "AutoPay: Unknown"
    }
    fun autopayMayBeEnabled(name: String) = "AutoPay may be enabled for $name."
    fun autopaySuggestion(name: String, d: LocalDate) = "Riyo saw an alert that mentions AutoPay for $name on ${day(d)}. Is this an active AutoPay?"
    /** MB-2 W-52 (UNAPPROVED, batch): the count is dropped (G-10, OQ-2) and the gap is a noun, "about a month apart" (E-9, IN-1). */
    fun suggestion(name: String, intervalNoun: String) = RouteBWords.fill("W-52", "name" to name, "interval" to intervalNoun)

    // ---------------------------------------------------------------- MB-2 Route B words (RouteBWords; UNAPPROVED until the batch line)

    /** W-54 (Subscriptions list and a Detail opened from it) and W-63 (the AutoPay list, Q6-5): a name while hidden. */
    fun hiddenSubscription(n: Int, total: Int) = RouteBWords.fill("W-54", "n" to "$n", "N" to "$total")
    fun hiddenAutopay(n: Int, total: Int) = RouteBWords.fill("W-63", "n" to "$n", "N" to "$total")
    /** W-58: a suggestion's name while hidden. */
    fun hiddenPossibleSubscription(n: Int, total: Int) = RouteBWords.fillPart("W-58", "subscription", "n" to "$n", "N" to "$total")
    fun hiddenPossibleAutopay(n: Int, total: Int) = RouteBWords.fillPart("W-58", "autopay", "n" to "$n", "N" to "$total")
    /** W-62: the hidden form of W-18. */
    val QUESTION_HIDDEN get() = RouteBWords.t("W-62")
    /** W-56: the interval line, with no count. */
    fun youSaid(intervalWord: String) = RouteBWords.fillPart("W-56", "said", "interval" to intervalWord)
    fun looks(intervalWord: String) = RouteBWords.fillPart("W-56", "looks", "interval" to intervalWord)
    /** W-57, from the notices read this visit. */
    fun lastAlertSeen(d: LocalDate) = RouteBWords.fill("W-57", "day" to day(d))
    /** W-60 (optional, Q-7 a). */
    val CANCELLED_BUT_AUTOPAY_ACTIVE get() = RouteBWords.t("W-60")
    /** W-61 (optional, Q-7 a). */
    val OTHER_CURRENCY get() = RouteBWords.t("W-61")
    /** W-83: the hidden forms of W-52 and W-17, keeping the "Riyo saw" label (K-2). */
    fun suggestionHidden(intervalNoun: String) = RouteBWords.fillPart("W-83", "payments", "interval" to intervalNoun)
    fun autopaySuggestionHidden(d: LocalDate) = RouteBWords.fillPart("W-83", "alert", "day" to day(d))
    /** W-78: "Why am I seeing this?" and its two evidence sentences (A22-10's own example, without a count). */
    val WHY_TITLE get() = RouteBWords.fillPart("W-78", "title")
    fun whyPayments(days: List<LocalDate>, intervalNoun: String) = RouteBWords.fillPart("W-78", "payments", "days" to days.joinToString(", ") { day(it) }, "interval" to intervalNoun)
    fun whyAlert(d: LocalDate) = RouteBWords.fillPart("W-78", "alert", "day" to day(d))
    /** W-85: a shop with two payments about a month apart (W-21 composed); hidden "Another shop {n}". */
    fun twoPayments(name: String) = RouteBWords.fillPart("W-85", "shown", "name" to name)
    fun twoPaymentsHidden(n: Int) = RouteBWords.fillPart("W-85", "hidden", "n" to "$n")
    /** W-88 (OQ-5 a): a dated fits-more-than-one line. */
    fun fitsMoreThanOneOn(d: LocalDate) = RouteBWords.fill("W-88", "day" to day(d))
    /** W-89 (OQ-3 a): the tag on an observed history entry. */
    val SEEN_IN_AN_ALERT get() = RouteBWords.t("W-89")
    /** W-36: the group of kept records whose own name gives no Q-I key (RK-2). */
    val CANT_MATCH get() = RouteBWords.t("W-36")
    /** W-82: the AutoPay-wording note A22-R2-10 (a) requires on the Subscriptions section. */
    val AUTOPAY_WORDING_NOTE get() = RouteBWords.t("W-82")
    /** W-81: MIO Home's question slot on Route B (inert: no coverage source exists). */
    val SLOT_INERT get() = RouteBWords.t("W-81")
    /** W-87: the Privacy line R3C (3) requires. */
    val PRIVACY_CANCELLED_KEPT get() = RouteBWords.t("W-87")

    /** Owner-approved wording D6, 23 Oct (A22 R3): the missing-payment question names the subscription. */
    fun question(name: String) = "Did you cancel your $name subscription?"
    const val ANSWER_CANCELLED = "Yes, I cancelled it"
    const val ANSWER_STILL = "No, still subscribed"
    const val ANSWER_NOT_SURE = "Not sure"
    /** A22 R3: asked once, right after "Yes, I cancelled it". */
    fun removeNow(name: String) = "Remove $name from your list now?"
    const val REMOVE = "Remove"
    const val KEEP_AS_CANCELLED = "Keep as cancelled"
    const val SECTION_CANCELLED = "Cancelled"
    const val NOT_ENOUGH_HISTORY = "Not enough history kept to tell."
    const val NOT_WATCHING = "Riyo wasn't watching for part of this time, so it can't tell."
    const val MAY_INCLUDE_DUPLICATE = "May include a duplicate"
    const val FITS_MORE_THAN_ONE = "This payment fits more than one of your subscriptions."
    const val YOU_ADDED_THIS = "You added this"
    const val KEPT_BECAUSE = "This history is kept because you chose to keep this record."
    const val CANNOT_ACT = "Riyo can't change or stop an AutoPay. To stop one, use your bank or the app you pay in."
    /** Owner-approved wording D5, 23 Oct. The number is the configured grace days, never a literal. */
    fun noHolidayCalendar(graceDays: Int) = "Riyo doesn't know bank holidays, so it waits $graceDays days before it asks."
    /** Owner-approved wording D7, 23 Oct: the Detail line for any interval. The day carries the year when it is not the current year. */
    fun keptBackTo(oldest: LocalDate, today: LocalDate) = "Riyo keeps payments back to " + (if (oldest.year == today.year) day(oldest) else "${day(oldest)} ${oldest.year}")
    /** Owner-approved wording D7, 23 Oct (Privacy page). */
    const val PRIVACY_PAYMENTS_KEPT = "A record keeps its last 6 payments. For a record that repeats rarely, such as a yearly one, those 6 payments can reach back about six years."
    /** Owner-approved wording D4, 23 Oct (Privacy page): replaces the older absolute line. */
    const val PRIVACY_RECORDS = "Riyo makes a subscription or AutoPay record only when you choose to keep one or add one yourself. A record keeps its shop name, usual amount, how often it repeats, the day and amount of its last 6 payments (including any you add) and your answers, encrypted on this phone, until you remove it. This is separate from the notification text Riyo keeps for the days you choose, and from monthly totals if you switch them on."
    /**
     * What the matching of shop names does, and does not do: signed M5 R6 RK-4 replaces the D8 note of 23 Oct with the owner's
     * P2-C-1 Rev 1 sentences, approved by name (L2496 item 7; line 33 of MIO_P2_CUSTOM_MATCHING_DISCLOSURE_PROPOSAL_2026-11-07.md,
     * sha256 6afbdb3f8f57a9e05122cb3a442a0837f82c3595ac225396bb8be3a84ed43816), word for word. All five sentences (MB-2 E-14,
     * RK-4): the fifth ("A monthly subscription often needs you to add it, and you can add its payments by hand.") was to appear only
     * once the add-by-hand screens exist (the owner's D8 line), and MB-2 builds them (ui/mio/recurring/RecurringForms.kt).
     */
    const val UNLISTED_MERCHANT_NOTE = "Riyo can only suggest what it has seen in alerts it still keeps. To match payments with your list, Riyo matches shop names after ignoring letter case and trimming or collapsing whitespace. Punctuation and company suffixes must match. Riyo has no list of well-known shop names and does not check who a shop is, so it may miss a payment or show the same shop twice when an alert writes its name differently. A monthly subscription often needs you to add it, and you can add its payments by hand."
    /** Owner-approved wording D13, 23 Oct: the one-way code, as it really lives (the day is refreshed; at most 200 codes). */
    const val PRIVACY_ONE_WAY_CODE = "Riyo keeps only a one-way code of the shop and a day. The day is the day you removed it, refreshed each time Riyo would otherwise suggest that shop. Riyo deletes the code 180 days after that day, and keeps at most 200 such codes."
    const val PRIVACY_ONE_WAY_GUESS = "A one-way code can't be read back, but someone who can open Riyo's data on this phone could test a guessed shop name against it. Reset learning and Erase everything remove these codes; Delete history keeps them."
    const val NOT_A_SUBSCRIPTION_NOTE = "Riyo keeps a one-way code of this shop so it does not suggest it again. See Privacy for how long."
    /**
     * MB-2 (K-4): W-91 replaces the approved D13 companion "Riyo will not suggest those again until you reset learning.", which is
     * false because Remove all stores no code. UNAPPROVED (batch) until the owner's line names it.
     */
    val REMOVE_ALL_NOTE get() = RouteBWords.t("W-91")
    /**
     * Owner-approved wording D3 (the A22 part), 23 Oct: what Delete history says about records, in Mio as before MB-2. Its new use in the
     * Privacy page's Delete history dialog (MB-2 S-15) is W-33, UNAPPROVED pending re-approval by name (Q7), as RouteBWords says;
     * that use is not approved by D3.
     */
    const val DELETE_HISTORY_KEEPS_RECORDS = "Your subscription and AutoPay records are kept. You can remove them in Mio."
    /** Owner-approved wording 3.13 (23 Oct): the short linkage sentence on the confirmation sheet. */
    const val LINKAGE_TOTALS_SHORT = "Together with monthly totals, a single payment's amount could be matched to this shop by someone who can open Riyo's data on this phone."
    /** A22 R3 (signed): the Cancelled section text. */
    const val CANCELLED_KEPT = "Kept until you remove it"
    const val SECTION_SUBSCRIPTIONS = "Subscriptions"
    const val SECTION_AUTOPAY = "AutoPay"
}
