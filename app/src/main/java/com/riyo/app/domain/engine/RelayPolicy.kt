package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import com.riyo.app.domain.model.ShadeReaction

/*
 * RIYO RELAY — delegated delivery (Contract v4, Decision 1; signed V4 Amendment A14, MC-5). After the switch-on (§2.9),
 * Riyo moves every collected notification posted since (§2.3) that §2.2 does not keep on the phone: it presents it instead
 * of the original, at most one visible presentation per instance, posted and confirmed before the original is cleared,
 * never re-posted for the same instance. It is not Riyo speaking. "Don't collect" and Pause are the only user controls.
 *
 *   KEEP_ON_PHONE    not relayed; the original stays (and the reason says why)
 *   ALERT            what Riyo surfaces as NOW, anything on your priority list (1-B), and §2.4(iii) financial alerts
 *   BUNDLE           everything else that moves: counted in Riyo's one quiet summary (§2.5; kept-quiet items too)
 *   ALREADY_RELAYED  the app re-posted something Riyo already presented: the copy goes, nothing new is posted
 *
 * Safety is decided before anything chosen or learned.
 */

enum class RelayKind { KEEP_ON_PHONE, ALERT, BUNDLE, ALREADY_RELAYED }

/** [clause]: for KEEP_ON_PHONE, the A14 clause as a fixed code ("2.2a_code", "2.8_bill"…); never content. Empty otherwise. */
data class RelayDecision(val kind: RelayKind, val reason: String, val clause: String = "")

/** One of the original's action buttons, read from Android in memory only (never stored): its title, semantic action, reply. */
data class RelayAction(val title: String, val semanticAction: Int = 0, val remoteInput: Boolean = false)

/** Everything the decision needs besides the notification. */
data class RelayContext(
    /** Apps not covered. Signed A14 §2.1 has no per-app switch: the app passes none. Ignored in [pullMode]. */
    val relayOff: Set<String>,
    /** Missed calls may be relayed (never incoming or ongoing calls). Signed A14 §2.1: the app passes true. */
    val missedCalls: Boolean,
    /** Riyo can post its own notifications (permission granted, relay channels not blocked). */
    val canNotify: Boolean,
    val mode: AttentionMode,
    val rules: List<Rule>,
    /** Android's category for the original, and whether it is ongoing (a call in progress, a timer…). */
    val androidCategory: String?,
    val ongoing: Boolean,
    /** Another item still showing under the same Android notification stays on the phone (A14: a code in the same chat). */
    val sharesWithProtected: Boolean = false,
    /** Riyo surfaces this item as NOW right now (the attention planner and the mode agree). */
    val surfacedNow: Boolean = false,
    /** This instance was already presented by a relay (posted, or posted and removed). */
    val alreadyRelayed: Boolean = false,
    /** ALERTs already sent this hour, and when this chat last alerted (for the limits). */
    val alertsThisHour: Int = 0,
    val lastAlertForChatAt: Long? = null,
    val now: Long = System.currentTimeMillis(),
    /** Contract V4 Decision 1-A: Pull mode relays every app except [pullExceptions], and counts kept-quiet items too. */
    val pullMode: Boolean = false,
    val pullExceptions: Set<String> = emptySet(),
    /**
     * DIO V1 (DD-3): the sender is KNOWN (a saved contact with recognition on, or an explicit rule; `Known.of`). Computed,
     * never stored. False = unknown or undefined, which only narrows what may alert (U-a).
     */
    val senderKnown: Boolean = false,
    /** A14 §2.2(d): Android's FLAG_NO_CLEAR is set (a listener can't remove it). */
    val nonClearable: Boolean = false,
    /** A14 §2.2(d): a foreground-service notification (media, navigation, downloads in progress). */
    val foregroundService: Boolean = false,
    /** A14 §2.3: the original was posted (or last re-posted) before relay switched on. */
    val postedBeforeRelayOn: Boolean = false,
    /** A14 §2.2(c): the original's action buttons, read at decision time only and never stored. */
    val actions: List<RelayAction> = emptyList(),
    /** A14 §2.2(b): Android did not expose the content, or Riyo can't tell (locale-independent signal; see [RedactionSignal]). */
    val contentHidden: Boolean = false,
    /** A14 §2.2(d): call style (a call even without the call category), and a full-screen intent. */
    val callStyle: Boolean = false,
    val fullScreenIntent: Boolean = false,
    /** Signed A14 §2.9: before the switch-on the app passes an empty set (nothing covered); null = switched on. */
    val chosenOnly: Set<String>? = null,
    /** A14 §2.2(d) (Phase 2 C3): a media notification (media session or MediaStyle), playing or paused, ongoing or not. */
    val media: Boolean = false,
    /** A14 §2.2(d) (Phase 2 C3): a progress or download bar (a maximum above 0, or indeterminate), with or without its category. */
    val progress: Boolean = false,
    /** A19: Contacts only is ON now (switched on and not past its end; decided by the caller from the stored setting and the clock). */
    val contactsOnly: Boolean = false,
    /** A19-4: the sender matched a person the user allowed, by the in-memory set (never a Contacts query here). Inert unless [contactsOnly]. */
    val senderAllowed: Boolean = false,
) {
    fun covers(pkg: String): Boolean = when {
        pullMode -> pkg !in pullExceptions
        chosenOnly != null -> pkg in chosenOnly
        else -> pkg !in relayOff
    }
}

