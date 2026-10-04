package com.riyo.app.domain.people

import com.riyo.app.domain.engine.SourceDay
import java.security.MessageDigest
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** One date a contact holds (read on request; nothing is stored until the user confirms). */
data class ContactEvent(val contactKey: String, val name: String, val kind: MomentKind, val month: Int, val day: Int, val year: Int?)

/** "Riyo found a birthday for Mom: November 14. Remember this every year?" */
data class MomentCandidate(
    /** Hashed decline key (the contact is never stored for a "Not now"). */
    val key: String,
    val contactKey: String,
    val name: String,
    val kind: MomentKind,
    val month: Int,
    val day: Int,
    val year: Int?,
    /** Someone already in People this belongs to (by contact link or by exact name). */
    val personId: Long?,
)

/** "You hear from Rahul often. Who is Rahul to you?" Counts only. */
data class PersonCandidate(val key: String, val name: String, val days: Int, val appName: String)

enum class MomentTone { CELEBRATE, MARK, REMEMBER, PLAN }

/** A moment as a surface shows it. Every field is shoulder-safe; ages are never here. */
data class MomentView(
    val moment: LifeMoment,
    val person: Person?,
    val date: LocalDate,
    val daysUntil: Long,
    val kicker: String,
    /** Who (or what), already privacy-applied for Home. */
    val title: String,
    val what: String,
    val whenText: String,
    val prompt: String,
    /** "12 years": only for anniversaries with a known year, and never for a discreet person. */
    val years: String?,
    val tone: MomentTone,
    val canReach: Boolean,
    /** The person asked to stay discreet on shared surfaces (Home, alerts). */
    val discreet: Boolean = false,
)

object LifeMoments {
    /** Moments that surface on Home this many days ahead (remembrance only on the day). */
    const val HOME_DAYS = 3L

    fun key(salt: String, vararg parts: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest((salt + "|" + parts.joinToString("|")).toByteArray())
        return d.take(10).joinToString("") { "%02x".format(it) }
    }

    // ---------------------------------------------------------------- discovery

    /** Contact dates as Android stores them: "1990-11-14", "--11-14", and a few sync-adapter variants. */
    fun parseContactDate(s: String?): Triple<Int, Int, Int?>? {
        val t = s?.trim() ?: return null
        Regex("""^--(\d{1,2})-(\d{1,2})$""").find(t)?.let { return check(it.groupValues[1].toInt(), it.groupValues[2].toInt(), null) }
        Regex("""^(\d{4})-(\d{1,2})-(\d{1,2})""").find(t)?.let { return check(it.groupValues[2].toInt(), it.groupValues[3].toInt(), it.groupValues[1].toInt()) }
        Regex("""^(\d{1,2})[./](\d{1,2})[./](\d{4})$""").find(t)?.let { return check(it.groupValues[2].toInt(), it.groupValues[1].toInt(), it.groupValues[3].toInt()) }
        return when (val p = MomentParser.parse("birthday $t")) {
            is MomentParser.Parsed -> check(p.month, p.day, p.year)
            else -> null
        }
    }

    private fun check(month: Int, day: Int, year: Int?): Triple<Int, Int, Int?>? =
        // Some phones write year 1604 / 0000 for "no year".
        if (MomentCalendar.valid(month, day)) Triple(month, day, year?.takeIf { it in 1900..2100 }) else null

    /**
     * Dates found in Contacts that Riyo could remember. Duplicate contacts (same name and date) merge;
     * anything already remembered (same person and kind) or declined is not proposed again.
     */
    fun candidates(events: List<ContactEvent>, people: List<Person>, moments: List<LifeMoment>, declined: Set<String>, salt: String, today: LocalDate): List<MomentCandidate> =
        events.filter { MomentCalendar.valid(it.month, it.day) && it.name.isNotBlank() }
            .distinctBy { listOf(it.name.trim().lowercase(), it.kind, it.month, it.day) }
            .mapNotNull { e ->
                val person = people.firstOrNull { it.contactKey != null && it.contactKey == e.contactKey } ?: people.firstOrNull { it.name.equals(e.name.trim(), true) }
                if (person != null && moments.any { it.personId == person.id && it.kind == e.kind }) return@mapNotNull null
                val key = "moment:" + key(salt, e.name.trim().lowercase(), e.kind.name)
                if (key in declined) return@mapNotNull null
                MomentCandidate(key, e.contactKey, e.name.trim(), e.kind, e.month, e.day, e.year, person?.id)
            }
            .sortedBy { MomentCalendar.daysUntil(LifeMoment(kind = it.kind, month = it.month, day = it.day), today) ?: Long.MAX_VALUE }

