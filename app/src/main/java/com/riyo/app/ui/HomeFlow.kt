package com.riyo.app.ui

import com.riyo.app.domain.behaviour.Habit
import com.riyo.app.domain.behaviour.HabitKind
import com.riyo.app.domain.behaviour.Habits
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.LiveEvent
import com.riyo.app.domain.engine.Ask
import com.riyo.app.domain.engine.PersonWaiting
import com.riyo.app.domain.engine.Upcoming
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/*
 * HOME — THE ATTENTION FLOW. One flow through time, in three zones:
 *
 *   NOW    genuinely current: what needs you (urgent threads), events in motion, people waiting on you, an invitation
 *   NEXT   approaching: due today or tomorrow, approaching events, open requests, things for today, older open things
 *   LATER  further ahead, and only real future things: due after tomorrow; plus, clearly marked as "Riyo noticed",
 *          a weekly routine expected in the coming days (a prediction, never shown as a commitment)
 *
 * Presentation only. Which item needs attention, and how much, is decided upstream (priority, modes, the attention
 * planner, event freshness); this only places what they decided along the flow. One real thing is one object: a thread
 * that is an event's notification folds into that event, and a due date shown once. Settings offers and suggestions
 * never enter the flow (they live in the Riyo Centre).
 */
enum class FlowZone(val label: String) { NOW("Now"), NEXT("Next"), LATER("Later") }

enum class FlowKind { THREAD, EVENT, WAITING, DUE, ASK, ROUTINE, INVITE }

data class FlowObject(
    val key: String,
    val zone: FlowZone,
    val kind: FlowKind,
    /** SOURCE: the app (package name is the identity), or null for Riyo's own invitations. */
    val packageName: String?,
    val appName: String?,
    /** Riyo's words for what it is ("Driver arriving", "Mom", "Bill"): never the message text. */
    val title: String,
    /** A second line in Riyo's words ("2 new messages", "Ride"), or null. */
    val detail: String?,
    /** When or where it stands ("3 min ago", "Tomorrow", "Important"). */
    val meta: String,
    /** Needs you (warm) vs on its way (calm). */
    val needsYou: Boolean,
    /** A prediction from your own pattern (shown as "Riyo noticed"), never a commitment. */
    val predicted: Boolean = false,
    val thread: HomeThread? = null,
    val event: LiveEvent? = null,
    val leadId: Long? = null,
    val threadId: String? = null,
    val people: List<PersonWaiting> = emptyList(),
)

data class FlowBand(val zone: FlowZone, val objects: List<FlowObject>) {
    val shown: List<FlowObject> get() = objects.take(HomeFlow.CAP)
    val more: Int get() = (objects.size - HomeFlow.CAP).coerceAtLeast(0)
}

object HomeFlow {
    /**
     * THE definition of "needs you" on Home (Contract v4 Invariant 1): the objects the flow marks [FlowObject.needsYou].
     * The horizon's words and the band labels both read this count; nothing else decides it.
     */
    fun needsYou(bands: List<FlowBand>): Int = bands.sumOf { b -> b.objects.count { it.needsYou } }

    /** A band's label: "Needs you now" only when something in it needs you. */
    fun hint(band: FlowBand): String = when (band.zone) {
        FlowZone.NOW -> if (band.objects.any { it.needsYou }) "Needs you now" else "Now"
        FlowZone.NEXT -> "Coming up"
        FlowZone.LATER -> "Further ahead"
    }

    /** At most this many primary objects per zone; the rest are "+N more". */
    const val CAP = 3
    private const val DAY = 86_400_000L