object RelayPolicy {
    const val ALERTS_PER_HOUR = 12
    const val CHAT_ALERT_GAP_MS = 5 * 60_000L
    /** Something that arrived longer ago than this never pings: it bundles. */
    const val STALE_ALERT_MS = 15 * 60_000L

    /** A19: fixed, content-free codes. */
    const val CLAUSE_CONTACTS_ALLOWED = "a19_allowed"
    const val CLAUSE_CONTACTS_MISSED_CALL = "a19_missed_call"
    const val CLAUSE_CONTACTS_REMINDER = "a19_reminder_event"
    const val CONTACTS_ONLY_HELD = "Contacts only: held in Riyo"

    private val MISSED = Regex("""(?i)\bmissed (voice |video )?call""")
    /** Belt and braces for codes the extractor missed: keeping something on the phone is always safe. */
    private val CODE = Regex("""(?i)\b(otp|one[- ]time|verification|security|login|sign[- ]?in|passcode|code)\b.{0,40}?\b\d{3}[- ]?\d{3,4}\b|\b\d{3}[- ]?\d{3,4}\b.{0,30}?\b(otp|code)\b""")

    /** DIO V1, E3: the title is the call wording itself ("Missed voice call", "Incoming call"), not a person's name. */
    fun isCallWording(title: String): Boolean = MISSED.containsMatchIn(title) || CALL_WORDS.containsMatchIn(title)
    private val CALL_WORDS = Regex("""(?i)\b(incoming|outgoing|ongoing|missed|declined|rejected|unanswered)\b.*\bcall\b|\bcall (ended|missed|declined)\b""")

    fun isMissedCall(n: RiyoNotification, androidCategory: String?): Boolean =
        androidCategory == "missed_call" || (androidCategory == "call" && MISSED.containsMatchIn(n.title + " " + n.text)) ||
            MISSED.containsMatchIn(n.title)

    /** A Prioritize rule for this person, chat or app. The rules are the priority list; there is no second list. */
    fun isPriority(n: RiyoNotification, rules: List<Rule>): Boolean =
        // The most specific matching rule decides: a muted sender inside a prioritized app is not a priority. Moving to a
        // Space only files it; on a tie, Prioritize wins.
        rules.filter { it.action != RuleAction.MOVE_TO_SPACE && it.matches(n.packageName, n.sender, n.category, n.spaceId, n.conversation?.name) }
            .let { m -> val top = m.maxOfOrNull { it.specificity }; m.any { it.specificity == top && it.action == RuleAction.PRIORITIZE } }

    /**
     * A19-4: Riyo can see WHO wrote it. A group message needs a writer that is not the group's own title (the listener falls
     * back to the title as the sender when the app shows no writer); a direct message needs a sender at all.
     */
    fun senderReadable(n: RiyoNotification): Boolean {
        val s = n.sender?.trim().orEmpty()
        if (s.isEmpty()) return false
        if (!n.isGroupConversation) return true
        val group = n.conversation?.name?.trim()
        return group == null || !s.equals(group, ignoreCase = true)
    }

    private fun topRules(n: RiyoNotification, rules: List<Rule>): List<Rule> =
        rules.filter { it.action != RuleAction.MOVE_TO_SPACE && it.matches(n.packageName, n.sender, n.category, n.spaceId, n.conversation?.name) }
            .let { m -> val top = m.maxOfOrNull { it.specificity }; m.filter { it.specificity == top } }

    private fun personScope(r: Rule) = r.scope == RuleScope.SENDER || r.scope == RuleScope.CONVERSATION

