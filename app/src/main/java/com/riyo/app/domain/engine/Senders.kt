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
        return ORGANISATION.containsMatchIn(c.name) || AUTOMATED.containsMatchIn(n.title + "\n" + n.text) || Reason.PROMOTIONAL in n.reasonCodes
    }

    /** A chat that may count as someone waiting on you: a group, or one person who reads as a name and is not a business. */
    fun isPersonOrGroup(n: RiyoNotification): Boolean {
        val c = n.conversation ?: return false
        return c.isGroup || (isNameFor(n, c.name) && !isBusiness(n))
    }
}
