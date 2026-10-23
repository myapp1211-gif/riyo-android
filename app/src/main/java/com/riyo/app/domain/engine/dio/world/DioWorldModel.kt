package com.riyo.app.domain.engine.dio.world

import com.riyo.app.domain.engine.AttentionInputs
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.engine.CommunicationThread
import com.riyo.app.domain.engine.CommunicationThreads
import com.riyo.app.domain.engine.Dashboard
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.EventPhase
import com.riyo.app.domain.engine.EventThread
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.engine.GapLevel
import com.riyo.app.domain.engine.Horizon
import com.riyo.app.domain.engine.Moment
import com.riyo.app.domain.engine.Obligations
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.engine.SourceDisposition
import com.riyo.app.domain.engine.SpaceLenses
import com.riyo.app.domain.engine.ThreadResolver
import com.riyo.app.domain.engine.ThreadState
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.changes.DioChangeType as StcaChangeType
import com.riyo.app.domain.engine.dio.changes.DioChanges
import com.riyo.app.domain.engine.dio.situations.DioPlace
import com.riyo.app.domain.engine.dio.situations.DioSituationGroup
import com.riyo.app.domain.engine.dio.situations.DioSituationKind
import com.riyo.app.domain.engine.dio.situations.DioSituations
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.ui.FlowBand
import com.riyo.app.ui.FlowKind
import com.riyo.app.ui.FlowObject
import com.riyo.app.ui.HomeFlow
import com.riyo.app.ui.HomeUiModel
import com.riyo.app.ui.Protection
import com.riyo.app.ui.dio.DioSource
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.sqrt
import com.riyo.app.domain.engine.dio.situations.DioSituation as OpenSituation

/*
 * DIO DESIGN FREEZE — THE SHARED WORLD MODEL (Stream 1; OWNER-DIO-DESIGN-FREEZE-1015; PROTOTYPE, never merged to main).
 *
 * One pure, read-only model that every frozen Dio screen (world tree, area view, situation detail, changes, archive,
 * search) codes against. It adds no table, column, engine or log. Everything comes from what Riyo already decides:
 *
 *   NEEDS_ME   = Home's needs-you set, exactly: HomeUiModel.build + HomeFlow.of with the SAME inputs HomeViewModel and
 *                HomeScreen use, then FlowObject.needsYou (HomeFlow.kt:69 is THE definition). Never inferred from words,
 *                never UNKNOWN. Per area: an object's area is its lead notification's area (SpaceLenses.spaceOf).
 *   HAPPENING  = DioSituations.of (events in progress uncapped, open conversations, coming-up dated items) and Home's
 *                other NEXT/LATER objects (open requests, threads) that Riyo can type, when not already NEEDS_ME.
 *   UNKNOWN    = a Home NEXT/LATER thread whose kind no detector recognised (no event stage, no extracted event type, not
 *                a conversation): confidence 0. Shown neutrally; never counted as NEEDS_ME.
 *   SETTLED    = ended within retention: event threads at a terminal stage (DioArchive's rule), event threads the user
 *                marked "Not important", and conversations that settled or lapsed (CommunicationThreads states).
 *
 * Changes since lastLooked: NEEDS_YOU (entered Home's needs-you set), PROGRESSED (DioChanges next stage), CHANGED
 * (change to plans, newer update, due date or amount updated), SETTLED (ended). docs/prototype/freeze/MODEL.md maps every
 * rule to its source file:line and lists what is NOT supported.
 *
 * Wording: titles and status lines are Riyo's existing labels (EventKind/EventStage labels, ComingUp labels, masked
 * identity, InstanceEnd / SourceDisposition labels). Never message text, amounts, codes, "waiting on you", typing or
 * presence. The interpretation line is PROTOTYPE copy (recorded in docs/prototype/conflicts/freeze.md).
 */

/** Presentation grammar. UNKNOWN never counts as NEEDS_ME. */
enum class DioGrammar { NEEDS_ME, HAPPENING, SETTLED, UNKNOWN }

enum class DioChangeType { NEEDS_YOU, PROGRESSED, CHANGED, SETTLED }

enum class DioSituationType { DELIVERY, FOOD_ORDER, RIDE, FLIGHT, TRAVEL_BOOKING, BILL, PAYMENT, REFUND, CONVERSATION, MEETING, APPLICATION, OTHER }

enum class DioCoverage { COVERED, PARTIAL, NOT_OBSERVED }

/** One step of a lifecycle path. [at] = when Riyo first recorded the step, null when it was not recorded. */
data class DioStage(val label: String, val reached: Boolean, val current: Boolean, val at: Long?)

data class DioSituation(
    /** Stable, deterministic: "e:<event key>", "c:<conversation id>", "d:<lead id>" (DioSituations keys) or "h:<Home key>". */
    val id: String,
    /** Riyo's own wording, never message text. */
    val title: String,
    val type: DioSituationType,
    val areaId: String,
    /** Internal state: NEW, ACTIVE, WAITING, ESCALATING, RESOLVED, EXPIRED, ACKNOWLEDGED, NO_ACTION_REQUIRED. Never shown. */
    val state: String,
    val grammar: DioGrammar,
    /** "Out for delivery", "Gate changed", "2 new messages", "Due tomorrow". */
    val statusLine: String,
    /** The latest change recorded for it within retention, if any. */
    val changeType: DioChangeType?,
    /** Provenance: the app labels its evidence came from, in order of first appearance. */
    val sources: List<String>,
    /** Stored notifications backing it. */
    val evidenceCount: Int,
    val startedAt: Long,
    val updatedAt: Long,
    /** The next step on a known stage path; null when there is no path, it is off the path, ended or has no recent update. */
    val expectedNext: String?,
    /** AttentionLifecycle.expiresAt of the lead notification (null = never expires on its own, e.g. pinned). */
    val expiresAt: Long?,
    /**
     * 0..1. Stored rows carry no detector probability (Classification.confidence is not persisted), so this is the
     * detector MATCH: 1 = a deterministic detector or the planner placed it, 0 = no detector recognised it (UNKNOWN).
     */
    val confidence: Float,
    val coverage: DioCoverage,
    /** Lifecycle path, empty when the type has none. */
    val stages: List<DioStage>,
    /** Only actions Riyo can perform today (open the source app, open in Riyo, Handled, Not important). */
    val actions: List<String>,
    /** ONE deterministic line derived from type + state (PROTOTYPE copy); null when no honest line exists. Never an ETA. */
    val interpretation: String? = null,
    /**
     * Parallel to [sources]: the package name behind each label (the package of the first notification carrying that
     * label). For icons and for opening the source app only; text always uses [sources]. Empty when not known.
     */
    val sourcePackages: List<String> = emptyList(),
    /** ADDITIVE (day dial): the event's due or expected time (epoch ms) when the model really has one; null otherwise. Display only. */
    val dueAt: Long? = null,
) {
    /** The package behind `sources[i]`, or null when not known. */
    fun packageOf(i: Int): String? = sourcePackages.getOrNull(i)
    /** The package behind a source label, or null when not known. */
    fun packageFor(label: String): String? = sources.indexOf(label).takeIf { it >= 0 }?.let(::packageOf)
}