    /** A19-5(e): the winning rule is a Prioritize rule for a person or a chat (not for an app or a Space). */
    fun priorityPerson(n: RiyoNotification, rules: List<Rule>): Boolean = topRules(n, rules).let { t -> t.any { it.action == RuleAction.PRIORITIZE && personScope(it) } }

    /** A19 sign sheet 5: the winning rule for this person or chat is Mute or Quiet. The mute wins over the allowed list. */
    fun mutedPerson(n: RiyoNotification, rules: List<Rule>): Boolean = topRules(n, rules).let { t ->
        t.none { it.action == RuleAction.PRIORITIZE } && t.any { (it.action == RuleAction.MUTE || it.action == RuleAction.QUIET) && personScope(it) }
    }

    /** Kept quiet: noise, routine non-conversation updates, promotions. Never relayed (they wait in Riyo). */
    fun isQuiet(n: RiyoNotification): Boolean =
        n.level == PriorityLevel.NOISE || (n.level == PriorityLevel.LOW && n.conversation == null) || Reason.PROMOTIONAL in n.reasonCodes

    /** At the safety floor: a possible fraud, a failed payment, an account-security alert. */
    fun atSafetyFloor(n: RiyoNotification): Boolean = Reason.SAFETY_FLOOR in n.reasonCodes || AttentionPlanner.isSafetyCritical(n)

    /** A14 §2.2(a): a one-time or verification code (the extractor's OTP, or the code wording above). Always stays on the phone. */
    fun isCode(n: RiyoNotification): Boolean = n.event?.type == EventType.OTP || CODE.containsMatchIn(n.title + " " + n.text)

    /**
     * A14 §2.2(f), for another item under the same Android notification ([RelayContext.sharesWithProtected]): a code, a
     * ringing or in-progress call, an alarm. Flags, buttons and Android's redaction belong to the notification itself, so they
     * are the same for every item under it and are judged on the item being moved.
     */
    fun staysOnPhone(n: RiyoNotification, androidCategory: String?): Boolean =
        isCode(n) || (androidCategory == "call" && !isMissedCall(n, androidCategory)) || androidCategory == "alarm"

    /**
     * A14 §2.2(e): emergency and operating-system notifications are not Riyo's to move: cell broadcast / wireless emergency
     * alerts, Android System, Find My Device, and all of Google Play services (account security, earthquake alerts).
     * A relay-only predicate (signed §2.12): HoldProtection, ShadeTidy, Flow Guard and Home are unchanged.
     */
    val KEEP_PACKAGES: Set<String> = setOf(
        "com.android.cellbroadcastreceiver", "com.google.android.cellbroadcastreceiver",
        "android", "com.google.android.apps.adm", "com.google.android.gms",
    )

    /** Switches the Master flips, not the user. */
    object Flags {
        /** A14 §2.8 (A14-5): bills move only after the OD-1 expiry fix is in main, reviewed and verified. */
        @Volatile var billsMove: Boolean = false
    }

    /**
     * A14 §2.8: a bill or other obligation (due, card due, EMI, autopay, renewal), by the existing detectors. A failed payment
     * is not one: it is a §2.4(iii) alert, and "due" in "failed due to insufficient balance" is a cause, not a due date (MC-5
     * rehearsal D2: an HDFC card's failed payment was held on the phone as a bill).
     */
    fun isBill(n: RiyoNotification): Boolean = n.event?.type != EventType.PAYMENT_FAILED &&
        (n.event?.type?.isDue == true || Reason.BILL_DUE in n.reasonCodes || Obligations.key(n) != null)

    /**
     * Bank and payment apps, from the classifier's own finance list (NotificationClassifier.PACKAGE_MAP; banks and UPI/payment
     * apps, not brokers or news), and its bank prefixes.
     */
    private val BANK_APPS = setOf(
        "com.sbi.lotusintouch", "com.sbi.SBIFreedomPlus", "com.snapwork.hdfc", "com.hdfcbank.payzapp", "com.csam.icici.bank.imobile",
        "com.axis.mobile", "com.msf.kbank.mobile", "com.bankofbaroda.mconnect", "com.idfcfirstbank.optimus",
        "com.google.android.apps.nbu.paisa.user", "net.one97.paytm", "com.phonepe.app", "in.org.npci.upiapp", "com.dreamplug.androidapp",
    )
    private val BANK_APP_PREFIXES = listOf("com.sbi.", "com.hdfc", "com.icici")
    /** A registered bank SMS sender ID: operator prefix + a bank's code ("AX-HDFCBK", "VM-ICICIB"; TextSignals' list). */
    private val BANK_SENDER = Regex("""(?i)\b[a-z]{2}-(${TextSignals.BANK_SENDER_CODES})\b""")

