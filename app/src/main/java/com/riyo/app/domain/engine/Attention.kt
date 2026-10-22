package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.CustomSpace
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reminder
import com.riyo.app.domain.model.ReminderKind
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Space
import java.time.Instant
import java.time.ZoneId

enum class AttentionBucket(val label: String, val hint: String) {
    NOW("Now", "Worth a look soon"),
    TODAY("Today", "Handle sometime today"),
    LATER("Later", "Not urgent, but not forgotten"),
}

/**
 * Decides what is still "open" for the user and *when* it matters.
 * Pure and clock-injected so it can be tested and reused by Home, Spaces and diagnostics.
 */
object AttentionPlanner {
    private const val HOUR = 60 * 60 * 1000L
    private const val DAY = 24 * HOUR
    private val PLAN_CHANGES = setOf(EventType.TRAVEL_CHANGE, EventType.MEETING_CHANGE)
    private val ALWAYS_NOW = setOf(EventType.SUSPICIOUS, EventType.PAYMENT_FAILED, EventType.UPI_REQUEST)

    /**
     * In Attention right now: Riyo rates it as needing attention, and its lifecycle state is OPEN
     * (not handled, not dismissed, not expired). See [AttentionLifecycle] for the time windows.
     */
    fun isOpen(n: RiyoNotification, now: Long, reach: Boolean = false): Boolean =
        (n.needsAttention || reach) && AttentionLifecycle.effectiveState(n, now) == AttentionState.OPEN && !AttentionLifecycle.leavesHomeFlow(n)

    /**
     * DIO V1 (owner decisions DD-1, DD-2, DD-3, 2026-10-08): NOW-eligible without a level change. A reach-out ask in a
     * direct chat, a mention in a group, or a PERSISTENT thread, from a KNOWN sender. Business, app, system and unknown
     * senders never qualify, whatever the wording or the volume (the narrow ceiling). The score, the level and the safety
     * floor are untouched, and the mode is applied by the caller exactly as for every other item.
     */
    fun reachEligible(n: RiyoNotification, known: Boolean, persistent: Boolean = false): Boolean {
        if (!known) return false
        val conv = n.conversation ?: return false
        return when (Senders.kind(n)) {
            EntityKind.HUMAN -> !conv.isGroup && (com.riyo.app.domain.model.Reason.REACH_OUT_ASK in n.reasonCodes || persistent)
            EntityKind.HUMAN_GROUP -> conv.isGroup && com.riyo.app.domain.model.Reason.MENTIONED_YOU in n.reasonCodes
            else -> false
        }
    }

    fun bucket(n: RiyoNotification, now: Long, zone: ZoneId = ZoneId.systemDefault(), reach: Boolean = false): AttentionBucket {
        val age = now - n.postedAt
        val type = n.event?.type
        val due = n.event?.dueAt
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val endOfTomorrow = today.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli() - 1
        val postedToday = Instant.ofEpochMilli(n.postedAt).atZone(zone).toLocalDate() == today

        return when {
            type in ALWAYS_NOW && age <= DAY -> AttentionBucket.NOW
            // DIO V1 (DD-1, DD-2): a KNOWN person trying to reach you is Now while the item is open. No window of its own;
            // the relay's existing rules (once per instance, nothing older than 15 min pings) bound the alert.
            reach -> AttentionBucket.NOW
            // OD-1 (approved 2026-10-04): a dated payment obligation follows the user's calendar day of its due date: T-0 and
            // overdue are NOW, T-3…T-1 are TODAY (eligible once per day), earlier is LATER. See [Obligations].
            due != null && Obligations.key(n) != null -> when (Obligations.window(due, now, zone)) {
                Obligations.Window.DUE_DAY, Obligations.Window.OVERDUE -> AttentionBucket.NOW
                Obligations.Window.FINAL_DAYS -> AttentionBucket.TODAY
                Obligations.Window.BEFORE -> AttentionBucket.LATER
            }
            due != null && due <= now + 6 * HOUR -> AttentionBucket.NOW          // due within hours, or overdue
            type in PLAN_CHANGES && age <= 12 * HOUR -> AttentionBucket.NOW
            // "Your driver is 2 minutes away" matters now, and only for a little while.
            com.riyo.app.domain.model.Reason.RIDE_ARRIVING in n.reasonCodes && age <= 30 * 60_000L -> AttentionBucket.NOW
            // An event that needs something from you now (a problem, a failure), or is arriving or boarding.
            EventThreads.stageOf(n)?.phase?.let { it.needsAction && age <= DAY || (it == EventPhase.ARRIVING || it == EventPhase.BOARDING) && age <= 45 * 60_000L } == true -> AttentionBucket.NOW
            n.level == PriorityLevel.CRITICAL && age <= 6 * HOUR -> AttentionBucket.NOW
            due != null && due <= endOfTomorrow -> AttentionBucket.TODAY          // "due tomorrow" → deal with it today
            due != null -> AttentionBucket.LATER
            postedToday -> AttentionBucket.TODAY
            else -> AttentionBucket.LATER
        }
    }