data class DioAreaSummary(
    val areaId: String,
    val label: String,
    /** The badge: Home's needs-you objects whose lead is in this area. Equals Home's count for the area. */
    val needsMeCount: Int,
    val happening: Int,
    /** SETTLED situations in this area within retention. */
    val settledRecentCount: Int,
    /** 0..1 from real kept counts in the last 24 h: sqrt(kept / busiest area's kept), SpioMap's weight rule. */
    val activityLevel: Float,
    val coverage: DioCoverage,
    /** The latest updatedAt of any situation in this area, null when it has none. */
    val lastChanged: Long? = null,
) {
    val needsMe: Int get() = needsMeCount
    val settled: Int get() = settledRecentCount
    val activity: Float get() = activityLevel
}

data class DioChange(val situationId: String, val type: DioChangeType, val title: String, val line: String, val at: Long, val areaId: String)

data class DioWorld(
    val areas: List<DioAreaSummary>,
    val situations: List<DioSituation>,
    /** Since [lastLooked]; empty when the user never left the landing before (nothing to compare with). */
    val changesSince: List<DioChange>,
    val lastLooked: Long?,
    /** Observation interruptions (Visibility periods of 10 min or more, or still open) within retention, epoch ms. */
    val coverageGaps: List<LongRange>,
    /**
     * EVERY change within retention, newest first (the list [changesSince] filters with `at > lastLooked`). For the
     * Changes screen's periods, an area's earlier changes and a situation's change time. Same rules, one run.
     */
    val changes: List<DioChange> = emptyList(),
    /** ADDITIVE (day dial): Riyo is NOT observing right now (paused, no access, disconnected). False when observing or not provided/unknown. */
    val blindNow: Boolean = false,
    /** ADDITIVE: when the current unobserved stretch began (the open period's start); 0 when blind with no recorded period (never observed). */
    val blindSince: Long? = null,
    /**
     * ADDITIVE (A-1): the earliest instant Riyo can honestly say it has been observing from, null = not known (then no claim
     * about the hours before is possible). Today no stored source exists (see the Stream A report), so callers pass null.
     */
    val observingSince: Long? = null,
    /**
     * ADDITIVE (A-2): the objects behind Home's HERO count, per situation. Home's hero says "N things need you" with N =
     * the urgent threads when there are any (Horizon.of(urgent,...)), else HomeFlow.needsYou. True = this situation is one
     * of them. Null (hand-built worlds) = fall back to grammar == NEEDS_ME.
     */
    val heroIds: Set<String>? = null,
)

/**
 * What Riyo could observe: the current Visibility state and the stored unobserved intervals. Both come from Android
 * state the screen observes (rememberDioCoverage, c.visibility.observePeriods). Not provided = Riyo can't vouch, so
 * coverage is PARTIAL (never COVERED by default).
 */
data class DioObservation(val state: VisibilityState?, val periods: List<BlindPeriod>?, val observingSince: Long? = null) {
    companion object { val NOT_PROVIDED = DioObservation(null, null) }
}

object DioWorldModel {
    private const val DAY = 86_400_000L
    private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

    // Internal state names (never on screen).
    const val NEW = "NEW"
    const val ACTIVE = "ACTIVE"
    const val WAITING = "WAITING"
    const val ESCALATING = "ESCALATING"
    const val RESOLVED = "RESOLVED"
    const val EXPIRED = "EXPIRED"
    const val ACKNOWLEDGED = "ACKNOWLEDGED"
    const val NO_ACTION_REQUIRED = "NO_ACTION_REQUIRED"
    private val ENDED = setOf(RESOLVED, EXPIRED, ACKNOWLEDGED, NO_ACTION_REQUIRED)

    // Actions Riyo can perform (existing labels, except OPEN_IN_RIYO: prototype copy).
    const val OPEN_IN_RIYO = "Open in Riyo"
    const val HANDLED = "Handled"
    const val NOT_IMPORTANT = "Not important"
    fun openSource(appName: String) = "Open in $appName"

    /** PROTOTYPE copy (conflicts/freeze.md). */
    const val UNKNOWN_LINE = "Riyo can't tell what this is about."
    const val NO_RECENT_UPDATE = "No recent update"
    private val BARE_CLOCK = Regex("""\d{1,2}:\d{2}(\s?[AaPp][Mm])?""")

