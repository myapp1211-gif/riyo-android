package com.riyo.app.ui.dio.freeze.screens.record

import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.world.DioChange
import com.riyo.app.domain.engine.dio.world.DioChangeType
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.domain.engine.dio.world.DioSituation
import com.riyo.app.domain.engine.dio.world.DioSituationType
import com.riyo.app.domain.engine.dio.world.DioWorld
import com.riyo.app.ui.dio.freeze.DioChangeStyle
import com.riyo.app.ui.dio.freeze.dioDistinctChanges
import com.riyo.app.ui.dio.freeze.DioGrammarStyle
import com.riyo.app.ui.dio.freeze.DioIntent
import com.riyo.app.ui.dio.freeze.DioIntentKind
import com.riyo.app.ui.dio.freeze.DioSearchIntents
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * DIO FREEZE wave 2 — RECORD stream: the pure rules behind Changes (dio/w/changes), Archive (dio/w/archive) and Search
 * (dio/w/search). No Compose, no storage, no clock: every function is a function of the shared world model
 * (domain/engine/dio/world/DioWorldModel.kt) and the arguments. PROTOTYPE (OWNER-DIO-DESIGN-FREEZE-1015).
 */

private const val DAY = 86_400_000L

private fun dayOf(at: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()

// ------------------------------------------------------------------------------------------------ coverage of a window

/**
 * Whether Riyo could observe the whole window [from]..[to] (an open window: it reaches now). Delegates to the model's
 * public rule (DioWorldModel.windowCoverage, open = true): no copy of it here.
 *  - not observing now (paused, no access, disconnected) → NOT_OBSERVED;
 *  - gaps not provided ([gaps] == null), or a gap overlaps the window, or the state is unknown → PARTIAL;
 *  - otherwise COVERED. Never COVERED by default.
 */
object DioWindowCoverage {
    fun of(state: VisibilityState?, gaps: List<LongRange>?, from: Long, to: Long): DioCoverage =
        com.riyo.app.domain.engine.dio.world.DioWorldModel.windowCoverage(state, gaps, from, to, open = true)

    /** The gaps that overlap the window, oldest first. */
    fun gapsIn(gaps: List<LongRange>?, from: Long, to: Long): List<LongRange> =
        com.riyo.app.domain.engine.dio.world.DioWorldModel.gapsIn(gaps, from, to)
}

// ------------------------------------------------------------------------------------------------ Changes

/** What the Changes screen looks at: since the user last looked, or a fixed period (Today = the last 24 hours, as Dio's Today). */
enum class DioChangeScope(val label: String) { SINCE("Since you last looked"), TODAY("Today"), WEEK("7 days") }

/** The change-type filter. NEEDS = DioChangeType.NEEDS_YOU (labelled "Needs me": "Needs you" is banned in Dio). */
enum class DioChangeFilter(val type: DioChangeType?) {
    ALL(null), NEEDS(DioChangeType.NEEDS_YOU), PROGRESSED(DioChangeType.PROGRESSED), CHANGED(DioChangeType.CHANGED), SETTLED(DioChangeType.SETTLED);

    /** Chip label: the change vocabulary ChangeCard already uses (DioChangeStyle), so a chip and its cards agree. */
    val label: String get() = when (this) {
        ALL -> "All"
        NEEDS -> "Needs me"
        PROGRESSED -> DioChangeStyle.label(DioChangeType.PROGRESSED)
        CHANGED -> DioChangeStyle.label(DioChangeType.CHANGED)
        SETTLED -> DioChangeStyle.label(DioChangeType.SETTLED)
    }
}

data class DioChangeGroup(val key: String, val label: String, val changes: List<DioChange>)

data class DioChangesView(
    val scope: DioChangeScope,
    val filter: DioChangeFilter,
    /** The window start (exclusive) and end (now). */
    val from: Long,
    val to: Long,
    /** Every change in the window (before the type filter): the chips' counts. */
    val inWindow: List<DioChange>,
    val groups: List<DioChangeGroup>,
    val coverage: DioCoverage,
    val gaps: List<LongRange>,
    /** The 7-day view reaches past what Riyo keeps (retention shorter than 7 days). */
    val limitedByRetention: Boolean,
) {
    val isEmpty: Boolean get() = groups.isEmpty()
    fun count(f: DioChangeFilter): Int = if (f.type == null) inWindow.size else inWindow.count { it.type == f.type }
}

object DioRecordChanges {
    /**
     * The model exposes every change within retention (`DioWorld.changes`); `changesSince` = those with
     * `at > lastLooked`. Both views are filters of `changes`: the "since you last looked" list is exactly
     * `of(lastLooked = L).changesSince`, and a period list is exactly `of(lastLooked = period start).changesSince`
     * (asserted by DioRecordLogicTest). [RETAINED] (lastLooked = 0) remains equivalent to `changes` (tested).
     */
    const val RETAINED: Long = 0L

    /** The default scope: since the user last looked when Riyo has that moment, else Today. */
    fun defaultScope(lastLooked: Long?): DioChangeScope = if (lastLooked != null) DioChangeScope.SINCE else DioChangeScope.TODAY

    fun windowStart(scope: DioChangeScope, lastLooked: Long?, now: Long): Long = when (scope) {
        DioChangeScope.SINCE -> lastLooked ?: now - DAY
        DioChangeScope.TODAY -> now - DAY
        DioChangeScope.WEEK -> now - 7 * DAY
    }

    /** Changes with from < at <= now, newest first (the model's order: at desc, then situationId, then type). */
    fun window(all: List<DioChange>, from: Long, now: Long): List<DioChange> =
        dioDistinctChanges(all.filter { it.at > from && it.at <= now })
            .sortedWith(compareByDescending<DioChange> { it.at }.thenBy { it.situationId }.thenBy { it.type.ordinal })

    /** Day groups, newest first: Today, Yesterday, Earlier this week (the last 7 days), Earlier. */
    fun dayGroupKey(at: Long, now: Long, zone: ZoneId): String {
        val today = dayOf(now, zone)
        val d = dayOf(at, zone)
        return when {
            d == today -> "today"
            d == today.minusDays(1) -> "yesterday"
            d.isAfter(today.minusDays(7)) -> "week"
            else -> "earlier"
        }
    }

    fun dayGroupLabel(key: String): String = when (key) {
        "today" -> "Today"; "yesterday" -> "Yesterday"; "week" -> "Earlier this week"; else -> "Earlier"
    }

    fun group(changes: List<DioChange>, now: Long, zone: ZoneId): List<DioChangeGroup> =
        changes.groupBy { dayGroupKey(it.at, now, zone) }   // groupBy keeps first-appearance order: newest first
            .map { (k, list) -> DioChangeGroup(k, dayGroupLabel(k), list) }

    fun view(
        retained: List<DioChange>, scope: DioChangeScope, filter: DioChangeFilter, lastLooked: Long?, now: Long, zone: ZoneId,
        state: VisibilityState?, gaps: List<LongRange>?, retentionDays: Int,
    ): DioChangesView {
        val effective = if (scope == DioChangeScope.SINCE && lastLooked == null) DioChangeScope.TODAY else scope
        val from = windowStart(effective, lastLooked, now)
        val inWindow = window(retained, from, now)
        val shown = if (filter.type == null) inWindow else inWindow.filter { it.type == filter.type }
        return DioChangesView(
            scope = effective, filter = filter, from = from, to = now, inWindow = inWindow, groups = group(shown, now, zone),
            coverage = DioWindowCoverage.of(state, gaps, from, now), gaps = DioWindowCoverage.gapsIn(gaps, from, now),
            limitedByRetention = effective == DioChangeScope.WEEK && retentionDays.coerceIn(1, 30) < 7,
        )
    }

    /**
     * The honest empty line. "Nothing changed since you last looked" ONLY when the window was fully observed; otherwise
     * it says what Riyo couldn't see. A filtered empty list says so without claiming nothing changed at all.
     */
    fun emptyLine(v: DioChangesView, state: VisibilityState?): String {
        val span = when (v.scope) {
            DioChangeScope.SINCE -> "since you last looked"
            DioChangeScope.TODAY -> "in the last 24 hours"
            DioChangeScope.WEEK -> "in the last 7 days"
        }
        val filtered = v.filter != DioChangeFilter.ALL && v.inWindow.isNotEmpty()
        return when (v.coverage) {
            DioCoverage.COVERED -> if (filtered) "No change of this kind $span." else "Nothing changed $span."
            DioCoverage.PARTIAL ->
                (if (filtered) "No change of this kind $span" else "Riyo found no change $span") +
                    ", but it couldn't observe all of this time, so something may have changed without Riyo seeing it."
            DioCoverage.NOT_OBSERVED -> notObservedLine(state)
        }
    }
}

/** Not observing: Riyo's existing coverage headline, then what that means here (never "nothing changed"). */
internal fun notObservedLine(state: VisibilityState?): String {
    val head = state?.let { com.riyo.app.domain.engine.Visibility.headline(it)?.first }
    return (head?.let { "$it. " } ?: "") + "Riyo can't tell what changed while it isn't observing."
}

// ------------------------------------------------------------------------------------------------ Archive

/** Archive filter chips: All (chronological), Apps (by source app), Areas (by area), Dates (by day). */
enum class DioArchiveFilter(val label: String) { ALL("All"), APPS("Apps"), AREAS("Areas"), DATES("Dates") }

data class DioArchiveGroup(val key: String, val label: String, val items: List<DioSituation>)

data class DioArchiveView(val filter: DioArchiveFilter, val items: List<DioSituation>, val groups: List<DioArchiveGroup>, val coverage: DioCoverage, val gaps: List<LongRange>)

object DioRecordArchive {
    private val dayLabel: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
    private val monthLabel: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH)

    /** The retention window start for [retentionDays] (clamped 1..30, as the model clamps it). */
    fun since(now: Long, retentionDays: Int): Long = now - retentionDays.coerceIn(1, 30) * DAY

    /**
     * Settled situations within the existing retention window, newest first. The model already builds SETTLED only from
     * what Riyo still keeps; the bound is applied again here so nothing outside [since, now] can ever appear.
     */
    fun settled(world: DioWorld, now: Long, retentionDays: Int): List<DioSituation> {
        val from = since(now, retentionDays)
        return world.situations.filter { it.grammar == DioGrammar.SETTLED && it.updatedAt in from..now }
            .sortedWith(compareByDescending<DioSituation> { it.updatedAt }.thenBy { it.id })
    }

    /** Chronological buckets: This week (the last 7 days), Earlier this month, then the month's name. */
    fun periodKey(at: Long, now: Long, zone: ZoneId): String {
        val today = dayOf(now, zone)
        val d = dayOf(at, zone)
        return when {
            d.isAfter(today.minusDays(7)) -> "week"
            d.year == today.year && d.month == today.month -> "month"
            else -> "m:${d.year}-${d.monthValue}"
        }
    }

    fun periodLabel(key: String, at: Long, zone: ZoneId): String = when (key) {
        "week" -> "This week"
        "month" -> "Earlier this month"
        else -> monthLabel.format(Instant.ofEpochMilli(at).atZone(zone))
    }

    fun dateLabel(at: Long, now: Long, zone: ZoneId): String {
        val today = dayOf(now, zone)
        val d = dayOf(at, zone)
        return when (d) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> dayLabel.format(Instant.ofEpochMilli(at).atZone(zone))
        }
    }

    fun view(
        world: DioWorld, filter: DioArchiveFilter, now: Long, zone: ZoneId, retentionDays: Int, appLabel: (String) -> String,
        state: VisibilityState?, gaps: List<LongRange>?,
    ): DioArchiveView {
        val items = settled(world, now, retentionDays)
        val areaLabel = world.areas.associate { it.areaId to it.label }
        val groups: List<DioArchiveGroup> = when (filter) {
            DioArchiveFilter.ALL -> items.groupBy { periodKey(it.updatedAt, now, zone) }
                .map { (k, l) -> DioArchiveGroup(k, periodLabel(k, l.first().updatedAt, zone), l) }
            DioArchiveFilter.DATES -> items.groupBy { dayOf(it.updatedAt, zone) }
                .map { (d, l) -> DioArchiveGroup("d:$d", dateLabel(l.first().updatedAt, now, zone), l) }
            // Apps and Areas: groups ordered by their most recent item (items are newest first), then label.
            DioArchiveFilter.APPS -> items.groupBy { if (it.sources.isEmpty()) UNKNOWN_SOURCE else com.riyo.app.ui.dio.freeze.dioSourceLabel(it, 0, appLabel) }
                .map { (label, l) -> DioArchiveGroup("a:$label", label, l) }
                .sortedWith(compareByDescending<DioArchiveGroup> { it.items.first().updatedAt }.thenBy { it.label })
            DioArchiveFilter.AREAS -> items.groupBy { it.areaId }
                .map { (id, l) -> DioArchiveGroup("r:$id", areaLabel[id] ?: id, l) }
                .sortedWith(compareByDescending<DioArchiveGroup> { it.items.first().updatedAt }.thenBy { it.label })
        }
        val from = since(now, retentionDays)
        return DioArchiveView(filter, items, groups, DioWindowCoverage.of(state, gaps, from, now), DioWindowCoverage.gapsIn(gaps, from, now))
    }

    /** One thing in the Archive's chronological list: a period/day header, a settled situation, or a fog mark (a gap). */
    sealed interface Entry {
        data class Header(val key: String, val label: String) : Entry
        data class Item(val situation: DioSituation) : Entry
        data class Fog(val gap: LongRange, val title: String, val body: String) : Entry
    }

    const val FOG_BODY = "Anything that settled in these hours may be missing."

    /** "Riyo couldn't see 5:13 to 6:55 am" (an open gap reads "from 5:13 am until now"). */
    fun fogTitle(gap: LongRange, now: Long, zone: ZoneId): String =
        if (gap.last >= now) "Riyo couldn't see from ${com.riyo.app.ui.dio.freeze.DioTime.point(gap.first, now, zone)} until now"
        else "Riyo couldn't see ${com.riyo.app.ui.dio.freeze.DioTime.point(gap.first, now, zone)} to ${com.riyo.app.ui.dio.freeze.DioTime.point(gap.last, now, zone)}"

    /**
     * The chronological list (All and Dates): settled situations and the gaps in the window merged newest first, with a
     * header whenever the period (All) or the day (Dates) changes. A gap sits at its END, so the fog is read between the
     * things that settled before and after it. Other filters group by app or area and have no timeline (their gaps are
     * shown above the list).
     */
    fun timeline(v: DioArchiveView, now: Long, zone: ZoneId): List<Entry> {
        val byDay = v.filter == DioArchiveFilter.DATES
        data class At(val at: Long, val entry: Entry, val order: Int)
        val points = v.items.map { At(it.updatedAt, Entry.Item(it), 1) } +
            v.gaps.map { g -> At(minOf(g.last, now), Entry.Fog(g, fogTitle(g, now, zone), FOG_BODY), 0) }
        val ordered = points.sortedWith(compareByDescending<At> { it.at }.thenBy { it.order })
        val out = mutableListOf<Entry>()
        var lastKey: String? = null
        ordered.forEach { p ->
            val key = if (byDay) "d:${dayOf(p.at, zone)}" else periodKey(p.at, now, zone)
            if (key != lastKey) {
                out += Entry.Header(key, if (byDay) dateLabel(p.at, now, zone) else periodLabel(key, p.at, zone))
                lastKey = key
            }
            out += p.entry
        }
        return out
    }

    const val UNKNOWN_SOURCE = "App not recorded"

    /**
     * The retention line. First sentence = Riyo's existing wording (DioArchive.retentionLine / SignalUi.kt:154 "Riyo
     * keeps notifications for {n} days" + PrivacyCenterScreen.kt:66 "then deleted automatically"); second = new copy.
     */
    fun retentionLine(retentionDays: Int): String {
        val d = retentionDays.coerceIn(1, 30)
        return "Riyo keeps notifications for $d day${if (d == 1) "" else "s"}, then deletes them automatically. " +
            "What settled before that is no longer here."
    }

    fun emptyLine(v: DioArchiveView, state: VisibilityState?): String = when (v.coverage) {
        DioCoverage.COVERED -> "Nothing has settled within what Riyo keeps."
        DioCoverage.PARTIAL -> "Nothing settled that Riyo could see. It couldn't observe all of this time, so something may have ended without Riyo seeing it."
        DioCoverage.NOT_OBSERVED -> notObservedLine(state)
    }
}