    /** A14 §2.4(iii): from a bank or payment app or a recognised bank sender ID. Anything else is an unrecognised sender. */
    fun fromBank(n: RiyoNotification): Boolean =
        n.packageName in BANK_APPS || BANK_APP_PREFIXES.any { n.packageName.startsWith(it) } ||
            BANK_SENDER.containsMatchIn(n.sender ?: "") || BANK_SENDER.containsMatchIn(n.title)

    /**
     * The bank's standard dispute footer ("Not you? Call 1800…", "If not done by you, call/SMS…"), printed on ordinary spends.
     * Owner ruling OWNER-MC5-SWITCHON-RULINGS-1016 (2): it does not by itself make an item fraud-looking or a card spend
     * unusual (§2.4(iii)). Everything from the footer's first words on is not read for the alert decision.
     */
    private val DISPUTE_FOOTER = Regex("""(?i)\b(not you\b|not (done|initiated|made|authori[sz]ed) by you|if (this|it) (was|is)n[’']?t you)""")

    /**
     * Where the dispute footer starts, or null. A footer follows the spend: it counts only after the first sentence ends. A
     * message that LEADS with the question ("Not you? Your card was just used…", "Was this not you? Login from…") is read whole.
     */
    private fun footerStart(all: String): Int? =
        DISPUTE_FOOTER.findAll(all).firstOrNull { SENTENCE_END.containsMatchIn(all.substring(0, it.range.first)) }?.range?.first
    private val SENTENCE_END = Regex("""[.!?](\s|$)|\n""")

    /** The words before the dispute footer (the whole text when there is none). */
    private fun beforeFooter(n: RiyoNotification): String {
        val all = n.title + " " + n.text
        return footerStart(all)?.let { all.substring(0, it) } ?: all
    }

    /**
     * Fraud-looking: the extractor's SUSPICIOUS, or the security-alert wording, outside the dispute footer (ruling (2)). When a
     * footer is present, only the words before it are read: a spend whose only security wording is in the footer ("Not you?
     * Report unauthorised transaction at …") is not fraud-looking.
     */
    fun fraudLooking(n: RiyoNotification): Boolean {
        val all = n.title + " " + n.text
        if (footerStart(all) == null) return n.event?.type == EventType.SUSPICIOUS || TextSignals.extract(n.title, n.text).securityAlert
        return TextSignals.extract("", beforeFooter(n)).securityAlert
    }

    private val CARD = Regex("""(?i)\bcard\b""")
    private val SPEND = Regex("""(?i)\b(spent|used|purchase|transaction|txn|debited|charged|declined)\b""")
    /**
     * The bank's own words marking a card spend unusual or risky (§2.4(iii)): declined, international or foreign, first online
     * use. Not "not you?" (ruling (2)): that is the footer on every spend, not the bank flagging this one.
     */
    private val UNUSUAL = Regex("""(?i)\b(declined|international|foreign|overseas|first (time )?online)""")

    /** A card spend the bank's own notification marks unusual or risky, before its dispute footer. No learned pattern, no amount threshold. */
    fun unusualCardSpend(n: RiyoNotification): Boolean {
        val all = n.title + " " + n.text
        return fromBank(n) && CARD.containsMatchIn(all) && (n.event?.type == EventType.DEBIT || SPEND.containsMatchIn(all)) &&
            UNUSUAL.containsMatchIn(beforeFooter(n))
    }

    /**
     * A14 rev 5 §2.4(iii), from existing signals only, and only from a bank or payment app or a recognised bank sender ID
     * (READING R1): a fraud or suspicious-activity alert; a failed payment (the extractor's PAYMENT_FAILED); a card spend the
     * bank marks unusual ([unusualCardSpend]). Fraud- or failure-looking items from anyone else, ordinary card spends and
     * anything Riyo can't decide move quietly.
     */
    fun financialSecurityAlert(n: RiyoNotification): Boolean =
        fromBank(n) && (fraudLooking(n) || n.event?.type == EventType.PAYMENT_FAILED || unusualCardSpend(n))

    /** Fraud- or failure-looking (§2.4: from an unrecognised sender, moved quietly and never amplified). */
    private fun alarmingLooking(n: RiyoNotification): Boolean = fraudLooking(n) || n.event?.type == EventType.PAYMENT_FAILED

