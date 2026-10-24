package com.riyo.app.domain.engine

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/*
 * CONTACTS ONLY (signed amendment A19, 23 Oct 2026). A delivery rule of the core relay (A14): while it is on, only people the
 * user chose may produce an ALERT; every other message is HELD (counted in Riyo's one quiet summary, not deleted by this mode, never
 * loud). It is NOT an attention mode: ModePolicy and the mode cycle are untouched.
 *
 * Pure: no Android types, no Contacts access, no clock of its own (the caller passes `now`). Riyo never changes Do Not
 * Disturb, is not a call-screening app and stores no phone number (A19-8, A19-12, A19-14).
 *
 * Honest limits (A19-15, shown in the app; see [ContactsOnlyCopy.LIMITS]):
 *  - Riyo moves notifications AFTER they arrive: another app's first sound may still play.
 *  - The PRIORITY LIST alerts however late a message reached Riyo (existing A14 rule), while an ALLOWED person keeps the
 *    15-minute rule: an allowed person's message that reached Riyo more than 15 minutes after it was posted is held and
 *    counted, not sounded. Intended (sign sheet item 1), so a late message from an allowed person is no surprise.
 *  - Riyo does not delete held items because of this mode (they follow the retention setting); they stay held when the mode ends and are not alerted afterwards.
 */

/** The mode's stored switch (on/off, end as wall-clock ms, 0 = until turned off) and the "include starred contacts" switch. */
data class ContactsOnlyConfig(val enabled: Boolean = false, val untilAt: Long = 0L, val includeStarred: Boolean = false) {
    /** A19-7(b): decided on every read as "switched on and (no end time or now before the end time)". Wall clock; a clock set back is accepted. */
    fun isOn(now: Long): Boolean = enabled && (untilAt <= 0L || now < untilAt)
}

enum class TimerChoice {
    ONE_HOUR, UNTIL_EIGHT, UNTIL_OFF;
    companion object {
        val DEFAULT = UNTIL_OFF
        fun fromName(name: String?): TimerChoice = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** One person the user chose: the contact's Android lookup key and a display-name snapshot ("" once cleared). Sealed at rest. */
data class AllowedPerson(val key: String, val name: String)

/** What the one sealed value holds: the list, whether the Do Not Disturb guide was handled, the last-used timer choice. */
data class ContactsOnlyStored(val people: List<AllowedPerson> = emptyList(), val guideSeen: Boolean = false, val last: TimerChoice = TimerChoice.DEFAULT) {
    fun canAdd(key: String): Boolean = people.any { it.key == key } || people.size < ContactsOnly.MAX_ALLOWED
    /** Adds or replaces by key (duplicates merge); the caller checks [canAdd] for the cap. */
    fun with(p: AllowedPerson): ContactsOnlyStored =
        if (people.any { it.key == p.key }) copy(people = people.map { if (it.key == p.key) p else it }) else copy(people = people + p)
}

/**
 * The sealed list's own encoding (the settings helper `values()` splits at '@', so it is not used). One record per line:
 * `P TAB key TAB name` for a person, `M TAB guide TAB 1` and `M TAB last TAB CHOICE` for the two small flags. The fields are
 * escaped (backslash, TAB, newline, carriage return), so a name or key with any character round-trips.
 */
object AllowedListCodec {
    private fun esc(s: String) = buildString { s.forEach { c -> when (c) { '\\' -> append("\\\\"); '\t' -> append("\\t"); '\n' -> append("\\n"); '\r' -> append("\\r"); else -> append(c) } } }
    private fun unesc(s: String): String {
        val sb = StringBuilder(); var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) { sb.append(when (s[i + 1]) { 't' -> '\t'; 'n' -> '\n'; 'r' -> '\r'; else -> s[i + 1] }); i += 2 } else { sb.append(c); i++ }
        }
        return sb.toString()
    }

    fun encode(s: ContactsOnlyStored): String = buildList {
        s.people.forEach { add("P\t${esc(it.key)}\t${esc(it.name)}") }
        if (s.guideSeen) add("M\tguide\t1")
        if (s.last != TimerChoice.DEFAULT) add("M\tlast\t${s.last.name}")
    }.joinToString("\n")