// ------------------------------------------------------------------------------------------------ Search

/** Semantic chips, each a fixed group of DioSituationType (OTHER, MEETING and APPLICATION appear under All only). */
enum class DioSearchChip(val label: String, val types: Set<DioSituationType>?) {
    ALL("All", null),
    CONVERSATIONS("Conversations", setOf(DioSituationType.CONVERSATION)),
    ORDERS("Orders", setOf(DioSituationType.DELIVERY, DioSituationType.FOOD_ORDER)),
    PAYMENTS("Payments", setOf(DioSituationType.BILL, DioSituationType.PAYMENT, DioSituationType.REFUND)),
    TRAVEL("Travel", setOf(DioSituationType.FLIGHT, DioSituationType.TRAVEL_BOOKING, DioSituationType.RIDE));

    fun accepts(s: DioSituation): Boolean = types == null || s.type in types
}

/** What a tapped intent narrows the results to (never stored). */
data class DioSearchFocus(val label: String, val target: String)

data class DioSearchView(
    val intents: List<DioIntent>,
    /** Results grouped by grammar, in the order Needs me, Happening, Not sure yet, Settled. */
    val groups: List<Pair<DioGrammar, List<DioSituation>>>,
    val searching: Boolean,
) {
    val count: Int get() = groups.sumOf { it.second.size }
}

