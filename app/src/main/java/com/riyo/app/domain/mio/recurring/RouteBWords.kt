package com.riyo.app.domain.mio.recurring

/**
 * Mio MB-2 (plan R5 section 7; Route B specification R3 section 4.1, sha256 562e6113...): every word a Route B screen shows, by id,
 * with its approval status. One table, so nothing unlisted ships (T-18) and the approval batch is exactly the plan's list.
 *
 *  - APPROVED: owner-approved words that Route B cites and does not re-ask (W-01 to W-32 and W-66; plan section 7).
 *  - UNAPPROVED: the batch of 63 items (57 W-ids, DR-01, BD-01, IN-1 and the spoken labels SL-07, SL-09, SL-14). Each is built with the
 *    specification's words and is marked UNAPPROVED here until the owner's batch line names it. NOTHING is installed while any entry
 *    is UNAPPROVED (the install line and T-18).
 *
 * Placeholders: {name}, {day}, {days}, {n}, {N}, {interval}, {X}, {Y}. A hidden name ("Subscription n of N", "AutoPay n of N") is
 * substituted as is, and a hidden amount is W-03 (W-93's rule). W-86 is NOT in the table (flagged, spec M-6/N-L3): S-16 is built
 * without it. W-37 is withdrawn; W-50 and W-69 are not needed after OQ-5 a and OQ-4 a.
 */
object RouteBWords {
    enum class Status { APPROVED, UNAPPROVED }

    /** One shown string: its id, a part name when one id has several strings, the words, and the approval status. */
    data class Word(val id: String, val part: String, val text: String, val status: Status)

    private fun a(id: String, part: String, text: String) = Word(id, part, text, Status.APPROVED)
    private fun u(id: String, part: String, text: String) = Word(id, part, text, Status.UNAPPROVED)