    fun of(source: DioSource, now: Long, zone: ZoneId, lastLooked: Long?, observation: DioObservation = DioObservation.NOT_PROVIDED): DioWorld {
        val all = source.all
        val catalog = source.catalog
        val inputs = source.inputs

        // ---- ONE pass over the rows: id index, area per row, kept in the last 24 h per area.
        val byId = HashMap<Long, RiyoNotification>(all.size * 2)
        val areaById = HashMap<Long, String>(all.size * 2)
        val keptToday = HashMap<String, Int>()
        for (n in all) {
            byId[n.id] = n
            val a = SpaceLenses.spaceOf(n, catalog::isActive)
            areaById[n.id] = a
            if (now - n.postedAt in 0..DAY) keptToday[a] = (keptToday[a] ?: 0) + 1
        }
        fun areaOf(n: RiyoNotification): String = areaById[n.id] ?: SpaceLenses.spaceOf(n, catalog::isActive)
        val place: (RiyoNotification) -> DioPlace? = { n -> areaOf(n).let { DioPlace(it, catalog.label(it)) } }

        val retentionDays = source.prefs.retentionDays.coerceIn(1, 30)
        val cov = Cov(observation.copy(observingSince = observation.observingSince ?: source.prefs.observingSince.takeIf { it > 0L }), now, retentionDays)

        // ---- engines (read-only)
        val parts = homeParts(source, now, zone)
        val bands = parts.bands
        val open = DioSituations.of(all, now, zone, inputs, place)
        val conversations = CommunicationThreads.derive(all, now, inputs.known)
        val convState = conversations.associate { it.id to it.state }
        val events = EventThreads.link(all).values.distinctBy { it.key }.filter { it.kind != EventKind.TRANSACTION }
        val eventByKey = events.associateBy { it.key }

        val openByKey = open.associateBy { it.key }
        val memberIndex = HashMap<Long, OpenSituation>()
        open.forEach { s -> s.steps.forEach { memberIndex.putIfAbsent(it.notificationId, s) } ; memberIndex.putIfAbsent(s.leadId, s) }

        val consumed = HashSet<String>()
        val usedIds = HashSet<Long>()
        val needs = ArrayList<Built>()
        val happening = ArrayList<Built>()
        val unknown = ArrayList<Built>()

        // ---- NEEDS_ME: Home's needs-you objects, one situation each, in Home's order.
        val flow = bands.flatMap { it.objects }
        flow.filter { it.needsYou }.forEach { o ->
            val match = when (o.kind) {
                FlowKind.EVENT -> openByKey[o.key]
                FlowKind.DUE -> o.leadId?.let { openByKey["d:$it"] ?: memberIndex[it] }
                FlowKind.THREAD -> o.thread?.let { h -> memberIndex[h.lead.id] ?: h.thread.ids.firstNotNullOfOrNull { memberIndex[it] } }
                // One person reaching out: the same conversation as its open situation (else it showed twice, once in
                // NEEDS_ME with Home's waiting wording and once in HAPPENING). Several people stay one Home object.
                FlowKind.WAITING -> o.people.singleOrNull()?.let { p -> memberIndex[p.leadId] }
                else -> null
            }?.takeIf { it.key !in consumed }
            val area = leadOf(o)?.let(byId::get)?.let(::areaOf) ?: Category.OTHER.name
            val b = if (match != null) {
                consumed += match.key
                fromOpen(match, DioGrammar.NEEDS_ME, area, byId, convState, now, zone, cov, enteredAt = enteredAt(o, byId, zone))
            } else fromHome(o, DioGrammar.NEEDS_ME, area, byId, convState, eventByKey, now, cov, zone)
            usedIds += b.memberIds
            needs += b
        }

        // ---- HAPPENING: every other open situation (uncapped).
        open.filter { it.key !in consumed }.forEach { s ->
            val b = fromOpen(s, DioGrammar.HAPPENING, s.place?.id ?: areaOf(byId.getValue(s.leadId)), byId, convState, now, zone, cov)
            usedIds += b.memberIds
            happening += b
        }

        // ---- Home's other NEXT/LATER objects not already a situation: HAPPENING when typed, UNKNOWN when not.
        flow.filter { !it.needsYou && (it.kind == FlowKind.THREAD || it.kind == FlowKind.ASK || it.kind == FlowKind.DUE || it.kind == FlowKind.EVENT) }
            .forEach { o ->
                val lead = leadOf(o)?.let(byId::get) ?: return@forEach
                if (lead.id in usedIds || memberIndex.containsKey(lead.id)) return@forEach
                val b = fromHome(o, null, areaOf(lead), byId, convState, eventByKey, now, cov, zone)
                usedIds += b.memberIds
                if (b.s.grammar == DioGrammar.UNKNOWN) unknown += b else happening += b
            }

        // ---- SETTLED within retention.
        val settled = ArrayList<Built>()
        events.forEach { t ->
            if (t.latest.postedAt > now) return@forEach
            val dismissed = t.items.firstOrNull { it.state == AttentionState.DISMISSED }
            if (!t.isComplete && dismissed == null) return@forEach
            if (t.items.any { it.id in usedIds }) return@forEach
            settled += settledEvent(t, dismissed, areaOf(t.latest), cov)
        }
        conversations.forEach { c ->
            if (c.state != ThreadState.SETTLED && c.state != ThreadState.LAPSED) return@forEach
            if (c.members.none { it.needsAttention } && c.signals.isEmpty()) return@forEach
            if (c.members.any { it.id in usedIds }) return@forEach
            settledConversation(c, areaOf(c.latest), now, cov)?.let { settled += it }
        }

        val ordered = needs + happening + unknown.sortedWith(compareByDescending<Built> { it.s.updatedAt }.thenBy { it.s.id }) +
            settled.sortedWith(compareByDescending<Built> { it.s.updatedAt }.thenBy { it.s.id })

        // ---- Changes (within retention), then since lastLooked.
        val sitById = ordered.associateBy { it.s.id }
        val sitByMember = HashMap<Long, Built>()
        ordered.forEach { b -> b.memberIds.forEach { sitByMember.putIfAbsent(it, b) } }
        val full = ArrayList<DioChange>()
        DioChanges.of(all, now, zone, retentionDays, inputs, place).forEach { c ->
            val b = c.situationKey?.let(sitById::get) ?: sitByMember[c.notificationId] ?: return@forEach
            val type = when (c.type) {
                StcaChangeType.NEXT_STAGE -> DioChangeType.PROGRESSED
                StcaChangeType.LAST_STAGE -> DioChangeType.SETTLED
                StcaChangeType.PLAN_CHANGE, StcaChangeType.REPLACED, StcaChangeType.DUE_DATE, StcaChangeType.AMOUNT -> DioChangeType.CHANGED
            }
            full += DioChange(b.s.id, type, b.s.title, c.line, c.at, b.s.areaId)
        }
        ordered.forEach { b ->
            when (b.s.grammar) {
                DioGrammar.NEEDS_ME -> b.enteredAt?.takeIf { it <= now }?.let { full += DioChange(b.s.id, DioChangeType.NEEDS_YOU, b.s.title, b.s.statusLine, it, b.s.areaId) }
                DioGrammar.SETTLED -> if (b.s.updatedAt <= now) full += DioChange(b.s.id, DioChangeType.SETTLED, b.s.title, b.s.statusLine, b.s.updatedAt, b.s.areaId)
                else -> Unit
            }
        }
        // A settling replaces the stage move recorded by the same notification (one change per moment and situation).
        val settledAt = full.filter { it.type == DioChangeType.SETTLED }.map { it.situationId to it.at }.toSet()
        val changes = full.filter { it.type == DioChangeType.SETTLED || (it.situationId to it.at) !in settledAt }
            .distinctBy { Triple(it.situationId, it.type, it.at) }
            .sortedWith(compareByDescending<DioChange> { it.at }.thenBy { it.situationId }.thenBy { it.type.ordinal })
        val latestChange = HashMap<String, DioChangeType>()
        changes.forEach { latestChange.putIfAbsent(it.situationId, it.type) }      // newest first
        val situations = ordered.map { b -> b.s.copy(changeType = latestChange[b.s.id]) }
        val since = if (lastLooked == null) emptyList() else changes.filter { it.at > lastLooked }

        // ---- Areas: the default areas in display order, Other only with content, then the user's areas.
        val ids = LinkedHashSet<String>()
        Category.DEFAULT_SPACES.forEach { ids += it.name }
        if ((keptToday[Category.OTHER.name] ?: 0) > 0 || situations.any { it.areaId == Category.OTHER.name }) ids += Category.OTHER.name
        catalog.enabledCustom.forEach { ids += it.id }
        situations.forEach { ids += it.areaId }                                        // never drop a situation's area
        val max = ids.maxOfOrNull { keptToday[it] ?: 0 }?.coerceAtLeast(1) ?: 1
        val areaCov = cov.of(now - DAY, now, open = true)
        val byArea = situations.groupBy { it.areaId }
        val areas = ids.map { id ->
            val mine = byArea[id].orEmpty()
            DioAreaSummary(
                areaId = id, label = catalog.label(id),
                needsMeCount = mine.count { it.grammar == DioGrammar.NEEDS_ME },
                happening = mine.count { it.grammar == DioGrammar.HAPPENING },
                settledRecentCount = mine.count { it.grammar == DioGrammar.SETTLED },
                activityLevel = sqrt((keptToday[id] ?: 0).toFloat() / max).coerceIn(0f, 1f),
                coverage = areaCov,
                lastChanged = mine.maxOfOrNull { it.updatedAt },
            )
        }
        // Q12 (0.57.2, owner-approved): Dio follows Home. The needs-you set is Home's (HomeFlow.needsYou) always, so Dio, Home
        // and the shade share one number. (The A-2 urgent-thread branch is gone: in the mixed case Dio's number rose to Home's.)
        val heroIds: Set<String> = ordered.filter { b -> b.s.grammar == DioGrammar.NEEDS_ME }.map { it.s.id }.toSet()
        val blind = observation.state.let { it == VisibilityState.PAUSED || it == VisibilityState.NO_ACCESS || it == VisibilityState.DISCONNECTED }
        val blindSince = if (blind) observation.periods.orEmpty().filter { it.end == null }.minOfOrNull { it.start } ?: 0L else null
        return DioWorld(areas, situations, since, lastLooked, cov.gaps.orEmpty(), changes, blind, blindSince, (observation.observingSince ?: source.prefs.observingSince).takeIf { it > 0L }, heroIds)
    }