/** The four fixed questions Search offers before the user types (deterministic; each is a filter or a link, never a model). */
enum class DioAsk(val label: String) {
    NEEDS("What needs me"), WAY("What's on its way"), CHANGED("What changed since I looked"), FOG("What Riyo couldn't see");
}

object DioRecordSearch {
    const val OR_ASK = "Or ask"
    /** Focus targets of the two asks that narrow the list (the same predicates the phrase intents use). */
    const val T_WAY = "grammar:HAPPENING"

    fun askFocus(a: DioAsk): DioSearchFocus? = when (a) {
        DioAsk.NEEDS -> DioSearchFocus(a.label, T_NEEDS)
        DioAsk.WAY -> DioSearchFocus(a.label, T_WAY)
        DioAsk.CHANGED, DioAsk.FOG -> null
    }

    /** What the "couldn't see" ask says when there is no gap to list, or the gap list could not be read. Null = list the gaps. */
    fun fogLine(gaps: List<LongRange>?, state: VisibilityState?, retentionDays: Int): String? {
        val d = retentionDays.coerceIn(1, 30)
        return when {
            gaps == null -> "Riyo couldn't read its list of unobserved times, so it can't say what it missed."
            gaps.isEmpty() && state == VisibilityState.OBSERVING -> "Riyo recorded no gaps in the last $d day${if (d == 1) "" else "s"}, and it is observing now."
            gaps.isEmpty() -> "Riyo recorded no gaps in the last $d day${if (d == 1) "" else "s"}, but it can't confirm it is observing now."
            else -> null
        }
    }