    fun of(
        current: List<LiveEvent>,
        approaching: List<LiveEvent>,
        urgent: List<HomeThread>,
        waiting: List<HomeThread>,
        people: List<PersonWaiting>,
        upcoming: List<Upcoming>,
        asks: List<Ask>,
        invites: List<FlowObject> = emptyList(),
        routines: List<FlowObject> = emptyList(),
        now: Long,
        zone: ZoneId,
        pkgOf: (Long) -> String? = { null },
        ago: (Long) -> String = { agoLabel(now, it) },
    ): List<FlowBand> {
        val endOfTomorrow = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        val eventLeads = (current + approaching).map { it.leadId }.toSet()
        val used = HashSet<Long>()
        fun fresh(id: Long) = used.add(id)
        // A thread whose notifications include an event's latest update is that event: one object.
        fun standalone(h: HomeThread) = h.thread.ids.none { it in eventLeads }

        val nowObjs = ArrayList<FlowObject>()
        // Safety first, then the rest by the planner's own order.
        urgent.filter(::standalone).sortedByDescending { AttentionPlanner.isSafetyCritical(it.lead) }.forEach { h ->
            if (fresh(h.lead.id)) nowObjs += thread(h, FlowZone.NOW, needsYou = true)
        }
        current.forEach { e -> if (fresh(e.leadId)) nowObjs += event(e, FlowZone.NOW, ago) }
        if (people.isNotEmpty()) nowObjs += FlowObject("waiting", FlowZone.NOW, FlowKind.WAITING,
            people.first().leadId.let(pkgOf), people.first().appName,
            if (people.size == 1) "${people.first().name} is waiting on you" else "${people.size} people waiting on you",
            null, "Longest ${com.riyo.app.domain.engine.Horizon.longest(people.maxOf { it.waitedMs })}", needsYou = true, people = people)
        nowObjs += invites

        val nextObjs = ArrayList<FlowObject>()
        val laterObjs = ArrayList<FlowObject>()
        upcoming.forEach { u ->
            if (!fresh(u.leadId)) return@forEach
            // OD-1: a dated payment obligation is NOW (needs you) on its due date and when overdue, "Coming up" on
            // T-3…T-1, and further ahead before that. Anything else dated keeps the earlier rule.
            val zone = when (u.window) {
                com.riyo.app.domain.engine.Obligations.Window.DUE_DAY, com.riyo.app.domain.engine.Obligations.Window.OVERDUE -> FlowZone.NOW
                com.riyo.app.domain.engine.Obligations.Window.FINAL_DAYS -> FlowZone.NEXT
                com.riyo.app.domain.engine.Obligations.Window.BEFORE -> FlowZone.LATER
                null -> if (u.dueAt < endOfTomorrow) FlowZone.NEXT else FlowZone.LATER
            }
            val o = FlowObject("due:${u.key}", zone, FlowKind.DUE, u.packageName, u.appName,
                u.label, u.alsoFrom.takeIf { it.isNotEmpty() }?.let { "Also in ${it.joinToString(", ")}" + (u.matchedBy?.let { m -> " · $m" } ?: "") }, u.whenLine,
                needsYou = u.overdue || zone == FlowZone.NOW, leadId = u.leadId)
            when (o.zone) { FlowZone.NOW -> nowObjs += o; FlowZone.NEXT -> nextObjs += o; FlowZone.LATER -> laterObjs += o }
        }
        approaching.forEach { e -> if (fresh(e.leadId)) nextObjs += event(e, FlowZone.NEXT, ago) }
        asks.forEach { a ->
            if (fresh(a.leadId)) nextObjs += FlowObject("ask:${a.threadId}", FlowZone.NEXT, FlowKind.ASK, pkgOf(a.leadId), a.appName,
                a.name, "Open request", ago(a.askedAt), needsYou = false, leadId = a.leadId, threadId = a.threadId)
        }
        waiting.filter(::standalone).forEach { h ->
            if (!fresh(h.lead.id)) return@forEach
            val due = h.lead.event?.dueAt
            // LATER only for a real future date; an older open thing with no date stays in NEXT ("still open").
            if (h.bucket == AttentionBucket.LATER && due != null && due >= endOfTomorrow) laterObjs += thread(h, FlowZone.LATER, needsYou = false)
            else nextObjs += thread(h, FlowZone.NEXT, needsYou = false)
        }
        laterObjs += routines

        return listOf(FlowBand(FlowZone.NOW, nowObjs), FlowBand(FlowZone.NEXT, nextObjs), FlowBand(FlowZone.LATER, laterObjs))
    }

    /**
     * Weekly routines expected in the next days (not today: today's pattern is Home's observation). Predictions from
     * your own usage, shown as "Riyo noticed" with the app's identity, never as an appointment.
     */
    fun routines(habits: List<Pair<Habit, String>>, packageNames: Map<String, String> = emptyMap(), now: Long, zone: ZoneId, days: Int = 6): List<FlowObject> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return habits.filter { (h, _) -> h.kind == HabitKind.WEEKLY && h.weekday != null }
            .mapNotNull { (h, name) ->
                val ahead = ((h.weekday!!.value - today.dayOfWeek.value) + 7) % 7
                if (ahead !in 1..days) return@mapNotNull null
                FlowObject("routine:${h.key}", FlowZone.LATER, FlowKind.ROUTINE, h.packageName, packageNames[h.packageName] ?: name,
                    name + (h.hour?.let { ", usually around ${Habits.hourLabel(it)}" } ?: ""),
                    "Seen on ${Habits.evidence(h)}",                       // Invariant 8 #4: the strength behind "usually"
                    if (ahead == 1) "Tomorrow" else dayName(h.weekday), needsYou = false, predicted = true) to ahead
            }
            .sortedBy { it.second }.map { it.first }
    }

    private fun dayName(d: DayOfWeek) = d.getDisplayName(TextStyle.FULL, Locale.ENGLISH)

    private fun thread(h: HomeThread, zone: FlowZone, needsYou: Boolean): FlowObject {
        val s = h.summary
        val chat = h.thread.isConversation
        return FlowObject("t:${h.thread.id}", zone, FlowKind.THREAD, h.lead.packageName, h.lead.appName,
            s.title, s.countLine.takeIf { chat || it != null },
            if (needsYou) s.levelLabel else s.timeLine.removePrefix("Latest activity · "),
            needsYou = needsYou, thread = h, leadId = h.lead.id, threadId = h.thread.id)
    }

    private fun event(e: LiveEvent, zone: FlowZone, ago: (Long) -> String) = FlowObject("e:${e.key}", zone, FlowKind.EVENT, e.packageName, e.appName,
        e.stage.label, e.kind.label + if (e.updates > 1) " · ${e.updates} updates" else "", ago(e.updatedAt),
        needsYou = e.alert, event = e, leadId = e.leadId)

    fun agoLabel(now: Long, at: Long): String {
        val m = ((now - at) / 60_000L).coerceAtLeast(0)
        return when {
            m < 1 -> "just now"
            m < 60 -> "$m min ago"
            m < 24 * 60 -> "${m / 60} h ago"
            else -> "${m / (24 * 60)} d ago"
        }
    }
}