    /**
     * A14 §2.2(c): safety action types (approve, decline, confirm, verify, it's me, block / freeze / lock card, mandate…), on any
     * item. Plain Pay, Block and Accept are not among them (ruling (3)): see [PAY_BLOCK_ACCEPT].
     */
    private val SAFETY_ACTION = Regex("""(?i)\b(approve|approval|decline|deny|reject|confirm|authori[sz]e|verify|it[’']?s me|it was me|not me|""" +
        """wasn[’']?t me|is it you|block( (my|the|your))?( (debit|credit))? card|block (upi|account|a/c|netbanking)|freeze|lock|mandate|autopay|""" +
        """revoke|secure)\b""")
    /**
     * Owner ruling OWNER-MC5-SWITCHON-RULINGS-1016 (3): Pay, Block and Accept keep an item only on a fraud or suspicious, a
     * UPI-request or an AutoPay-type item ([paymentSafetyItem]). An ordinary bill's "Pay now", Truecaller's "Block" and a
     * social app's "Accept" do not keep it (a bill still stays by §2.8 while [Flags.billsMove] is off).
     */
    private val PAY_BLOCK_ACCEPT = Regex("""(?i)\b(pay|block|accept)\b""")
    private fun payBlockAccept(a: RelayAction) = PAY_BLOCK_ACCEPT.containsMatchIn(a.title) && !SAFETY_ACTION.containsMatchIn(a.title)
    /** UPI collect / payment requests and AutoPay or mandate wording (the parser's own kinds, read again for items it didn't type). */
    private val PAYMENT_SAFETY_WORDS = Regex("""(?i)\b(has requested (money|payment|₹|rs|inr)|requested (money|payment|₹|rs|inr)|requesting (₹|rs|inr)|""" +
        """collect request|payment request|money request|auto[- ]?debit|auto[- ]?pay|e-?mandate|mandate|standing instruction)""")

    /** Ruling (3): fraud or suspicious (the item's own wording, footer included: keeping is the safe side), UPI request, AutoPay. */
    private fun paymentSafetyItem(n: RiyoNotification): Boolean =
        n.event?.type in ACTION_SENSITIVE || TextSignals.extract(n.title, n.text).securityAlert ||
            PAYMENT_SAFETY_WORDS.containsMatchIn(n.title + " " + n.text)

    private val BLOCK = Regex("""(?i)\bblock\b""")
    /** Signed §2.2(c) "block … card": a bank's plain "Block" on its own card notification is the card's block, not a caller's. */
    private fun blocksACard(n: RiyoNotification, a: RelayAction): Boolean =
        BLOCK.containsMatchIn(a.title) && fromBank(n) && CARD.containsMatchIn(n.title + " " + n.text)
    /** Convenience actions, exactly A14 §2.2(c)'s list: Reply, Call back, Mark as read, Archive, Mute, Track (and unmute / unread). */
    private val CONVENIENCE = Regex("""(?i)^\s*(reply|call( back)?|mark (as )?(read|unread)|archive|mute|unmute|track( order| package| delivery)?)\s*$""")
    /** Android's semantic actions for the same: reply, mark (un)read, archive, (un)mute, call. */
    private val CONVENIENCE_SEMANTIC = setOf(1, 2, 3, 5, 6, 7, 10)
    /** Labels Riyo can read as neither a safety action nor a convenience one (view, open, details…): readable, not safety. */
    private val READABLE = Regex("""(?i)^\s*(view( details| statement| transaction)?|details|open( app)?|see( more| details)?|show|copy|share|save|delete|dismiss|message|like|ok|got it|learn more)\s*$""")

    private fun convenience(a: RelayAction) = a.remoteInput || a.semanticAction in CONVENIENCE_SEMANTIC || CONVENIENCE.containsMatchIn(a.title)