    const val NEEDS_PHRASE = "Show me what needs my attention"
    const val TRAVEL_PHRASE = "My upcoming travel"
    const val T_NEEDS = "phrase:NEEDS_ME"
    const val T_TRAVEL = "phrase:TRAVEL_HAPPENING"

    private val ORDER = listOf(DioGrammar.NEEDS_ME, DioGrammar.HAPPENING, DioGrammar.UNKNOWN, DioGrammar.SETTLED)

    fun words(s: String): List<String> = s.lowercase(Locale.ROOT).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    /**
     * The ONLY text a situation is searched by: its title, status line and source app labels (Riyo's own words and
     * provenance). Never message text, interpretation, actions or anything else.
     */
    fun searchable(s: DioSituation, appLabel: (String) -> String): String =
        (listOf(s.title, s.statusLine) + s.sources + s.sources.map(appLabel)).joinToString(" ")

    /** Deterministic word-prefix matching: every query word is the start of some word of [searchable]. Blank = no match. */
    fun matches(query: String, s: DioSituation, appLabel: (String) -> String): Boolean {
        val qs = words(query)
        if (qs.isEmpty()) return false
        val ws = words(searchable(s, appLabel))
        return qs.all { q -> ws.any { it.startsWith(q) } }
    }

    private fun travelHappening(s: DioSituation) = s.grammar == DioGrammar.HAPPENING && DioSearchChip.TRAVEL.accepts(s)