    /**
     * People Riyo hears from on at least [minDays] of the last 30 days, not yet in People and not
     * declined. Only the name Riyo already shows on Home; numbers are never proposed.
     */
    fun seen(sourceDays: List<SourceDay>, people: List<Person>, declined: Set<String>, salt: String, today: LocalDate, minDays: Int = 3, max: Int = 3): List<PersonCandidate> {
        val since = today.minusDays(30).toString()
        val known = people.flatMap { listOfNotNull(it.name, it.senderLabel) }.map { it.trim().lowercase() }.toSet()
        return sourceDays.filter { it.isPerson && it.day >= since && it.received > 0 }
            .groupBy { it.label.trim() }
            .filter { (label, _) -> label.length >= 2 && label.count { it.isDigit() } < 4 && label.lowercase() !in known && !label.contains('•') && !label.contains('*') }
            // Rows stored before the entity boundary: an app, a brand or an app's title is never offered as a person.
            .filter { (label, rows) -> com.riyo.app.domain.engine.Senders.labelCanBePerson(label, rows.first().appName, rows.first().packageName) }
            .map { (label, rows) -> PersonCandidate("person:" + key(salt, label.lowercase()), label, rows.map { it.day }.distinct().size, rows.first().appName) }
            .filter { it.days >= minDays && it.key !in declined }
            .sortedByDescending { it.days }
            .take(max)
    }

    /** "Heard from on 5 of the last 14 days": counts only, for a person linked to a sender. */
    fun heardFrom(person: Person, sourceDays: List<SourceDay>, today: LocalDate, days: Int = 14): Int? {
        val label = (person.senderLabel ?: person.name).trim().lowercase()
        val since = today.minusDays(days.toLong() - 1).toString()
        val rows = sourceDays.filter { it.isPerson && it.day >= since && it.label.trim().lowercase() == label && it.received > 0 }
        return rows.map { it.day }.distinct().size.takeIf { rows.isNotEmpty() }
    }

    // ---------------------------------------------------------------- what surfaces

    fun upcoming(people: List<Person>, moments: List<LifeMoment>, today: LocalDate, horizonDays: Long = 366, discreet: Boolean = false, hideNames: Boolean = false): List<MomentView> {
        val byId = people.associateBy { it.id }
        return moments.mapNotNull { m -> view(m, m.personId?.let(byId::get), today, discreet, hideNames)?.takeIf { it.daysUntil <= horizonDays } }
            .sortedWith(compareBy({ it.daysUntil }, { it.title }))
    }

    /**
     * The one moment Home shows, if any: today first, then tomorrow, then within [HOME_DAYS].
     * Not once the user acted on this occurrence, not while "Later" holds it.
     */
    /** [hideNames]: "Hide names on Home" (Contract v4 Decision 10): no person's name, and no title you wrote, on the card. */
    fun forHome(people: List<Person>, moments: List<LifeMoment>, today: LocalDate, now: Long, hideNames: Boolean = false): MomentView? =
        upcoming(people, moments, today, HOME_DAYS, discreet = true, hideNames = hideNames)
            .filter { v ->
                val m = v.moment
                m.handledFor != v.date.toString() && (m.snoozedUntil ?: 0L) <= now &&
                    (v.daysUntil == 0L || (m.kind != MomentKind.REMEMBRANCE && (v.daysUntil == 1L || m.kind in MomentParser.RECURRING)))
            }
            .minByOrNull { it.daysUntil }