    fun decode(raw: String?): ContactsOnlyStored {
        if (raw.isNullOrEmpty()) return ContactsOnlyStored()
        var out = ContactsOnlyStored()
        raw.split('\n').forEach { line ->
            val f = line.split('\t')
            when {
                f.size == 3 && f[0] == "P" && unesc(f[1]).isNotEmpty() -> out = out.with(AllowedPerson(unesc(f[1]), unesc(f[2])))
                f.size == 3 && f[0] == "M" && f[1] == "guide" -> out = out.copy(guideSeen = f[2] == "1")
                f.size == 3 && f[0] == "M" && f[1] == "last" -> out = out.copy(last = TimerChoice.fromName(f[2]))
            }
        }
        return out
    }
}

sealed interface ContactsOnlyState {
    data object Off : ContactsOnlyState
    /** On; [untilAt] 0 = until turned off. */
    data class On(val untilAt: Long = 0L) : ContactsOnlyState
    /** Switched on but Riyo can't move notifications (A19-2): said plainly, never described as working. */
    data class NotWorking(val why: ContactsOnly.Why) : ContactsOnlyState
}

object ContactsOnly {
    const val MAX_ALLOWED = 50
    /** An allowed person's message that reached Riyo this long after it was posted is held (same as [RelayPolicy.STALE_ALERT_MS]). */
    const val REFRESH_MS = 15 * 60_000L

    /** What the mode needs to work: the A14 relay switched on, notification access, a watching listener, Riyo able to post, healthy storage. */
    data class Health(val relayOn: Boolean, val notificationAccess: Boolean, val watching: Boolean, val canNotify: Boolean, val storageOk: Boolean)

    /** Why the mode refuses to switch on (A19-2). */
    enum class Block { RELAY_OFF, NO_ACCESS, CANNOT_NOTIFY }
    enum class Why { STORAGE, RELAY_OFF, NO_ACCESS, NOT_WATCHING, CANNOT_NOTIFY, UNREADABLE }

    fun refusal(h: Health): Block? = when {
        !h.relayOn -> Block.RELAY_OFF
        !h.notificationAccess -> Block.NO_ACCESS
        !h.canNotify -> Block.CANNOT_NOTIFY
        else -> null
    }

    /** [config] null = Riyo could not read its own setting (C-40): no claim that the mode works. */
    fun state(config: ContactsOnlyConfig?, now: Long, health: Health): ContactsOnlyState {
        if (config == null) return ContactsOnlyState.NotWorking(Why.UNREADABLE)
        if (!config.isOn(now)) return ContactsOnlyState.Off
        val why = when {
            !health.storageOk -> Why.STORAGE
            !health.relayOn -> Why.RELAY_OFF
            !health.notificationAccess -> Why.NO_ACCESS
            !health.watching -> Why.NOT_WATCHING
            !health.canNotify -> Why.CANNOT_NOTIFY
            else -> null
        }
        return if (why == null) ContactsOnlyState.On(config.untilAt) else ContactsOnlyState.NotWorking(why)
    }

    /** End time for a timer choice: 0 = until turned off; "Until 8:00" is the NEXT 08:00 strictly after [now]. */
    fun untilFor(choice: TimerChoice, now: Long, zone: ZoneId): Long = when (choice) {
        TimerChoice.UNTIL_OFF -> 0L
        TimerChoice.ONE_HOUR -> now + 3_600_000L
        TimerChoice.UNTIL_EIGHT -> {
            val z = ZonedDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
            var t = z.toLocalDate().atTime(LocalTime.of(8, 0)).atZone(zone)
            if (!t.toInstant().isAfter(Instant.ofEpochMilli(now))) t = t.plusDays(1)
            t.toInstant().toEpochMilli()
        }
    }
}

/**
 * Every word Riyo says about the mode. Owner-approved (23 Oct): TITLE, timer choices, STARRED, EMPTY, NO_PERMISSION, refusals, MODES_SENTENCE,
 * LIMITS items 1-7, mode line, held line, tile subtitles, the held reason (review rows 9.3-9.24), plus D4 and D9. Everything else here
 * is owner-approved wording 24 Oct (A19_STRINGS_APPROVAL_SHEET_V2, S-01..S-29; S-09 and S-10 final texts per OWNER-A19-HELD-POINTS-1024). Held earlier for the owner's
 * one-line choice: their "held in Riyo" claim is not true for priority-list people or when the mode is off.
 */