    /**
     * The instants at which [bucket] can move [n] in or out of NOW by time alone: the windows above, each the last instant
     * the old answer holds. Keep in step with [bucket]; calendar days (OD-1, "due tomorrow") are [AttentionClock]'s midnight.
     */
    fun nowWindowEnds(n: RiyoNotification): List<Long> {
        val type = n.event?.type
        val due = n.event?.dueAt
        val phase = EventThreads.stageOf(n)?.phase
        return listOfNotNull(
            if (type in ALWAYS_NOW) n.postedAt + DAY else null,
            if (due != null) due - 6 * HOUR - 1 else null,
            if (type in PLAN_CHANGES) n.postedAt + 12 * HOUR else null,
            if (com.riyo.app.domain.model.Reason.RIDE_ARRIVING in n.reasonCodes) n.postedAt + 30 * 60_000L else null,
            if (phase?.needsAction == true) n.postedAt + DAY else null,
            if (phase == EventPhase.ARRIVING || phase == EventPhase.BOARDING) n.postedAt + 45 * 60_000L else null,
            if (n.level == PriorityLevel.CRITICAL) n.postedAt + 6 * HOUR else null,
        )
    }

    /** Open items grouped NOW → TODAY → LATER, most urgent first inside each group. */
    fun plan(items: List<RiyoNotification>, now: Long, zone: ZoneId = ZoneId.systemDefault()): Map<AttentionBucket, List<RiyoNotification>> =
        planWithGuard(items, now, zone).buckets