    /** The two fixed phrase intents, with what they would show today. */
    fun phrases(world: DioWorld): List<DioIntent> = listOf(
        DioIntent(DioIntentKind.GRAMMAR, NEEDS_PHRASE, T_NEEDS, world.situations.count { it.grammar == DioGrammar.NEEDS_ME }),
        DioIntent(DioIntentKind.TYPE, TRAVEL_PHRASE, T_TRAVEL, world.situations.count(::travelHappening)),
    )

    /** Phrase intents for a query: all when blank; otherwise those whose words the query prefix-matches. */
    fun phrasesFor(query: String, world: DioWorld): List<DioIntent> {
        val qs = words(query)
        return phrases(world).filter { p -> qs.isEmpty() || qs.all { q -> words(p.label).any { it.startsWith(q) } } }
    }

    /** Whether tapping [i] narrows the list here (true) or opens another screen (area, situation). */
    fun narrows(i: DioIntent): Boolean = i.target.startsWith("phrase:") || i.target.startsWith("grammar:") ||
        i.target.startsWith("type:") || i.target.startsWith("app:")

    /** The predicate of a focus target. Unknown targets match nothing (never everything). */
    fun accepts(target: String, s: DioSituation): Boolean = when {
        target == T_NEEDS -> s.grammar == DioGrammar.NEEDS_ME
        target == T_TRAVEL -> travelHappening(s)
        target.startsWith("grammar:") -> s.grammar.name == target.removePrefix("grammar:")
        target.startsWith("type:") -> s.type.name == target.removePrefix("type:")
        target.startsWith("app:") -> target.removePrefix("app:") in s.sources
        target.startsWith("area:") -> s.areaId == target.removePrefix("area:")
        target.startsWith("situation:") -> s.id == target.removePrefix("situation:")
        else -> false
    }