    // ------------------------------------------------------------------------------------------------ Home parity

    /**
     * Home's flow bands from one [DioSource], built exactly as HomeViewModel (ui/ViewModels.kt:172-211) and HomeScreen
     * (HomeScreen.kt:187-200) build them. Invites and routines are left out: they are never needs-you
     * (HomeScreen.kt:191-196, HomeFlow.kt:160-163), so the needs-you set is unchanged.
     */
    fun homeBands(s: DioSource, now: Long, zone: ZoneId): List<FlowBand> = homeParts(s, now, zone).bands

    /** Home's bands with the snapshot and UI model they were built from (0.57.4: the widget's glance reuses the same plan, no second planner pass). */
    class HomeFull(val bands: List<FlowBand>, val snap: com.riyo.app.domain.engine.DashboardSnapshot, val ui: com.riyo.app.ui.HomeUiState)

    fun homeFull(s: DioSource, now: Long, zone: ZoneId): HomeFull = homeParts(s, now, zone).let { HomeFull(it.bands, it.snap, it.ui) }

    private class HomeParts(val bands: List<FlowBand>, val urgentIds: Set<Long>, val snap: com.riyo.app.domain.engine.DashboardSnapshot, val ui: com.riyo.app.ui.HomeUiState)

    private fun homeParts(s: DioSource, now: Long, zone: ZoneId): HomeParts {
        val prefs = s.prefs
        val snap = Dashboard.build(s.all, now, zone, catalog = s.catalog, mode = prefs.mode, reminders = s.reminders,
            billLinks = AttentionInputs.billLinks(prefs), known = AttentionInputs.known(s.rules))
        val ui = HomeUiModel.build(snap, s.all, now, { t -> Instant.ofEpochMilli(t).atZone(zone).format(TIME) }, "", prefs.userName,
            prefs.mode.mode, Protection.ON, null,
            model = AttentionInputs.model(s.all, now, prefs), moment = Moment(prefs.mode.mode),
            lastSeenAt = prefs.lastSeenAt, rules = s.rules, declined = prefs.noticedDeclined, zone = zone,
            snoozed = AttentionInputs.activeSnoozes(s.reminders, now), billLinks = AttentionInputs.billLinks(prefs))
        val bands = HomeFlow.of(ui.live.filter { Horizon.isNow(it) }, ui.live.filter { !Horizon.isNow(it) }, ui.urgent, ui.waiting, ui.people,
            ui.upcoming, ui.asks, now = now, zone = zone)
        return HomeParts(bands, ui.urgent.flatMap { it.thread.ids }.toSet(), snap, ui)
    }