    /**
     * NOW flood guard. NOW must stay a short list of things where waiting could matter, never
     * an inbox. The bucket rules above decide what *qualifies* for NOW; this decides what *fits*:
     *
     * 1. Every safety-critical item stays in NOW, however many there are ([isSafetyCritical]).
     * 2. Other items fill NOW, most urgent first, until NOW holds [NOW_LIMIT] items in total.
     * 3. The rest move to the top of TODAY. Nothing is hidden; [AttentionPlan.movedToToday] says how many.
     */
    fun planWithGuard(
        items: List<RiyoNotification>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        mode: ModeContext = ModeContext.NORMAL,
        /** Active reminders and snoozes (the user's own "remind me" / "later"), by notification id. */
        reminders: Map<Long, Reminder> = emptyMap(),
        /** The user's "Same bill?" answers by pair key (true = one bill); see [Obligations.Index]. */
        billLinks: (String) -> Boolean? = { null },
        /** DIO V1 (DD-3): whether a sender is KNOWN (`Known.of`); the default knows nobody, so nothing new qualifies. */
        known: (RiyoNotification) -> Boolean = { false },
    ): AttentionPlan {
        // Context layer (after priority, before planning): SURFACE / DEFER → LATER / QUIET → held
        // back / BRING_FORWARD → TODAY. Normal mode decides SURFACE for everything, exactly as before.
        val held = mutableListOf<RiyoNotification>()
        // DIO V1: Communication Threads that are PERSISTENT right now (DD-1), and what is NOW-eligible by reach (DD-2).
        val persistent = CommunicationThreads.persistentIds(items, known)
        fun reach(n: RiyoNotification) = reachEligible(n, known(n), n.id in persistent)
        // Event layer: several notifications about one real-world event (a ride, a parcel, a trip)
        // are one attention object. The newest update speaks for it; older ones stay in History.
        val threads = EventThreads.link(items)
        var superseded = 0
        var completed = 0
        // Your reminders: a reminder follows its event to the newest update. A due one brings the item
        // to the top of NOW (you asked); a snooze keeps it out of Attention until its time.
        val byTarget = reminders.values.associateBy { r ->
            threads[r.notificationId]?.takeIf { it.key == r.threadKey }?.latest?.id ?: r.notificationId
        }
        val due = byTarget.filterValues { it.isDue(now) }.keys
        val snoozed = byTarget.filterValues { it.kind == ReminderKind.SNOOZE && !it.isDue(now) }.keys
        // OD-1: one obligation is one object (its latest update), and a completed one does not resurface.
        val obligations = Obligations.Index(items, zone, billLinks)
        // Active = open, not snoozed, not an older update of an event that has moved on.
        val active = items.asSequence()
            .filter { AttentionLifecycle.effectiveState(it, now) == AttentionState.OPEN }
            // Contract v4 Decision 2: tapped or swiped stays OPEN (findable in the Centre) but leaves the Home flow, unless an obligation remains.
            .filter { !AttentionLifecycle.leavesHomeFlow(it) }
            .filter { it.id !in snoozed }
            .filter { n -> n.id in due || !obligations.hides(n) }
            .filter { n -> n.id in due || !EventThreads.isSuperseded(n, threads).also { if (it && n.needsAttention) superseded++ } }
            // A finished event (delivered, trip completed, refunded) leaves Attention; a new problem in it stays.
            .filter { n -> n.id in due || !EventThreads.isSettled(n, threads).also { if (it && n.needsAttention) completed++ } }
            // An unfinished event that went quiet (evidence too old for its stage) is not current any more.
            .filter { n -> n.id in due || !EventThreads.isStale(n, threads, now).also { if (it && n.needsAttention) completed++ } }
            .toList()
        val qualified = active.mapNotNull { n ->
            val treatment = ModePolicy.decide(n, mode, now).treatment
            when {
                n.id in due -> n to AttentionBucket.NOW
                treatment == ModeTreatment.BRING_FORWARD -> n to AttentionBucket.TODAY
                !n.needsAttention && !reach(n) -> null
                treatment == ModeTreatment.QUIET -> { held += n; null }
                treatment == ModeTreatment.DEFER -> n to AttentionBucket.LATER
                else -> n to bucket(n, now, zone, reach(n))
            }
        }
        // Thread layer: notifications from one person or one conversation are ONE attention object.
        // The thread goes where its most urgent notification goes; its lead is its most important
        // notification (safety first), not simply the latest. Its members are all its active
        // notifications, so ✓ Handled on the thread resolves every one of them.
        val activeByThread = active.groupBy { ThreadResolver.threadId(it) }
        val threadOfLead = mutableMapOf<Long, AttentionThread>()
        val leadOrder = compareBy<RiyoNotification> { if (isSafetyCritical(it) || it.id in due) 0 else 1 }
            .thenBy { if (it.isPinned) -1 else it.level.ordinal }
            .thenByDescending { it.postedAt }
        val grouped = qualified.groupBy { ThreadResolver.threadId(it.first) }.map { (tid, list) ->
            val bucket = AttentionBucket.entries[list.minOf { it.second.ordinal }]
            val lead = list.map { it.first }.sortedWith(leadOrder).first()
            val members = activeByThread[tid].orEmpty().sortedBy { it.postedAt }
            threadOfLead[lead.id] = AttentionThread(tid, lead, members.ifEmpty { listOf(lead) })
            lead to bucket
        }.groupBy({ it.second }, { it.first })
        fun hasDue(lead: RiyoNotification) = threadOfLead[lead.id]?.members?.any { it.id in due } == true
        // Safety threads and your due reminders are never pushed out of NOW by the flood guard; the
        // limit counts threads, not notifications.
        val (safety, others) = grouped[AttentionBucket.NOW].orEmpty().partition { isSafetyCritical(it) || hasDue(it) }
            .let { (s, o) -> s.sortedWith(defaultOrder) to o.sortedWith(defaultOrder) }
        val room = (NOW_LIMIT - safety.size).coerceAtLeast(0)
        val keptNow = safety + others.take(room)
        val moved = others.drop(room)

        val buckets = linkedMapOf<AttentionBucket, List<RiyoNotification>>()
        if (keptNow.isNotEmpty()) buckets[AttentionBucket.NOW] = keptNow
        val today = moved + grouped[AttentionBucket.TODAY].orEmpty().sortedWith(defaultOrder)
        if (today.isNotEmpty()) buckets[AttentionBucket.TODAY] = today
        grouped[AttentionBucket.LATER]?.let { buckets[AttentionBucket.LATER] = it.sortedWith(defaultOrder) }
        return AttentionPlan(
            buckets, movedToToday = moved.size, heldBack = held, mode = mode.mode, threads = threads, superseded = superseded,
            reminded = keptNow.filter { hasDue(it) }.map { it.id }.toSet(), snoozed = snoozed.size,
            attentionThreads = threadOfLead, completed = completed, persistent = persistent,
            reached = qualified.filter { reach(it.first) }.map { it.first.id }.toSet(),
        )
    }