    /**
     * A14 rev 5 §2.2(c): the original has an action a Riyo copy can't preserve. By the action's type, not the presence of a
     * button. Convenience actions (Reply, Call back, Mark as read, Archive, Mute, Track) never keep an item, on any item.
     * Otherwise: a label in [SAFETY_ACTION]; any action on an alarm or timer item, or on a reminder or calendar item (Snooze,
     * Done, Dismiss); any action on a suspicious-activity, payment-request, autopay or failed-payment item; and, on a financial
     * or security item, any label Riyo can't read. Labels are read at the moment of the decision only and never stored.
     */
    fun consequentialActions(n: RiyoNotification, actions: List<RelayAction>, androidCategory: String? = null): Boolean {
        val other = actions.filterNot { convenience(it) }
        if (other.isEmpty()) return false
        if (other.any { SAFETY_ACTION.containsMatchIn(it.title) }) return true
        if (androidCategory in NATIVE_ACTION_CATEGORIES) return true
        if (n.event?.type in ACTION_SENSITIVE) return true
        // Ruling (3): Pay / Block / Accept keep only a fraud, UPI-request or AutoPay-type item; elsewhere Riyo reads them as ordinary.
        if (other.any { payBlockAccept(it) } && paymentSafetyItem(n)) return true
        if (other.any { blocksACard(n, it) }) return true
        val financialOrSecurity = n.event?.type?.isFinancial == true || AttentionPlanner.isSafetyCritical(n) ||
            TextSignals.extract(n.title, n.text).let { it.securityAlert || it.bankMentioned }
        return financialOrSecurity && other.any { !READABLE.containsMatchIn(it.title) && !payBlockAccept(it) }
    }

    /** Alarm and timer items, and reminder and calendar items: their own controls stay with them (§2.2(c)). */
    private val NATIVE_ACTION_CATEGORIES = setOf("alarm", "reminder", "event")

    private val ACTION_SENSITIVE = setOf(EventType.SUSPICIOUS, EventType.UPI_REQUEST, EventType.AUTOPAY, EventType.PAYMENT_FAILED)