    /** Home's needs-you objects (HomeFlow.needsYou counts exactly these). */
    fun homeNeedsYou(bands: List<FlowBand>): List<FlowObject> = bands.flatMap { it.objects }.filter { it.needsYou }

    /** The notification an object stands on (its area is the object's area). */
    fun leadOf(o: FlowObject): Long? = o.thread?.lead?.id ?: o.event?.leadId ?: o.leadId ?: o.people.firstOrNull()?.leadId

    /** Home's needs-you count per area (lead notification's area): what the badges must equal. */
    fun homeNeedsYouByArea(s: DioSource, now: Long, zone: ZoneId): Map<String, Int> {
        val byId = s.all.associateBy { it.id }
        return homeNeedsYou(homeBands(s, now, zone)).groupingBy { o ->
            leadOf(o)?.let(byId::get)?.let { SpaceLenses.spaceOf(it, s.catalog::isActive) } ?: Category.OTHER.name
        }.eachCount()
    }

    // ------------------------------------------------------------------------------------------------ builders

    private class Built(val s: DioSituation, val memberIds: List<Long>, val enteredAt: Long? = null)

    /** When an object entered Home's needs-you set, from its evidence (a lower bound where the planner's moment is not stored). */
    private fun enteredAt(o: FlowObject, byId: Map<Long, RiyoNotification>, zone: ZoneId): Long? {
        val lead = leadOf(o)?.let(byId::get)
        return when (o.kind) {
            FlowKind.DUE -> {
                val due = lead?.event?.dueAt ?: return lead?.postedAt
                val dayStart = Instant.ofEpochMilli(due).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
                // OD-1: a payment obligation enters NOW on its due day; anything else dated when it is overdue.
                maxOf(lead.postedAt, if (Obligations.key(lead) != null) dayStart else due)
            }
            FlowKind.THREAD -> o.thread?.thread?.latestAt ?: lead?.postedAt
            FlowKind.EVENT -> o.event?.updatedAt ?: lead?.postedAt
            FlowKind.WAITING -> o.people.mapNotNull { byId[it.leadId]?.postedAt }.maxOrNull()
            else -> lead?.postedAt
        }
    }

    private fun fromOpen(
        d: OpenSituation, grammar: DioGrammar, areaId: String, byId: Map<Long, RiyoNotification>, convState: Map<String, ThreadState>,
        now: Long, zone: ZoneId, cov: Cov, enteredAt: Long? = null,
    ): Built {
        val members = d.steps.mapNotNull { byId[it.notificationId] }.ifEmpty { listOfNotNull(byId[d.leadId]) }
        val ids = members.map { it.id }
        val lead = byId[d.leadId]
        val stale = d.group == DioSituationGroup.NO_RECENT_UPDATE
        val type = when (d.kind) {
            DioSituationKind.EVENT -> typeOf(d.eventKind)
            DioSituationKind.CONVERSATION -> DioSituationType.CONVERSATION
            DioSituationKind.DATED -> typeOf(lead?.event?.type)
        }
        val state = when (d.kind) {
            DioSituationKind.EVENT -> when { stale -> WAITING; d.updates <= 1 -> NEW; else -> ACTIVE }
            DioSituationKind.CONVERSATION -> when (d.conversationId?.let(convState::get)) {
                ThreadState.PERSISTENT -> ESCALATING
                ThreadState.NEW -> NEW
                else -> ACTIVE
            }
            DioSituationKind.DATED -> if (d.group == DioSituationGroup.TODAY) ACTIVE else WAITING
        }
        val status = if (d.kind == DioSituationKind.EVENT && stale) NO_RECENT_UPDATE else d.stage
        val started = members.minOfOrNull { it.postedAt } ?: d.at
        val updated = members.maxOfOrNull { it.postedAt } ?: d.at
        val stages = if (d.kind == DioSituationKind.EVENT) stagesOf(d.path, d.pathIndex, d.steps.map { it.label to it.at }, ended = false) else emptyList()
        val expectedNext = if (d.kind == DioSituationKind.EVENT && !stale) d.pathIndex?.let { d.path.getOrNull(it + 1) } else null
        val interpretation = when (d.kind) {
            DioSituationKind.EVENT -> d.eventKind?.let { eventLine(it, d.stage, stale) }
            DioSituationKind.CONVERSATION -> d.note
            DioSituationKind.DATED -> "${d.title}: ${lowerFirst(d.stage)}."
        }
        val app = lead?.appName ?: d.appName
        val s = DioSituation(
            id = d.key, title = d.title, type = type, areaId = areaId, state = state, grammar = grammar, statusLine = status,
            changeType = null, sources = sourcesOf(members).ifEmpty { listOf(d.appName) }, evidenceCount = members.size.coerceAtLeast(1),
            startedAt = started, updatedAt = updated, expectedNext = expectedNext, expiresAt = lead?.let(AttentionLifecycle::expiresAt),
            confidence = 1f, coverage = cov.of(started, now, open = true), stages = stages,
            actions = openActions(app, lead), interpretation = interpretation,
            sourcePackages = packagesOf(members).ifEmpty { listOfNotNull(lead?.packageName) },
            dueAt = lead?.event?.dueAt ?: d.at.takeIf { d.kind == DioSituationKind.DATED },
        )
        return Built(s, ids, enteredAt)
    }