    /**
     * Ids in Attention right now, ignoring modes: open, needing attention, and not an older update
     * of an event that has moved on. For counts outside the plan (Space cards).
     */
    fun openIds(items: List<RiyoNotification>, now: Long): Set<Long> {
        val threads = EventThreads.link(items)
        return items.filter { isOpen(it, now) && !EventThreads.isPast(it, threads) && !EventThreads.isStale(it, threads, now) }.map { it.id }.toSet()
    }

    /** At most this many items in NOW, unless more of them are safety-critical. */
    const val NOW_LIMIT = 3

    private val SAFETY_EVENTS = setOf(EventType.SUSPICIOUS, EventType.PAYMENT_FAILED)

    /** Suspicious transaction, failed payment, or a security/account alert. Never demoted from NOW. */
    fun isSafetyCritical(n: RiyoNotification): Boolean =
        n.event?.type in SAFETY_EVENTS || TextSignals.extract(n.title, n.text).securityAlert

    /** Nearest deadline first, then pinned/severity, then newest. In NOW, safety items come before all of these. */
    private val defaultOrder = compareBy<RiyoNotification> { it.event?.dueAt ?: Long.MAX_VALUE }
        .thenBy { if (it.isPinned) -1 else it.level.ordinal }
        .thenByDescending { it.postedAt }
}

/**
 * Light view filters on Home. They only narrow what is shown inside NOW / TODAY / LATER; the plan
 * (and the NOW flood guard) is always computed on everything.
 */
enum class AttentionFilter(val label: String) {
    ALL("All"),
    PEOPLE("People"),
    WORK("Work"),
    GROUPS("Groups");

    fun matches(n: RiyoNotification): Boolean = when (this) {
        ALL -> true
        PEOPLE -> n.conversation?.kind == com.riyo.app.domain.model.ConversationKind.DIRECT && n.event?.type?.isFinancial != true
        WORK -> n.category == Category.WORK || com.riyo.app.domain.model.Reason.WORK_CONVERSATION in n.reasonCodes
        GROUPS -> n.conversation?.isGroup == true
    }
}

