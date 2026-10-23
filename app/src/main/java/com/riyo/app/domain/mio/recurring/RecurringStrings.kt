package com.riyo.app.domain.mio.recurring

import java.time.LocalDate

/**
 * PROPOSED WORDING (A22 section 9). Not approved copy: the final consent and privacy words are shown to the owner before shipping.
 * Predictions are "Expected around", never a promise. Nothing here accuses ("you forgot"), names a cause, or says what Riyo cannot do.
 */
object RecurringStrings {
    private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    /** "23 Nov": a fixed, locale-free day format (no year, no time of day). */
    fun day(d: LocalDate): String = "${d.dayOfMonth} ${MONTHS[d.monthValue - 1]}"

    fun expected(d: LocalDate, basedOnOwner: Boolean): String =
        "Expected around ${day(d)}" + if (basedOnOwner) " (based on what you said)" else ""
    fun announced(d: LocalDate) = "Announced in an alert on ${day(d)}"
    fun pending(d: LocalDate, graceDays: Int) = "Expected around ${day(d)}. Riyo waits $graceDays days before it asks."
    fun notObserved(name: String) = "$name payment hasn't appeared yet."
    fun lastPayment(d: LocalDate) = "Last payment ${day(d)}"
    fun latePayment(d: LocalDate) = "Payment seen on ${day(d)}."
    fun amountChanged(from: String, to: String) = "Your payment changed from $from to $to."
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
    fun suggestion(n: Int, name: String, interval: String) = "Riyo saw $n payments to $name about a $interval apart. Keep it in your Subscriptions?"

    /** A22 R3 wording (owner): the missing-payment question names the subscription. */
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
    const val NO_HOLIDAY_CALENDAR = "Riyo doesn't know bank holidays or weekends, so it waits a few days before it asks."
    /** Disclosure the screens must show (A22 R2): a yearly record keeps six payments, however long that takes. */
    const val YEARLY_DISCLOSURE = "A yearly record can keep up to about six years of payments."
    const val SECTION_SUBSCRIPTIONS = "Subscriptions"
    const val SECTION_AUTOPAY = "AutoPay"
}