object ContactsOnlyCopy {
    const val TITLE = "Contacts only"
    // owner-approved wording D4 23 Oct (WORDING_DECISIONS_AND_FINAL_TEXTS_2026-10-23): replaces the "Only people you choose..." subtitle.
    const val SUBTITLE = "People you choose and people on your priority list still alert you, and so do safety alerts such as bank fraud and emergency alerts. Everything else waits in Riyo."
    const val TURN_ON = "Turn on"
    const val TURN_OFF = "Turn off"
    const val TIMER_HOUR = "For 1 hour"
    const val TIMER_EIGHT = "Until 8:00"
    const val TIMER_OFF = "Until I turn it off"
    const val STARRED = "Also include my starred contacts"
    const val CHOOSE = "Choose people"
    const val EMPTY = "No one yet. Messages from everyone else wait in Riyo."
    // owner-approved wording 23 Oct (rows 9.3, 9.6, 9.7, 9.9, 9.10, 9.12, 9.14, 9.18, 9.21-9.24 of USER_VISIBLE_WORDING_REVIEW_2026-10-23): exactly as written.
    const val NO_PERMISSION = "Riyo can't see your contacts, so only people on your priority list pass."
    const val OPEN_ACCESS = "Open Riyo access"
    // owner-approved wording D4 23 Oct: replaces "Always reaches you: ..." (that phrase must not ship).
    const val STAYS_ON_PHONE = "Stays on your phone as usual: calls, missed calls, alarms and timers, reminders and calendar events, codes, emergency alerts, bank fraud alerts, and anything in progress. Whether they ring depends on your phone's own settings, including Do Not Disturb."
    const val MODES_SENTENCE = "Contacts only moves other apps' notifications into Riyo; it can't silence a sound already played."
    const val GUIDE_BODY = "Want only your contacts' calls to ring? Android can do that. Open Do Not Disturb, then People, then Calls, and choose Contacts. Riyo never changes Do Not Disturb."
    const val GUIDE_ACTION = "Open Do Not Disturb"
    const val GUIDE_DISMISS = "Not now"
    const val GUIDE_REOPEN = "Do Not Disturb guide"
    const val GUIDE_FALLBACK = "Open Settings, then Sound, then Do Not Disturb, then People, then Calls, and choose Contacts."
    const val LIMITS_TITLE = "What Contacts only can't do"
    const val NOT_WORKING_LINE = "Contacts only is on but can't work right now"
    // owner-approved wording 24 Oct (S-09, OWNER-A19-HELD-POINTS-1024).
    const val NO_LONGER = "no longer in your contacts: while Contacts only is on, their messages are held in Riyo, unless they are on your priority list"
    // owner-approved wording 24 Oct (S-10, OWNER-A19-HELD-POINTS-1024).
    const val MUTED = "You have a rule for this person: while Contacts only is on, their messages are held in Riyo."
    const val SEARCH_HINT = "Search your contacts"
    const val ADD = "Allow"
    const val REMOVE = "Remove"
    /** owner-approved wording 24 Oct (A19_STRINGS_APPROVAL_SHEET_V2): the same-name notes (picker), see [sameNameNote]. */
    fun sameNameNote(n: Int, name: String?): String =
        if (name == null) "$n contacts have the same name; all of them will match." else "$n contacts called $name; all of them will match."
    const val LIMIT_REACHED = "You can choose up to 50 people."
    // owner-approved wording D9 23 Oct: discloses the Android contact key.
    const val PICKER_PRIVACY = "For each person you pick, Riyo keeps their name and Android's contact key, encrypted on this phone. It does not keep their phone numbers."
    // owner-approved wording 24 Oct (A19_STRINGS_APPROVAL_SHEET_V2): the strings below (S-09 and S-10 included, final texts).
    /** Owner-approved wording D9 23 Oct: the added sentence of the Contacts access row. */
    const val ACCESS_PURPOSE = "Contacts is also used if you choose people for Contacts only. For each person you pick, Riyo then keeps their name and Android's contact key, encrypted on this phone. It does not keep their phone numbers."

    /** A19-15 items 1-7 (verbatim) plus the two notes Phase 2C asked to be stated. */
    val LIMITS: List<String> = listOf(
        "Riyo moves notifications after they arrive. The first sound from another app may still play.",
        "Riyo can't silence a ringing call. To let only your contacts ring, use Android's Do Not Disturb (guide below).",
        "Apps Riyo doesn't collect, and apps you set to Don't collect, are not touched.",
        "Some things always stay on the phone: calls, missed calls, alarms and timers, reminders and calendar events, codes, emergency and system alerts, and things in progress.",
        "Riyo recognises people by the name an app shows. If an app shows a different name than your contacts, it won't match and the message will wait in Riyo.",
        "If Riyo can't see your notifications, this mode can't work, and Riyo says so.",
        "While this is on, Riyo's own alerts still obey Android's Do Not Disturb unless you allowed them (guide).",
        "People on your priority list still get a Riyo alert however late their message reached Riyo. A message from someone you chose that reached Riyo more than 15 minutes late waits in Riyo.",
        // owner-approved wording D4 23 Oct: replaces "Messages Riyo holds are never deleted..." (that phrase must not ship).
        "Riyo doesn't delete messages it holds because of this mode. They stay in Riyo when this ends, and are removed after your retention setting (1, 3, 7 or 30 days) like any other alert, or when you delete them.",
    )