/** The Attention plan plus how many items the NOW flood guard moved to TODAY. */
data class AttentionPlan(
    val buckets: Map<AttentionBucket, List<RiyoNotification>>,
    val movedToToday: Int,
    /** Would need attention, but the current mode keeps them quiet for now (still stored, still in History). */
    val heldBack: List<RiyoNotification> = emptyList(),
    val mode: AttentionMode = AttentionMode.NORMAL,
    /** Event threads by member notification id (for "3 related updates"). */
    val threads: Map<Long, EventThread> = emptyMap(),
    /** Older updates that left Attention because their event moved on (still in History). */
    val superseded: Int = 0,
    /** Updates of events that finished (delivered, completed, refunded): out of Attention, still in History. */
    val completed: Int = 0,
    /** Items in NOW because a reminder you set is due. */
    val reminded: Set<Long> = emptySet(),
    /** Items you snoozed that are out of Attention until their time. */
    val snoozed: Int = 0,
    /** The thread each attention item leads (by the lead notification's id). */
    val attentionThreads: Map<Long, AttentionThread> = emptyMap(),
    /** DIO V1 (DD-1): members of Communication Threads that are PERSISTENT right now (derived, never stored). */
    val persistent: Set<Long> = emptySet(),
    /** DIO V1 (DD-2): items in Attention by reach eligibility (a KNOWN person's reach-out, mention or persistence). */
    val reached: Set<Long> = emptySet(),
) {
    /** The thread [n] leads in Attention (a single notification is a thread of one). */
    fun attentionThread(n: RiyoNotification): AttentionThread =
        attentionThreads[n.id] ?: AttentionThread(ThreadResolver.threadId(n), n, listOf(n))

    /** Every notification represented in Attention (leads and the rest of their threads). */
    val allMembers: List<RiyoNotification> get() = all.flatMap { attentionThread(it).members }.distinctBy { it.id }

    val all: List<RiyoNotification> get() = buckets.values.flatten()

    /** The event this item is the latest update of, when it has more than one update. */
    fun threadOf(n: RiyoNotification): EventThread? = threads[n.id]?.takeIf { it.updates > 1 }
    operator fun get(b: AttentionBucket): List<RiyoNotification> = buckets[b].orEmpty()
}

/** How a Space feels right now; says more than an unread count. */
enum class SpaceState(val label: String) {
    NEEDS_ATTENTION("Needs attention"),
    ACTIVE("Active"),
    HANDLED("All handled"),
    NOTHING_IMPORTANT("Nothing important"),
    QUIET("Quiet"),
}

data class SpaceSummary(
    /** The default Space, or null for a custom Space (see [custom]). */
    val space: Space?,
    val total: Int,
    val needsAttention: Int,
    val unread: Int,
    /** Most recent item, for "SBI · 10:42" style recent activity. */
    val latest: RiyoNotification?,
    val state: SpaceState = SpaceState.QUIET,
    /** Up to three things that happened, in words: "₹12,500 debited", "Card payment due tomorrow". */
    val highlights: List<String> = emptyList(),
    /** Number of recent items Riyo understood as events (debits, deliveries, meeting changes…). */
    val recentEvents: Int = 0,
    /** Set for a user-created Space. */
    val custom: CustomSpace? = null,
    /** Activity numbers that fit this Space ("3 transactions", "4 conversations"); counts only, never content. */
    val stats: List<SpaceStat> = emptyList(),
) {
    /** Spaces show activity, not content: "1 needs attention" / "Nothing needs attention" / "Quiet". */
    val attentionLine: String get() = SpaceStats.attentionLine(needsAttention, total)
    val notificationsLine: String get() = SpaceStats.notificationsLine(total)
    /** When something last happened here: a time, never what it was. */
    val latestAt: Long? get() = latest?.postedAt
    /** The card's status line: "2 things need attention", or the state ("Active", "Quiet"…). */
    val stateLine: String
        get() = when {
            state != SpaceState.NEEDS_ATTENTION -> state.label
            needsAttention == 1 -> "1 thing needs attention"
            else -> "$needsAttention things need attention"
        }

    /** Space id for navigation and keys: the default Space name or the custom id. */
    val id: String get() = custom?.id ?: space!!.name
    val label: String get() = custom?.name ?: space!!.label

    /** Fallback when there is nothing to name: "1 needs attention · 3 recent events". */
    val summaryLine: String
        get() = listOfNotNull(
            if (needsAttention > 0) "$needsAttention need${if (needsAttention == 1) "s" else ""} attention" else null,
            if (recentEvents > 0) "$recentEvents recent event${if (recentEvents == 1) "" else "s"}" else null,
        ).joinToString(" · ").ifEmpty { state.label }
}