    val ALL: List<Word> = listOf(
        // ------------------------------------------------------------ approved, cited (not re-asked)
        a("W-01", "show", "Show amounts"), a("W-01", "hide", "Hide amounts"),
        a("W-02", "show", "Show amounts also shows shop names."), a("W-02", "hide", "Hide amounts also hides shop names."),
        a("W-03", "", "••••"),
        a("W-04", "subscriptions", "Subscriptions"), a("W-04", "autopay", "AutoPay"),
        a("W-05", "", "MIO Workspace"),
        a("W-06", "", "MIO Home"),
        a("W-07", "", "Expected around {day}"), a("W-07", "owner", "Expected around {day} (based on what you said)"),
        a("W-08", "", "Announced in an alert on {day}"),
        a("W-09", "", "Expected around {day}. Riyo waits {n} days before it asks."),
        a("W-10", "", "{name} payment hasn't appeared yet."),
        a("W-12", "", "Your {name} payment changed from {X} to {Y}."),
        a("W-13", "", "A payment from {name} appeared on {day} after you marked it cancelled."),
        a("W-14", "", "An AutoPay alert was seen on {day}. Riyo hasn't seen the payment itself."),
        a("W-15", "", "You have an active AutoPay for {name}."),
        a("W-16", "active", "AutoPay: Active (you confirmed {day})"), a("W-16", "off", "AutoPay: Turned off (you said {day})"), a("W-16", "unknown", "AutoPay: Unknown"),
        a("W-17", "", "Riyo saw an alert that mentions AutoPay for {name} on {day}. Is this an active AutoPay?"),
        a("W-18", "", "Did you cancel your {name} subscription?"),
        a("W-19", "cancelled", "Yes, I cancelled it"), a("W-19", "still", "No, still subscribed"), a("W-19", "unsure", "Not sure"),
        a("W-20", "question", "Remove {name} from your list now?"), a("W-20", "remove", "Remove"), a("W-20", "keep", "Keep as cancelled"), a("W-20", "cancelled", "Cancelled"),
        a("W-21", "", "Not enough history kept to tell."),
        a("W-22", "", "Riyo wasn't watching for part of this time, so it can't tell."),
        a("W-23", "duplicate", "May include a duplicate"), a("W-23", "fits", "This payment fits more than one of your subscriptions."), a("W-23", "added", "You added this"),
        a("W-24", "", "This history is kept because you chose to keep this record."),
        a("W-25", "", "Riyo can't change or stop an AutoPay. To stop one, use your bank or the app you pay in."),
        a("W-26", "", "Riyo doesn't know bank holidays, so it waits {n} days before it asks."),
        a("W-27", "", "Riyo keeps payments back to {day}"),

        // ------------------------------------------------------------ the batch (UNAPPROVED until the owner's line names each)
        // S: signed words or re-approval
        u("W-33", "", "Your subscription and AutoPay records are kept. You can remove them in Mio."),
        u("W-34", "", "Kept until you remove it"),
        u("W-35", "", "Remove all subscription and AutoPay records"),
        u("W-36", "", "Riyo can't match new payments to this record by name"),
        // P: proposed in code
        u("W-38", "", "Amount hidden"),
        u("W-39", "subscriptions", "Subscriptions you keep"), u("W-39", "autopay", "AutoPays you keep"),
        u("W-40", "subscriptions", "Possible subscriptions"), u("W-40", "autopay", "Possible AutoPays"),
        u("W-41", "keep", "Keep this"), u("W-41", "not", "Not a subscription"), u("W-41", "later", "Not now"),
        u("W-42", "yes", "Yes, keep it"), u("W-42", "off", "It's turned off"), u("W-42", "not", "Not an AutoPay"),
        u("W-43", "add", "Add by hand"), u("W-43", "payment", "Add a payment"),
        u("W-44", "", "Edit name, amount or how often"),
        u("W-45", "", "You haven't kept any subscriptions. Riyo may suggest one when the alerts it still keeps show a pattern, or you can add one yourself."),
        u("W-46", "", "You've reached {n} kept records. Remove one to add another."),
        u("W-47", "title", "Remove all subscription and AutoPay records?"), u("W-47", "remove", "Remove all"), u("W-47", "cancel", "Cancel"),
        u("W-48", "", "Keep {name} in your Subscriptions?"),
        u("W-49", "usual", "Usual amount"), u("W-49", "history", "History"), u("W-49", "extra", "Extra payment in the same period"),
        u("W-51", "", "Last payment {day}"),
        u("W-52", "", "Riyo saw payments to {name} about a {interval} apart. Keep it in your Subscriptions?"),
        u("W-53", "weekly", "weekly"), u("W-53", "fortnightly", "fortnightly"), u("W-53", "monthly", "monthly"), u("W-53", "quarterly", "quarterly"), u("W-53", "yearly", "yearly"),
        u("W-54", "", "Subscription {n} of {N}"),
        u("W-55", "active", "Active"), u("W-55", "said", "You said it's active"),
        u("W-56", "said", "You said {interval}"), u("W-56", "looks", "Looks {interval}, from the payments you've kept"),
        u("W-57", "", "Last AutoPay alert seen {day}"),
        u("W-58", "subscription", "Possible subscription {n} of {N}"), u("W-58", "autopay", "Possible AutoPay {n} of {N}"),
        u("W-59", "amount", "₹{X}"), u("W-59", "day", "{day}"),
        u("W-60", "", "You marked this cancelled. You told Riyo its AutoPay is active."),
        u("W-61", "", "Payments in another currency are not tracked."),
        // N: new
        u("W-62", "", "Did you cancel this subscription?"),
        u("W-63", "", "AutoPay {n} of {N}"),
        u("W-64", "", "Opening your records…"),
        u("W-65", "", "Riyo couldn't check the alerts it keeps just now, so no suggestions are shown. That doesn't mean there are none."),
        u("W-67", "", "This record is no longer on your list."),
        u("W-68", "", "Remove {name}? Its kept payments are deleted too. This can't be undone, and Riyo may suggest it again later."),
        u("W-70", "", "Keep {name} in your AutoPay list?"),
        u("W-71", "name", "Name"), u("W-71", "amount", "Amount"), u("W-71", "often", "How often"), u("W-71", "day", "Day"),
        u("W-71", "status", "AutoPay status"), u("W-71", "active", "Active"), u("W-71", "off", "Turned off"),
        u("W-72", "save", "Save"), u("W-72", "cancel", "Cancel"),
        u("W-73", "", "A name can't contain @."),
        u("W-74", "", "Add a name to keep this record."),
        u("W-75", "", "Use a shop name of up to 60 characters, not a phone number or a number on its own."),
        u("W-76", "", "Add the amount you pay."),
        u("W-77", "", "Riyo's suggestion"),
        u("W-78", "title", "Why am I seeing this?"), u("W-78", "payments", "Riyo saw payments to this shop on {days}, about a {interval} apart."),
        u("W-78", "alert", "Riyo saw an alert that mentions AutoPay for this shop on {day}."),
        u("W-79", "", "You haven't kept any AutoPays. Riyo may suggest one when it sees an AutoPay alert it still keeps, or you can add one yourself."),
        u("W-80", "", "Nothing was deleted. Riyo couldn't finish, so everything is as it was."),
        u("W-81", "", "Riyo can't yet tell which days it was watching, so it doesn't ask about payments that haven't appeared."),
        u("W-82", "", "Some payments can't be seen: an alert that mentions AutoPay or a mandate is read as a notice, not a payment. You can add those payments by hand."),
        u("W-83", "payments", "Riyo saw payments to this shop about a {interval} apart. Keep it in your Subscriptions?"),
        u("W-83", "alert", "Riyo saw an alert that mentions AutoPay for this shop on {day}. Is this an active AutoPay?"),
        u("W-84", "", "Riyo couldn't save this. Nothing was changed."),
        u("W-85", "shown", "{name}: Not enough history kept to tell."), u("W-85", "hidden", "Another shop {n}: Not enough history kept to tell."),
        u("W-87", "", "A subscription you mark cancelled and keep stays, with its payments, until you remove it."),
        u("W-88", "", "{day}: This payment fits more than one of your subscriptions."),
        u("W-89", "", "Seen in an alert"),
        u("W-90", "", "Change AutoPay status"),
        u("W-91", "", "This deletes every subscription and AutoPay record and the payments they keep. This can't be undone, and Riyo may suggest these shops again. Your \"Not a subscription\" and \"Not an AutoPay\" answers are kept. See Privacy for how long."),
        u("W-92", "", "All stored notifications are permanently deleted from this phone. Rules and learning are kept."),
        u("W-93", "", "{name} as its hidden form, and •••• for an amount, in an approved string that has no hidden form of its own"),
        u("W-94", "one", "Riyo couldn't remove this. Nothing was deleted."), u("W-94", "all", "Riyo couldn't remove these records. Nothing was deleted."),
        // D: drawn
        u("DR-01", "", "To change the name or amount, go back and turn on Show amounts."),
        // BD: drafted by the builder for a drawn element that has no words of its own (the fix-and-screens re-check, H-3: the Day of
        // Add a payment is a text field, V-13, so an unreadable day or one after today needs a refusal; spec S-08 names none)
        u("BD-01", "", "Type a day such as 20 Nov, not after today."),
        // IN: the gap nouns inside W-52, W-78 and W-83
        u("IN-1", "weekly", "week"), u("IN-1", "fortnightly", "fortnight"), u("IN-1", "monthly", "month"), u("IN-1", "quarterly", "quarter"), u("IN-1", "yearly", "year"),
        // SL: spoken only
        u("SL-07", "", "Opens the record."),
        u("SL-09", "collapsed", "collapsed"), u("SL-09", "expanded", "expanded"),
        u("SL-14", "", "Deleting"),
    )

    private val byKey: Map<Pair<String, String>, Word> = ALL.associateBy { it.id to it.part }

    /** The words of [id] (and [part]); a missing entry is a programming error, never a silent blank. */
    fun t(id: String, part: String = ""): String = requireNotNull(byKey[id to part]) { "Route B word $id/$part is not in the table" }.text

    /** [t] with its placeholders filled, e.g. fill("W-46", "n" to "50"). */
    fun fill(id: String, vararg values: Pair<String, String>): String = fillPart(id, "", *values)

    /** [fill] for one part of an id, e.g. fillPart("W-56", "said", "interval" to "monthly"). */
    fun fillPart(id: String, part: String, vararg values: Pair<String, String>): String =
        values.fold(t(id, part)) { s, (k, v) -> s.replace("{$k}", v) }

    /** The ids still waiting for the owner's batch line. */
    val unapprovedIds: Set<String> get() = ALL.filter { it.status == Status.UNAPPROVED }.map { it.id }.toSet()
}