    fun view(world: DioWorld, query: String, chip: DioSearchChip, focus: DioSearchFocus?, appLabel: (String) -> String): DioSearchView {
        val q = query.trim()
        val pool = world.situations.filter(chip::accepts)
        val results = when {
            focus != null -> pool.filter { accepts(focus.target, it) && (q.isEmpty() || matches(q, it, appLabel)) }
            q.isNotEmpty() -> pool.filter { matches(q, it, appLabel) }
            else -> emptyList()
        }
        val intents = if (focus != null) emptyList() else
            (phrasesFor(q, world) + DioSearchIntents.suggest(q, world, appLabel)).distinctBy { it.target }.take(DioSearchIntents.LIMIT)
        val groups = ORDER.mapNotNull { g ->
            results.filter { it.grammar == g }.sortedWith(compareByDescending<DioSituation> { it.updatedAt }.thenBy { it.id })
                .takeIf { it.isNotEmpty() }?.let { g to it }
        }
        return DioSearchView(intents, groups, focus != null || q.isNotEmpty())
    }

    fun groupTitle(g: DioGrammar): String = DioGrammarStyle.title(g)

    /** How many situations a chip would show for the CURRENT query/focus (no query or focus: all it accepts). */
    fun chipCount(world: DioWorld, query: String, focus: DioSearchFocus?, chip: DioSearchChip, appLabel: (String) -> String): Int {
        val q = query.trim()
        val pool = world.situations.filter(chip::accepts)
        return when {
            focus != null -> pool.count { accepts(focus.target, it) && (q.isEmpty() || matches(q, it, appLabel)) }
            q.isNotEmpty() -> pool.count { matches(q, it, appLabel) }
            else -> pool.size
        }
    }

