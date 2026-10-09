package com.riyo.app.domain.engine

import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification

/**
 * Who a message is from, as far as the presentation and the "waiting on you" count may rely on it.
 *
 * - [looksLikeName]: Contract v4 Decision 10 lets a collapsed card show a sender/contact name, a masked number or a group
 *   name, never message text. When an app posts a "message" notification without chat data, the listener falls back to
 *   the title as the sender ("Remo, see what's on Spotlight", "Temperature change today"). Such a title is content, not
 *   a name, so it must not appear as the "who" (product decision 2026-10-04, History titles).
 * - [isBusiness]: business, service and automated accounts (Domino's Pizza India, Prime Video India, The Economic
 *   Times) are not people waiting on you (product decision 2026-10-04, brand chats). WhatsApp gives no flag for them,
 *   so Riyo uses two plain signals: an organisation word in the name, or the wording automated messages use.
 */
object Senders {
    /** Words that make a line read as content rather than as someone's name. */
    private val CONTENT_WORDS = setOf(
        "see", "your", "you", "you're", "is", "are", "was", "has", "have", "the", "on", "in", "to", "for", "of", "with",
        "now", "today", "tomorrow", "new", "change", "update", "updates", "check", "out", "what's", "here", "from", "get",
    )
    private val SENTENCE = Regex("""[,.!?:;"“”]|https?://|www\.""")
    private val PHONE = Regex("""\d""")

    private val ORGANISATION = Regex(
        """\b(india|official|ltd|limited|pvt|inc|llp|bank|money|times|news|support|customer care|services|store)\b|[™®]""",
        RegexOption.IGNORE_CASE,
    )
    /** India's registered business SMS sender format (DLT header): "CP-PTRENG-P", "AX-HDFCBK", "VM-AIRTEL". */
    private val SMS_HEADER = Regex("""^[A-Z]{2}-[A-Z0-9]{3,9}(-[A-Z])?$""")
    private fun organisationName(name: String) = ORGANISATION.containsMatchIn(name) || SMS_HEADER.matches(name.trim())

    private val AUTOMATED = Regex(
        """\b(dear (customer|user|member|valued)|thanks? (you )?for (choosing|shopping|ordering|banking)|t\s?&\s?c|terms and conditions|""" +
            """unsubscribe|opt[- ]out|reply stop|to stop receiving|use code|coupon|offer valid|order now|shop now|watch now|book now|""" +
            """read more|download the app|click here|tap here)\b""",
        RegexOption.IGNORE_CASE,
    )

    /** A phone number, or a short name (at most four words, no sentence punctuation, no words that read as content). */
    fun looksLikeName(who: String): Boolean {
        val s = who.trim()
        if (s.isEmpty() || s.length > 40) return false
        if (PHONE.findAll(s).count() >= 8) return true                     // a number: shown masked
        if (SENTENCE.containsMatchIn(s)) return false
        val words = s.split(Regex("""\s+""")).filter { w -> w.any(Char::isLetterOrDigit) }
        return words.size in 1..4 && words.none { it.lowercase() in CONTENT_WORDS }
    }

    /**
     * Apps whose notification title is a sender when no chat data says so: chat apps and dialers (the classifier's
     * Personal packages) and SMS, caller-ID and email apps (its contextual packages). Anywhere else a title that stands
     * in for a sender is the app's own wording (session 24: cult.fit "Peak scrolling hours 🌙").
     */
    private fun titleCanBeSender(pkg: String): Boolean =
        RuleBasedClassifier.PACKAGE_MAP[pkg] == com.riyo.app.domain.model.Category.PERSONAL || pkg in RuleBasedClassifier.CONTEXTUAL_PACKAGES

    /** The "who" may be shown or counted: a group, or a name that is not just another app's title. */
    fun isNameFor(n: RiyoNotification, who: String): Boolean =
        n.conversation?.isGroup == true || (looksLikeName(who) && (who != n.title || titleCanBeSender(n.packageName)))

    /** A business, service or automated account (never a group). */
    fun isBusiness(n: RiyoNotification): Boolean {
        val c = n.conversation ?: return false
        if (c.isGroup) return false
        return organisationName(c.name) || AUTOMATED.containsMatchIn(n.title + "\n" + n.text) || Reason.PROMOTIONAL in n.reasonCodes
    }