    /**
     * A Home object with no open situation of its own. [forced] = NEEDS_ME (Home's set); null = HAPPENING when a detector
     * typed it, UNKNOWN when none did.
     */
    private fun fromHome(
        o: FlowObject, forced: DioGrammar?, areaId: String, byId: Map<Long, RiyoNotification>, convState: Map<String, ThreadState>,
        eventByKey: Map<String, EventThread>, now: Long, cov: Cov, zone: ZoneId,
    ): Built {
        val lead = leadOf(o)?.let(byId::get)
        val members: List<RiyoNotification> = when {
            o.thread != null -> o.thread.thread.members
            o.event != null -> eventByKey[o.event.key]?.items ?: listOfNotNull(lead)
            o.people.isNotEmpty() -> o.people.mapNotNull { byId[it.leadId] }
            else -> listOfNotNull(lead)
        }
        val conversation = o.kind == FlowKind.WAITING || o.kind == FlowKind.ASK || o.thread?.thread?.isConversation == true ||
            (lead != null && lead.conversation != null)
        val eventKind = lead?.let { EventThreads.stageOf(it)?.kind }
        val type = when {
            o.event != null -> typeOf(o.event.kind)
            eventKind != null -> typeOf(eventKind)
            conversation -> DioSituationType.CONVERSATION
            lead?.event != null -> typeOf(lead.event.type)
            else -> DioSituationType.OTHER
        }
        val detected = o.event != null || eventKind != null || conversation || lead?.event != null
        val grammar = forced ?: if (detected) DioGrammar.HAPPENING else DioGrammar.UNKNOWN
        val confidence = if (grammar == DioGrammar.NEEDS_ME || detected) 1f else 0f
        val title = when (o.kind) {
            // Home's waiting object says "… waiting on you" (W-17; #49/AD-15): Dio names who, never claims a reply is owed.
            FlowKind.WAITING -> if (o.people.size == 1) o.people.first().name else "${o.people.size} people"
            else -> o.title
        }
        val status = when (o.kind) {
            FlowKind.WAITING -> o.meta
            FlowKind.ASK -> "Open request"
            // A5: a thread's meta is its bare "9:03 AM" latest-activity time (HomeFlow.thread removes the prefix); never show a bare clock.
            else -> (o.detail?.takeIf { it.isNotBlank() } ?: o.meta).let { if (BARE_CLOCK.matches(it)) "Latest activity at $it" else it }
        }
        val threadState = lead?.let { convState[ThreadResolver.threadId(it)] }
        val state = when {
            threadState == ThreadState.PERSISTENT -> ESCALATING
            members.size <= 1 -> NEW
            else -> ACTIVE
        }
        val started = members.minOfOrNull { it.postedAt } ?: lead?.postedAt ?: 0L
        val updated = members.maxOfOrNull { it.postedAt } ?: lead?.postedAt ?: 0L
        val ev = o.event
        val stages = if (ev != null) stagesOf(ev.steps, ev.stepIndex, emptyList(), ended = false, current = ev.stage.label) else emptyList()
        val interpretation = when {
            grammar == DioGrammar.UNKNOWN -> UNKNOWN_LINE
            ev != null -> eventLine(ev.kind, ev.stage.label, stale = false)
            o.kind == FlowKind.ASK -> null
            lead?.event != null && lead.event.type != EventType.MESSAGE -> "${lead.event.type.label}."
            else -> null
        }
        val app = lead?.appName ?: o.appName ?: ""
        val s = DioSituation(
            id = "h:" + o.key, title = title, type = type, areaId = areaId, state = state, grammar = grammar, statusLine = status,
            changeType = null, sources = sourcesOf(members).ifEmpty { listOfNotNull(o.appName) },
            evidenceCount = members.size.coerceAtLeast(1), startedAt = started, updatedAt = updated,
            expectedNext = ev?.stepIndex?.takeIf { !ev.done }?.let { ev.steps.getOrNull(it + 1) },
            expiresAt = lead?.let(AttentionLifecycle::expiresAt), confidence = confidence, coverage = cov.of(started, now, open = true),
            stages = stages, actions = openActions(app, lead), interpretation = interpretation,
            sourcePackages = packagesOf(members).ifEmpty { listOfNotNull(o.packageName) },
            dueAt = lead?.event?.dueAt,
        )
        return Built(s, members.map { it.id }, if (forced == DioGrammar.NEEDS_ME) enteredAt(o, byId, zone) else null)
    }

    private fun settledEvent(t: EventThread, dismissed: RiyoNotification?, areaId: String, cov: Cov): Built {
        val path = DioSituations.PATHS[t.kind].orEmpty()
        val notImportant = dismissed != null && !t.isComplete
        val ended = if (notImportant) dismissed!!.stateChangedAt ?: t.latest.postedAt else t.latest.postedAt
        val state = when {
            notImportant -> NO_ACTION_REQUIRED
            else -> RESOLVED
        }
        val status = if (notImportant) NOT_IMPORTANT else t.stage.label
        val stages = stagesOf(path.map { it.label }, path.indexOf(t.stage).takeIf { it >= 0 }, t.items.mapIndexed { i, n -> t.stages[i].label to n.postedAt },
            ended = t.isComplete && t.stage.phase == EventPhase.COMPLETED)
        val s = DioSituation(
            id = DioSituations.eventKey(t), title = t.kind.label, type = typeOf(t.kind), areaId = areaId, state = state,
            grammar = DioGrammar.SETTLED, statusLine = status, changeType = null, sources = sourcesOf(t.items),
            evidenceCount = t.updates, startedAt = t.items.first().postedAt, updatedAt = ended, expectedNext = null,
            expiresAt = AttentionLifecycle.expiresAt(t.latest), confidence = 1f, coverage = cov.of(t.items.first().postedAt, ended, open = false),
            stages = stages, actions = listOf(openSource(t.latest.appName), OPEN_IN_RIYO),
            interpretation = if (notImportant) null else eventLine(t.kind, t.stage.label, stale = false),
            sourcePackages = packagesOf(t.items),
        )
        return Built(s, t.items.map { it.id })
    }