data class DashboardSnapshot(
    val receivedToday: Int,
    val importantToday: Int,
    val usefulToday: Int,
    val filteredToday: Int,
    /** Same set the Attention screen shows, so the numbers always agree. */
    val openAttention: List<RiyoNotification>,
    val nowItems: List<RiyoNotification>,
    val spaces: List<SpaceSummary>,
    val plan: AttentionPlan = AttentionPlan(emptyMap(), 0),
    /** Captured but kept quiet by the current mode and still open (0 in Normal). */
    val waitingQuietly: Int = 0,
) {
    val headline: String
        get() = when (openAttention.size) {
            0 -> "Nothing urgent right now."
            1 -> "1 thing needs your attention."
            else -> "${openAttention.size} things need your attention."
        }

    /** Home's first line: what to do, not how much arrived. */
    val focus: Focus get() = Focus.of(plan, waitingQuietly)   // conservative: no calm words (fullyObserved = false)
}

/** "2 things need you now" + "1 more for today". Worded around action, never around volume. */
data class Focus(val title: String, val detail: String?) {
    companion object {
        private fun things(n: Int) = if (n == 1) "1 thing" else "$n things"

        /**
         * @param waitingQuietly items the current mode is keeping quiet. In a non-Normal mode the
         * user should be able to trust that Riyo is quiet on purpose, so the count is said once.
         * @param fullyObserved A18: the calm words ("You're clear.", "Nothing needs you today.") only when Riyo is fully observed now
         * ([com.riyo.app.domain.engine.Visibility.fullyObservedNow]); otherwise counts only, or an empty title.
         */
        fun of(plan: AttentionPlan, waitingQuietly: Int = 0, fullyObserved: Boolean = false): Focus {
            val now = plan[AttentionBucket.NOW].size
            val today = plan[AttentionBucket.TODAY].size
            val later = plan[AttentionBucket.LATER].size
            if (plan.mode != AttentionMode.NORMAL && now == 0) {
                val waiting = when (waitingQuietly) {
                    0 -> null
                    1 -> "1 notification is waiting quietly."
                    else -> "$waitingQuietly notifications are waiting quietly."
                }
                return when {
                    today > 0 -> Focus("Nothing urgent. ${things(today)} for today.", waiting)
                    !fullyObserved -> Focus("", waiting)
                    else -> Focus("You're clear.", listOfNotNull("Nothing important needs your attention right now.", waiting).joinToString(" "))
                }
            }
            return when {
                now > 0 -> Focus(
                    "${things(now)} ${if (now == 1) "needs" else "need"} you now.",
                    listOfNotNull(
                        if (today > 0) "${things(today)} for today" else null,
                        if (later > 0) "$later later" else null,
                    ).joinToString(" · ").ifEmpty { null },
                )
                today > 0 -> Focus("Nothing urgent. ${things(today)} for today.", if (later > 0) "$later coming up later" else null)
                later > 0 && !fullyObserved -> Focus("${things(later)} coming up later", null)
                later > 0 -> Focus("Nothing needs you today.", "${things(later)} coming up later")
                !fullyObserved -> Focus("", null)
                else -> Focus("You're clear.", "If something important arrives, it will be here. No need to keep checking.")
            }
        }
    }
}

object Dashboard {
    fun build(
        items: List<RiyoNotification>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        catalog: SpaceCatalog = SpaceCatalog.EMPTY,
        mode: ModeContext = ModeContext.NORMAL,
        reminders: Map<Long, Reminder> = emptyMap(),
        billLinks: (String) -> Boolean? = { null },
        /** DIO V1 (DD-3): whether a sender is KNOWN; the default knows nobody. */
        known: (RiyoNotification) -> Boolean = { false },
    ): DashboardSnapshot {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
        // Handled items still happened today: counts describe what arrived, not what is open.
        val todays = items.filter { it.postedAt >= start }
        val plan = AttentionPlanner.planWithGuard(items, now, zone, mode, reminders, billLinks, known)
        // Waiting quietly = held back right now (would need attention), plus anything the mode held
        // when it arrived since this mode started, as long as it is still open.
        val waiting = if (mode.mode == AttentionMode.NORMAL) 0 else (plan.heldBack.map { it.id } + items.filter {
            it.heldByMode && it.modeAtArrival == mode.mode && it.postedAt >= mode.since &&
                AttentionLifecycle.effectiveState(it, now) == AttentionState.OPEN
        }.map { it.id }).toSet().size
        return DashboardSnapshot(
            receivedToday = todays.size,
            importantToday = todays.count { it.needsAttention },
            usefulToday = todays.count { !it.needsAttention && it.level == PriorityLevel.NORMAL },
            filteredToday = todays.count { !it.needsAttention && it.level.isFiltered },
            openAttention = plan.all,
            nowItems = plan[AttentionBucket.NOW],
            plan = plan,
            spaces = summarizeSpaces(items.filter { now - it.postedAt <= DAY_MS }, now, zone, catalog),
            waitingQuietly = waiting,
        )
    }