    fun decide(n: RiyoNotification, c: RelayContext): RelayDecision {
        // A14 rev 4 §2.1: after the switch-on every collected app moves; before it, nothing.
        if (!c.covers(n.packageName)) return keep(if (c.pullMode) "left alone (Pull mode exception)" else "relay is not switched on", if (c.pullMode) "pull_exception" else "2.9_not_switched_on")
        // A14 §2.2(e): emergency and operating-system notifications.
        if (n.packageName in KEEP_PACKAGES) return keep("an emergency or system notification", "2.2e_protected_source")
        if (n.isDemo) return keep("a sample", "sample")
        // A14 §2.2(d): what is not Riyo's to move. A call ringing or in progress, an alarm or timer, a full-screen intent.
        val missed = isMissedCall(n, c.androidCategory)
        if ((c.androidCategory == "call" || c.callStyle) && !missed) return keep("a call", "2.2d_call")
        if (c.androidCategory == "alarm") return keep("an alarm", "2.2d_alarm")
        if (c.fullScreenIntent) return keep("a full-screen notification", "2.2d_full_screen")
        if (c.androidCategory == "navigation" || c.androidCategory == "progress" || c.androidCategory == "transport") return keep("in progress (media, navigation or a download)", "2.2d_in_progress")
        if (c.media || c.progress) return keep("in progress (media, navigation or a download)", "2.2d_in_progress")
        if (c.ongoing) return keep("ongoing (a call, timer or something in progress)", "2.2d_ongoing")
        if (c.nonClearable) return keep("Android doesn't let it be cleared", "2.2d_non_clearable")
        if (c.foregroundService) return keep("in progress (media, navigation or a download)", "2.2d_foreground_service")
        if (missed && !c.missedCalls) return keep("a missed call (you keep calls on the phone)", "missed_calls_off")
        // A14 §2.2(a): codes always stay, missed-call shaped or not.
        if (isCode(n)) return keep("a code", "2.2a_code")
        // A14 §2.2(b) (OWNER-A14-APPHIDDEN-1015): content ANDROID hid (or Riyo can't tell) stays; an app's own hiding may move.
        if (c.contentHidden) return keep("Android hid its content", "2.2b_hidden")
        // A14 §2.2(c): buttons a copy can't keep.
        if (consequentialActions(n, c.actions, c.androidCategory)) return keep("has a safety button Riyo can't keep", "2.2c_action")
        // A14 §2.8: bills wait for the OD-1 expiry fix.
        if (!Flags.billsMove && isBill(n)) return keep("a bill (waits for OD-1)", "2.8_bill")
        if (c.sharesWithProtected) return keep("shares its notification with something that stays", "2.2f_shared")
        // Never remove what Riyo can't present.
        if (!c.canNotify) return keep("Riyo can't notify you right now", "2.7_cannot_notify")
        // The same instance is never presented twice.
        if (c.alreadyRelayed || n.reaction == ShadeReaction.RELAYED_BY_RIYO) return RelayDecision(RelayKind.ALREADY_RELAYED, "already presented by Riyo")
        // A14 §2.3: only notifications posted or re-posted after relay switched on.
        if (c.postedBeforeRelayOn) return keep("on the shade before relay switched on", "2.3_before_switch_on")
        // A19-5(g),(h): while Contacts only is on, missed calls (for everyone) and reminders / calendar events stay on the phone. Decided
        // after the instance checks above so an instance Riyo already presented is not suddenly left to reappear.
        if (c.contactsOnly) {
            if (missed) return keep("a missed call (Contacts only keeps calls on the phone)", "a19_missed_call")
            if (c.androidCategory == "reminder" || c.androidCategory == "event") return keep("a reminder or calendar event (Contacts only keeps them on the phone)", "a19_reminder_event")
        }
        // Signed A14 §2.4(iii) (R1, R2 confirmed): fraud, failed payments and bank-flagged card spends from a bank or payment
        // app or a recognised bank sender ID alert, each one, with no burst suppression, never held by Sleep, the hourly limit
        // or any other Riyo quiet mode, Now or not.
        if (financialSecurityAlert(n)) return RelayDecision(RelayKind.ALERT, "a financial security alert")
        // Your priority list always alerts (owner 2026-10-05): whatever Riyo judges, in any mode including Sleep, chatter
        // too, past the hourly budget and however late it reached Riyo. Still one alert per chat; later ones update it silently.
        // A priority app's ads are still ads (owner 2026-10-05): they are counted, not alerted.
        // A19-5(e): with Contacts only on, only a person or a chat on the priority list alerts here; an app-level Prioritize is held.
        if (isPriority(n, c.rules) && Reason.PROMOTIONAL !in n.reasonCodes && (!c.contactsOnly || priorityPerson(n, c.rules))) {
            val recentForChat = c.lastAlertForChatAt?.let { c.now - it < CHAT_ALERT_GAP_MS } == true
            return if (recentForChat) RelayDecision(RelayKind.BUNDLE, "your priority: added to its alert") else RelayDecision(RelayKind.ALERT, "your priority")
        }
        // A14 §2.5: kept quiet (and promotions) move too, never alerting: counted in Riyo's one quiet summary.
        if (!missed && isQuiet(n)) return RelayDecision(RelayKind.BUNDLE, "kept quiet: counted in Riyo's summary")
        // A14 §2.4: a fraud- or failure-looking message from an unrecognised sender is moved quietly, never amplified, even in Now.
        if (alarmingLooking(n) && !fromBank(n)) return RelayDecision(RelayKind.BUNDLE, "fraud-looking, from an unrecognised sender: moved quietly")

        // A19 (Phase 2C condition 3): the Contacts only block sits AFTER the fraud-looking and quiet branches above, so a stranger who
        // copies an allowed person's profile name gets no ALERT for fraud-looking text, and the DD-3 ceiling on unknown humans stays.
        if (c.contactsOnly) {
            if (mutedPerson(n, c.rules)) return RelayDecision(RelayKind.BUNDLE, CONTACTS_ONLY_HELD)          // the mute wins
            if (!(c.senderAllowed && senderReadable(n))) return RelayDecision(RelayKind.BUNDLE, CONTACTS_ONLY_HELD)   // fail closed
            // An allowed person keeps the 15-minute rule and the per-chat gap; the hourly limit does not apply (A19-6).
            if (c.now - n.postedAt > STALE_ALERT_MS) return RelayDecision(RelayKind.BUNDLE, CONTACTS_ONLY_HELD)
            val recent = c.lastAlertForChatAt?.let { c.now - it < CHAT_ALERT_GAP_MS } == true
            if (recent) return RelayDecision(RelayKind.BUNDLE, "Contacts only: added to its alert")
            // owner-approved wording 24 Oct (A19_STRINGS_APPROVAL_SHEET_V2): the two Contacts only relay reasons ("added to its alert" above, "someone you chose" here).
            return RelayDecision(RelayKind.ALERT, "Contacts only: someone you chose", CLAUSE_CONTACTS_ALLOWED)
        }
        // Signed A14 §2.4(i): ALERT for what Riyo surfaces as NOW (§2.4(iii) financial alerts were decided above).
        if (c.surfacedNow) {
            // DIO V1 narrow ceiling (DD-3, U-a): a human sender Riyo does not know never reaches an alert on urgent wording,
            // a reach-out, a mention or persistence alone. Safety-floor items and your priority rules were decided above.
            if (c.surfacedNow && !atSafetyFloor(n) && !c.senderKnown && Senders.kind(n).isPeople) {
                if (urgencyWasDecisive(n)) return RelayDecision(RelayKind.BUNDLE, "urgent wording from someone Riyo doesn't know: counted, not alerted")
                if (!n.needsAttention && REACH_CODES.any { it in n.reasonCodes }) return RelayDecision(RelayKind.BUNDLE, "a reach-out or mention from someone Riyo doesn't know: counted, not alerted")
            }
            if (c.now - n.postedAt > STALE_ALERT_MS) return RelayDecision(RelayKind.BUNDLE, "arrived a while ago")
            val recentForChat = c.lastAlertForChatAt?.let { c.now - it < CHAT_ALERT_GAP_MS } == true
            if (recentForChat) return RelayDecision(RelayKind.BUNDLE, "already alerted for this chat a moment ago")
            if (c.alertsThisHour >= ALERTS_PER_HOUR) return RelayDecision(RelayKind.BUNDLE, "enough alerts this hour; bundled")
            return RelayDecision(RelayKind.ALERT, "in Now")
        }
        return RelayDecision(RelayKind.BUNDLE, if (n.conversation?.isGroup == true) "a group chat" else "bundled with this app")
    }