    /**
     * The empty line for the chip in use. Under a narrowing chip it names the chip and points at the other results
     * ("No conversations match "amazon"; 2 other results are under All"); under All the scope sentence is left to the
     * footnote so it is printed once.
     */
    fun emptyForChip(query: String, focus: DioSearchFocus?, chip: DioSearchChip, otherUnderAll: Int): String {
        val what = focus?.let { f -> if (query.isBlank()) "\"${f.label}\"" else "\"${f.label}\" and \"${query.trim()}\"" } ?: "\"${query.trim()}\""
        if (chip != DioSearchChip.ALL) {
            val noun = chip.label.lowercase(Locale.ROOT)
            val tail = if (otherUnderAll > 0) "; $otherUnderAll other result${if (otherUnderAll == 1) " is" else "s are"} under All" else ""
            return "No $noun match $what$tail."
        }
        return if (focus != null) emptyLine(query, focus) else "Nothing in your digital world matches $what."
    }

    fun emptyLine(query: String, focus: DioSearchFocus?): String = when {
        focus != null && query.isBlank() -> "Nothing in your digital world matches \"${focus.label}\" right now."
        // A query inside a focus searched only that focus: say so (never "nothing in your digital world").
        focus != null -> "Nothing under \"${focus.label}\" matches \"${query.trim()}\". Clear it to search everything."
        else -> "Nothing in your digital world matches \"${query.trim()}\". Search looks at situation names, their status and the apps they came from, not message text."
    }
}

/** Every fixed string the record screens put on screen (wording tests). */
object DioRecordWords {
    const val CHANGES_TITLE = "Changes"
    const val CHANGES_SUBTITLE = "What's different since you last looked."
    const val ARCHIVE_TITLE = "Archive"
    const val ARCHIVE_SUBTITLE = "What settled, within what Riyo keeps."
    const val SEARCH_TITLE = "Search"
    const val SEARCH_SUBTITLE = "Find anything in your digital world."
    const val SEARCH_SCOPE = "Search matches situation names, their status and the apps they came from. It never reads message text and nothing you type is saved."
    const val NO_LAST_LOOKED = "Riyo starts comparing after you next leave Dio. Until then this shows the last 24 hours."
    const val RETENTION_WEEK = "Riyo keeps fewer than 7 days of notifications, so this covers only what it still keeps."
    const val CHANGES_SOURCE = "Changes come from the notifications Riyo still keeps; older ones leave with them."
    const val BACK = "Back"
    const val CLEAR = "Clear"
    const val SHOWING = "Showing"
    const val LOADING = "Loading your digital world…"
    /** Under a non-empty list when Riyo couldn't observe all of its window. */
    const val PARTIAL_NOTE = "Riyo couldn't observe all of this time, so this list may be incomplete."

    fun all(): List<String> = listOf(CHANGES_TITLE, CHANGES_SUBTITLE, ARCHIVE_TITLE, ARCHIVE_SUBTITLE, SEARCH_TITLE, SEARCH_SUBTITLE,
        SEARCH_SCOPE, NO_LAST_LOOKED, RETENTION_WEEK, CHANGES_SOURCE, BACK, CLEAR, SHOWING, LOADING, PARTIAL_NOTE,
        DioRecordSearch.NEEDS_PHRASE, DioRecordSearch.TRAVEL_PHRASE, DioRecordArchive.UNKNOWN_SOURCE) +
        DioChangeScope.entries.map { it.label } + DioChangeFilter.entries.map { it.label } +
        DioArchiveFilter.entries.map { it.label } + DioSearchChip.entries.map { it.label } +
        listOf("today", "yesterday", "week", "earlier").map(DioRecordChanges::dayGroupLabel) +
        listOf("week", "month").map { DioRecordArchive.periodLabel(it, 0L, ZoneId.of("UTC")) }
}