    /**
     * All default Spaces (even empty ones, so the layout is stable), plus OTHER if it has content,
     * then the user's enabled custom Spaces in their order. Items are grouped by where they *live*
     * (effective Space id), so something moved into "Deals" no longer counts in Shopping.
     */
    fun summarizeSpaces(
        items: List<RiyoNotification>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        catalog: SpaceCatalog = SpaceCatalog.EMPTY,
    ): List<SpaceSummary> {
        // An item in a Space that is no longer active (a moment before re-filing) shows under Riyo's own choice.
        val bySpace = items.groupBy { if (catalog.isActive(it.spaceId)) it.spaceId else it.category.name }
        val defaults = Category.DEFAULT_SPACES + if (bySpace[Category.OTHER.name].isNullOrEmpty()) emptyList() else listOf(Category.OTHER)
        val openIds = AttentionPlanner.openIds(items, now)      // one per real-world event
        val threads = EventThreads.link(items)
        return defaults.map { summary(bySpace[it.name].orEmpty(), now, zone, openIds, threads, space = it) } +
            catalog.enabledCustom.map { summary(bySpace[it.id].orEmpty(), now, zone, openIds, threads, custom = it) }
    }

    private fun summary(
        list: List<RiyoNotification>, now: Long, zone: ZoneId, openIds: Set<Long>, threads: Map<Long, EventThread>,
        space: Category? = null, custom: CustomSpace? = null,
    ): SpaceSummary {
        val open = list.count { it.id in openIds }
        return SpaceSummary(
            space = space,
            total = list.size,
            needsAttention = open,
            unread = list.count { !it.isRead },
            latest = list.maxByOrNull { it.postedAt },
            state = spaceState(list, open),
            highlights = highlights(list, now, zone),
            recentEvents = list.count { isNameable(it) },
            custom = custom,
            stats = SpaceStats.of(space, list, threads),
        )
    }

    /**
     * Needs attention (something open) → Active (something useful or an event happened) →
     * All handled (important things came and were dealt with) → Nothing important (only
     * low-value items) → Quiet (nothing at all).
     */
    fun spaceState(list: List<RiyoNotification>, open: Int): SpaceState {
        val important = list.filter { it.needsAttention }
        return when {
            open > 0 -> SpaceState.NEEDS_ATTENTION
            important.isNotEmpty() && important.all { it.state == AttentionState.HANDLED || it.state == AttentionState.DISMISSED } ->
                SpaceState.HANDLED
            list.any { !it.level.isFiltered || it.event != null && it.event.type != com.riyo.app.domain.model.EventType.OTP } -> SpaceState.ACTIVE
            list.isNotEmpty() -> SpaceState.NOTHING_IMPORTANT
            else -> SpaceState.QUIET
        }
    }

    /** Open attention items first, then by importance, then newest; one line per distinct thing. */
    /** An event worth naming in a summary: not a one-time code, not something Riyo filtered as noise. */
    private fun isNameable(n: RiyoNotification): Boolean =
        n.event != null && n.event.type != com.riyo.app.domain.model.EventType.OTP && !(n.level == PriorityLevel.NOISE && !n.isPinned)

    fun highlights(list: List<RiyoNotification>, now: Long, zone: ZoneId, max: Int = 3): List<String> =
        list.filter { isNameable(it) }
            .sortedWith(
                compareBy<RiyoNotification> { if (AttentionPlanner.isOpen(it, now)) 0 else 1 }
                    .thenBy { it.level.ordinal }
                    .thenByDescending { it.postedAt }
            )
            .mapNotNull { EventPhrase.of(it, now, zone) }
            .distinct()
            .take(max)

    private const val DAY_MS = 24 * 60 * 60 * 1000L
}