    private val SYSTEM_PACKAGES = setOf("android", "com.android.systemui", "com.android.settings", "com.google.android.gms")

    /**
     * What a notification's "who" is (product decision 2026-10-04, entity boundary). Communication is not a person:
     * only [EntityKind.HUMAN] and [EntityKind.HUMAN_GROUP] may count as people waiting, become per-person rows, or be
     * suggested in People. Riyo cannot tell a brand from a service or a business from WhatsApp's data, so all three
     * come out as [EntityKind.BUSINESS]; [EntityKind.BRAND] and [EntityKind.SERVICE] stay in the vocabulary unassigned.
     */
    fun kind(n: RiyoNotification): EntityKind {
        if (n.packageName in SYSTEM_PACKAGES) return EntityKind.SYSTEM
        if (TextSignals.isHidden(n.title, n.text)) return EntityKind.UNKNOWN          // Android withheld the words: who is unknown
        val c = n.conversation ?: return EntityKind.APP
        return when {
            c.isGroup -> EntityKind.HUMAN_GROUP
            !isNameFor(n, c.name) -> EntityKind.APP                                    // the app's own title, not a sender
            // DIO V1: the user said this chat is not a person (RuleAction.NOT_A_PERSON, recorded as a code at scoring).
            Reason.NOT_A_PERSON in n.reasonCodes -> EntityKind.BUSINESS
            isBusiness(n) -> EntityKind.BUSINESS
            else -> EntityKind.HUMAN
        }
    }

    /** A chat that may count as someone waiting on you: a human or a human group. */
    fun isPersonOrGroup(n: RiyoNotification): Boolean = kind(n).isPeople

    /**
     * For a label stored before [kind] existed (per-person ledger rows): it may be offered as a person only when it reads
     * as a name, came from a chat, SMS, calling or email app, is not the app's own name, and has no organisation word
     * (session 24: People suggested "Snapchat" and "Truecaller").
     */
    fun labelCanBePerson(label: String, appName: String, pkg: String): Boolean =
        looksLikeName(label) && titleCanBeSender(pkg) && !label.trim().equals(appName.trim(), ignoreCase = true) && !organisationName(label)
}

/**
 * DIO V1, KNOWN sender (owner decision DD-3, 2026-10-08; corrected by Stage 4 P1, OWNER-STAGE4-SCOPE, 2026-10-09).
 * KNOWN = the sender is a saved contact while "Recognise saved contacts" is on (the stored [Reason.KNOWN_CONTACT] code),
 * OR the sender or conversation carries an explicit PRIORITIZE rule (sender or conversation scope only; an app-wide
 * rule is not about a sender). No other rule action establishes KNOWN: NORMAL, QUIET, MUTE, EXCLUDE, NOT_A_PERSON and
 * MOVE_TO_SPACE never do. A saved contact stays KNOWN when muted; MUTE still silences it. History never makes a sender
 * KNOWN. With recognition off and no PRIORITIZE rule, KNOWN reads false. Computed at decision time, never stored.
 */
object Known {
    /** The rule actions that establish KNOWN. */
    val POSITIVE_ACTIONS: Set<com.riyo.app.domain.model.RuleAction> = setOf(com.riyo.app.domain.model.RuleAction.PRIORITIZE)

    fun of(n: RiyoNotification, rules: List<com.riyo.app.domain.model.Rule>): Boolean {
        if (Reason.KNOWN_CONTACT in n.reasonCodes) return true
        val conv = n.conversation ?: return false
        return rules.any { r ->
            r.action in POSITIVE_ACTIONS &&
                (r.scope == com.riyo.app.domain.model.RuleScope.SENDER || r.scope == com.riyo.app.domain.model.RuleScope.CONVERSATION) &&
                r.matches(n.packageName, n.sender, n.category, n.spaceId, conv.name)
        }
    }
}

/** The entity boundary for "who" (product decision 2026-10-04). */
enum class EntityKind {
    HUMAN, HUMAN_GROUP, BUSINESS, BRAND, SERVICE, APP, SYSTEM, UNKNOWN;

    /** Only these may enter People, the "waiting on you" count, or per-person rows. */
    val isPeople: Boolean get() = this == HUMAN || this == HUMAN_GROUP
}