    private fun settledConversation(c: CommunicationThread, areaId: String, now: Long, cov: Cov): Built? {
        val lapsed = c.state == ThreadState.LAPSED
        val ended = if (lapsed) c.members.mapNotNull(AttentionLifecycle::expiresAt).maxOrNull() ?: return null
        else c.members.maxOf { it.stateChangedAt ?: it.reactedAt ?: it.postedAt }
        val state = when {
            lapsed -> EXPIRED
            c.members.any { it.state == AttentionState.DISMISSED } -> NO_ACTION_REQUIRED
            else -> ACKNOWLEDGED
        }
        // Passive dispositions are never "Handled" (V4:78): the stored decision's label, else the disposition fact.
        val last = c.members.last()
        val status = when {
            lapsed -> com.riyo.app.domain.model.InstanceEnd.EXPIRED.label
            c.members.all { it.state == AttentionState.HANDLED } -> HANDLED
            c.members.any { it.state == AttentionState.DISMISSED } -> NOT_IMPORTANT
            else -> c.members.reversed().firstNotNullOfOrNull { SourceDisposition.of(it.reaction).label } ?: "Conversation"
        }
        val s = DioSituation(
            id = "c:" + c.id, title = PrivacyPresentationPolicy.identity(last), type = DioSituationType.CONVERSATION, areaId = areaId,
            state = state, grammar = DioGrammar.SETTLED, statusLine = status, changeType = null, sources = sourcesOf(c.members),
            evidenceCount = c.count, startedAt = c.members.first().postedAt, updatedAt = minOf(ended, now), expectedNext = null,
            expiresAt = AttentionLifecycle.expiresAt(last), confidence = 1f, coverage = cov.of(c.members.first().postedAt, minOf(ended, now), open = false),
            stages = emptyList(), actions = listOf(openSource(last.appName), OPEN_IN_RIYO), interpretation = null,
            sourcePackages = packagesOf(c.members),
        )
        return Built(s, c.members.map { it.id })
    }

    /** Provenance labels, in order of first appearance. */
    private fun sourcesOf(members: List<RiyoNotification>): List<String> = members.map { it.appName }.distinct()

    /** Parallel to [sourcesOf]: the package of the first notification carrying each label. */
    private fun packagesOf(members: List<RiyoNotification>): List<String> = members.distinctBy { it.appName }.map { it.packageName }

    /** Open item actions: Handled / Not important only while the lead is still OPEN (AttentionLifecycle.transition). */
    private fun openActions(appName: String, lead: RiyoNotification?): List<String> = buildList {
        if (appName.isNotBlank()) add(openSource(appName))
        add(OPEN_IN_RIYO)
        if (lead != null && lead.state == AttentionState.OPEN) { add(HANDLED); add(NOT_IMPORTANT) }
    }

    /** The path with what Riyo recorded: reached up to the furthest recorded step; [at] = first time each step was recorded. */
    private fun stagesOf(path: List<String>, index: Int?, seen: List<Pair<String, Long>>, ended: Boolean, current: String? = null): List<DioStage> {
        if (path.isEmpty()) return emptyList()
        val firstAt = HashMap<String, Long>()
        seen.forEach { (label, at) -> firstAt.putIfAbsent(label, at) }
        val furthest = maxOf(index ?: -1, path.indices.filter { path[it] in firstAt }.maxOrNull() ?: -1, if (current != null) path.indexOf(current) else -1)
        return path.mapIndexed { i, label ->
            DioStage(label, reached = i <= furthest || (ended && i == path.lastIndex), current = i == index, at = firstAt[label])
        }
    }

    // ------------------------------------------------------------------------------------------------ wording

    fun typeOf(k: EventKind?): DioSituationType = when (k) {
        EventKind.DELIVERY -> DioSituationType.DELIVERY
        EventKind.FOOD -> DioSituationType.FOOD_ORDER
        EventKind.RIDE -> DioSituationType.RIDE
        // Riyo's TRAVEL kind does not tell a flight from a train or bus: never FLIGHT (MODEL.md, unsupported).
        EventKind.TRAVEL, EventKind.STAY -> DioSituationType.TRAVEL_BOOKING
        EventKind.PAYMENT, EventKind.TRANSACTION -> DioSituationType.PAYMENT
        EventKind.RETURN -> DioSituationType.REFUND
        EventKind.MEETING -> DioSituationType.MEETING
        EventKind.APPLICATION -> DioSituationType.APPLICATION
        EventKind.SERVICE, null -> DioSituationType.OTHER
    }

    fun typeOf(t: EventType?): DioSituationType = when (t) {
        EventType.BILL_DUE, EventType.CARD_DUE, EventType.EMI_DUE, EventType.AUTOPAY -> DioSituationType.BILL
        EventType.DEBIT, EventType.CREDIT, EventType.UPI_REQUEST, EventType.PAYMENT_FAILED -> DioSituationType.PAYMENT
        EventType.REFUND -> DioSituationType.REFUND
        EventType.DELIVERY -> DioSituationType.DELIVERY
        EventType.RIDE -> DioSituationType.RIDE
        EventType.TRAVEL_CHANGE -> DioSituationType.TRAVEL_BOOKING
        EventType.MEETING_CHANGE -> DioSituationType.MEETING
        EventType.MESSAGE -> DioSituationType.CONVERSATION
        // An appointment, a security alert, a code, a statement or a work request has no situation type of its own.
        else -> DioSituationType.OTHER
    }