    fun refusal(b: ContactsOnly.Block): String = when (b) {
        ContactsOnly.Block.RELAY_OFF -> "Contacts only needs Riyo to move notifications. Turn on relay first."
        ContactsOnly.Block.NO_ACCESS -> "Contacts only needs notification access."
        ContactsOnly.Block.CANNOT_NOTIFY -> "Contacts only needs Riyo to be allowed to notify you."
    }

    fun heldLine(n: Int) = "$n held in Riyo"

    private val TIME = DateTimeFormatter.ofPattern("H:mm")
    private fun at(ms: Long, zone: ZoneId) = ZonedDateTime.ofInstant(Instant.ofEpochMilli(ms), zone).format(TIME)

    /** The first line of Riyo's one quiet shade notification (A19-9). A statement about the user's own setting, not about the phone. */
    fun modeLine(s: ContactsOnlyState, zone: ZoneId): String? = when (s) {
        ContactsOnlyState.Off -> null
        is ContactsOnlyState.On -> if (s.untilAt > 0L) "$TITLE is on until ${at(s.untilAt, zone)}" else "$TITLE is on"
        is ContactsOnlyState.NotWorking -> NOT_WORKING_LINE
    }

    fun tileSubtitle(s: ContactsOnlyState, zone: ZoneId): String = when (s) {
        ContactsOnlyState.Off -> "Off"
        is ContactsOnlyState.On -> if (s.untilAt > 0L) "On until ${at(s.untilAt, zone)}" else "On"
        is ContactsOnlyState.NotWorking -> "Not working"
    }

    /** First letter of the first and last word of the name, upper-cased; a name without letters shows "#". Derived at display time, never stored. */
    fun initials(name: String): String {
        val words = name.trim().split(Regex("""\s+""")).filter { w -> w.any(Char::isLetter) }
        if (words.isEmpty()) return "#"
        val first = words.first().first { it.isLetter() }.uppercaseChar()
        val last = words.last().first { it.isLetter() }.uppercaseChar()
        return if (words.size == 1) "$first" else "$first$last"
    }

    private val BANNED = listOf(
        Regex("""(?i)\b(quiet|calm|silent|silenced|protected|safe)\b"""), Regex("""(?i)\ball clear\b"""), Regex("""(?i)nothing is reaching you"""),
        // A19-8(d): no claim that only contacts' calls will ring (Riyo can't observe the Android setting).
        Regex("""(?i)\bcalls will (only )?ring\b"""), Regex("""(?i)\bonly (your )?contacts can (call|ring)\b"""), Regex("""(?i)\bonly contacts' calls ring\b"""),
        // Owner-approved wording D4 (23 Oct): two phrases that overstate and must not ship.
        Regex("""(?i)\bnever deleted\b"""), Regex("""(?i)\balways reaches you\b"""),
    )

    /** The banned words or claims found in [s] (empty = clean). */
    fun violations(s: String): List<String> = BANNED.mapNotNull { it.find(s)?.value }

    /** Every string above, for the copy scan. */
    fun allStrings(): List<String> = listOf(TITLE, SUBTITLE, TURN_ON, TURN_OFF, TIMER_HOUR, TIMER_EIGHT, TIMER_OFF, STARRED, CHOOSE, EMPTY, NO_PERMISSION, OPEN_ACCESS, STAYS_ON_PHONE,
        MODES_SENTENCE, GUIDE_BODY, GUIDE_ACTION, GUIDE_DISMISS, GUIDE_REOPEN, GUIDE_FALLBACK, LIMITS_TITLE, NOT_WORKING_LINE, NO_LONGER, MUTED, SEARCH_HINT, ADD, REMOVE,
        LIMIT_REACHED, PICKER_PRIVACY, ACCESS_PURPOSE, heldLine(3)) + LIMITS + ContactsOnly.Block.entries.map { refusal(it) } +
        listOf(ContactsOnlyState.On(0L), ContactsOnlyState.NotWorking(ContactsOnly.Why.RELAY_OFF)).flatMap { listOfNotNull(modeLine(it, ZoneId.of("UTC")), tileSubtitle(it, ZoneId.of("UTC"))) }
}
