package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * Phase 4H — HOME MOMENTS. The hero tells the user, at a glance and from real data only:
 * how much is waiting (the tide), what is held far away (lanterns), what today still holds (marks
 * on the day line), how long they can put the phone down (clear until), who is waiting on them
 * (people), and, once a day, how the night or the day went (rituals). No message text, no amounts,
 * no streaks.
 */

/** A timed moment today, drawn on the day line: "3 PM · Meeting". */
data class DayMark(val at: Long, val hour: Float, val label: String, val time: String)

/** Someone waiting on the user. The ring fills with how long they've waited, at the user's own pace. */
data class PersonWaiting(
    val threadId: String,
    val leadId: Long,
    /** Masked identity (never a raw number). */
    val name: String,
    val initial: String,
    val appName: String,
    val waitedMs: Long,
    /** 0..1: waited / (3 × the user's usual pace for them, or 2 h). */
    val progress: Float,
    val isConversation: Boolean,
)

enum class RitualKind { MORNING, EVENING }

/** Once a day: the sky rises (morning) or sets (evening) with what really happened. */
data class Ritual(val kind: RitualKind, val key: String, val title: String, val line: String)

object HomeMoments {
    private const val HOUR = 3_600_000L
    private val TIMED = setOf(
        EventType.APPOINTMENT, EventType.MEETING_CHANGE, EventType.TRAVEL_CHANGE,
        EventType.BILL_DUE, EventType.CARD_DUE, EventType.EMI_DUE, EventType.AUTOPAY,
    )
    private val clock = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

    /** "3 PM" / "3:30 PM". */
    fun time(at: Long, zone: ZoneId): String {
        val t = Instant.ofEpochMilli(at).atZone(zone).toLocalTime()
        return (if (t.minute == 0) DateTimeFormatter.ofPattern("h a", Locale.ENGLISH) else clock).format(t)
    }

    private fun label(t: EventType): String = when (t) {
        EventType.MEETING_CHANGE -> "Meeting"
        EventType.TRAVEL_CHANGE -> "Trip"
        else -> ComingUp.label(t)
    }

    /** True when only a date was known (the reader stores those at 23:59). */
    fun dateOnly(at: Long, zone: ZoneId): Boolean = Instant.ofEpochMilli(at).atZone(zone).toLocalTime().let { it.hour == 23 && it.minute == 59 }

    /** Today's timed moments (open, with a real time of day), soonest first. */
    fun dayMarks(all: List<RiyoNotification>, now: Long, zone: ZoneId, max: Int = 4, day: LocalDate? = null): List<DayMark> {
        val today = day ?: Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return all.asSequence()
            .filter { it.state == AttentionState.OPEN && it.event?.type in TIMED && it.event?.dueAt != null }
            .map { it to it.event!!.dueAt!! }
            .filter { (_, at) -> Instant.ofEpochMilli(at).atZone(zone).toLocalDate() == today && !dateOnly(at, zone) }
            .distinctBy { (n, at) -> Triple(n.event!!.type, n.packageName, at / 60_000L) }
            .sortedBy { it.second }
            .map { (n, at) ->
                val t = Instant.ofEpochMilli(at).atZone(zone).toLocalTime()
                DayMark(at, t.hour + t.minute / 60f, label(n.event!!.type), time(at, zone))
            }
            .take(max).toList()
    }

    /**
     * When nothing needs the user: how long they can put the phone down, from KNOWN timed moments only.
     * "You're clear until your 3 PM meeting." / "Nothing scheduled for the rest of today." Null when
     * something is due today without a time (the brief says that instead).
     */
    fun clearUntil(marks: List<DayMark>, dueTodayUntimed: Boolean, now: Long, zone: ZoneId): String? {
        marks.firstOrNull { it.at > now }?.let { return "You're clear until your ${it.time} ${it.label.lowercase()}." }
        if (dueTodayUntimed) return null
        val h = Instant.ofEpochMilli(now).atZone(zone).hour
        return if (h >= 17) "Nothing scheduled for the rest of tonight." else "Nothing scheduled for the rest of today."
    }

    /** The tide: 0 when clear, rising with what's waiting (urgent counts most), never quite full. */
    fun tide(urgent: Int, waiting: Int): Float {
        val load = urgent * 1.0 + waiting * 0.35
        return (load / (load + 3.0)).toFloat()
    }

    /**
     * People and chats waiting on the user (conversations only, never money), longest wait first. Business, service and
     * automated accounts are not people waiting ([Senders.isPersonOrGroup], product decision 2026-10-04).
     * Everyone waiting is returned: Home's count is the true number (session 24: a cap of 5 made Home say "5 people" while
     * Spio said 10; "fix count", 2026-10-04). The row shows the first [SHOWN] and "+N more".
     */
    fun peopleWaiting(threads: List<AttentionThread>, model: AttentionModel, now: Long, max: Int = Int.MAX_VALUE): List<PersonWaiting> =
        threads.filter { it.isConversation && it.lead.event?.type?.isFinancial != true && it.members.all(Senders::isPersonOrGroup) }
            .map { t ->
                val waited = (now - t.firstAt).coerceAtLeast(0)
                val pace = RelevanceModel.senderKey(t.lead)?.let { model.pace[it] }
                val scale = (pace?.times(3) ?: 2 * HOUR).coerceAtLeast(15 * 60_000L)
                val name = PrivacyPresentationPolicy.identity(t.lead)
                PersonWaiting(t.id, t.lead.id, name, name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "•", t.lead.appName,
                    waited, (waited.toFloat() / scale).coerceIn(0.05f, 1f), t.isConversation)
            }
            .sortedByDescending { it.waitedMs }
            .take(max)

    /** How many people the waiting row shows before "+N more". */
    const val SHOWN = 5

    /**
     * Morning (5–11 AM, first look of the day) and evening (after 9 PM): once each per day, real
     * numbers only. [seen] holds the keys already shown.
     */
    fun ritual(
        all: List<RiyoNotification>, now: Long, zone: ZoneId, lastSeenAt: Long, seen: Set<String>,
        needYou: Int, held: Int, keptOutToday: Int,
    ): Ritual? {
        val local = Instant.ofEpochMilli(now).atZone(zone)
        val today: LocalDate = local.toLocalDate()
        val startOfDay = today.atStartOfDay(zone).toInstant().toEpochMilli()
        if (local.hour in 5..10) {
            val key = "ritual:m:$today"
            val firstLook = lastSeenAt < startOfDay + 5 * HOUR
            if (key in seen || !firstLook) return null
            val title = "Good morning"
            val line = "While you slept: " + listOfNotNull(
                if (held > 0) "$held held quietly" else null,
                when (needYou) { 0 -> "nothing urgent"; 1 -> "1 thing needs you"; else -> "$needYou things need you" },
            ).joinToString(", ") + "."
            return Ritual(RitualKind.MORNING, key, title, line)
        }
        if (local.hour >= 21) {
            val key = "ritual:e:$today"
            if (key in seen) return null
            val handled = all.count { it.state == AttentionState.HANDLED && (it.stateChangedAt ?: 0L) >= startOfDay }
            if (handled == 0 && keptOutToday == 0) return null
            val line = listOfNotNull(
                if (handled > 0) "You handled $handled today" else null,
                if (keptOutToday > 0) "$keptOutToday stayed out of your way" else null,
            ).joinToString("; ") + "."
            return Ritual(RitualKind.EVENING, key, "The day is done", line)
        }
        return null
    }
}