    /** "Your package" … per event kind (PROTOTYPE copy). */
    fun noun(k: EventKind): String = when (k) {
        EventKind.DELIVERY -> "Your package"
        EventKind.FOOD -> "Your food order"
        EventKind.RIDE -> "Your ride"
        EventKind.TRAVEL -> "Your trip"
        EventKind.STAY -> "Your stay"
        EventKind.PAYMENT, EventKind.TRANSACTION -> "Your payment"
        EventKind.RETURN -> "Your return"
        EventKind.SERVICE -> "Your service request"
        EventKind.APPLICATION -> "Your application"
        EventKind.MEETING -> "Your meeting"
    }

    /** "Your package: out for delivery." from the stage label; "…: no recent update." when stale. Never an ETA. */
    fun eventLine(k: EventKind, stageLabel: String, stale: Boolean): String =
        if (stale) "${noun(k)}: no recent update." else "${noun(k)}: ${lowerFirst(stageLabel)}."

    private fun lowerFirst(s: String) = s.replaceFirstChar { it.lowercase() }

    /** Every string a situation may put on screen (for wording tests). */
    fun strings(s: DioSituation): List<String> =
        listOfNotNull(s.title, s.statusLine, s.expectedNext, s.interpretation) + s.sources + s.stages.map { it.label } + s.actions

    // ------------------------------------------------------------------------------------------------ coverage

    /**
     * THE coverage rule for a window [from]..[to], public so screens never copy it:
     *  - [open] (the window reaches now) and Riyo is not observing now (paused, no access, disconnected) -> NOT_OBSERVED;
     *  - gaps not provided ([gaps] == null), a gap overlapping the window, an unknown state, or [observingSince] unknown or
     *    later than [from] (D-8 first day) -> PARTIAL;
     *  - otherwise COVERED. Never COVERED by default.
     * [gaps] are the surfaced gaps ([coverageGaps], i.e. DioWorld.coverageGaps).
     */
    fun windowCoverage(state: VisibilityState?, gaps: List<LongRange>?, from: Long, to: Long, open: Boolean = true, observingSince: Long? = null): DioCoverage {
        val notObserving = state != null && state != VisibilityState.OBSERVING && state != VisibilityState.UNKNOWN
        if (open && notObserving) return DioCoverage.NOT_OBSERVED
        val g = gaps ?: return DioCoverage.PARTIAL
        if (g.any { it.first <= to && it.last >= from }) return DioCoverage.PARTIAL
        if (state == null || state == VisibilityState.UNKNOWN) return DioCoverage.PARTIAL
        // D-8 first-day rule (A18): COVERED needs Riyo's first watching known and no later than the window start.
        if (!(observingSince != null && observingSince > 0L && observingSince <= from)) return DioCoverage.PARTIAL
        return DioCoverage.COVERED
    }

    /** The gaps that overlap [from]..[to], oldest first. */
    fun gapsIn(gaps: List<LongRange>?, from: Long, to: Long): List<LongRange> =
        gaps.orEmpty().filter { it.first <= to && it.last >= from }.sortedWith(compareBy<LongRange> { it.first }.thenBy { it.last })

    /**
     * A18 (Decision 9, one number): a recorded period counts for presentation only when it is still open or lasted at least
     * [Visibility.NOTICE_AFTER_MS] (10 minutes). Anything shorter stays recorded (VisibilityRepository) and influences no surface.
     */
    const val MIN_FOG_MS = Visibility.NOTICE_AFTER_MS

    /**
     * BANNER rule: a gap is "counting" when it is still open (reaches [now]) or lasted 10 minutes or more. Kept for the debug
     * gallery and the hold-back; no release screen words it any more (A18).
     */
    fun bannerGaps(gaps: List<LongRange>, now: Long): List<LongRange> =
        gaps.filter { it.last >= now || it.last - it.first >= Visibility.NOTICE_AFTER_MS }

    /**
     * The gaps that count (A18): open periods always, closed ones when they lasted at least [MIN_FOG_MS] (10 min), clipped to
     * retention, oldest first. Shorter periods are recorded and ignored. null = periods not provided (Riyo can't vouch).
     * Nothing paints or words these on a release screen; they decide only what Riyo may claim ([fullyObservedNow]).
     */
    fun coverageGaps(periods: List<BlindPeriod>?, now: Long, retentionDays: Int): List<LongRange>? = periods?.let { ps ->
        val from = now - retentionDays * DAY
        ps.filter { it.end == null || it.duration(now) >= MIN_FOG_MS }
            .map { maxOf(it.start, from)..minOf(it.end ?: now, now) }
            .filter { it.last >= from && it.first <= it.last }
            .sortedWith(compareBy<LongRange> { it.first }.thenBy { it.last })
    }

    /**
     * FULLY OBSERVED NOW (A18 2.1) over the counted [gaps]: observing now, gaps provided, and no counted gap is open or ended
     * within the last 24 hours ([Visibility.NOTICE_LIFETIME_MS], inclusive). The only state allowed to say "Nothing needs you".
     */
    fun fullyObservedNow(state: VisibilityState?, gaps: List<LongRange>?, now: Long): Boolean =
        state == VisibilityState.OBSERVING && gaps != null && gaps.none { it.last >= now - Visibility.NOTICE_LIFETIME_MS }

    /**
     * FULLY OBSERVED over the window [from]..[to] (A18 2.1, D-8): [windowCoverage] is COVERED, and Riyo's first watching
     * ([observingSince]) is known and no later than the window start. The first day, or an unknown start, never claims a day.
     */
    fun coveredWindow(coverage: DioCoverage, observingSince: Long?, from: Long): Boolean =
        coverage == DioCoverage.COVERED && observingSince != null && observingSince > 0L && observingSince <= from

    private class Cov(o: DioObservation, now: Long, retentionDays: Int) {
        val state = o.state
        val gaps: List<LongRange>? = coverageGaps(o.periods, now, retentionDays)
        /** D-8 first-day rule: a window that starts before Riyo began watching (or when that is unknown) is never COVERED. */
        val since: Long? = (o.observingSince ?: 0L).takeIf { it > 0L }
        fun of(from: Long, to: Long, open: Boolean): DioCoverage = windowCoverage(state, gaps, from, to, open, since)
    }
}
