package com.riyo.app.domain.engine

import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification

/**
 * "Riyo knows more than it shows." The one place that decides what a *collapsed* surface (Home, Spaces,
 * History and search lists, menus, snackbars) may show about a notification. Collapsed UI renders only
 * what comes out of here; message text is shown only in the detail screens, on purpose.
 *
 * Never shown here: title or body text, codes, amounts, links, email or UPI addresses, full phone numbers.
 */
object PrivacyPresentationPolicy {
    const val DOT = "•"

    /**
     * Contract v4 Decision 10: "Hide names on Home". When on, every collapsed surface (Home, Spio, Centre, History)
     * shows the app instead of a person, chat or number ("WhatsApp · 2 new messages"). Set from settings.
     */
    @Volatile var hideNames: Boolean = false
    private val URL = Regex("""(?i)\b(?:https?://|www\.)\S+""")
    private val EMAIL = Regex("""\b([A-Za-z0-9._%+-])[A-Za-z0-9._%+-]*@([A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)+)\b""")
    private val UPI = Regex("""\b[A-Za-z0-9._-]{2,}@([A-Za-z]{2,})\b""")
    /** A phone number: optional +country code, then ≥ 8 digits with spaces, dashes or brackets. */
    private val PHONE = Regex("""(?<![\w@])(\+\d{1,3}[\s-]?)?\(?\d[\d\s()-]{6,}\d(?![\w@])""")
    /** Codes, account and card fragments: 4+ digits in a row. */
    private val DIGITS = Regex("""\d{4,}""")

    /** Masks identifiers inside a string Riyo built (a name, a reason line). Not a way to make body text safe. */
    fun mask(s: String): String {
        var out = URL.replace(s, "link")
        out = EMAIL.replace(out) { "${it.groupValues[1]}$DOT$DOT$DOT@${it.groupValues[2]}" }
        out = UPI.replace(out) { "$DOT$DOT$DOT@${it.groupValues[1]}" }
        out = PHONE.replace(out) { m -> maskPhone(m.value) ?: m.value }
        out = DIGITS.replace(out) { DOT.repeat(4) }
        return out
    }

    /** "+91 73311 32223" → "+91 ••••• ••223": the country code and the last 3 digits (two unknown numbers stay tellable apart). */
    fun maskPhone(raw: String): String? {
        val digits = raw.filter(Char::isDigit)
        if (digits.length < 8) return null
        val trimmed = raw.trim()
        val cc = if (trimmed.startsWith("+")) Regex("""^\+(\d{1,3})""").find(trimmed)?.groupValues?.get(1)?.let { code ->
            // "+91 73311…": the code is what comes before the first separator (or the usual 2 digits).
            val sep = trimmed.indexOfFirst { it == ' ' || it == '-' }
            if (sep in 2..4) trimmed.substring(1, sep) else code.take(2)
        } else null
        val tail = digits.takeLast(3)
        return (if (cc != null) "+$cc " else "") + DOT.repeat(5) + " " + DOT.repeat(2) + tail
    }

    /**
     * Who / where it is from, safe for a collapsed card: a contact or group name as-is, a number masked. A "sender" that
     * reads as content (an app's title used as the sender) is not a name, so the app stands in for it ([Senders.looksLikeName]).
     */
    fun identity(n: RiyoNotification, hide: Boolean = hideNames): String {
        if (hide) return n.appName
        val who = n.conversation?.takeIf { n.event?.type?.isFinancial != true && n.event?.type != EventType.OTP }?.name
            ?: n.sender?.takeIf { it.isNotBlank() && n.event?.type?.isFinancial != true && n.event?.type != EventType.OTP }
        return who?.takeIf { Senders.isNameFor(n, it) }?.let(::mask)?.ifBlank { null } ?: n.appName
    }

    /**
     * A20: the heading of the single-notification screen, in Riyo's words only (never the title or the text), with Hide names
     * applied. An event of a kind Riyo labels itself uses that label; a notification with a known sender is "Message from
     * {identity}"; everything else (including a number-only sender while Hide names is on) is "{App} notification".
     */
    fun heading(n: RiyoNotification, hide: Boolean = hideNames): String {
        val e = n.event
        if (e != null && e.type != EventType.MESSAGE) return EventLabel.of(e, n.appName, hide)
        val who = identity(n, hide)
        // PROPOSED wording, owner approval pending: "Message from {Identity}" and "{App} notification"
        return if (who != n.appName) "Message from $who" else "${n.appName} notification"
    }

    /**
     * A20: the person behind a message in a conversation, for "From {name}" and thread rows: shown only when it is a name
     * ([Senders.isNameFor]: another app's title standing in as a sender is not), masked when it is a number, and never while
     * Hide names is on. Null means "show nothing" (the app name already says where it came from).
     */
    fun senderName(n: RiyoNotification, hide: Boolean = hideNames): String? {
        if (hide) return null
        val who = n.sender?.takeIf { it.isNotBlank() } ?: return null
        return who.takeIf { Senders.isNameFor(n, it) }?.let(::mask)?.ifBlank { null }
    }

    /** What kind of thing it is, in Riyo's words (never the notification's own title). */
    fun kind(n: RiyoNotification): String = when {
        n.event?.type == EventType.MESSAGE -> "Message"
        n.event != null -> n.event.type.label
        n.conversation != null -> "Message"
        else -> "Notification"
    }

    /** One notification in a list, as a collapsed row may show it. */
    fun row(n: RiyoNotification): SafeRow = SafeRow(
        appName = n.appName,
        identity = identity(n).takeIf { it != n.appName },
        kind = kind(n),
        postedAt = n.postedAt,
    )

    /** A reason line (it may name a counterparty): identifiers masked. */
    fun reason(line: String): String = mask(line)
}

/** The only model a collapsed notification row renders. No title, text, amount, code or link, by construction. */
data class SafeRow(val appName: String, val identity: String?, val kind: String, val postedAt: Long) {
    /** Every string a row shows (for tests). */
    val strings: List<String> get() = listOfNotNull(appName, identity, kind)
}