    /** DIO V1 reach signals (DD-1, DD-2); THREAD_PERSISTENT is reserved and never stored, listed for completeness. */
    private val REACH_CODES = setOf(Reason.REACH_OUT_ASK, Reason.MENTIONED_YOU, Reason.THREAD_PERSISTENT)

    /**
     * U-a: the item is CRITICAL (the only level that is Now by itself) only because of its urgent wording: without those
     * points it would not have reached the CRITICAL band. Event-driven Now reasons (obligations, plan changes, rides, UPI
     * requests) are not "urgency alone" and are untouched.
     */
    fun urgencyWasDecisive(n: RiyoNotification): Boolean =
        Reason.URGENT_WORDING in n.reasonCodes && n.level == PriorityLevel.CRITICAL &&
            PriorityLevel.fromScore(n.score - RuleBasedPriorityEngine.URGENT_POINTS) != PriorityLevel.CRITICAL

    /** [clause]: the signed A14 clause that keeps it, as a fixed content-free code the listener logs (MC-5 rehearsal D2). */
    private fun keep(why: String, clause: String) = RelayDecision(RelayKind.KEEP_ON_PHONE, why, clause)
}

/**
 * Signed A14 §2.2(b) with owner ruling OWNER-A14-APPHIDDEN-1015: only content ANDROID hides stays. An app hiding its own
 * text ("Contents hidden", "1 new message") is not Android redaction and may move.
 *  - Android 15+ (API 35): the ranking's sensitive-content flag (`Ranking.hasSensitiveContent()`), when Android gives it
 *    ([sensitiveFlag]; null = not available to Riyo).
 *  - Otherwise: Android's own redaction strings in the phone's current language, read by the listener, compared as WHOLE
 *    text (trimmed, any case), never as a part of a sentence (Phase 2 C2). [placeholders] = `redacted_notification_message`
 *    (AOSP English "Sensitive notification content hidden") against the title, text and big text; [actionPlaceholders] =
 *    `redacted_notification_action_title` (AOSP English: empty) against whole button labels. An empty placeholder never
 *    matches anything.
 *  - Fail-safe: on API 35+, when neither the flag nor the message string can be read, Riyo can't tell, and the original stays.
 */
object RedactionSignal {
    const val REDACTING_SDK = 35

    fun hidden(sdk: Int, sensitiveFlag: Boolean?, placeholders: Set<String>?, actionPlaceholders: Set<String>?, texts: List<String>,
               actionLabels: List<String>): Boolean {
        val msg = placeholders?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        val act = actionPlaceholders?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        val matches = texts.any { t -> msg.any { t.trim().equals(it, ignoreCase = true) } } ||
            actionLabels.any { l -> act.any { l.trim().equals(it, ignoreCase = true) } }
        if (sensitiveFlag == true || matches) return true
        if (sensitiveFlag != null) return false
        return sdk >= REDACTING_SDK && msg.isEmpty()
    }

    /** Device precondition (content-free): which mechanism works on this phone. */
    fun mechanism(flagReadable: Boolean, placeholders: Set<String>?): String = when {
        flagReadable -> "flag"
        placeholders.orEmpty().any { it.isNotBlank() } -> "strings"
        else -> "none"
    }
}