    private val dateFmt = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)

    fun whenText(days: Long, date: LocalDate): String = when (days) {
        0L -> "Today"
        1L -> "Tomorrow"
        in 2..6 -> "In $days days"
        else -> date.format(dateFmt)
    }

    /**
     * @param discreet apply each person's Home privacy (surfaces anyone nearby could see).
     * @param hideNames "Hide names on Home": on a discreet surface, no name and no user-written title; the kind of moment only.
     */
    fun view(m: LifeMoment, person: Person?, today: LocalDate, discreet: Boolean, hideNames: Boolean = false): MomentView? {
        val date = MomentCalendar.next(m, today) ?: return null
        val days = ChronoUnit.DAYS.between(today, date)
        val noNames = discreet && hideNames
        val hidden = discreet && (hideNames || person?.privacy == PersonPrivacy.DISCREET)
        val who = person?.let { if (noNames) null else if (discreet) it.homeName else it.name }
        val title = when {
            noNames -> m.kind.label
            m.kind == MomentKind.CUSTOM || m.kind == MomentKind.OCCASION -> m.title ?: m.kind.label
            who != null -> who
            else -> m.title ?: m.kind.label
        }
        val what = when {
            noNames -> if (person != null) "Someone in your world" else "Your moment"
            m.kind == MomentKind.CUSTOM || m.kind == MomentKind.OCCASION -> if (who != null) "With $who" else "Your moment"
            who == null && m.title != null -> m.kind.label
            else -> m.kind.label
        }
        val tone = when (m.kind) {
            MomentKind.BIRTHDAY, MomentKind.GRADUATION, MomentKind.HOUSEWARMING, MomentKind.MILESTONE -> MomentTone.CELEBRATE
            MomentKind.ANNIVERSARY, MomentKind.WORK_ANNIVERSARY -> MomentTone.MARK
            MomentKind.REMEMBRANCE -> MomentTone.REMEMBER
            MomentKind.OCCASION, MomentKind.CUSTOM -> MomentTone.PLAN
        }
        val kicker = when {
            tone == MomentTone.REMEMBER -> "A DAY TO REMEMBER"
            tone == MomentTone.MARK -> "A DAY WORTH REMEMBERING"
            days == 0L && person != null -> "SOMEONE IN YOUR WORLD HAS A MOMENT TODAY"
            else -> "A MOMENT WORTH REMEMBERING"
        }
        val prompt = when (tone) {
            MomentTone.CELEBRATE -> if (person != null) "Want to do something for ${if (hidden) "them" else who}?" else "Want to plan something?"
            MomentTone.MARK -> "Want to do something to mark the day?"
            MomentTone.REMEMBER -> "A quiet moment, if you'd like one."
            MomentTone.PLAN -> "Want to plan for it?"
        }
        val years = if (m.kind.counts && !hidden) MomentCalendar.yearsOn(m, date)?.let { n -> "$n ${if (n == 1) "year" else "years"} ${whenText(days, date).lowercase().takeIf { days <= 1 } ?: "on ${date.format(dateFmt)}"}" } else null
        return MomentView(m, person, date, days, kicker, title, what, whenText(days, date), prompt, years, tone, person?.contactKey != null, hidden)
    }

    // ---------------------------------------------------------------- the moment alert (once, on the day)

    const val ALERT_HOUR = 9
    private const val ALERT_UNTIL_HOUR = 21

    fun alertKey(m: LifeMoment, on: LocalDate) = "malert:${m.id}:$on"

    /** Moments to alert now: today's, asked to remind, not yet alerted or acted on, between 9:00 and 21:00. */
    fun alertsDue(people: List<Person>, moments: List<LifeMoment>, now: Long, zone: java.time.ZoneId, alerted: Set<String>, max: Int = 3): List<MomentView> {
        val at = java.time.Instant.ofEpochMilli(now).atZone(zone)
        if (at.hour !in ALERT_HOUR until ALERT_UNTIL_HOUR) return emptyList()
        return upcoming(people, moments.filter { it.remind }, at.toLocalDate(), 0, discreet = true)
            .filter { alertKey(it.moment, it.date) !in alerted && it.moment.handledFor != it.date.toString() }
            .take(max)
    }

    /** When the next alert check should run: now (if one is due), or 9:00 on the next moment's day. */
    fun nextAlertAt(people: List<Person>, moments: List<LifeMoment>, now: Long, zone: java.time.ZoneId, alerted: Set<String>): Long? {
        if (alertsDue(people, moments, now, zone, alerted).isNotEmpty()) return now
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        fun at(d: LocalDate) = d.atTime(ALERT_HOUR, 0).atZone(zone).toInstant().toEpochMilli()
        return moments.filter { it.remind }.mapNotNull { m ->
            val d = MomentCalendar.next(m, today) ?: return@mapNotNull null
            if (at(d) > now) at(d) else MomentCalendar.next(m, today.plusDays(1))?.let(::at)
        }.minOrNull()
    }

    /** Diagnostics: counts only. Never a name, a date, a note or a contact key. */
    fun diagnostics(people: List<Person>, moments: List<LifeMoment>): List<Pair<String, Int>> = buildList {
        add("People" to people.size)
        Circle.entries.forEach { k -> add("  ${k.label}" to people.count { it.relationship.circle == k }) }
        add("Linked to a contact" to people.count { it.contactKey != null })
        add("Discreet on Home" to people.count { it.privacy == PersonPrivacy.DISCREET })
        add("Moments" to moments.size)
        MomentKind.entries.forEach { k -> moments.count { it.kind == k }.takeIf { it > 0 }?.let { add("  ${k.label}" to it) } }
        MemorySource.entries.forEach { s -> add("From ${s.name.lowercase()}" to (people.count { it.source == s } + moments.count { it.source == s })) }
        add("Reminders on" to moments.count { it.remind })
    }

    // ---------------------------------------------------------------- alert words

    /** The moment alert. [publicTitle] is all the lock screen shows: no name. */
    data class AlertText(val title: String, val text: String, val publicTitle: String)

    fun alert(v: MomentView): AlertText = AlertText(
        title = when (v.tone) {
            MomentTone.REMEMBER -> "A day to remember ${v.title}"
            MomentTone.PLAN -> "${v.title} · ${v.whenText.lowercase()}"
            else -> if (v.discreet) "${if (v.moment.kind.label.first().lowercaseChar() in "aeiou") "An" else "A"} ${v.moment.kind.label.lowercase()} ${v.whenText.lowercase()}" else if (v.person != null) "${v.title}'s ${v.moment.kind.label.lowercase()} is ${v.whenText.lowercase()}" else "${v.title} is ${v.whenText.lowercase()}"
        },
        text = v.prompt,
        publicTitle = "A moment worth remembering",
    )
}
